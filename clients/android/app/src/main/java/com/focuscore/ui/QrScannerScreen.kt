package com.focuscore.ui

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings as AndroidSettings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.compose.CameraXViewfinder
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.Preview
import androidx.camera.core.SurfaceRequest
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.viewfinder.core.ImplementationMode
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.focuscore.data.PairingParseResult
import com.focuscore.data.PairingPayload
import com.focuscore.data.PairingUriParser
import com.focuscore.ui.theme.FocusColors
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.ChecksumException
import com.google.zxing.DecodeHintType
import com.google.zxing.FormatException
import com.google.zxing.NotFoundException
import com.google.zxing.PlanarYUVLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import kotlinx.coroutines.delay
import java.util.concurrent.Executors

internal object QrCodeDecoder {
    private val decodeHints = mapOf(
        DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
        DecodeHintType.TRY_HARDER to true,
    )

    fun decodeLuminance(yData: ByteArray, width: Int, height: Int): String? {
        if (width <= 0 || height <= 0 || yData.size < width * height) return null
        val source = PlanarYUVLuminanceSource(yData, width, height, 0, 0, width, height, false)
        val bitmap = BinaryBitmap(HybridBinarizer(source))
        val reader = QRCodeReader()
        return try {
            try {
                reader.decode(bitmap, decodeHints).text
            } catch (_: NotFoundException) {
                reader.reset()
                // Support inverted QR codes (e.g. dark blocks rendered on a light terminal).
                bitmap.blackMatrix.flip()
                reader.decode(bitmap, decodeHints).text
            }
        } catch (_: NotFoundException) {
            null
        } catch (_: ChecksumException) {
            null
        } catch (_: FormatException) {
            null
        } finally {
            reader.reset()
        }
    }
}

private class QrPairingAnalyzer(
    private val onPaired: (PairingPayload) -> Unit,
    private val onInvalidQr: (String) -> Unit,
) : ImageAnalysis.Analyzer {

    private val mainHandler = Handler(Looper.getMainLooper())

    @Volatile
    private var completed = false
    private var lastAttemptMs = 0L
    private var lastInvalidRaw: String? = null
    private var lastErrorEmitMs = 0L

    override fun analyze(imageProxy: ImageProxy) {
        try {
            if (completed) return
            val now = SystemClock.elapsedRealtime()
            if (now - lastAttemptMs < 150L) return
            lastAttemptMs = now

            val yData = extractLuminanceBytes(imageProxy) ?: return
            val text = QrCodeDecoder.decodeLuminance(yData, imageProxy.width, imageProxy.height) ?: return

            when (val result = PairingUriParser.parse(text)) {
                is PairingParseResult.Success -> {
                    completed = true
                    mainHandler.post { onPaired(result.payload) }
                }
                is PairingParseResult.Error -> {
                    if (text != lastInvalidRaw || now - lastErrorEmitMs >= 1500L) {
                        lastInvalidRaw = text
                        lastErrorEmitMs = now
                        mainHandler.post { onInvalidQr(result.message) }
                    }
                }
            }
        } finally {
            imageProxy.close()
        }
    }

    private fun extractLuminanceBytes(imageProxy: ImageProxy): ByteArray? {
        val plane = imageProxy.planes.firstOrNull() ?: return null
        val width = imageProxy.width
        val height = imageProxy.height
        if (width <= 0 || height <= 0) return null

        val buffer = plane.buffer.duplicate()
        buffer.rewind()
        val rowStride = plane.rowStride
        val pixelStride = plane.pixelStride
        val out = ByteArray(width * height)

        if (pixelStride == 1 && rowStride == width && buffer.remaining() >= out.size) {
            buffer.get(out)
            return out
        }

        val rowBytes = ByteArray(rowStride)
        for (row in 0 until height) {
            val rowStart = row * rowStride
            if (rowStart >= buffer.limit()) break
            buffer.position(rowStart)
            val available = minOf(rowStride, buffer.remaining())
            buffer.get(rowBytes, 0, available)
            if (pixelStride == 1) {
                val copyLen = minOf(width, available)
                System.arraycopy(rowBytes, 0, out, row * width, copyLen)
            } else {
                for (col in 0 until width) {
                    val idx = col * pixelStride
                    if (idx < available) {
                        out[row * width + col] = rowBytes[idx]
                    }
                }
            }
        }
        return out
    }
}

@Composable
fun QrScannerScreen(
    onPaired: (PairingPayload) -> Unit,
    onCancel: () -> Unit,
) {
    BackHandler(onBack = onCancel)

    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED

    var hasCameraPermission by remember { mutableStateOf(checkCameraPermission()) }
    var permissionDenied by remember { mutableStateOf(false) }
    var requestedPermission by remember { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        hasCameraPermission = granted
        permissionDenied = !granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !requestedPermission) {
            requestedPermission = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = checkCameraPermission()
                hasCameraPermission = granted
                if (granted) permissionDenied = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (!hasCameraPermission) {
        val activity = remember(context) { context.findActivity() }
        val showSettingsHint = permissionDenied &&
            activity != null &&
            !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.CAMERA)

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .safeDrawingPadding()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Card(
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Column(
                    modifier = Modifier.padding(22.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "Camera permission needed",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = if (showSettingsHint) {
                            "Camera access is blocked. Open FocusCore app settings to enable Camera permission, or cancel to enter your server details manually."
                        } else {
                            "FocusCore needs camera access to scan the QR code printed by fcs pair."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                if (showSettingsHint) {
                                    val intent = Intent(
                                        AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                        Uri.fromParts("package", context.packageName, null),
                                    )
                                    runCatching { context.startActivity(intent) }
                                } else {
                                    permissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            },
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Text(if (showSettingsHint) "Open settings" else "Allow camera")
                        }
                        if (showSettingsHint) {
                            OutlinedButton(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(8.dp),
                            ) {
                                Text("Retry")
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        TextButton(onClick = onCancel) {
                            Text("Cancel")
                        }
                    }
                }
            }
        }
        return
    }

    var surfaceRequest by remember { mutableStateOf<SurfaceRequest?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    var inlineError by remember { mutableStateOf<String?>(null) }
    var inlineErrorSeq by remember { mutableIntStateOf(0) }
    var handledResult by remember { mutableStateOf(false) }

    LaunchedEffect(inlineErrorSeq) {
        if (inlineError != null) {
            delay(4000)
            inlineError = null
        }
    }

    val analysisExecutor = remember { Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analysisExecutor.shutdown() }
    }

    val analyzer = remember {
        QrPairingAnalyzer(
            onPaired = { payload ->
                if (!handledResult) {
                    handledResult = true
                    onPaired(payload)
                }
            },
            onInvalidQr = { message ->
                if (!handledResult) {
                    inlineError = message
                    inlineErrorSeq += 1
                }
            },
        )
    }

    DisposableEffect(lifecycleOwner) {
        var boundProvider: ProcessCameraProvider? = null
        var disposed = false
        val providerFuture = ProcessCameraProvider.getInstance(context)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        providerFuture.addListener(
            {
                if (disposed) return@addListener
                if (lifecycleOwner.lifecycle.currentState == Lifecycle.State.DESTROYED) return@addListener
                try {
                    val provider = providerFuture.get()
                    boundProvider = provider

                    val preview = Preview.Builder().build().apply {
                        setSurfaceProvider { request -> surfaceRequest = request }
                    }
                    val analysis = ImageAnalysis.Builder()
                        .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                        .build()
                        .apply {
                            setAnalyzer(analysisExecutor, analyzer)
                        }

                    provider.unbindAll()
                    provider.bindToLifecycle(
                        lifecycleOwner,
                        CameraSelector.DEFAULT_BACK_CAMERA,
                        preview,
                        analysis,
                    )
                    cameraError = null
                } catch (e: Exception) {
                    cameraError = e.message?.takeIf { it.isNotBlank() } ?: "Could not start camera preview."
                }
            },
            mainExecutor,
        )

        onDispose {
            disposed = true
            surfaceRequest = null
            runCatching { boundProvider?.unbindAll() }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        surfaceRequest?.let { request ->
            CameraXViewfinder(
                surfaceRequest = request,
                implementationMode = ImplementationMode.EMBEDDED,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FilledTonalIconButton(
                    onClick = onCancel,
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.55f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Cancel")
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Scan pairing QR",
                    style = MaterialTheme.typography.titleLarge,
                    color = Color.White,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = onCancel) {
                    Text("Cancel", color = Color.White)
                }
            }

            Spacer(Modifier.weight(1f))

            if (cameraError != null) {
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.widthIn(max = 380.dp),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "Camera unavailable",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = cameraError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                        Button(onClick = onCancel, shape = RoundedCornerShape(8.dp)) {
                            Text("Back to Settings")
                        }
                    }
                }
            } else {
                Box(
                    modifier = Modifier
                        .size(240.dp)
                        .border(
                            width = 2.dp,
                            color = if (inlineError != null) FocusColors.errorAccent() else Color.White.copy(alpha = 0.88f),
                            shape = RoundedCornerShape(20.dp),
                        ),
                )
            }

            Spacer(Modifier.weight(1f))

            if (inlineError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = FocusColors.errorSoft(),
                    border = BorderStroke(1.dp, FocusColors.errorAccent().copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 420.dp),
                ) {
                    Text(
                        text = inlineError!!,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = FocusColors.errorAccent(),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                }
                Spacer(Modifier.height(10.dp))
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 420.dp),
            ) {
                Text(
                    text = "Point the camera at the QR code shown by fcs pair",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                )
            }
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
