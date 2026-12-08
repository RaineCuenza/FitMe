package com.fitme.app.ui

import android.content.ClipboardManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.UiTestActivity
import com.fitme.app.data.local.CatalogSeed
import com.fitme.app.domain.scanner.GarmentType
import com.fitme.app.ui.scanner.ScannerScreen
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.ScanStep
import com.fitme.app.ui.viewmodel.ScannerViewModel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Run with -e offline true after disabling emulator Wi-Fi and mobile data; see README. */
class ScannerOfflineTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun realRecognitionAndRecommendationsWorkOfflineAndShoppingOffersCopy() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("offline") == "true")
        val app = compose.activity.application
        val connectivity = app.getSystemService(ConnectivityManager::class.java)
        assertFalse(connectivity.getNetworkCapabilities(connectivity.activeNetwork)
            ?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true)
        val vm = ViewModelProvider(compose.activity,
            ViewModelProvider.AndroidViewModelFactory.getInstance(app))[ScannerViewModel::class.java]
        val original = File.createTempFile("offline-outfit", ".jpg", app.cacheDir)
        try {
            InstrumentationRegistry.getInstrumentation().context.assets.open("outfits/layers.jpg").use { input ->
                original.outputStream().use { input.copyTo(it) }
            }
            compose.setContent { FitMeTheme(false) {
                ScannerScreen(vm, CatalogSeed.items, null, "Casual Outing", "Casual", {}, {}, {}, {}, {}, {})
            } }
            compose.runOnIdle { vm.acceptPhoto(Uri.fromFile(original)) }
            compose.waitUntil(15_000) { vm.state.value.step == ScanStep.PREVIEW && !vm.state.value.busy }
            val list = compose.onNode(hasScrollAction())
            list.performScrollToNode(hasText("Analyze Outfit"))
            compose.onNodeWithText("Analyze Outfit").performClick()
            compose.waitUntil(60_000) { vm.state.value.step == ScanStep.REVIEW && !vm.state.value.busy }
            assertTrue(vm.state.value.pieces.any { it.type == GarmentType.JACKET })
            compose.runOnIdle {
                vm.state.value.pieces.forEach { vm.edit(it.id, it.type, it.color) }
                vm.finishReview()
            }
            compose.waitUntil(10_000) { vm.state.value.step == ScanStep.RESULTS }
            list.performScrollToNode(hasText("Current weather is unavailable.", substring = true))
            compose.onNodeWithText("Current weather is unavailable.", substring = true).assertIsDisplayed()
            list.performScrollToNode(hasTestTag("completion-2"))
            compose.onNode(hasText("Search on Shopee") and hasAnyAncestor(hasTestTag("completion-2"))).performClick()
            compose.onNodeWithText("You’re offline.", substring = true).assertIsDisplayed()
            compose.onNodeWithText("Copy link").performClick()
            compose.runOnIdle {
                val link = compose.activity.getSystemService(ClipboardManager::class.java).primaryClip!!.getItemAt(0).text.toString()
                assertEquals("shopee.ph", Uri.parse(link).host)
                assertTrue(Uri.parse(link).getQueryParameter("keyword")!!.contains("Casual"))
                assertEquals(ScanStep.RESULTS, vm.state.value.step)
            }
        } finally { compose.runOnIdle { vm.newScan() }; original.delete() }
    }
}
