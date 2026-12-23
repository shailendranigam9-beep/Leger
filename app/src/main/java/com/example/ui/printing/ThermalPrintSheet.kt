package com.example.ui.printing

import android.Manifest
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.Bill
import com.example.data.BusinessSettings
import com.example.data.KhataAccount
import com.example.ui.theme.MonoFontFamily
import kotlinx.coroutines.launch

private enum class PendingBtAction {
    PRINT_BILL,
    TEST_SLIP,
    OPEN_PICKER
}

/**
 * Interactive Thermal Receipt Preview & Print Sheet.
 * Supports paired Bluetooth ESC/POS printing, Android PrintManager roll PDF fallback,
 * switchable 58mm/80mm paper widths, live Khata balance summary, and scannable UPI QR code.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalPrintSheet(
    bill: Bill,
    settings: BusinessSettings,
    linkedKhataAccount: KhataAccount?,
    onDismiss: () -> Unit,
    onNotify: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val initialPrefs = remember(context) { ThermalPrinterPrefs.load(context) }
    var paperWidth by remember { mutableStateOf(initialPrefs.paperWidth) }
    var includeUpiQr by remember { mutableStateOf(initialPrefs.includeUpiQr) }
    var autoCut by remember { mutableStateOf(initialPrefs.autoCut) }
    var selectedPrinterAddress by remember { mutableStateOf(initialPrefs.lastPrinterAddress) }
    var selectedPrinterName by remember { mutableStateOf(initialPrefs.lastPrinterName) }

    var showPrinterPicker by remember { mutableStateOf(false) }
    var pairedPrinters by remember { mutableStateOf<List<PairedBluetoothPrinter>>(emptyList()) }
    var btStatus by remember { mutableStateOf(BluetoothThermalPrinter.checkStatus(context)) }
    var pendingAction by remember { mutableStateOf<PendingBtAction?>(null) }
    var isPrinting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var successMessage by remember { mutableStateOf<String?>(null) }

    val previewDocument = remember(bill, settings, linkedKhataAccount, paperWidth, includeUpiQr) {
        buildThermalReceiptDocument(
            bill = bill,
            settings = settings,
            linkedKhataAccount = linkedKhataAccount,
            paperWidth = paperWidth,
            includeUpiQr = includeUpiQr,
            asciiCurrency = false
        )
    }

    val escPosDocument = remember(bill, settings, linkedKhataAccount, paperWidth, includeUpiQr) {
        buildThermalReceiptDocument(
            bill = bill,
            settings = settings,
            linkedKhataAccount = linkedKhataAccount,
            paperWidth = paperWidth,
            includeUpiQr = includeUpiQr,
            asciiCurrency = true
        )
    }

    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(previewDocument.upiUri) {
        qrBitmap?.recycle()
        qrBitmap = previewDocument.upiUri?.let { uri ->
            QrCodeBitmapGenerator.generate(uri, sizePx = 320)
        }
    }
    DisposableEffect(Unit) {
        onDispose { qrBitmap?.recycle() }
    }

    fun refreshPrinters() {
        btStatus = BluetoothThermalPrinter.checkStatus(context)
        pairedPrinters = if (btStatus == BluetoothStatus.Ready) {
            BluetoothThermalPrinter.listPairedPrinters(context)
        } else {
            emptyList()
        }
    }

    fun executeBluetoothPrint(address: String, isTest: Boolean) {
        if (address.isBlank()) {
            refreshPrinters()
            showPrinterPicker = true
            return
        }
        errorMessage = null
        successMessage = null
        isPrinting = true
        scope.launch {
            val bytes = if (isTest) {
                EscPosEncoder.encodeTestSlip(
                    businessName = settings.businessName,
                    paperWidth = paperWidth,
                    autoCut = autoCut
                )
            } else {
                EscPosEncoder.encode(escPosDocument, autoCut = autoCut)
            }
            val result = BluetoothThermalPrinter.sendBytes(context, address, bytes)
            isPrinting = false
            result.onSuccess {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                val msg = context.getString(
                    if (isTest) R.string.print_bt_test_sent else R.string.print_bt_sent
                )
                successMessage = msg
                onNotify(msg)
            }.onFailure { err ->
                errorMessage = err.message ?: "Bluetooth printing failed."
            }
        }
    }

    fun runWithBtPermission(action: PendingBtAction, permissionLauncher: (String) -> Unit) {
        errorMessage = null
        successMessage = null
        val status = BluetoothThermalPrinter.checkStatus(context)
        btStatus = status
        when {
            status == BluetoothStatus.Unsupported -> {
                errorMessage = "Bluetooth is unavailable on this device. Use System Print / PDF."
            }
            status == BluetoothStatus.PermissionRequired && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
                pendingAction = action
                permissionLauncher(Manifest.permission.BLUETOOTH_CONNECT)
            }
            status == BluetoothStatus.Disabled -> {
                errorMessage = context.getString(R.string.print_bt_disabled)
            }
            else -> {
                when (action) {
                    PendingBtAction.OPEN_PICKER -> {
                        refreshPrinters()
                        showPrinterPicker = true
                    }
                    PendingBtAction.PRINT_BILL -> {
                        if (selectedPrinterAddress.isBlank()) {
                            refreshPrinters()
                            showPrinterPicker = true
                        } else {
                            executeBluetoothPrint(selectedPrinterAddress, isTest = false)
                        }
                    }
                    PendingBtAction.TEST_SLIP -> {
                        if (selectedPrinterAddress.isBlank()) {
                            refreshPrinters()
                            showPrinterPicker = true
                        } else {
                            executeBluetoothPrint(selectedPrinterAddress, isTest = true)
                        }
                    }
                }
            }
        }
    }

    val btPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingAction
        pendingAction = null
        if (!granted) {
            btStatus = BluetoothStatus.PermissionRequired
            errorMessage = context.getString(R.string.print_bt_permission_denied)
            return@rememberLauncherForActivityResult
        }
        refreshPrinters()
        when (action) {
            PendingBtAction.OPEN_PICKER -> showPrinterPicker = true
            PendingBtAction.PRINT_BILL -> {
                if (selectedPrinterAddress.isBlank()) showPrinterPicker = true
                else executeBluetoothPrint(selectedPrinterAddress, isTest = false)
            }
            PendingBtAction.TEST_SLIP -> {
                if (selectedPrinterAddress.isBlank()) showPrinterPicker = true
                else executeBluetoothPrint(selectedPrinterAddress, isTest = true)
            }
            null -> Unit
        }
    }

    fun launchSystemPrint() {
        errorMessage = null
        val jobName = bill.invoiceNumber.ifBlank { "Receipt" }.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
        ThermalPdfPrinter.printReceipt(context, previewDocument, jobName)
            .onFailure { err ->
                errorMessage = err.message ?: "Unable to open system print dialog."
            }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isPrinting) onDismiss() },
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        modifier = Modifier.testTag("thermal_print_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Sheet Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.print_receipt_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = "${bill.invoiceNumber.ifBlank { "Bill" }} • ${paperWidth.mm}mm (${paperWidth.charsPerLine} cols)",
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    imageVector = Icons.Rounded.Print,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            }

            // Paper Width Switcher (58mm | 80mm)
            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = paperWidth == ThermalPaperWidth.MM_58,
                    onClick = {
                        paperWidth = ThermalPaperWidth.MM_58
                        ThermalPrinterPrefs.savePaperWidth(context, ThermalPaperWidth.MM_58)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("print_width_58mm")
                ) {
                    Text("${stringResource(R.string.print_paper_58mm)} (32 cols)", maxLines = 1)
                }
                SegmentedButton(
                    selected = paperWidth == ThermalPaperWidth.MM_80,
                    onClick = {
                        paperWidth = ThermalPaperWidth.MM_80
                        ThermalPrinterPrefs.savePaperWidth(context, ThermalPaperWidth.MM_80)
                    },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("print_width_80mm")
                ) {
                    Text("${stringResource(R.string.print_paper_80mm)} (48 cols)", maxLines = 1)
                }
            }

            // Paired Bluetooth Printer Selector Card
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(enabled = !isPrinting) {
                        runWithBtPermission(PendingBtAction.OPEN_PICKER) { btPermissionLauncher.launch(it) }
                    }
                    .testTag("print_printer_selector")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = if (btStatus == BluetoothStatus.Disabled || btStatus == BluetoothStatus.Unsupported) {
                            Icons.Rounded.BluetoothDisabled
                        } else {
                            Icons.Rounded.Bluetooth
                        },
                        contentDescription = null,
                        tint = if (selectedPrinterAddress.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selectedPrinterName.ifBlank {
                                stringResource(R.string.print_no_printer_selected)
                            },
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedPrinterAddress.isNotBlank()) {
                                "Paired • ${selectedPrinterAddress.takeLast(8)} — tap to change"
                            } else {
                                "Tap to pick a paired thermal printer"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    TextButton(
                        onClick = {
                            runWithBtPermission(PendingBtAction.TEST_SLIP) { btPermissionLauncher.launch(it) }
                        },
                        enabled = !isPrinting,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("print_test_slip_button")
                    ) {
                        Text(stringResource(R.string.print_test_slip))
                    }
                }
            }

            // Compact Options Row: UPI QR + Auto-cut
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = includeUpiQr && settings.upiId.isNotBlank(),
                    enabled = settings.upiId.isNotBlank(),
                    onClick = {
                        val next = !includeUpiQr
                        includeUpiQr = next
                        ThermalPrinterPrefs.saveIncludeUpiQr(context, next)
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.print_toggle_upi_qr)) },
                    modifier = Modifier.testTag("print_toggle_upi_qr")
                )
                FilterChip(
                    selected = autoCut,
                    onClick = {
                        val next = !autoCut
                        autoCut = next
                        ThermalPrinterPrefs.saveAutoCut(context, next)
                    },
                    leadingIcon = {
                        Icon(Icons.Rounded.ContentCut, contentDescription = null, modifier = Modifier.size(18.dp))
                    },
                    label = { Text(stringResource(R.string.print_toggle_auto_cut)) },
                    modifier = Modifier.testTag("print_toggle_auto_cut")
                )
            }

            if (settings.upiId.isBlank()) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Info,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.print_upi_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // Status Banners
            AnimatedVisibility(visible = errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = errorMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.weight(1f)
                        )
                        if (selectedPrinterAddress.isNotBlank()) {
                            TextButton(
                                onClick = {
                                    runWithBtPermission(PendingBtAction.PRINT_BILL) { btPermissionLauncher.launch(it) }
                                },
                                colors = ButtonDefaults.textButtonColors(
                                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                                ),
                                modifier = Modifier.heightIn(min = 48.dp)
                            ) {
                                Text(stringResource(R.string.print_retry_bt))
                            }
                        }
                    }
                }
            }

            AnimatedVisibility(visible = successMessage != null && errorMessage == null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = successMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            // Realistic Thermal Paper Slip Preview (always high-contrast dark ink on white paper)
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false)
                    .verticalScroll(rememberScrollState()),
                contentAlignment = Alignment.TopCenter
            ) {
                ThermalPaperPreviewCard(
                    document = previewDocument,
                    qrBitmap = qrBitmap
                )
            }

            HorizontalDivider()

            // Primary Action Row: Bluetooth Print + System Print/PDF Fallback
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = ::launchSystemPrint,
                    enabled = !isPrinting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("print_system_pdf_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PictureAsPdf,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("PDF / Print", maxLines = 1)
                }

                Button(
                    onClick = {
                        runWithBtPermission(PendingBtAction.PRINT_BILL) { btPermissionLauncher.launch(it) }
                    },
                    enabled = !isPrinting,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .heightIn(min = 48.dp)
                        .testTag("print_bluetooth_button")
                ) {
                    if (isPrinting) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = MaterialTheme.colorScheme.onPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Printing...")
                    } else {
                        Icon(
                            imageVector = Icons.Rounded.Bluetooth,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.print_bluetooth_cta), maxLines = 1)
                    }
                }
            }
        }
    }

    if (showPrinterPicker) {
        PairedPrinterPickerDialog(
            btStatus = btStatus,
            printers = pairedPrinters,
            selectedAddress = selectedPrinterAddress,
            onRefresh = { refreshPrinters() },
            onOpenSettings = {
                runCatching {
                    context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                }
            },
            onSelect = { printer ->
                selectedPrinterAddress = printer.address
                selectedPrinterName = printer.name
                ThermalPrinterPrefs.savePrinter(context, printer.address, printer.name)
                showPrinterPicker = false
                errorMessage = null
            },
            onDismiss = { showPrinterPicker = false }
        )
    }
}

@Composable
internal fun ThermalPaperPreviewCard(
    document: ThermalReceiptDocument,
    qrBitmap: Bitmap?
) {
    val is58 = document.paperWidth == ThermalPaperWidth.MM_58
    val maxPreviewWidth = if (is58) 268.dp else 360.dp
    val ink = Color(0xFF1A1A1A)

    // Physical thermal receipt fidelity: always crisp dark ink on white paper
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = Color(0xFFFCFCFA),
        tonalElevation = 1.dp,
        shadowElevation = 2.dp,
        border = BorderStroke(1.dp, Color(0xFFDADAD2)),
        modifier = Modifier
            .widthIn(max = maxPreviewWidth)
            .fillMaxWidth()
            .testTag("thermal_paper_preview")
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            document.lines.forEach { line ->
                val fontSize = when {
                    line.isDoubleSize && is58 -> 13.5.sp
                    line.isDoubleSize -> 15.sp
                    is58 -> 9.8.sp
                    else -> 8.8.sp
                }
                Text(
                    text = line.text,
                    color = ink,
                    fontFamily = MonoFontFamily,
                    fontSize = fontSize,
                    lineHeight = fontSize * 1.25f,
                    fontWeight = if (line.isBold) FontWeight.Bold else FontWeight.Normal,
                    textAlign = if (line.align == ReceiptLineAlign.CENTER) TextAlign.Center else TextAlign.Start,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            if (qrBitmap != null) {
                Spacer(modifier = Modifier.height(8.dp))
                document.qrCaption?.let { caption ->
                    Text(
                        text = caption,
                        color = ink,
                        fontFamily = MonoFontFamily,
                        fontSize = if (is58) 9.8.sp else 9.2.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        bitmap = qrBitmap.asImageBitmap(),
                        contentDescription = "UPI payment QR code for ${document.upiId}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .size(if (is58) 120.dp else 136.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(Color.White)
                            .padding(4.dp)
                    )
                }
                if (document.upiId.isNotBlank()) {
                    Text(
                        text = document.upiId,
                        color = ink.copy(alpha = 0.8f),
                        fontFamily = MonoFontFamily,
                        fontSize = 8.5.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun PairedPrinterPickerDialog(
    btStatus: BluetoothStatus,
    printers: List<PairedBluetoothPrinter>,
    selectedAddress: String,
    onRefresh: () -> Unit,
    onOpenSettings: () -> Unit,
    onSelect: (PairedBluetoothPrinter) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(stringResource(R.string.print_select_printer))
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("printer_picker_refresh")
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Refresh paired printers")
                }
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (btStatus == BluetoothStatus.Disabled) {
                    Text(
                        text = stringResource(R.string.print_bt_disabled),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else if (printers.isEmpty()) {
                    Text(
                        text = stringResource(R.string.print_no_paired_printers),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    printers.forEach { printer ->
                        val isSelected = printer.address == selectedAddress
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerLow
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(printer) }
                                .testTag("printer_option_${printer.address.replace(":", "")}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Print,
                                    contentDescription = null,
                                    tint = if (isSelected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = printer.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = printer.address,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.CheckCircle,
                                        contentDescription = "Selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                FilledTonalButton(
                    onClick = onOpenSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("printer_open_bt_settings")
                ) {
                    Icon(Icons.Rounded.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.print_open_bt_settings))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
