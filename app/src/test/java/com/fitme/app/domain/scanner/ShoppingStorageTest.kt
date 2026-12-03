package com.fitme.app.domain.scanner

import kotlinx.serialization.encodeToString
import org.junit.Assert.*
import org.junit.Test

class ShoppingStorageTest {
    private val item = DetectedClothingItem("top", "Shirt", ClothingCategory.TOP, "White", "Solid", "Casual", "Oversized", "Visible shirt", searchKeywords = listOf("white", "oversized", "shirt"), fit = "Relaxed")
    private val analysis = OutfitAnalysis(AnalysisStatus.OK, "", "Casual", emptyList(), emptyList(), listOf(item),
        listOf(StylingRecommendation("Add a bag", "Try a navy tote.", listOf("top"), listOf("navy", "tote", "bag"))), listOf("Casual"))
    private val product = SimilarProduct("Provider shirt", "https://shopee.ph/product/1/2", "Shopee", price = "₱499", currency = "PHP", rating = 4.5, reviews = 21)
    private val snapshot = ItemShoppingSnapshot("top", "white oversized shirt", listOf(product), "SerpApi / Google Shopping", 1000)

    @Test fun oldAnalysisAndNewSnapshotBothReopen() {
        assertEquals(analysis, ScanStorageCodec.decode(AnalysisCodec.json.encodeToString(analysis)).analysis)
        val saved = ScanStorageCodec.prepare(ScanRecord("one", 0, "model", analysis, listOf(snapshot)))
        val restored = ScanStorageCodec.decode(saved.json)
        assertEquals(analysis, restored.analysis)
        assertEquals(listOf(snapshot), restored.shopping)
        assertEquals(0, saved.omittedProducts)
    }
    @Test fun largeProductSnapshotsFitExistingFirestoreLimit() {
        val items = (1..20).map { item.copy(id = "item_$it") }
        val large = items.map { garment -> snapshot.copy(itemId = garment.id, products = (1..6).map {
            product.copy(title = "P".repeat(300), url = "https://shopee.ph/product/${garment.id}/$it?x=" + "a".repeat(1000), description = "D".repeat(600))
        }) }
        val saved = ScanStorageCodec.prepare(ScanRecord("one", 0, "model", analysis.copy(items = items, recommendations = emptyList()), large))
        assertTrue(saved.json.toByteArray(Charsets.UTF_8).size <= 60_000)
        assertTrue(saved.omittedProducts > 0)
        assertEquals(20, ScanStorageCodec.decode(saved.json).shopping.size)
    }
    @Test fun unsafeDestinationsAndInvalidMetadataCannotBecomeProducts() {
        listOf("javascript:alert(1)", "https://127.0.0.1/item", "https://[::1]/item", "https://store.local/item", "https://www.google.com/search?q=shirt",
            "https://serpapi.com/search.json?api_key=secret", "https://shopee.ph/search?keyword=shirt", "https://shop.example.com/").forEach {
            assertFalse(it, ProductValidation.valid(product.copy(url = it)))
        }
        assertFalse(ProductValidation.valid(product.copy(reviews = -1)))
        assertFalse(ProductValidation.valid(product.copy(rating = Double.NaN)))
        assertFalse(ProductValidation.valid(product.copy(thumbnail = "http://store.com/photo.jpg")))
        assertTrue(ProductValidation.valid(product.copy(price = null, rating = null, reviews = null)))
    }
    @Test fun snapshotsCannotReferToAnotherGarment() {
        assertThrows(IllegalArgumentException::class.java) { ScanStorageCodec.prepare(ScanRecord("one", 0, "model", analysis, listOf(snapshot.copy(itemId = "missing")))) }
    }
    @Test fun legacyAnalysisWithoutNewFieldsStillDecodes() {
        val raw = """{"status":"OK","message":"","aesthetic":"Casual","occasions":[],"palette":[],"items":[{"id":"shirt","name":"Shirt","category":"TOP","color":"white","pattern":"solid","style":"casual","silhouette":"regular","description":"shirt","searchKeywords":["white shirt"]}],"recommendations":[]}"""
        val restored = ScanStorageCodec.decode(raw)
        assertEquals("", restored.analysis.items.single().fit)
        assertTrue(restored.shopping.isEmpty())
    }
}
