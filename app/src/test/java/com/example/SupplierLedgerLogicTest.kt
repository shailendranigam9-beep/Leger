package com.example

import com.example.data.BusinessSettings
import com.example.data.Purchase
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.ui.screens.SupplierBalanceStatus
import com.example.ui.screens.SupplierLedgerFilter
import com.example.ui.screens.SupplierLedgerSort
import com.example.ui.screens.aggregateSupplierLedgers
import com.example.ui.screens.filterAndSortSupplierLedgers
import com.example.ui.screens.formatSupplierStatementText
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SupplierLedgerLogicTest {

    private fun ts(seconds: Long): Timestamp = Timestamp(seconds, 0)

    @Test
    fun aggregatesAndMergesSuppliersByPhoneOrNormalizedName() {
        val purchases = listOf(
            Purchase(
                id = "p1",
                supplierName = "Apex  Distributors",
                supplierPhone = "+91 98765-43210",
                paymentStatus = PurchasePaymentStatus.PARTIAL.name,
                total = 100.0,
                amountPaid = 40.0,
                balanceDue = 60.0,
                createdAt = ts(100)
            ),
            Purchase(
                id = "p2",
                supplierName = "Apex Wholesale",
                supplierPhone = "919876543210",
                paymentStatus = PurchasePaymentStatus.UNPAID.name,
                total = 50.0,
                amountPaid = 0.0,
                balanceDue = 50.0,
                createdAt = ts(200)
            ),
            Purchase(
                id = "p3",
                supplierName = "bharat traders",
                supplierPhone = "",
                paymentStatus = PurchasePaymentStatus.PAID.name,
                total = 75.0,
                amountPaid = 75.0,
                balanceDue = 0.0,
                createdAt = ts(150)
            )
        )

        val returns = listOf(
            PurchaseReturn(
                id = "r1",
                supplierName = "apex distributors",
                supplierPhone = "919876543210",
                reason = PurchaseReturnReason.DAMAGED.name,
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 30.0,
                createdAt = ts(250)
            ),
            PurchaseReturn(
                id = "r2",
                supplierName = "Bharat  Traders",
                supplierPhone = "",
                reason = PurchaseReturnReason.EXPIRED.name,
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 25.0,
                createdAt = ts(260)
            ),
            PurchaseReturn(
                id = "r3",
                supplierName = "Bharat Traders",
                supplierPhone = "",
                reason = PurchaseReturnReason.UNSOLD.name,
                settlementStatus = ReturnSettlementStatus.REFUNDED.name,
                total = 10.0,
                createdAt = ts(270)
            )
        )

        val ledgers = aggregateSupplierLedgers(purchases, returns)
        assertEquals(2, ledgers.size)

        val apex = ledgers.first { it.key == "919876543210" }
        assertEquals("apex distributors", apex.displayName)
        assertEquals(150.0, apex.totalPurchased, 0.001)
        assertEquals(40.0, apex.totalPaid, 0.001)
        assertEquals(110.0, apex.openPayable, 0.001)
        assertEquals(30.0, apex.totalReturns, 0.001)
        assertEquals(30.0, apex.pendingCredit, 0.001)
        assertEquals(80.0, apex.netBalance, 0.001)
        assertEquals(SupplierBalanceStatus.PAYABLE, apex.balanceStatus)
        assertEquals(2, apex.purchaseCount)
        assertEquals(1, apex.returnCount)

        val bharat = ledgers.first { it.displayName.equals("Bharat Traders", ignoreCase = true) }
        assertEquals(75.0, bharat.totalPurchased, 0.001)
        assertEquals(0.0, bharat.openPayable, 0.001)
        assertEquals(35.0, bharat.totalReturns, 0.001)
        assertEquals(25.0, bharat.pendingCredit, 0.001)
        assertEquals(-25.0, bharat.netBalance, 0.001)
        assertEquals(SupplierBalanceStatus.CREDIT, bharat.balanceStatus)
    }

    @Test
    fun exactDecimalNetBalanceClassifiesSettledCleanly() {
        val purchases = listOf(
            Purchase(
                id = "p1",
                supplierName = "Metro Supply",
                paymentStatus = PurchasePaymentStatus.UNPAID.name,
                total = 14.01,
                amountPaid = 0.0,
                balanceDue = 14.01,
                createdAt = ts(100)
            )
        )
        val returns = listOf(
            PurchaseReturn(
                id = "r1",
                supplierName = "Metro Supply",
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 10.0,
                createdAt = ts(110)
            ),
            PurchaseReturn(
                id = "r2",
                supplierName = "Metro Supply",
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 4.01,
                createdAt = ts(120)
            )
        )
        val metro = aggregateSupplierLedgers(purchases, returns).single()
        assertEquals(0.0, metro.netBalance, 0.0)
        assertEquals(SupplierBalanceStatus.SETTLED, metro.balanceStatus)
    }

    @Test
    fun filteringSortingAndStatementFormattingWorkCorrectly() {
        val purchases = listOf(
            Purchase(id = "p1", supplierName = "Zeta Goods", supplierPhone = "1112223333", total = 300.0, balanceDue = 10.0, paymentStatus = PurchasePaymentStatus.PARTIAL.name, createdAt = ts(100)),
            Purchase(id = "p2", supplierName = "Alpha Mart", supplierPhone = "4445556666", total = 100.0, balanceDue = 100.0, paymentStatus = PurchasePaymentStatus.UNPAID.name, createdAt = ts(300)),
            Purchase(id = "p3", supplierName = "Mid Corp", supplierPhone = "7778889999", total = 50.0, balanceDue = 0.0, paymentStatus = PurchasePaymentStatus.PAID.name, createdAt = ts(200))
        )
        val ledgers = aggregateSupplierLedgers(purchases, emptyList())

        val payable = filterAndSortSupplierLedgers(ledgers, "", SupplierLedgerFilter.PAYABLE, SupplierLedgerSort.HIGHEST_BALANCE)
        assertEquals(listOf("Alpha Mart", "Zeta Goods"), payable.map { it.displayName })

        val byPurchases = filterAndSortSupplierLedgers(ledgers, "", SupplierLedgerFilter.ALL, SupplierLedgerSort.TOTAL_PURCHASES)
        assertEquals(listOf("Zeta Goods", "Alpha Mart", "Mid Corp"), byPurchases.map { it.displayName })

        val byName = filterAndSortSupplierLedgers(ledgers, "", SupplierLedgerFilter.ALL, SupplierLedgerSort.NAME)
        assertEquals(listOf("Alpha Mart", "Mid Corp", "Zeta Goods"), byName.map { it.displayName })

        val searched = filterAndSortSupplierLedgers(ledgers, "5556", SupplierLedgerFilter.ALL, SupplierLedgerSort.RECENT)
        assertEquals(listOf("Alpha Mart"), searched.map { it.displayName })

        val statement = formatSupplierStatementText(
            payable.first(),
            BusinessSettings(businessName = "Ledgerly Store", currencySymbol = "$")
        )
        assertTrue(statement.contains("Ledgerly Store"))
        assertTrue(statement.contains("Alpha Mart"))
        assertTrue(statement.contains("Net Payable: $100.00"))
    }
}
