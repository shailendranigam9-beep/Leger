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
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.platform.LocalContext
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
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.PurchasePaymentStatus
import com.example.data.UiState
import com.example.data.computePurchaseTotals
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import com.example.util.formatShortDate

private enum class PoFeedFilter {
    ALL,
    DRAFT,
    SENT,
    RECEIVED
}

@Composable
fun PurchaseOrdersContent(
    purchaseOrdersState: UiState<List<PurchaseOrder>>,
    inventory: List<InventoryItem>,
    settings: BusinessSettings,
    onOpenGenerator: () -> Unit,
    onSelectOrder: (PurchaseOrder) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val orders = (purchaseOrdersState as? UiState.Success)?.data ?: emptyList()
    var activeFilter by remember { mutableStateOf(PoFeedFilter.ALL) }

    val draftCount by remember(orders) {
        derivedStateOf { orders.count { it.orderStatus == PurchaseOrderStatus.DRAFT } }
    }
    val sentCount by remember(orders) {
        derivedStateOf { orders.count { it.orderStatus == PurchaseOrderStatus.SENT } }
    }
    val openValue by remember(orders) {
        derivedStateOf { orders.filter { it.isActiveOrder }.sumOf { it.total } }
    }
    val neededLowStockCount by remember(inventory, orders) {
        derivedStateOf { countLowStockItemsNeedingPo(inventory, orders) }
    }

    val filteredOrders by remember(orders, activeFilter) {
        derivedStateOf {
            orders.filter { po ->
                when (activeFilter) {
                    PoFeedFilter.ALL -> true
                    PoFeedFilter.DRAFT -> po.orderStatus == PurchaseOrderStatus.DRAFT
                    PoFeedFilter.SENT -> po.orderStatus == PurchaseOrderStatus.SENT
                    PoFeedFilter.RECEIVED -> po.orderStatus == PurchaseOrderStatus.RECEIVED
                }
            }
        }
    }

    when (purchaseOrdersState) {
        is UiState.Loading -> {
            Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
        }
        is UiState.Error -> {
            Box(modifier = modifier.padding(16.dp)) {
                ErrorBanner(message = purchaseOrdersState.message)
            }
        }
        is UiState.Success -> {
            LazyColumn(
                modifier = modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item(key = "po_hero") {
                    PurchaseOrdersHeroCard(
                        draftCount = draftCount,
                        sentCount = sentCount,
                        openValue = openValue,
                        neededLowStockCount = neededLowStockCount,
                        currency = currency,
                        onAutoDraftClick = onOpenGenerator
                    )
                }

                item(key = "po_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = activeFilter == PoFeedFilter.ALL,
                            onClick = { activeFilter = PoFeedFilter.ALL },
                            label = { Text("All (${orders.size})") },
                            modifier = Modifier.testTag("po_filter_all")
                        )
                        FilterChip(
                            selected = activeFilter == PoFeedFilter.DRAFT,
                            onClick = {
                                activeFilter = if (activeFilter == PoFeedFilter.DRAFT) PoFeedFilter.ALL
                                else PoFeedFilter.DRAFT
                            },
                            label = { Text("Draft ($draftCount)") },
                            modifier = Modifier.testTag("po_filter_draft")
                        )
                        FilterChip(
                            selected = activeFilter == PoFeedFilter.SENT,
                            onClick = {
                                activeFilter = if (activeFilter == PoFeedFilter.SENT) PoFeedFilter.ALL
                                else PoFeedFilter.SENT
                            },
                            label = { Text("Sent ($sentCount)") },
                            modifier = Modifier.testTag("po_filter_sent")
                        )
                        FilterChip(
                            selected = activeFilter == PoFeedFilter.RECEIVED,
                            onClick = {
                                activeFilter = if (activeFilter == PoFeedFilter.RECEIVED) PoFeedFilter.ALL
                                else PoFeedFilter.RECEIVED
                            },
                            label = {
                                Text("Received (${orders.count { it.orderStatus == PurchaseOrderStatus.RECEIVED }})")
                            },
                            modifier = Modifier.testTag("po_filter_received")
                        )
                    }
                }

                if (orders.isEmpty()) {
                    item(key = "po_empty") {
                        EmptyStateCard(
                            title = stringResource(R.string.po_empty_title),
                            description = stringResource(R.string.po_empty_desc),
                            actionLabel = if (neededLowStockCount > 0) {
                                "${stringResource(R.string.po_auto_draft_cta)} ($neededLowStockCount)"
                            } else {
                                stringResource(R.string.po_auto_draft_cta)
                            },
                            onAction = onOpenGenerator
                        )
                    }
                } else if (filteredOrders.isEmpty()) {
                    item(key = "po_filter_empty") {
                        EmptyStateCard(
                            title = "No ${activeFilter.name.lowercase()} orders",
                            description = "Switch filters to view other Purchase Orders.",
                            actionLabel = "Show all",
                            onAction = { activeFilter = PoFeedFilter.ALL }
                        )
                    }
                } else {
                    items(filteredOrders, key = { it.id }) { order ->
                        PurchaseOrderCard(
                            order = order,
                            currency = currency,
                            onClick = { onSelectOrder(order) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PurchaseOrdersHeroCard(
    draftCount: Int,
    sentCount: Int,
    openValue: Double,
    neededLowStockCount: Int,
    currency: String,
    onAutoDraftClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.72f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.po_open_value),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                    )
                    Text(
                        text = formatCurrency(openValue, currency),
                        style = MaterialTheme.typography.headlineMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PoCountPill(label = "Draft", count = draftCount)
                    PoCountPill(label = "Sent", count = sentCount)
                }
            }

            Button(
                onClick = onAutoDraftClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("po_auto_draft_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.AutoAwesome,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                val ctaLabel = if (neededLowStockCount > 0) {
                    "${stringResource(R.string.po_auto_draft_cta)} ($neededLowStockCount low)"
                } else {
                    stringResource(R.string.po_auto_draft_cta)
                }
                Text(
                    text = ctaLabel,
                    style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold)
                )
            }
        }
    }
}

@Composable
private fun PoCountPill(label: String, count: Int) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = count.toString(),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun PurchaseOrderCard(
    order: PurchaseOrder,
    currency: String,
    onClick: () -> Unit
) {
    val (badgeBg, badgeFg) = when (order.orderStatus) {
        PurchaseOrderStatus.DRAFT -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PurchaseOrderStatus.SENT -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        PurchaseOrderStatus.RECEIVED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f)),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .testTag("po_card_${order.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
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
                    Text(
                        text = order.poNumber.ifBlank { "PO Draft" },
                        style = MaterialTheme.typography.labelMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusBadge(
                        text = order.orderStatus.label.uppercase(),
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                }
                Text(
                    text = formatCurrency(order.total, currency),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = order.supplierName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        append(if (order.items.size == 1) "1 item" else "${order.items.size} items")
                        order.createdAt?.let {
                            append(" • ")
                            append(formatShortDate(it))
                        }
                        if (order.supplierPhone.isNotBlank()) {
                            append(" • ")
                            append(order.supplierPhone)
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
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AutoPoGeneratorSheet(
    inventory: List<InventoryItem>,
    purchases: List<Purchase>,
    existingOrders: List<PurchaseOrder>,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onCreateDrafts: (List<NewPurchaseOrderInput>) -> Unit
) {
    val currency = settings.currencySymbol
    val generated = remember(inventory, purchases, existingOrders, settings.defaultTaxRate) {
        generateAutoPoDrafts(
            inventory = inventory,
            purchases = purchases,
            existingOrders = existingOrders,
            defaultTaxPercent = settings.defaultTaxRate
        )
    }

    var groups by remember(generated) { mutableStateOf(generated.groups) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val readyGroups by remember(groups) {
        derivedStateOf { groups.filter { it.isReadyToCreate } }
    }
    val hasUnassignedMissingSupplier by remember(groups) {
        derivedStateOf {
            groups.any { it.isUnassigned && it.includedLines.isNotEmpty() && it.supplierName.trim().isEmpty() }
        }
    }
    val grandTotal by remember(readyGroups) {
        derivedStateOf { readyGroups.sumOf { it.total } }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isBusy) onDismiss() },
        sheetState = sheetState,
        modifier = Modifier.testTag("auto_po_generator_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp)
                .padding(bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.po_generator_title),
                    style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Grouped by last supplier • Qty restores stock to 2× min threshold",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (generated.skippedOnOrderCount > 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = if (generated.skippedOnOrderCount == 1) {
                                "1 low-stock item already on an active Draft/Sent PO was skipped."
                            } else {
                                "${generated.skippedOnOrderCount} low-stock items already on active Draft/Sent POs were skipped."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }

            if (groups.isEmpty()) {
                EmptyStateCard(
                    title = if (generated.skippedOnOrderCount > 0) {
                        stringResource(R.string.po_generator_all_ordered_title)
                    } else {
                        stringResource(R.string.po_generator_empty_title)
                    },
                    description = if (generated.skippedOnOrderCount > 0) {
                        stringResource(R.string.po_generator_all_ordered_desc)
                    } else {
                        stringResource(R.string.po_generator_empty_desc)
                    },
                    actionLabel = "Close",
                    onAction = onDismiss
                )
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    groups.forEach { group ->
                        PoDraftGroupCard(
                            group = group,
                            currency = currency,
                            onSupplierNameChange = { name ->
                                groups = groups.map {
                                    if (it.key == group.key) it.copy(supplierName = name) else it
                                }
                            },
                            onSupplierPhoneChange = { phone ->
                                groups = groups.map {
                                    if (it.key == group.key) it.copy(supplierPhone = phone) else it
                                }
                            },
                            onToggleAll = { checked ->
                                groups = groups.map { g ->
                                    if (g.key == group.key) {
                                        g.copy(lines = g.lines.map { it.copy(included = checked) })
                                    } else g
                                }
                            },
                            onToggleLine = { itemId, checked ->
                                groups = groups.map { g ->
                                    if (g.key == group.key) {
                                        g.copy(
                                            lines = g.lines.map { line ->
                                                if (line.itemId == itemId) line.copy(included = checked) else line
                                            }
                                        )
                                    } else g
                                }
                            },
                            onAdjustLineQty = { itemId, delta ->
                                groups = groups.map { g ->
                                    if (g.key == group.key) {
                                        g.copy(
                                            lines = g.lines.map { line ->
                                                if (line.itemId == itemId) {
                                                    val next = (line.suggestedQuantity + delta).coerceIn(1L, 1_000_000L)
                                                    line.copy(suggestedQuantity = next, included = true)
                                                } else line
                                            }
                                        )
                                    } else g
                                }
                            }
                        )
                    }
                }

                if (hasUnassignedMissingSupplier) {
                    Text(
                        text = "Enter a supplier name for the checked Unassigned items to include them.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (readyGroups.size == 1) "1 draft PO ready" else "${readyGroups.size} draft POs ready",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = formatCurrency(grandTotal, currency),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }

                    Button(
                        onClick = {
                            val inputs = readyGroups.mapIndexed { idx, group ->
                                NewPurchaseOrderInput(
                                    poNumber = nextPoNumber(existingOrders, offset = idx),
                                    supplierName = group.supplierName.trim(),
                                    supplierPhone = group.supplierPhone.trim(),
                                    items = group.includedLines.map { it.toPurchaseLineItem() },
                                    taxPercent = group.taxPercent,
                                    notes = "Auto-drafted from low stock"
                                )
                            }
                            onCreateDrafts(inputs)
                        },
                        enabled = !isBusy && readyGroups.isNotEmpty(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("auto_po_create_button")
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                        }
                        val label = when (readyGroups.size) {
                            0 -> "Create Draft POs"
                            1 -> "Create 1 Draft PO"
                            else -> "Create ${readyGroups.size} Draft POs"
                        }
                        Text(label, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun PoDraftGroupCard(
    group: PoDraftGroup,
    currency: String,
    onSupplierNameChange: (String) -> Unit,
    onSupplierPhoneChange: (String) -> Unit,
    onToggleAll: (Boolean) -> Unit,
    onToggleLine: (String, Boolean) -> Unit,
    onAdjustLineQty: (String, Long) -> Unit
) {
    val allChecked = group.lines.isNotEmpty() && group.lines.all { it.included }
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (group.isUnassigned) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.6f)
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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Checkbox(
                    checked = allChecked,
                    onCheckedChange = onToggleAll,
                    modifier = Modifier.testTag("po_group_check_${group.key}")
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (group.isUnassigned) {
                            stringResource(R.string.po_assign_supplier)
                        } else {
                            group.supplierName
                        },
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (group.isUnassigned) {
                            MaterialTheme.colorScheme.tertiary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = buildString {
                            append(if (group.includedLines.size == 1) "1 item" else "${group.includedLines.size} items")
                            if (!group.isUnassigned && group.supplierPhone.isNotBlank()) {
                                append(" • ${group.supplierPhone}")
                            }
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    text = formatCurrency(group.total, currency),
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.primary
                )
            }

            if (group.isUnassigned) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = group.supplierName,
                        onValueChange = { if (it.length <= 100) onSupplierNameChange(it) },
                        label = { Text("Supplier name *") },
                        singleLine = true,
                        modifier = Modifier
                            .weight(1.3f)
                            .testTag("po_unassigned_supplier_name")
                    )
                    OutlinedTextField(
                        value = group.supplierPhone,
                        onValueChange = { if (it.length <= 30) onSupplierPhoneChange(it) },
                        label = { Text("Phone") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("po_unassigned_supplier_phone")
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))

            group.lines.forEach { line ->
                PoDraftLineRow(
                    line = line,
                    currency = currency,
                    onToggle = { onToggleLine(line.itemId, it) },
                    onDecrease = { onAdjustLineQty(line.itemId, -1L) },
                    onIncrease = { onAdjustLineQty(line.itemId, 1L) }
                )
            }
        }
    }
}

@Composable
private fun PoDraftLineRow(
    line: PoDraftLine,
    currency: String,
    onToggle: (Boolean) -> Unit,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(
            checked = line.included,
            onCheckedChange = onToggle,
            modifier = Modifier.testTag("po_line_check_${line.itemId}")
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = line.name,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "Current ${line.currentStock} / Min ${line.lowStockThreshold} ${line.unit} • ${formatCurrency(line.unitCost, currency)}",
                style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                color = if (line.currentStock <= 0L) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(
                onClick = onDecrease,
                enabled = line.suggestedQuantity > 1L,
                modifier = Modifier.testTag("po_line_dec_${line.itemId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = stringResource(R.string.cd_decrease_qty),
                    modifier = Modifier.size(18.dp)
                )
            }
            Text(
                text = line.suggestedQuantity.toString(),
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            IconButton(
                onClick = onIncrease,
                modifier = Modifier.testTag("po_line_inc_${line.itemId}")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_increase_qty),
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseOrderDetailSheet(
    order: PurchaseOrder,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onUpdateStatus: (PurchaseOrderStatus) -> Unit,
    onSaveNotes: (String) -> Unit,
    onConvertClick: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var notesDraft by remember(order.id, order.notes) { mutableStateOf(order.notes) }

    val (badgeBg, badgeFg) = when (order.orderStatus) {
        PurchaseOrderStatus.DRAFT -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        PurchaseOrderStatus.SENT -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        PurchaseOrderStatus.RECEIVED -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        modifier = Modifier.testTag("po_detail_sheet")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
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
                            text = order.poNumber.ifBlank { "Purchase Order" },
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                        StatusBadge(
                            text = order.orderStatus.label.uppercase(),
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                    }
                    Text(
                        text = order.supplierName,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    val meta = buildString {
                        if (order.supplierPhone.isNotBlank()) append(order.supplierPhone)
                        order.createdAt?.let {
                            if (isNotEmpty()) append(" • ")
                            append(formatDateTime(it))
                        }
                    }
                    if (meta.isNotEmpty()) {
                        Text(
                            text = meta,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                IconButton(
                    onClick = onRequestDelete,
                    modifier = Modifier.testTag("po_detail_delete_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = stringResource(R.string.cd_delete_po),
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            if (order.orderStatus == PurchaseOrderStatus.RECEIVED) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = stringResource(R.string.po_received_notice),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Order items (${order.items.size})",
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    order.items.forEach { item ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${item.quantity} × ${formatCurrency(item.unitCost, currency)}",
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formatCurrency(item.lineTotal, currency),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Subtotal", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatCurrency(order.subtotal, currency), style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                    }
                    if (order.taxPercent > 0.0 || order.taxAmount > 0.0) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Tax (${order.taxPercent}%)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(formatCurrency(order.taxAmount, currency), style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily))
                        }
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("Estimated total", style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold))
                        Text(
                            formatCurrency(order.total, currency),
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            // Primary actions: Share + Mark Sent/Draft
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = {
                        val text = formatPurchaseOrderShareText(order, settings)
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "${order.poNumber.ifBlank { "Purchase Order" }} — ${order.supplierName}")
                            putExtra(Intent.EXTRA_TEXT, text)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Purchase Order"))
                    },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("po_detail_share_button")
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.po_share_cta))
                }

                if (order.orderStatus == PurchaseOrderStatus.DRAFT) {
                    FilledTonalButton(
                        onClick = { onUpdateStatus(PurchaseOrderStatus.SENT) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("po_detail_mark_sent_button")
                    ) {
                        Icon(Icons.Rounded.LocalShipping, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.po_mark_sent))
                    }
                } else if (order.orderStatus == PurchaseOrderStatus.SENT) {
                    FilledTonalButton(
                        onClick = { onUpdateStatus(PurchaseOrderStatus.DRAFT) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("po_detail_reopen_draft_button")
                    ) {
                        Text(stringResource(R.string.po_reopen_draft))
                    }
                }
            }

            if (order.isActiveOrder) {
                Button(
                    onClick = onConvertClick,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("po_detail_convert_button")
                ) {
                    Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        stringResource(R.string.po_convert_cta),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Editable notes (allowed even on RECEIVED POs per terminal lock rule)
            OutlinedTextField(
                value = notesDraft,
                onValueChange = { if (it.length <= 300) notesDraft = it },
                label = { Text("Notes") },
                maxLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("po_detail_notes_input")
            )
            if (notesDraft.trim() != order.notes.trim()) {
                OutlinedButton(
                    onClick = { onSaveNotes(notesDraft) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .align(Alignment.End)
                        .heightIn(min = 48.dp)
                        .testTag("po_detail_save_notes_button")
                ) {
                    Text("Save notes")
                }
            }
        }
    }
}

@Composable
fun ConvertPoToPurchaseDialog(
    order: PurchaseOrder,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        taxPercent: Double,
        notes: String
    ) -> Unit
) {
    var invoiceNumber by remember { mutableStateOf("") }
    var taxInput by remember { mutableStateOf(formatPlainDecimal(order.taxPercent)) }
    var paymentStatus by remember { mutableStateOf(PurchasePaymentStatus.PAID) }
    var paidInput by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf(order.notes) }

    val parsedTax = taxInput.toDoubleOrNull()?.coerceIn(0.0, 100.0) ?: order.taxPercent
    val parsedPaid = paidInput.toDoubleOrNull()?.coerceAtLeast(0.0) ?: 0.0
    val previewTotals = remember(order.items, parsedTax, paymentStatus, parsedPaid) {
        computePurchaseTotals(
            items = order.items,
            taxPercent = parsedTax,
            selectedStatus = paymentStatus,
            partialPaidNow = parsedPaid
        )
    }

    AlertDialog(
        onDismissRequest = { if (!isBusy) onDismiss() },
        title = { Text(stringResource(R.string.po_convert_title)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${order.poNumber.ifBlank { "PO" }} • ${order.supplierName}",
                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.primary
                )

                OutlinedTextField(
                    value = invoiceNumber,
                    onValueChange = { if (it.length <= 40) invoiceNumber = it },
                    label = { Text("Supplier invoice # (optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("convert_po_invoice_input")
                )

                OutlinedTextField(
                    value = taxInput,
                    onValueChange = { taxInput = it },
                    label = { Text("Tax %") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("convert_po_tax_input")
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PurchasePaymentStatus.entries.forEach { status ->
                        FilterChip(
                            selected = paymentStatus == status,
                            onClick = { paymentStatus = status },
                            label = { Text(status.label, maxLines = 1) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("convert_po_status_${status.name.lowercase()}")
                        )
                    }
                }

                if (paymentStatus == PurchasePaymentStatus.PARTIAL) {
                    OutlinedTextField(
                        value = paidInput,
                        onValueChange = { paidInput = it },
                        label = { Text("Amount paid now ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("convert_po_paid_input")
                    )
                }

                OutlinedTextField(
                    value = notes,
                    onValueChange = { if (it.length <= 300) notes = it },
                    label = { Text("Notes (optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Bill total", style = MaterialTheme.typography.labelMedium)
                            Text(
                                formatCurrency(previewTotals.total, currency),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                )
                            )
                        }
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("Balance due", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatCurrency(previewTotals.balanceDue, currency),
                                style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onConfirm(invoiceNumber, paymentStatus, parsedPaid, parsedTax, notes)
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("convert_po_confirm_button")
            ) {
                if (isBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text("Receive & Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}
