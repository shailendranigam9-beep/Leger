package com.example

import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.DemandPriority
import com.example.data.DemandStatus
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.ui.screens.VelocityTier
import com.example.ui.screens.buildCustomerRestockWhatsAppMessage
import com.example.ui.screens.buildDemandMetrics
import com.example.ui.screens.buildDemandOverviewSummary
import com.example.ui.screens.findMatchingInventoryItem
import com.example.ui.screens.formatDaysOfCover
import com.example.ui.screens.isDemandReadyToNotify
import com.example.voice.LocalVoiceParser
import com.example.voice.VoiceAction
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date

class DemandLogicTest {

    private val nowMs = 1_760_000_000_000L

    private fun billAtDaysAgo(
        id: String,
        daysAgo: Int,
        status: BillStatus,
        items: List<BillLineItem>
    ): Bill = Bill(
        id = id,
        status = status.name,
        items = items,
        createdAt = Timestamp(Date(nowMs - daysAgo * 86_400_000L))
    )

    @Test
    fun buildDemandMetrics_excludesDraftBills_andClassifiesFastVelocity() {
        val sugar = InventoryItem(
            id = "inv_sugar",
            name = "Sugar 1kg",
            unitPrice = 48.0,
            costPrice = 40.0,
            quantity = 4L,
            lowStockThreshold = 5L,
            unit = "kg"
        )
        val bills = listOf(
            billAtDaysAgo("b1", daysAgo = 2, status = BillStatus.PAID, items = listOf(BillLineItem(itemId = "inv_sugar", name = "Sugar 1kg", quantity = 14L, unitPrice = 48.0))),
            // Draft (held) bill must NOT count toward demand velocity
            billAtDaysAgo("b2", daysAgo = 1, status = BillStatus.DRAFT, items = listOf(BillLineItem(itemId = "inv_sugar", name = "Sugar 1kg", quantity = 50L, unitPrice = 48.0))),
            // Outside 7d window
            billAtDaysAgo("b3", daysAgo = 15, status = BillStatus.PAID, items = listOf(BillLineItem(itemId = "inv_sugar", name = "Sugar 1kg", quantity = 20L, unitPrice = 48.0)))
        )

        val metrics = buildDemandMetrics(
            inventory = listOf(sugar),
            bills = bills,
            demands = emptyList(),
            purchaseOrders = emptyList(),
            windowDays = 7,
            targetCoverDays = 14,
            nowMillis = nowMs
        )

        assertEquals(1, metrics.size)
        val m = metrics.first()
        assertEquals(14L, m.unitsSold)
        assertEquals(2.0, m.dailyRate, 0.001)
        assertEquals(2.0, m.daysOfCover!!, 0.001)
        assertEquals(VelocityTier.FAST, m.velocityTier)
        assertTrue(m.needsReorderNow)
        // velocityNeed = ceil(2.0 * 14) = 28, stock = 4 => suggested = 24
        assertEquals(24L, m.suggestedOrderQty)
        assertEquals(960.0, m.estimatedOrderCost, 0.01)
    }

    @Test
    fun buildDemandMetrics_accountsForWaitingRequests_andOpenPo_ignoringReceivedPo() {
        val oil = InventoryItem(
            id = "inv_oil",
            name = "Sunflower Oil",
            unitPrice = 150.0,
            costPrice = 120.0,
            quantity = 3L,
            lowStockThreshold = 4L,
            unit = "L"
        )
        val demands = listOf(
            ItemDemandRequest(id = "d1", itemId = "inv_oil", itemName = "Sunflower Oil", requestedQty = 5L, status = DemandStatus.WAITING.name),
            ItemDemandRequest(id = "d2", itemId = "inv_oil", itemName = "Sunflower Oil", requestedQty = 2L, status = DemandStatus.ORDERED.name),
            // Fulfilled request should be excluded from waiting qty
            ItemDemandRequest(id = "d3", itemId = "inv_oil", itemName = "Sunflower Oil", requestedQty = 10L, status = DemandStatus.FULFILLED.name)
        )
        val orders = listOf(
            PurchaseOrder(
                id = "po1",
                status = PurchaseOrderStatus.SENT.name,
                items = listOf(PurchaseLineItem(itemId = "inv_oil", name = "Sunflower Oil", quantity = 4L, unitCost = 120.0))
            ),
            PurchaseOrder(
                id = "po2",
                status = PurchaseOrderStatus.RECEIVED.name,
                items = listOf(PurchaseLineItem(itemId = "inv_oil", name = "Sunflower Oil", quantity = 20L, unitCost = 120.0))
            )
        )

        val m = buildDemandMetrics(
            inventory = listOf(oil),
            bills = emptyList(),
            demands = demands,
            purchaseOrders = orders,
            windowDays = 30,
            targetCoverDays = 14,
            nowMillis = nowMs
        ).first()

        assertEquals(VelocityTier.NO_SALES, m.velocityTier)
        assertNull(m.daysOfCover)
        assertEquals(7L, m.waitingCustomerQty)
        assertEquals(2, m.waitingRequestCount)
        assertEquals(4L, m.onOpenPoQty)
        // baseTarget = thresholdFloor (4 * 2 = 8) + waiting (7) - stock (3) - openPo (4) = 8
        assertEquals(8L, m.suggestedOrderQty)
        assertTrue(m.needsReorderNow)
    }

    @Test
    fun isDemandReadyToNotify_andOverviewSummary_detectRestockedItems() {
        val milk = InventoryItem(id = "inv_milk", name = "Milk 1L", quantity = 10L, lowStockThreshold = 3L, unit = "pack")
        val tea = InventoryItem(id = "inv_tea", name = "Masala Tea", quantity = 0L, lowStockThreshold = 5L, unit = "box")
        val reqReady = ItemDemandRequest(
            id = "r1",
            itemId = "inv_milk",
            itemName = "Milk 1L",
            requestedQty = 2L,
            customerName = "Ramesh",
            priority = DemandPriority.HIGH.name,
            status = DemandStatus.WAITING.name
        )
        val reqOut = ItemDemandRequest(
            id = "r2",
            itemId = "inv_tea",
            itemName = "Masala Tea",
            requestedQty = 1L,
            status = DemandStatus.WAITING.name
        )
        val reqNotified = ItemDemandRequest(
            id = "r3",
            itemId = "inv_milk",
            itemName = "Milk 1L",
            requestedQty = 1L,
            status = DemandStatus.NOTIFIED.name
        )

        val inv = listOf(milk, tea)
        val byId = inv.associateBy { it.id }
        val byName = inv.associateBy { it.name.lowercase() }

        assertTrue(isDemandReadyToNotify(reqReady, findMatchingInventoryItem(reqReady, byId, byName)))
        assertFalse(isDemandReadyToNotify(reqOut, findMatchingInventoryItem(reqOut, byId, byName)))
        assertFalse(isDemandReadyToNotify(reqNotified, findMatchingInventoryItem(reqNotified, byId, byName)))

        val metrics = buildDemandMetrics(inv, emptyList(), listOf(reqReady, reqOut, reqNotified), emptyList(), nowMillis = nowMs)
        val summary = buildDemandOverviewSummary(metrics, listOf(reqReady, reqOut, reqNotified), inv)
        assertEquals(2, summary.waitingRequestCount)
        assertEquals(1, summary.readyToNotifyCount)
    }

    @Test
    fun formatDaysOfCover_andWhatsAppMessage_handleEdgeCases() {
        assertEquals("No recent sales", formatDaysOfCover(null))
        assertEquals("Out of stock", formatDaysOfCover(0.0))
        assertEquals("< 1 day left", formatDaysOfCover(0.5))
        assertEquals("90+ days cover", formatDaysOfCover(120.0))

        val msg = buildCustomerRestockWhatsAppMessage(
            storeName = "Shree Kirana",
            customerName = "Anita",
            itemName = "Basmati Rice",
            requestedQty = 5L,
            unitLabel = "kg"
        )
        assertTrue(msg.contains("Anita"))
        assertTrue(msg.contains("Basmati Rice"))
        assertTrue(msg.contains("5 kg"))
        assertTrue(msg.contains("Shree Kirana"))
    }

    @Test
    fun localVoiceParser_routesItemDemandNavigation() {
        assertEquals(VoiceAction.OpenItemDemand, LocalVoiceParser.parseFastAction("item demand dikhao"))
        assertEquals(VoiceAction.OpenItemDemand, LocalVoiceParser.parseFastAction("waiting customers"))
        assertEquals(VoiceAction.OpenItemDemand, LocalVoiceParser.parseFastAction("डिमांड दिखाओ"))
    }
}
