package com.example.ui.screens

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
import com.example.data.PurchaseReturn
import com.example.data.ReturnSettlementStatus
import com.example.data.roundMoneyAmount
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

enum class DayBookSource(val label: String) {
    SALE("Sale"),
    KHATA_PAYMENT("Khata"),
    PURCHASE("Purchase"),
    REFUND("Refund"),
    CASH_IN("Cash In"),
    EXPENSE("Expense"),
    CASH_OUT("Cash Out")
}

enum class DayBookFilter(val label: String) {
    ALL("All"),
    IN("Money In"),
    OUT("Money Out"),
    MANUAL("Manual")
}

data class DayBookRow(
    val id: String,
    val source: DayBookSource,
    val direction: CashDirection,
    val title: String,
    val subtitle: String,
    val amount: Double,
    val paymentMode: PaymentMode,
    val timestampMillis: Long,
    val isManual: Boolean = false,
    val sourceCashEntry: CashEntry? = null
)

data class PaymentModeSummary(
    val mode: PaymentMode,
    val inflow: Double = 0.0,
    val outflow: Double = 0.0,
    val count: Int = 0
) {
    val net: Double get() = roundMoneyAmount(inflow - outflow)
}

data class DayBookSummary(
    val dateKey: String,
    val totalIn: Double,
    val totalOut: Double,
    val netFlow: Double,
    val inCount: Int,
    val outCount: Int,
    val salesIn: Double,
    val khataIn: Double,
    val refundsIn: Double,
    val purchasesOut: Double,
    val manualIn: Double,
    val manualOut: Double,
    val byMode: Map<PaymentMode, PaymentModeSummary>,
    val rows: List<DayBookRow>
) {
    val totalCount: Int get() = rows.size
}

fun epochMillisToDateKey(
    epochMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault()
): String {
    val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
        this.timeZone = timeZone
    }
    return sdf.format(Date(epochMillis))
}

fun todayDateKey(
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): String = epochMillisToDateKey(nowMillis, timeZone)

fun dateKeyToStartMillis(
    dateKey: String,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val parts = dateKey.split("-")
    if (parts.size != 3) return 0L
    val year = parts[0].toIntOrNull() ?: return 0L
    val month = parts[1].toIntOrNull() ?: return 0L
    val day = parts[2].toIntOrNull() ?: return 0L
    val cal = Calendar.getInstance(timeZone).apply {
        set(Calendar.YEAR, year)
        set(Calendar.MONTH, month - 1)
        set(Calendar.DAY_OF_MONTH, day)
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

fun shiftDateKey(
    dateKey: String,
    daysDelta: Int,
    timeZone: TimeZone = TimeZone.getDefault()
): String {
    val startMillis = dateKeyToStartMillis(dateKey, timeZone)
    if (startMillis == 0L) return dateKey
    val cal = Calendar.getInstance(timeZone).apply {
        timeInMillis = startMillis
        add(Calendar.DAY_OF_MONTH, daysDelta)
    }
    return epochMillisToDateKey(cal.timeInMillis, timeZone)
}

fun formatDayBookDateLabel(
    dateKey: String,
    todayKey: String = todayDateKey(),
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault()
): String {
    if (dateKey == todayKey) return "Today"
    if (dateKey == shiftDateKey(todayKey, -1, timeZone)) return "Yesterday"
    val startMillis = dateKeyToStartMillis(dateKey, timeZone)
    if (startMillis == 0L) return dateKey
    val sdf = SimpleDateFormat("EEE, dd MMM", locale).apply {
        this.timeZone = timeZone
    }
    return sdf.format(Date(startMillis))
}

fun formatDayBookFullDate(
    dateKey: String,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault()
): String {
    val startMillis = dateKeyToStartMillis(dateKey, timeZone)
    if (startMillis == 0L) return dateKey
    val sdf = SimpleDateFormat("dd MMM yyyy", locale).apply {
        this.timeZone = timeZone
    }
    return sdf.format(Date(startMillis))
}

fun formatEntryTime(
    epochMillis: Long,
    timeZone: TimeZone = TimeZone.getDefault(),
    locale: Locale = Locale.getDefault()
): String {
    if (epochMillis <= 0L) return ""
    val sdf = SimpleDateFormat("hh:mm a", locale).apply {
        this.timeZone = timeZone
    }
    return sdf.format(Date(epochMillis))
}

/**
 * Pure-JVM aggregation engine that combines auto-derived cash movements from Bills, Khata
 * repayments, Purchases, and Refunded Debit Notes with manual cloud-synced CashEntries
 * for a single calendar day.
 */
fun buildDayBookSummary(
    dateKey: String,
    bills: List<Bill>,
    khataAccounts: List<KhataAccount>,
    khataEntries: List<KhataEntry>,
    purchases: List<Purchase>,
    purchaseReturns: List<PurchaseReturn>,
    cashEntries: List<CashEntry>,
    timeZone: TimeZone = TimeZone.getDefault()
): DayBookSummary {
    val rows = mutableListOf<DayBookRow>()
    val accountsById = khataAccounts.associateBy { it.id }

    var salesIn = 0.0
    var khataIn = 0.0
    var refundsIn = 0.0
    var purchasesOut = 0.0
    var manualIn = 0.0
    var manualOut = 0.0

    // 1. Sales / Bills (exclude held DRAFT bills & avoid double-counting Khata credit portions)
    bills.forEach { bill ->
        if (bill.billStatus == BillStatus.DRAFT) return@forEach

        val collectedAmount = when (bill.billStatus) {
            BillStatus.PAID -> if (bill.creditAmount > 0.005) bill.amountPaid else bill.total
            BillStatus.PENDING -> bill.amountPaid
            BillStatus.DRAFT -> 0.0
        }
        if (collectedAmount <= 0.005) return@forEach

        val eventMillis = when {
            bill.billStatus == BillStatus.PAID && bill.paidAt != null -> bill.paidAt.toDate().time
            bill.createdAt != null -> bill.createdAt.toDate().time
            bill.updatedAt != null -> bill.updatedAt.toDate().time
            else -> return@forEach
        }
        if (epochMillisToDateKey(eventMillis, timeZone) != dateKey) return@forEach

        val amt = roundMoneyAmount(collectedAmount)
        salesIn += amt
        val mode = bill.resolvedPaymentMode
        rows += DayBookRow(
            id = "bill_${bill.id.ifBlank { bill.invoiceNumber }}",
            source = DayBookSource.SALE,
            direction = CashDirection.IN,
            title = bill.customerName.ifBlank { "Walk-in Customer" },
            subtitle = if (bill.billStatus == BillStatus.PENDING) {
                "${bill.invoiceNumber} • Upfront"
            } else {
                bill.invoiceNumber
            },
            amount = amt,
            paymentMode = mode,
            timestampMillis = eventMillis
        )
    }

    // 2. Khata repayments & settlements (never include CREDIT entries since no cash moved)
    khataEntries.forEach { entry ->
        val type = entry.entryType
        if (type != KhataEntryType.PAYMENT && type != KhataEntryType.SETTLEMENT) return@forEach
        val eventMillis = entry.createdAt?.toDate()?.time ?: return@forEach
        if (epochMillisToDateKey(eventMillis, timeZone) != dateKey) return@forEach
        if (entry.amount <= 0.005) return@forEach

        val amt = roundMoneyAmount(entry.amount)
        khataIn += amt
        val customerName = accountsById[entry.customerId]?.customerName?.ifBlank { "Customer" } ?: "Customer"
        rows += DayBookRow(
            id = "khata_${entry.id.ifBlank { "${entry.customerId}_$eventMillis" }}",
            source = DayBookSource.KHATA_PAYMENT,
            direction = CashDirection.IN,
            title = customerName,
            subtitle = entry.note.ifBlank { type.label },
            amount = amt,
            paymentMode = entry.resolvedPaymentMode,
            timestampMillis = eventMillis
        )
    }

    // 3. Supplier Purchases (only actual amount paid counts as Cash Out)
    purchases.forEach { purchase ->
        if (purchase.amountPaid <= 0.005) return@forEach
        val eventMillis = purchase.createdAt?.toDate()?.time
            ?: purchase.updatedAt?.toDate()?.time
            ?: return@forEach
        if (epochMillisToDateKey(eventMillis, timeZone) != dateKey) return@forEach

        val amt = roundMoneyAmount(purchase.amountPaid)
        purchasesOut += amt
        val refLabel = purchase.invoiceNumber.ifBlank { purchase.status.label }
        rows += DayBookRow(
            id = "purchase_${purchase.id.ifBlank { refLabel }}",
            source = DayBookSource.PURCHASE,
            direction = CashDirection.OUT,
            title = purchase.supplierName.ifBlank { "Supplier" },
            subtitle = if (purchase.invoiceNumber.isNotBlank()) {
                "Bill ${purchase.invoiceNumber} • ${purchase.status.label}"
            } else {
                "Purchase • ${purchase.status.label}"
            },
            amount = amt,
            paymentMode = purchase.resolvedPaymentMode,
            timestampMillis = eventMillis
        )
    }

    // 4. Refunded Purchase Returns (Debit Notes)
    purchaseReturns.forEach { ret ->
        if (ret.status != ReturnSettlementStatus.REFUNDED) return@forEach
        if (ret.total <= 0.005) return@forEach
        val eventMillis = ret.updatedAt?.toDate()?.time
            ?: ret.createdAt?.toDate()?.time
            ?: return@forEach
        if (epochMillisToDateKey(eventMillis, timeZone) != dateKey) return@forEach

        val amt = roundMoneyAmount(ret.total)
        refundsIn += amt
        rows += DayBookRow(
            id = "return_${ret.id.ifBlank { ret.returnNumber }}",
            source = DayBookSource.REFUND,
            direction = CashDirection.IN,
            title = ret.supplierName.ifBlank { "Supplier Refund" },
            subtitle = ret.returnNumber.ifBlank { "Debit note refund" },
            amount = amt,
            paymentMode = ret.resolvedPaymentMode,
            timestampMillis = eventMillis
        )
    }

    // 5. Manual Cash In / Cash Out / Expense entries
    cashEntries.forEach { entry ->
        val createdMillis = entry.createdAt?.toDate()?.time ?: 0L
        val effectiveKey = entry.entryDateKey.ifBlank {
            if (createdMillis > 0L) epochMillisToDateKey(createdMillis, timeZone) else ""
        }
        if (effectiveKey != dateKey || entry.amount <= 0.005) return@forEach

        val dir = entry.cashDirection
        val cat = entry.cashCategory
        val amt = roundMoneyAmount(entry.amount)
        if (dir == CashDirection.IN) {
            manualIn += amt
        } else {
            manualOut += amt
        }

        val source = when {
            dir == CashDirection.IN -> DayBookSource.CASH_IN
            cat == CashCategory.WITHDRAWAL || cat == CashCategory.BANK_DEPOSIT -> DayBookSource.CASH_OUT
            else -> DayBookSource.EXPENSE
        }

        val sub = buildString {
            append(cat.label)
            if (entry.notes.isNotBlank()) {
                append(" • ")
                append(entry.notes.trim())
            }
        }

        rows += DayBookRow(
            id = "cash_${entry.id.ifBlank { "${entry.title}_$createdMillis" }}",
            source = source,
            direction = dir,
            title = entry.title.ifBlank { cat.label },
            subtitle = sub,
            amount = amt,
            paymentMode = entry.resolvedPaymentMode,
            timestampMillis = createdMillis,
            isManual = true,
            sourceCashEntry = entry
        )
    }

    val sortedRows = rows.sortedByDescending { it.timestampMillis }

    val modeAccum = PaymentMode.entries.associateWith { mode ->
        var inflow = 0.0
        var outflow = 0.0
        var count = 0
        sortedRows.forEach { row ->
            if (row.paymentMode == mode) {
                count++
                if (row.direction == CashDirection.IN) inflow += row.amount else outflow += row.amount
            }
        }
        PaymentModeSummary(
            mode = mode,
            inflow = roundMoneyAmount(inflow),
            outflow = roundMoneyAmount(outflow),
            count = count
        )
    }

    val totalIn = roundMoneyAmount(salesIn + khataIn + refundsIn + manualIn)
    val totalOut = roundMoneyAmount(purchasesOut + manualOut)
    val netFlow = roundMoneyAmount(totalIn - totalOut)

    return DayBookSummary(
        dateKey = dateKey,
        totalIn = totalIn,
        totalOut = totalOut,
        netFlow = netFlow,
        inCount = sortedRows.count { it.direction == CashDirection.IN },
        outCount = sortedRows.count { it.direction == CashDirection.OUT },
        salesIn = roundMoneyAmount(salesIn),
        khataIn = roundMoneyAmount(khataIn),
        refundsIn = roundMoneyAmount(refundsIn),
        purchasesOut = roundMoneyAmount(purchasesOut),
        manualIn = roundMoneyAmount(manualIn),
        manualOut = roundMoneyAmount(manualOut),
        byMode = modeAccum,
        rows = sortedRows
    )
}

fun filterDayBookRows(
    rows: List<DayBookRow>,
    typeFilter: DayBookFilter,
    modeFilter: PaymentMode?
): List<DayBookRow> = rows.filter { row ->
    val matchesType = when (typeFilter) {
        DayBookFilter.ALL -> true
        DayBookFilter.IN -> row.direction == CashDirection.IN
        DayBookFilter.OUT -> row.direction == CashDirection.OUT
        DayBookFilter.MANUAL -> row.isManual
    }
    val matchesMode = modeFilter == null || row.paymentMode == modeFilter
    matchesType && matchesMode
}

/**
 * Formats a concise, WhatsApp-ready end-of-day Day Book closing summary.
 */
fun buildDayBookWhatsAppSummary(
    businessName: String,
    summary: DayBookSummary,
    formatMoney: (Double) -> String,
    closingNote: String = "",
    timeZone: TimeZone = TimeZone.getDefault()
): String {
    val store = businessName.trim().ifEmpty { "Ledgerly Store" }
    val fullDate = formatDayBookFullDate(summary.dateKey, timeZone)
    val cash = summary.byMode[PaymentMode.CASH] ?: PaymentModeSummary(PaymentMode.CASH)
    val upi = summary.byMode[PaymentMode.UPI] ?: PaymentModeSummary(PaymentMode.UPI)
    val card = summary.byMode[PaymentMode.CARD] ?: PaymentModeSummary(PaymentMode.CARD)
    val netPrefix = if (summary.netFlow >= 0) "+" else "-"
    val absNet = kotlin.math.abs(summary.netFlow)

    return buildString {
        appendLine("*$store — Day Book Summary*")
        appendLine("Date: $fullDate")
        appendLine()
        appendLine("Money In: ${formatMoney(summary.totalIn)} (${summary.inCount} entries)")
        appendLine("Money Out: ${formatMoney(summary.totalOut)} (${summary.outCount} entries)")
        appendLine("*Net Cash Flow: $netPrefix${formatMoney(absNet)}*")
        appendLine()
        appendLine("*By Payment Mode*")
        appendLine("• Cash: ${formatMoney(cash.net)} (In ${formatMoney(cash.inflow)} / Out ${formatMoney(cash.outflow)})")
        appendLine("• UPI: ${formatMoney(upi.net)} (In ${formatMoney(upi.inflow)} / Out ${formatMoney(upi.outflow)})")
        appendLine("• Card: ${formatMoney(card.net)} (In ${formatMoney(card.inflow)} / Out ${formatMoney(card.outflow)})")
        appendLine()
        appendLine("*Breakdown*")
        appendLine("• Sales Collected: ${formatMoney(summary.salesIn)}")
        if (summary.khataIn > 0.005) appendLine("• Khata Received: ${formatMoney(summary.khataIn)}")
        if (summary.refundsIn > 0.005) appendLine("• Supplier Refunds: ${formatMoney(summary.refundsIn)}")
        if (summary.manualIn > 0.005) appendLine("• Manual Cash In: ${formatMoney(summary.manualIn)}")
        if (summary.purchasesOut > 0.005) appendLine("• Supplier Payments: ${formatMoney(summary.purchasesOut)}")
        if (summary.manualOut > 0.005) appendLine("• Expenses / Cash Out: ${formatMoney(summary.manualOut)}")
        val trimmedNote = closingNote.trim()
        if (trimmedNote.isNotEmpty()) {
            appendLine()
            appendLine("Note: $trimmedNote")
        }
    }.trimEnd()
}
