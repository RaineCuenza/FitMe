package com.fitme.app.ui

import android.net.Uri
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.fitme.app.R
import com.fitme.app.UiTestActivity
import com.fitme.app.data.local.CatalogSeed
import com.fitme.app.data.scanner.ImageAnalysis
import com.fitme.app.data.scanner.OutfitDetector
import com.fitme.app.domain.scanner.GarmentType
import com.fitme.app.domain.scanner.ScanPiece
import com.fitme.app.ui.scanner.ScannerScreen
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.ScanOutcome
import com.fitme.app.ui.viewmodel.ScanStep
import com.fitme.app.ui.viewmodel.ScannerViewModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ScannerFailureTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()

    private fun preview(detector: OutfitDetector): ScannerViewModel {
        val vm = ScannerViewModel(compose.activity.application, detector)
        compose.setContent { FitMeTheme(false) {
            ScannerScreen(vm, CatalogSeed.items, null, "Casual Outing", "Minimalist", {}, {}, {}, {}, {}, {})
        } }
        compose.runOnIdle {
            vm.acceptPhoto(Uri.parse("android.resource://${compose.activity.packageName}/${R.drawable.clothing_001}"))
        }
        compose.waitUntil(15_000) { vm.state.value.step == ScanStep.PREVIEW && !vm.state.value.busy }
        return vm
    }

    private fun click(text: String) {
        compose.onNode(hasScrollAction()).performScrollToNode(hasText(text))
        compose.onNodeWithText(text).performClick()
    }

    @Test fun recognitionFailureHasNoSampleResultsAndCanRetake() {
        val vm = preview { throw IllegalStateException("Test model failure") }
        val photo = vm.state.value.photo!!
        try {
            click("Analyze Outfit")
            compose.waitUntil(10_000) { vm.state.value.step == ScanStep.REVIEW && !vm.state.value.busy }
            assertEquals(ScanOutcome.FAILED, vm.state.value.outcome)
            assertTrue(vm.state.value.pieces.isEmpty())
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("View recommendations"))
            compose.onNodeWithText("View recommendations").assertIsNotEnabled()
            assertTrue(vm.state.value.warning!!.contains("could not finish"))
            click("Retake Photo")
            compose.runOnIdle {
                assertEquals(ScanStep.CAMERA, vm.state.value.step)
                assertNull(vm.state.value.photo)
                assertFalse(photo.exists())
            }
        } finally { compose.runOnIdle { vm.newScan() } }
    }

    @Test fun emptyRecognitionOffersRetakeAndExplicitManualCorrection() {
        val vm = preview { ImageAnalysis(emptyList(), null) }
        try {
            click("Analyze Outfit")
            compose.waitUntil(10_000) { vm.state.value.step == ScanStep.REVIEW && !vm.state.value.busy }
            assertEquals(ScanOutcome.NO_CLOTHING, vm.state.value.outcome)
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("No recognizable clothing", substring = true))
            compose.onNodeWithText("No recognizable clothing", substring = true).assertIsDisplayed()
            click("Add clothing manually")
            compose.onNodeWithText("Choose type").performClick()
            compose.onNodeWithText("T-shirt").performScrollTo().performClick()
            compose.onNodeWithText("Unspecified").performScrollTo().performClick()
            compose.onNodeWithText("White").performScrollTo().performClick()
            compose.onNodeWithText("Confirm item").performClick()
            assertEquals(GarmentType.TSHIRT, vm.state.value.pieces.single().type)
            assertEquals("White", vm.state.value.pieces.single().color)
            assertNull(vm.state.value.pieces.single().score)
            click("View recommendations")
            compose.waitUntil(10_000) { vm.state.value.step == ScanStep.RESULTS }
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Complete your look"))
            compose.onNodeWithText("Complete your look").assertIsDisplayed()
        } finally { compose.runOnIdle { vm.newScan() } }
    }

    @Test fun cancelledRecognitionCannotRestoreResultsAfterRetake() {
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        val finished = CompletableDeferred<Unit>()
        val vm = preview {
            // Deliberately simulate a native operation that finishes after cancellation.
            withContext(NonCancellable) {
                started.complete(Unit)
                release.await()
                finished.complete(Unit)
                ImageAnalysis(listOf(ScanPiece("late", GarmentType.DRESS)), null)
            }
        }
        try {
            click("Analyze Outfit")
            compose.waitUntil(10_000) { started.isCompleted }
            compose.runOnIdle { vm.newScan(); release.complete(Unit) }
            compose.waitUntil(10_000) { finished.isCompleted }
            compose.runOnIdle {
                assertEquals(ScanStep.CAMERA, vm.state.value.step)
                assertTrue(vm.state.value.pieces.isEmpty())
                assertNull(vm.state.value.photo)
                assertNull(vm.state.value.outcome)
                assertFalse(vm.state.value.busy)
            }
        } finally { release.complete(Unit); compose.runOnIdle { vm.newScan() } }
    }
}
