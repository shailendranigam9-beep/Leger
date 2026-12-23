package com.example

import com.example.data.BusinessSettings
import com.example.data.Purchase
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.ui.screens.StatementDatePreset
import com.example.ui.screens.StatementExportFormat
import com.example.ui.screens.SupplierBalanceStatus
import com.example.ui.screens.aggregateSupplierLedgers
import com.example.ui.screens.buildSupplierStatementReport
import com.example.ui.screens.escapeCsvText
import com.example.ui.screens.formatStatementReportPlainText
import com.example.ui.screens.formatSupplierStatementCsv
import com.example.ui.screens.resolveStatementDateRange
import com.example.ui.screens.sanitizeStatementFileName
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class SupplierStatementReportTest {

    private fun utcDate(year: Int, monthZeroBased: Int, day: Int, hour: Int = 12): Long {
        return Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
            clear()
            set(year, monthZeroBased, day, hour, 0, 0)
        }.timeInMillis
    }

    private fun tsAt(millis: Long): Timestamp = Timestamp(Date(millis))

    @Test
    fun buildsExactChronologicalRunningBalancesWithBigDecimal() {
        val t1 = utcDate(2026, Calendar.NOVEMBER, 1)
        val t2 = utcDate(2026, Calendar.NOVEMBER, 10)
        val t3 = utcDate(2026, Calendar.NOVEMBER, 20)
        val t4 = utcDate(2026, Calendar.DECEMBER, 5)
        val t5 = utcDate(2026, Calendar.DECEMBER, 10)

        val purchases = listOf(
            Purchase(
                id = "p1",
                supplierName = "Apex Supply",
                invoiceNumber = "INV-01",
                paymentStatus = PurchasePaymentStatus.PARTIAL.name,
                total = 100.0,
                amountPaid = 40.0,
                balanceDue = 60.0,
                createdAt = tsAt(t1)
            ),
            Purchase(
                id = "p2",
                supplierName = "Apex Supply",
                invoiceNumber = "INV-02",
                paymentStatus = PurchasePaymentStatus.PAID.name,
                total = 50.0,
                amountPaid = 50.0,
                balanceDue = 0.0,
                createdAt = tsAt(t2)
            ),
            Purchase(
                id = "p3",
                supplierName = "Apex Supply",
                invoiceNumber = "INV-03",
                paymentStatus = PurchasePaymentStatus.UNPAID.name,
                total = 14.01,
                amountPaid = 0.0,
                balanceDue = 14.01,
                createdAt = tsAt(t4)
            )
        )
        val returns = listOf(
            PurchaseReturn(
                id = "r1",
                supplierName = "Apex Supply",
                returnNumber = "DN-01",
                reason = PurchaseReturnReason.DAMAGED.name,
                settlementStatus = ReturnSettlementStatus.PENDING_CREDIT.name,
                total = 20.0,
                createdAt = tsAt(t3)
            ),
            PurchaseReturn(
                id = "r2",
                supplierName = "Apex Supply",
                returnNumber = "DN-02",
                reason = PurchaseReturnReason.UNSOLD.name,
                settlementStatus = ReturnSettlementStatus.REFUNDED.name,
                total = 15.0,
                createdAt = tsAt(t5)
            )
        )

        val supplier = aggregateSupplierLedgers(purchases, returns).single()
        val settings = BusinessSettings(businessName = "Ledgerly Mart", currencySymbol = "₹")
        val allTime = resolveStatementDateRange(StatementDatePreset.ALL_TIME, nowMillis = t5)
        val report = buildSupplierStatementReport(supplier, settings, allTime, generatedAtMillis = t5, locale = Locale.US)

        assertEquals(5, report.totalTransactions)
        assertEquals(3, report.purchaseCount)
        assertEquals(2, report.returnCount)
        assertEquals(164.01, report.totalPurchased, 0.001)
        assertEquals(90.0, report.totalPaid, 0.001)
        assertEquals(74.01, report.openPayable, 0.001)
        assertEquals(35.0, report.totalReturns, 0.001)
        assertEquals(20.0, report.pendingCredit, 0.001)
        assertEquals(54.01, report.netBalance, 0.001)
        assertEquals(SupplierBalanceStatus.PAYABLE, report.balanceStatus)

        // Running balance progression: +60 -> +60 (paid) -> +40 (pending DN) -> +54.01 (unpaid) -> +54.01 (refunded)
        assertEquals(listOf(60.0, 60.0, 40.0, 54.01, 54.01), report.rows.map { it.runningNet })
        assertEquals(report.netBalance, report.rows.last().runningNet, 0.0)
    }

    @Test
    fun filtersByThisMonthAndCustomUtcPickerRangeInclusively() {
        val tz = TimeZone.getTimeZone("America/Los_Angeles")
        val nov25 = utcDate(2026, Calendar.NOVEMBER, 25, 20)
        val dec1 = utcDate(2026, Calendar.DECEMBER, 1, 8)
        val dec15 = utcDate(2026, Calendar.DECEMBER, 15, 23)
        val dec21 = utcDate(2026, Calendar.DECEMBER, 21, 18)

        val purchases = listOf(
            Purchase(id = "p1", supplierName = "Metro", invoiceNumber = "N1", total = 100.0, balanceDue = 100.0, paymentStatus = PurchasePaymentStatus.UNPAID.name, createdAt = tsAt(nov25)),
            Purchase(id = "p2", supplierName = "Metro", invoiceNumber = "D1", total = 40.0, balanceDue = 40.0, paymentStatus = PurchasePaymentStatus.UNPAID.name, createdAt = tsAt(dec1)),
            Purchase(id = "p3", supplierName = "Metro", invoiceNumber = "D15", total = 60.0, balanceDue = 60.0, paymentStatus = PurchasePaymentStatus.UNPAID.name, createdAt = tsAt(dec15))
        )
        val supplier = aggregateSupplierLedgers(purchases, emptyList()).single()
        val settings = BusinessSettings(businessName = "Test Shop", currencySymbol = "$")

        val thisMonth = resolveStatementDateRange(StatementDatePreset.THIS_MONTH, nowMillis = dec21, timeZone = tz)
        val monthReport = buildSupplierStatementReport(supplier, settings, thisMonth, generatedAtMillis = dec21, locale = Locale.US)
        assertEquals(listOf("D1", "D15"), monthReport.rows.map { it.reference })
        assertEquals(100.0, monthReport.netBalance, 0.001)

        // Custom picker midnight UTC for Dec 1 only should still match D1 in PST!
        val dec1PickerUtc = utcDate(2026, Calendar.DECEMBER, 1, 0)
        val customRange = resolveStatementDateRange(
            StatementDatePreset.CUSTOM,
            customStartUtcMillis = dec1PickerUtc,
            customEndUtcMillis = dec1PickerUtc,
            timeZone = tz
        )
        val customReport = buildSupplierStatementReport(supplier, settings, customRange, generatedAtMillis = dec21, locale = Locale.US)
        assertEquals(listOf("D1"), customReport.rows.map { it.reference })
        assertEquals(40.0, customReport.netBalance, 0.001)
    }

    @Test
    fun formatsCsvWithBomFormulaNeutralizationAndRfc4180Quoting() {
        assertEquals("\"'=SUM(A1:A2)\"", escapeCsvText("=SUM(A1:A2)").let { if (it.startsWith("\"")) it else "\"$it\"" })
        assertEquals("'=CMD()", escapeCsvText("=CMD()"))
        assertEquals("'+123", escapeCsvText("+123"))
        assertEquals("\"'@bad,note\"", escapeCsvText("@bad,note"))
        assertEquals("\"Quoted \"\"value\"\"\"", escapeCsvText("Quoted \"value\""))

        val t1 = utcDate(2026, Calendar.DECEMBER, 10)
        val purchases = listOf(
            Purchase(
                id = "p1",
                supplierName = "Sharma, Bros & Co.",
                supplierPhone = "+91 98765",
                invoiceNumber = "INV-99",
                paymentStatus = PurchasePaymentStatus.UNPAID.name,
                total = 250.5,
                amountPaid = 0.0,
                balanceDue = 250.5,
                notes = "=urgent, check box",
                createdAt = tsAt(t1)
            )
        )
        val supplier = aggregateSupplierLedgers(purchases, emptyList()).single()
        val settings = BusinessSettings(businessName = "Ledgerly Store", currencySymbol = "₹")
        val report = buildSupplierStatementReport(
            supplier,
            settings,
            resolveStatementDateRange(StatementDatePreset.ALL_TIME, nowMillis = t1),
            generatedAtMillis = t1,
            locale = Locale.US
        )
        val csv = formatSupplierStatementCsv(report)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("\"Sharma, Bros & Co.\""))
        assertTrue(csv.contains("\"'+91 98765\"") || csv.contains("'+91 98765"))
        assertTrue(csv.contains("\"'=urgent, check box\""))
        assertTrue(csv.contains("250.50"))
        assertTrue(csv.contains("Net Outstanding Balance,250.50,Payable"))

        val plain = formatStatementReportPlainText(report)
        assertTrue(plain.contains("Ledgerly Store"))
        assertTrue(plain.contains("Period: All time"))
        assertTrue(plain.contains("INV-99"))
        assertFalse(plain.contains("\uFEFF"))
    }

    @Test
    fun sanitizesExportFileNamesSafely() {
        val millis = utcDate(2026, Calendar.DECEMBER, 21)
        val pdfName = sanitizeStatementFileName("Apex / Distributors #1!", StatementExportFormat.PDF, millis)
        val csvName = sanitizeStatementFileName("   ", StatementExportFormat.CSV, millis)
        assertEquals("Apex_Distributors_1_Statement_2026-12-21.pdf", pdfName)
        assertEquals("Supplier_Statement_2026-12-21.csv", csvName)
    }
}
