package com.fitme.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import com.fitme.app.UiTestActivity
import com.fitme.app.domain.scanner.*
import com.fitme.app.ui.scanner.*
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.ItemShoppingState
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File

class ShoppingUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()
    private val item = DetectedClothingItem("shirt", "White oversized shirt", ClothingCategory.TOP, "White", "Solid", "Casual", "Oversized", "Visible shirt", searchKeywords = listOf("white", "oversized", "shirt"))
    private var opened = ""
    private var retries = 0
    private fun section(snapshot: ItemShoppingSnapshot? = null, status: ItemShoppingState = ItemShoppingState(), configured: Boolean = false) {
        compose.setContent { FitMeTheme(false) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                ShoppingItemSection(item, snapshot, status, configured, false, emptySet(), { retries++ }, { opened = it }, {}, {}, {})
            }
        } }
    }
    @Test fun missingProviderStillOpensEncodedMarketplaceQueries() {
        section()
        compose.onNodeWithText("Search on Shopee").performScrollTo().performClick()
        assertEquals(ShoppingSearch.links(item).first().url, opened)
        compose.onNodeWithText("Search on Google Shopping").performScrollTo().performClick()
        assertEquals(ShoppingSearch.links(item).last().url, opened)
        compose.onNodeWithText("Shop Now").assertDoesNotExist()
    }
    @Test fun failureOffersRetryAndMarketplaceFallback() {
        section(status = ItemShoppingState(error = "Shopping allowance reached."), configured = true)
        compose.onNodeWithText("Retry product search").performScrollTo().performClick()
        assertEquals(1, retries)
        compose.onNodeWithText("Search on Lazada").performScrollTo().performClick()
        assertTrue(opened.startsWith("https://www.lazada.com.ph/catalog/"))
    }
    @Test fun emptyResponseDoesNotInventProductCards() {
        section(ItemShoppingSnapshot(item.id, "white shirt", emptyList(), "Test provider", 1), configured = true)
        compose.onNodeWithText("No purchasable listings were returned for this item. Try a marketplace search below.").assertIsDisplayed()
        compose.onNodeWithText("Shop Now").assertDoesNotExist()
    }
    @Test fun loadingKeepsMarketplaceSearchesAvailable() {
        section(status = ItemShoppingState(loading = true), configured = true)
        compose.onNodeWithText("Finding similar products…").assertIsDisplayed()
        compose.onNodeWithText("Search on Shopee").performScrollTo().performClick()
        assertFalse(opened.isBlank())
    }
    @Test fun providerProductOpensItsOwnUrlAndFavoriteActionWorks() {
        // Test fixture only; never a production fallback listing.
        val product = SimilarProduct("Fixture oversized shirt", "https://shop.example.com/product/shirt", "Fixture retailer", price = "₱499", currency = "PHP", rating = 4.5, reviews = 17)
        var favorite = false
        compose.setContent { FitMeTheme(false) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp)) {
                ProductCard(product, false, { opened = product.url }, { favorite = true }, true, Modifier.fillMaxWidth())
            }
        } }
        compose.onNodeWithText("₱499").assertIsDisplayed()
        compose.onNodeWithText("Shop Now").performScrollTo().performClick()
        assertEquals(product.url, opened)
        compose.onNodeWithContentDescription("Save ${product.title} to favorites").performClick()
        assertTrue(favorite)
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        File(compose.activity.cacheDir, "shopping-ui-preview.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
