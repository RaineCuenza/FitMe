package com.fitme.app.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.net.toUri
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import com.fitme.app.ui.wireframe.FitPageHeader
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fitme.app.ui.viewmodel.ScannerViewModel

@Composable
fun CameraScreen(vm: ScannerViewModel, onBack: () -> Unit, onHistory: () -> Unit = {}, onFavorites: () -> Unit = {}) {
    val alive = remember { java.util.concurrent.atomic.AtomicBoolean(true) }
    DisposableEffect(Unit) { onDispose { alive.set(false) } }
    val context = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) vm.acceptPhoto(uri)
    }
    var menu by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var torch by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    val owner = LocalLifecycleOwner.current
    var permitted by remember { mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) }
    var requested by remember { mutableStateOf(false) }
    androidx.lifecycle.compose.LifecycleResumeEffect(Unit) {
        permitted = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        onPauseOrDispose { }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permitted = it; requested = true }
    var front by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var capture by remember { mutableStateOf<ImageCapture?>(null) }
    var capturing by remember { mutableStateOf(false) }
    var canSwitch by remember { mutableStateOf(false) }
    val previewView = remember { PreviewView(context).apply { implementationMode = PreviewView.ImplementationMode.COMPATIBLE } }
    val executor = remember { ContextCompat.getMainExecutor(context) }
    DisposableEffect(permitted, front, owner, retry) {
        var disposed = false
        var provider: ProcessCameraProvider? = null
        var preview: Preview? = null
        var still: ImageCapture? = null
        if (permitted) {
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                if (!disposed) try {
                    val cameraProvider = future.get(); provider = cameraProvider
                    val selector = if (front) CameraSelector.DEFAULT_FRONT_CAMERA else CameraSelector.DEFAULT_BACK_CAMERA
                    if (!cameraProvider.hasCamera(selector) && cameraProvider.hasCamera(if (front) CameraSelector.DEFAULT_BACK_CAMERA else CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        front = !front
                        return@addListener
                    }
                    require(cameraProvider.hasCamera(selector)) { "This camera is unavailable. Try gallery upload." }
                    canSwitch = cameraProvider.hasCamera(CameraSelector.DEFAULT_FRONT_CAMERA) && cameraProvider.hasCamera(CameraSelector.DEFAULT_BACK_CAMERA)
                    preview = Preview.Builder().build().also { it.setSurfaceProvider(previewView.surfaceProvider) }
                    still = ImageCapture.Builder().setCaptureMode(ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY).build()
                    camera = cameraProvider.bindToLifecycle(owner, selector, preview, still)
                    capture = still; error = null
                } catch (_: Exception) { error = "Unable to start camera. Close other camera apps, retry, or upload a photo." }
            }, executor)
        }
        onDispose {
            disposed = true; capture = null; camera = null; torch = false; canSwitch = false
            val bound = listOfNotNull(preview, still).toTypedArray()
            if (bound.isNotEmpty()) provider?.unbind(*bound)
        }
    }
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        FitPageHeader("Outfit scanner", onBack = onBack, trailing = {
            Box {
                IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, "Scanner library") }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Scan history") }, onClick = { menu = false; onHistory() })
                    DropdownMenuItem(text = { Text("Shopping favorites") }, onClick = { menu = false; onFavorites() })
                }
            }
        })
        Text("Position your outfit inside the frame for the best scanning results.", style = MaterialTheme.typography.bodyMedium)
        if (!permitted) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Camera permission is needed only to take a photo. You can use gallery upload without granting it.")
            Button(onClick = { launcher.launch(Manifest.permission.CAMERA) }) { Text(if (requested) "Try permission again" else "Allow camera") }
            if (requested) TextButton(onClick = {
                context.startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:${context.packageName}".toUri()))
            }) { Text("Open app permissions") }
            }
        } else {
            Box(Modifier.weight(1f).fillMaxWidth().background(Color.Black)) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                Canvas(Modifier.fillMaxSize()) {
                    drawRoundRect(Color.White.copy(alpha = .85f), Offset(size.width * .16f, size.height * .06f),
                        Size(size.width * .68f, size.height * .88f), style = Stroke(2.dp.toPx()))
                }
                Text("Keep clothing and shoes inside the guide", color = Color.White,
                    modifier = Modifier.align(Alignment.BottomCenter).background(Color.Black.copy(alpha = .65f)).padding(12.dp))
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error); TextButton(onClick = { error = null; retry++ }) { Text("Retry camera") } }
            if (camera?.cameraInfo?.hasFlashUnit() == true) TextButton(onClick = {
                val enable = !torch
                val request = camera?.cameraControl?.enableTorch(enable)
                request?.addListener({ if (alive.get()) try { request.get(); torch = enable }
                    catch (_: Exception) { error = "Flashlight unavailable." } }, executor)
            }) { Text(if (torch) "Turn flashlight off" else "Turn flashlight on") }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(onClick = { front = !front }, enabled = canSwitch && !capturing) { Text("Switch camera") }
                Button(onClick = {
                    val camera = capture ?: return@Button
                    capturing = true
                    camera.targetRotation = previewView.display?.rotation ?: android.view.Surface.ROTATION_0
                    val file = vm.images.newCapture()
                    camera.takePicture(ImageCapture.OutputFileOptions.Builder(file).build(), executor,
                        object : ImageCapture.OnImageSavedCallback {
                            override fun onImageSaved(result: ImageCapture.OutputFileResults) { if (!alive.get()) { file.delete(); return }; capturing = false; vm.acceptPhoto(Uri.fromFile(file), file) }
                            override fun onError(exception: ImageCaptureException) { file.delete(); if (alive.get()) { capturing = false; error = "Photo could not be captured. Try again." } }
                        })
                }, enabled = capture != null && !capturing) { Text(if (capturing) "Capturing…" else "Capture outfit") }
            }
        }
        OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = !capturing, onClick = {
            try { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
            catch (_: android.content.ActivityNotFoundException) { vm.showError("A gallery picker is unavailable on this device.") }
        }) { Text("Choose from gallery") }
    }
}
