package com.example.ui.analytics

import com.example.data.Bill
import com.example.data.BillStatus
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

enum class SalesTimeRange(val days: Int, val label: String) {
    WEEK(7, "7D"),
    TWO_WEEKS(14, "14D"),
    MONTH(30, "30D")
}

enum class SalesChartType {
    AREA_LINE,
    BAR
}

data class DailySalesPoint(
    val dayStartMillis: Long,
    val shortLabel: String,
    val fullDateLabel: String,
    val paidTotal: Double,
    val pendingTotal: Double,
    val paidCount: Int,
    val pendingCount: Int
) {
    val combinedTotal: Double get() = paidTotal + pendingTotal
}

data class SalesTrendSummary(
    val range: SalesTimeRange,
    val points: List<DailySalesPoint>,
    val totalPaid: Double,
    val totalPending: Double,
    val priorPeriodPaid: Double,
    val paidDeltaPercent: Double?,
    val avgDailyPaid: Double,
    val avgDailyPending: Double,
    val peakPaidDay: DailySalesPoint?,
    val peakPendingDay: DailySalesPoint?,
    val peakCombinedDay: DailySalesPoint?
) {
    val hasAnySales: Boolean
        get() = points.any { it.paidCount > 0 || it.pendingCount > 0 }

    fun maxValueFor(showPaid: Boolean, showPending: Boolean): Double {
        var max = 0.0
        for (p in points) {
            if (showPaid && p.paidTotal > max) max = p.paidTotal
            if (showPending && p.pendingTotal > max) max = p.pendingTotal
        }
        return max
    }

    fun niceCeilingFor(showPaid: Boolean, showPending: Boolean): Double =
        computeNiceAxisCeiling(maxValueFor(showPaid, showPending))
}

private const val ONE_DAY_FALLBACK_MS = 86_400_000L

/**
 * Aggregates live [Bill] records into contiguous local calendar-day buckets for the selected
 * [range], excluding [BillStatus.DRAFT] invoices. Also computes the equal-length prior period
 * paid revenue so the UI can show a period-over-period delta badge without extra Firestore reads.
 */
fun aggregateSalesTrends(
    bills: List<Bill>,
    range: SalesTimeRange,
    nowMillis: Long = System.currentTimeMillis(),
    locale: Locale = Locale.getDefault()
): SalesTrendSummary {
    val todayCal = Calendar.getInstance().apply {
        timeInMillis = nowMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    val dayCount = range.days
    val shortFormatter = SimpleDateFormat(
        if (range == SalesTimeRange.WEEK) "EEE" else "M/d",
        locale
    )
    val fullFormatter = SimpleDateFormat("MMM d", locale)

    val dayKeys = LongArray(dayCount)
    val dayKeyToIndex = HashMap<Long, Int>(dayCount * 2)
    val paidTotals = DoubleArray(dayCount)
    val pendingTotals = DoubleArray(dayCount)
    val paidCounts = IntArray(dayCount)
    val pendingCounts = IntArray(dayCount)

    val cal = Calendar.getInstance()
    for (i in 0 until dayCount) {
        cal.timeInMillis = todayCal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, -(dayCount - 1 - i))
        normalizeToDayStart(cal)
        val startMs = cal.timeInMillis
        dayKeys[i] = startMs
        dayKeyToIndex[startMs] = i
    }

    val currentWindowStart = dayKeys.first()
    val tomorrowStart = Calendar.getInstance().apply {
        timeInMillis = todayCal.timeInMillis
        add(Calendar.DAY_OF_YEAR, 1)
        normalizeToDayStart(this)
    }.timeInMillis

    val priorWindowStart = Calendar.getInstance().apply {
        timeInMillis = currentWindowStart
        add(Calendar.DAY_OF_YEAR, -dayCount)
        normalizeToDayStart(this)
    }.timeInMillis

    var priorPeriodPaid = 0.0

    for (bill in bills) {
        val status = bill.billStatus
        if (status == BillStatus.DRAFT) continue

        val safeAmount = bill.total.takeIf { it.isFinite() && it >= 0.0 } ?: continue
        val rawMillis = bill.createdAt?.toDate()?.time ?: nowMillis
        if (rawMillis >= tomorrowStart || rawMillis < priorWindowStart) continue

        if (rawMillis < currentWindowStart) {
            if (status == BillStatus.PAID) {
                priorPeriodPaid += safeAmount
            }
            continue
        }

        cal.timeInMillis = rawMillis
        normalizeToDayStart(cal)
        val idx = dayKeyToIndex[cal.timeInMillis]
            ?: findFallbackIndex(dayKeys, rawMillis)
            ?: continue

        when (status) {
            BillStatus.PAID -> {
                paidTotals[idx] += safeAmount
                paidCounts[idx] += 1
            }
            BillStatus.PENDING -> {
                pendingTotals[idx] += safeAmount
                pendingCounts[idx] += 1
            }
            BillStatus.DRAFT -> Unit
        }
    }

    val points = List(dayCount) { i ->
        val date = Date(dayKeys[i])
        DailySalesPoint(
            dayStartMillis = dayKeys[i],
            shortLabel = shortFormatter.format(date),
            fullDateLabel = fullFormatter.format(date),
            paidTotal = paidTotals[i],
            pendingTotal = pendingTotals[i],
            paidCount = paidCounts[i],
            pendingCount = pendingCounts[i]
        )
    }

    val totalPaid = paidTotals.sum()
    val totalPending = pendingTotals.sum()
    val paidDeltaPercent = if (priorPeriodPaid > 0.0001) {
        ((totalPaid - priorPeriodPaid) / priorPeriodPaid) * 100.0
    } else {
        null
    }

    return SalesTrendSummary(
        range = range,
        points = points,
        totalPaid = totalPaid,
        totalPending = totalPending,
        priorPeriodPaid = priorPeriodPaid,
        paidDeltaPercent = paidDeltaPercent,
        avgDailyPaid = totalPaid / dayCount,
        avgDailyPending = totalPending / dayCount,
        peakPaidDay = points.filter { it.paidTotal > 0.0 }.maxByOrNull { it.paidTotal },
        peakPendingDay = points.filter { it.pendingTotal > 0.0 }.maxByOrNull { it.pendingTotal },
        peakCombinedDay = points.filter { it.combinedTotal > 0.0 }.maxByOrNull { it.combinedTotal }
    )
}

/**
 * Computes a clean Y-axis maximum divisible into 4 equal grid steps.
 */
fun computeNiceAxisCeiling(maxRawValue: Double): Double {
    if (!maxRawValue.isFinite() || maxRawValue <= 0.0) return 100.0
    val roughStep = maxRawValue / 4.0
    val magnitude = 10.0.pow(floor(log10(roughStep)))
    val normalized = roughStep / magnitude
    val niceFactor = when {
        normalized <= 1.0 -> 1.0
        normalized <= 2.0 -> 2.0
        normalized <= 2.5 -> 2.5
        normalized <= 5.0 -> 5.0
        else -> 10.0
    }
    return niceFactor * magnitude * 4.0
}

/**
 * Formats compact currency values for Y-axis ticks (e.g., $0, $500, $1.2K, $45K, $1.4M).
 */
fun formatCompactCurrency(amount: Double, symbol: String): String {
    val safe = amount.takeIf { it.isFinite() } ?: 0.0
    val absVal = abs(safe)
    val sign = if (safe < -0.0001) "-" else ""
    val body = when {
        absVal < 0.005 -> "0"
        absVal >= 1_000_000.0 -> compactDecimal(absVal / 1_000_000.0, "M")
        absVal >= 1_000.0 -> compactDecimal(absVal / 1_000.0, "K")
        absVal < 10.0 && abs(absVal - floor(absVal)) > 0.01 ->
            DecimalFormat("0.#").format(absVal)
        else -> DecimalFormat("#,##0").format(absVal)
    }
    return "$sign$symbol$body"
}

private fun compactDecimal(value: Double, suffix: String): String {
    val formatted = if (value >= 100.0 || abs(value - floor(value)) < 0.05) {
        DecimalFormat("#,##0").format(value)
    } else {
        DecimalFormat("0.#").format(value)
    }
    return "$formatted$suffix"
}

private fun normalizeToDayStart(cal: Calendar) {
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
}

/**
 * Handles rare DST edge transitions where subtracting 24h doesn't land exactly on dayKeys[i].
 */
private fun findFallbackIndex(dayKeys: LongArray, rawMillis: Long): Int? {
    for (i in dayKeys.indices.reversed()) {
        val start = dayKeys[i]
        val end = if (i + 1 < dayKeys.size) dayKeys[i + 1] else start + ONE_DAY_FALLBACK_MS + 3_600_000L
        if (rawMillis in start until end) return i
    }
    return null
}
