package com.example.ui.components

import android.Manifest
import android.content.pm.PackageManager
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddBox
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.BarcodeCodeParser
import com.example.data.Product
import com.example.data.ScannedProductPayload
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.google.mlkit.vision.barcode.BarcodeScannerOptions
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.barcode.common.Barcode
import com.google.mlkit.vision.common.InputImage
import java.util.concurrent.Executors

private const val SCANNER_TAG = "BarcodeScanner"
private const val CONTINUOUS_COOLDOWN_MS = 1500L

sealed interface PosScanFeedback {
    data class Added(val product: Product, val qtyInCart: Long) : PosScanFeedback
    data class OutOfStock(val product: Product) : PosScanFeedback
    data class StockLimitReached(val product: Product) : PosScanFeedback
    data class UnknownCode(val payload: ScannedProductPayload) : PosScanFeedback
}

@Composable
fun SingleCodeScannerDialog(
    title: String = "Scan Barcode or QR",
    subtitle: String = "Point your camera at a product barcode or QR label.",
    onDismiss: () -> Unit,
    onCodeCaptured: (ScannedProductPayload) -> Unit
) {
    var hasCaptured by remember { mutableStateOf(false) }

    ScannerDialogScaffold(
        title = title,
        subtitle = subtitle,
        onDismiss = onDismiss,
        onCodeDetected = { raw ->
            if (!hasCaptured) {
                val parsed = BarcodeCodeParser.parse(raw)
                if (parsed != null) {
                    hasCaptured = true
                    onCodeCaptured(parsed)
                }
            }
        },
        bottomContent = {}
    )
}

@Composable
fun ContinuousPosScannerDialog(
    products: List<Product>,
    cart: Map<String, Long>,
    currencySymbol: String,
    onDismiss: () -> Unit,
    onScanCodeToCart: (ScannedProductPayload) -> PosScanFeedback,
    onIncrementProduct: (Product) -> Unit,
    onDecrementProduct: (String) -> Unit,
    onCreateProductFromScan: (ScannedProductPayload) -> Unit,
    onProceedToCheckout: () -> Unit
) {
    var lastFeedback by remember { mutableStateOf<PosScanFeedback?>(null) }
    var lastDetectedCode by remember { mutableStateOf<String?>(null) }
    var lastDetectedAtMs by remember { mutableLongStateOf(0L) }

    val productById = remember(products) { products.associateBy { it.id } }
    val cartItemCount = remember(cart) { cart.values.sum() }
    val cartSubtotal = remember(cart, productById) {
        cart.entries.sumOf { (id, qty) -> (productById[id]?.sellingPrice ?: 0.0) * qty }
    }

    val liveFeedback = when (val fb = lastFeedback) {
        is PosScanFeedback.Added -> {
            val latestProduct = productById[fb.product.id] ?: fb.product
            val latestQty = cart[latestProduct.id] ?: 0L
            if (latestQty > 0L) PosScanFeedback.Added(latestProduct, latestQty) else null
        }
        else -> fb
    }

    ScannerDialogScaffold(
        title = "Scan to Checkout",
        subtitle = "Scan items continuously — each barcode or QR adds 1 unit to your cart.",
        onDismiss = onDismiss,
        onCodeDetected = { raw ->
            val parsed = BarcodeCodeParser.parse(raw) ?: return@ScannerDialogScaffold
            val now = System.currentTimeMillis()
            val isSameRecent = parsed.code.equals(lastDetectedCode, ignoreCase = true) &&
                (now - lastDetectedAtMs) < CONTINUOUS_COOLDOWN_MS
            if (isSameRecent) return@ScannerDialogScaffold

            lastDetectedCode = parsed.code
            lastDetectedAtMs = now
            lastFeedback = onScanCodeToCart(parsed)
        },
        bottomContent = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            ) {
                if (liveFeedback != null) {
                    PosScanFeedbackCard(
                        feedback = liveFeedback,
                        currencySymbol = currencySymbol,
                        onIncrement = onIncrementProduct,
                        onDecrement = onDecrementProduct,
                        onAddUnknown = onCreateProductFromScan
                    )
                }

                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp),
                    tonalElevation = 4.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Column {
                            Text(
                                text = "$cartItemCount item${if (cartItemCount == 1L) "" else "s"} in cart",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatMoney(cartSubtotal, currencySymbol),
                                style = MaterialTheme.typography.titleLarge.copy(
                                    fontFamily = JetBrainsMonoFontFamily
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        if (cartItemCount > 0L) {
                            Button(
                                onClick = onProceedToCheckout,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.testTag("scanner_checkout_button")
                            ) {
                                Text("Checkout")
                                Spacer(modifier = Modifier.width(6.dp))
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            OutlinedButton(
                                onClick = onDismiss,
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("Done")
                            }
                        }
                    }
                }
            }
        }
    )
}

@Composable
private fun PosScanFeedbackCard(
    feedback: PosScanFeedback,
    currencySymbol: String,
    onIncrement: (Product) -> Unit,
    onDecrement: (String) -> Unit,
    onAddUnknown: (ScannedProductPayload) -> Unit
) {
    when (feedback) {
        is PosScanFeedback.Added -> {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_feedback_added")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = feedback.product.name,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = "${formatMoney(feedback.product.sellingPrice, currencySymbol)} • ${feedback.qtyInCart} in cart",
                            style = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { onDecrement(feedback.product.id) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Remove, contentDescription = "Decrease quantity")
                        }
                        IconButton(onClick = { onIncrement(feedback.product) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Rounded.Add, contentDescription = "Increase quantity")
                        }
                    }
                }
            }
        }

        is PosScanFeedback.OutOfStock -> {
            Surface(
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error
                    )
                    Text(
                        text = "${feedback.product.name} is out of stock (0 ${feedback.product.unit} left).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onErrorContainer
                    )
                }
            }
        }

        is PosScanFeedback.StockLimitReached -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary
                    )
                    Text(
                        text = "Max stock in cart for ${feedback.product.name} (${feedback.product.stockQty} ${feedback.product.unit}).",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer
                    )
                }
            }
        }

        is PosScanFeedback.UnknownCode -> {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("scan_feedback_unknown")
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.padding(14.dp)
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Not in inventory",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            text = feedback.payload.code,
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = JetBrainsMonoFontFamily),
                            color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Button(
                        onClick = { onAddUnknown(feedback.payload) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.secondary,
                            contentColor = MaterialTheme.colorScheme.onSecondary
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("add_scanned_unknown_product_button")
                    ) {
                        Icon(Icons.Rounded.AddBox, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Add Item")
                    }
                }
            }
        }
    }
}

@Composable
private fun ScannerDialogScaffold(
    title: String,
    subtitle: String,
    onDismiss: () -> Unit,
    onCodeDetected: (String) -> Unit,
    bottomContent: @Composable () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionRequested by remember { mutableStateOf(false) }
    var showManualEntry by remember { mutableStateOf(false) }
    var manualCodeText by remember { mutableStateOf("") }
    var torchEnabled by remember { mutableStateOf(false) }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var cameraInstance by remember { mutableStateOf<Camera?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        permissionRequested = true
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission && !permissionRequested) {
            permissionRequested = true
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    fun submitCode(raw: String) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        onCodeDetected(raw)
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = Color(0xFF0C1210),
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                if (hasCameraPermission && !showManualEntry && cameraError == null) {
                    CameraBarcodePreview(
                        onCodeDetected = { raw -> submitCode(raw) },
                        onCameraReady = { cam ->
                            cameraInstance = cam
                            hasFlashUnit = cam.cameraInfo.hasFlashUnit()
                        },
                        onCameraFailed = { msg -> cameraError = msg },
                        modifier = Modifier.fillMaxSize()
                    )

                    ScannerViewfinderOverlay(modifier = Modifier.fillMaxSize())
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(24.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(14.dp),
                                modifier = Modifier.padding(22.dp)
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier
                                        .size(56.dp)
                                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.QrCodeScanner,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(28.dp)
                                    )
                                }

                                Text(
                                    text = if (!hasCameraPermission) "Camera access needed to scan"
                                    else if (cameraError != null) "Camera unavailable"
                                    else "Enter Barcode or QR Code",
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center
                                )

                                Text(
                                    text = cameraError ?: if (!hasCameraPermission) {
                                        "Allow camera permission to scan labels, or type/paste a barcode below."
                                    } else {
                                        "Type or paste a barcode number, SKU, or QR text."
                                    },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )

                                if (!hasCameraPermission) {
                                    Button(
                                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Allow Camera")
                                    }
                                }

                                OutlinedTextField(
                                    value = manualCodeText,
                                    onValueChange = { if (it.length <= 160) manualCodeText = it },
                                    label = { Text("Barcode / QR / SKU") },
                                    singleLine = true,
                                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                    keyboardActions = KeyboardActions(
                                        onDone = {
                                            if (manualCodeText.isNotBlank()) {
                                                submitCode(manualCodeText)
                                                manualCodeText = ""
                                            }
                                        }
                                    ),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("manual_barcode_input")
                                )

                                Row(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    if (hasCameraPermission && showManualEntry && cameraError == null) {
                                        OutlinedButton(
                                            onClick = { showManualEntry = false },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text("Use Camera")
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            if (manualCodeText.isNotBlank()) {
                                                submitCode(manualCodeText)
                                                manualCodeText = ""
                                            }
                                        },
                                        enabled = manualCodeText.isNotBlank(),
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier
                                            .weight(1f)
                                            .testTag("manual_barcode_submit_button")
                                    ) {
                                        Text("Apply Code")
                                    }
                                }
                            }
                        }
                    }
                }

                // Top Overlay Bar
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = Color.White.copy(alpha = 0.8f)
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (hasCameraPermission && hasFlashUnit && !showManualEntry) {
                                IconButton(
                                    onClick = {
                                        val next = !torchEnabled
                                        torchEnabled = next
                                        cameraInstance?.cameraControl?.enableTorch(next)
                                    }
                                ) {
                                    Icon(
                                        imageVector = if (torchEnabled) Icons.Rounded.FlashlightOff
                                        else Icons.Rounded.FlashlightOn,
                                        contentDescription = "Toggle flashlight",
                                        tint = Color.White
                                    )
                                }
                            }
                            IconButton(
                                onClick = { showManualEntry = !showManualEntry },
                                modifier = Modifier.testTag("toggle_manual_barcode_button")
                            ) {
                                Icon(
                                    imageVector = if (showManualEntry) Icons.Rounded.QrCodeScanner
                                    else Icons.Rounded.Keyboard,
                                    contentDescription = if (showManualEntry) "Switch to camera" else "Enter code manually",
                                    tint = Color.White
                                )
                            }
                            IconButton(
                                onClick = onDismiss,
                                modifier = Modifier.testTag("close_scanner_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Close scanner",
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                // Bottom Overlay Content
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                ) {
                    bottomContent()
                }
            }
        }
    }
}

@Composable
private fun ScannerViewfinderOverlay(modifier: Modifier = Modifier) {
    val frameColor = MaterialTheme.colorScheme.secondary
    Box(modifier = modifier) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
        ) {
            val boxSize = (size.minDimension * 0.68f).coerceAtMost(320.dp.toPx())
            val left = (size.width - boxSize) / 2f
            val top = (size.height - boxSize) / 2f - 24.dp.toPx()
            val right = left + boxSize
            val bottom = top + boxSize
            val corner = 24.dp.toPx()
            val bracketLen = 36.dp.toPx()
            val strokePx = 4.dp.toPx()

            drawRect(color = Color.Black.copy(alpha = 0.52f))

            drawRoundRect(
                color = Color.Transparent,
                topLeft = Offset(left, top),
                size = Size(boxSize, boxSize),
                cornerRadius = CornerRadius(corner, corner),
                blendMode = BlendMode.Clear
            )

            drawRoundRect(
                color = Color.White.copy(alpha = 0.35f),
                topLeft = Offset(left, top),
                size = Size(boxSize, boxSize),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = 1.5.dp.toPx())
            )

            // Top-left corner bracket
            drawLine(frameColor, Offset(left, top + bracketLen), Offset(left, top + 6f), strokePx, StrokeCap.Round)
            drawLine(frameColor, Offset(left + 6f, top), Offset(left + bracketLen, top), strokePx, StrokeCap.Round)
            // Top-right corner bracket
            drawLine(frameColor, Offset(right - bracketLen, top), Offset(right - 6f, top), strokePx, StrokeCap.Round)
            drawLine(frameColor, Offset(right, top + 6f), Offset(right, top + bracketLen), strokePx, StrokeCap.Round)
            // Bottom-left corner bracket
            drawLine(frameColor, Offset(left, bottom - bracketLen), Offset(left, bottom - 6f), strokePx, StrokeCap.Round)
            drawLine(frameColor, Offset(left + 6f, bottom), Offset(left + bracketLen, bottom), strokePx, StrokeCap.Round)
            // Bottom-right corner bracket
            drawLine(frameColor, Offset(right - bracketLen, bottom), Offset(right - 6f, bottom), strokePx, StrokeCap.Round)
            drawLine(frameColor, Offset(right, bottom - 6f), Offset(right, bottom - bracketLen), strokePx, StrokeCap.Round)
        }

        Surface(
            color = Color.Black.copy(alpha = 0.6f),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(top = 290.dp)
        ) {
            Text(
                text = "Supports EAN, UPC, Code 128, and QR codes",
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalGetImage::class)
@Composable
private fun CameraBarcodePreview(
    onCodeDetected: (String) -> Unit,
    onCameraReady: (Camera) -> Unit,
    onCameraFailed: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val previewView = remember(context) {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }
    val executor = remember { Executors.newSingleThreadExecutor() }
    val barcodeScanner = remember {
        val options = BarcodeScannerOptions.Builder()
            .setBarcodeFormats(Barcode.FORMAT_ALL_FORMATS)
            .build()
        BarcodeScanning.getClient(options)
    }

    DisposableEffect(lifecycleOwner, previewView) {
        val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
        val listener = Runnable {
            try {
                val cameraProvider = cameraProviderFuture.get()
                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }
                val analysis = ImageAnalysis.Builder()
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(executor) { imageProxy ->
                            val mediaImage = imageProxy.image
                            if (mediaImage != null) {
                                val inputImage = InputImage.fromMediaImage(
                                    mediaImage,
                                    imageProxy.imageInfo.rotationDegrees
                                )
                                barcodeScanner.process(inputImage)
                                    .addOnSuccessListener { barcodes ->
                                        val firstValue = barcodes.firstNotNullOfOrNull { barcode ->
                                            barcode.rawValue?.takeIf { it.isNotBlank() }
                                        }
                                        if (firstValue != null) {
                                            onCodeDetected(firstValue)
                                        }
                                    }
                                    .addOnFailureListener { error ->
                                        Log.w(SCANNER_TAG, "Barcode frame analysis failed: ${error.message}")
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            } else {
                                imageProxy.close()
                            }
                        }
                    }

                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                onCameraReady(camera)
            } catch (e: Exception) {
                Log.e(SCANNER_TAG, "Failed to bind CameraX use cases", e)
                onCameraFailed(e.localizedMessage ?: "Unable to start camera preview.")
            }
        }

        cameraProviderFuture.addListener(listener, ContextCompat.getMainExecutor(context))

        onDispose {
            try {
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            } catch (_: Exception) {
            }
            barcodeScanner.close()
            executor.shutdown()
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}
