package com.example

import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.InventoryItem
import com.example.ui.screens.ComposerBillTab
import com.example.ui.screens.billToComposerTab
import com.example.ui.screens.computeComposerGrandTotal
import com.example.ui.screens.computeComposerItemCount
import com.example.ui.screens.computeComposerTabLabel
import com.example.ui.screens.computeHeldBillLabel
import com.example.ui.screens.findOrOpenHeldBillTab
import com.example.ui.screens.formatRelativeHoldTime
import com.example.ui.screens.hasSoftStockWarning
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MultiBillLogicTest {

    @Test
    fun labelResolution_prefersHoldTagThenCustomerThenFallback() {
        val withTag = ComposerBillTab(tabId = "t1", holdTag = "Table 2", customerName = "Ramesh")
        assertEquals("Table 2", computeComposerTabLabel(withTag, 0))

        val withCustomer = ComposerBillTab(tabId = "t2", customerName = "Asha")
        assertEquals("Asha", computeComposerTabLabel(withCustomer, 1))

        val blank = ComposerBillTab(tabId = "t3")
        assertEquals("Bill 3", computeComposerTabLabel(blank, 2))

        val heldWalkin = Bill(id = "h1", status = BillStatus.DRAFT.name, customerName = "Walk-in Customer")
        assertEquals("Hold 1", computeHeldBillLabel(heldWalkin, 0))

        val heldTagged = heldWalkin.copy(holdTag = "Red Shirt")
        assertEquals("Red Shirt", computeHeldBillLabel(heldTagged, 0))
    }

    @Test
    fun grandTotalAndItemCount_computeAccurately() {
        val tab = ComposerBillTab(
            tabId = "t1",
            items = listOf(
                BillLineItem(itemId = "i1", name = "Tea", quantity = 2L, unitPrice = 100.0),
                BillLineItem(itemId = "i2", name = "Sugar", quantity = 1L, unitPrice = 50.0)
            ),
            discountInput = "10",
            taxInput = "5"
        )
        // Subtotal 250 -> -25 (10%) = 225 -> +11.25 (5%) = 236.25
        assertEquals(236.25, computeComposerGrandTotal(tab), 0.001)
        assertEquals(3L, computeComposerItemCount(tab))
    }

    @Test
    fun findOrOpenHeldBillTab_reusesExistingOrReplacesSingleEmptyTab() {
        val held = Bill(
            id = "bill_99",
            invoiceNumber = "INV-1099",
            status = BillStatus.DRAFT.name,
            holdTag = "Table 4",
            customerName = "Vikram",
            items = listOf(BillLineItem(itemId = "i1", name = "Soap", quantity = 2L, unitPrice = 40.0)),
            taxPercent = 5.0
        )

        // Single pristine empty tab is replaced instead of leaving a stray empty tab
        val emptyStart = listOf(ComposerBillTab(tabId = "t0"))
        val (afterFirstOpen, activeFirst) = findOrOpenHeldBillTab(emptyStart, held, "t1")
        assertEquals(1, afterFirstOpen.size)
        assertEquals("t1", activeFirst)
        assertEquals("bill_99", afterFirstOpen.first().existingBillId)

        // Opening the same held bill again focuses its existing tab instead of duplicating
        val (afterReopen, activeReopen) = findOrOpenHeldBillTab(afterFirstOpen, held, "t2")
        assertEquals(1, afterReopen.size)
        assertEquals("t1", activeReopen)

        // Opening another held bill appends a second tab
        val held2 = held.copy(id = "bill_100", invoiceNumber = "INV-1100", holdTag = "Window")
        val (afterSecond, activeSecond) = findOrOpenHeldBillTab(afterReopen, held2, "t3")
        assertEquals(2, afterSecond.size)
        assertEquals("t3", activeSecond)
    }

    @Test
    fun billToComposerTab_andSoftStockWarning_workAsExpected() {
        val held = Bill(
            id = "bill_5",
            invoiceNumber = "INV-1005",
            status = BillStatus.DRAFT.name,
            customerName = "Walk-in Customer",
            holdTag = "Checking",
            items = listOf(BillLineItem(itemId = "item_a", name = "Oil 1L", quantity = 5L, unitPrice = 150.0))
        )
        val tab = billToComposerTab(held, "t_edit")
        assertEquals("", tab.customerName)
        assertEquals("Checking", tab.holdTag)
        assertFalse(tab.isDirty)
        assertTrue(tab.isHeldInCloud)

        val inventory = listOf(InventoryItem(id = "item_a", name = "Oil 1L", quantity = 3L))
        assertTrue(hasSoftStockWarning(tab.items.first(), inventory))
        assertFalse(hasSoftStockWarning(BillLineItem(itemId = "item_a", name = "Oil 1L", quantity = 3L), inventory))
        assertFalse(hasSoftStockWarning(BillLineItem(itemId = "", name = "Custom", quantity = 99L), inventory))
    }

    @Test
    fun formatRelativeHoldTime_formatsReadableElapsedLabels() {
        val now = 1_000_000_000L
        assertEquals("Just now", formatRelativeHoldTime(0L, now))
        assertEquals("Just now", formatRelativeHoldTime(now - 30_000L, now))
        assertEquals("5m ago", formatRelativeHoldTime(now - 5 * 60_000L, now))
        assertEquals("2h ago", formatRelativeHoldTime(now - 2 * 3_600_000L, now))
        assertEquals("3d ago", formatRelativeHoldTime(now - 3 * 86_400_000L, now))
    }
}
