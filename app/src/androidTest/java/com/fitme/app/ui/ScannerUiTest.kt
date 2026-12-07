package com.fitme.app.ui

import android.Manifest
import android.content.ContentValues
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Composable
import com.fitme.app.data.local.CatalogSeed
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
    @Composable private fun Screen(vm: ScannerViewModel, exit: () -> Unit = {}) {
        ScannerScreen(vm, CatalogSeed.items, null, "Casual Outing", "Casual", exit, {}, {}, {}, {}, {})
    }
    @Test fun aDeniedCameraPermissionOffersRecoveryAndGalleryAlternative() {
        val vm = scanner()
        compose.setContent { FitMeTheme(false) { Screen(vm) } }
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
    @Test fun galleryPickerDeliversActualImageToPreview() {
        val vm = scanner()
        val context = compose.activity
        val provider = context.contentResolver
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val uri = provider.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,"fitme-outfit-${System.currentTimeMillis()}.jpg")
            put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
            put(MediaStore.Images.Media.DATE_TAKEN,System.currentTimeMillis())
        })!!
        try {
            instrumentation.context.assets.open("outfits/dress.jpg").use { input ->
                provider.openOutputStream(uri)!!.use { input.copyTo(it) }
            }
            compose.setContent { FitMeTheme(false) { Screen(vm) } }
            compose.onNodeWithText("Choose from gallery").performClick()
            val automation = instrumentation.uiAutomation
            fun photo(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
                if (node == null) return null
                if (listOf("icon_thumbnail","image_thumbnail","thumbnail").any { node.viewIdResourceName?.endsWith("/$it") == true } ||
                    node.contentDescription?.toString()?.contains("Photo taken",true) == true) return node
                for (i in 0 until node.childCount) photo(node.getChild(i))?.let { return it }
                return null
            }
            compose.waitUntil(20_000) { photo(automation.rootInActiveWindow) != null }
            var target = photo(automation.rootInActiveWindow)
            while (target != null && !target.isClickable) target = target.parent
            assertTrue(target?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true)
            // Some system pickers confirm the selection in a second sheet.
            fun confirmSelection(): AccessibilityNodeInfo? {
                val root = automation.rootInActiveWindow ?: return null
                if (root.packageName == context.packageName) return null
                return listOf("Done", "Add", "Select").firstNotNullOfOrNull { label ->
                    val text = root.findAccessibilityNodeInfosByText(label)
                        .firstOrNull { it.text?.toString().equals(label, ignoreCase = true) }
                    generateSequence(text) { it.parent }.firstOrNull { it.isClickable && it.isEnabled }
                }
            }
            compose.waitUntil(20_000) { vm.state.value.photo != null || confirmSelection() != null }
            if (vm.state.value.photo == null) confirmSelection()?.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            compose.waitUntil(20_000) { vm.state.value.photo != null }
            compose.onNodeWithText("Analyze Outfit").assertExists()
            assertNull(vm.state.value.record)
        } finally { provider.delete(uri,null,null); compose.runOnIdle { vm.newScan() } }
    }
    @Test fun previewCropCanBeCancelledOrAppliedBeforeAnalysis() {
        val vm = scanner()
        compose.setContent { FitMeTheme(false) { Screen(vm) } }
        compose.runOnIdle {
            vm.acceptPhoto(android.net.Uri.parse("android.resource://${compose.activity.packageName}/${com.fitme.app.R.drawable.clothing_001}"))
        }
        compose.waitUntil(15_000) { vm.state.value.photo != null && !vm.state.value.busy }
        val original = vm.state.value.photo!!
        fun width(file: java.io.File): Int {
            val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
            android.graphics.BitmapFactory.decodeFile(file.path, bounds)
            return bounds.outWidth
        }
        val originalWidth = width(original)
        fun openCrop() {
            compose.onNode(hasScrollAction()).performScrollToNode(hasText("Crop photo"))
            compose.onNodeWithText("Crop photo").performClick()
        }
        openCrop()
        compose.onNodeWithText("Cancel").performClick()
        assertEquals(original, vm.state.value.photo)
        openCrop()
        compose.onNodeWithContentDescription("Horizontal crop").performScrollTo().performTouchInput {
            click(androidx.compose.ui.geometry.Offset(width * .25f, centerY))
        }
        compose.onNodeWithText("Apply crop").assertIsEnabled().performClick()
        compose.waitUntil(15_000) { vm.state.value.photo != original && !vm.state.value.busy }
        val cropped = vm.state.value.photo!!
        assertTrue(width(cropped) in 1 until originalWidth)
        assertFalse(original.exists())
        compose.onNodeWithText("Analyze Outfit").assertExists()
        compose.runOnIdle { vm.newScan() }
        assertFalse(cropped.exists())
    }

    @Test fun systemBackClearsThePhotoAndExitsScanner() {
        val vm = scanner(); var exited = false
        compose.setContent { FitMeTheme(false) { Screen(vm) { exited = true } } }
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
        val vm = scanner()
        compose.setContent { FitMeTheme(false) { Screen(vm) } }
        compose.waitUntil(20_000) { compose.onAllNodesWithText("Capture outfit").fetchSemanticsNodes().isNotEmpty() }
        compose.waitUntil(20_000) { runCatching { compose.onNodeWithText("Capture outfit").assertIsEnabled(); true }.getOrDefault(false) }
        compose.onNodeWithText("Capture outfit").performClick()
        compose.waitUntil(20_000) { vm.state.value.photo != null }
        assertTrue(vm.state.value.photo!!.exists()); assertTrue(vm.state.value.photo!!.length() <= 1_500_000)
        compose.runOnIdle { vm.newScan() }
    }
}
