package com.example

import com.example.data.InventoryItem
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.data.computePurchaseReturnTotals
import com.example.data.computeStockDeductions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseReturnLogicTest {

    @Test
    fun returnTotalsComputeExactTaxAndHalfUpRounding() {
        val items = listOf(
            PurchaseLineItem(itemId = "a", name = "Mug", quantity = 3, unitCost = 1.335),
            PurchaseLineItem(itemId = "b", name = "Plate", quantity = 2, unitCost = 5.00)
        )
        val totals = computePurchaseReturnTotals(items = items, taxPercent = 12.5)
        // 3 * 1.335 = 4.005 + 10.00 = 14.005 -> HALF_UP -> 14.01
        assertEquals(14.01, totals.subtotal, 0.001)
        // 14.01 * 0.125 = 1.75125 -> 1.75
        assertEquals(1.75, totals.taxAmount, 0.001)
        assertEquals(15.76, totals.total, 0.001)
    }

    @Test
    fun returnTotalsClampTaxPercentToZeroAndHundred() {
        val items = listOf(PurchaseLineItem(itemId = "a", name = "Oil", quantity = 2, unitCost = 10.0))
        val negTax = computePurchaseReturnTotals(items, taxPercent = -5.0)
        assertEquals(0.0, negTax.taxPercent, 0.001)
        assertEquals(20.0, negTax.total, 0.001)

        val overTax = computePurchaseReturnTotals(items, taxPercent = 150.0)
        assertEquals(100.0, overTax.taxPercent, 0.001)
        assertEquals(40.0, overTax.total, 0.001)
    }

    @Test
    fun stockDeductionsAggregateDuplicateItemsAndSkipCustomItems() {
        val inventory = mapOf(
            "item_1" to InventoryItem(id = "item_1", name = "Rice", quantity = 15),
            "item_2" to InventoryItem(id = "item_2", name = "Sugar", quantity = 8)
        )
        val lines = listOf(
            PurchaseLineItem(itemId = "item_1", name = "Rice", quantity = 3, unitCost = 40.0),
            PurchaseLineItem(itemId = "item_1", name = "Rice", quantity = 4, unitCost = 42.0),
            PurchaseLineItem(itemId = "item_2", name = "Sugar", quantity = 2, unitCost = 30.0),
            PurchaseLineItem(itemId = "", name = "Custom Box", quantity = 5, unitCost = 10.0),
            PurchaseLineItem(itemId = "deleted_item", name = "Old SKU", quantity = 1, unitCost = 5.0)
        )
        val deductions = computeStockDeductions(lines, inventory)
        assertEquals(2, deductions.size)
        assertEquals(8L, deductions["item_1"])
        assertEquals(6L, deductions["item_2"])
    }

    @Test
    fun stockDeductionsClampResultingQuantityAtZero() {
        val inventory = mapOf(
            "item_1" to InventoryItem(id = "item_1", name = "Soap", quantity = 3)
        )
        val lines = listOf(
            PurchaseLineItem(itemId = "item_1", name = "Soap", quantity = 10, unitCost = 2.0)
        )
        val deductions = computeStockDeductions(lines, inventory)
        assertEquals(0L, deductions["item_1"])
    }

    @Test
    fun enumParsingAndPendingFlagBehaveSafely() {
        assertEquals(PurchaseReturnReason.EXPIRED, PurchaseReturnReason.fromRaw("EXPIRED"))
        assertEquals(PurchaseReturnReason.DAMAGED, PurchaseReturnReason.fromRaw("UNKNOWN"))

        assertEquals(ReturnSettlementStatus.ADJUSTED, ReturnSettlementStatus.fromRaw("ADJUSTED"))
        assertEquals(ReturnSettlementStatus.PENDING_CREDIT, ReturnSettlementStatus.fromRaw("INVALID"))

        val pending = PurchaseReturn(settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name)
        val adjusted = PurchaseReturn(settlementStatus = ReturnSettlementStatus.ADJUSTED.name)
        val refunded = PurchaseReturn(settlementStatus = ReturnSettlementStatus.REFUNDED.name)
        assertTrue(pending.isPendingCredit)
        assertFalse(adjusted.isPendingCredit)
        assertFalse(refunded.isPendingCredit)
    }
}
