package com.tertiaryinfotech.passportphoto.ui

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview as CameraPreview
import androidx.camera.core.ZoomState
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Observer
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.tertiaryinfotech.passportphoto.CaptureGuidance
import com.tertiaryinfotech.passportphoto.LiveFaceCoach
import java.util.Locale
import java.util.concurrent.Executors
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.math.abs

/** Full-screen camera with an oval head-positioning guide (front camera by default). */
@Composable
fun CameraScreen(
    onCapture: (Bitmap) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current

    var hasPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDenied by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
        permissionDenied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) permissionLauncher.launch(Manifest.permission.CAMERA)
    }

    var useFrontCamera by remember { mutableStateOf(true) }
    val imageCapture = remember {
        ImageCapture.Builder()
            .setCaptureMode(ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY)
            .build()
    }
    val previewView = remember { PreviewView(context) }

    // Live pose coaching from preview frames (on-device, frames are not stored).
    var guidance by remember { mutableStateOf(CaptureGuidance.INITIAL) }
    val faceDetector = remember {
        FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .build()
        )
    }
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val analysis = remember {
        ImageAnalysis.Builder()
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build()
            .also { it.setAnalyzer(analysisExecutor, LiveFaceCoach(faceDetector) { g -> guidance = g }) }
    }
    var cameraProvider by remember { mutableStateOf<ProcessCameraProvider?>(null) }
    var boundCamera by remember { mutableStateOf<Camera?>(null) }
    var zoomRatio by remember { mutableFloatStateOf(1f) }
    var minZoom by remember { mutableFloatStateOf(1f) }
    var maxZoom by remember { mutableFloatStateOf(1f) }
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

    fun applyZoom(target: Float) {
        val cam = boundCamera ?: return
        val state = cam.cameraInfo.zoomState.value
        val lo = state?.minZoomRatio ?: minZoom
        val hi = state?.maxZoomRatio ?: maxZoom
        val clamped = target.coerceIn(lo, hi)
        cam.cameraControl.setZoomRatio(clamped)
    }

    // (Re)bind the camera whenever permission or lens direction changes.
    LaunchedEffect(hasPermission, useFrontCamera) {
        if (!hasPermission) return@LaunchedEffect
        val provider = cameraProvider ?: run {
            val future = ProcessCameraProvider.getInstance(context)
            suspendCancellableCoroutine<ProcessCameraProvider> { cont ->
                future.addListener(
                    { cont.resume(future.get()) },
                    ContextCompat.getMainExecutor(context)
                )
            }
        }.also { cameraProvider = it }

        val preview = CameraPreview.Builder().build().apply {
            surfaceProvider = previewView.surfaceProvider
        }
        val selector = if (useFrontCamera) {
            CameraSelector.DEFAULT_FRONT_CAMERA
        } else {
            CameraSelector.DEFAULT_BACK_CAMERA
        }
        try {
            provider.unbindAll()
            boundCamera = try {
                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture, analysis)
            } catch (_: Exception) {
                // Some devices cannot run three use cases at once: drop the live coach.
                provider.unbindAll()
                provider.bindToLifecycle(lifecycleOwner, selector, preview, imageCapture)
            }
        } catch (_: Exception) {
            // Device without the requested lens; fall back to whatever binds.
            boundCamera = null
        }
    }

    // Observe the active lens's zoom range and reset zoom to 1× on lens switch.
    DisposableEffect(boundCamera) {
        val cam = boundCamera
        if (cam == null) {
            minZoom = 1f
            maxZoom = 1f
            zoomRatio = 1f
            onDispose {}
        } else {
            val liveData = cam.cameraInfo.zoomState
            val initial = liveData.value
            if (initial != null) {
                minZoom = initial.minZoomRatio
                maxZoom = initial.maxZoomRatio
                val defaultZoom = 1f.coerceIn(initial.minZoomRatio, initial.maxZoomRatio)
                cam.cameraControl.setZoomRatio(defaultZoom)
                zoomRatio = defaultZoom
            }
            val observer = Observer<ZoomState> { state ->
                minZoom = state.minZoomRatio
                maxZoom = state.maxZoomRatio
                zoomRatio = state.zoomRatio
            }
            liveData.observe(lifecycleOwner, observer)
            onDispose { liveData.removeObserver(observer) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            boundCamera = null
            cameraProvider?.unbindAll()
            analysis.clearAnalyzer()
            analysisExecutor.shutdown()
            faceDetector.close()
        }
    }

    val currentZoomRatio by rememberUpdatedState(zoomRatio)

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (hasPermission) {
            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(boundCamera) {
                        detectTransformGestures { _, _, gestureZoom, _ ->
                            if (gestureZoom != 1f) {
                                val base = boundCamera?.cameraInfo?.zoomState?.value?.zoomRatio ?: currentZoomRatio
                                applyZoom(base * gestureZoom)
                            }
                        }
                    }
            ) {
                AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
                OvalGuide(ready = guidance.ready)
            }
        } else {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(
                    if (permissionDenied)
                        "Camera access is needed to take your passport photo. Enable it in Settings, or choose a photo from your library instead."
                    else
                        "Requesting camera access…",
                    color = Color.White,
                    textAlign = TextAlign.Center,
                )
            }
        }

        // Top bar: close + flip.
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Filled.Close, contentDescription = "Close camera", tint = Color.White)
            }
            IconButton(onClick = { useFrontCamera = !useFrontCamera }) {
                Icon(Icons.Filled.Cameraswitch, contentDescription = "Switch camera", tint = Color.White)
            }
        }

        // Bottom: hint + shutter.
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                if (hasPermission) guidance.message else "Position your head inside the oval",
                color = Color.White,
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .background(
                        if (guidance.ready) Brand.Pass.copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.45f),
                        RoundedCornerShape(50),
                    )
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite },
            )
            if (hasPermission && maxZoom > minZoom + 0.05f) {
                ZoomControls(
                    zoomRatio = zoomRatio,
                    minZoom = minZoom,
                    maxZoom = maxZoom,
                    onSelectZoom = ::applyZoom,
                )
            }
            if (hasPermission) {
                ShutterButton {
                    imageCapture.takePicture(
                        ContextCompat.getMainExecutor(context),
                        object : ImageCapture.OnImageCapturedCallback() {
                            override fun onCaptureSuccess(image: ImageProxy) {
                                val bitmap = image.toUprightBitmap()
                                image.close()
                                if (bitmap != null) onCapture(bitmap)
                            }

                            override fun onError(exception: ImageCaptureException) {
                                // Keep the camera open; the user can try again.
                            }
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun ZoomControls(
    zoomRatio: Float,
    minZoom: Float,
    maxZoom: Float,
    onSelectZoom: (Float) -> Unit,
) {
    val presets = remember(minZoom, maxZoom) {
        val candidates = listOf(1f, 1.5f, 2f, 3f).filter { it in minZoom..maxZoom }
        if (candidates.size >= 2) candidates else listOf(minZoom, maxZoom)
    }
    val closestPreset = presets.minByOrNull { abs(it - zoomRatio) }
    val matchedPreset = closestPreset?.takeIf { abs(it - zoomRatio) <= 0.15f }

    Row(
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(50))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        presets.forEach { preset ->
            val selected = preset == matchedPreset
            val label = if (abs(preset - preset.toInt()) < 0.05f) {
                "${preset.toInt()}×"
            } else {
                String.format(Locale.US, "%.1f×", preset)
            }
            Text(
                text = label,
                color = if (selected) Color.Black else Color.White,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(if (selected) Color.White else Color.Transparent)
                    .clickable { onSelectZoom(preset) }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        if (matchedPreset == null) {
            Text(
                text = String.format(Locale.US, "%.1f×", zoomRatio),
                color = Color.Black,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.9f))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
    }
}

@Composable
private fun ShutterButton(onClick: () -> Unit) {
    Button(
        onClick = onClick,
        shape = CircleShape,
        modifier = Modifier
            .size(76.dp)
            .border(4.dp, Color.White, CircleShape),
        colors = androidx.compose.material3.ButtonDefaults.buttonColors(
            containerColor = Color.White.copy(alpha = 0.9f)
        ),
        content = {},
    )
}

/** Dimmed overlay with a clear oval where the head should go. */
@Composable
private fun OvalGuide(ready: Boolean) {
    Canvas(Modifier.fillMaxSize()) {
        val ovalWidth = size.width * 0.62f
        val ovalHeight = ovalWidth * 1.3f
        val topLeft = Offset((size.width - ovalWidth) / 2, size.height * 0.18f)
        drawOval(
            color = if (ready) Brand.Pass else Color.White,
            topLeft = topLeft,
            size = Size(ovalWidth, ovalHeight),
            style = Stroke(width = if (ready) 5.dp.toPx() else 3.dp.toPx()),
        )
    }
}

/** Converts a captured JPEG frame to an upright bitmap (rotation applied). */
private fun ImageProxy.toUprightBitmap(): Bitmap? {
    return try {
        val buffer = planes[0].buffer
        val bytes = ByteArray(buffer.remaining())
        buffer.get(bytes)
        val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size) ?: return null
        val rotation = imageInfo.rotationDegrees
        if (rotation == 0) {
            bitmap
        } else {
            val matrix = android.graphics.Matrix().apply { postRotate(rotation.toFloat()) }
            Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        }
    } catch (_: Exception) {
        null
    }
}
