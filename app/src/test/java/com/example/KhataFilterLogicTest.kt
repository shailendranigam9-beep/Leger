package com.example

import com.example.data.KhataAccount
import com.example.ui.screens.KhataFilter
import com.example.ui.screens.KhataSort
import com.example.ui.screens.daysSinceLastActivity
import com.example.ui.screens.filterAndSortKhataAccounts
import com.example.ui.screens.formatDueAgeLabel
import com.example.ui.screens.isKhataOverdue
import com.example.ui.screens.matchesKhataSearch
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Date

class KhataFilterLogicTest {

    private fun baseCalendar(): Calendar = Calendar.getInstance().apply {
        set(Calendar.HOUR_OF_DAY, 15)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun daysAgoTimestamp(daysAgo: Int, base: Calendar): Timestamp {
        val c = base.clone() as Calendar
        c.add(Calendar.DAY_OF_YEAR, -daysAgo)
        c.set(Calendar.HOUR_OF_DAY, 9)
        return Timestamp(Date(c.timeInMillis))
    }

    private fun account(
        id: String,
        name: String,
        phone: String = "",
        balance: Double,
        daysAgo: Int,
        base: Calendar
    ) = KhataAccount(
        id = id,
        customerName = name,
        customerPhone = phone,
        currentBalance = balance,
        lastActivityAt = daysAgoTimestamp(daysAgo, base)
    )

    @Test
    fun overdueThresholdRespects7_14_30DaysAndIgnoresSettled() {
        val base = baseCalendar()
        val now = base.timeInMillis
        val due10d = account("a", "Ravi", balance = 120.0, daysAgo = 10, base = base)
        val due14d = account("b", "Meera", balance = 300.0, daysAgo = 14, base = base)
        val settled40d = account("c", "Anil", balance = 0.0, daysAgo = 40, base = base)

        assertEquals(10, daysSinceLastActivity(due10d, now))
        assertTrue(isKhataOverdue(due10d, thresholdDays = 7, nowMillis = now))
        assertFalse(isKhataOverdue(due10d, thresholdDays = 14, nowMillis = now))
        assertTrue(isKhataOverdue(due14d, thresholdDays = 14, nowMillis = now))
        assertFalse(isKhataOverdue(due14d, thresholdDays = 30, nowMillis = now))
        assertFalse(isKhataOverdue(settled40d, thresholdDays = 7, nowMillis = now))
        assertEquals("Today", formatDueAgeLabel(0))
        assertEquals("14d", formatDueAgeLabel(14))
    }

    @Test
    fun searchMatchesNamePhoneAndStrippedDigits() {
        val base = baseCalendar()
        val acct = account("a", "Priya Sharma", phone = "+91 98765-43210", balance = 250.0, daysAgo = 5, base = base)

        assertTrue(matchesKhataSearch(acct, "priya"))
        assertTrue(matchesKhataSearch(acct, "9876543210"))
        assertTrue(matchesKhataSearch(acct, "43210"))
        assertFalse(matchesKhataSearch(acct, "rohan"))
    }

    @Test
    fun filterAndSortOrdersCorrectlyAcrossAllFiveModes() {
        val base = baseCalendar()
        val now = base.timeInMillis
        val list = listOf(
            account("1", "Zoya", balance = 500.0, daysAgo = 3, base = base),
            account("2", "Amit", balance = 100.0, daysAgo = 20, base = base),
            account("3", "Bina", balance = 0.0, daysAgo = 1, base = base),
            account("4", "Dev", balance = 250.0, daysAgo = 16, base = base)
        )

        val overdueOnly = filterAndSortKhataAccounts(list, "", KhataFilter.OVERDUE, KhataSort.OVERDUE_FIRST, 14, now)
        assertEquals(listOf("2", "4"), overdueOnly.map { it.id })

        val highestDue = filterAndSortKhataAccounts(list, "", KhataFilter.ALL, KhataSort.HIGHEST_DUE, 14, now)
        assertEquals(listOf("1", "4", "2", "3"), highestDue.map { it.id })

        val lowestDue = filterAndSortKhataAccounts(list, "", KhataFilter.ALL, KhataSort.LOWEST_DUE, 14, now)
        assertEquals(listOf("2", "4", "1", "3"), lowestDue.map { it.id })

        val overdueFirst = filterAndSortKhataAccounts(list, "", KhataFilter.ALL, KhataSort.OVERDUE_FIRST, 14, now)
        assertEquals(listOf("2", "4", "1", "3"), overdueFirst.map { it.id })

        val recent = filterAndSortKhataAccounts(list, "", KhataFilter.ALL, KhataSort.RECENT, 14, now)
        assertEquals(listOf("3", "1", "4", "2"), recent.map { it.id })

        val byName = filterAndSortKhataAccounts(list, "", KhataFilter.ALL, KhataSort.NAME_ASC, 14, now)
        assertEquals(listOf("2", "3", "4", "1"), byName.map { it.id })

        val settledOnly = filterAndSortKhataAccounts(list, "", KhataFilter.SETTLED, KhataSort.NAME_ASC, 14, now)
        assertEquals(listOf("3"), settledOnly.map { it.id })
    }
}
