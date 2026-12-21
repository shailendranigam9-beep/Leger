package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.UiState
import com.example.ui.PendingBillDraft
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.StockStepper
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import kotlin.math.max

@Composable
fun BillingScreen(
    billsState: UiState<List<Bill>>,
    inventoryState: UiState<List<InventoryItem>>,
    settings: BusinessSettings,
    isBusy: Boolean,
    openComposerTrigger: Boolean,
    prefilledDraft: PendingBillDraft?,
    onComposerTriggerConsumed: () -> Unit,
    onPrefilledDraftConsumed: () -> Unit,
    onOpenCalculator: () -> Unit,
    onOpenVoiceBilling: () -> Unit,
    onCreateBill: (
        customerName: String,
        customerPhone: String,
        status: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onMarkPaid: (String, () -> Unit) -> Unit,
    onUpdateNotes: (String, String, () -> Unit) -> Unit,
    onDeleteBill: (String, () -> Unit) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val bills = (billsState as? UiState.Success)?.data ?: emptyList()
    val inventory = (inventoryState as? UiState.Success)?.data ?: emptyList()

    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<BillStatus?>(null) }
    var showComposer by remember { mutableStateOf(false) }
    var activeDraft by remember { mutableStateOf<PendingBillDraft?>(null) }
    var selectedBillId by remember { mutableStateOf<String?>(null) }
    var billToDelete by remember { mutableStateOf<Bill?>(null) }

    val selectedBill = bills.firstOrNull { it.id == selectedBillId }

    LaunchedEffect(openComposerTrigger) {
        if (openComposerTrigger) {
            activeDraft = prefilledDraft
            showComposer = true
            onComposerTriggerConsumed()
            if (prefilledDraft != null) onPrefilledDraftConsumed()
        }
    }

    val filteredBills by remember(bills, searchQuery, statusFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            bills.filter { bill ->
                val matchesStatus = statusFilter == null || bill.billStatus == statusFilter
                val matchesQuery = q.isEmpty() ||
                    bill.customerName.lowercase().contains(q) ||
                    bill.invoiceNumber.lowercase().contains(q)
                matchesStatus && matchesQuery
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search customer or invoice #") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("billing_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All (${bills.size})") }
                    )
                    BillStatus.entries.forEach { st ->
                        val count = bills.count { it.billStatus == st }
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text("${st.label} ($count)") }
                        )
                    }
                }
            }

            when (billsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    ErrorBanner(message = billsState.message)
                }
                is UiState.Success -> {
                    if (filteredBills.isEmpty()) {
                        EmptyStateCard(
                            title = if (bills.isEmpty()) stringResource(R.string.empty_bills_title)
                            else "No matching invoices",
                            description = if (bills.isEmpty()) stringResource(R.string.empty_bills_desc)
                            else "Try another search query or status tab.",
                            actionLabel = if (bills.isEmpty()) "New bill" else null,
                            onAction = if (bills.isEmpty()) {
                                {
                                    activeDraft = null
                                    showComposer = true
                                }
                            } else null
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Text(
                                    text = "${filteredBills.size} invoice${if (filteredBills.size == 1) "" else "s"} • Sum ${formatCurrency(filteredBills.sumOf { it.total }, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(filteredBills, key = { it.id }) { bill ->
                                BillListCard(
                                    bill = bill,
                                    currency = currency,
                                    onClick = { selectedBillId = bill.id }
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FloatingActionButton(
                onClick = onOpenVoiceBilling,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("voice_bill_fab")
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice billing")
            }
            FloatingActionButton(
                onClick = {
                    activeDraft = null
                    showComposer = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("new_bill_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Create new bill")
            }
        }
    }

    if (showComposer) {
        NewBillComposerSheet(
            settings = settings,
            inventory = inventory,
            prefilledDraft = activeDraft,
            isBusy = isBusy,
            onOpenCalculator = {
                showComposer = false
                activeDraft = null
                onOpenCalculator()
            },
            onDismiss = {
                showComposer = false
                activeDraft = null
            },
            onSubmit = { customer, phone, status, lineItems, discountPct, taxPct, notes ->
                onCreateBill(customer, phone, status, lineItems, discountPct, taxPct, notes) {
                    showComposer = false
                    activeDraft = null
                }
            }
        )
    }

    selectedBill?.let { bill ->
        BillDetailSheet(
            bill = bill,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { selectedBillId = null },
            onMarkPaid = { onMarkPaid(bill.id) {} },
            onSaveNotes = { updatedNotes -> onUpdateNotes(bill.id, updatedNotes) {} },
            onRequestDelete = { billToDelete = bill }
        )
    }

    billToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { billToDelete = null },
            title = { Text("Delete ${target.invoiceNumber}?") },
            text = { Text("This permanently removes the invoice record for ${target.customerName}.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBill(target.id) {
                            billToDelete = null
                            selectedBillId = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { billToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun BillListCard(
    bill: Bill,
    currency: String,
    onClick: () -> Unit
) {
    val (badgeBg, badgeFg) = statusColors(bill.billStatus)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("bill_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = bill.invoiceNumber,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusBadge(
                        text = bill.billStatus.label.uppercase(),
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = bill.customerName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${bill.items.size} item${if (bill.items.size == 1) "" else "s"} • ${formatDateTime(bill.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = formatCurrency(bill.total, currency),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun statusColors(status: BillStatus) = when (status) {
    BillStatus.PAID -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    BillStatus.PENDING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    BillStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun NewBillComposerSheet(
    settings: BusinessSettings,
    inventory: List<InventoryItem>,
    prefilledDraft: PendingBillDraft?,
    isBusy: Boolean,
    onOpenCalculator: () -> Unit,
    onDismiss: () -> Unit,
    onSubmit: (
        customerName: String,
        customerPhone: String,
        status: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String
    ) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol

    var customerName by remember { mutableStateOf(prefilledDraft?.customerName ?: "") }
    var customerPhone by remember { mutableStateOf(prefilledDraft?.customerPhone ?: "") }
    var discountInput by remember {
        mutableStateOf(
            if (prefilledDraft != null && prefilledDraft.discountPercent > 0.0) {
                formatPlainDecimal(prefilledDraft.discountPercent)
            } else "0"
        )
    }
    var taxInput by remember { mutableStateOf(formatPlainDecimal(settings.defaultTaxRate)) }
    var notes by remember { mutableStateOf(prefilledDraft?.notes ?: "") }
    var showInventoryPicker by remember { mutableStateOf(false) }
    var showCustomItemDialog by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val lineItems = remember {
        mutableStateListOf<BillLineItem>().apply {
            if (prefilledDraft != null) {
                if (prefilledDraft.items.isNotEmpty()) {
                    addAll(prefilledDraft.items)
                } else if (prefilledDraft.customUnitPrice > 0.0) {
                    add(
                        BillLineItem(
                            itemId = "",
                            name = prefilledDraft.customItemName,
                            quantity = 1L,
                            unitPrice = prefilledDraft.customUnitPrice
                        )
                    )
                }
            }
        }
    }

    val subtotal = lineItems.sumOf { it.lineTotal }
    val discountPct = (discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val discountAmt = subtotal * (discountPct / 100.0)
    val taxable = max(0.0, subtotal - discountAmt)
    val taxPct = (taxInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val taxAmt = taxable * (taxPct / 100.0)
    val grandTotal = taxable + taxAmt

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
                    Text("New invoice", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "${settings.invoicePrefix}-${settings.nextInvoiceSeq}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = onOpenCalculator) {
                    Icon(Icons.Rounded.Calculate, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Calculator")
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it.take(100) },
                    label = { Text("Customer") },
                    placeholder = { Text("Walk-in Customer") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .testTag("bill_customer_input")
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it.take(30) },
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

            // Line items list
            if (lineItems.isEmpty()) {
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
                lineItems.forEachIndexed { index, line ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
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
                                    if (line.quantity <= 1L) lineItems.removeAt(index)
                                    else lineItems[index] = line.copy(quantity = line.quantity - 1L)
                                },
                                onIncrement = {
                                    lineItems[index] = line.copy(quantity = line.quantity + 1L)
                                }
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
                    value = discountInput,
                    onValueChange = { discountInput = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Discount %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = taxInput,
                    onValueChange = { taxInput = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Tax %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(300) },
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
                    SummaryRow("Subtotal", formatCurrency(subtotal, currency))
                    if (discountAmt > 0.0) {
                        SummaryRow("Discount ($discountPct%)", "-${formatCurrency(discountAmt, currency)}")
                    }
                    SummaryRow("Tax (${formatPlainDecimal(taxPct)}%)", formatCurrency(taxAmt, currency))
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

            if (errorText != null) {
                Text(
                    text = errorText ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        if (lineItems.isEmpty()) errorText = "Add at least one item."
                        else onSubmit(customerName, customerPhone, BillStatus.DRAFT, lineItems.toList(), discountPct, taxPct, notes)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(0.9f)
                        .height(50.dp)
                ) {
                    Text("Draft")
                }
                FilledTonalButton(
                    onClick = {
                        if (lineItems.isEmpty()) errorText = "Add at least one item."
                        else onSubmit(customerName, customerPhone, BillStatus.PENDING, lineItems.toList(), discountPct, taxPct, notes)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                        .testTag("save_bill_pending_button")
                ) {
                    Text("Pending")
                }
                Button(
                    onClick = {
                        if (lineItems.isEmpty()) errorText = "Add at least one item."
                        else onSubmit(customerName, customerPhone, BillStatus.PAID, lineItems.toList(), discountPct, taxPct, notes)
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.1f)
                        .height(50.dp)
                        .testTag("save_bill_paid_button")
                ) {
                    Text("Mark Paid")
                }
            }
        }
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
                                        val existingIdx = lineItems.indexOfFirst { it.itemId == inv.id }
                                        if (existingIdx >= 0) {
                                            val current = lineItems[existingIdx]
                                            lineItems[existingIdx] = current.copy(quantity = current.quantity + 1L)
                                        } else {
                                            lineItems.add(
                                                BillLineItem(
                                                    itemId = inv.id,
                                                    name = inv.name,
                                                    quantity = 1L,
                                                    unitPrice = inv.unitPrice
                                                )
                                            )
                                        }
                                        errorText = null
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
                            lineItems.add(
                                BillLineItem(
                                    itemId = "",
                                    name = customName.trim(),
                                    quantity = qty,
                                    unitPrice = price
                                )
                            )
                            errorText = null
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BillDetailSheet(
    bill: Bill,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onMarkPaid: () -> Unit,
    onSaveNotes: (String) -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol
    val (badgeBg, badgeFg) = statusColors(bill.billStatus)
    var noteDraft by remember(bill.id, bill.notes) { mutableStateOf(bill.notes) }

    val receiptText = remember(bill, settings) {
        buildString {
            appendLine(settings.businessName)
            appendLine("Invoice: ${bill.invoiceNumber} (${bill.billStatus.label})")
            appendLine("Customer: ${bill.customerName}")
            if (bill.customerPhone.isNotBlank()) appendLine("Phone: ${bill.customerPhone}")
            appendLine("Date: ${formatDateTime(bill.createdAt)}")
            appendLine("----------------------------")
            bill.items.forEach { item ->
                appendLine("${item.name}  x${item.quantity}  ${formatCurrency(item.lineTotal, currency)}")
            }
            appendLine("----------------------------")
            appendLine("Subtotal: ${formatCurrency(bill.subtotal, currency)}")
            if (bill.discountAmount > 0.0) {
                appendLine("Discount: -${formatCurrency(bill.discountAmount, currency)}")
            }
            appendLine("Tax (${formatPlainDecimal(bill.taxPercent)}%): ${formatCurrency(bill.taxAmount, currency)}")
            appendLine("TOTAL: ${formatCurrency(bill.total, currency)}")
            if (bill.notes.isNotBlank()) appendLine("Notes: ${bill.notes}")
        }
    }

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
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(bill.invoiceNumber, style = MaterialTheme.typography.headlineMedium)
                        StatusBadge(
                            text = bill.billStatus.label.uppercase(),
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    Text(
                        text = formatDateTime(bill.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Invoice ${bill.invoiceNumber}")
                            putExtra(Intent.EXTRA_TEXT, receiptText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share receipt"))
                    }) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_bill)
                        )
                    }
                    IconButton(onClick = onRequestDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_item),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(bill.customerName, style = MaterialTheme.typography.titleMedium)
                    if (bill.customerPhone.isNotBlank()) {
                        Text(
                            bill.customerPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    bill.items.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${line.name}  ×${line.quantity}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatCurrency(line.lineTotal, currency),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow("Subtotal", formatCurrency(bill.subtotal, currency))
                    if (bill.discountAmount > 0.0) {
                        SummaryRow("Discount (${formatPlainDecimal(bill.discountPercent)}%)", "-${formatCurrency(bill.discountAmount, currency)}")
                    }
                    SummaryRow("Tax (${formatPlainDecimal(bill.taxPercent)}%)", formatCurrency(bill.taxAmount, currency))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            formatCurrency(bill.total, currency),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it.take(300) },
                label = { Text("Invoice notes") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveNotes(noteDraft) },
                    enabled = !isBusy && noteDraft != bill.notes,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text("Save notes")
                }
                if (bill.billStatus != BillStatus.PAID) {
                    Button(
                        onClick = onMarkPaid,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(50.dp)
                            .testTag("detail_mark_paid_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mark Paid")
                    }
                }
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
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
