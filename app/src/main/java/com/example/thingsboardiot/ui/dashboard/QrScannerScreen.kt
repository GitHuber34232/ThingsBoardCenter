package com.example.thingsboardiot.ui.dashboard

import android.Manifest
import android.graphics.Rect
import android.graphics.RectF
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

@Composable
internal fun QrScannerScreen(
    modifier: Modifier = Modifier,
    scanError: String?,
    onQrDetected: (String) -> Boolean
) {
    val context = LocalContext.current
    var hasPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Вхід через QR-код", style = MaterialTheme.typography.titleLarge)
        Text(
            "Наведіть камеру на QR-код з параметрами ThingsBoard.",
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        if (scanError != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Text(
                    text = scanError,
                    modifier = Modifier.padding(16.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer
                )
            }
        }

        if (hasPermission) {
            CameraQrPreview(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(420.dp),
                onQrDetected = onQrDetected
            )
        } else {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Без дозволу на камеру сканер недоступний.")
                    Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                        Text("Надати доступ до камери")
                    }
                }
            }
        }
    }
}

@Composable
private fun CameraQrPreview(
    modifier: Modifier = Modifier,
    onQrDetected: (String) -> Boolean
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember { PreviewView(context) }
    var detectedBounds by remember { mutableStateOf<RectF?>(null) }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build()
        )
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    var isHandlingDetection by remember { mutableStateOf(false) }

    DisposableEffect(Unit) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            previewView.scaleType = PreviewView.ScaleType.FIT_CENTER
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()

            analysis.setAnalyzer(executor) { imageProxy ->
                val mediaImage = imageProxy.image
                if (mediaImage == null || isHandlingDetection) {
                    imageProxy.close()
                    return@setAnalyzer
                }

                val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val detectedBarcode = barcodes.firstOrNull { barcode ->
                            barcode.rawValue?.isNotBlank() == true && barcode.boundingBox != null
                        }
                        detectedBounds = detectedBarcode?.boundingBox?.let { bounds ->
                            mapToPreviewBounds(
                                boundingBox = bounds,
                                previewWidth = previewView.width.toFloat(),
                                previewHeight = previewView.height.toFloat(),
                                imageWidth = imageProxy.width,
                                imageHeight = imageProxy.height,
                                rotationDegrees = imageProxy.imageInfo.rotationDegrees
                            )
                        }

                        val value = detectedBarcode?.rawValue?.takeIf(String::isNotBlank)
                        if (value != null) {
                            isHandlingDetection = true
                            val success = onQrDetected(value)
                            if (!success) {
                                isHandlingDetection = false
                            }
                        }
                    }
                    .addOnCompleteListener {
                        imageProxy.close()
                    }
            }

            val cameraProvider = cameraProviderFuture.get()
            cameraProvider.unbindAll()
            cameraProvider.bindToLifecycle(
                lifecycleOwner,
                CameraSelector.DEFAULT_BACK_CAMERA,
                preview,
                analysis
            )
        }

        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            runCatching { cameraProviderFuture.get().unbindAll() }
            scanner.close()
            executor.shutdown()
        }
    }

    Box(modifier = modifier) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { previewView }
        )

        detectedBounds?.let { bounds ->
            QrBoundingBoxOverlay(
                modifier = Modifier.fillMaxSize(),
                bounds = bounds
            )
        }
    }
}

@Composable
private fun QrBoundingBoxOverlay(modifier: Modifier = Modifier, bounds: RectF) {
    Canvas(modifier = modifier) {
        val strokeWidth = 6.dp.toPx()
        drawRect(
            color = Color(0xFF00C853),
            topLeft = Offset(bounds.left, bounds.top),
            size = Size(bounds.width(), bounds.height()),
            style = Stroke(width = strokeWidth)
        )

        val corner = 28.dp.toPx()
        val color = Color(0xFF00E676)

        drawLine(color, Offset(bounds.left, bounds.top), Offset(bounds.left + corner, bounds.top), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.left, bounds.top), Offset(bounds.left, bounds.top + corner), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.right, bounds.top), Offset(bounds.right - corner, bounds.top), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.right, bounds.top), Offset(bounds.right, bounds.top + corner), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.left, bounds.bottom), Offset(bounds.left + corner, bounds.bottom), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.left, bounds.bottom), Offset(bounds.left, bounds.bottom - corner), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.right, bounds.bottom), Offset(bounds.right - corner, bounds.bottom), strokeWidth, cap = StrokeCap.Round)
        drawLine(color, Offset(bounds.right, bounds.bottom), Offset(bounds.right, bounds.bottom - corner), strokeWidth, cap = StrokeCap.Round)
    }
}

private fun mapToPreviewBounds(
    boundingBox: Rect,
    previewWidth: Float,
    previewHeight: Float,
    imageWidth: Int,
    imageHeight: Int,
    rotationDegrees: Int
): RectF {
    val sourceWidth = if (rotationDegrees == 90 || rotationDegrees == 270) imageHeight.toFloat() else imageWidth.toFloat()
    val sourceHeight = if (rotationDegrees == 90 || rotationDegrees == 270) imageWidth.toFloat() else imageHeight.toFloat()
    val scale = minOf(previewWidth / sourceWidth, previewHeight / sourceHeight)
    val offsetX = (previewWidth - sourceWidth * scale) / 2f
    val offsetY = (previewHeight - sourceHeight * scale) / 2f

    val left = offsetX + boundingBox.left * scale
    val top = offsetY + boundingBox.top * scale
    val right = offsetX + boundingBox.right * scale
    val bottom = offsetY + boundingBox.bottom * scale
    return RectF(left, top, right, bottom)
}