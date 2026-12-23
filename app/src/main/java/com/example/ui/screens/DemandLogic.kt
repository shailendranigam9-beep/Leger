package com.example.ui.screens

import com.example.data.Bill
import com.example.data.BillStatus
import com.example.data.DemandStatus
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.roundMoneyAmount
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.max

enum class VelocityTier(val label: String) {
    FAST("Fast"),
    STEADY("Steady"),
    SLOW("Slow"),
    NO_SALES("No Sales")
}

data class DemandMetric(
    val item: InventoryItem,
    val windowDays: Int,
    val unitsSold: Long,
    val dailyRate: Double,
    val daysOfCover: Double?, // null when dailyRate == 0
    val velocityTier: VelocityTier,
    val waitingRequestCount: Int,
    val waitingCustomerQty: Long,
    val onOpenPoQty: Long,
    val suggestedOrderQty: Long,
    val estimatedOrderCost: Double,
    val needsReorderNow: Boolean
) {
    val revenueEstimate: Double get() = roundMoneyAmount(unitsSold * item.unitPrice)
}

data class DemandOverviewSummary(
    val urgentReorderCount: Int,
    val fastMoverCount: Int,
    val waitingRequestCount: Int,
    val readyToNotifyCount: Int
)

/**
 * Pure-JVM calculation of sales velocity, days of stock cover, velocity tier,
 * waiting customer demand, open PO coverage, and suggested reorder quantity.
 *
 * Excludes DRAFT (held/parked) bills so only finalized sales drive demand.
 */
fun buildDemandMetrics(
    inventory: List<InventoryItem>,
    bills: List<Bill>,
    demands: List<ItemDemandRequest>,
    purchaseOrders: List<PurchaseOrder>,
    windowDays: Int = 30,
    targetCoverDays: Int = 14,
    nowMillis: Long = System.currentTimeMillis()
): List<DemandMetric> {
    if (inventory.isEmpty()) return emptyList()
    val safeWindow = max(1, windowDays)
    val cutoffMillis = nowMillis - (safeWindow.toLong() * 86_400_000L)

    // Aggregate units sold from finalized bills inside the selected time window
    val soldById = mutableMapOf<String, Long>()
    val soldByName = mutableMapOf<String, Long>()

    bills.forEach { bill ->
        if (bill.billStatus == BillStatus.DRAFT) return@forEach
        val billMs = (bill.paidAt ?: bill.createdAt)?.toDate()?.time ?: nowMillis
        if (billMs < cutoffMillis) return@forEach
        bill.items.forEach { line ->
            val qty = line.quantity.coerceAtLeast(0L)
            if (qty <= 0L) return@forEach
            if (line.itemId.isNotBlank()) {
                soldById[line.itemId] = (soldById[line.itemId] ?: 0L) + qty
            }
            val nameKey = line.name.trim().lowercase(Locale.ROOT)
            if (nameKey.isNotEmpty()) {
                soldByName[nameKey] = (soldByName[nameKey] ?: 0L) + qty
            }
        }
    }

    // Aggregate open waiting customer demand per item
    val activeDemands = demands.filter {
        it.demandStatus == DemandStatus.WAITING || it.demandStatus == DemandStatus.ORDERED
    }
    val demandQtyById = mutableMapOf<String, Long>()
    val demandCountById = mutableMapOf<String, Int>()
    val demandQtyByName = mutableMapOf<String, Long>()
    val demandCountByName = mutableMapOf<String, Int>()

    activeDemands.forEach { req ->
        val qty = req.requestedQty.coerceAtLeast(1L)
        if (req.itemId.isNotBlank()) {
            demandQtyById[req.itemId] = (demandQtyById[req.itemId] ?: 0L) + qty
            demandCountById[req.itemId] = (demandCountById[req.itemId] ?: 0) + 1
        } else {
            val k = req.itemName.trim().lowercase(Locale.ROOT)
            if (k.isNotEmpty()) {
                demandQtyByName[k] = (demandQtyByName[k] ?: 0L) + qty
                demandCountByName[k] = (demandCountByName[k] ?: 0) + 1
            }
        }
    }

    // Aggregate open PO quantities (DRAFT or SENT, excluding RECEIVED)
    val onPoById = mutableMapOf<String, Long>()
    purchaseOrders.forEach { po ->
        if (po.orderStatus == PurchaseOrderStatus.RECEIVED) return@forEach
        po.items.forEach { line ->
            if (line.itemId.isNotBlank() && line.quantity > 0L) {
                onPoById[line.itemId] = (onPoById[line.itemId] ?: 0L) + line.quantity
            }
        }
    }

    return inventory.map { item ->
        val nameKey = item.name.trim().lowercase(Locale.ROOT)
        val sold = soldById[item.id] ?: soldByName[nameKey] ?: 0L
        val dailyRate = sold.toDouble() / safeWindow.toDouble()
        val daysOfCover = if (dailyRate > 0.0001) {
            item.quantity.coerceAtLeast(0L).toDouble() / dailyRate
        } else {
            null
        }

        val velocityTier = when {
            sold == 0L -> VelocityTier.NO_SALES
            dailyRate >= 1.0 -> VelocityTier.FAST
            dailyRate >= 0.25 -> VelocityTier.STEADY
            else -> VelocityTier.SLOW
        }

        val waitingQty = (demandQtyById[item.id] ?: 0L) + (demandQtyByName[nameKey] ?: 0L)
        val waitingCount = (demandCountById[item.id] ?: 0) + (demandCountByName[nameKey] ?: 0)
        val onOpenPoQty = onPoById[item.id] ?: 0L

        val velocityNeed = ceil(dailyRate * targetCoverDays.toDouble()).toLong()
        val thresholdFloor = if (item.lowStockThreshold > 0L) item.lowStockThreshold * 2L else 0L
        val baseTarget = max(velocityNeed, if (item.isOutOfStock || item.isLowStock || waitingQty > 0L) thresholdFloor else 0L)
        val rawReorder = baseTarget + waitingQty - item.quantity.coerceAtLeast(0L) - onOpenPoQty
        val suggestedOrderQty = rawReorder.coerceAtLeast(0L)
        val estimatedCost = roundMoneyAmount(suggestedOrderQty * item.costPrice.coerceAtLeast(0.0))

        val needsReorderNow = suggestedOrderQty > 0L && (
            item.isOutOfStock ||
                item.isLowStock ||
                (daysOfCover != null && daysOfCover <= 7.0) ||
                (waitingQty > 0L && item.quantity < waitingQty)
            )

        DemandMetric(
            item = item,
            windowDays = safeWindow,
            unitsSold = sold,
            dailyRate = dailyRate,
            daysOfCover = daysOfCover,
            velocityTier = velocityTier,
            waitingRequestCount = waitingCount,
            waitingCustomerQty = waitingQty,
            onOpenPoQty = onOpenPoQty,
            suggestedOrderQty = suggestedOrderQty,
            estimatedOrderCost = estimatedCost,
            needsReorderNow = needsReorderNow
        )
    }.sortedWith(
        compareByDescending<DemandMetric> { it.needsReorderNow }
            .thenByDescending { it.waitingCustomerQty }
            .thenByDescending { it.dailyRate }
            .thenBy { it.item.quantity }
    )
}

/**
 * Returns the matched live inventory item for a customer demand request (by ID first, then exact name).
 */
fun findMatchingInventoryItem(
    request: ItemDemandRequest,
    inventoryById: Map<String, InventoryItem>,
    inventoryByLowerName: Map<String, InventoryItem>
): InventoryItem? {
    if (request.itemId.isNotBlank()) {
        inventoryById[request.itemId]?.let { return it }
    }
    return inventoryByLowerName[request.itemName.trim().lowercase(Locale.ROOT)]
}

/**
 * True when an active customer demand request has live stock available so the merchant
 * can notify the customer on WhatsApp immediately.
 */
fun isDemandReadyToNotify(
    request: ItemDemandRequest,
    matchedItem: InventoryItem?
): Boolean {
    if (request.demandStatus == DemandStatus.FULFILLED || request.demandStatus == DemandStatus.NOTIFIED) {
        return false
    }
    if (request.demandStatus == DemandStatus.READY) return true
    return matchedItem != null && matchedItem.quantity > 0L
}

fun buildDemandOverviewSummary(
    metrics: List<DemandMetric>,
    demands: List<ItemDemandRequest>,
    inventory: List<InventoryItem>
): DemandOverviewSummary {
    val invById = inventory.associateBy { it.id }
    val invByName = inventory.associateBy { it.name.trim().lowercase(Locale.ROOT) }
    val activeWaiting = demands.filter {
        it.demandStatus != DemandStatus.FULFILLED && it.demandStatus != DemandStatus.NOTIFIED
    }
    val readyCount = activeWaiting.count { req ->
        isDemandReadyToNotify(req, findMatchingInventoryItem(req, invById, invByName))
    }
    return DemandOverviewSummary(
        urgentReorderCount = metrics.count { it.needsReorderNow },
        fastMoverCount = metrics.count { it.velocityTier == VelocityTier.FAST },
        waitingRequestCount = activeWaiting.size,
        readyToNotifyCount = readyCount
    )
}

fun formatVelocityRate(dailyRate: Double, unit: String): String {
    val cleanUnit = unit.ifBlank { "pcs" }
    return if (dailyRate >= 10.0) {
        String.format(Locale.getDefault(), "%.0f %s/day", dailyRate, cleanUnit)
    } else {
        String.format(Locale.getDefault(), "%.1f %s/day", dailyRate, cleanUnit)
    }
}

fun formatDaysOfCover(daysOfCover: Double?): String = when {
    daysOfCover == null -> "No recent sales"
    daysOfCover <= 0.0 -> "Out of stock"
    daysOfCover < 1.0 -> "< 1 day left"
    daysOfCover > 90.0 -> "90+ days cover"
    else -> String.format(Locale.getDefault(), "%.0f days left", daysOfCover)
}

fun buildCustomerRestockWhatsAppMessage(
    storeName: String,
    customerName: String,
    itemName: String,
    requestedQty: Long,
    unitLabel: String = ""
): String {
    val store = storeName.trim().ifEmpty { "hamari dukaan" }
    val cust = customerName.trim().ifEmpty { "ji" }
    val qtyPart = if (unitLabel.isNotBlank()) "$requestedQty $unitLabel" else "$requestedQty"
    return "Namaste $cust! Aapka requested item *$itemName* ($qtyPart) ab *$store* mein available hai. " +
        "Aap jab chahein pickup ke liye aa sakte hain ya reply karke reserve karwa sakte hain. Dhanyavaad!"
}
