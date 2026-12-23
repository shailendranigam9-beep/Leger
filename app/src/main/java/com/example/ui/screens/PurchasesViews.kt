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
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Payments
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
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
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
import androidx.compose.runtime.LaunchedEffect
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.NewPurchaseOrderInput
import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.data.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import com.example.util.formatShortDate
import com.google.firebase.Timestamp

private enum class PurchasesSubTab {
    TRANSACTIONS,
    SUPPLIERS,
    ORDERS
}

private enum class PurchaseFeedFilter {
    ALL,
    UNPAID,
    PARTIAL,
    PAID,
    RETURNS
}

private sealed interface PurchaseFeedEntry {
    val key: String
    val sortTime: Timestamp

    data class PurchaseEntry(val purchase: Purchase) : PurchaseFeedEntry {
        override val key: String get() = "p_${purchase.id}"
        override val sortTime: Timestamp get() = purchase.createdAt ?: Timestamp(0, 0)
    }

    data class ReturnEntry(val purchaseReturn: PurchaseReturn) : PurchaseFeedEntry {
        override val key: String get() = "r_${purchaseReturn.id}"
        override val sortTime: Timestamp get() = purchaseReturn.createdAt ?: Timestamp(0, 0)
    }
}

@Composable
fun PurchasesTabContent(
    purchasesState: UiState<List<Purchase>>,
    purchaseReturnsState: UiState<List<PurchaseReturn>>,
    purchaseOrdersState: UiState<List<PurchaseOrder>> = UiState.Success(emptyList()),
    inventory: List<InventoryItem>,
    settings: BusinessSettings,
    isBusy: Boolean,
    openAutoPoTrigger: Boolean = false,
    onAutoPoTriggerConsumed: () -> Unit = {},
    requestedSubTab: com.example.ui.InventoryTabTarget? = null,
    onRequestedSubTabConsumed: () -> Unit = {},
    onCreatePurchase: (
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        paymentMode: com.example.data.PaymentMode,
        onSuccess: () -> Unit
    ) -> Unit,
    onRecordPayment: (Purchase, Double, com.example.data.PaymentMode, () -> Unit) -> Unit,
    onUpdateNotes: (String, String, () -> Unit) -> Unit,
    onDeletePurchase: (String, () -> Unit) -> Unit,
    onCreateReturn: (
        returnNumber: String,
        linkedPurchaseId: String,
        linkedInvoiceNumber: String,
        supplierName: String,
        supplierPhone: String,
        reason: PurchaseReturnReason,
        settlementStatus: ReturnSettlementStatus,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onUpdateReturnStatus: (String, ReturnSettlementStatus, () -> Unit) -> Unit,
    onUpdateReturnNotes: (String, String, () -> Unit) -> Unit,
    onDeleteReturn: (String, () -> Unit) -> Unit,
    onCreatePurchaseOrders: (List<NewPurchaseOrderInput>, () -> Unit) -> Unit = { _, _ -> },
    onUpdatePurchaseOrderStatus: (String, PurchaseOrderStatus, () -> Unit) -> Unit = { _, _, _ -> },
    onUpdatePurchaseOrderNotes: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onDeletePurchaseOrder: (String, () -> Unit) -> Unit = { _, _ -> },
    onConvertPurchaseOrder: (
        order: PurchaseOrder,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        taxPercent: Double,
        notes: String,
        onSuccess: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _ -> },
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val purchases = (purchasesState as? UiState.Success)?.data ?: emptyList()
    val purchaseReturns = (purchaseReturnsState as? UiState.Success)?.data ?: emptyList()
    val purchaseOrders = (purchaseOrdersState as? UiState.Success)?.data ?: emptyList()
    val activePoCount by remember(purchaseOrders) {
        derivedStateOf { purchaseOrders.count { it.isActiveOrder } }
    }

    var activeSubTab by remember { mutableStateOf(PurchasesSubTab.TRANSACTIONS) }
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(PurchaseFeedFilter.ALL) }
    var showFabMenu by remember { mutableStateOf(false) }
    var showComposer by remember { mutableStateOf(false) }
    var showReturnComposer by remember { mutableStateOf(false) }
    var showAutoPoSheet by remember { mutableStateOf(false) }
    var returnSourcePurchase by remember { mutableStateOf<Purchase?>(null) }
    var prefillSupplierName by remember { mutableStateOf("") }
    var prefillSupplierPhone by remember { mutableStateOf("") }
    var selectedSupplierKey by remember { mutableStateOf<String?>(null) }
    var selectedPurchaseId by remember { mutableStateOf<String?>(null) }
    var selectedReturnId by remember { mutableStateOf<String?>(null) }
    var selectedOrderId by remember { mutableStateOf<String?>(null) }
    var convertOrderTarget by remember { mutableStateOf<PurchaseOrder?>(null) }
    var deleteOrderTarget by remember { mutableStateOf<PurchaseOrder?>(null) }
    var paymentTarget by remember { mutableStateOf<Purchase?>(null) }
    var deleteTarget by remember { mutableStateOf<Purchase?>(null) }
    var deleteReturnTarget by remember { mutableStateOf<PurchaseReturn?>(null) }

    LaunchedEffect(openAutoPoTrigger) {
        if (openAutoPoTrigger) {
            activeSubTab = PurchasesSubTab.ORDERS
            showAutoPoSheet = true
            onAutoPoTriggerConsumed()
        }
    }

    LaunchedEffect(requestedSubTab) {
        when (requestedSubTab) {
            com.example.ui.InventoryTabTarget.PURCHASES -> {
                activeSubTab = PurchasesSubTab.TRANSACTIONS
                activeFilter = PurchaseFeedFilter.ALL
                onRequestedSubTabConsumed()
            }
            com.example.ui.InventoryTabTarget.RETURNS -> {
                activeSubTab = PurchasesSubTab.TRANSACTIONS
                activeFilter = PurchaseFeedFilter.RETURNS
                onRequestedSubTabConsumed()
            }
            com.example.ui.InventoryTabTarget.ORDERS -> {
                activeSubTab = PurchasesSubTab.ORDERS
                onRequestedSubTabConsumed()
            }
            else -> Unit
        }
    }

    val supplierLedgers by remember(purchases, purchaseReturns) {
        derivedStateOf { aggregateSupplierLedgers(purchases, purchaseReturns) }
    }
    val selectedSupplier = supplierLedgers.firstOrNull { it.key == selectedSupplierKey }
    val selectedPurchase = purchases.firstOrNull { it.id == selectedPurchaseId }
    val selectedReturn = purchaseReturns.firstOrNull { it.id == selectedReturnId }
    val selectedOrder = purchaseOrders.firstOrNull { it.id == selectedOrderId }

    val totalPayable by remember(purchases) {
        derivedStateOf { purchases.filter { it.isOpenPayable }.sumOf { it.balanceDue } }
    }
    val openBillsCount by remember(purchases) {
        derivedStateOf { purchases.count { it.isOpenPayable } }
    }
    val totalSpent by remember(purchases) {
        derivedStateOf { purchases.sumOf { it.total } }
    }
    val pendingCreditTotal by remember(purchaseReturns) {
        derivedStateOf { purchaseReturns.filter { it.isPendingCredit }.sumOf { it.total } }
    }
    val pendingReturnsCount by remember(purchaseReturns) {
        derivedStateOf { purchaseReturns.count { it.isPendingCredit } }
    }

    val filteredEntries by remember(purchases, purchaseReturns, searchQuery, activeFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            val matchingPurchases = if (activeFilter == PurchaseFeedFilter.RETURNS) {
                emptyList()
            } else {
                purchases.filter { purchase ->
                    val matchesStatus = when (activeFilter) {
                        PurchaseFeedFilter.ALL -> true
                        PurchaseFeedFilter.UNPAID -> purchase.status == PurchasePaymentStatus.UNPAID
                        PurchaseFeedFilter.PARTIAL -> purchase.status == PurchasePaymentStatus.PARTIAL
                        PurchaseFeedFilter.PAID -> purchase.status == PurchasePaymentStatus.PAID
                        PurchaseFeedFilter.RETURNS -> false
                    }
                    val matchesQuery = q.isEmpty() ||
                        purchase.supplierName.lowercase().contains(q) ||
                        purchase.supplierPhone.lowercase().contains(q) ||
                        purchase.invoiceNumber.lowercase().contains(q)
                    matchesStatus && matchesQuery
                }.map { PurchaseFeedEntry.PurchaseEntry(it) }
            }

            val matchingReturns = if (activeFilter == PurchaseFeedFilter.ALL || activeFilter == PurchaseFeedFilter.RETURNS) {
                purchaseReturns.filter { ret ->
                    q.isEmpty() ||
                        ret.supplierName.lowercase().contains(q) ||
                        ret.supplierPhone.lowercase().contains(q) ||
                        ret.returnNumber.lowercase().contains(q) ||
                        ret.linkedInvoiceNumber.lowercase().contains(q) ||
                        ret.returnReason.label.lowercase().contains(q)
                }.map { PurchaseFeedEntry.ReturnEntry(it) }
            } else {
                emptyList()
            }

            (matchingPurchases + matchingReturns).sortedByDescending { it.sortTime }
        }
    }

    val totalRecordsCount = purchases.size + purchaseReturns.size

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            when {
                purchasesState is UiState.Loading && purchaseReturnsState is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                purchasesState is UiState.Error -> {
                    ErrorBanner(message = purchasesState.message)
                }
                purchaseReturnsState is UiState.Error -> {
                    ErrorBanner(message = purchaseReturnsState.message)
                }
                else -> {
                    SingleChoiceSegmentedButtonRow(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp)
                    ) {
                        SegmentedButton(
                            selected = activeSubTab == PurchasesSubTab.TRANSACTIONS,
                            onClick = { activeSubTab = PurchasesSubTab.TRANSACTIONS },
                            shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                            modifier = Modifier.testTag("purchases_subtab_transactions")
                        ) {
                            Text(
                                stringResource(R.string.purchases_subtab_transactions),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SegmentedButton(
                            selected = activeSubTab == PurchasesSubTab.SUPPLIERS,
                            onClick = { activeSubTab = PurchasesSubTab.SUPPLIERS },
                            shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                            modifier = Modifier.testTag("purchases_subtab_suppliers")
                        ) {
                            val label = if (supplierLedgers.isNotEmpty()) {
                                "${stringResource(R.string.purchases_subtab_suppliers)} (${supplierLedgers.size})"
                            } else {
                                stringResource(R.string.purchases_subtab_suppliers)
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        SegmentedButton(
                            selected = activeSubTab == PurchasesSubTab.ORDERS,
                            onClick = { activeSubTab = PurchasesSubTab.ORDERS },
                            shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                            modifier = Modifier.testTag("purchases_subtab_orders")
                        ) {
                            val label = if (activePoCount > 0) {
                                "${stringResource(R.string.purchases_subtab_orders)} ($activePoCount)"
                            } else {
                                stringResource(R.string.purchases_subtab_orders)
                            }
                            Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }

                    if (activeSubTab == PurchasesSubTab.SUPPLIERS) {
                        SuppliersLedgerContent(
                            suppliers = supplierLedgers,
                            currency = currency,
                            onSelectSupplier = { selectedSupplierKey = it.key },
                            onAddPurchase = {
                                prefillSupplierName = ""
                                prefillSupplierPhone = ""
                                showComposer = true
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else if (activeSubTab == PurchasesSubTab.ORDERS) {
                        PurchaseOrdersContent(
                            purchaseOrdersState = purchaseOrdersState,
                            inventory = inventory,
                            settings = settings,
                            onOpenGenerator = { showAutoPoSheet = true },
                            onSelectOrder = { selectedOrderId = it.id },
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                        )
                    } else {
                    LazyColumn(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        item(key = "purchase_hero") {
                            PurchaseSummaryHeroCard(
                                totalPayable = totalPayable,
                                openBillsCount = openBillsCount,
                                totalSpent = totalSpent,
                                totalBillsCount = purchases.size,
                                pendingCreditTotal = pendingCreditTotal,
                                pendingReturnsCount = pendingReturnsCount,
                                currency = currency
                            )
                        }

                        item(key = "purchase_search") {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.purchase_search_placeholder)) },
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
                                    .testTag("purchase_search_input")
                            )
                        }

                        item(key = "purchase_filters") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                FilterChip(
                                    selected = activeFilter == PurchaseFeedFilter.ALL,
                                    onClick = { activeFilter = PurchaseFeedFilter.ALL },
                                    label = { Text("All ($totalRecordsCount)") },
                                    modifier = Modifier.testTag("purchase_filter_all")
                                )
                                FilterChip(
                                    selected = activeFilter == PurchaseFeedFilter.UNPAID,
                                    onClick = {
                                        activeFilter = if (activeFilter == PurchaseFeedFilter.UNPAID) PurchaseFeedFilter.ALL
                                        else PurchaseFeedFilter.UNPAID
                                    },
                                    label = {
                                        Text("Unpaid (${purchases.count { it.status == PurchasePaymentStatus.UNPAID }})")
                                    },
                                    modifier = Modifier.testTag("purchase_filter_unpaid")
                                )
                                FilterChip(
                                    selected = activeFilter == PurchaseFeedFilter.PARTIAL,
                                    onClick = {
                                        activeFilter = if (activeFilter == PurchaseFeedFilter.PARTIAL) PurchaseFeedFilter.ALL
                                        else PurchaseFeedFilter.PARTIAL
                                    },
                                    label = {
                                        Text("Partial (${purchases.count { it.status == PurchasePaymentStatus.PARTIAL }})")
                                    },
                                    modifier = Modifier.testTag("purchase_filter_partial")
                                )
                                FilterChip(
                                    selected = activeFilter == PurchaseFeedFilter.PAID,
                                    onClick = {
                                        activeFilter = if (activeFilter == PurchaseFeedFilter.PAID) PurchaseFeedFilter.ALL
                                        else PurchaseFeedFilter.PAID
                                    },
                                    label = {
                                        Text("Paid (${purchases.count { it.status == PurchasePaymentStatus.PAID }})")
                                    },
                                    modifier = Modifier.testTag("purchase_filter_paid")
                                )
                                FilterChip(
                                    selected = activeFilter == PurchaseFeedFilter.RETURNS,
                                    onClick = {
                                        activeFilter = if (activeFilter == PurchaseFeedFilter.RETURNS) PurchaseFeedFilter.ALL
                                        else PurchaseFeedFilter.RETURNS
                                    },
                                    label = {
                                        Text("${stringResource(R.string.purchase_filter_returns)} (${purchaseReturns.size})")
                                    },
                                    modifier = Modifier.testTag("purchase_filter_returns")
                                )
                            }
                        }

                        if (activeFilter == PurchaseFeedFilter.RETURNS && purchaseReturns.isEmpty()) {
                            item(key = "returns_empty") {
                                EmptyStateCard(
                                    title = stringResource(R.string.purchase_return_empty_title),
                                    description = stringResource(R.string.purchase_return_empty_desc),
                                    actionLabel = stringResource(R.string.purchase_new_debit_note),
                                    onAction = {
                                        returnSourcePurchase = null
                                        showReturnComposer = true
                                    }
                                )
                            }
                        } else if (totalRecordsCount == 0) {
                            item(key = "purchase_empty") {
                                EmptyStateCard(
                                    title = stringResource(R.string.purchase_empty_title),
                                    description = stringResource(R.string.purchase_empty_desc),
                                    actionLabel = stringResource(R.string.purchase_add_title),
                                    onAction = { showComposer = true }
                                )
                            }
                        } else if (filteredEntries.isEmpty()) {
                            item(key = "purchase_no_match") {
                                EmptyStateCard(
                                    title = stringResource(R.string.purchase_no_matches),
                                    description = stringResource(R.string.purchase_no_matches_desc),
                                    actionLabel = "Reset filters",
                                    onAction = {
                                        searchQuery = ""
                                        activeFilter = PurchaseFeedFilter.ALL
                                    }
                                )
                            }
                        } else {
                            items(filteredEntries, key = { it.key }) { entry ->
                                when (entry) {
                                    is PurchaseFeedEntry.PurchaseEntry -> PurchaseCard(
                                        purchase = entry.purchase,
                                        currency = currency,
                                        onClick = { selectedPurchaseId = entry.purchase.id }
                                    )
                                    is PurchaseFeedEntry.ReturnEntry -> PurchaseReturnCard(
                                        purchaseReturn = entry.purchaseReturn,
                                        currency = currency,
                                        onClick = { selectedReturnId = entry.purchaseReturn.id }
                                    )
                                }
                            }
                        }
                    }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showFabMenu = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_purchase_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_add_purchase)
            )
        }
    }

    if (showFabMenu) {
        NewPurchaseActionSheet(
            onDismiss = { showFabMenu = false },
            onNewPurchase = {
                showFabMenu = false
                prefillSupplierName = ""
                prefillSupplierPhone = ""
                showComposer = true
            },
            onNewDebitNote = {
                showFabMenu = false
                returnSourcePurchase = null
                prefillSupplierName = ""
                prefillSupplierPhone = ""
                showReturnComposer = true
            }
        )
    }

    if (showComposer) {
        PurchaseComposerSheet(
            inventory = inventory,
            settings = settings,
            isBusy = isBusy,
            initialSupplierName = prefillSupplierName,
            initialSupplierPhone = prefillSupplierPhone,
            onDismiss = {
                showComposer = false
                prefillSupplierName = ""
                prefillSupplierPhone = ""
            },
            onSave = { supplier, phone, invoiceNo, status, paidNow, items, taxPct, notes, paymentMode ->
                onCreatePurchase(supplier, phone, invoiceNo, status, paidNow, items, taxPct, notes, paymentMode) {
                    showComposer = false
                    prefillSupplierName = ""
                    prefillSupplierPhone = ""
                }
            }
        )
    }

    if (showReturnComposer) {
        val suggestedNo = "DN-${1001 + purchaseReturns.size}"
        PurchaseReturnComposerSheet(
            inventory = inventory,
            settings = settings,
            sourcePurchase = returnSourcePurchase,
            suggestedReturnNumber = suggestedNo,
            isBusy = isBusy,
            initialSupplierName = prefillSupplierName,
            initialSupplierPhone = prefillSupplierPhone,
            onDismiss = {
                showReturnComposer = false
                returnSourcePurchase = null
                prefillSupplierName = ""
                prefillSupplierPhone = ""
            },
            onSave = { returnNo, linkedId, linkedInv, supplier, phone, reason, status, items, taxPct, notes ->
                onCreateReturn(returnNo, linkedId, linkedInv, supplier, phone, reason, status, items, taxPct, notes) {
                    showReturnComposer = false
                    returnSourcePurchase = null
                    prefillSupplierName = ""
                    prefillSupplierPhone = ""
                }
            }
        )
    }

    selectedSupplier?.let { supplier ->
        SupplierDetailSheet(
            supplier = supplier,
            settings = settings,
            onDismiss = { selectedSupplierKey = null },
            onNewPurchaseForSupplier = {
                selectedSupplierKey = null
                prefillSupplierName = supplier.displayName
                prefillSupplierPhone = supplier.phone
                showComposer = true
            },
            onNewReturnForSupplier = {
                selectedSupplierKey = null
                returnSourcePurchase = null
                prefillSupplierName = supplier.displayName
                prefillSupplierPhone = supplier.phone
                showReturnComposer = true
            },
            onOpenPurchase = { purchase ->
                selectedSupplierKey = null
                selectedPurchaseId = purchase.id
            },
            onOpenReturn = { ret ->
                selectedSupplierKey = null
                selectedReturnId = ret.id
            }
        )
    }

    selectedPurchase?.let { purchase ->
        PurchaseDetailSheet(
            purchase = purchase,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { selectedPurchaseId = null },
            onRecordPaymentClick = { paymentTarget = purchase },
            onMarkPaid = {
                onRecordPayment(purchase, purchase.balanceDue, purchase.resolvedPaymentMode) {}
            },
            onCreateReturnClick = {
                selectedPurchaseId = null
                returnSourcePurchase = purchase
                showReturnComposer = true
            },
            onSaveNotes = { notes ->
                onUpdateNotes(purchase.id, notes) {}
            },
            onRequestDelete = { deleteTarget = purchase }
        )
    }

    selectedReturn?.let { purchaseReturn ->
        PurchaseReturnDetailSheet(
            purchaseReturn = purchaseReturn,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { selectedReturnId = null },
            onUpdateStatus = { newStatus ->
                onUpdateReturnStatus(purchaseReturn.id, newStatus) {}
            },
            onSaveNotes = { notes ->
                onUpdateReturnNotes(purchaseReturn.id, notes) {}
            },
            onRequestDelete = { deleteReturnTarget = purchaseReturn }
        )
    }

    paymentTarget?.let { purchase ->
        PurchasePaymentDialog(
            purchase = purchase,
            currency = currency,
            isBusy = isBusy,
            onDismiss = { paymentTarget = null },
            onConfirm = { amount, paymentMode ->
                onRecordPayment(purchase, amount, paymentMode) {
                    paymentTarget = null
                }
            }
        )
    }

    deleteTarget?.let { purchase ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete purchase?") },
            text = {
                Text(
                    "This removes the purchase record for ${purchase.supplierName}. Inventory stock quantities and cost prices already added will be kept as-is."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePurchase(purchase.id) {
                            deleteTarget = null
                            selectedPurchaseId = null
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
                TextButton(onClick = { deleteTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    if (showAutoPoSheet) {
        AutoPoGeneratorSheet(
            inventory = inventory,
            purchases = purchases,
            existingOrders = purchaseOrders,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { showAutoPoSheet = false },
            onCreateDrafts = { drafts ->
                onCreatePurchaseOrders(drafts) {
                    showAutoPoSheet = false
                    activeSubTab = PurchasesSubTab.ORDERS
                }
            }
        )
    }

    selectedOrder?.let { order ->
        PurchaseOrderDetailSheet(
            order = order,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { selectedOrderId = null },
            onUpdateStatus = { newStatus ->
                onUpdatePurchaseOrderStatus(order.id, newStatus) {}
            },
            onSaveNotes = { notes ->
                onUpdatePurchaseOrderNotes(order.id, notes) {}
            },
            onConvertClick = {
                convertOrderTarget = order
            },
            onRequestDelete = { deleteOrderTarget = order }
        )
    }

    convertOrderTarget?.let { order ->
        ConvertPoToPurchaseDialog(
            order = order,
            currency = currency,
            isBusy = isBusy,
            onDismiss = { convertOrderTarget = null },
            onConfirm = { invoiceNo, paymentStatus, amountPaidNow, taxPct, notes ->
                onConvertPurchaseOrder(order, invoiceNo, paymentStatus, amountPaidNow, taxPct, notes) {
                    convertOrderTarget = null
                    selectedOrderId = null
                }
            }
        )
    }

    deleteOrderTarget?.let { order ->
        AlertDialog(
            onDismissRequest = { deleteOrderTarget = null },
            title = { Text("Delete Purchase Order?") },
            text = {
                Text("This removes ${order.poNumber.ifBlank { "this PO" }} for ${order.supplierName}. Inventory stock will not be changed.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeletePurchaseOrder(order.id) {
                            deleteOrderTarget = null
                            selectedOrderId = null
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
                TextButton(onClick = { deleteOrderTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    deleteReturnTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteReturnTarget = null },
            title = { Text("Delete Debit Note?") },
            text = {
                Text(
                    "This removes the return record for ${target.supplierName}. Inventory stock quantities already deducted will be kept as-is."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteReturn(target.id) {
                            deleteReturnTarget = null
                            selectedReturnId = null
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
                TextButton(onClick = { deleteReturnTarget = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun PurchaseSummaryHeroCard(
    totalPayable: Double,
    openBillsCount: Int,
    totalSpent: Double,
    totalBillsCount: Int,
    pendingCreditTotal: Double,
    pendingReturnsCount: Int,
    currency: String
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.LocalShipping,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = stringResource(R.string.purchase_total_payable),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    Text(
                        text = formatCurrency(totalPayable, currency),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (totalPayable > 0.005) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "$openBillsCount open bill${if (openBillsCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                }

                Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = stringResource(R.string.purchase_total_spent),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = formatCurrency(totalSpent, currency),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Text(
                        text = "$totalBillsCount purchase${if (totalBillsCount == 1) "" else "s"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.75f)
                    )
                }
            }

            if (pendingCreditTotal > 0.005) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "${stringResource(R.string.purchase_pending_credit)} ($pendingReturnsCount open)",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onTertiaryContainer
                            )
                        }
                        Text(
                            text = formatCurrency(pendingCreditTotal, currency),
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseCard(
    purchase: Purchase,
    currency: String,
    onClick: () -> Unit
) {
    val (bg, fg) = purchaseStatusColors(purchase.status)
    val itemCount = purchase.items.sumOf { it.quantity }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("purchase_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = purchase.supplierName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = purchase.status.label.uppercase(),
                            containerColor = bg,
                            contentColor = fg
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val meta = buildString {
                        if (purchase.invoiceNumber.isNotBlank()) {
                            append("#${purchase.invoiceNumber} • ")
                        }
                        append(formatShortDate(purchase.createdAt))
                        append(" • ")
                        append("${purchase.items.size} line${if (purchase.items.size == 1) "" else "s"} ($itemCount qty)")
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatCurrency(purchase.total, currency),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (purchase.isOpenPayable) {
                        Text(
                            text = "Due: ${formatCurrency(purchase.balanceDue, currency)}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PurchaseDetailSheet(
    purchase: Purchase,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onRecordPaymentClick: () -> Unit,
    onMarkPaid: () -> Unit,
    onCreateReturnClick: () -> Unit,
    onSaveNotes: (String) -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var notesDraft by remember(purchase.id, purchase.notes) { mutableStateOf(purchase.notes) }
    val (statusBg, statusFg) = purchaseStatusColors(purchase.status)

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
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = purchase.supplierName,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = purchase.status.label.uppercase(),
                            containerColor = statusBg,
                            contentColor = statusFg
                        )
                    }
                    val subtitle = buildString {
                        if (purchase.invoiceNumber.isNotBlank()) append("Bill #${purchase.invoiceNumber} • ")
                        append(formatDateTime(purchase.createdAt))
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (purchase.supplierPhone.isNotBlank()) {
                        Text(
                            text = purchase.supplierPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = {
                            val summary = buildPurchaseShareText(purchase, settings)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share purchase summary"))
                        },
                        modifier = Modifier.testTag("purchase_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_purchase)
                        )
                    }
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.testTag("purchase_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_purchase),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Itemized summary
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Purchased items (${purchase.items.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    purchase.items.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = line.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${line.quantity} × ${formatCurrency(line.unitCost, currency)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formatCurrency(line.lineTotal, currency),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow("Subtotal", formatCurrency(purchase.subtotal, currency))
                    if (purchase.taxPercent > 0.0) {
                        SummaryRow(
                            "Tax (${formatPlainDecimal(purchase.taxPercent)}%)",
                            formatCurrency(purchase.taxAmount, currency)
                        )
                    }
                    SummaryRow(
                        label = "Total",
                        value = formatCurrency(purchase.total, currency),
                        emphasize = true
                    )
                    SummaryRow(
                        label = "Paid",
                        value = formatCurrency(purchase.amountPaid, currency),
                        valueColor = MaterialTheme.colorScheme.primary
                    )
                    if (purchase.isOpenPayable) {
                        SummaryRow(
                            label = "Balance due",
                            value = formatCurrency(purchase.balanceDue, currency),
                            emphasize = true,
                            valueColor = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            if (purchase.isOpenPayable) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = onRecordPaymentClick,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("purchase_record_payment_button")
                    ) {
                        Icon(
                            Icons.Rounded.Payments,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.purchase_record_payment), maxLines = 1)
                    }
                    Button(
                        onClick = onMarkPaid,
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("purchase_mark_paid_button")
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.purchase_mark_paid), maxLines = 1)
                    }
                }
            }

            OutlinedButton(
                onClick = onCreateReturnClick,
                enabled = !isBusy,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("purchase_create_return_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.purchase_create_return))
            }

            OutlinedTextField(
                value = notesDraft,
                onValueChange = { notesDraft = it.take(300) },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (notesDraft.trim() != purchase.notes.trim()) {
                OutlinedButton(
                    onClick = { onSaveNotes(notesDraft) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("purchase_save_notes_button")
                ) {
                    Text("Save notes")
                }
            }
        }
    }
}

@Composable
private fun PurchasePaymentDialog(
    purchase: Purchase,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (Double, com.example.data.PaymentMode) -> Unit
) {
    var amountInput by remember { mutableStateOf(formatPlainDecimal(purchase.balanceDue)) }
    var paymentMode by remember { mutableStateOf(purchase.resolvedPaymentMode) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Pay ${purchase.supplierName}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Balance due: ${formatCurrency(purchase.balanceDue, currency)}",
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.error
                )
                OutlinedTextField(
                    value = amountInput,
                    onValueChange = {
                        amountInput = it.filter { c -> c.isDigit() || c == '.' }.take(12)
                        errorText = null
                    },
                    label = { Text("Amount paid ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("purchase_payment_amount_input")
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.5, 1.0).forEach { fraction ->
                        val label = if (fraction == 1.0) "Full" else "50%"
                        FilterChip(
                            selected = false,
                            onClick = {
                                amountInput = formatPlainDecimal(purchase.balanceDue * fraction)
                                errorText = null
                            },
                            label = { Text(label) }
                        )
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Payment mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PaymentModeSelector(
                        selectedMode = paymentMode,
                        onSelectMode = { paymentMode = it },
                        testTagPrefix = "purchase_payment_mode"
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
                    val value = amountInput.toDoubleOrNull()
                    when {
                        value == null || value <= 0.0 -> errorText = "Enter an amount above zero."
                        value > purchase.balanceDue + 0.01 -> errorText = "Amount exceeds balance due."
                        else -> onConfirm(value, paymentMode)
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("purchase_payment_confirm_button")
            ) {
                Text("Save payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

@Composable
private fun purchaseStatusColors(status: PurchasePaymentStatus) = when (status) {
    PurchasePaymentStatus.PAID ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    PurchasePaymentStatus.PARTIAL ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    PurchasePaymentStatus.UNPAID ->
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
}

@Composable
internal fun SummaryRow(
    label: String,
    value: String,
    emphasize: Boolean = false,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall,
            color = if (emphasize) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = (if (emphasize) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodySmall).copy(
                fontFamily = MonoFontFamily,
                fontWeight = if (emphasize) FontWeight.Bold else FontWeight.Medium
            ),
            color = valueColor
        )
    }
}

private fun buildPurchaseShareText(purchase: Purchase, settings: BusinessSettings): String {
    val c = settings.currencySymbol
    return buildString {
        appendLine("${settings.businessName} — Purchase Summary")
        appendLine("Supplier: ${purchase.supplierName}")
        if (purchase.supplierPhone.isNotBlank()) appendLine("Phone: ${purchase.supplierPhone}")
        if (purchase.invoiceNumber.isNotBlank()) appendLine("Bill #: ${purchase.invoiceNumber}")
        appendLine("Date: ${formatDateTime(purchase.createdAt)}")
        appendLine("Status: ${purchase.status.label}")
        appendLine("----------------")
        purchase.items.forEach { item ->
            appendLine("${item.name} — ${item.quantity} x ${formatCurrency(item.unitCost, c)} = ${formatCurrency(item.lineTotal, c)}")
        }
        appendLine("----------------")
        appendLine("Subtotal: ${formatCurrency(purchase.subtotal, c)}")
        if (purchase.taxPercent > 0.0) {
            appendLine("Tax (${formatPlainDecimal(purchase.taxPercent)}%): ${formatCurrency(purchase.taxAmount, c)}")
        }
        appendLine("Total: ${formatCurrency(purchase.total, c)}")
        appendLine("Paid: ${formatCurrency(purchase.amountPaid, c)}")
        if (purchase.isOpenPayable) {
            appendLine("Balance Due: ${formatCurrency(purchase.balanceDue, c)}")
        }
        if (purchase.notes.isNotBlank()) appendLine("Notes: ${purchase.notes}")
    }.trim()
}
