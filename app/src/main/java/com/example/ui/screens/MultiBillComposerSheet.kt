package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.KhataAccount
import com.example.ui.components.StockStepper
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal
import kotlin.math.max

/**
 * Multi-tab Bill Composer supporting simultaneous open bills, instant tab switching,
 * cloud-synced Hold/Park (no stock deduction), and atomic finalization to PAID/PENDING/Khata.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MultiBillComposerSheet(
    settings: BusinessSettings,
    inventory: List<InventoryItem>,
    khataAccounts: List<KhataAccount>,
    tabs: List<ComposerBillTab>,
    activeTabId: String,
    isBusy: Boolean,
    onUpdateTabs: (List<ComposerBillTab>, String) -> Unit,
    onCreateBlankTab: () -> Unit,
    onOpenCalculator: () -> Unit,
    onDismiss: () -> Unit,
    onHoldTab: (ComposerBillTab) -> Unit,
    onFinalizeTab: (ComposerBillTab, BillStatus) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol
    val activeTab = tabs.firstOrNull { it.tabId == activeTabId } ?: tabs.firstOrNull() ?: return

    var showInventoryPicker by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var errorText by remember(activeTab.tabId) { mutableStateOf<String?>(null) }
    var tabPendingClose by remember { mutableStateOf<ComposerBillTab?>(null) }

    fun mutateActive(transform: (ComposerBillTab) -> ComposerBillTab) {
        val nextTabs = tabs.map { if (it.tabId == activeTab.tabId) transform(it) else it }
        onUpdateTabs(nextTabs, activeTab.tabId)
        errorText = null
    }

    val subtotal = activeTab.items.sumOf { it.lineTotal }
    val discountPct = (activeTab.discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val discountAmt = subtotal * (discountPct / 100.0)
    val taxable = max(0.0, subtotal - discountAmt)
    val taxPct = (activeTab.taxInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val taxAmt = taxable * (taxPct / 100.0)
    val grandTotal = taxable + taxAmt

    val paidNowAmount = (activeTab.paidNowInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, grandTotal)
    val khataCreditAmount = max(0.0, grandTotal - paidNowAmount)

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
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = if (activeTab.isHeldInCloud) "Held bill" else "New invoice",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        text = activeTab.existingInvoiceNumber?.takeIf { it.isNotBlank() }
                            ?: "${settings.invoicePrefix}-${settings.nextInvoiceSeq}",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (activeTab.isHeldInCloud) MaterialTheme.colorScheme.secondary
                        else MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onOpenCalculator) {
                    Icon(Icons.Rounded.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Calculator")
                }
            }

            // Switchable Multi-Bill Tab Strip
            ComposerBillTabStrip(
                tabs = tabs,
                activeTabId = activeTab.tabId,
                currency = currency,
                onSelectTab = { nextId ->
                    onUpdateTabs(tabs, nextId)
                },
                onAddTab = onCreateBlankTab,
                onCloseTab = { closingId ->
                    val target = tabs.firstOrNull { it.tabId == closingId } ?: return@ComposerBillTabStrip
                    if (target.isDirty && target.items.isNotEmpty()) {
                        tabPendingClose = target
                    } else {
                        val remaining = tabs.filterNot { it.tabId == closingId }
                        if (remaining.isNotEmpty()) {
                            val nextActive = if (activeTab.tabId == closingId) remaining.last().tabId else activeTab.tabId
                            onUpdateTabs(remaining, nextActive)
                        }
                    }
                },
                modifier = Modifier.testTag("composer_tab_strip")
            )

            // Optional Hold Tag Input + Quick Chips
            HoldTagSection(
                holdTag = activeTab.holdTag,
                onHoldTagChange = { tag -> mutateActive { it.copy(holdTag = tag, isDirty = true) } }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = activeTab.customerName,
                    onValueChange = { v -> mutateActive { it.copy(customerName = v.take(100), isDirty = true) } },
                    label = { Text("Customer") },
                    placeholder = { Text("Walk-in Customer") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("bill_customer_input")
                )
                OutlinedTextField(
                    value = activeTab.customerPhone,
                    onValueChange = { v -> mutateActive { it.copy(customerPhone = v.take(30), isDirty = true) } },
                    label = { Text("Phone") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            // Add line item actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { showInventoryPicker = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("pick_inventory_item_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("From stock")
                }
                OutlinedButton(
                    onClick = { showCustomItemDialog = true },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("add_custom_item_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Custom line")
                }
            }

            // Line items list with soft stock warnings
            if (activeTab.items.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No items added yet. Pick from stock or add a custom line.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                activeTab.items.forEachIndexed { index, line ->
                    val invItem = if (line.itemId.isNotBlank()) inventory.firstOrNull { it.id == line.itemId } else null
                    val stockWarn = hasSoftStockWarning(line, inventory)
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(
                            1.dp,
                            if (stockWarn) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
                            else MaterialTheme.colorScheme.outlineVariant
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = line.name,
                                        style = MaterialTheme.typography.titleSmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${formatCurrency(line.unitPrice, currency)} ea • ${formatCurrency(line.lineTotal, currency)}",
                                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                StockStepper(
                                    quantity = line.quantity,
                                    onDecrement = {
                                        mutateActive { tab ->
                                            val updated = tab.items.toMutableList()
                                            if (line.quantity <= 1L) updated.removeAt(index)
                                            else updated[index] = line.copy(quantity = line.quantity - 1L)
                                            tab.copy(items = updated, isDirty = true)
                                        }
                                    },
                                    onIncrement = {
                                        mutateActive { tab ->
                                            val updated = tab.items.toMutableList()
                                            updated[index] = line.copy(quantity = line.quantity + 1L)
                                            tab.copy(items = updated, isDirty = true)
                                        }
                                    }
                                )
                            }
                            if (stockWarn && invItem != null) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.WarningAmber,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.tertiary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.composer_stock_warning, invItem.quantity),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = activeTab.discountInput,
                    onValueChange = { raw ->
                        val filtered = raw.filter { c -> c.isDigit() || c == '.' }.take(6)
                        mutateActive { it.copy(discountInput = filtered, isDirty = true) }
                    },
                    label = { Text("Discount %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = activeTab.taxInput,
                    onValueChange = { raw ->
                        val filtered = raw.filter { c -> c.isDigit() || c == '.' }.take(6)
                        mutateActive { it.copy(taxInput = filtered, isDirty = true) }
                    },
                    label = { Text("Tax %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = activeTab.notes,
                onValueChange = { v -> mutateActive { it.copy(notes = v.take(300), isDirty = true) } },
                label = { Text("Notes (optional)") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            // Totals breakdown
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    ComposerSummaryRow("Subtotal", formatCurrency(subtotal, currency))
                    if (discountAmt > 0.0) {
                        ComposerSummaryRow("Discount ($discountPct%)", "-${formatCurrency(discountAmt, currency)}")
                    }
                    ComposerSummaryRow("Tax (${formatPlainDecimal(taxPct)}%)", formatCurrency(taxAmt, currency))
                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 6.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Grand Total",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = formatCurrency(grandTotal, currency),
                            style = MaterialTheme.typography.headlineMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Khata Store Credit Toggle Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (activeTab.recordToKhata) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(
                    1.dp,
                    if (activeTab.recordToKhata) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.35f)
                    else MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = if (activeTab.recordToKhata) MaterialTheme.colorScheme.tertiary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Column {
                                Text(
                                    text = stringResource(R.string.khata_credit_button),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Text(
                                    text = "Record full or partial balance to customer Khata",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Switch(
                            checked = activeTab.recordToKhata,
                            onCheckedChange = { enabled ->
                                mutateActive { it.copy(recordToKhata = enabled) }
                            },
                            modifier = Modifier.testTag("bill_khata_switch")
                        )
                    }

                    if (activeTab.recordToKhata) {
                        if (khataAccounts.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(
                                    text = "Existing Khata customers",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    khataAccounts.take(12).forEach { acct ->
                                        val isPicked = activeTab.selectedKhataAccount?.id == acct.id
                                        FilterChip(
                                            selected = isPicked,
                                            onClick = {
                                                mutateActive { tab ->
                                                    if (isPicked) {
                                                        tab.copy(selectedKhataAccount = null)
                                                    } else {
                                                        tab.copy(
                                                            selectedKhataAccount = acct,
                                                            customerName = acct.customerName,
                                                            customerPhone = acct.customerPhone.ifBlank { tab.customerPhone },
                                                            isDirty = true
                                                        )
                                                    }
                                                }
                                            },
                                            label = { Text(acct.customerName, maxLines = 1) }
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = activeTab.paidNowInput,
                            onValueChange = { raw ->
                                val filtered = raw.filter { c -> c.isDigit() || c == '.' }.take(12)
                                mutateActive { it.copy(paidNowInput = filtered) }
                            },
                            label = { Text("Paid now ($currency)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("bill_khata_paid_now_input")
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("Full Credit (0)" to 0.0, "25%" to 0.25, "50%" to 0.50, "75%" to 0.75).forEach { (label, ratio) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        val nextVal = if (ratio == 0.0) "0" else formatPlainDecimal(grandTotal * ratio)
                                        mutateActive { it.copy(paidNowInput = nextVal) }
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.2f))

                        ComposerSummaryRow("Grand Total", formatCurrency(grandTotal, currency))
                        ComposerSummaryRow("Paid now", formatCurrency(paidNowAmount, currency))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Added to Khata",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                            Text(
                                text = formatCurrency(khataCreditAmount, currency),
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (activeTab.recordToKhata) "Upfront payment mode" else "Payment mode",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                PaymentModeSelector(
                    selectedMode = activeTab.paymentMode,
                    onSelectMode = { mode -> mutateActive { it.copy(paymentMode = mode) } },
                    testTagPrefix = "bill_composer_mode"
                )
            }

            if (errorText != null) {
                Text(
                    text = errorText ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            if (activeTab.recordToKhata) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { mutateActive { it.copy(recordToKhata = false) } },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(50.dp)
                    ) {
                        Text("Standard bill")
                    }
                    Button(
                        onClick = {
                            when {
                                activeTab.items.isEmpty() -> errorText = "Add at least one item."
                                activeTab.customerName.trim().isEmpty() ->
                                    errorText = "Enter a customer name for Khata credit."
                                else -> onFinalizeTab(
                                    activeTab,
                                    if (khataCreditAmount <= 0.005) BillStatus.PAID else BillStatus.PENDING
                                )
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(50.dp)
                            .testTag("save_bill_khata_button")
                    ) {
                        Icon(Icons.Rounded.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Save to Khata")
                    }
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            if (activeTab.items.isEmpty()) errorText = "Add at least one item before holding."
                            else onHoldTab(activeTab)
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.05f)
                            .height(50.dp)
                            .testTag("hold_bill_button")
                    ) {
                        Icon(
                            Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(
                                if (activeTab.isHeldInCloud) R.string.update_hold_cta else R.string.hold_bill_cta
                            ),
                            maxLines = 1
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (activeTab.items.isEmpty()) errorText = "Add at least one item."
                            else onFinalizeTab(activeTab, BillStatus.PENDING)
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(0.95f)
                            .height(50.dp)
                            .testTag("save_bill_pending_button")
                    ) {
                        Text("Pending", maxLines = 1)
                    }
                    Button(
                        onClick = {
                            if (activeTab.items.isEmpty()) errorText = "Add at least one item."
                            else onFinalizeTab(activeTab, BillStatus.PAID)
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.05f)
                            .height(50.dp)
                            .testTag("save_bill_paid_button")
                    ) {
                        Text("Mark Paid", maxLines = 1)
                    }
                }
            }
        }
    }

    tabPendingClose?.let { target ->
        AlertDialog(
            onDismissRequest = { tabPendingClose = null },
            title = { Text(stringResource(R.string.close_tab_unsaved_title)) },
            text = { Text(stringResource(R.string.close_tab_unsaved_desc)) },
            confirmButton = {
                Button(
                    onClick = {
                        tabPendingClose = null
                        onHoldTab(target)
                    }
                ) {
                    Text(stringResource(R.string.hold_bill_cta))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val closingId = target.tabId
                        tabPendingClose = null
                        val remaining = tabs.filterNot { it.tabId == closingId }
                        if (remaining.isNotEmpty()) {
                            val nextActive = if (activeTab.tabId == closingId) remaining.last().tabId else activeTab.tabId
                            onUpdateTabs(remaining, nextActive)
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text(stringResource(R.string.close_tab_discard))
                }
            }
        )
    }

    if (showInventoryPicker) {
        AlertDialog(
            onDismissRequest = { showInventoryPicker = false },
            title = { Text("Add from inventory") },
            text = {
                if (inventory.isEmpty()) {
                    Text("Your inventory is empty. Add items in the Inventory tab first or use Custom line.")
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(inventory, key = { "pick_${it.id}" }) { inv ->
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        mutateActive { tab ->
                                            val updated = tab.items.toMutableList()
                                            val existingIdx = updated.indexOfFirst { it.itemId == inv.id }
                                            if (existingIdx >= 0) {
                                                val current = updated[existingIdx]
                                                updated[existingIdx] = current.copy(quantity = current.quantity + 1L)
                                            } else {
                                                updated.add(
                                                    BillLineItem(
                                                        itemId = inv.id,
                                                        name = inv.name,
                                                        quantity = 1L,
                                                        unitPrice = inv.unitPrice
                                                    )
                                                )
                                            }
                                            tab.copy(items = updated, isDirty = true)
                                        }
                                        showInventoryPicker = false
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(inv.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                                        Text(
                                            text = "${inv.quantity} ${inv.unit} in stock",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = if (inv.isOutOfStock) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = formatCurrency(inv.unitPrice, currency),
                                        style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily),
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInventoryPicker = false }) {
                    Text(stringResource(R.string.cd_close))
                }
            }
        )
    }

    if (showCustomItemDialog) {
        var customName by remember { mutableStateOf("") }
        var customPrice by remember { mutableStateOf("") }
        var customQty by remember { mutableStateOf("1") }
        AlertDialog(
            onDismissRequest = { showCustomItemDialog = false },
            title = { Text("Add custom line item") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = customName,
                        onValueChange = { customName = it.take(100) },
                        label = { Text("Description") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = customPrice,
                            onValueChange = { customPrice = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                            label = { Text("Price ($currency)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1.3f)
                        )
                        OutlinedTextField(
                            value = customQty,
                            onValueChange = { customQty = it.filter(Char::isDigit).take(5) },
                            label = { Text("Qty") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(0.7f)
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val price = customPrice.toDoubleOrNull() ?: 0.0
                        val qty = (customQty.toLongOrNull() ?: 1L).coerceAtLeast(1L)
                        if (customName.isNotBlank() && price >= 0.0) {
                            mutateActive { tab ->
                                tab.copy(
                                    items = tab.items + BillLineItem(
                                        itemId = "",
                                        name = customName.trim(),
                                        quantity = qty,
                                        unitPrice = price
                                    ),
                                    isDirty = true
                                )
                            }
                            showCustomItemDialog = false
                        }
                    }
                ) {
                    Text("Add")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCustomItemDialog = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun ComposerSummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Medium
            )
        )
    }
}
