package com.nakarat.beta.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import com.nakarat.beta.NakaratViewModel
import com.nakarat.beta.data.ScanError
import com.nakarat.beta.ui.LocalCopy
import com.nakarat.beta.ui.components.CircleIconButton
import com.nakarat.beta.ui.components.PrimaryButton
import com.nakarat.beta.ui.components.SecondaryButton
import com.nakarat.beta.ui.components.StatusPill
import com.nakarat.beta.ui.components.ViewfinderCorners
import com.nakarat.beta.ui.theme.BorderSubtle
import com.nakarat.beta.ui.theme.Poppins
import com.nakarat.beta.ui.theme.PrimaryText
import com.nakarat.beta.ui.theme.SecondarySurface
import com.nakarat.beta.ui.theme.SecondaryText
import com.nakarat.beta.ui.theme.WarmAmber
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

@Composable
fun ScannerScreen(
    viewModel: NakaratViewModel,
    connected: Boolean,
    demo: Boolean,
    resolving: Boolean,
    scanConfirmed: Boolean,
    error: ScanError?,
    showNoDevice: Boolean,
    onClose: () -> Unit,
    onTrackReady: () -> Unit,
) {
    val copy = LocalCopy.current
    val context = LocalContext.current
    val view = LocalView.current
    LaunchedEffect(scanConfirmed) {
        if (scanConfirmed) {
            view.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM)
        }
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    var torchOn by remember { mutableStateOf(false) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    var cameraGranted by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED,
        )
    }
    var permissionAsked by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        cameraGranted = granted
        permissionAsked = true
    }

    LaunchedEffect(Unit) {
        if (!cameraGranted) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    Box(Modifier.fillMaxSize().background(Color(0xFF0E0C15))) {
        if (cameraGranted) {
            CameraPreview(
                lifecycleOwner = lifecycleOwner,
                torchOn = torchOn,
                onCameraReady = { camera = it },
                onBarcode = { raw -> viewModel.onQrScanned(raw, onTrackReady) },
            )
            Box(Modifier.fillMaxSize().background(Color(0x660E0C15)))
        }

        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp),
        ) {
            Box(Modifier.fillMaxSize()) {
                StatusPill(
                    text = when {
                        demo -> copy.demoMode
                        connected -> copy.spotifyConnected
                        else -> copy.spotifyPillOff
                    },
                    active = connected || demo,
                    modifier = Modifier.align(Alignment.TopStart),
                )
                CircleIconButton(onClose, Modifier.align(Alignment.TopEnd)) {
                    Icon(Icons.Filled.Close, contentDescription = copy.close, tint = PrimaryText)
                }
                Box(Modifier.align(Alignment.Center), contentAlignment = Alignment.Center) {
                    if (scanConfirmed) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = null,
                            tint = com.nakarat.beta.ui.theme.BosphorusTeal,
                            modifier = Modifier.size(72.dp),
                        )
                    } else {
                        ViewfinderCorners(size = 250.dp)
                        QrCardGlyph()
                    }
                }
                Text(
                    text = when {
                        scanConfirmed -> ""
                        resolving -> copy.resolving
                        !cameraGranted && permissionAsked -> copy.cameraDenied
                        else -> copy.scanBackOfCard
                    },
                    color = PrimaryText,
                    fontFamily = Poppins,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 108.dp),
                )
                if (!cameraGranted && permissionAsked) {
                    Column(
                        Modifier
                            .align(Alignment.Center)
                            .padding(top = 220.dp)
                            .padding(horizontal = 12.dp),
                    ) {
                        PrimaryButton(copy.allowCamera, onClick = {
                            permissionLauncher.launch(Manifest.permission.CAMERA)
                        })
                        Spacer(Modifier.height(8.dp))
                        SecondaryButton(copy.openSettings, onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                },
                            )
                        })
                    }
                }
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    CircleIconButton({
                        torchOn = !torchOn
                        camera?.cameraControl?.enableTorch(torchOn)
                    }) {
                        Icon(
                            Icons.Filled.FlashOn,
                            contentDescription = copy.flash,
                            tint = WarmAmber,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(copy.flash, color = SecondaryText, fontFamily = Poppins, fontSize = 12.sp)
                }
            }
        }
    }

    if (error != null) {
        val message = when (error) {
            ScanError.UNREADABLE -> copy.unreadableQr
            ScanError.SHORT_URL_FAILED -> copy.shortUrlFailed
            ScanError.NO_DEVICE -> copy.noDeviceMessage
            ScanError.SPOTIFY_PREMIUM -> copy.premiumRequired
            ScanError.SPOTIFY_AUTH -> copy.authFailed
            ScanError.PLAYBACK_FAILED -> copy.playbackFailed
            ScanError.NEED_SPOTIFY -> copy.needSpotify
            ScanError.OFFLINE -> copy.offline
            ScanError.SPOTIFY_MISSING -> copy.spotifyMissing
        }
        AlertDialog(
            onDismissRequest = viewModel::clearScanError,
            text = { Text(message, fontFamily = Poppins, color = PrimaryText) },
            confirmButton = {
                TextButton(onClick = viewModel::clearScanError) { Text(copy.ok) }
            },
            containerColor = Color(0xFF191625),
        )
    }
}

@Composable
private fun QrCardGlyph() {
    Box(
        Modifier
            .size(118.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(Color(0xCC242034))
            .border(1.dp, BorderSubtle, RoundedCornerShape(18.dp))
            .padding(16.dp),
    ) {
        Column(Modifier.fillMaxSize(), verticalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween) {
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            ) {
                QrBlock()
                QrBlock()
            }
            androidx.compose.foundation.layout.Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
            ) {
                QrBlock()
                Box(
                    Modifier
                        .size(28.dp)
                        .border(1.5.dp, SecondaryText.copy(alpha = 0.7f), RoundedCornerShape(6.dp)),
                )
            }
        }
        Box(
            Modifier
                .align(Alignment.Center)
                .fillMaxSize()
                .padding(horizontal = 4.dp),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(
                        androidx.compose.ui.graphics.Brush.horizontalGradient(
                            listOf(Color(0xFFE63956), WarmAmber),
                        ),
                    ),
            )
        }
    }
}

@Composable
private fun QrBlock() {
    Box(
        Modifier
            .size(28.dp)
            .border(1.6.dp, SecondaryText.copy(alpha = 0.75f), RoundedCornerShape(6.dp)),
    )
}

@Composable
private fun CameraPreview(
    lifecycleOwner: androidx.lifecycle.LifecycleOwner,
    torchOn: Boolean,
    onCameraReady: (Camera) -> Unit,
    onBarcode: (String) -> Unit,
) {
    val context = LocalContext.current
    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    val scanner = remember {
        BarcodeScanning.getClient(
            BarcodeScannerOptions.Builder()
                .setBarcodeFormats(Barcode.FORMAT_QR_CODE)
                .build(),
        )
    }
    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val accepting = remember { AtomicBoolean(false) }
    val openedAt = remember { android.os.SystemClock.elapsedRealtime() }

    DisposableEffect(lifecycleOwner) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)
        val listener = Runnable {
            val cameraProvider = cameraProviderFuture.get()
            val preview = Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val analysis = ImageAnalysis.Builder()
                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                .build()
            analysis.setAnalyzer(analysisExecutor) { imageProxy ->
                val mediaImage = imageProxy.image
                if (mediaImage == null) {
                    imageProxy.close()
                    return@setAnalyzer
                }
                val image = InputImage.fromMediaImage(mediaImage, imageProxy.imageInfo.rotationDegrees)
                scanner.process(image)
                    .addOnSuccessListener { barcodes ->
                        val raw = barcodes.firstOrNull { !it.rawValue.isNullOrBlank() }?.rawValue
                        val fresh = android.os.SystemClock.elapsedRealtime() - openedAt > 300L
                        if (!raw.isNullOrBlank() && accepting.get() && fresh) onBarcode(raw)
                    }
                    .addOnCompleteListener { imageProxy.close() }
            }
            try {
                cameraProvider.unbindAll()
                val cam = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis,
                )
                accepting.set(true)
                onCameraReady(cam)
                cam.cameraControl.enableTorch(torchOn)
            } catch (_: Exception) {
                accepting.set(false)
            }
        }
        cameraProviderFuture.addListener(listener, mainExecutor)
        onDispose {
            accepting.set(false)
            cameraProviderFuture.addListener(
                { runCatching { cameraProviderFuture.get().unbindAll() } },
                mainExecutor,
            )
            scanner.close()
            analysisExecutor.shutdown()
        }
    }

    AndroidView(factory = { previewView }, modifier = Modifier.fillMaxSize())
}
