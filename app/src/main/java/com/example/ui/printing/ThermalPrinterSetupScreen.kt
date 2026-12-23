package com.example.ui.printing

import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.BusinessSettings
import kotlinx.coroutines.launch

/**
 * Full-screen Thermal Printer Setup & Receipt Customization workspace.
 * - Device-local: paired printer MAC/name, 58mm/80mm default width, UPI QR & Auto-cut toggles
 * - Cloud-synced (Firestore BusinessSettings): phone, address, GSTIN, header note, footer note
 * - Live sample receipt preview + Bluetooth ESC/POS and Android Print/PDF test printing
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThermalPrinterSetupScreen(
    settings: BusinessSettings,
    isSaving: Boolean,
    onSaveReceiptTemplate: (
        phone: String,
        address: String,
        gstin: String,
        headerNote: String,
        footerNote: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onNotify: (String) -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    BackHandler(onBack = onBack)

    // Device-local hardware defaults
    val initialPrefs = remember(context) { ThermalPrinterPrefs.load(context) }
    var paperWidth by remember { mutableStateOf(initialPrefs.paperWidth) }
    var includeUpiQr by remember { mutableStateOf(initialPrefs.includeUpiQr) }
    var autoCut by remember { mutableStateOf(initialPrefs.autoCut) }
    var selectedPrinterAddress by remember { mutableStateOf(initialPrefs.lastPrinterAddress) }
    var selectedPrinterName by remember { mutableStateOf(initialPrefs.lastPrinterName) }

    // Bluetooth discovery & bonding state
    var btStatus by remember { mutableStateOf(BluetoothThermalPrinter.checkStatus(context)) }
    var scanStatus by remember { mutableStateOf(BluetoothThermalPrinter.checkScanStatus(context)) }
    var pairedPrinters by remember { mutableStateOf<List<PairedBluetoothPrinter>>(emptyList()) }
    var discoveredMap by remember { mutableStateOf<Map<String, DiscoveredBluetoothDevice>>(emptyMap()) }
    var isScanning by remember { mutableStateOf(false) }
    var hasScannedOnce by remember { mutableStateOf(false) }
    var pendingScanAfterPermission by remember { mutableStateOf(false) }

    // Cloud-synced receipt branding draft state
    var phone by remember(settings.receiptPhone) { mutableStateOf(settings.receiptPhone) }
    var address by remember(settings.receiptAddress) { mutableStateOf(settings.receiptAddress) }
    var gstin by remember(settings.receiptGstin) { mutableStateOf(settings.receiptGstin) }
    var headerNote by remember(settings.receiptHeaderNote) { mutableStateOf(settings.receiptHeaderNote) }
    var footerNote by remember(settings.receiptFooterNote) { mutableStateOf(settings.receiptFooterNote) }

    var isPrinting by remember { mutableStateOf(false) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var bannerIsError by remember { mutableStateOf(false) }

    val hasUnsavedChanges = phone.trim() != settings.receiptPhone.trim() ||
        address.trim() != settings.receiptAddress.trim() ||
        gstin.trim() != settings.receiptGstin.trim() ||
        headerNote.trim() != settings.receiptHeaderNote.trim() ||
        footerNote.trim() != settings.receiptFooterNote.trim()

    val draftSettings = remember(settings, phone, address, gstin, headerNote, footerNote) {
        settings.copy(
            receiptPhone = phone.trim(),
            receiptAddress = address.trim(),
            receiptGstin = gstin.trim(),
            receiptHeaderNote = headerNote.trim(),
            receiptFooterNote = footerNote.trim()
        )
    }

    val previewDocument = remember(draftSettings, paperWidth, includeUpiQr) {
        buildSampleReceiptPreview(
            settings = draftSettings,
            paperWidth = paperWidth,
            includeUpiQr = includeUpiQr,
            asciiCurrency = false
        )
    }
    val escPosTestDocument = remember(draftSettings, paperWidth, includeUpiQr) {
        buildSampleReceiptPreview(
            settings = draftSettings,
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

    fun refreshBluetooth() {
        btStatus = BluetoothThermalPrinter.checkStatus(context)
        scanStatus = BluetoothThermalPrinter.checkScanStatus(context)
        pairedPrinters = if (btStatus == BluetoothStatus.Ready) {
            BluetoothThermalPrinter.listPairedPrinters(context)
        } else {
            emptyList()
        }
    }

    fun beginDiscovery() {
        bannerMessage = null
        hasScannedOnce = true
        discoveredMap = emptyMap()
        BluetoothThermalPrinter.startDiscovery(context)
            .onSuccess {
                isScanning = true
            }
            .onFailure { err ->
                isScanning = false
                bannerIsError = true
                bannerMessage = err.message ?: "Unable to scan for Bluetooth printers."
            }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        refreshBluetooth()
        if (pendingScanAfterPermission && scanStatus == BluetoothStatus.Ready) {
            pendingScanAfterPermission = false
            beginDiscovery()
        } else if (scanStatus == BluetoothStatus.PermissionRequired) {
            pendingScanAfterPermission = false
            bannerIsError = true
            bannerMessage = context.getString(R.string.print_bt_permission_denied)
        } else if (scanStatus == BluetoothStatus.Disabled) {
            pendingScanAfterPermission = false
            bannerIsError = false
            bannerMessage = context.getString(R.string.print_bt_disabled)
        }
    }

    val enableBtLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        refreshBluetooth()
    }

    // Initial paired-printer load
    LaunchedEffect(Unit) {
        refreshBluetooth()
    }

    // Lifecycle-scoped Bluetooth discovery & bond-state BroadcastReceiver
    DisposableEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                if (intent == null) return
                when (intent.action) {
                    BluetoothAdapter.ACTION_STATE_CHANGED -> {
                        refreshBluetooth()
                        if (btStatus != BluetoothStatus.Ready) {
                            isScanning = false
                        }
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                        isScanning = true
                    }
                    BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                        isScanning = false
                    }
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = extractBluetoothDevice(intent) ?: return
                        val addr = device.address ?: return
                        val name = BluetoothThermalPrinter.safeDeviceName(context, device)
                        val bondState = BluetoothThermalPrinter.safeBondState(context, device)
                        val rawRssi = intent.getShortExtra(BluetoothDevice.EXTRA_RSSI, Short.MIN_VALUE)
                        val rssi = rawRssi.takeIf { it != Short.MIN_VALUE }?.toInt()
                        val entry = DiscoveredBluetoothDevice(
                            name = name,
                            address = addr,
                            isBonded = bondState == BluetoothDevice.BOND_BONDED,
                            isBonding = bondState == BluetoothDevice.BOND_BONDING,
                            rssi = rssi
                        )
                        discoveredMap = discoveredMap + (addr to entry)
                    }
                    BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                        val device = extractBluetoothDevice(intent) ?: return
                        val addr = device.address ?: return
                        val name = BluetoothThermalPrinter.safeDeviceName(context, device)
                        val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.BOND_NONE)
                        when (bondState) {
                            BluetoothDevice.BOND_BONDING -> {
                                val existing = discoveredMap[addr]
                                discoveredMap = discoveredMap + (addr to DiscoveredBluetoothDevice(
                                    name = name,
                                    address = addr,
                                    isBonded = false,
                                    isBonding = true,
                                    rssi = existing?.rssi
                                ))
                            }
                            BluetoothDevice.BOND_BONDED -> {
                                discoveredMap = discoveredMap - addr
                                refreshBluetooth()
                                selectedPrinterAddress = addr
                                selectedPrinterName = name
                                ThermalPrinterPrefs.savePrinter(context, addr, name)
                                bannerIsError = false
                                bannerMessage = "Paired and set $name as default printer."
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            BluetoothDevice.BOND_NONE -> {
                                val existing = discoveredMap[addr]
                                if (existing != null) {
                                    discoveredMap = discoveredMap + (addr to existing.copy(
                                        isBonded = false,
                                        isBonding = false
                                    ))
                                }
                            }
                        }
                    }
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)

        onDispose {
            BluetoothThermalPrinter.cancelDiscovery(context)
            runCatching { context.unregisterReceiver(receiver) }
        }
    }

    fun handleToggleScan() {
        if (isScanning) {
            BluetoothThermalPrinter.cancelDiscovery(context)
            isScanning = false
            return
        }
        refreshBluetooth()
        when (scanStatus) {
            BluetoothStatus.Unsupported -> {
                bannerIsError = true
                bannerMessage = context.getString(R.string.printer_setup_bt_unsupported)
            }
            BluetoothStatus.PermissionRequired -> {
                pendingScanAfterPermission = true
                permissionLauncher.launch(BluetoothThermalPrinter.requiredScanPermissions())
            }
            BluetoothStatus.Disabled -> {
                bannerIsError = false
                bannerMessage = context.getString(R.string.print_bt_disabled)
                runCatching {
                    enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                }
            }
            BluetoothStatus.Ready -> beginDiscovery()
        }
    }

    fun handleTestBluetoothPrint() {
        bannerMessage = null
        refreshBluetooth()
        when {
            btStatus == BluetoothStatus.Unsupported -> {
                bannerIsError = true
                bannerMessage = context.getString(R.string.printer_setup_bt_unsupported)
            }
            btStatus == BluetoothStatus.PermissionRequired -> {
                permissionLauncher.launch(BluetoothThermalPrinter.requiredScanPermissions())
            }
            btStatus == BluetoothStatus.Disabled -> {
                bannerIsError = true
                bannerMessage = context.getString(R.string.print_bt_disabled)
            }
            selectedPrinterAddress.isBlank() -> {
                bannerIsError = true
                bannerMessage = "Select or pair a default Bluetooth printer above first."
            }
            else -> {
                isPrinting = true
                scope.launch {
                    val bytes = EscPosEncoder.encode(escPosTestDocument, autoCut = autoCut)
                    val result = BluetoothThermalPrinter.sendBytes(context, selectedPrinterAddress, bytes)
                    isPrinting = false
                    result.onSuccess {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        val msg = context.getString(R.string.print_bt_test_sent)
                        bannerIsError = false
                        bannerMessage = msg
                        onNotify(msg)
                    }.onFailure { err ->
                        bannerIsError = true
                        bannerMessage = err.message ?: "Bluetooth test print failed."
                    }
                }
            }
        }
    }

    fun handleTestPdfPrint() {
        bannerMessage = null
        ThermalPdfPrinter.printReceipt(context, previewDocument, "Ledgerly_Test_Receipt")
            .onFailure { err ->
                bannerIsError = true
                bannerMessage = err.message ?: "Unable to open system print dialog."
            }
    }

    val sortedDiscovered = remember(discoveredMap) {
        sortDiscoveredBluetoothDevices(discoveredMap.values.toList())
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.printer_setup_title),
                        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold)
                    )
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("printer_setup_back")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 28.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // Global Feedback Banner
                AnimatedVisibility(visible = bannerMessage != null) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (bannerIsError) {
                            MaterialTheme.colorScheme.errorContainer
                        } else {
                            MaterialTheme.colorScheme.primaryContainer
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (bannerIsError) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (bannerIsError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.primary
                                }
                            )
                            Text(
                                text = bannerMessage.orEmpty(),
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                                color = if (bannerIsError) {
                                    MaterialTheme.colorScheme.onErrorContainer
                                } else {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                // 1. Bluetooth Connection, Discovery & Pairing Card
                ConnectionAndPairingCard(
                    btStatus = btStatus,
                    scanStatus = scanStatus,
                    pairedPrinters = pairedPrinters,
                    discoveredDevices = sortedDiscovered,
                    selectedPrinterAddress = selectedPrinterAddress,
                    isScanning = isScanning,
                    hasScannedOnce = hasScannedOnce,
                    isPrinting = isPrinting,
                    onRefreshPaired = ::refreshBluetooth,
                    onRequestPermissions = {
                        pendingScanAfterPermission = false
                        permissionLauncher.launch(BluetoothThermalPrinter.requiredScanPermissions())
                    },
                    onEnableBluetooth = {
                        runCatching {
                            enableBtLauncher.launch(Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))
                        }
                    },
                    onToggleScan = ::handleToggleScan,
                    onSelectDefault = { printer ->
                        selectedPrinterAddress = printer.address
                        selectedPrinterName = printer.name
                        ThermalPrinterPrefs.savePrinter(context, printer.address, printer.name)
                        bannerIsError = false
                        bannerMessage = "${printer.name} set as default printer."
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onPairDevice = { device ->
                        bannerMessage = null
                        isScanning = false
                        BluetoothThermalPrinter.pairDevice(context, device.address)
                            .onFailure { err ->
                                bannerIsError = true
                                bannerMessage = err.message ?: "Could not start pairing."
                            }
                    },
                    onOpenBluetoothSettings = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                        }
                    },
                    onOpenAppSettings = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        }
                    }
                )

                // 2. Device-Local Paper & Printer Defaults
                PaperAndDefaultsCard(
                    paperWidth = paperWidth,
                    includeUpiQr = includeUpiQr,
                    autoCut = autoCut,
                    hasUpiId = settings.upiId.isNotBlank(),
                    onPaperWidthChange = { next ->
                        paperWidth = next
                        ThermalPrinterPrefs.savePaperWidth(context, next)
                    },
                    onIncludeUpiQrChange = { next ->
                        includeUpiQr = next
                        ThermalPrinterPrefs.saveIncludeUpiQr(context, next)
                    },
                    onAutoCutChange = { next ->
                        autoCut = next
                        ThermalPrinterPrefs.saveAutoCut(context, next)
                    }
                )

                // 3. Cloud-Synced Receipt Details & Notes
                ReceiptCustomizationCard(
                    businessName = settings.businessName.ifBlank { "Ledgerly Store" },
                    phone = phone,
                    address = address,
                    gstin = gstin,
                    headerNote = headerNote,
                    footerNote = footerNote,
                    hasUnsavedChanges = hasUnsavedChanges,
                    isSaving = isSaving,
                    onPhoneChange = { phone = it },
                    onAddressChange = { address = it },
                    onGstinChange = { gstin = it },
                    onHeaderNoteChange = { headerNote = it },
                    onFooterNoteChange = { footerNote = it },
                    onSave = {
                        onSaveReceiptTemplate(
                            phone.trim(),
                            address.trim(),
                            gstin.trim(),
                            headerNote.trim(),
                            footerNote.trim()
                        ) {
                            bannerIsError = false
                            bannerMessage = "Receipt header, footer & business info saved across devices."
                        }
                    }
                )

                // 4. Live 58mm/80mm Sample Preview & Test Print
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.printer_setup_preview_section),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                                )
                                Text(
                                    text = "${paperWidth.mm}mm (${paperWidth.charsPerLine} cols) • ${selectedPrinterName.ifBlank { "No default printer" }}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }

                        ThermalPaperPreviewCard(
                            document = previewDocument,
                            qrBitmap = qrBitmap
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = ::handleTestPdfPrint,
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .heightIn(min = 48.dp)
                                    .testTag("setup_test_pdf_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PictureAsPdf,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.printer_setup_test_pdf),
                                    maxLines = 1
                                )
                            }

                            Button(
                                onClick = ::handleTestBluetoothPrint,
                                enabled = !isPrinting,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1.25f)
                                    .heightIn(min = 48.dp)
                                    .testTag("setup_test_bt_button")
                            ) {
                                if (isPrinting) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Printing…")
                                } else {
                                    Icon(
                                        imageVector = Icons.Rounded.Bluetooth,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = stringResource(R.string.printer_setup_test_bt),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
private fun extractBluetoothDevice(intent: Intent): BluetoothDevice? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
    } else {
        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
    }
