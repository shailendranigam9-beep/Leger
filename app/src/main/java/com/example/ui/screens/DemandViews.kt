package com.example.ui.screens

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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.CheckCircleOutline
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ai.DemandForecastRecommendation
import com.example.ai.DemandForecastState
import com.example.data.Bill
import com.example.data.BusinessSettings
import com.example.data.DemandPriority
import com.example.data.DemandStatus
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.data.KhataAccount
import com.example.data.NewPurchaseOrderInput
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.UiState
import com.example.ui.components.CustomRestockBottomSheet
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import java.util.Locale

private enum class DemandFilterChip(val label: String) {
    ALL("All"),
    REORDER("Reorder Now"),
    FAST("Fast"),
    SLOW("Slow"),
    REQUESTS("Requests")
}

@Composable
fun ItemDemandOverviewCard(
    summary: DemandOverviewSummary,
    onOpenDemand: () -> Unit,
    onQuickLogDemand: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onOpenDemand)
            .testTag("overview_item_demand_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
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
                        imageVector = Icons.Rounded.TrendingUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(R.string.demand_overview_title),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = stringResource(R.string.demand_open_tab_cd),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DemandMiniStat(
                    label = stringResource(R.string.demand_stat_reorder),
                    value = summary.urgentReorderCount.toString(),
                    highlight = summary.urgentReorderCount > 0,
                    isWarning = true,
                    modifier = Modifier.weight(1f)
                )
                DemandMiniStat(
                    label = stringResource(R.string.demand_stat_fast),
                    value = summary.fastMoverCount.toString(),
                    highlight = false,
                    isWarning = false,
                    modifier = Modifier.weight(1f)
                )
                DemandMiniStat(
                    label = stringResource(R.string.demand_stat_waiting),
                    value = summary.waitingRequestCount.toString(),
                    highlight = summary.waitingRequestCount > 0,
                    isWarning = false,
                    modifier = Modifier.weight(1f)
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (summary.readyToNotifyCount > 0) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${summary.readyToNotifyCount} ready to notify",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                } else {
                    Text(
                        text = stringResource(R.string.demand_overview_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))
                FilledTonalButton(
                    onClick = onQuickLogDemand,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("overview_log_demand_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.demand_log_short))
                }
            }
        }
    }
}

@Composable
private fun DemandMiniStat(
    label: String,
    value: String,
    highlight: Boolean,
    isWarning: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = when {
        highlight && isWarning -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
        highlight -> MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
        else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    }
    val fg = when {
        highlight && isWarning -> MaterialTheme.colorScheme.onErrorContainer
        highlight -> MaterialTheme.colorScheme.onPrimaryContainer
        else -> MaterialTheme.colorScheme.onSurface
    }
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = bg
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = value,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = fg,
                maxLines = 1
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fg.copy(alpha = 0.8f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DemandTabContent(
    inventory: List<InventoryItem>,
    bills: List<Bill>,
    purchaseOrders: List<PurchaseOrder>,
    khataAccounts: List<KhataAccount>,
    itemDemandsState: UiState<List<ItemDemandRequest>>,
    demandForecastState: DemandForecastState,
    settings: BusinessSettings,
    isBusy: Boolean,
    openLogDemandTrigger: Boolean,
    onLogDemandTriggerConsumed: () -> Unit,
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
    ) -> Unit,
    onUpdateDemandStatus: (String, DemandStatus, () -> Unit) -> Unit,
    onDeleteDemand: (String, () -> Unit) -> Unit,
    onQuickRestock: (InventoryItem, Long) -> Unit,
    onDraftPurchaseOrders: (List<NewPurchaseOrderInput>, () -> Unit) -> Unit,
    onGenerateAiForecast: (List<DemandMetric>, List<ItemDemandRequest>, Int) -> Unit,
    onClearAiForecast: () -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val demands = (itemDemandsState as? UiState.Success)?.data ?: emptyList()

    var windowDays by remember { mutableIntStateOf(30) }
    var selectedFilter by remember { mutableStateOf(DemandFilterChip.ALL) }
    var showLogSheet by remember { mutableStateOf(false) }
    var editingDemand by remember { mutableStateOf<ItemDemandRequest?>(null) }
    var demandToDelete by remember { mutableStateOf<ItemDemandRequest?>(null) }
    var notifyTarget by remember { mutableStateOf<ItemDemandRequest?>(null) }
    var restockTarget by remember { mutableStateOf<InventoryItem?>(null) }
    var showAiSheet by remember { mutableStateOf(false) }

    LaunchedEffect(openLogDemandTrigger) {
        if (openLogDemandTrigger) {
            editingDemand = null
            showLogSheet = true
            onLogDemandTriggerConsumed()
        }
    }

    val invById = remember(inventory) { inventory.associateBy { it.id } }
    val invByLowerName = remember(inventory) {
        inventory.associateBy { it.name.trim().lowercase(Locale.ROOT) }
    }

    val metrics = remember(inventory, bills, demands, purchaseOrders, windowDays) {
        buildDemandMetrics(
            inventory = inventory,
            bills = bills,
            demands = demands,
            purchaseOrders = purchaseOrders,
            windowDays = windowDays
        )
    }

    val filteredMetrics = remember(metrics, selectedFilter) {
        when (selectedFilter) {
            DemandFilterChip.ALL -> metrics
            DemandFilterChip.REORDER -> metrics.filter { it.needsReorderNow || it.waitingCustomerQty > 0L }
            DemandFilterChip.FAST -> metrics.filter { it.velocityTier == VelocityTier.FAST }
            DemandFilterChip.SLOW -> metrics.filter { it.velocityTier == VelocityTier.SLOW || it.velocityTier == VelocityTier.NO_SALES }
            DemandFilterChip.REQUESTS -> emptyList()
        }
    }

    val visibleDemands = remember(demands, selectedFilter) {
        when (selectedFilter) {
            DemandFilterChip.ALL,
            DemandFilterChip.REQUESTS -> demands
            DemandFilterChip.REORDER -> demands.filter {
                it.demandStatus == DemandStatus.WAITING || it.demandStatus == DemandStatus.ORDERED || it.demandStatus == DemandStatus.READY
            }
            else -> emptyList()
        }
    }

    val waitingActive = remember(demands) {
        demands.filter { it.demandStatus != DemandStatus.FULFILLED && it.demandStatus != DemandStatus.NOTIFIED }
    }

    fun draftPoForMetric(metric: DemandMetric) {
        val qty = metric.suggestedOrderQty.coerceAtLeast(
            if (metric.waitingCustomerQty > 0L) metric.waitingCustomerQty else 10L
        )
        val poNum = nextPoNumber(purchaseOrders)
        val input = NewPurchaseOrderInput(
            poNumber = poNum,
            supplierName = "Pending Supplier",
            supplierPhone = "",
            items = listOf(
                PurchaseLineItem(
                    itemId = metric.item.id,
                    name = metric.item.name,
                    quantity = qty,
                    unitCost = metric.item.costPrice.coerceAtLeast(0.0)
                )
            ),
            taxPercent = 0.0,
            notes = "Drafted from Item Demand (${windowDays}d trend)"
        )
        onDraftPurchaseOrders(listOf(input)) {
            onNotice("Draft $poNum created for ${metric.item.name} ($qty ${metric.item.unit}).")
        }
    }

    fun draftPoForRecommendation(rec: DemandForecastRecommendation) {
        val matched = invById[rec.itemId] ?: invByLowerName[rec.itemName.trim().lowercase(Locale.ROOT)]
        val unitCost = matched?.costPrice?.takeIf { it > 0.0 }
            ?: if (rec.recommendedOrderQty > 0L && rec.estimatedCost > 0.0) rec.estimatedCost / rec.recommendedOrderQty else 0.0
        val poNum = nextPoNumber(purchaseOrders)
        val input = NewPurchaseOrderInput(
            poNumber = poNum,
            supplierName = "Pending Supplier",
            supplierPhone = "",
            items = listOf(
                PurchaseLineItem(
                    itemId = matched?.id.orEmpty(),
                    name = matched?.name ?: rec.itemName,
                    quantity = rec.recommendedOrderQty.coerceAtLeast(1L),
                    unitCost = unitCost
                )
            ),
            taxPercent = 0.0,
            notes = "Drafted from AI Demand Forecast: ${rec.rationale.take(120)}"
        )
        onDraftPurchaseOrders(listOf(input)) {
            onNotice("Draft $poNum created for ${rec.itemName}.")
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Controls row: Time window + AI Forecast
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(7, 14, 30).forEach { days ->
                            FilterChip(
                                selected = windowDays == days,
                                onClick = { windowDays = days },
                                label = { Text("${days}d") },
                                modifier = Modifier.testTag("demand_window_${days}d")
                            )
                        }
                    }

                    FilledTonalButton(
                        onClick = {
                            showAiSheet = true
                            onGenerateAiForecast(metrics, waitingActive, windowDays)
                        },
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .height(48.dp)
                            .testTag("demand_ai_forecast_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.demand_ai_button), maxLines = 1)
                    }
                }

                // Category filter row
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DemandFilterChip.entries.forEach { chip ->
                        val countSuffix = when (chip) {
                            DemandFilterChip.REORDER -> " (${metrics.count { it.needsReorderNow }})"
                            DemandFilterChip.FAST -> " (${metrics.count { it.velocityTier == VelocityTier.FAST }})"
                            DemandFilterChip.REQUESTS -> " (${waitingActive.size})"
                            else -> ""
                        }
                        FilterChip(
                            selected = selectedFilter == chip,
                            onClick = { selectedFilter = chip },
                            label = { Text(chip.label + countSuffix) },
                            modifier = Modifier.testTag("demand_filter_${chip.name.lowercase()}")
                        )
                    }
                }
            }

            if (itemDemandsState is UiState.Error) {
                ErrorBanner(
                    message = itemDemandsState.message,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (itemDemandsState is UiState.Loading && inventory.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (visibleDemands.isEmpty() && filteredMetrics.isEmpty()) {
                EmptyStateCard(
                    title = stringResource(R.string.demand_empty_title),
                    description = stringResource(R.string.demand_empty_desc),
                    actionLabel = stringResource(R.string.demand_log_title),
                    onAction = {
                        editingDemand = null
                        showLogSheet = true
                    }
                )
            } else {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (visibleDemands.isNotEmpty()) {
                        item(key = "demand_requests_header") {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 4.dp, bottom = 2.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Customer Requests (${visibleDemands.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                TextButton(
                                    onClick = {
                                        editingDemand = null
                                        showLogSheet = true
                                    }
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Add,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(stringResource(R.string.demand_log_short))
                                }
                            }
                        }

                        items(visibleDemands, key = { "req_${it.id}" }) { req ->
                            val matched = findMatchingInventoryItem(req, invById, invByLowerName)
                            val readyToNotify = isDemandReadyToNotify(req, matched)
                            DemandRequestCard(
                                request = req,
                                matchedItem = matched,
                                readyToNotify = readyToNotify,
                                onEdit = {
                                    editingDemand = req
                                    showLogSheet = true
                                },
                                onNotify = { notifyTarget = req },
                                onFulfill = {
                                    onUpdateDemandStatus(req.id, DemandStatus.FULFILLED) {
                                        onNotice("Marked ${req.itemName} request fulfilled.")
                                    }
                                }
                            )
                        }
                    }

                    if (filteredMetrics.isNotEmpty()) {
                        item(key = "demand_metrics_header") {
                            Text(
                                text = "Stock Trends & Reorder (${filteredMetrics.size})",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = if (visibleDemands.isNotEmpty()) 10.dp else 4.dp, bottom = 2.dp)
                            )
                        }

                        items(filteredMetrics, key = { "metric_${it.item.id}" }) { metric ->
                            DemandMetricCard(
                                metric = metric,
                                currency = currency,
                                onRestock = { restockTarget = metric.item },
                                onDraftPo = { draftPoForMetric(metric) }
                            )
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                editingDemand = null
                showLogSheet = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("demand_log_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.Add,
                contentDescription = stringResource(R.string.cd_log_demand)
            )
        }
    }

    if (showLogSheet) {
        LogDemandSheet(
            existingRequest = editingDemand,
            inventory = inventory,
            khataAccounts = khataAccounts,
            isBusy = isBusy,
            onDismiss = {
                showLogSheet = false
                editingDemand = null
            },
            onSave = { existingId, itemId, itemName, qty, custName, custPhone, priority, status, notes ->
                onSaveDemand(existingId, itemId, itemName, qty, custName, custPhone, priority, status, notes) {
                    showLogSheet = false
                    editingDemand = null
                }
            },
            onRequestDelete = { req ->
                demandToDelete = req
            }
        )
    }

    demandToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { demandToDelete = null },
            title = { Text("Delete demand request?") },
            text = { Text("Remove ${target.itemName} (${target.requestedQty}) from waiting demand?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteDemand(target.id) {
                            demandToDelete = null
                            showLogSheet = false
                            editingDemand = null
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
                TextButton(onClick = { demandToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }

    notifyTarget?.let { req ->
        val matched = findMatchingInventoryItem(req, invById, invByLowerName)
        CustomerRestockNotifySheet(
            request = req,
            storeName = settings.businessName,
            unitLabel = matched?.unit.orEmpty(),
            onMarkStatus = { newStatus ->
                onUpdateDemandStatus(req.id, newStatus) {
                    onNotice("Marked ${req.itemName} as ${newStatus.label}.")
                }
            },
            onNotice = onNotice,
            onDismiss = { notifyTarget = null }
        )
    }

    restockTarget?.let { item ->
        CustomRestockBottomSheet(
            item = item,
            onDismiss = { restockTarget = null },
            onConfirm = { added ->
                onQuickRestock(item, added)
                restockTarget = null
            }
        )
    }

    if (showAiSheet) {
        DemandAiForecastSheet(
            state = demandForecastState,
            currencySymbol = currency,
            windowDays = windowDays,
            onRetry = { onGenerateAiForecast(metrics, waitingActive, windowDays) },
            onDraftPoFromRecommendation = { rec ->
                draftPoForRecommendation(rec)
                showAiSheet = false
            },
            onDismiss = {
                showAiSheet = false
                if (demandForecastState is DemandForecastState.Error) {
                    onClearAiForecast()
                }
            }
        )
    }
}

@Composable
private fun DemandRequestCard(
    request: ItemDemandRequest,
    matchedItem: InventoryItem?,
    readyToNotify: Boolean,
    onEdit: () -> Unit,
    onNotify: () -> Unit,
    onFulfill: () -> Unit
) {
    val isHigh = request.demandPriority == DemandPriority.HIGH
    val statusColors = when {
        readyToNotify -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        request.demandStatus == DemandStatus.FULFILLED -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
        isHigh -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
        else -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
    }
    val borderColor = if (readyToNotify) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(if (readyToNotify) 1.5.dp else 1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onEdit)
            .testTag("demand_request_card")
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
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = request.itemName,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isHigh) {
                            StatusBadge(
                                text = "HIGH",
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                    val meta = buildString {
                        append("Qty ${request.requestedQty}")
                        if (matchedItem != null) {
                            append(" • Stock ${matchedItem.quantity} ${matchedItem.unit}")
                        }
                        if (request.customerName.isNotBlank()) {
                            append(" • ${request.customerName}")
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
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(
                    text = if (readyToNotify) "BACK IN STOCK" else request.demandStatus.label.uppercase(),
                    containerColor = statusColors.first,
                    contentColor = statusColors.second
                )
            }

            if (request.notes.isNotBlank()) {
                Text(
                    text = request.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (request.demandStatus != DemandStatus.FULFILLED) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (readyToNotify || request.customerPhone.isNotBlank() || request.customerName.isNotBlank()) {
                        if (readyToNotify) {
                            Button(
                                onClick = onNotify,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("demand_notify_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Chat,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.demand_notify_cta))
                            }
                        } else {
                            OutlinedButton(
                                onClick = onNotify,
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("demand_notify_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Chat,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(stringResource(R.string.demand_notify_cta))
                            }
                        }
                    }

                    FilledTonalButton(
                        onClick = onFulfill,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("demand_fulfill_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircleOutline,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.demand_mark_fulfilled))
                    }
                }
            }
        }
    }
}

@Composable
private fun DemandMetricCard(
    metric: DemandMetric,
    currency: String,
    onRestock: () -> Unit,
    onDraftPo: () -> Unit
) {
    val tierColors = when (metric.velocityTier) {
        VelocityTier.FAST -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        VelocityTier.STEADY -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        VelocityTier.SLOW -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        VelocityTier.NO_SALES -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            width = if (metric.needsReorderNow) 1.5.dp else 1.dp,
            color = if (metric.needsReorderNow) {
                MaterialTheme.colorScheme.error.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("demand_metric_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = metric.item.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Stock ${metric.item.quantity} ${metric.item.unit} • ${formatDaysOfCover(metric.daysOfCover)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (metric.needsReorderNow) {
                            MaterialTheme.colorScheme.error
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                StatusBadge(
                    text = metric.velocityTier.label.uppercase(),
                    containerColor = tierColors.first,
                    contentColor = tierColors.second
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DemandPill("${metric.unitsSold} sold / ${metric.windowDays}d")
                DemandPill(formatVelocityRate(metric.dailyRate, metric.item.unit))
                if (metric.waitingCustomerQty > 0L) {
                    DemandPill("${metric.waitingCustomerQty} waiting", isAccent = true)
                }
                if (metric.onOpenPoQty > 0L) {
                    DemandPill("${metric.onOpenPoQty} on PO")
                }
            }

            if (metric.suggestedOrderQty > 0L) {
                val costSuffix = if (metric.estimatedOrderCost > 0.0) {
                    " • ~${formatCurrency(metric.estimatedOrderCost, currency)}"
                } else ""
                Text(
                    text = "Suggested order: ${metric.suggestedOrderQty} ${metric.item.unit}$costSuffix",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (metric.needsReorderNow) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    }
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = onRestock,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("demand_restock_button")
                ) {
                    Text(stringResource(R.string.restock_add_stock))
                }
                FilledTonalButton(
                    onClick = onDraftPo,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("demand_draft_po_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalShipping,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.demand_draft_po_cta))
                }
            }
        }
    }
}

@Composable
private fun DemandPill(
    text: String,
    isAccent: Boolean = false
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = if (isAccent) {
            MaterialTheme.colorScheme.tertiaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
        }
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
            color = if (isAccent) {
                MaterialTheme.colorScheme.onTertiaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
        )
    }
}
