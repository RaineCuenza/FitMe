package com.fitme.app.domain.scanner

import org.junit.Assert.*
import org.junit.Test
import kotlinx.serialization.encodeToString
import java.net.URI
import java.net.URLDecoder

class AnalysisValidationTest {
    private val item = DetectedClothingItem("top_1", "White shirt", ClothingCategory.TOP, "White", "Solid", "Casual", "Regular", "Visible short-sleeve shirt", searchKeywords = listOf("white", "shirt"), region = BoundingRegion(.1, .1, .8, .6))
    private val analysis = OutfitAnalysis(AnalysisStatus.OK, "", "Casual", listOf("Casual outing"), listOf(ColorSwatch("White", "#FFFFFF")), listOf(item), listOf(StylingRecommendation("Color pairing", "Try navy trousers.", listOf("top_1"))))
    @Test fun validRoundTripAndMultipleItems() {
        val multiple = analysis.copy(items = listOf(item, item.copy(id = "shoe_1", category = ClothingCategory.SHOES, name = "Sneakers")))
        assertEquals(multiple, AnalysisCodec.decode(AnalysisCodec.json.encodeToString(multiple)))
    }
    @Test fun malformedJsonAndOversizedPayloadAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.decode("not json") }
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.decode(" ".repeat(60_001)) }
    }
    @Test fun brandsRequireVisibleEvidence() {
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(items = listOf(item.copy(brand = "Guessed")))) }
    }
    @Test fun duplicateIdsAndInvalidReferencesAreRejected() {
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(items = listOf(item, item))) }
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(recommendations = listOf(StylingRecommendation("Tip", "Advice", listOf("missing"))))) }
    }
    @Test fun invalidRegionsAndColorsAreRejected() {
        listOf(BoundingRegion(0.5, 0.0, 0.4, 1.0), BoundingRegion(0.0, 0.0, 1.1, 1.0), BoundingRegion(Double.NaN, 0.0, 1.0, 1.0)).forEach {
            assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(items = listOf(item.copy(region = it)))) }
        }
        assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(palette = listOf(ColorSwatch("White", "white")))) }
    }
    @Test fun unclearAndNoClothingCannotContainInventedItems() {
        for (status in listOf(AnalysisStatus.UNCLEAR, AnalysisStatus.NO_CLOTHING)) {
            assertThrows(IllegalArgumentException::class.java) { AnalysisCodec.validate(analysis.copy(status = status)) }
            AnalysisCodec.validate(OutfitAnalysis(status, "Choose a clear clothing photo.", "", emptyList(), emptyList(), emptyList(), emptyList()))
        }
    }
    @Test fun shoppingSearchesEncodeReservedCharactersAndUnicode() {
        val tricky = item.copy(searchKeywords = listOf("blue & white", "piña", "#shirt?"))
        ShoppingSearch.links(tricky).forEach {
            val uri = URI(it.url); assertEquals("https", uri.scheme)
            val params = uri.rawQuery.split('&').associate { part -> part.substringBefore('=') to URLDecoder.decode(part.substringAfter('='), "UTF-8") }
            assertEquals("blue & white piña #shirt?", params["keyword"] ?: params["q"])
            assertNull(uri.fragment)
        }
    }
    @Test fun unsafeShoppingLinksAreRejected() {
        listOf("javascript:alert(1)", "intent://shop", "http://store.com", "https://secret@store.com", "https://store.com:444/x", "file:///tmp/a").forEach { assertFalse(ShoppingSearch.safeWebUrl(it)) }
        assertTrue(ShoppingSearch.safeWebUrl("https://shopee.ph/search?keyword=shirt"))
    }
}
