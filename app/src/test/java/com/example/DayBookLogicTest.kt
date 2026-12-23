package com.example

import com.example.data.Bill
import com.example.data.BillStatus
import com.example.data.CashCategory
import com.example.data.CashDirection
import com.example.data.CashEntry
import com.example.data.KhataAccount
import com.example.data.KhataEntry
import com.example.data.KhataEntryType
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.ReturnSettlementStatus
import com.example.ui.screens.DayBookFilter
import com.example.ui.screens.buildDayBookSummary
import com.example.ui.screens.buildDayBookWhatsAppSummary
import com.example.ui.screens.dateKeyToStartMillis
import com.example.ui.screens.filterDayBookRows
import com.example.ui.screens.formatDayBookDateLabel
import com.example.ui.screens.shiftDateKey
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Date
import java.util.TimeZone

class DayBookLogicTest {

    private val utc = TimeZone.getTimeZone("UTC")
    private val day1 = "2026-12-20"
    private val day2 = "2026-12-22"

    private fun tsAt(dateKey: String, hourOffset: Int = 10): Timestamp {
        val millis = dateKeyToStartMillis(dateKey, utc) + hourOffset * 3_600_000L
        return Timestamp(Date(millis))
    }

    @Test
    fun buildDayBookSummary_excludesHeldAndUnpaid_andPreventsKhataDoubleCount() {
        val bills = listOf(
            // Paid cash bill on day2 -> included
            Bill(
                id = "b1",
                invoiceNumber = "INV-1",
                customerName = "Asha",
                status = BillStatus.PAID.name,
                total = 500.0,
                paymentMode = PaymentMode.CASH.name,
                createdAt = tsAt(day2, 9),
                paidAt = tsAt(day2, 9)
            ),
            // Held DRAFT bill -> strictly excluded
            Bill(
                id = "b2",
                invoiceNumber = "INV-2",
                customerName = "Waiting",
                status = BillStatus.DRAFT.name,
                total = 999.0,
                createdAt = tsAt(day2, 10)
            ),
            // Pending Khata bill with upfront UPI payment -> only upfront 200 counted
            Bill(
                id = "b3",
                invoiceNumber = "INV-3",
                customerName = "Rohan",
                status = BillStatus.PENDING.name,
                total = 700.0,
                amountPaid = 200.0,
                creditAmount = 500.0,
                khataCustomerId = "k1",
                paymentMode = PaymentMode.UPI.name,
                createdAt = tsAt(day2, 11)
            ),
            // Pure pending bill with 0 paid -> excluded
            Bill(
                id = "b4",
                invoiceNumber = "INV-4",
                customerName = "Unpaid",
                status = BillStatus.PENDING.name,
                total = 300.0,
                createdAt = tsAt(day2, 12)
            ),
            // Monday bill settled on day2 via paidAt -> MUST appear on day2!
            Bill(
                id = "b5",
                invoiceNumber = "INV-5",
                customerName = "Settled Later",
                status = BillStatus.PAID.name,
                total = 400.0,
                paymentMode = PaymentMode.CARD.name,
                createdAt = tsAt(day1, 14),
                paidAt = tsAt(day2, 15)
            )
        )

        val khataAccounts = listOf(KhataAccount(id = "k1", customerName = "Rohan"))
        val khataEntries = listOf(
            // CREDIT entry must be ignored
            KhataEntry(
                id = "ke1",
                customerId = "k1",
                type = KhataEntryType.CREDIT.name,
                amount = 500.0,
                createdAt = tsAt(day2, 11)
            ),
            // Repayment via UPI must be included
            KhataEntry(
                id = "ke2",
                customerId = "k1",
                type = KhataEntryType.PAYMENT.name,
                amount = 300.0,
                paymentMode = PaymentMode.UPI.name,
                createdAt = tsAt(day2, 16)
            )
        )

        val purchases = listOf(
            // Unpaid purchase -> excluded
            Purchase(
                id = "p1",
                supplierName = "Metro",
                paymentStatus = PurchasePaymentStatus.UNPAID.name,
                total = 1000.0,
                amountPaid = 0.0,
                createdAt = tsAt(day2, 8)
            ),
            // Partial purchase paid via CASH -> only paid 450 counted
            Purchase(
                id = "p2",
                supplierName = "Apex",
                paymentStatus = PurchasePaymentStatus.PARTIAL.name,
                total = 1000.0,
                amountPaid = 450.0,
                paymentMode = PaymentMode.CASH.name,
                createdAt = tsAt(day2, 13)
            )
        )

        val returns = listOf(
            // PENDING_CREDIT return -> excluded
            PurchaseReturn(
                id = "r1",
                supplierName = "Apex",
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 250.0,
                createdAt = tsAt(day2, 14)
            ),
            // REFUNDED return -> included as inflow
            PurchaseReturn(
                id = "r2",
                supplierName = "Apex",
                settlementStatus = ReturnSettlementStatus.REFUNDED.name,
                total = 150.0,
                paymentMode = PaymentMode.CASH.name,
                createdAt = tsAt(day2, 14),
                updatedAt = tsAt(day2, 17)
            )
        )

        val cashEntries = listOf(
            CashEntry(
                id = "c1",
                direction = CashDirection.OUT.name,
                category = CashCategory.TEA_SNACKS.name,
                title = "Staff tea",
                amount = 80.0,
                paymentMode = PaymentMode.CASH.name,
                entryDateKey = day2,
                createdAt = tsAt(day2, 18)
            ),
            CashEntry(
                id = "c2",
                direction = CashDirection.IN.name,
                category = CashCategory.OWNER_CAPITAL.name,
                title = "Drawer float",
                amount = 1000.0,
                paymentMode = PaymentMode.CASH.name,
                entryDateKey = day2,
                createdAt = tsAt(day2, 7)
            ),
            // Different day -> excluded
            CashEntry(
                id = "c3",
                direction = CashDirection.OUT.name,
                category = CashCategory.RENT.name,
                title = "Old rent",
                amount = 5000.0,
                paymentMode = PaymentMode.UPI.name,
                entryDateKey = day1,
                createdAt = tsAt(day1, 10)
            )
        )

        val summary = buildDayBookSummary(
            dateKey = day2,
            bills = bills,
            khataAccounts = khataAccounts,
            khataEntries = khataEntries,
            purchases = purchases,
            purchaseReturns = returns,
            cashEntries = cashEntries,
            timeZone = utc
        )

        assertEquals(1100.0, summary.salesIn, 0.001)     // 500 + 200 + 400
        assertEquals(300.0, summary.khataIn, 0.001)
        assertEquals(150.0, summary.refundsIn, 0.001)
        assertEquals(1000.0, summary.manualIn, 0.001)
        assertEquals(2550.0, summary.totalIn, 0.001)     // 1100 + 300 + 150 + 1000

        assertEquals(450.0, summary.purchasesOut, 0.001)
        assertEquals(80.0, summary.manualOut, 0.001)
        assertEquals(530.0, summary.totalOut, 0.001)

        assertEquals(2020.0, summary.netFlow, 0.001)

        // Payment mode splits
        assertEquals(1120.0, summary.byMode[PaymentMode.CASH]!!.net, 0.001) // (500+150+1000) - (450+80)
        assertEquals(500.0, summary.byMode[PaymentMode.UPI]!!.net, 0.001)   // 200 + 300
        assertEquals(400.0, summary.byMode[PaymentMode.CARD]!!.net, 0.001)  // 400

        // Filtering checks
        assertEquals(2, filterDayBookRows(summary.rows, DayBookFilter.MANUAL, null).size)
        assertEquals(1, filterDayBookRows(summary.rows, DayBookFilter.OUT, PaymentMode.CASH).count { it.title == "Staff tea" })
        assertEquals(0, filterDayBookRows(summary.rows, DayBookFilter.ALL, PaymentMode.CARD).count { it.title == "Asha" })
    }

    @Test
    fun dateHelpers_andWhatsAppSummary_formatAccurately() {
        assertEquals("2026-12-21", shiftDateKey(day2, -1, utc))
        assertEquals("Today", formatDayBookDateLabel(day2, todayKey = day2, timeZone = utc))
        assertEquals("Yesterday", formatDayBookDateLabel("2026-12-21", todayKey = day2, timeZone = utc))

        val summary = buildDayBookSummary(
            dateKey = day2,
            bills = listOf(
                Bill(
                    id = "b1",
                    invoiceNumber = "INV-10",
                    customerName = "Meera",
                    status = BillStatus.PAID.name,
                    total = 250.0,
                    paymentMode = PaymentMode.UPI.name,
                    createdAt = tsAt(day2, 12),
                    paidAt = tsAt(day2, 12)
                )
            ),
            khataAccounts = emptyList(),
            khataEntries = emptyList(),
            purchases = emptyList(),
            purchaseReturns = emptyList(),
            cashEntries = emptyList(),
            timeZone = utc
        )

        val msg = buildDayBookWhatsAppSummary(
            businessName = "Ledgerly Mart",
            summary = summary,
            formatMoney = { "₹${"%.2f".format(it)}" },
            closingNote = "Cash box locked",
            timeZone = utc
        )

        assertTrue(msg.contains("*Ledgerly Mart — Day Book Summary*"))
        assertTrue(msg.contains("Net Cash Flow: +₹250.00"))
        assertTrue(msg.contains("• UPI: ₹250.00"))
        assertTrue(msg.contains("Note: Cash box locked"))
        assertFalse(msg.contains("Manual Cash In"))
    }
}
