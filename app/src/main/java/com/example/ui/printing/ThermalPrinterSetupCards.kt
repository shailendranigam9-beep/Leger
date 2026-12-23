package com.example.ui.printing

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.BluetoothSearching
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.BluetoothDisabled
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudDone
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Devices
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MonoFontFamily

@Composable
internal fun ConnectionAndPairingCard(
    btStatus: BluetoothStatus,
    scanStatus: BluetoothStatus,
    pairedPrinters: List<PairedBluetoothPrinter>,
    discoveredDevices: List<DiscoveredBluetoothDevice>,
    selectedPrinterAddress: String,
    isScanning: Boolean,
    hasScannedOnce: Boolean,
    isPrinting: Boolean,
    onRefreshPaired: () -> Unit,
    onRequestPermissions: () -> Unit,
    onEnableBluetooth: () -> Unit,
    onToggleScan: () -> Unit,
    onSelectDefault: (PairedBluetoothPrinter) -> Unit,
    onPairDevice: (DiscoveredBluetoothDevice) -> Unit,
    onOpenBluetoothSettings: () -> Unit,
    onOpenAppSettings: () -> Unit
) {
    val unbondedNearby = discoveredDevices.filter { discovered ->
        !discovered.isBonded && pairedPrinters.none { it.address == discovered.address }
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (btStatus == BluetoothStatus.Ready) {
                            Icons.Rounded.Bluetooth
                        } else {
                            Icons.Rounded.BluetoothDisabled
                        },
                        contentDescription = null,
                        tint = if (btStatus == BluetoothStatus.Ready) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                    Text(
                        text = stringResource(R.string.printer_setup_bt_section),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                    )
                }
                IconButton(
                    onClick = onRefreshPaired,
                    enabled = !isPrinting,
                    modifier = Modifier.testTag("printer_setup_refresh_paired")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh paired printers"
                    )
                }
            }

            // Status / Permission / Bluetooth Enable Banner
            when {
                btStatus == BluetoothStatus.Unsupported -> {
                    StatusActionBanner(
                        message = stringResource(R.string.printer_setup_bt_unsupported),
                        isError = false
                    )
                }
                scanStatus == BluetoothStatus.PermissionRequired -> {
                    StatusActionBanner(
                        message = stringResource(R.string.printer_setup_bt_perm_desc),
                        isError = false,
                        primaryLabel = stringResource(R.string.printer_setup_grant_permission),
                        primaryTestTag = "printer_setup_grant_permission",
                        onPrimary = onRequestPermissions,
                        secondaryLabel = stringResource(R.string.printer_setup_open_app_settings),
                        onSecondary = onOpenAppSettings
                    )
                }
                btStatus == BluetoothStatus.Disabled -> {
                    StatusActionBanner(
                        message = stringResource(R.string.printer_setup_bt_disabled_desc),
                        isError = false,
                        primaryLabel = stringResource(R.string.printer_setup_enable_bt),
                        primaryTestTag = "printer_setup_enable_bt",
                        onPrimary = onEnableBluetooth
                    )
                }
            }

            // Paired Printers List
            Text(
                text = stringResource(R.string.printer_setup_paired_title),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            if (pairedPrinters.isEmpty()) {
                Text(
                    text = stringResource(R.string.printer_setup_no_paired_inline),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    pairedPrinters.forEach { printer ->
                        val isDefault = printer.address == selectedPrinterAddress
                        val isLikely = isLikelyThermalPrinterName(printer.name)
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isDefault) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                1.dp,
                                if (isDefault) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isPrinting) { onSelectDefault(printer) }
                                .testTag("setup_paired_${printer.address.replace(":", "")}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Icon(
                                    imageVector = if (isLikely) Icons.Rounded.Print else Icons.Rounded.Devices,
                                    contentDescription = null,
                                    tint = if (isDefault) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = printer.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (isDefault) {
                                            BadgePill(
                                                text = stringResource(R.string.printer_setup_default_badge),
                                                isHighlighted = true
                                            )
                                        } else if (isLikely) {
                                            BadgePill(
                                                text = stringResource(R.string.printer_setup_likely_badge),
                                                isHighlighted = false
                                            )
                                        }
                                    }
                                    Text(
                                        text = printer.address,
                                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isDefault) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = "Default printer selected",
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                } else {
                                    TextButton(
                                        onClick = { onSelectDefault(printer) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text(stringResource(R.string.printer_setup_set_default))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Scan & Settings Controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = onToggleScan,
                    enabled = btStatus != BluetoothStatus.Unsupported && !isPrinting,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1.25f)
                        .heightIn(min = 48.dp)
                        .testTag("printer_setup_scan_button")
                ) {
                    Icon(
                        imageVector = if (isScanning) Icons.Rounded.Stop else Icons.AutoMirrored.Rounded.BluetoothSearching,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = stringResource(
                            if (isScanning) R.string.printer_setup_stop_scan else R.string.printer_setup_scan
                        ),
                        maxLines = 1
                    )
                }

                OutlinedButton(
                    onClick = onOpenBluetoothSettings,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("printer_setup_open_bt_settings")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Settings,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("BT Settings", maxLines = 1)
                }
            }

            AnimatedVisibility(visible = isScanning) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    Text(
                        text = stringResource(R.string.printer_setup_scanning),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Discovered Nearby Devices
            if (unbondedNearby.isNotEmpty() || (hasScannedOnce && !isScanning)) {
                Text(
                    text = stringResource(R.string.printer_setup_nearby_title),
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (unbondedNearby.isEmpty() && hasScannedOnce && !isScanning) {
                Text(
                    text = stringResource(R.string.printer_setup_scan_empty),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                unbondedNearby.forEach { device ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("setup_discovered_${device.address.replace(":", "")}")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = if (device.isLikelyPrinter) Icons.Rounded.Print else Icons.Rounded.Devices,
                                contentDescription = null,
                                tint = if (device.isLikelyPrinter) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = device.name,
                                        style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (device.isLikelyPrinter) {
                                        BadgePill(
                                            text = stringResource(R.string.printer_setup_likely_badge),
                                            isHighlighted = false
                                        )
                                    }
                                }
                                val meta = buildString {
                                    append(device.address)
                                    device.rssi?.let { append(" • ${it} dBm") }
                                }
                                Text(
                                    text = meta,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (device.isBonding) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 8.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp
                                    )
                                    Text(
                                        text = stringResource(R.string.printer_setup_pairing),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            } else {
                                FilledTonalButton(
                                    onClick = { onPairDevice(device) },
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("pair_device_${device.address.replace(":", "")}")
                                ) {
                                    Text(stringResource(R.string.printer_setup_pair))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun PaperAndDefaultsCard(
    paperWidth: ThermalPaperWidth,
    includeUpiQr: Boolean,
    autoCut: Boolean,
    hasUpiId: Boolean,
    onPaperWidthChange: (ThermalPaperWidth) -> Unit,
    onIncludeUpiQrChange: (Boolean) -> Unit,
    onAutoCutChange: (Boolean) -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.printer_setup_defaults_section),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PhoneAndroid,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = stringResource(R.string.printer_setup_defaults_note),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                SegmentedButton(
                    selected = paperWidth == ThermalPaperWidth.MM_58,
                    onClick = { onPaperWidthChange(ThermalPaperWidth.MM_58) },
                    shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                    modifier = Modifier.testTag("setup_width_58mm")
                ) {
                    Text("${stringResource(R.string.print_paper_58mm)} (32 cols)", maxLines = 1)
                }
                SegmentedButton(
                    selected = paperWidth == ThermalPaperWidth.MM_80,
                    onClick = { onPaperWidthChange(ThermalPaperWidth.MM_80) },
                    shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                    modifier = Modifier.testTag("setup_width_80mm")
                ) {
                    Text("${stringResource(R.string.print_paper_80mm)} (48 cols)", maxLines = 1)
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onIncludeUpiQrChange(!includeUpiQr) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.QrCode2,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Include UPI QR code by default",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = if (hasUpiId) "Prints scan-to-pay QR on bills" else stringResource(R.string.print_upi_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = includeUpiQr,
                    onCheckedChange = onIncludeUpiQrChange,
                    modifier = Modifier.testTag("setup_toggle_upi_qr")
                )
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clickable { onAutoCutChange(!autoCut) },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.ContentCut,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Auto-cut paper after printing",
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium)
                        )
                        Text(
                            text = "Recommended for 80mm countertop cutters",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = autoCut,
                    onCheckedChange = onAutoCutChange,
                    modifier = Modifier.testTag("setup_toggle_auto_cut")
                )
            }
        }
    }
}

@Composable
internal fun ReceiptCustomizationCard(
    businessName: String,
    phone: String,
    address: String,
    gstin: String,
    headerNote: String,
    footerNote: String,
    hasUnsavedChanges: Boolean,
    isSaving: Boolean,
    onPhoneChange: (String) -> Unit,
    onAddressChange: (String) -> Unit,
    onGstinChange: (String) -> Unit,
    onHeaderNoteChange: (String) -> Unit,
    onFooterNoteChange: (String) -> Unit,
    onSave: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.printer_setup_receipt_section),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                        )
                        if (hasUnsavedChanges) {
                            BadgePill(
                                text = stringResource(R.string.printer_setup_unsaved_badge),
                                isHighlighted = true
                            )
                        }
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CloudDone,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = "${stringResource(R.string.printer_setup_receipt_sync_note)} • $businessName",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = phone,
                    onValueChange = { onPhoneChange(it.take(30)) },
                    label = { Text(stringResource(R.string.printer_setup_phone_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("setup_receipt_phone_input")
                )
                OutlinedTextField(
                    value = gstin,
                    onValueChange = { onGstinChange(it.take(30).uppercase()) },
                    label = { Text(stringResource(R.string.printer_setup_gstin_label)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("setup_receipt_gstin_input")
                )
            }

            OutlinedTextField(
                value = address,
                onValueChange = { onAddressChange(it.take(160)) },
                label = { Text(stringResource(R.string.printer_setup_address_label)) },
                minLines = 2,
                maxLines = 3,
                supportingText = { Text("${address.length}/160") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_receipt_address_input")
            )

            OutlinedTextField(
                value = headerNote,
                onValueChange = { onHeaderNoteChange(it.take(200)) },
                label = { Text(stringResource(R.string.printer_setup_header_note_label)) },
                placeholder = { Text(stringResource(R.string.printer_setup_header_note_hint)) },
                minLines = 2,
                maxLines = 3,
                supportingText = { Text("${headerNote.length}/200") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_receipt_header_input")
            )

            OutlinedTextField(
                value = footerNote,
                onValueChange = { onFooterNoteChange(it.take(200)) },
                label = { Text(stringResource(R.string.printer_setup_footer_note_label)) },
                placeholder = { Text(stringResource(R.string.printer_setup_footer_note_hint)) },
                minLines = 2,
                maxLines = 3,
                supportingText = { Text("${footerNote.length}/200") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("setup_receipt_footer_input")
            )

            Button(
                onClick = onSave,
                enabled = !isSaving && hasUnsavedChanges,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("setup_save_receipt_button")
            ) {
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Saving…")
                } else {
                    Text(stringResource(R.string.printer_setup_save_receipt))
                }
            }
        }
    }
}

@Composable
private fun StatusActionBanner(
    message: String,
    isError: Boolean,
    primaryLabel: String? = null,
    primaryTestTag: String = "",
    onPrimary: (() -> Unit)? = null,
    secondaryLabel: String? = null,
    onSecondary: (() -> Unit)? = null
) {
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.secondaryContainer
    val fg = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSecondaryContainer

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = bg,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.Top,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = fg,
                    modifier = Modifier.weight(1f)
                )
            }
            if (primaryLabel != null && onPrimary != null) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledTonalButton(
                        onClick = onPrimary,
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .then(if (primaryTestTag.isNotEmpty()) Modifier.testTag(primaryTestTag) else Modifier)
                    ) {
                        Text(primaryLabel)
                    }
                    if (secondaryLabel != null && onSecondary != null) {
                        TextButton(
                            onClick = onSecondary,
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text(secondaryLabel)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BadgePill(text: String, isHighlighted: Boolean) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = if (isHighlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondaryContainer
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = if (isHighlighted) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
        )
    }
}
