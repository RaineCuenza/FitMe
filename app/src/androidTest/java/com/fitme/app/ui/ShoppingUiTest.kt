package com.fitme.app.ui

import android.content.ActivityNotFoundException
import android.content.ContextWrapper
import android.content.Intent
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.data.local.CatalogSeed
import com.fitme.app.ui.scanner.ShopeeSearch
import com.fitme.app.ui.scanner.openShoppingLink
import org.junit.Assert.*
import org.junit.Test

class ShoppingUiTest {
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext
    @Test fun encodedSearchUsesOneKeywordAndLetsAndroidChooseTheApp() {
        val value = "Blue & white T-shirt / café + 50%"
        val uri = ShopeeSearch.uri(value)
        assertEquals("https", uri.scheme); assertEquals("shopee.ph",uri.host); assertEquals("/search",uri.path)
        assertEquals(setOf("keyword"),uri.queryParameterNames); assertEquals(value,uri.getQueryParameter("keyword"))
        assertFalse(uri.toString().contains(" "))
        val intents = mutableListOf<Intent>()
        openShoppingLink(object : ContextWrapper(context) { override fun startActivity(intent: Intent) { intents += intent } },
            uri.toString()) { fail(it) }
        val intent = intents.single()
        assertEquals(Intent.ACTION_VIEW,intent.action); assertNull(intent.`package`); assertEquals(uri,intent.data)
        val catalogQuery = ShopeeSearch.keywords(CatalogSeed.items.first { it.id == 14L }).lowercase()
        assertEquals(1,Regex("black").findAll(catalogQuery).count()); assertTrue("trousers" in catalogQuery)
    }

    @Test fun triesBrowserFallbackAndReportsMissingHandlers() {
        val uri = ShopeeSearch.uri("Black dress").toString()
        var attempts = 0
        var error: String? = null
        val noHandler = object : ContextWrapper(context) {
            override fun startActivity(intent: Intent) { attempts++; throw ActivityNotFoundException() }
            override fun startActivity(intent: Intent, options: android.os.Bundle?) { attempts++; throw ActivityNotFoundException() }
        }
        openShoppingLink(noHandler,uri) { error = it }
        assertEquals(2,attempts); assertTrue(error!!.contains("Copy"))
        openShoppingLink(noHandler,"file:///private.txt") { error = it }
        assertEquals(2,attempts); assertTrue(error!!.contains("invalid"))
    }
}
