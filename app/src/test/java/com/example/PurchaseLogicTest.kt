package com.example

import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchasePaymentStatus
import com.example.data.computePurchaseTotals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PurchaseLogicTest {

    @Test
    fun paidPurchaseSetsFullAmountPaidAndZeroBalance() {
        val items = listOf(
            PurchaseLineItem(itemId = "a", name = "Rice 5kg", quantity = 4, unitCost = 12.50),
            PurchaseLineItem(itemId = "b", name = "Oil 1L", quantity = 2, unitCost = 5.00)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 10.0,
            selectedStatus = PurchasePaymentStatus.PAID,
            partialPaidNow = 0.0
        )
        assertEquals(60.0, totals.subtotal, 0.001)
        assertEquals(6.0, totals.taxAmount, 0.001)
        assertEquals(66.0, totals.total, 0.001)
        assertEquals(66.0, totals.amountPaid, 0.001)
        assertEquals(0.0, totals.balanceDue, 0.001)
        assertEquals(PurchasePaymentStatus.PAID, totals.paymentStatus)
    }

    @Test
    fun unpaidPurchaseKeepsZeroPaidAndFullBalanceDue() {
        val items = listOf(
            PurchaseLineItem(itemId = "a", name = "Flour", quantity = 10, unitCost = 3.25)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 8.0,
            selectedStatus = PurchasePaymentStatus.UNPAID,
            partialPaidNow = 20.0
        )
        assertEquals(32.50, totals.subtotal, 0.001)
        assertEquals(2.60, totals.taxAmount, 0.001)
        assertEquals(35.10, totals.total, 0.001)
        assertEquals(0.0, totals.amountPaid, 0.001)
        assertEquals(35.10, totals.balanceDue, 0.001)
        assertEquals(PurchasePaymentStatus.UNPAID, totals.paymentStatus)
    }

    @Test
    fun partialPurchaseComputesExactRemainingBalance() {
        val items = listOf(
            PurchaseLineItem(itemId = "", name = "Sugar", quantity = 5, unitCost = 10.0)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 5.0,
            selectedStatus = PurchasePaymentStatus.PARTIAL,
            partialPaidNow = 20.0
        )
        assertEquals(50.0, totals.subtotal, 0.001)
        assertEquals(2.50, totals.taxAmount, 0.001)
        assertEquals(52.50, totals.total, 0.001)
        assertEquals(20.0, totals.amountPaid, 0.001)
        assertEquals(32.50, totals.balanceDue, 0.001)
        assertEquals(PurchasePaymentStatus.PARTIAL, totals.paymentStatus)
    }

    @Test
    fun partialOverpaymentClampsToTotalAndBecomesPaid() {
        val items = listOf(
            PurchaseLineItem(itemId = "x", name = "Tea", quantity = 2, unitCost = 15.0)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 0.0,
            selectedStatus = PurchasePaymentStatus.PARTIAL,
            partialPaidNow = 100.0
        )
        assertEquals(30.0, totals.total, 0.001)
        assertEquals(30.0, totals.amountPaid, 0.001)
        assertEquals(0.0, totals.balanceDue, 0.001)
        assertEquals(PurchasePaymentStatus.PAID, totals.paymentStatus)
    }

    @Test
    fun partialWithZeroPaidNormalizesToUnpaid() {
        val items = listOf(
            PurchaseLineItem(itemId = "x", name = "Coffee", quantity = 1, unitCost = 19.99)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 0.0,
            selectedStatus = PurchasePaymentStatus.PARTIAL,
            partialPaidNow = 0.0
        )
        assertEquals(PurchasePaymentStatus.UNPAID, totals.paymentStatus)
        assertEquals(19.99, totals.balanceDue, 0.001)
    }

    @Test
    fun roundingTaxAndOpenPayableFlagWorkCorrectly() {
        val items = listOf(
            PurchaseLineItem(itemId = "a", name = "Soap", quantity = 3, unitCost = 1.335)
        )
        val totals = computePurchaseTotals(
            items = items,
            taxPercent = 12.5,
            selectedStatus = PurchasePaymentStatus.PARTIAL,
            partialPaidNow = 1.005
        )
        // 3 * 1.335 = 4.005 -> rounds to 4.01
        assertEquals(4.01, totals.subtotal, 0.001)
        // 4.01 * 0.125 = 0.50125 -> rounds to 0.50
        assertEquals(0.50, totals.taxAmount, 0.001)
        assertEquals(4.51, totals.total, 0.001)
        assertEquals(1.01, totals.amountPaid, 0.001)
        assertEquals(3.50, totals.balanceDue, 0.001)

        val openPurchase = Purchase(paymentStatus = PurchasePaymentStatus.PARTIAL.name, balanceDue = 3.50)
        val paidPurchase = Purchase(paymentStatus = PurchasePaymentStatus.PAID.name, balanceDue = 0.0)
        assertTrue(openPurchase.isOpenPayable)
        assertFalse(paidPurchase.isOpenPayable)
    }
}
