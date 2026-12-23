package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.TrendingUp
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.Bill
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.UiState
import com.example.ui.AppDestination
import com.example.ui.analytics.SalesAnalyticsCard
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.LowStockAlertBanner
import com.example.ui.components.MetricBentoCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatShortDate

@Composable
fun OverviewScreen(
    inventoryState: UiState<List<InventoryItem>>,
    billsState: UiState<List<Bill>>,
    settings: BusinessSettings,
    onNewBill: () -> Unit,
    onVoiceBill: () -> Unit,
    onAddItem: () -> Unit,
    onOpenCalculator: () -> Unit,
    onNavigate: (AppDestination) -> Unit,
    onQuickRestock: (InventoryItem, Long) -> Unit,
    onDraftPurchaseOrders: (() -> Unit)? = null,
    restockingItemIds: Set<String> = emptySet(),
    dayBookSummary: DayBookSummary? = null,
    isDayBookLoading: Boolean = false,
    onOpenDayBook: () -> Unit = {},
    demandSummary: DemandOverviewSummary? = null,
    onOpenItemDemand: () -> Unit = {},
    onQuickLogDemand: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val inventory = (inventoryState as? UiState.Success)?.data ?: emptyList()
    val bills = (billsState as? UiState.Success)?.data ?: emptyList()

    val paidRevenue = bills.filter { it.billStatus == BillStatus.PAID }.sumOf { it.total }
    val pendingAmount = bills.filter { it.billStatus == BillStatus.PENDING }.sumOf { it.total }
    val pendingCount = bills.count { it.billStatus == BillStatus.PENDING }
    val stockValue = inventory.sumOf { it.stockValue }
    val totalUnits = inventory.sumOf { it.quantity }
    val alertItems = inventory
        .filter { it.isOutOfStock || it.isLowStock }
        .sortedBy { it.quantity }

    val isLoading = inventoryState is UiState.Loading || billsState is UiState.Loading

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        if (inventoryState is UiState.Error) {
            item { ErrorBanner(message = inventoryState.message) }
        }
        if (billsState is UiState.Error) {
            item { ErrorBanner(message = billsState.message) }
        }

        // Real-time Low Stock Alert Notification Banner
        if (alertItems.isNotEmpty()) {
            item(key = "low_stock_alert_banner_item") {
                LowStockAlertBanner(
                    alertItems = alertItems,
                    restockingItemIds = restockingItemIds,
                    onQuickRestock = onQuickRestock,
                    onOpenInventory = { onNavigate(AppDestination.INVENTORY) },
                    onDraftPurchaseOrders = onDraftPurchaseOrders
                )
            }
        }

        // Hero Revenue Banner
        item {
            Surface(
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier.fillMaxWidth(),
                color = MaterialTheme.colorScheme.primary
            ) {
                Box(
                    modifier = Modifier
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    MaterialTheme.colorScheme.primary,
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
                                )
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Collected revenue",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = formatCurrency(paidRevenue, currency),
                                    style = MaterialTheme.typography.displayMedium.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(22.dp),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    strokeWidth = 2.dp
                                )
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            HeroPillStat(
                                label = "Pending",
                                value = "${formatCurrency(pendingAmount, currency)} ($pendingCount)",
                                modifier = Modifier.weight(1f)
                            )
                            HeroPillStat(
                                label = "Invoices",
                                value = "${bills.size} total",
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }
        }

        // Quick Actions Row
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickActionTile(
                    icon = Icons.Rounded.ReceiptLong,
                    label = "New Bill",
                    isPrimary = true,
                    onClick = onNewBill,
                    testTag = "overview_new_bill_button",
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Mic,
                    label = "Voice",
                    isPrimary = true,
                    onClick = onVoiceBill,
                    testTag = "overview_voice_bill_button",
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Add,
                    label = "Stock",
                    isPrimary = false,
                    onClick = onAddItem,
                    testTag = "overview_add_item_button",
                    modifier = Modifier.weight(1f)
                )
                QuickActionTile(
                    icon = Icons.Rounded.Calculate,
                    label = "Calc",
                    isPrimary = false,
                    onClick = onOpenCalculator,
                    testTag = "overview_calculator_button",
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // KPI Bento Grid
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                MetricBentoCard(
                    title = "Stock value",
                    value = formatCurrency(stockValue, currency),
                    subtitle = "$totalUnits units • ${inventory.size} SKUs",
                    icon = Icons.Rounded.Inventory2,
                    accentColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MetricBentoCard(
                    title = "Low stock",
                    value = alertItems.size.toString(),
                    subtitle = if (alertItems.isEmpty()) "All stocked" else "Needs restock",
                    icon = if (alertItems.isEmpty()) Icons.Rounded.TrendingUp else Icons.Rounded.WarningAmber,
                    accentColor = if (alertItems.isEmpty()) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.tertiary
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Today's Cash Flow / Day Book Card
        if (dayBookSummary != null) {
            item(key = "overview_day_book_card_item") {
                TodayCashFlowCard(
                    summary = dayBookSummary,
                    currencySymbol = currency,
                    isLoading = isDayBookLoading,
                    onClick = onOpenDayBook
                )
            }
        }

        // Item Demand Card
        if (demandSummary != null) {
            item(key = "overview_item_demand_card_item") {
                ItemDemandOverviewCard(
                    summary = demandSummary,
                    onOpenDemand = onOpenItemDemand,
                    onQuickLogDemand = onQuickLogDemand
                )
            }
        }

        // Daily Revenue Trends Chart
        item {
            SalesAnalyticsCard(
                bills = bills,
                currencySymbol = currency,
                isLoading = billsState is UiState.Loading,
                onCreateBill = onNewBill
            )
        }

        // Low Stock Alerts
        if (alertItems.isNotEmpty()) {
            item {
                SectionHeader(
                    title = "Restock watchlist",
                    actionLabel = "Inventory",
                    onAction = { onNavigate(AppDestination.INVENTORY) }
                )
            }
            items(alertItems.take(4), key = { "alert_${it.id}" }) { item ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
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
                                    text = if (item.isOutOfStock) "OUT" else "${item.quantity} LEFT",
                                    containerColor = if (item.isOutOfStock) {
                                        MaterialTheme.colorScheme.errorContainer
                                    } else {
                                        MaterialTheme.colorScheme.tertiaryContainer
                                    },
                                    contentColor = if (item.isOutOfStock) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onTertiaryContainer
                                    }
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = "${item.category} • ${formatCurrency(item.unitPrice, currency)} / ${item.unit}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        val isWatchlistRestocking = item.id in restockingItemIds
                        FilledTonalButton(
                            onClick = { onQuickRestock(item, 10L) },
                            enabled = !isWatchlistRestocking,
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            modifier = Modifier.height(48.dp)
                        ) {
                            if (isWatchlistRestocking) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp
                                )
                            } else {
                                Text(
                                    text = "+10",
                                    style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Invoices
        item {
            SectionHeader(
                title = "Recent invoices",
                actionLabel = if (bills.isNotEmpty()) "View all" else null,
                onAction = { onNavigate(AppDestination.BILLING) }
            )
        }

        if (bills.isEmpty() && !isLoading) {
            item {
                Surface(
                    shape = RoundedCornerShape(22.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    EmptyStateCard(
                        title = "Ready for your first sale",
                        description = "Add stock items or create a quick invoice using the register calculator.",
                        actionLabel = "Create first bill",
                        onAction = onNewBill
                    )
                }
            }
        } else {
            items(bills.take(5), key = { "recent_${it.id}" }) { bill ->
                RecentBillRow(
                    bill = bill,
                    currency = currency,
                    onClick = { onNavigate(AppDestination.BILLING) }
                )
            }
        }

        item { Spacer(modifier = Modifier.height(80.dp)) }
    }
}

@Composable
private fun HeroPillStat(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.78f)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    icon: ImageVector,
    label: String,
    isPrimary: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(74.dp)
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        shape = RoundedCornerShape(18.dp),
        color = if (isPrimary) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surface
        },
        border = BorderStroke(
            1.dp,
            if (isPrimary) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            else MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = if (isPrimary) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground
        )
        if (actionLabel != null && onAction != null) {
            TextButton(onClick = onAction) {
                Text(actionLabel, style = MaterialTheme.typography.labelLarge)
                Spacer(modifier = Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun RecentBillRow(
    bill: Bill,
    currency: String,
    onClick: () -> Unit
) {
    val (bg, fg) = when (bill.billStatus) {
        BillStatus.PAID -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        BillStatus.PENDING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        BillStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = bill.customerName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = "${bill.invoiceNumber} • ${formatShortDate(bill.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = formatCurrency(bill.total, currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    )
                )
                Spacer(modifier = Modifier.height(4.dp))
                StatusBadge(
                    text = bill.billStatus.label.uppercase(),
                    containerColor = bg,
                    contentColor = fg
                )
            }
        }
    }
}
