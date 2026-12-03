package com.fitme.app.ui

import android.Manifest
import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.fitme.app.UiTestActivity
import com.fitme.app.ui.scanner.CameraScreen
import com.fitme.app.ui.scanner.ScannerScreen
import com.fitme.app.ui.theme.FitMeTheme
import com.fitme.app.ui.viewmodel.ScannerViewModel
import com.fitme.app.ui.viewmodel.AuthViewModel
import com.fitme.app.ui.wireframe.FitAccount
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class ScannerUiTest {
    @get:Rule val compose = createAndroidComposeRule<UiTestActivity>()
    private fun scanner() = ViewModelProvider(compose.activity, ViewModelProvider.AndroidViewModelFactory.getInstance(compose.activity.application))[ScannerViewModel::class.java]
    @Test fun aDeniedCameraPermissionOffersRecoveryAndGalleryAlternative() {
        val vm = scanner()
        compose.setContent { FitMeTheme(false) { CameraScreen(vm) {} } }
        compose.onNodeWithText("Allow camera").performClick()
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        fun denyButton() = listOf("Don't allow", "Don’t allow").flatMap {
            automation.rootInActiveWindow?.findAccessibilityNodeInfosByText(it).orEmpty()
        }.firstOrNull()
        compose.waitUntil(10_000) { denyButton() != null }
        val deny = denyButton()!!
        assertTrue(deny.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK))
        compose.waitUntil(10_000) { compose.onAllNodesWithText("Try permission again").fetchSemanticsNodes().isNotEmpty() }
        compose.onNodeWithText("Open app permissions").assertIsDisplayed()
        assertNull(vm.state.value.photo)
    }
    @Test fun scannerOffersRealCameraAndGalleryWithoutUploadingAnything() {
        val vm = scanner(); var cameraOpened = false
        compose.setContent { FitMeTheme(false) { ScannerScreen(vm, {}, { cameraOpened = true }, {}, {}) } }
        compose.onNodeWithText("Choose from gallery").assertIsDisplayed()
        compose.onNodeWithText("Take a photo").performClick()
        assertTrue(cameraOpened); assertNull(vm.state.value.photo); assertNull(vm.state.value.record)
    }
    @Test fun systemBackClearsThePhotoAndExitsScanner() {
        val vm = scanner(); var exited = false
        compose.setContent { FitMeTheme(false) { ScannerScreen(vm, { exited = true }, {}, {}, {}) } }
        compose.runOnIdle {
            vm.acceptPhoto(android.net.Uri.parse("android.resource://${compose.activity.packageName}/${com.fitme.app.R.drawable.clothing_001}"))
        }
        compose.waitUntil(20_000) { !vm.state.value.busy && vm.state.value.photo != null }
        val photo = vm.state.value.photo!!
        compose.runOnIdle { compose.activity.onBackPressedDispatcher.onBackPressed() }
        compose.runOnIdle {
            assertTrue(exited)
            assertNull(vm.state.value.photo)
            assertFalse(photo.exists())
            assertFalse(vm.state.value.busy)
        }
    }
    @Test fun missingConfigurationHasNoDemoLoginBypass() {
        val vm = ViewModelProvider(compose.activity, ViewModelProvider.AndroidViewModelFactory.getInstance(compose.activity.application))[AuthViewModel::class.java]
        compose.setContent { FitMeTheme(false) { FitAccount(vm, setupRequired = true) } }
        compose.onNodeWithText("Account setup").assertIsDisplayed()
        compose.onNodeWithText("Continue to demo").assertDoesNotExist()
    }
    @Test fun zCameraPermissionAndPreviewCaptureProduceSanitizedPhoto() {
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.grantRuntimePermission(compose.activity.packageName, Manifest.permission.CAMERA)
        val vm = scanner(); var captured = false
        compose.setContent { FitMeTheme(false) { CameraScreen(vm) { captured = true } } }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Capture outfit").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithText("Capture outfit").assertIsEnabled(); true }.getOrDefault(false) }
        compose.onNodeWithText("Capture outfit").performClick()
        compose.waitUntil(20_000) { captured && vm.state.value.photo != null }
        assertTrue(vm.state.value.photo!!.exists()); assertTrue(vm.state.value.photo!!.length() <= 1_500_000)
        compose.runOnIdle { vm.newScan() }
    }
}
