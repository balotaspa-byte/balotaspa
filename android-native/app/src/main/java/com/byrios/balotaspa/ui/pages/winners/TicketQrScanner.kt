package com.byrios.balotaspa.ui.pages.winners

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.byrios.balotaspa.ui.Brand
import com.byrios.balotaspa.ui.Divider
import com.byrios.balotaspa.ui.LIcon
import com.byrios.balotaspa.ui.Tw
import com.byrios.balotaspa.ui.TwSize
import com.byrios.balotaspa.ui.WebClickable
import com.byrios.balotaspa.ui.WebModal
import com.byrios.balotaspa.ui.dashedBorder
import com.byrios.balotaspa.ui.webText
import com.google.zxing.BarcodeFormat
import com.google.zxing.BinaryBitmap
import com.google.zxing.DecodeHintType
import com.google.zxing.MultiFormatReader
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.ReaderException
import com.google.zxing.ResultPoint
import com.google.zxing.common.GlobalHistogramBinarizer
import com.google.zxing.common.HybridBinarizer
import com.journeyapps.barcodescanner.BarcodeCallback
import com.journeyapps.barcodescanner.BarcodeResult
import com.journeyapps.barcodescanner.BarcodeView
import com.journeyapps.barcodescanner.CameraPreview
import com.journeyapps.barcodescanner.DefaultDecoderFactory
import com.journeyapps.barcodescanner.camera.CenterCropStrategy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.composables.icons.lucide.R as LR

private enum class WinnersScanMode { CAMERA, IMAGE }

private const val WINNERS_PERMISSION_ERROR = "Permite el acceso a la cámara o selecciona una imagen del ticket."
private const val WINNERS_NO_CAMERA_ERROR = "No se encontró una cámara disponible. Puedes leer el QR desde una imagen."
private const val WINNERS_READ_ERROR = "No se pudo leer ese código QR."
private const val WINNERS_MAX_IMAGE_SIDE = 2048

private class WinnersQrNotFound : Exception(WINNERS_READ_ERROR)

private fun winnersScanErrorMessage(error: Throwable): String =
    error.message?.takeIf { it.isNotEmpty() } ?: WINNERS_READ_ERROR

/** Port of TicketQrScanner.tsx: native camera QR reader (ZXing) with an image fallback. */
@Composable
internal fun WinnersTicketQrScanner(onClose: () -> Unit, onDecode: suspend (String) -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentOnDecode by rememberUpdatedState(onDecode)
    val currentOnClose by rememberUpdatedState(onClose)

    var mode by remember { mutableStateOf(WinnersScanMode.CAMERA) }
    var cameraAttempt by remember { mutableIntStateOf(0) }
    var isProcessing by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    var scanning by remember { mutableStateOf(false) }
    val hasCameraHardware = remember { context.packageManager.hasSystemFeature(PackageManager.FEATURE_CAMERA_ANY) }
    var hasPermission by remember { mutableStateOf(winnersHasCameraPermission(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasPermission = granted
        if (granted) scanning = true else error = WINNERS_PERMISSION_ERROR
    }

    LaunchedEffect(mode, cameraAttempt) {
        if (mode != WinnersScanMode.CAMERA) return@LaunchedEffect
        when {
            !hasCameraHardware -> error = WINNERS_NO_CAMERA_ERROR
            winnersHasCameraPermission(context) -> {
                hasPermission = true
                scanning = true
            }
            else -> permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun handleDecoded(rawValue: String) {
        isProcessing = true
        error = null
        scope.launch {
            try {
                currentOnDecode(rawValue)
                currentOnClose()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (decodeError: Exception) {
                error = winnersScanErrorMessage(decodeError)
            } finally {
                isProcessing = false
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        isProcessing = true
        error = null
        scope.launch {
            try {
                val text = withContext(Dispatchers.Default) {
                    val bitmap = winnersLoadBitmap(context, uri) ?: throw WinnersQrNotFound()
                    winnersDecodeQr(bitmap) ?: throw WinnersQrNotFound()
                }
                currentOnDecode(text)
                currentOnClose()
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (imageError: Exception) {
                error = winnersScanErrorMessage(imageError)
            } finally {
                isProcessing = false
            }
        }
    }

    WebModal(
        onDismiss = onClose,
        dismissOnScrim = false,
        bottom = false,
        maxWidth = 384.dp,
        shape = RoundedCornerShape(16.dp),
        padding = PaddingValues(horizontal = 16.dp, vertical = 24.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(Modifier.weight(1f)) {
                Text("VERIFICAR TICKET", style = webText(TwSize.sm, FontWeight.Black, Color.White))
                Spacer(Modifier.height(4.dp))
                Text("Escanea el QR original del comprobante", style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400))
            }
            WebClickable(
                modifier = Modifier.clip(RoundedCornerShape(8.dp)).padding(8.dp),
                onClick = onClose,
            ) { LIcon(LR.drawable.lucide_ic_x, size = 18.dp, tint = Tw.slate300) }
        }
        Divider(Color.White.copy(alpha = 0.10f))
        Row(Modifier.fillMaxWidth().padding(8.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            WinnersScanTab(
                label = "Cámara",
                icon = LR.drawable.lucide_ic_camera,
                active = mode == WinnersScanMode.CAMERA,
                modifier = Modifier.weight(1f),
            ) {
                error = null
                mode = WinnersScanMode.CAMERA
            }
            WinnersScanTab(
                label = "Imagen",
                icon = LR.drawable.lucide_ic_file_image,
                active = mode == WinnersScanMode.IMAGE,
                modifier = Modifier.weight(1f),
            ) {
                error = null
                mode = WinnersScanMode.IMAGE
            }
        }
        Divider(Color.White.copy(alpha = 0.10f))
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (mode == WinnersScanMode.CAMERA) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.Black),
                ) {
                    if (hasPermission && hasCameraHardware) {
                        key(cameraAttempt) {
                            WinnersCameraView(
                                active = scanning,
                                onResult = { raw ->
                                    if (!isProcessing && scanning) {
                                        scanning = false
                                        handleDecoded(raw)
                                    }
                                },
                                onCameraError = {
                                    scanning = false
                                    error = WINNERS_NO_CAMERA_ERROR
                                },
                            )
                        }
                    }
                }
                Text(
                    "Centra el código QR dentro del recuadro.",
                    style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    val shape = RoundedCornerShape(12.dp)
                    WebClickable(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .border(1.dp, Color.White.copy(alpha = 0.10f), shape)
                            .padding(vertical = 10.dp),
                        onClick = {
                            error = null
                            cameraAttempt++
                        },
                    ) {
                        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
                            LIcon(LR.drawable.lucide_ic_rotate_ccw, size = 15.dp, tint = Color.White)
                            Spacer(Modifier.width(8.dp))
                            Text("Reintentar cámara", style = webText(TwSize.xs, FontWeight.Bold, Color.White))
                        }
                    }
                }
            } else {
                val shape = RoundedCornerShape(12.dp)
                WebClickable(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(4f / 3f)
                        .graphicsLayer { alpha = if (isProcessing) 0.5f else 1f }
                        .clip(shape)
                        .background(Color.White.copy(alpha = 0.03f))
                        .dashedBorder(Color.White.copy(alpha = 0.20f), 12.dp, strokeWidth = 1.dp, dash = 4.dp),
                    enabled = !isProcessing,
                    pressedScale = 1f,
                    onClick = { imagePicker.launch("image/*") },
                ) {
                    Column(
                        Modifier.align(Alignment.Center),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        if (isProcessing) {
                            val spin = rememberInfiniteTransition(label = "winnersSpin")
                            val angle by spin.animateFloat(
                                0f, 360f,
                                infiniteRepeatable(tween(1000, easing = LinearEasing)),
                                label = "winnersSpinAngle",
                            )
                            LIcon(LR.drawable.lucide_ic_loader_circle, Modifier.rotate(angle), 28.dp, Brand.primary)
                        } else {
                            LIcon(LR.drawable.lucide_ic_file_image, size = 28.dp, tint = Brand.primary)
                        }
                        Text("Elegir imagen del ticket", style = webText(TwSize.xs, FontWeight.Bold, Tw.slate200))
                    }
                }
                Text(
                    "Selecciona una foto o captura que contenga el QR completo.",
                    style = webText(TwSize.xs, FontWeight.Normal, Tw.slate400),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (isProcessing) {
                Text(
                    "Validando ticket...",
                    style = webText(TwSize.xs, FontWeight.Bold, Color.White),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            val message = error
            if (message != null) {
                val shape = RoundedCornerShape(8.dp)
                Text(
                    message,
                    style = webText(TwSize.xs, FontWeight.SemiBold, Tw.rose300),
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(shape)
                        .background(Tw.rose400.copy(alpha = 0.10f))
                        .border(1.dp, Tw.rose400.copy(alpha = 0.20f), shape)
                        .padding(12.dp),
                )
            }
        }
    }
}

@Composable
private fun WinnersScanTab(label: String, icon: Int, active: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    val color = if (active) Tw.violet950 else Tw.slate300
    WebClickable(
        modifier = modifier
            .height(40.dp)
            .clip(shape)
            .background(if (active) Color.White else Color.Transparent),
        pressedScale = 1f,
        onClick = onClick,
    ) {
        Row(Modifier.align(Alignment.Center), verticalAlignment = Alignment.CenterVertically) {
            LIcon(icon, size = 16.dp, tint = color)
            Spacer(Modifier.width(8.dp))
            Text(label, style = webText(TwSize.xs, FontWeight.Bold, color))
        }
    }
}

/** ZXing camera preview (QR only) bound to the lifecycle; decodes a single code per start. */
@Composable
private fun WinnersCameraView(active: Boolean, onResult: (String) -> Unit, onCameraError: () -> Unit) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val currentActive by rememberUpdatedState(active)
    val currentOnResult by rememberUpdatedState(onResult)
    val currentOnCameraError by rememberUpdatedState(onCameraError)

    val barcodeView = remember {
        BarcodeView(context).apply {
            setUseTextureView(true)
            setPreviewScalingStrategy(CenterCropStrategy())
            setDecoderFactory(DefaultDecoderFactory(listOf(BarcodeFormat.QR_CODE)))
            addStateListener(object : CameraPreview.StateListener {
                override fun previewSized() {}
                override fun previewStarted() {}
                override fun previewStopped() {}
                override fun cameraError(error: Exception?) {
                    currentOnCameraError()
                }
                override fun cameraClosed() {}
            })
        }
    }
    val callback = remember {
        object : BarcodeCallback {
            override fun barcodeResult(result: BarcodeResult?) {
                val text = result?.text ?: return
                barcodeView.pause()
                currentOnResult(text)
            }

            override fun possibleResultPoints(resultPoints: MutableList<ResultPoint>?) {}
        }
    }

    DisposableEffect(lifecycleOwner, barcodeView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> if (currentActive) {
                    barcodeView.resume()
                    barcodeView.decodeSingle(callback)
                }
                Lifecycle.Event.ON_PAUSE -> barcodeView.pause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            barcodeView.pause()
        }
    }

    LaunchedEffect(active) {
        val resumed = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        if (active && resumed) {
            barcodeView.resume()
            barcodeView.decodeSingle(callback)
        } else if (!active) {
            barcodeView.pause()
        }
    }

    AndroidView(factory = { barcodeView }, modifier = Modifier.fillMaxSize())
}

private fun winnersHasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private fun winnersLoadBitmap(context: Context, uri: Uri): Bitmap? {
    val resolver = context.contentResolver
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        val source = ImageDecoder.createSource(resolver, uri)
        ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val longest = maxOf(width, height)
            if (longest > WINNERS_MAX_IMAGE_SIDE) {
                val scale = WINNERS_MAX_IMAGE_SIDE.toFloat() / longest
                decoder.setTargetSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
            }
        }
    } else {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > WINNERS_MAX_IMAGE_SIDE) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) }
    }
}

private fun winnersDecodeQr(bitmap: Bitmap): String? {
    val width = bitmap.width
    val height = bitmap.height
    val pixels = IntArray(width * height)
    bitmap.getPixels(pixels, 0, width, 0, 0, width, height)
    val source = RGBLuminanceSource(width, height, pixels)
    val reader = MultiFormatReader().apply {
        setHints(
            mapOf(
                DecodeHintType.POSSIBLE_FORMATS to listOf(BarcodeFormat.QR_CODE),
                DecodeHintType.TRY_HARDER to true,
            ),
        )
    }
    val candidates = listOf(
        BinaryBitmap(HybridBinarizer(source)),
        BinaryBitmap(GlobalHistogramBinarizer(source)),
        BinaryBitmap(HybridBinarizer(source.invert())),
    )
    for (candidate in candidates) {
        try {
            return reader.decodeWithState(candidate).text
        } catch (notFound: ReaderException) {
            // Try the next binarizer.
        } finally {
            reader.reset()
        }
    }
    return null
}
