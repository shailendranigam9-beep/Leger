package com.example.ui.screens

import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.computePurchaseReturnTotals
import com.example.data.normalizeKhataKey
import com.example.data.roundMoneyAmount
import com.example.util.formatCurrency
import com.example.util.formatShortDate
import kotlin.math.max

/**
 * A single low-stock inventory line suggested for a drafted Purchase Order.
 */
data class PoDraftLine(
    val itemId: String,
    val name: String,
    val unit: String,
    val currentStock: Long,
    val lowStockThreshold: Long,
    val suggestedQuantity: Long,
    val unitCost: Double,
    val included: Boolean = true
) {
    val lineTotal: Double get() = roundMoneyAmount(suggestedQuantity * unitCost)

    fun toPurchaseLineItem(): PurchaseLineItem = PurchaseLineItem(
        itemId = itemId,
        name = name,
        quantity = suggestedQuantity,
        unitCost = roundMoneyAmount(unitCost)
    )
}

/**
 * Supplier-grouped PO draft preview produced by the automated low-stock generator.
 */
data class PoDraftGroup(
    val key: String,
    val supplierName: String,
    val supplierPhone: String,
    val isUnassigned: Boolean,
    val lines: List<PoDraftLine>,
    val taxPercent: Double
) {
    val includedLines: List<PoDraftLine> get() = lines.filter { it.included && it.suggestedQuantity > 0L }

    val subtotal: Double
        get() = computePurchaseReturnTotals(
            items = includedLines.map { it.toPurchaseLineItem() },
            taxPercent = taxPercent
        ).subtotal

    val taxAmount: Double
        get() = computePurchaseReturnTotals(
            items = includedLines.map { it.toPurchaseLineItem() },
            taxPercent = taxPercent
        ).taxAmount

    val total: Double
        get() = computePurchaseReturnTotals(
            items = includedLines.map { it.toPurchaseLineItem() },
            taxPercent = taxPercent
        ).total

    val isReadyToCreate: Boolean
        get() = includedLines.isNotEmpty() && supplierName.trim().isNotEmpty()
}

data class AutoPoGenerationResult(
    val groups: List<PoDraftGroup>,
    val totalLowStockCount: Int,
    val skippedOnOrderCount: Int
) {
    val draftableItemCount: Int get() = groups.sumOf { it.lines.size }
}

private const val UNASSIGNED_SUPPLIER_KEY = "__unassigned__"

/**
 * Computes the suggested reorder quantity to restore stock to 2× the low-stock threshold.
 * Always suggests at least 1 unit.
 */
fun computeSuggestedReorderQty(currentStock: Long, lowStockThreshold: Long): Long {
    val target = max(1L, lowStockThreshold) * 2L
    return max(1L, target - currentStock.coerceAtLeast(0L))
}

/**
 * Returns the next sequential PO reference number (e.g., PO-1001, PO-1002).
 */
fun nextPoNumber(existingOrders: List<PurchaseOrder>, offset: Int = 0): String {
    val maxExisting = existingOrders.mapNotNull { order ->
        val raw = order.poNumber.trim()
        val match = Regex("^PO-(\\d+)$", RegexOption.IGNORE_CASE).find(raw)
        match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }.maxOrNull() ?: 1000
    return "PO-${maxExisting + 1 + offset}"
}

/**
 * Returns the set of inventory item IDs currently sitting on any active (DRAFT or SENT) PO.
 */
fun activeOrderedItemIds(existingOrders: List<PurchaseOrder>): Set<String> =
    existingOrders
        .filter { it.orderStatus != PurchaseOrderStatus.RECEIVED }
        .flatMap { it.items }
        .mapNotNull { line -> line.itemId.takeIf { it.isNotBlank() } }
        .toSet()

/**
 * Counts how many low-stock items still need to be drafted into a PO (excluding items already
 * on an active DRAFT or SENT Purchase Order).
 */
fun countLowStockItemsNeedingPo(
    inventory: List<InventoryItem>,
    existingOrders: List<PurchaseOrder>
): Int {
    val alreadyOnOrder = activeOrderedItemIds(existingOrders)
    return inventory.count { item ->
        item.quantity <= item.lowStockThreshold &&
            (item.id.isBlank() || item.id !in alreadyOnOrder)
    }
}

/**
 * Generates supplier-grouped draft POs from inventory items at or below their low-stock threshold.
 *
 * Rules:
 * - Excludes items whose ID is already present on an active `DRAFT` or `SENT` PO.
 * - Matches newest `Purchase` supplier by linked `itemId` first, then case-insensitive item name.
 * - Collects unmatched items into a single editable Unassigned group placed at the end.
 * - Calculates suggested reorder quantity as `max(1, (2 × threshold) − currentStock)`.
 */
fun generateAutoPoDrafts(
    inventory: List<InventoryItem>,
    purchases: List<Purchase>,
    existingOrders: List<PurchaseOrder>,
    defaultTaxPercent: Double
): AutoPoGenerationResult {
    val safeTax = defaultTaxPercent.coerceIn(0.0, 100.0)
    val lowStockItems = inventory
        .filter { it.quantity <= it.lowStockThreshold }
        .sortedWith(compareBy<InventoryItem> { it.quantity }.thenBy { it.name.lowercase() })

    val alreadyOnOrder = activeOrderedItemIds(existingOrders)
    val candidates = mutableListOf<InventoryItem>()
    var skippedCount = 0
    lowStockItems.forEach { item ->
        if (item.id.isNotBlank() && item.id in alreadyOnOrder) {
            skippedCount++
        } else {
            candidates.add(item)
        }
    }

    if (candidates.isEmpty()) {
        return AutoPoGenerationResult(
            groups = emptyList(),
            totalLowStockCount = lowStockItems.size,
            skippedOnOrderCount = skippedCount
        )
    }

    // Sort purchases newest-first so first match gives the most recent supplier
    val sortedPurchases = purchases.sortedByDescending {
        val ts = it.createdAt
        if (ts != null) ts.seconds * 1000L + ts.nanoseconds / 1_000_000L else 0L
    }

    val lastSupplierByItemId = mutableMapOf<String, Pair<String, String>>()
    val lastSupplierByName = mutableMapOf<String, Pair<String, String>>()
    sortedPurchases.forEach { purchase ->
        val sName = purchase.supplierName.trim()
        if (sName.isEmpty()) return@forEach
        val sPhone = purchase.supplierPhone.trim()
        purchase.items.forEach { line ->
            if (line.itemId.isNotBlank() && !lastSupplierByItemId.containsKey(line.itemId)) {
                lastSupplierByItemId[line.itemId] = sName to sPhone
            }
            val normName = line.name.trim().lowercase()
            if (normName.isNotEmpty() && !lastSupplierByName.containsKey(normName)) {
                lastSupplierByName[normName] = sName to sPhone
            }
        }
    }

    data class GroupAccumulator(
        val key: String,
        val supplierName: String,
        val supplierPhone: String,
        val isUnassigned: Boolean,
        val lines: MutableList<PoDraftLine> = mutableListOf()
    )

    val accumulators = linkedMapOf<String, GroupAccumulator>()

    candidates.forEach { item ->
        val matched = (if (item.id.isNotBlank()) lastSupplierByItemId[item.id] else null)
            ?: lastSupplierByName[item.name.trim().lowercase()]

        val line = PoDraftLine(
            itemId = item.id,
            name = item.name.trim().ifEmpty { "Item" },
            unit = item.unit.trim().ifEmpty { "pcs" },
            currentStock = item.quantity.coerceAtLeast(0L),
            lowStockThreshold = item.lowStockThreshold.coerceAtLeast(0L),
            suggestedQuantity = computeSuggestedReorderQty(item.quantity, item.lowStockThreshold),
            unitCost = roundMoneyAmount(item.costPrice.coerceAtLeast(0.0)),
            included = true
        )

        if (matched != null) {
            val (name, phone) = matched
            val key = normalizeKhataKey(name, phone)
            val acc = accumulators.getOrPut(key) {
                GroupAccumulator(
                    key = key,
                    supplierName = name,
                    supplierPhone = phone,
                    isUnassigned = false
                )
            }
            acc.lines.add(line)
        } else {
            val acc = accumulators.getOrPut(UNASSIGNED_SUPPLIER_KEY) {
                GroupAccumulator(
                    key = UNASSIGNED_SUPPLIER_KEY,
                    supplierName = "",
                    supplierPhone = "",
                    isUnassigned = true
                )
            }
            acc.lines.add(line)
        }
    }

    val groups = accumulators.values
        .map { acc ->
            PoDraftGroup(
                key = acc.key,
                supplierName = acc.supplierName,
                supplierPhone = acc.supplierPhone,
                isUnassigned = acc.isUnassigned,
                lines = acc.lines.toList(),
                taxPercent = safeTax
            )
        }
        .sortedWith(
            compareBy<PoDraftGroup> { it.isUnassigned }
                .thenBy { it.supplierName.lowercase() }
        )

    return AutoPoGenerationResult(
        groups = groups,
        totalLowStockCount = lowStockItems.size,
        skippedOnOrderCount = skippedCount
    )
}

/**
 * Formats a Purchase Order into clean plain text suitable for sharing over WhatsApp or email.
 */
fun formatPurchaseOrderShareText(
    order: PurchaseOrder,
    settings: BusinessSettings
): String = buildString {
    val currency = settings.currencySymbol
    val bizName = settings.businessName.ifBlank { "Our Store" }
    val poRef = order.poNumber.ifBlank { "Purchase Order" }

    appendLine("PURCHASE ORDER — $poRef")
    appendLine("From: $bizName")
    appendLine("To: ${order.supplierName}")
    if (order.supplierPhone.isNotBlank()) {
        appendLine("Phone: ${order.supplierPhone}")
    }
    order.createdAt?.let {
        appendLine("Date: ${formatShortDate(it)}")
    }
    appendLine("Status: ${order.orderStatus.label.uppercase()}")
    appendLine()
    appendLine("Items Requested:")
    order.items.forEachIndexed { idx, item ->
        val estTotal = roundMoneyAmount(item.quantity * item.unitCost)
        appendLine("${idx + 1}. ${item.name} — Qty: ${item.quantity} @ ${formatCurrency(item.unitCost, currency)} (${formatCurrency(estTotal, currency)})")
    }
    appendLine()
    appendLine("Subtotal: ${formatCurrency(order.subtotal, currency)}")
    if (order.taxPercent > 0.0 || order.taxAmount > 0.0) {
        appendLine("Tax (${order.taxPercent}%): ${formatCurrency(order.taxAmount, currency)}")
    }
    appendLine("Estimated Total: ${formatCurrency(order.total, currency)}")
    if (order.notes.isNotBlank()) {
        appendLine()
        appendLine("Notes: ${order.notes}")
    }
    appendLine()
    append("Please confirm availability and delivery timeline.")
}
