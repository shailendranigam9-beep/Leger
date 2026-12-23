package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.PurchaseLineItem
import com.example.data.PurchasePaymentStatus
import com.example.data.computePurchaseTotals
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal

private data class DraftPurchaseLine(
    val uid: Long,
    val itemId: String,
    val name: String,
    val existingStock: Long?,
    val unit: String,
    val qtyText: String,
    val costText: String
) {
    val parsedQty: Long get() = qtyText.toLongOrNull() ?: 0L
    val parsedCost: Double get() = costText.toDoubleOrNull() ?: 0.0
    val lineTotal: Double get() = parsedQty.coerceAtLeast(0L) * parsedCost.coerceAtLeast(0.0)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseComposerSheet(
    inventory: List<InventoryItem>,
    settings: BusinessSettings,
    isBusy: Boolean,
    initialSupplierName: String = "",
    initialSupplierPhone: String = "",
    onDismiss: () -> Unit,
    onSave: (
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        paymentMode: com.example.data.PaymentMode
    ) -> Unit
) {
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var supplierName by remember { mutableStateOf(initialSupplierName) }
    var supplierPhone by remember { mutableStateOf(initialSupplierPhone) }
    var invoiceNumber by remember { mutableStateOf("") }
    var taxInput by remember { mutableStateOf(formatPlainDecimal(settings.defaultTaxRate)) }
    var notes by remember { mutableStateOf("") }
    var paymentStatus by remember { mutableStateOf(PurchasePaymentStatus.PAID) }
    var paymentMode by remember { mutableStateOf(com.example.data.PaymentMode.CASH) }
    var partialPaidInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    var showStockPicker by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var nextLineUid by remember { mutableStateOf(1L) }
    val draftLines = remember { mutableStateListOf<DraftPurchaseLine>() }

    val lineItems = draftLines.map {
        PurchaseLineItem(
            itemId = it.itemId,
            name = it.name,
            quantity = it.parsedQty,
            unitCost = it.parsedCost
        )
    }
    val totals = computePurchaseTotals(
        items = lineItems,
        taxPercent = taxInput.toDoubleOrNull() ?: 0.0,
        selectedStatus = paymentStatus,
        partialPaidNow = partialPaidInput.toDoubleOrNull() ?: 0.0
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = stringResource(R.string.purchase_add_title),
                style = MaterialTheme.typography.headlineMedium
            )

            OutlinedTextField(
                value = supplierName,
                onValueChange = { supplierName = it.take(100); errorText = null },
                label = { Text("Supplier name *") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("purchase_supplier_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = supplierPhone,
                    onValueChange = { supplierPhone = it.take(30) },
                    label = { Text("Phone (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = { invoiceNumber = it.take(40) },
                    label = { Text("Supplier bill #") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("purchase_invoice_input")
                )
            }

            // Item picker controls
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilledTonalButton(
                    onClick = { showStockPicker = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("purchase_from_stock_button")
                ) {
                    Icon(
                        Icons.Rounded.Inventory2,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("From stock", maxLines = 1)
                }
                OutlinedButton(
                    onClick = { showCustomItemDialog = true },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("purchase_custom_item_button")
                ) {
                    Icon(
                        Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Custom item", maxLines = 1)
                }
            }

            if (draftLines.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Pick products from stock to auto-increment quantities and update unit cost price, or add a custom purchase item.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                draftLines.forEachIndexed { index, line ->
                    PurchaseLineEditorCard(
                        line = line,
                        currency = currency,
                        onQtyChange = { updated ->
                            draftLines[index] = line.copy(qtyText = updated.filter(Char::isDigit).take(7))
                            errorText = null
                        },
                        onCostChange = { updated ->
                            draftLines[index] = line.copy(
                                costText = updated.filter { c -> c.isDigit() || c == '.' }.take(12)
                            )
                            errorText = null
                        },
                        onRemove = { draftLines.removeAt(index) }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = taxInput,
                    onValueChange = { taxInput = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Tax %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it.take(300) },
                    label = { Text("Notes (optional)") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1.6f)
                )
            }

            // Payment Status selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Payment status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    PurchasePaymentStatus.entries.forEachIndexed { index, status ->
                        SegmentedButton(
                            selected = paymentStatus == status,
                            onClick = { paymentStatus = status; errorText = null },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = PurchasePaymentStatus.entries.size
                            ),
                            modifier = Modifier.testTag("purchase_status_${status.name.lowercase()}")
                        ) {
                            Text(status.label, maxLines = 1)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = paymentStatus == PurchasePaymentStatus.PARTIAL) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = partialPaidInput,
                        onValueChange = {
                            partialPaidInput = it.filter { c -> c.isDigit() || c == '.' }.take(12)
                            errorText = null
                        },
                        label = { Text("Paid now ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("purchase_partial_paid_input")
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        listOf(0.25, 0.5, 0.75).forEach { fraction ->
                            val pctLabel = "${(fraction * 100).toInt()}%"
                            FilterChip(
                                selected = false,
                                onClick = {
                                    partialPaidInput = formatPlainDecimal(totals.total * fraction)
                                },
                                label = { Text(pctLabel) }
                            )
                        }
                    }
                }
            }

            // Live totals card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SummaryRow("Subtotal", formatCurrency(totals.subtotal, currency))
                    if (totals.taxPercent > 0.0) {
                        SummaryRow(
                            "Tax (${formatPlainDecimal(totals.taxPercent)}%)",
                            formatCurrency(totals.taxAmount, currency)
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow(
                        label = "Grand total",
                        value = formatCurrency(totals.total, currency),
                        emphasize = true
                    )
                    if (paymentStatus != PurchasePaymentStatus.PAID && totals.total > 0.0) {
                        SummaryRow(
                            label = "Balance due",
                            value = formatCurrency(totals.balanceDue, currency),
                            emphasize = true,
                            valueColor = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (paymentStatus != PurchasePaymentStatus.UNPAID) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Payment mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PaymentModeSelector(
                        selectedMode = paymentMode,
                        onSelectMode = { paymentMode = it },
                        testTagPrefix = "purchase_composer_mode"
                    )
                }
            }

            if (errorText != null) {
                Text(
                    text = errorText ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        when {
                            supplierName.trim().isEmpty() -> errorText = "Enter a supplier name."
                            draftLines.isEmpty() -> errorText = "Add at least one item."
                            draftLines.any { it.parsedQty <= 0L } -> errorText = "Quantity must be at least 1 for every item."
                            draftLines.any { it.parsedCost < 0.0 } -> errorText = "Cost cannot be negative."
                            paymentStatus == PurchasePaymentStatus.PARTIAL &&
                                (partialPaidInput.toDoubleOrNull() ?: 0.0) <= 0.0 ->
                                errorText = "Enter the partial amount paid now."
                            else -> onSave(
                                supplierName,
                                supplierPhone,
                                invoiceNumber,
                                paymentStatus,
                                partialPaidInput.toDoubleOrNull() ?: 0.0,
                                lineItems,
                                taxInput.toDoubleOrNull() ?: 0.0,
                                notes,
                                paymentMode
                            )
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(50.dp)
                        .testTag("save_purchase_button")
                ) {
                    Text("Save purchase")
                }
            }
        }
    }

    if (showStockPicker) {
        StockPickerDialog(
            inventory = inventory,
            currency = currency,
            onDismiss = { showStockPicker = false },
            onSelect = { item ->
                val existingIndex = draftLines.indexOfFirst { it.itemId == item.id }
                if (existingIndex >= 0) {
                    val current = draftLines[existingIndex]
                    draftLines[existingIndex] = current.copy(qtyText = (current.parsedQty + 1L).toString())
                } else {
                    draftLines.add(
                        DraftPurchaseLine(
                            uid = nextLineUid++,
                            itemId = item.id,
                            name = item.name,
                            existingStock = item.quantity,
                            unit = item.unit,
                            qtyText = "10",
                            costText = formatPlainDecimal(item.costPrice)
                        )
                    )
                }
                showStockPicker = false
                errorText = null
            }
        )
    }

    if (showCustomItemDialog) {
        CustomPurchaseItemDialog(
            currency = currency,
            onDismiss = { showCustomItemDialog = false },
            onAdd = { name, qty, cost ->
                draftLines.add(
                    DraftPurchaseLine(
                        uid = nextLineUid++,
                        itemId = "",
                        name = name,
                        existingStock = null,
                        unit = "pcs",
                        qtyText = qty.toString(),
                        costText = formatPlainDecimal(cost)
                    )
                )
                showCustomItemDialog = false
                errorText = null
            }
        )
    }
}

@Composable
private fun PurchaseLineEditorCard(
    line: DraftPurchaseLine,
    currency: String,
    onQtyChange: (String) -> Unit,
    onCostChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = line.name,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (line.existingStock != null) {
                        val nextStock = line.existingStock + line.parsedQty.coerceAtLeast(0L)
                        Text(
                            text = "Stock: ${line.existingStock} → $nextStock ${line.unit}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.primary
                        )
                    } else {
                        Text(
                            text = "Custom item (not linked to stock)",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Text(
                    text = formatCurrency(line.lineTotal, currency),
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                )
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Remove line item",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = line.qtyText,
                    onValueChange = onQtyChange,
                    label = { Text("Qty") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = line.costText,
                    onValueChange = onCostChange,
                    label = { Text("Unit cost ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    }
}

@Composable
internal fun StockPickerDialog(
    inventory: List<InventoryItem>,
    currency: String,
    onDismiss: () -> Unit,
    onSelect: (InventoryItem) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(inventory, query) {
        val q = query.trim().lowercase()
        inventory.filter {
            q.isEmpty() || it.name.lowercase().contains(q) || it.sku.lowercase().contains(q)
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Select stock item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text("Search name or SKU") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                if (filtered.isEmpty()) {
                    Text(
                        text = if (inventory.isEmpty()) "No items in inventory yet. Add a custom item instead."
                        else "No matching stock items.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 12.dp)
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 280.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        items(filtered, key = { it.id }) { item ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelect(item) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = item.name,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "In stock: ${item.quantity} ${item.unit}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = formatCurrency(item.costPrice, currency),
                                        style = MaterialTheme.typography.labelMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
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

@Composable
internal fun CustomPurchaseItemDialog(
    currency: String,
    onDismiss: () -> Unit,
    onAdd: (String, Long, Double) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var qty by remember { mutableStateOf("1") }
    var cost by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add custom item") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it.take(120); errorText = null },
                    label = { Text("Item name *") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = qty,
                        onValueChange = { qty = it.filter(Char::isDigit).take(7) },
                        label = { Text("Qty") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = cost,
                        onValueChange = { cost = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text("Unit cost ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1.3f)
                    )
                }
                if (errorText != null) {
                    Text(
                        text = errorText ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val cleanName = name.trim()
                    val parsedQty = qty.toLongOrNull() ?: 0L
                    val parsedCost = cost.toDoubleOrNull()
                    when {
                        cleanName.isEmpty() -> errorText = "Enter an item name."
                        parsedQty <= 0L -> errorText = "Enter quantity above 0."
                        parsedCost == null || parsedCost < 0.0 -> errorText = "Enter a valid unit cost."
                        else -> onAdd(cleanName, parsedQty, parsedCost)
                    }
                }
            ) {
                Text("Add")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
