package com.fitme.app.ui

import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContextWrapper
import android.content.Intent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.fitme.app.UiTestActivity
import com.fitme.app.ui.scanner.*
import com.fitme.app.ui.theme.FitMeTheme
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ShoppingUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun encodedSearchUsesOneKeywordAndExplicitBrowser() {
        val value = "Blue & white T-shirt / café + 50%"
        val uri = ShopeeSearch.uri(value)
        assertEquals("https", uri.scheme)
        assertEquals("shopee.ph", uri.host)
        assertEquals("/search", uri.path)
        assertEquals(setOf("keyword"), uri.queryParameterNames)
        assertEquals(value, uri.getQueryParameter("keyword"))
        val intents = mutableListOf<Intent>()
        val context = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) { intents += intent }
        }
        ShoppingLinkLauncher(context, { true }, { listOf("browser.one", "browser.two") }, { "browser.two" })
            .open(uri.toString()) { fail(it) }
        assertEquals(Intent.ACTION_VIEW, intents.single().action)
        assertEquals("browser.two", intents.single().`package`)
        assertEquals(uri, intents.single().data)
        assertTrue(intents.single().hasCategory(Intent.CATEGORY_BROWSABLE))
    }

    @Suppress("DEPRECATION")
    @Test fun chooserContainsOnlyBrowsersEvenWhenShopeeIsTheDefaultLinkHandler() {
        val uri = ShopeeSearch.uri("White shirt")
        val chooser = shopeeBrowserIntent(uri, listOf("browser.one", "browser.two"), "com.shopee.ph")!!
        assertEquals(Intent.ACTION_CHOOSER, chooser.action)
        val first = chooser.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)!!
        val others = chooser.getParcelableArrayExtra(Intent.EXTRA_INITIAL_INTENTS)!!.map { it as Intent }
        val choices = listOf(first) + others
        assertEquals(setOf("browser.one", "browser.two"), choices.map { it.`package` }.toSet())
        assertTrue(choices.all { it.data == uri && it.action == Intent.ACTION_VIEW })
    }

    @Test fun restrictedDefaultFallsBackToAnotherBrowserAndUnavailableBrowsersReportRecovery() {
        val intents = mutableListOf<Intent>()
        var rejectAll = false
        val context = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) {
                intents += intent
                if (intent.`package` == "browser.one") throw SecurityException()
                if (rejectAll) throw ActivityNotFoundException()
            }
        }
        val launcher = ShoppingLinkLauncher(context, { true }, { listOf("browser.one", "browser.two") }, { "browser.one" })
        launcher.open(ShopeeSearch.uri("Black dress").toString()) { fail(it) }
        assertEquals(listOf("browser.one", "browser.two"), intents.map { it.`package` })
        rejectAll = true
        var error: String? = null
        launcher.open(ShopeeSearch.uri("Black dress").toString()) { error = it }
        assertTrue(error!!.contains("copy", ignoreCase = true))
        val attempts = intents.size
        launcher.open("file:///private.txt") { error = it }
        assertEquals(attempts, intents.size)
        assertTrue(error!!.contains("invalid"))
    }

    @Test fun offlineAndMissingBrowserDoNotPretendToOpenResults() {
        var attempts = 0
        val context = object : ContextWrapper(compose.activity) {
            override fun startActivity(intent: Intent) { attempts++ }
        }
        val url = ShopeeSearch.uri("White tee").toString()
        var error: String? = null
        ShoppingLinkLauncher(context, { false }, { listOf("browser.one") }, { "browser.one" })
            .open(url) { error = it }
        assertTrue(error!!.contains("offline"))
        ShoppingLinkLauncher(context, { true }, { emptyList() }, { null }).open(url) { error = it }
        assertTrue(error!!.contains("No browser"))
        assertEquals(0, attempts)
    }

    @Test fun searchLabelAndCopyActionsRemainAvailableWithoutLaunchingAnything() {
        val keywords = "Cream Linen Summer Shorts Minimalist"
        compose.setContent { FitMeTheme(false) { ShopeeButton(keywords) } }
        compose.onNodeWithText("Shopee Philippines · Search results").assertIsDisplayed()
        compose.onNodeWithText("Search on Shopee").assertIsDisplayed()
        compose.onNodeWithText("Copy search").performClick()
        compose.onNodeWithText("Copy search link").performClick()
        val clipboard = compose.activity.getSystemService(ClipboardManager::class.java)
        compose.runOnIdle { assertEquals(ShopeeSearch.uri(keywords).toString(), clipboard.primaryClip!!.getItemAt(0).text.toString()) }
        compose.onNodeWithText("Copy search").performClick()
        compose.onNodeWithText("Copy keywords").performClick()
        compose.runOnIdle { assertEquals(keywords, clipboard.primaryClip!!.getItemAt(0).text.toString()) }
    }
}
