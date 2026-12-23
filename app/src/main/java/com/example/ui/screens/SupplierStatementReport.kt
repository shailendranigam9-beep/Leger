package com.example.ui.screens

import com.example.data.BusinessSettings
import com.example.util.formatCurrency
import com.example.util.formatShortDate
import com.google.firebase.Timestamp
import java.math.BigDecimal
import java.math.RoundingMode
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

enum class StatementExportFormat(val extension: String, val mimeType: String, val label: String) {
    PDF("pdf", "application/pdf", "PDF"),
    CSV("csv", "text/csv", "CSV")
}

enum class StatementDatePreset(val label: String) {
    ALL_TIME("All time"),
    THIS_MONTH("This month"),
    LAST_30_DAYS("Last 30 days"),
    LAST_90_DAYS("Last 90 days"),
    CUSTOM("Custom")
}

data class StatementDateRange(
    val preset: StatementDatePreset,
    val startMillis: Long?,
    val endMillis: Long?
)

data class SupplierStatementRow(
    val sortMillis: Long,
    val date: Timestamp?,
    val typeLabel: String,
    val isReturn: Boolean,
    val reference: String,
    val statusLabel: String,
    val billAmount: Double,
    val paidAmount: Double,
    val returnAmount: Double,
    val openEffect: Double,
    val runningNet: Double,
    val notes: String
)

data class SupplierStatementReport(
    val businessName: String,
    val businessUpiId: String,
    val currencySymbol: String,
    val supplierName: String,
    val supplierPhone: String,
    val periodLabel: String,
    val generatedAtMillis: Long,
    val purchaseCount: Int,
    val returnCount: Int,
    val totalPurchased: Double,
    val totalPaid: Double,
    val openPayable: Double,
    val totalReturns: Double,
    val pendingCredit: Double,
    val netBalance: Double,
    val rows: List<SupplierStatementRow>
) {
    val balanceStatus: SupplierBalanceStatus
        get() = when {
            netBalance > 0.005 -> SupplierBalanceStatus.PAYABLE
            netBalance < -0.005 -> SupplierBalanceStatus.CREDIT
            else -> SupplierBalanceStatus.SETTLED
        }

    val totalTransactions: Int
        get() = rows.size
}

private fun bd(value: Double): BigDecimal =
    if (!value.isFinite()) BigDecimal.ZERO else BigDecimal.valueOf(value)

private fun BigDecimal.round2(): Double =
    setScale(2, RoundingMode.HALF_UP).toDouble()

private fun startOfLocalDay(cal: Calendar): Long {
    val copy = cal.clone() as Calendar
    copy.set(Calendar.HOUR_OF_DAY, 0)
    copy.set(Calendar.MINUTE, 0)
    copy.set(Calendar.SECOND, 0)
    copy.set(Calendar.MILLISECOND, 0)
    return copy.timeInMillis
}

private fun endOfLocalDay(cal: Calendar): Long {
    val copy = cal.clone() as Calendar
    copy.set(Calendar.HOUR_OF_DAY, 23)
    copy.set(Calendar.MINUTE, 59)
    copy.set(Calendar.SECOND, 59)
    copy.set(Calendar.MILLISECOND, 999)
    return copy.timeInMillis
}

/**
 * Converts a UTC day-midnight millis value returned by Material 3 DateRangePicker
 * into local start-of-day or end-of-day millis so edge-day transactions are never dropped.
 */
fun utcPickerDateToLocalMillis(
    utcMillis: Long,
    endOfDay: Boolean,
    timeZone: TimeZone = TimeZone.getDefault()
): Long {
    val utcCal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply {
        timeInMillis = utcMillis
    }
    val localCal = Calendar.getInstance(timeZone).apply {
        clear()
        set(
            utcCal.get(Calendar.YEAR),
            utcCal.get(Calendar.MONTH),
            utcCal.get(Calendar.DAY_OF_MONTH)
        )
    }
    return if (endOfDay) endOfLocalDay(localCal) else startOfLocalDay(localCal)
}

fun resolveStatementDateRange(
    preset: StatementDatePreset,
    customStartUtcMillis: Long? = null,
    customEndUtcMillis: Long? = null,
    nowMillis: Long = System.currentTimeMillis(),
    timeZone: TimeZone = TimeZone.getDefault()
): StatementDateRange {
    val nowCal = Calendar.getInstance(timeZone).apply { timeInMillis = nowMillis }
    return when (preset) {
        StatementDatePreset.ALL_TIME -> StatementDateRange(preset, null, null)
        StatementDatePreset.THIS_MONTH -> {
            val startCal = (nowCal.clone() as Calendar).apply {
                set(Calendar.DAY_OF_MONTH, 1)
            }
            StatementDateRange(preset, startOfLocalDay(startCal), endOfLocalDay(nowCal))
        }
        StatementDatePreset.LAST_30_DAYS -> {
            val startCal = (nowCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -29)
            }
            StatementDateRange(preset, startOfLocalDay(startCal), endOfLocalDay(nowCal))
        }
        StatementDatePreset.LAST_90_DAYS -> {
            val startCal = (nowCal.clone() as Calendar).apply {
                add(Calendar.DAY_OF_YEAR, -89)
            }
            StatementDateRange(preset, startOfLocalDay(startCal), endOfLocalDay(nowCal))
        }
        StatementDatePreset.CUSTOM -> {
            val start = customStartUtcMillis?.let { utcPickerDateToLocalMillis(it, endOfDay = false, timeZone = timeZone) }
            val endRaw = customEndUtcMillis ?: customStartUtcMillis
            val end = endRaw?.let { utcPickerDateToLocalMillis(it, endOfDay = true, timeZone = timeZone) }
            if (start != null && end != null && start > end) {
                StatementDateRange(preset, end, start)
            } else {
                StatementDateRange(preset, start, end)
            }
        }
    }
}

fun formatStatementPeriodLabel(
    dateRange: StatementDateRange,
    locale: Locale = Locale.getDefault()
): String {
    if (dateRange.preset == StatementDatePreset.ALL_TIME ||
        (dateRange.startMillis == null && dateRange.endMillis == null)
    ) {
        return "All time"
    }
    val fmt = SimpleDateFormat("MMM d, yyyy", locale)
    val startStr = dateRange.startMillis?.let { fmt.format(Date(it)) }
    val endStr = dateRange.endMillis?.let { fmt.format(Date(it)) }
    val span = when {
        startStr != null && endStr != null && startStr == endStr -> startStr
        startStr != null && endStr != null -> "$startStr – $endStr"
        startStr != null -> "From $startStr"
        endStr != null -> "Up to $endStr"
        else -> "All time"
    }
    return if (dateRange.preset == StatementDatePreset.CUSTOM) span else "${dateRange.preset.label} ($span)"
}

private data class RawEntry(
    val sortMillis: Long,
    val tieOrder: Int,
    val date: Timestamp?,
    val typeLabel: String,
    val isReturn: Boolean,
    val reference: String,
    val statusLabel: String,
    val billAmount: BigDecimal,
    val paidAmount: BigDecimal,
    val returnAmount: BigDecimal,
    val openEffect: BigDecimal,
    val notes: String
)

fun buildSupplierStatementReport(
    supplier: SupplierLedgerSummary,
    settings: BusinessSettings,
    dateRange: StatementDateRange,
    generatedAtMillis: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault()
): SupplierStatementReport {
    fun inRange(ts: Timestamp?): Boolean {
        val start = dateRange.startMillis
        val end = dateRange.endMillis
        if (start == null && end == null) return true
        val millis = ts?.toDate()?.time ?: return false
        if (start != null && millis < start) return false
        if (end != null && millis > end) return false
        return true
    }

    val filteredPurchases = supplier.purchases.filter { inRange(it.createdAt) }
    val filteredReturns = supplier.returns.filter { inRange(it.createdAt) }

    var totalPurchased = BigDecimal.ZERO
    var totalPaid = BigDecimal.ZERO
    var openPayable = BigDecimal.ZERO
    var totalReturns = BigDecimal.ZERO
    var pendingCredit = BigDecimal.ZERO

    val rawEntries = mutableListOf<RawEntry>()

    filteredPurchases.forEach { purchase ->
        val bill = bd(purchase.total)
        val paid = bd(purchase.amountPaid)
        val open = if (purchase.isOpenPayable) bd(purchase.balanceDue) else BigDecimal.ZERO
        totalPurchased = totalPurchased.add(bill)
        totalPaid = totalPaid.add(paid)
        openPayable = openPayable.add(open)

        rawEntries.add(
            RawEntry(
                sortMillis = purchase.createdAt?.toDate()?.time ?: 0L,
                tieOrder = 0,
                date = purchase.createdAt,
                typeLabel = "Purchase",
                isReturn = false,
                reference = purchase.invoiceNumber.ifBlank { "Bill" },
                statusLabel = purchase.status.label,
                billAmount = bill,
                paidAmount = paid,
                returnAmount = BigDecimal.ZERO,
                openEffect = open,
                notes = purchase.notes.trim()
            )
        )
    }

    filteredReturns.forEach { ret ->
        val retTotal = bd(ret.total)
        val open = if (ret.isPendingCredit) retTotal.negate() else BigDecimal.ZERO
        totalReturns = totalReturns.add(retTotal)
        if (ret.isPendingCredit) {
            pendingCredit = pendingCredit.add(retTotal)
        }

        val noteText = buildString {
            append(ret.returnReason.label)
            if (ret.notes.isNotBlank()) {
                append(" - ")
                append(ret.notes.trim())
            }
        }

        rawEntries.add(
            RawEntry(
                sortMillis = ret.createdAt?.toDate()?.time ?: 0L,
                tieOrder = 1,
                date = ret.createdAt,
                typeLabel = "Debit Note",
                isReturn = true,
                reference = ret.returnNumber.ifBlank { "Return" },
                statusLabel = ret.status.label,
                billAmount = BigDecimal.ZERO,
                paidAmount = BigDecimal.ZERO,
                returnAmount = retTotal,
                openEffect = open,
                notes = noteText
            )
        )
    }

    val chronological = rawEntries.sortedWith(
        compareBy<RawEntry> { it.sortMillis }
            .thenBy { it.tieOrder }
            .thenBy { it.reference }
    )

    var running = BigDecimal.ZERO
    val rows = chronological.map { entry ->
        running = running.add(entry.openEffect)
        val runningRounded = running.round2()
        SupplierStatementRow(
            sortMillis = entry.sortMillis,
            date = entry.date,
            typeLabel = entry.typeLabel,
            isReturn = entry.isReturn,
            reference = entry.reference,
            statusLabel = entry.statusLabel,
            billAmount = entry.billAmount.round2(),
            paidAmount = entry.paidAmount.round2(),
            returnAmount = entry.returnAmount.round2(),
            openEffect = entry.openEffect.round2(),
            runningNet = if (abs(runningRounded) < 0.005) 0.0 else runningRounded,
            notes = entry.notes
        )
    }

    val netRounded = openPayable.subtract(pendingCredit).round2()
    val normalizedNet = if (abs(netRounded) < 0.005) 0.0 else netRounded

    return SupplierStatementReport(
        businessName = settings.businessName.ifBlank { "Ledgerly" },
        businessUpiId = settings.upiId.trim(),
        currencySymbol = settings.currencySymbol,
        supplierName = supplier.displayName,
        supplierPhone = supplier.phone.trim(),
        periodLabel = formatStatementPeriodLabel(dateRange, locale),
        generatedAtMillis = generatedAtMillis,
        purchaseCount = filteredPurchases.size,
        returnCount = filteredReturns.size,
        totalPurchased = totalPurchased.round2(),
        totalPaid = totalPaid.round2(),
        openPayable = openPayable.round2(),
        totalReturns = totalReturns.round2(),
        pendingCredit = pendingCredit.round2(),
        netBalance = normalizedNet,
        rows = rows
    )
}

/**
 * Escapes text cells per RFC 4180 and neutralizes leading spreadsheet formula characters
 * so values like "=SUM(...)" or "+123" in supplier names/notes stay safe literal text.
 */
fun escapeCsvText(raw: String): String {
    val sanitized = if (raw.isNotEmpty() && raw[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
        "'$raw"
    } else {
        raw
    }
    val needsQuotes = sanitized.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
    return if (needsQuotes) {
        "\"${sanitized.replace("\"", "\"\"")}\""
    } else {
        sanitized
    }
}

private fun formatCsvMoney(amount: Double): String {
    val symbols = DecimalFormatSymbols(Locale.US)
    val df = DecimalFormat("0.00", symbols)
    val normalized = if (abs(amount) < 0.005) 0.0 else amount
    return df.format(normalized)
}

private fun csvRow(vararg cells: String): String = cells.joinToString(",")

/**
 * Builds UTF-8 CSV content prefixed with BOM (\uFEFF) so Excel preserves currency symbols accurately.
 */
fun formatSupplierStatementCsv(report: SupplierStatementReport): String {
    val dateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    val generatedFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
    val netStatus = when (report.balanceStatus) {
        SupplierBalanceStatus.PAYABLE -> "Payable"
        SupplierBalanceStatus.CREDIT -> "Credit Owed"
        SupplierBalanceStatus.SETTLED -> "Settled"
    }

    return buildString {
        append('\uFEFF')
        appendLine(csvRow(escapeCsvText("Business"), escapeCsvText(report.businessName)))
        if (report.businessUpiId.isNotBlank()) {
            appendLine(csvRow(escapeCsvText("UPI ID"), escapeCsvText(report.businessUpiId)))
        }
        appendLine(csvRow(escapeCsvText("Supplier"), escapeCsvText(report.supplierName)))
        if (report.supplierPhone.isNotBlank()) {
            appendLine(csvRow(escapeCsvText("Supplier Phone"), escapeCsvText(report.supplierPhone)))
        }
        appendLine(csvRow(escapeCsvText("Statement Period"), escapeCsvText(report.periodLabel)))
        appendLine(csvRow(escapeCsvText("Currency"), escapeCsvText(report.currencySymbol)))
        appendLine(csvRow(escapeCsvText("Generated At"), escapeCsvText(generatedFmt.format(Date(report.generatedAtMillis)))))
        appendLine()

        appendLine(csvRow(escapeCsvText("Summary Metric"), escapeCsvText("Amount (${report.currencySymbol})"), escapeCsvText("Count / Status")))
        appendLine(csvRow(escapeCsvText("Total Purchased"), formatCsvMoney(report.totalPurchased), report.purchaseCount.toString()))
        appendLine(csvRow(escapeCsvText("Total Paid"), formatCsvMoney(report.totalPaid), ""))
        appendLine(csvRow(escapeCsvText("Open Unpaid Bills"), formatCsvMoney(report.openPayable), ""))
        appendLine(csvRow(escapeCsvText("Total Returns"), formatCsvMoney(report.totalReturns), report.returnCount.toString()))
        appendLine(csvRow(escapeCsvText("Pending Debit Notes"), formatCsvMoney(report.pendingCredit), ""))
        appendLine(csvRow(escapeCsvText("Net Outstanding Balance"), formatCsvMoney(report.netBalance), escapeCsvText(netStatus)))
        appendLine()

        appendLine(
            csvRow(
                escapeCsvText("Date"),
                escapeCsvText("Type"),
                escapeCsvText("Reference"),
                escapeCsvText("Status"),
                escapeCsvText("Bill Amount"),
                escapeCsvText("Paid Amount"),
                escapeCsvText("Return Amount"),
                escapeCsvText("Balance Impact"),
                escapeCsvText("Running Net"),
                escapeCsvText("Notes")
            )
        )

        report.rows.forEach { row ->
            val dateStr = row.date?.toDate()?.let { dateFmt.format(it) } ?: ""
            appendLine(
                csvRow(
                    escapeCsvText(dateStr),
                    escapeCsvText(row.typeLabel),
                    escapeCsvText(row.reference),
                    escapeCsvText(row.statusLabel),
                    formatCsvMoney(row.billAmount),
                    formatCsvMoney(row.paidAmount),
                    formatCsvMoney(row.returnAmount),
                    formatCsvMoney(row.openEffect),
                    formatCsvMoney(row.runningNet),
                    escapeCsvText(row.notes)
                )
            )
        }
    }
}

fun formatStatementReportPlainText(report: SupplierStatementReport): String {
    val c = report.currencySymbol
    val netLabel = when (report.balanceStatus) {
        SupplierBalanceStatus.PAYABLE -> "Net Payable: ${formatCurrency(report.netBalance, c)}"
        SupplierBalanceStatus.CREDIT -> "Net Credit Owed: ${formatCurrency(-report.netBalance, c)}"
        SupplierBalanceStatus.SETTLED -> "Net Balance: Settled (${formatCurrency(0.0, c)})"
    }
    return buildString {
        appendLine("${report.businessName} — Supplier Ledger Statement")
        appendLine("Supplier: ${report.supplierName}")
        if (report.supplierPhone.isNotBlank()) appendLine("Phone: ${report.supplierPhone}")
        appendLine("Period: ${report.periodLabel}")
        appendLine("----------------")
        appendLine("Total Purchased (${report.purchaseCount}): ${formatCurrency(report.totalPurchased, c)}")
        appendLine("Total Paid: ${formatCurrency(report.totalPaid, c)}")
        appendLine("Open Unpaid Bills: ${formatCurrency(report.openPayable, c)}")
        appendLine("Total Returns (${report.returnCount}): ${formatCurrency(report.totalReturns, c)}")
        appendLine("Pending Debit Notes: ${formatCurrency(report.pendingCredit, c)}")
        appendLine("----------------")
        appendLine(netLabel)
        if (report.rows.isNotEmpty()) {
            appendLine()
            appendLine("Transactions (${report.rows.size}):")
            report.rows.forEach { row ->
                val datePart = row.date?.let { formatShortDate(it) } ?: "—"
                val amtPart = if (row.isReturn) "-${formatCurrency(row.returnAmount, c)}"
                else formatCurrency(row.billAmount, c)
                appendLine("• $datePart | ${row.typeLabel} ${row.reference} (${row.statusLabel}) $amtPart")
            }
        }
    }.trim()
}

fun sanitizeStatementFileName(
    supplierName: String,
    format: StatementExportFormat,
    generatedAtMillis: Long = System.currentTimeMillis()
): String {
    val slug = supplierName
        .trim()
        .replace(Regex("[^A-Za-z0-9]+"), "_")
        .trim('_')
        .take(40)
        .ifEmpty { "Supplier" }
    val datePart = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(generatedAtMillis))
    return "${slug}_Statement_${datePart}.${format.extension}"
}
