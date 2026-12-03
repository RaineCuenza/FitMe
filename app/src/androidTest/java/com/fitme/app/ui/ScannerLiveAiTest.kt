package com.fitme.app.ui

import android.graphics.Bitmap
import android.net.Uri
import android.util.Log
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.FitMeApplication
import com.fitme.app.R
import com.fitme.app.UiTestActivity
import com.fitme.app.domain.scanner.AnalysisStatus
import com.fitme.app.domain.scanner.ClothingCategory
import com.fitme.app.domain.scanner.ShoppingSearch
import com.fitme.app.ui.scanner.ScannerScreen
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.ScannerViewModel
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** Opt-in only: sends an existing catalog garment image to the real configured Gemini service. */
class ScannerLiveAiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    @Test fun confirmedPhotoProducesRealAnalysisAndMarketplaceLinks() {
        assumeTrue("Pass liveAiVerification=true to run a real, potentially billable request.",
            InstrumentationRegistry.getArguments().getString("liveAiVerification") == "true")
        val app = compose.activity.application as FitMeApplication
        assertTrue("Sign in with a verified account before the live test.",
            app.firebase.auth?.currentUser?.isEmailVerified == true)
        val vm = ViewModelProvider(compose.activity,
            ViewModelProvider.AndroidViewModelFactory.getInstance(app))[ScannerViewModel::class.java]
        val source = File(app.cacheDir, "live_ai_garment.webp")
        try {
            // This is input, not a canned analysis response. All results must come from Gemini.
            app.resources.openRawResource(R.drawable.clothing_002).use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            compose.setContent { FitMeTheme(false) { ScannerScreen(vm, {}, {}, {}, {}) } }
            compose.runOnIdle { vm.acceptPhoto(Uri.fromFile(source)) }
            compose.waitUntil(20_000) { !vm.state.value.busy }
            assertNotNull("Image preparation failed: ${vm.state.value.error}", vm.state.value.photo)
            assertNull(vm.state.value.record)
            val list = compose.onNode(hasScrollAction())
            list.performScrollToNode(hasText("Confirm & analyze outfit"))
            compose.onNodeWithText("Confirm & analyze outfit").assertIsNotEnabled()
            list.performScrollToNode(isToggleable())
            compose.onNode(isToggleable()).performScrollTo().performClick()
            list.performScrollToNode(hasText("Confirm & analyze outfit"))
            compose.onNodeWithText("Confirm & analyze outfit").performScrollTo().performClick()
            compose.waitUntil(120_000) { vm.state.value.record != null || vm.state.value.error != null }
            compose.waitUntil(5_000) { !vm.state.value.busy }
            val state = vm.state.value
            val outcome = state.error ?: "Your style, decoded"
            list.performScrollToNode(hasText(outcome))
            compose.onNodeWithText(outcome).assertIsDisplayed()
            val screenshot = compose.onRoot().captureToImage().asAndroidBitmap()
            File(app.cacheDir, "live-ai-result.png").outputStream().use { screenshot.compress(Bitmap.CompressFormat.PNG, 100, it) }
            assertNull("Live AI failed: ${state.error}", state.error)
            val analysis = state.record!!.analysis
            assertEquals(AnalysisStatus.OK, analysis.status)
            assertTrue(analysis.items.any { it.category == ClothingCategory.TOP })
            assertTrue(analysis.items.all { it.color.isNotBlank() && it.pattern.isNotBlank() && it.style.isNotBlank() })
            assertTrue(analysis.styleTags.isNotEmpty())
            assertTrue(analysis.recommendations.isNotEmpty())
            assertTrue(analysis.items.all { item -> ShoppingSearch.links(item).let { links ->
                links.isNotEmpty() && links.all { ShoppingSearch.safeWebUrl(it.url) }
            } })
            list.performScrollToNode(hasText("Search on Shopee"))
            compose.onAllNodesWithText("Search on Shopee")[0].assertIsDisplayed()
            Log.i("FitMeAILiveTest", "Real analysis verified: items=${analysis.items.size}, recommendations=${analysis.recommendations.size}")
        } finally {
            source.delete()
            compose.runOnIdle { vm.newScan() }
        }
    }
}
