package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.Purchase
import com.example.data.PurchaseReturn
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatShortDate
import com.google.firebase.Timestamp

@Composable
fun SuppliersLedgerContent(
    suppliers: List<SupplierLedgerSummary>,
    currency: String,
    onSelectSupplier: (SupplierLedgerSummary) -> Unit,
    onAddPurchase: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var activeFilter by remember { mutableStateOf(SupplierLedgerFilter.ALL) }
    var activeSort by remember { mutableStateOf(SupplierLedgerSort.HIGHEST_BALANCE) }

    val aggregateNetPayable by remember(suppliers) {
        derivedStateOf { suppliers.filter { it.balanceStatus == SupplierBalanceStatus.PAYABLE }.sumOf { it.netBalance } }
    }
    val aggregateCreditOwed by remember(suppliers) {
        derivedStateOf { suppliers.filter { it.balanceStatus == SupplierBalanceStatus.CREDIT }.sumOf { -it.netBalance } }
    }
    val openSupplierCount by remember(suppliers) {
        derivedStateOf { suppliers.count { it.isOpenBalance } }
    }

    val filteredSuppliers by remember(suppliers, searchQuery, activeFilter, activeSort) {
        derivedStateOf {
            filterAndSortSupplierLedgers(
                suppliers = suppliers,
                query = searchQuery,
                filter = activeFilter,
                sort = activeSort
            )
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "supplier_hero") {
            SuppliersHeroCard(
                netPayable = aggregateNetPayable,
                creditOwed = aggregateCreditOwed,
                totalSuppliers = suppliers.size,
                openSupplierCount = openSupplierCount,
                currency = currency
            )
        }

        item(key = "supplier_search") {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text(stringResource(R.string.supplier_search_placeholder)) },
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
                    .testTag("supplier_search_input")
            )
        }

        item(key = "supplier_filters") {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    SupplierLedgerFilter.entries.forEach { filter ->
                        val count = when (filter) {
                            SupplierLedgerFilter.ALL -> suppliers.size
                            SupplierLedgerFilter.PAYABLE -> suppliers.count { it.balanceStatus == SupplierBalanceStatus.PAYABLE }
                            SupplierLedgerFilter.CREDIT -> suppliers.count { it.balanceStatus == SupplierBalanceStatus.CREDIT }
                            SupplierLedgerFilter.SETTLED -> suppliers.count { it.balanceStatus == SupplierBalanceStatus.SETTLED }
                        }
                        FilterChip(
                            selected = activeFilter == filter,
                            onClick = { activeFilter = filter },
                            label = { Text("${filter.label} ($count)") },
                            modifier = Modifier.testTag("supplier_filter_${filter.name.lowercase()}")
                        )
                    }
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Sort",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(end = 2.dp)
                    )
                    SupplierLedgerSort.entries.forEach { sort ->
                        FilterChip(
                            selected = activeSort == sort,
                            onClick = { activeSort = sort },
                            label = { Text(sort.label) },
                            modifier = Modifier.testTag("supplier_sort_${sort.name.lowercase()}")
                        )
                    }
                }
            }
        }

        if (suppliers.isEmpty()) {
            item(key = "supplier_empty") {
                EmptyStateCard(
                    title = stringResource(R.string.supplier_empty_title),
                    description = stringResource(R.string.supplier_empty_desc),
                    actionLabel = stringResource(R.string.supplier_new_purchase),
                    onAction = onAddPurchase
                )
            }
        } else if (filteredSuppliers.isEmpty()) {
            item(key = "supplier_no_match") {
                EmptyStateCard(
                    title = stringResource(R.string.supplier_no_matches),
                    description = stringResource(R.string.supplier_no_matches_desc),
                    actionLabel = "Reset filters",
                    onAction = {
                        searchQuery = ""
                        activeFilter = SupplierLedgerFilter.ALL
                    }
                )
            }
        } else {
            items(filteredSuppliers, key = { it.key }) { supplier ->
                SupplierSummaryCard(
                    supplier = supplier,
                    currency = currency,
                    onClick = { onSelectSupplier(supplier) }
                )
            }
        }
    }
}

@Composable
private fun SuppliersHeroCard(
    netPayable: Double,
    creditOwed: Double,
    totalSuppliers: Int,
    openSupplierCount: Int,
    currency: String
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Storefront,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.supplier_net_payable),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Text(
                    text = formatCurrency(netPayable, currency),
                    style = MaterialTheme.typography.headlineMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (netPayable > 0.005) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "$totalSuppliers supplier${if (totalSuppliers == 1) "" else "s"} • $openSupplierCount open",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
            }

            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.supplier_credit_owed),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                )
                Text(
                    text = formatCurrency(creditOwed, currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (creditOwed > 0.005) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer
                )
            }
        }
    }
}

@Composable
private fun SupplierSummaryCard(
    supplier: SupplierLedgerSummary,
    currency: String,
    onClick: () -> Unit
) {
    val (badgeBg, badgeFg) = supplierStatusColors(supplier.balanceStatus)
    val netDisplay = when (supplier.balanceStatus) {
        SupplierBalanceStatus.PAYABLE -> formatCurrency(supplier.netBalance, currency)
        SupplierBalanceStatus.CREDIT -> "-${formatCurrency(-supplier.netBalance, currency)}"
        SupplierBalanceStatus.SETTLED -> formatCurrency(0.0, currency)
    }
    val netColor = when (supplier.balanceStatus) {
        SupplierBalanceStatus.PAYABLE -> MaterialTheme.colorScheme.error
        SupplierBalanceStatus.CREDIT -> MaterialTheme.colorScheme.onTertiaryContainer
        SupplierBalanceStatus.SETTLED -> MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("supplier_summary_card")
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
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = supplier.displayName,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = supplier.balanceStatus.label.uppercase(),
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    val meta = buildString {
                        if (supplier.phone.isNotBlank()) append("${supplier.phone} • ")
                        append("${supplier.purchaseCount} bill${if (supplier.purchaseCount == 1) "" else "s"}")
                        if (supplier.returnCount > 0) {
                            append(" • ${supplier.returnCount} return${if (supplier.returnCount == 1) "" else "s"}")
                        }
                        supplier.lastActivityAt?.let { append(" • ${formatShortDate(it)}") }
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.65f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MetricCell(
                    label = "Purchased",
                    value = formatCurrency(supplier.totalPurchased, currency),
                    modifier = Modifier.weight(1f)
                )
                MetricCell(
                    label = "Returns",
                    value = formatCurrency(supplier.totalReturns, currency),
                    valueColor = if (supplier.totalReturns > 0.005) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.CenterHorizontally
                )
                MetricCell(
                    label = when (supplier.balanceStatus) {
                        SupplierBalanceStatus.CREDIT -> "Net credit"
                        SupplierBalanceStatus.PAYABLE -> "Net due"
                        SupplierBalanceStatus.SETTLED -> "Net balance"
                    },
                    value = netDisplay,
                    valueColor = netColor,
                    emphasize = true,
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End
                )
            }
        }
    }
}

@Composable
private fun MetricCell(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface,
    emphasize: Boolean = false,
    horizontalAlignment: Alignment.Horizontal = Alignment.Start
) {
    Column(modifier = modifier, horizontalAlignment = horizontalAlignment) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = (if (emphasize) MaterialTheme.typography.labelLarge else MaterialTheme.typography.bodyMedium).copy(
                fontFamily = MonoFontFamily,
                fontWeight = if (emphasize) FontWeight.Bold else FontWeight.SemiBold
            ),
            color = valueColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private sealed interface SupplierTimelineEntry {
    val key: String
    val sortTime: Timestamp

    data class Bill(val purchase: Purchase) : SupplierTimelineEntry {
        override val key: String get() = "sp_${purchase.id}"
        override val sortTime: Timestamp get() = purchase.createdAt ?: Timestamp(0, 0)
    }

    data class Return(val purchaseReturn: PurchaseReturn) : SupplierTimelineEntry {
        override val key: String get() = "sr_${purchaseReturn.id}"
        override val sortTime: Timestamp get() = purchaseReturn.createdAt ?: Timestamp(0, 0)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierDetailSheet(
    supplier: SupplierLedgerSummary,
    settings: BusinessSettings,
    onDismiss: () -> Unit,
    onNewPurchaseForSupplier: () -> Unit,
    onNewReturnForSupplier: () -> Unit,
    onOpenPurchase: (Purchase) -> Unit,
    onOpenReturn: (PurchaseReturn) -> Unit
) {
    val context = LocalContext.current
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val (badgeBg, badgeFg) = supplierStatusColors(supplier.balanceStatus)
    var showExportSheet by remember { mutableStateOf(false) }

    val timeline = remember(supplier.purchases, supplier.returns) {
        (supplier.purchases.map { SupplierTimelineEntry.Bill(it) } +
            supplier.returns.map { SupplierTimelineEntry.Return(it) })
            .sortedByDescending { it.sortTime }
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
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = supplier.displayName,
                            style = MaterialTheme.typography.headlineMedium,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        StatusBadge(
                            text = supplier.balanceStatus.label.uppercase(),
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    if (supplier.phone.isNotBlank()) {
                        Text(
                            text = supplier.phone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }

                Row {
                    if (supplier.phone.isNotBlank()) {
                        IconButton(
                            onClick = {
                                val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${supplier.phone}"))
                                try {
                                    context.startActivity(dialIntent)
                                } catch (_: ActivityNotFoundException) {
                                    // Ignore gracefully on devices without a dialer
                                }
                            },
                            modifier = Modifier.testTag("supplier_call_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Call,
                                contentDescription = stringResource(R.string.cd_call_supplier),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    IconButton(
                        onClick = { showExportSheet = true },
                        modifier = Modifier.testTag("supplier_share_statement_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_supplier_statement)
                        )
                    }
                }
            }

            // Breakdown card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    SummaryRow(
                        "Total purchased (${supplier.purchaseCount})",
                        formatCurrency(supplier.totalPurchased, currency)
                    )
                    SummaryRow(
                        "Total paid",
                        formatCurrency(supplier.totalPaid, currency),
                        valueColor = MaterialTheme.colorScheme.primary
                    )
                    SummaryRow(
                        "Open unpaid bills",
                        formatCurrency(supplier.openPayable, currency),
                        valueColor = if (supplier.openPayable > 0.005) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.onSurface
                    )
                    SummaryRow(
                        "Total returns (${supplier.returnCount})",
                        formatCurrency(supplier.totalReturns, currency)
                    )
                    SummaryRow(
                        "Pending debit notes",
                        formatCurrency(supplier.pendingCredit, currency),
                        valueColor = if (supplier.pendingCredit > 0.005) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    val (netLabel, netVal, netColor) = when (supplier.balanceStatus) {
                        SupplierBalanceStatus.PAYABLE -> Triple(
                            "Net outstanding (Payable)",
                            formatCurrency(supplier.netBalance, currency),
                            MaterialTheme.colorScheme.error
                        )
                        SupplierBalanceStatus.CREDIT -> Triple(
                            "Net credit owed to you",
                            formatCurrency(-supplier.netBalance, currency),
                            MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        SupplierBalanceStatus.SETTLED -> Triple(
                            "Net balance (Settled)",
                            formatCurrency(0.0, currency),
                            MaterialTheme.colorScheme.primary
                        )
                    }
                    SummaryRow(
                        label = netLabel,
                        value = netVal,
                        emphasize = true,
                        valueColor = netColor
                    )
                }
            }

            // Quick Actions
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onNewPurchaseForSupplier,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("supplier_new_purchase_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalShipping,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.supplier_new_purchase), maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onNewReturnForSupplier,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("supplier_new_return_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.supplier_new_return), maxLines = 1)
                }
            }

            Text(
                text = "Transaction timeline (${timeline.size})",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp)
            )

            timeline.forEach { entry ->
                when (entry) {
                    is SupplierTimelineEntry.Bill -> SupplierTimelineRow(
                        title = if (entry.purchase.invoiceNumber.isNotBlank()) "Bill #${entry.purchase.invoiceNumber}"
                        else "Purchase bill",
                        subtitle = "${formatShortDate(entry.purchase.createdAt)} • ${entry.purchase.status.label}",
                        amountText = formatCurrency(entry.purchase.total, currency),
                        subAmountText = if (entry.purchase.isOpenPayable) "Due ${formatCurrency(entry.purchase.balanceDue, currency)}" else null,
                        isReturn = false,
                        onClick = { onOpenPurchase(entry.purchase) }
                    )
                    is SupplierTimelineEntry.Return -> SupplierTimelineRow(
                        title = if (entry.purchaseReturn.returnNumber.isNotBlank()) "Debit Note ${entry.purchaseReturn.returnNumber}"
                        else "Purchase return",
                        subtitle = "${formatShortDate(entry.purchaseReturn.createdAt)} • ${entry.purchaseReturn.returnReason.label} • ${entry.purchaseReturn.status.label}",
                        amountText = "-${formatCurrency(entry.purchaseReturn.total, currency)}",
                        subAmountText = null,
                        isReturn = true,
                        onClick = { onOpenReturn(entry.purchaseReturn) }
                    )
                }
            }
        }
    }

    if (showExportSheet) {
        SupplierExportSheet(
            supplier = supplier,
            settings = settings,
            onDismiss = { showExportSheet = false }
        )
    }
}

@Composable
private fun SupplierTimelineRow(
    title: String,
    subtitle: String,
    amountText: String,
    subAmountText: String?,
    isReturn: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (isReturn) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.4f)
            else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = if (isReturn) Icons.AutoMirrored.Rounded.AssignmentReturn
                    else Icons.Rounded.LocalShipping,
                    contentDescription = null,
                    tint = if (isReturn) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = amountText,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (isReturn) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onSurface
                )
                if (subAmountText != null) {
                    Text(
                        text = subAmountText,
                        style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun supplierStatusColors(status: SupplierBalanceStatus) = when (status) {
    SupplierBalanceStatus.PAYABLE ->
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    SupplierBalanceStatus.CREDIT ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    SupplierBalanceStatus.SETTLED ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
}
