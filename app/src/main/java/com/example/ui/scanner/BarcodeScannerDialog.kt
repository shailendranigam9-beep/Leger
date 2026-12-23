package com.example.ui.scanner

import android.Manifest
import android.content.pm.PackageManager
import android.os.SystemClock
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.BillLineItem
import com.example.data.InventoryItem
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import java.util.Locale

enum class ScannerMode {
    BILL,
    INVENTORY,
    LOOKUP
}

private const val DUPLICATE_SCAN_COOLDOWN_MS = 1400L

@Composable
fun BarcodeScannerDialog(
    initialMode: ScannerMode,
    inventory: List<InventoryItem>,
    currencySymbol: String,
    onCreateBillWithItems: (List<BillLineItem>) -> Unit,
    onAddNewItemWithSku: (String) -> Unit,
    onEditItem: (InventoryItem) -> Unit,
    onQuickRestock: (InventoryItem, Long) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current

    var mode by remember(initialMode) { mutableStateOf(initialMode) }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var torchEnabled by remember { mutableStateOf(false) }
    var torchAvailable by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }

    var lastScannedCode by remember { mutableStateOf<String?>(null) }
    var lastScanTimeMs by remember { mutableLongStateOf(0L) }
    var lastNotFoundCode by remember { mutableStateOf<String?>(null) }

    // Continuous register scan cart for BILL mode
    val scannedCart = remember { mutableStateListOf<BillLineItem>() }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    // Always resolve matched item against live Firestore inventory
    val matchedItem = remember(lastScannedCode, inventory) {
        val code = lastScannedCode ?: return@remember null
        findInventoryByBarcode(inventory, code)
    }

    fun handleDetectedCode(rawCode: String, forceBypassCooldown: Boolean = false) {
        val code = rawCode.trim()
        if (code.isEmpty()) return

        val now = SystemClock.elapsedRealtime()
        if (!forceBypassCooldown && code.equals(lastScannedCode, ignoreCase = true) &&
            (now - lastScanTimeMs) < DUPLICATE_SCAN_COOLDOWN_MS
        ) {
            return
        }

        lastScanTimeMs = now
        lastScannedCode = code
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)

        val item = findInventoryByBarcode(inventory, code)
        if (item == null) {
            lastNotFoundCode = code
            return
        }
        lastNotFoundCode = null

        if (mode == ScannerMode.BILL) {
            val existingIdx = scannedCart.indexOfFirst { it.itemId == item.id }
            if (existingIdx >= 0) {
                val existing = scannedCart[existingIdx]
                scannedCart[existingIdx] = existing.copy(quantity = existing.quantity + 1L)
            } else {
                scannedCart.add(
                    BillLineItem(
                        itemId = item.id,
                        name = item.name,
                        quantity = 1L,
                        unitPrice = item.unitPrice
                    )
                )
            }
        }
    }

    val isPaused = showManualDialog || (mode != ScannerMode.BILL && (matchedItem != null || lastNotFoundCode != null))

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (hasCameraPermission) {
                CameraBarcodePreview(
                    torchEnabled = torchEnabled,
                    isPaused = isPaused,
                    onTorchAvailableChanged = { torchAvailable = it },
                    onBarcodeDetected = { handleDetectedCode(it) },
                    modifier = Modifier.fillMaxSize()
                )

                ScannerReticleOverlay(
                    accentColor = MaterialTheme.colorScheme.primary,
                    isPaused = isPaused,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                // Permission Denied / Prompt Fallback UI
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(64.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Rounded.CameraAlt,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Text(
                                text = stringResource(R.string.scanner_permission_title),
                                style = MaterialTheme.typography.headlineSmall,
                                textAlign = TextAlign.Center
                            )
                            Text(
                                text = stringResource(R.string.scanner_permission_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Button(
                                onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("scanner_allow_camera_button")
                            ) {
                                Text(stringResource(R.string.scanner_allow_camera))
                            }
                            OutlinedButton(
                                onClick = { showManualDialog = true },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 48.dp)
                                    .testTag("scanner_permission_manual_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(stringResource(R.string.scanner_manual_entry))
                            }
                        }
                    }
                }
            }

            // Top Chrome Bar + Mode Selector
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f)
                    ) {
                        IconButton(
                            onClick = onDismiss,
                            modifier = Modifier.testTag("scanner_close_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close),
                                tint = Color.White
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.Black.copy(alpha = 0.55f)
                    ) {
                        Text(
                            text = stringResource(R.string.scanner_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                        )
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (hasCameraPermission && torchAvailable) {
                            Surface(
                                shape = CircleShape,
                                color = if (torchEnabled) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    Color.Black.copy(alpha = 0.55f)
                                }
                            ) {
                                IconButton(
                                    onClick = { torchEnabled = !torchEnabled },
                                    modifier = Modifier.testTag("scanner_torch_button")
                                ) {
                                    Icon(
                                        imageVector = if (torchEnabled) Icons.Rounded.FlashOn else Icons.Rounded.FlashOff,
                                        contentDescription = stringResource(R.string.cd_toggle_torch),
                                        tint = if (torchEnabled) MaterialTheme.colorScheme.onPrimary else Color.White
                                    )
                                }
                            }
                        }

                        Surface(
                            shape = CircleShape,
                            color = Color.Black.copy(alpha = 0.55f)
                        ) {
                            IconButton(
                                onClick = { showManualDialog = true },
                                modifier = Modifier.testTag("scanner_manual_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Keyboard,
                                    contentDescription = stringResource(R.string.cd_manual_code),
                                    tint = Color.White
                                )
                            }
                        }
                    }
                }

                // Mode Switcher Pills
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Black.copy(alpha = 0.58f),
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Row(
                        modifier = Modifier.padding(4.dp),
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        val modes = listOf(
                            ScannerMode.BILL to stringResource(R.string.scanner_mode_bill),
                            ScannerMode.INVENTORY to stringResource(R.string.scanner_mode_inventory),
                            ScannerMode.LOOKUP to stringResource(R.string.scanner_mode_lookup)
                        )
                        modes.forEach { (itemMode, label) ->
                            val selected = mode == itemMode
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        mode = itemMode
                                        lastNotFoundCode = null
                                        if (itemMode == ScannerMode.BILL) {
                                            lastScannedCode = null
                                        }
                                    }
                                    .testTag("scanner_mode_${itemMode.name.lowercase()}")
                            ) {
                                Box(
                                    contentAlignment = Alignment.Center,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelLarge.copy(
                                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                        ),
                                        color = if (selected) MaterialTheme.colorScheme.onPrimary else Color.White
                                    )
                                }
                            }
                        }
                    }
                }

                if (hasCameraPermission && !isPaused) {
                    Text(
                        text = stringResource(R.string.scanner_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.9f),
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Bottom Action Dock (Cart for Bill Mode, or Result Card for Lookup / Inventory / Not Found)
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Unknown barcode card
                AnimatedVisibility(
                    visible = lastNotFoundCode != null,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    lastNotFoundCode?.let { unknownCode ->
                        Surface(
                            shape = RoundedCornerShape(22.dp),
                            color = MaterialTheme.colorScheme.surface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("scanner_not_found_card")
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(R.string.scanner_not_found),
                                            style = MaterialTheme.typography.titleMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                        Text(
                                            text = "Code: $unknownCode",
                                            style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily),
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(onClick = {
                                        lastNotFoundCode = null
                                        lastScannedCode = null
                                    }) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = stringResource(R.string.cd_close)
                                        )
                                    }
                                }

                                Button(
                                    onClick = { onAddNewItemWithSku(unknownCode) },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 48.dp)
                                        .testTag("scanner_add_unknown_item_button")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("${stringResource(R.string.scanner_add_with_code)} ($unknownCode)")
                                }
                            }
                        }
                    }
                }

                // Matched item result card for Inventory / Lookup modes
                AnimatedVisibility(
                    visible = mode != ScannerMode.BILL && matchedItem != null && lastNotFoundCode == null,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    matchedItem?.let { item ->
                        MatchedItemResultCard(
                            item = item,
                            currencySymbol = currencySymbol,
                            onAddToBill = {
                                onCreateBillWithItems(
                                    listOf(
                                        BillLineItem(
                                            itemId = item.id,
                                            name = item.name,
                                            quantity = 1L,
                                            unitPrice = item.unitPrice
                                        )
                                    )
                                )
                            },
                            onRestockTen = { onQuickRestock(item, 10L) },
                            onEdit = { onEditItem(item) },
                            onClear = {
                                lastScannedCode = null
                                lastNotFoundCode = null
                            }
                        )
                    }
                }

                // Live continuous scan cart for Bill mode
                AnimatedVisibility(
                    visible = mode == ScannerMode.BILL && scannedCart.isNotEmpty(),
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    BillScanCartCard(
                        items = scannedCart,
                        currencySymbol = currencySymbol,
                        onDecrement = { idx ->
                            val current = scannedCart[idx]
                            if (current.quantity <= 1L) {
                                scannedCart.removeAt(idx)
                            } else {
                                scannedCart[idx] = current.copy(quantity = current.quantity - 1L)
                            }
                        },
                        onIncrement = { idx ->
                            val current = scannedCart[idx]
                            scannedCart[idx] = current.copy(quantity = current.quantity + 1L)
                        },
                        onCreateBill = { onCreateBillWithItems(scannedCart.toList()) }
                    )
                }
            }
        }
    }

    if (showManualDialog) {
        var codeInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualDialog = false },
            title = { Text(stringResource(R.string.scanner_manual_title)) },
            text = {
                OutlinedTextField(
                    value = codeInput,
                    onValueChange = { codeInput = it.take(64) },
                    label = { Text(stringResource(R.string.scanner_manual_label)) },
                    leadingIcon = { Icon(Icons.Rounded.QrCodeScanner, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("scanner_manual_input")
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val cleaned = codeInput.trim()
                        showManualDialog = false
                        if (cleaned.isNotEmpty()) {
                            handleDetectedCode(cleaned, forceBypassCooldown = true)
                        }
                    },
                    enabled = codeInput.isNotBlank(),
                    modifier = Modifier.testTag("scanner_manual_confirm")
                ) {
                    Text(stringResource(R.string.scanner_find))
                }
            },
            dismissButton = {
                TextButton(onClick = { showManualDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ScannerReticleOverlay(
    accentColor: Color,
    isPaused: Boolean,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "scan_line")
    val lineProgress by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1900, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "scan_line_y"
    )

    Canvas(modifier = modifier) {
        val frameWidth = (size.width * 0.76f).coerceAtMost(320.dp.toPx())
        val frameHeight = (frameWidth * 0.62f).coerceAtMost(size.height * 0.36f)
        val left = (size.width - frameWidth) / 2f
        val top = (size.height - frameHeight) * 0.42f
        val right = left + frameWidth
        val bottom = top + frameHeight
        val radius = 20.dp.toPx()

        // Dim outer region with rounded cutout
        val overlayPath = Path().apply {
            addRect(Rect(0f, 0f, size.width, size.height))
        }
        val cutoutPath = Path().apply {
            addRoundRect(
                RoundRect(
                    left = left,
                    top = top,
                    right = right,
                    bottom = bottom,
                    cornerRadius = CornerRadius(radius, radius)
                )
            )
        }
        val maskPath = Path.combine(PathOperation.Difference, overlayPath, cutoutPath)
        drawPath(path = maskPath, color = Color.Black.copy(alpha = 0.52f))

        // Crisp corner brackets
        val strokeWidth = 4.dp.toPx()
        val cornerLen = 28.dp.toPx()
        val bracketColor = if (isPaused) Color.White.copy(alpha = 0.7f) else accentColor

        // Top-left
        drawLine(bracketColor, Offset(left, top + cornerLen), Offset(left, top + radius * 0.4f), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + radius * 0.4f, top), Offset(left + cornerLen, top), strokeWidth, StrokeCap.Round)
        // Top-right
        drawLine(bracketColor, Offset(right - cornerLen, top), Offset(right - radius * 0.4f, top), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, top + radius * 0.4f), Offset(right, top + cornerLen), strokeWidth, StrokeCap.Round)
        // Bottom-left
        drawLine(bracketColor, Offset(left, bottom - cornerLen), Offset(left, bottom - radius * 0.4f), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(left + radius * 0.4f, bottom), Offset(left + cornerLen, bottom), strokeWidth, StrokeCap.Round)
        // Bottom-right
        drawLine(bracketColor, Offset(right - cornerLen, bottom), Offset(right - radius * 0.4f, bottom), strokeWidth, StrokeCap.Round)
        drawLine(bracketColor, Offset(right, bottom - radius * 0.4f), Offset(right, bottom - cornerLen), strokeWidth, StrokeCap.Round)

        // Subtle inner border
        drawRoundRect(
            color = Color.White.copy(alpha = 0.25f),
            topLeft = Offset(left, top),
            size = Size(frameWidth, frameHeight),
            cornerRadius = CornerRadius(radius, radius),
            style = Stroke(width = 1.dp.toPx())
        )

        // Animated laser line when actively scanning
        if (!isPaused) {
            val scanY = top + 14.dp.toPx() + (frameHeight - 28.dp.toPx()) * lineProgress
            drawLine(
                color = accentColor.copy(alpha = 0.9f),
                start = Offset(left + 14.dp.toPx(), scanY),
                end = Offset(right - 14.dp.toPx(), scanY),
                strokeWidth = 2.5.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
    }
}

@Composable
private fun MatchedItemResultCard(
    item: InventoryItem,
    currencySymbol: String,
    onAddToBill: () -> Unit,
    onRestockTen: () -> Unit,
    onEdit: () -> Unit,
    onClear: () -> Unit
) {
    val (badgeBg, badgeFg, badgeLabel) = when {
        item.isOutOfStock -> Triple(
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer,
            "OUT OF STOCK"
        )
        item.isLowStock -> Triple(
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer,
            "${item.quantity} ${item.unit} LEFT"
        )
        else -> Triple(
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer,
            "${item.quantity} ${item.unit}"
        )
    }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scanner_matched_item_card")
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = badgeLabel,
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    Text(
                        text = "SKU: ${item.sku.ifBlank { "—" }} • ${item.category}",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onClear) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Selling price",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${formatCurrency(item.unitPrice, currencySymbol)} / ${item.unit}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
                if (item.unitPrice > 0.0 && item.costPrice > 0.0) {
                    Column(horizontalAlignment = Alignment.End) {
                        Text(
                            text = "Margin",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = String.format(Locale.getDefault(), "%.1f%%", item.profitMarginPercent),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onAddToBill,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.35f)
                        .heightIn(min = 48.dp)
                        .testTag("scanner_add_to_bill_button")
                ) {
                    Icon(Icons.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.scanner_add_to_bill), maxLines = 1)
                }

                FilledTonalButton(
                    onClick = onRestockTen,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .weight(0.75f)
                        .heightIn(min = 48.dp)
                        .testTag("scanner_restock_ten_button")
                ) {
                    Text(
                        text = "+10",
                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                    )
                }

                OutlinedButton(
                    onClick = onEdit,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("scanner_edit_item_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.scanner_edit_item),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun BillScanCartCard(
    items: List<BillLineItem>,
    currencySymbol: String,
    onDecrement: (Int) -> Unit,
    onIncrement: (Int) -> Unit,
    onCreateBill: () -> Unit
) {
    val totalUnits = items.sumOf { it.quantity }
    val subtotal = items.sumOf { it.lineTotal }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 6.dp,
        modifier = Modifier
            .fillMaxWidth()
            .testTag("scanner_bill_cart_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Scanned cart ($totalUnits item${if (totalUnits == 1L) "" else "s"})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = formatCurrency(subtotal, currencySymbol),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 150.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                items(items.indices.toList(), key = { idx -> "${items[idx].itemId}_$idx" }) { idx ->
                    val line = items[idx]
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = line.name,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = formatCurrency(line.lineTotal, currencySymbol),
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { onDecrement(idx) }) {
                            Icon(
                                imageVector = Icons.Rounded.Remove,
                                contentDescription = stringResource(R.string.cd_decrease_qty),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        Text(
                            text = line.quantity.toString(),
                            style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                        )
                        IconButton(onClick = { onIncrement(idx) }) {
                            Icon(
                                imageVector = Icons.Rounded.Add,
                                contentDescription = stringResource(R.string.cd_increase_qty),
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Button(
                onClick = onCreateBill,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("scanner_create_bill_button")
            ) {
                Icon(Icons.Rounded.ReceiptLong, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("${stringResource(R.string.scanner_create_bill)} ($totalUnits)")
            }
        }
    }
}

private fun findInventoryByBarcode(inventory: List<InventoryItem>, rawCode: String): InventoryItem? {
    val clean = rawCode.trim()
    if (clean.isEmpty()) return null
    return inventory.firstOrNull { it.sku.trim().equals(clean, ignoreCase = true) }
        ?: inventory.firstOrNull { it.id.equals(clean, ignoreCase = true) }
}
