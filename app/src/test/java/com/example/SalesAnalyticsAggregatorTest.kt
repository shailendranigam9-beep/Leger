package com.example

import com.example.data.Bill
import com.example.data.BillStatus
import com.example.ui.analytics.SalesTimeRange
import com.example.ui.analytics.aggregateSalesTrends
import com.example.ui.analytics.computeNiceAxisCeiling
import com.example.ui.analytics.formatCompactCurrency
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date
import java.util.Locale

class SalesAnalyticsAggregatorTest {

    private fun localDayMillis(daysAgo: Int, base: Calendar): Long {
        val c = base.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, -daysAgo)
        c.set(Calendar.HOUR_OF_DAY, 12)
        c.set(Calendar.MINUTE, 0)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        return c.timeInMillis
    }

    private fun billAt(status: BillStatus, total: Double, millis: Long): Bill = Bill(
        status = status.name,
        total = total,
        createdAt = Timestamp(Date(millis))
    )

    @Test
    fun aggregateExcludesDraftsAndBucketsPaidVsPending() {
        val base = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 14)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val bills = listOf(
            billAt(BillStatus.PAID, 150.0, localDayMillis(0, base)),
            billAt(BillStatus.PAID, 50.0, localDayMillis(0, base)),
            billAt(BillStatus.PENDING, 80.0, localDayMillis(1, base)),
            billAt(BillStatus.DRAFT, 999.0, localDayMillis(0, base)),
            // Prior 7D period (8 days ago) for delta calculation
            billAt(BillStatus.PAID, 100.0, localDayMillis(8, base))
        )

        val summary = aggregateSalesTrends(
            bills = bills,
            range = SalesTimeRange.WEEK,
            nowMillis = base.timeInMillis,
            locale = Locale.US
        )

        assertEquals(7, summary.points.size)
        assertEquals(200.0, summary.totalPaid, 0.001)
        assertEquals(80.0, summary.totalPending, 0.001)
        assertEquals(100.0, summary.priorPeriodPaid, 0.001)
        assertEquals(100.0, summary.paidDeltaPercent ?: 0.0, 0.001)

        val todayPoint = summary.points.last()
        assertEquals(200.0, todayPoint.paidTotal, 0.001)
        assertEquals(2, todayPoint.paidCount)
        assertEquals(0, todayPoint.pendingCount)

        val yesterdayPoint = summary.points[summary.points.lastIndex - 1]
        assertEquals(80.0, yesterdayPoint.pendingTotal, 0.001)
        assertEquals(1, yesterdayPoint.pendingCount)
    }

    @Test
    fun deltaPercentIsNullWhenPriorPeriodHasZeroPaidSales() {
        val base = Calendar.getInstance()
        val bills = listOf(
            billAt(BillStatus.PAID, 120.0, localDayMillis(2, base))
        )
        val summary = aggregateSalesTrends(
            bills = bills,
            range = SalesTimeRange.TWO_WEEKS,
            nowMillis = base.timeInMillis,
            locale = Locale.US
        )
        assertEquals(14, summary.points.size)
        assertNull(summary.paidDeltaPercent)
        assertTrue(summary.hasAnySales)
    }

    @Test
    fun niceAxisCeilingAndCompactFormatting() {
        assertEquals(100.0, computeNiceAxisCeiling(0.0), 0.001)
        assertEquals(1000.0, computeNiceAxisCeiling(850.0), 0.001)
        assertEquals(200.0, computeNiceAxisCeiling(180.0), 0.001)
        assertEquals("$0", formatCompactCurrency(0.0, "$"))
        assertEquals("$500", formatCompactCurrency(500.0, "$"))
        assertEquals("$1.5K", formatCompactCurrency(1500.0, "$"))
        assertEquals("₹2.4M", formatCompactCurrency(2_400_000.0, "₹"))
    }
}
