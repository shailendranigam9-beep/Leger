package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.data.computePurchaseReturnTotals
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal

private data class DraftReturnLine(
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
fun PurchaseReturnComposerSheet(
    inventory: List<InventoryItem>,
    settings: BusinessSettings,
    sourcePurchase: Purchase?,
    suggestedReturnNumber: String,
    isBusy: Boolean,
    initialSupplierName: String = "",
    initialSupplierPhone: String = "",
    onDismiss: () -> Unit,
    onSave: (
        returnNumber: String,
        linkedPurchaseId: String,
        linkedInvoiceNumber: String,
        supplierName: String,
        supplierPhone: String,
        reason: PurchaseReturnReason,
        settlementStatus: ReturnSettlementStatus,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String
    ) -> Unit
) {
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val inventoryById = remember(inventory) { inventory.associateBy { it.id } }

    var returnNumber by remember { mutableStateOf(suggestedReturnNumber) }
    var supplierName by remember { mutableStateOf(sourcePurchase?.supplierName ?: initialSupplierName) }
    var supplierPhone by remember { mutableStateOf(sourcePurchase?.supplierPhone ?: initialSupplierPhone) }
    var reason by remember { mutableStateOf(PurchaseReturnReason.DAMAGED) }
    var settlementStatus by remember { mutableStateOf(ReturnSettlementStatus.PENDING_CREDIT) }
    var taxInput by remember {
        mutableStateOf(
            if (sourcePurchase != null) formatPlainDecimal(sourcePurchase.taxPercent)
            else formatPlainDecimal(settings.defaultTaxRate)
        )
    }
    var notes by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    var showStockPicker by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var nextLineUid by remember { mutableStateOf((sourcePurchase?.items?.size ?: 0).toLong() + 1L) }

    val draftLines = remember {
        mutableStateListOf<DraftReturnLine>().apply {
            sourcePurchase?.items?.forEachIndexed { idx, line ->
                val matched = inventoryById[line.itemId]
                add(
                    DraftReturnLine(
                        uid = (idx + 1).toLong(),
                        itemId = line.itemId,
                        name = line.name,
                        existingStock = matched?.quantity,
                        unit = matched?.unit ?: "pcs",
                        qtyText = line.quantity.coerceAtLeast(1L).toString(),
                        costText = formatPlainDecimal(line.unitCost)
                    )
                )
            }
        }
    }

    val lineItems = draftLines.map {
        PurchaseLineItem(
            itemId = it.itemId,
            name = it.name,
            quantity = it.parsedQty,
            unitCost = it.parsedCost
        )
    }
    val totals = computePurchaseReturnTotals(
        items = lineItems,
        taxPercent = taxInput.toDoubleOrNull() ?: 0.0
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
                text = stringResource(R.string.purchase_new_debit_note),
                style = MaterialTheme.typography.headlineMedium
            )

            AnimatedVisibility(visible = sourcePurchase != null) {
                sourcePurchase?.let { src ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ReceiptLong,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(18.dp)
                            )
                            val refLabel = if (src.invoiceNumber.isNotBlank()) "Bill #${src.invoiceNumber}" else src.supplierName
                            Text(
                                text = "Linked to $refLabel — remove or adjust items you're returning.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = returnNumber,
                    onValueChange = { returnNumber = it.take(40) },
                    label = { Text("Debit note #") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("return_number_input")
                )
                OutlinedTextField(
                    value = supplierPhone,
                    onValueChange = { supplierPhone = it.take(30) },
                    label = { Text("Phone (optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = supplierName,
                onValueChange = { supplierName = it.take(100); errorText = null },
                label = { Text("Supplier name *") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("return_supplier_name_input")
            )

            // Return Reason Chips
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Return reason",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PurchaseReturnReason.entries.forEach { option ->
                        FilterChip(
                            selected = reason == option,
                            onClick = { reason = option },
                            label = { Text(option.label) },
                            modifier = Modifier.testTag("return_reason_${option.name.lowercase()}")
                        )
                    }
                }
            }

            // Add Items Buttons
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
                        .testTag("return_from_stock_button")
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
                        .testTag("return_custom_item_button")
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
                        text = "Pick stock items to automatically deduct returned quantities from inventory, or add a custom returned item.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            } else {
                draftLines.forEachIndexed { index, line ->
                    val currentStock = if (line.itemId.isNotBlank()) inventoryById[line.itemId]?.quantity else line.existingStock
                    ReturnLineEditorCard(
                        line = line,
                        liveStock = currentStock,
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

            // Settlement Status Selector
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Settlement status",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    val statuses = listOf(
                        ReturnSettlementStatus.PENDING_CREDIT to "Pending",
                        ReturnSettlementStatus.ADJUSTED to "Adjusted",
                        ReturnSettlementStatus.REFUNDED to "Refunded"
                    )
                    statuses.forEachIndexed { index, (status, shortLabel) ->
                        SegmentedButton(
                            selected = settlementStatus == status,
                            onClick = { settlementStatus = status },
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = statuses.size
                            ),
                            modifier = Modifier.testTag("return_status_${status.name.lowercase()}")
                        ) {
                            Text(shortLabel, maxLines = 1)
                        }
                    }
                }
            }

            // Live Totals Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.45f),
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
                        label = "Debit Note total",
                        value = formatCurrency(totals.total, currency),
                        emphasize = true,
                        valueColor = MaterialTheme.colorScheme.onTertiaryContainer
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
                            draftLines.isEmpty() -> errorText = "Add at least one returned item."
                            draftLines.any { it.parsedQty <= 0L } -> errorText = "Quantity must be at least 1 for every item."
                            draftLines.any { it.parsedCost < 0.0 } -> errorText = "Unit cost cannot be negative."
                            else -> onSave(
                                returnNumber,
                                sourcePurchase?.id.orEmpty(),
                                sourcePurchase?.invoiceNumber.orEmpty(),
                                supplierName,
                                supplierPhone,
                                reason,
                                settlementStatus,
                                lineItems,
                                taxInput.toDoubleOrNull() ?: 0.0,
                                notes
                            )
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.5f)
                        .height(50.dp)
                        .testTag("save_return_button")
                ) {
                    Text("Save Debit Note")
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
                        DraftReturnLine(
                            uid = nextLineUid++,
                            itemId = item.id,
                            name = item.name,
                            existingStock = item.quantity,
                            unit = item.unit,
                            qtyText = "1",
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
                    DraftReturnLine(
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
private fun ReturnLineEditorCard(
    line: DraftReturnLine,
    liveStock: Long?,
    currency: String,
    onQtyChange: (String) -> Unit,
    onCostChange: (String) -> Unit,
    onRemove: () -> Unit
) {
    val qty = line.parsedQty.coerceAtLeast(0L)
    val exceedsStock = liveStock != null && qty > liveStock
    val nextStock = liveStock?.let { (it - qty).coerceAtLeast(0L) }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (exceedsStock) MaterialTheme.colorScheme.error.copy(alpha = 0.65f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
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
                    if (liveStock != null && nextStock != null) {
                        Text(
                            text = "Stock: $liveStock → $nextStock ${line.unit}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = if (nextStock == 0L || exceedsStock) MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.onSurfaceVariant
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
                        contentDescription = "Remove returned item",
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            if (exceedsStock) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = "Exceeds current stock ($liveStock ${line.unit}) — stock will floor at 0.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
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
                    label = { Text("Return qty") },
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
