package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import com.example.ui.components.StockStepper
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal
import java.util.Locale

import com.example.ai.DemandForecastState
import com.example.data.Bill
import com.example.data.DemandPriority
import com.example.data.DemandStatus
import com.example.data.ItemDemandRequest
import com.example.data.KhataAccount

private enum class InventorySubTab {
    STOCK,
    PURCHASES,
    DEMAND
}

@Composable
fun InventoryScreen(
    inventoryState: UiState<List<InventoryItem>>,
    purchasesState: UiState<List<Purchase>> = UiState.Loading,
    purchaseReturnsState: UiState<List<PurchaseReturn>> = UiState.Success(emptyList()),
    purchaseOrdersState: UiState<List<PurchaseOrder>> = UiState.Success(emptyList()),
    settings: BusinessSettings,
    isBusy: Boolean,
    openEditorTrigger: Boolean,
    prefilledPrice: Double?,
    onEditorTriggerConsumed: () -> Unit,
    onPrefilledPriceConsumed: () -> Unit,
    prefilledSku: String? = null,
    itemToEditTrigger: InventoryItem? = null,
    onPrefilledSkuConsumed: () -> Unit = {},
    onItemToEditConsumed: () -> Unit = {},
    openAutoPoTrigger: Boolean = false,
    onAutoPoTriggerConsumed: () -> Unit = {},
    requestedSubTab: com.example.ui.InventoryTabTarget? = null,
    onRequestedSubTabConsumed: () -> Unit = {},
    onOpenScanner: () -> Unit = {},
    onSaveItem: (
        existingId: String?,
        name: String,
        sku: String,
        category: String,
        unitPrice: Double,
        costPrice: Double,
        quantity: Long,
        lowStockThreshold: Long,
        unit: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onAdjustStock: (InventoryItem, Long) -> Unit,
    onDeleteItem: (String, () -> Unit) -> Unit,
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
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onRecordPurchasePayment: (Purchase, Double, com.example.data.PaymentMode, () -> Unit) -> Unit = { _, _, _, _ -> },
    onUpdatePurchaseNotes: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onDeletePurchase: (String, () -> Unit) -> Unit = { _, _ -> },
    onCreatePurchaseReturn: (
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
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _, _ -> },
    onUpdatePurchaseReturnStatus: (String, ReturnSettlementStatus, () -> Unit) -> Unit = { _, _, _ -> },
    onUpdatePurchaseReturnNotes: (String, String, () -> Unit) -> Unit = { _, _, _ -> },
    onDeletePurchaseReturn: (String, () -> Unit) -> Unit = { _, _ -> },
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
    bills: List<Bill> = emptyList(),
    khataAccounts: List<KhataAccount> = emptyList(),
    itemDemandsState: UiState<List<ItemDemandRequest>> = UiState.Success(emptyList()),
    demandForecastState: DemandForecastState = DemandForecastState.Idle,
    openLogDemandTrigger: Boolean = false,
    onLogDemandTriggerConsumed: () -> Unit = {},
    onSaveDemand: (
        existingId: String?,
        itemId: String,
        itemName: String,
        requestedQty: Long,
        customerName: String,
        customerPhone: String,
        priority: DemandPriority,
        status: DemandStatus,
        notes: String,
        onSuccess: () -> Unit
    ) -> Unit = { _, _, _, _, _, _, _, _, _, _ -> },
    onUpdateDemandStatus: (String, DemandStatus, () -> Unit) -> Unit = { _, _, _ -> },
    onDeleteDemand: (String, () -> Unit) -> Unit = { _, _ -> },
    onQuickRestock: (InventoryItem, Long) -> Unit = { _, _ -> },
    onGenerateAiForecast: (List<DemandMetric>, List<ItemDemandRequest>, Int) -> Unit = { _, _, _ -> },
    onClearAiForecast: () -> Unit = {},
    onNotice: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val items = (inventoryState as? UiState.Success)?.data ?: emptyList()
    val purchases = (purchasesState as? UiState.Success)?.data ?: emptyList()
    val purchaseReturns = (purchaseReturnsState as? UiState.Success)?.data ?: emptyList()
    val purchaseOrders = (purchaseOrdersState as? UiState.Success)?.data ?: emptyList()
    val itemDemands = (itemDemandsState as? UiState.Success)?.data ?: emptyList()
    val openPurchaseCount = remember(purchases, purchaseReturns, purchaseOrders) {
        purchases.count { it.isOpenPayable } +
            purchaseReturns.count { it.isPendingCredit } +
            purchaseOrders.count { it.isActiveOrder }
    }
    val activeDemandBadgeCount = remember(itemDemands, items) {
        itemDemands.count { it.demandStatus != DemandStatus.FULFILLED && it.demandStatus != DemandStatus.NOTIFIED }
    }

    var activeSubTab by remember { mutableStateOf(InventorySubTab.STOCK) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<InventoryItem?>(null) }
    var initialPriceOverride by remember { mutableStateOf<Double?>(null) }
    var initialSkuOverride by remember { mutableStateOf<String?>(null) }
    var itemToDelete by remember { mutableStateOf<InventoryItem?>(null) }

    LaunchedEffect(openEditorTrigger, itemToEditTrigger, prefilledSku) {
        if (openEditorTrigger) {
            activeSubTab = InventorySubTab.STOCK
            editingItem = itemToEditTrigger
            initialPriceOverride = if (itemToEditTrigger == null) prefilledPrice else null
            initialSkuOverride = if (itemToEditTrigger == null) prefilledSku else null
            showEditor = true
            onEditorTriggerConsumed()
            if (prefilledPrice != null) onPrefilledPriceConsumed()
            if (prefilledSku != null) onPrefilledSkuConsumed()
            if (itemToEditTrigger != null) onItemToEditConsumed()
        }
    }

    LaunchedEffect(openAutoPoTrigger) {
        if (openAutoPoTrigger) {
            activeSubTab = InventorySubTab.PURCHASES
        }
    }

    LaunchedEffect(requestedSubTab) {
        when (requestedSubTab) {
            com.example.ui.InventoryTabTarget.STOCK -> {
                activeSubTab = InventorySubTab.STOCK
                selectedFilter = "All"
                onRequestedSubTabConsumed()
            }
            com.example.ui.InventoryTabTarget.LOW_STOCK -> {
                activeSubTab = InventorySubTab.STOCK
                selectedFilter = "Low Stock"
                onRequestedSubTabConsumed()
            }
            com.example.ui.InventoryTabTarget.PURCHASES,
            com.example.ui.InventoryTabTarget.RETURNS,
            com.example.ui.InventoryTabTarget.ORDERS -> {
                activeSubTab = InventorySubTab.PURCHASES
            }
            com.example.ui.InventoryTabTarget.DEMAND -> {
                activeSubTab = InventorySubTab.DEMAND
                onRequestedSubTabConsumed()
            }
            null -> Unit
        }
    }

    val categories by remember(items) {
        derivedStateOf {
            listOf("All", "Low Stock", "Out") + items.map { it.category }.distinct().sorted()
        }
    }

    val filteredItems by remember(items, searchQuery, selectedFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            items.filter { item ->
                val matchesFilter = when (selectedFilter) {
                    "All" -> true
                    "Low Stock" -> item.isLowStock
                    "Out" -> item.isOutOfStock
                    else -> item.category.equals(selectedFilter, ignoreCase = true)
                }
                val matchesQuery = q.isEmpty() ||
                    item.name.lowercase().contains(q) ||
                    item.sku.lowercase().contains(q) ||
                    item.category.lowercase().contains(q)
                matchesFilter && matchesQuery
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SegmentedButton(
                selected = activeSubTab == InventorySubTab.STOCK,
                onClick = { activeSubTab = InventorySubTab.STOCK },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 3),
                modifier = Modifier.testTag("inventory_tab_stock")
            ) {
                Text(stringResource(R.string.inventory_tab_stock), maxLines = 1)
            }
            SegmentedButton(
                selected = activeSubTab == InventorySubTab.PURCHASES,
                onClick = { activeSubTab = InventorySubTab.PURCHASES },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 3),
                modifier = Modifier.testTag("inventory_tab_purchases")
            ) {
                val label = if (openPurchaseCount > 0) {
                    "${stringResource(R.string.inventory_tab_purchases)} ($openPurchaseCount)"
                } else {
                    stringResource(R.string.inventory_tab_purchases)
                }
                Text(label, maxLines = 1)
            }
            SegmentedButton(
                selected = activeSubTab == InventorySubTab.DEMAND,
                onClick = { activeSubTab = InventorySubTab.DEMAND },
                shape = SegmentedButtonDefaults.itemShape(index = 2, count = 3),
                modifier = Modifier.testTag("inventory_tab_demand")
            ) {
                val label = if (activeDemandBadgeCount > 0) {
                    "${stringResource(R.string.inventory_tab_demand)} ($activeDemandBadgeCount)"
                } else {
                    stringResource(R.string.inventory_tab_demand)
                }
                Text(label, maxLines = 1)
            }
        }

        if (activeSubTab == InventorySubTab.DEMAND) {
            DemandTabContent(
                inventory = items,
                bills = bills,
                purchaseOrders = purchaseOrders,
                khataAccounts = khataAccounts,
                itemDemandsState = itemDemandsState,
                demandForecastState = demandForecastState,
                settings = settings,
                isBusy = isBusy,
                openLogDemandTrigger = openLogDemandTrigger,
                onLogDemandTriggerConsumed = onLogDemandTriggerConsumed,
                onSaveDemand = onSaveDemand,
                onUpdateDemandStatus = onUpdateDemandStatus,
                onDeleteDemand = onDeleteDemand,
                onQuickRestock = onQuickRestock,
                onDraftPurchaseOrders = onCreatePurchaseOrders,
                onGenerateAiForecast = onGenerateAiForecast,
                onClearAiForecast = onClearAiForecast,
                onNotice = onNotice,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else if (activeSubTab == InventorySubTab.PURCHASES) {
            PurchasesTabContent(
                purchasesState = purchasesState,
                purchaseReturnsState = purchaseReturnsState,
                purchaseOrdersState = purchaseOrdersState,
                inventory = items,
                settings = settings,
                isBusy = isBusy,
                openAutoPoTrigger = openAutoPoTrigger,
                onAutoPoTriggerConsumed = onAutoPoTriggerConsumed,
                requestedSubTab = requestedSubTab,
                onRequestedSubTabConsumed = onRequestedSubTabConsumed,
                onCreatePurchase = onCreatePurchase,
                onRecordPayment = onRecordPurchasePayment,
                onUpdateNotes = onUpdatePurchaseNotes,
                onDeletePurchase = onDeletePurchase,
                onCreateReturn = onCreatePurchaseReturn,
                onUpdateReturnStatus = onUpdatePurchaseReturnStatus,
                onUpdateReturnNotes = onUpdatePurchaseReturnNotes,
                onDeleteReturn = onDeletePurchaseReturn,
                onCreatePurchaseOrders = onCreatePurchaseOrders,
                onUpdatePurchaseOrderStatus = onUpdatePurchaseOrderStatus,
                onUpdatePurchaseOrderNotes = onUpdatePurchaseOrderNotes,
                onDeletePurchaseOrder = onDeletePurchaseOrder,
                onConvertPurchaseOrder = onConvertPurchaseOrder,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Search & Filters
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search name, SKU, or category") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (searchQuery.isNotEmpty()) {
                                IconButton(onClick = { searchQuery = "" }) {
                                    Icon(
                                        Icons.Rounded.Close,
                                        contentDescription = stringResource(R.string.cd_clear_search)
                                    )
                                }
                            }
                            IconButton(
                                onClick = onOpenScanner,
                                modifier = Modifier.testTag("inventory_scan_button")
                            ) {
                                Icon(
                                    Icons.Rounded.QrCodeScanner,
                                    contentDescription = stringResource(R.string.cd_open_scanner),
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("inventory_search_input")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    categories.forEach { cat ->
                        FilterChip(
                            selected = selectedFilter == cat,
                            onClick = { selectedFilter = cat },
                            label = {
                                val countSuffix = when (cat) {
                                    "Low Stock" -> " (${items.count { it.isLowStock }})"
                                    "Out" -> " (${items.count { it.isOutOfStock }})"
                                    else -> ""
                                }
                                Text(cat + countSuffix)
                            }
                        )
                    }
                }
            }

            when (inventoryState) {
                is UiState.Loading -> {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    ErrorBanner(message = inventoryState.message)
                }
                is UiState.Success -> {
                    if (filteredItems.isEmpty()) {
                        EmptyStateCard(
                            title = if (items.isEmpty()) stringResource(R.string.empty_inventory_title)
                            else "No matching items",
                            description = if (items.isEmpty()) stringResource(R.string.empty_inventory_desc)
                            else "Try adjusting your search or filter chips.",
                            actionLabel = if (items.isEmpty()) "Add first item" else null,
                            onAction = if (items.isEmpty()) {
                                {
                                    editingItem = null
                                    initialPriceOverride = null
                                    showEditor = true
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
                                    text = "${filteredItems.size} item${if (filteredItems.size == 1) "" else "s"} • Value ${formatCurrency(filteredItems.sumOf { it.stockValue }, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(filteredItems, key = { it.id }) { item ->
                                InventoryItemCard(
                                    item = item,
                                    currency = currency,
                                    onEdit = {
                                        editingItem = item
                                        initialPriceOverride = null
                                        showEditor = true
                                    },
                                    onDecrement = { onAdjustStock(item, -1L) },
                                    onIncrement = { onAdjustStock(item, 1L) }
                                )
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingItem = null
                initialPriceOverride = null
                showEditor = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("add_inventory_fab")
        ) {
            Icon(Icons.Rounded.Add, contentDescription = "Add inventory item")
        }
            }
        }
    }

    if (showEditor) {
        InventoryEditorSheet(
            existingItem = editingItem,
            initialPrice = initialPriceOverride,
            initialSku = initialSkuOverride,
            currency = currency,
            isBusy = isBusy,
            onDismiss = {
                showEditor = false
                editingItem = null
                initialPriceOverride = null
                initialSkuOverride = null
            },
            onSave = { name, sku, category, unitPrice, costPrice, qty, threshold, unit ->
                onSaveItem(
                    editingItem?.id,
                    name, sku, category, unitPrice, costPrice, qty, threshold, unit
                ) {
                    showEditor = false
                    editingItem = null
                    initialPriceOverride = null
                    initialSkuOverride = null
                }
            },
            onRequestDelete = editingItem?.let { item ->
                { itemToDelete = item }
            }
        )
    }

    itemToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { itemToDelete = null },
            title = { Text("Remove ${target.name}?") },
            text = { Text("This deletes the product from your inventory. Existing invoices will keep their saved line items.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteItem(target.id) {
                            itemToDelete = null
                            showEditor = false
                            editingItem = null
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
                TextButton(onClick = { itemToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun InventoryItemCard(
    item: InventoryItem,
    currency: String,
    onEdit: () -> Unit,
    onDecrement: () -> Unit,
    onIncrement: () -> Unit
) {
    val (statusLabel, statusBg, statusFg) = when {
        item.isOutOfStock -> Triple(
            "OUT",
            MaterialTheme.colorScheme.errorContainer,
            MaterialTheme.colorScheme.onErrorContainer
        )
        item.isLowStock -> Triple(
            "LOW",
            MaterialTheme.colorScheme.tertiaryContainer,
            MaterialTheme.colorScheme.onTertiaryContainer
        )
        else -> Triple(
            "IN STOCK",
            MaterialTheme.colorScheme.primaryContainer,
            MaterialTheme.colorScheme.onPrimaryContainer
        )
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
            .testTag("inventory_item_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = item.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = statusLabel,
                            containerColor = statusBg,
                            contentColor = statusFg
                        )
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    val meta = buildString {
                        append(item.category)
                        if (item.sku.isNotBlank()) {
                            append(" • ")
                            append(item.sku)
                        }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = stringResource(R.string.cd_edit_item),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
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
                        text = "${formatCurrency(item.unitPrice, currency)} / ${item.unit}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val marginStr = String.format(Locale.getDefault(), "%.0f%% margin", item.profitMarginPercent)
                    Text(
                        text = "Cost ${formatCurrency(item.costPrice, currency)} • $marginStr",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                StockStepper(
                    quantity = item.quantity,
                    onDecrement = onDecrement,
                    onIncrement = onIncrement
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun InventoryEditorSheet(
    existingItem: InventoryItem?,
    initialPrice: Double?,
    initialSku: String? = null,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (
        name: String,
        sku: String,
        category: String,
        unitPrice: Double,
        costPrice: Double,
        quantity: Long,
        lowStockThreshold: Long,
        unit: String
    ) -> Unit,
    onRequestDelete: (() -> Unit)?
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(existingItem?.name ?: "") }
    var sku by remember { mutableStateOf(existingItem?.sku ?: initialSku.orEmpty()) }
    var category by remember { mutableStateOf(existingItem?.category ?: "General") }
    var unitPrice by remember {
        mutableStateOf(
            when {
                existingItem != null -> formatPlainDecimal(existingItem.unitPrice)
                initialPrice != null && initialPrice > 0.0 -> formatPlainDecimal(initialPrice)
                else -> ""
            }
        )
    }
    var costPrice by remember {
        mutableStateOf(existingItem?.let { formatPlainDecimal(it.costPrice) } ?: "")
    }
    var quantity by remember { mutableStateOf(existingItem?.quantity?.toString() ?: "10") }
    var lowThreshold by remember { mutableStateOf(existingItem?.lowStockThreshold?.toString() ?: "5") }
    var unit by remember { mutableStateOf(existingItem?.unit ?: "pcs") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedSell = unitPrice.toDoubleOrNull() ?: 0.0
    val parsedCost = costPrice.toDoubleOrNull() ?: 0.0
    val liveProfit = parsedSell - parsedCost
    val liveMargin = if (parsedSell > 0.0) (liveProfit / parsedSell) * 100.0 else 0.0

    val quickUnits = listOf("pcs", "kg", "box", "pack", "L", "hrs")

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
                Text(
                    text = if (existingItem == null) "Add inventory item" else "Edit item",
                    style = MaterialTheme.typography.headlineMedium
                )
                if (onRequestDelete != null) {
                    IconButton(onClick = onRequestDelete) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_item),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            OutlinedTextField(
                value = name,
                onValueChange = { name = it.take(120); errorText = null },
                label = { Text("Product name *") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("item_name_input")
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = category,
                    onValueChange = { category = it.take(50) },
                    label = { Text("Category") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = sku,
                    onValueChange = { sku = it.take(40) },
                    label = { Text("SKU / Code") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = unitPrice,
                    onValueChange = { unitPrice = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    label = { Text("Sell price ($currency) *") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("item_price_input")
                )
                OutlinedTextField(
                    value = costPrice,
                    onValueChange = { costPrice = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    label = { Text("Cost price ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            if (parsedSell > 0.0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (liveProfit >= 0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                    else MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Unit profit",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (liveProfit >= 0) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                        )
                        Text(
                            text = "${formatCurrency(liveProfit, currency)} (${String.format(Locale.getDefault(), "%.1f%%", liveMargin)})",
                            style = MaterialTheme.typography.labelLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (liveProfit >= 0) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = quantity,
                    onValueChange = { quantity = it.filter(Char::isDigit).take(8) },
                    label = { Text("Stock qty") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("item_qty_input")
                )
                OutlinedTextField(
                    value = lowThreshold,
                    onValueChange = { lowThreshold = it.filter(Char::isDigit).take(6) },
                    label = { Text("Low alert at") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = "Unit",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    quickUnits.forEach { u ->
                        FilterChip(
                            selected = unit == u,
                            onClick = { unit = u },
                            label = { Text(u) }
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

            Spacer(modifier = Modifier.height(4.dp))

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
                        val cleanName = name.trim()
                        val sell = unitPrice.toDoubleOrNull()
                        val cost = costPrice.toDoubleOrNull() ?: 0.0
                        val qty = quantity.toLongOrNull() ?: 0L
                        val thresh = lowThreshold.toLongOrNull() ?: 5L
                        when {
                            cleanName.isEmpty() -> errorText = "Enter a product name."
                            sell == null || sell < 0.0 -> errorText = "Enter a valid selling price."
                            cost < 0.0 -> errorText = "Cost price cannot be negative."
                            else -> onSave(cleanName, sku, category, sell, cost, qty, thresh, unit)
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.4f)
                        .height(50.dp)
                        .testTag("save_item_button")
                ) {
                    Text(if (existingItem == null) "Save item" else "Update item")
                }
            }
        }
    }
}
