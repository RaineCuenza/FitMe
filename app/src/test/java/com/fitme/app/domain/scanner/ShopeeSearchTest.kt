package com.fitme.app.domain.scanner

import com.fitme.app.data.local.CatalogSeed
import java.net.URI
import java.net.URLDecoder
import org.junit.Assert.*
import org.junit.Test

class ShopeeSearchTest {
    @Test fun catalogSearchUsesActualColorGarmentAndStyleWithoutInventingListings() {
        val shorts = CatalogSeed.items.first { it.id == 17L }
        val keywords = ShoppingSearch.catalogKeywords(shorts)
        assertEquals("Cream Linen Summer Shorts Minimalist", keywords)
        val uri = URI(ShoppingSearch.shopeeUrl(keywords))
        assertEquals("shopee.ph", uri.host)
        assertEquals("/search", uri.path)
        assertTrue(ShoppingSearch.safeWebUrl(uri.toString()))
        assertFalse(ShoppingSearch.safeProductUrl(uri.toString()))
        assertEquals(keywords, URLDecoder.decode(uri.rawQuery.substringAfter("keyword="), "UTF-8"))
        assertEquals(ShoppingSearch.links(keywords).first().url, uri.toString())
    }

    @Test fun reservedCharactersStayInOneKeywordAndWhitespaceIsNormalized() {
        val text = "  Blue & white  T-shirt / café + 50%\nCasual "
        val uri = URI(ShoppingSearch.shopeeUrl(text))
        assertEquals(1, uri.rawQuery.split('&').size)
        assertEquals("Blue & white T-shirt / café + 50% Casual",
            URLDecoder.decode(uri.rawQuery.substringAfter("keyword="), "UTF-8"))
        val trousers = ShoppingSearch.catalogKeywords(CatalogSeed.items.first { it.id == 14L })
        assertEquals(1, Regex("black", RegexOption.IGNORE_CASE).findAll(trousers).count())
        assertTrue(trousers.contains("Formal"))
    }
}
