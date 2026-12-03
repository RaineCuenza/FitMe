package com.fitme.app.domain.scanner

import kotlinx.serialization.Serializable
import kotlinx.serialization.Required
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.jsonObject

@Serializable data class ShoppingRequest(val query: String, val category: ClothingCategory)
@Serializable data class ItemShoppingSnapshot(
    val itemId: String, val query: String, val products: List<SimilarProduct>,
    val provider: String, val fetchedAtMillis: Long
)

object ProductValidation {
    fun valid(product: SimilarProduct): Boolean {
        fun text(value: String?, max: Int) = value == null || value.length <= max && value.none { it.isISOControl() }
        return product.title.isNotBlank() && text(product.title, 300) && ShoppingSearch.safeProductUrl(product.url) &&
            text(product.source, 160) && (product.thumbnail == null || ShoppingSearch.safeWebUrl(product.thumbnail)) &&
            text(product.price, 80) && text(product.currency, 20) && text(product.description, 600) &&
            (product.rating == null || product.rating.isFinite() && product.rating in 0.0..5.0) &&
            (product.reviews == null || product.reviews >= 0) && product.destinationKind in setOf("PRODUCT", "VISUAL_MATCH")
    }
    fun validate(snapshot: ItemShoppingSnapshot, ids: Set<String>) {
        require(snapshot.itemId in ids && snapshot.query.isNotBlank() && snapshot.query.length <= 240)
        require(snapshot.provider.length <= 100 && snapshot.fetchedAtMillis >= 0 && snapshot.products.size <= 6)
        require(snapshot.products.all(::valid) && snapshot.products.map { it.url }.distinct().size == snapshot.products.size)
    }
}

/** Keep the existing Firestore field allowlist and 60 KB ceiling; read older analysis-only records. */
object ScanStorageCodec {
    @Serializable data class Payload(@Required val storageVersion: Int = 2, val analysis: OutfitAnalysis, val shopping: List<ItemShoppingSnapshot> = emptyList())
    data class Prepared(val json: String, val shopping: List<ItemShoppingSnapshot>, val omittedProducts: Int)
    fun decode(raw: String): Payload {
        require(raw.toByteArray(Charsets.UTF_8).size <= 60_000) { "Saved scan is too large." }
        val root = AnalysisCodec.json.parseToJsonElement(raw).jsonObject
        val value = if ("storageVersion" in root) AnalysisCodec.json.decodeFromString<Payload>(raw)
            else Payload(analysis = AnalysisCodec.decode(raw))
        require(value.storageVersion == 2)
        validate(value.analysis, value.shopping)
        return value
    }
    private fun validate(analysis: OutfitAnalysis, shopping: List<ItemShoppingSnapshot>) {
        AnalysisCodec.validate(analysis)
        val ids = analysis.items.map { it.id }.toSet()
        require(shopping.size <= 20 && shopping.map { it.itemId }.distinct().size == shopping.size)
        shopping.forEach { ProductValidation.validate(it, ids) }
    }
    fun prepare(record: ScanRecord): Prepared {
        validate(record.analysis, record.shopping)
        val originalCount = record.shopping.sumOf { it.products.size }
        val snapshots = record.shopping.map { it.copy(products = it.products.take(3)) }.toMutableList()
        var encoded: String
        while (true) {
            encoded = AnalysisCodec.json.encodeToString(Payload(analysis = record.analysis, shopping = snapshots))
            if (encoded.toByteArray(Charsets.UTF_8).size <= 60_000) break
            val largest = snapshots.indices.maxByOrNull { snapshots[it].products.size }
            require(largest != null && snapshots[largest].products.isNotEmpty()) { "This analysis is too large to save. Try analyzing fewer items." }
            snapshots[largest] = snapshots[largest].copy(products = snapshots[largest].products.dropLast(1))
        }
        return Prepared(encoded, snapshots, originalCount - snapshots.sumOf { it.products.size })
    }
}
