package com.example.ui.screens

import com.example.data.KhataAccount
import java.util.Calendar
import kotlin.math.max

enum class KhataFilter(val label: String) {
    ALL("All"),
    OVERDUE("Overdue"),
    DUE("Due"),
    SETTLED("Settled")
}

enum class KhataSort(val label: String) {
    HIGHEST_DUE("Highest due"),
    LOWEST_DUE("Lowest due"),
    OVERDUE_FIRST("Overdue first"),
    RECENT("Recent"),
    NAME_ASC("Name")
}

val KHATA_OVERDUE_THRESHOLDS = listOf(7, 14, 30)
const val DEFAULT_KHATA_OVERDUE_DAYS = 14

private const val MILLIS_PER_DAY = 86_400_000L

/**
 * Normalizes a timestamp in epoch milliseconds to the start of its calendar day
 * in the device's local timezone for consistent day-count math across API 24+.
 */
private fun startOfLocalDayMillis(epochMillis: Long): Long {
    val cal = Calendar.getInstance().apply {
        timeInMillis = epochMillis
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    return cal.timeInMillis
}

/**
 * Returns the reference timestamp (epoch millis) used to compute unpaid age,
 * falling back from lastActivityAt -> updatedAt -> createdAt.
 */
fun khataActivityMillis(account: KhataAccount): Long? =
    (account.lastActivityAt ?: account.updatedAt ?: account.createdAt)?.toDate()?.time

/**
 * Computes whole local calendar days elapsed since the account's last recorded activity.
 * Returns 0 if no timestamp exists or if the timestamp is in the future.
 */
fun daysSinceLastActivity(
    account: KhataAccount,
    nowMillis: Long = System.currentTimeMillis()
): Int {
    val activityMs = khataActivityMillis(account) ?: return 0
    val diffDays = (startOfLocalDayMillis(nowMillis) - startOfLocalDayMillis(activityMs)) / MILLIS_PER_DAY
    return max(0L, diffDays).toInt()
}

/**
 * An account is overdue when it carries an unpaid balance and has gone at least
 * [thresholdDays] calendar days without recorded activity.
 */
fun isKhataOverdue(
    account: KhataAccount,
    thresholdDays: Int,
    nowMillis: Long = System.currentTimeMillis()
): Boolean = account.hasDueBalance && daysSinceLastActivity(account, nowMillis) >= thresholdDays

/**
 * Formats a concise human-readable age badge string such as "Today", "1d", or "18d".
 */
fun formatDueAgeLabel(daysElapsed: Int): String =
    if (daysElapsed <= 0) "Today" else "${daysElapsed}d"

/**
 * Checks whether [account] matches a quick-search query by customer name,
 * raw phone string, or digits-only phone substring.
 */
fun matchesKhataSearch(account: KhataAccount, rawQuery: String): Boolean {
    val q = rawQuery.trim().lowercase()
    if (q.isEmpty()) return true
    if (account.customerName.lowercase().contains(q)) return true
    if (account.customerPhone.lowercase().contains(q)) return true
    val queryDigits = q.filter(Char::isDigit)
    if (queryDigits.length >= 2) {
        val phoneDigits = account.customerPhone.filter(Char::isDigit)
        if (phoneDigits.contains(queryDigits)) return true
    }
    return false
}

/**
 * Filters and sorts Khata customer accounts consistently using the active
 * overdue aging window, status chip, search query, and sort order.
 */
fun filterAndSortKhataAccounts(
    accounts: List<KhataAccount>,
    searchQuery: String,
    filter: KhataFilter,
    sort: KhataSort,
    overdueThresholdDays: Int,
    nowMillis: Long = System.currentTimeMillis()
): List<KhataAccount> {
    val filtered = accounts.filter { acct ->
        val matchesStatus = when (filter) {
            KhataFilter.ALL -> true
            KhataFilter.OVERDUE -> isKhataOverdue(acct, overdueThresholdDays, nowMillis)
            KhataFilter.DUE -> acct.hasDueBalance
            KhataFilter.SETTLED -> !acct.hasDueBalance
        }
        matchesStatus && matchesKhataSearch(acct, searchQuery)
    }

    val comparator: Comparator<KhataAccount> = when (sort) {
        KhataSort.HIGHEST_DUE -> compareByDescending<KhataAccount> { it.currentBalance }
            .thenByDescending { daysSinceLastActivity(it, nowMillis) }
            .thenBy { it.customerName.lowercase() }

        KhataSort.LOWEST_DUE -> compareBy<KhataAccount> { if (it.hasDueBalance) 0 else 1 }
            .thenBy { if (it.hasDueBalance) it.currentBalance else 0.0 }
            .thenBy { it.customerName.lowercase() }

        KhataSort.OVERDUE_FIRST -> compareBy<KhataAccount> {
            when {
                isKhataOverdue(it, overdueThresholdDays, nowMillis) -> 0
                it.hasDueBalance -> 1
                else -> 2
            }
        }
            .thenByDescending { if (it.hasDueBalance) daysSinceLastActivity(it, nowMillis) else -1 }
            .thenByDescending { it.currentBalance }
            .thenBy { it.customerName.lowercase() }

        KhataSort.RECENT -> compareByDescending<KhataAccount> { khataActivityMillis(it) ?: 0L }
            .thenByDescending { it.currentBalance }
            .thenBy { it.customerName.lowercase() }

        KhataSort.NAME_ASC -> compareBy<KhataAccount> { it.customerName.lowercase() }
            .thenByDescending { it.currentBalance }
    }

    return filtered.sortedWith(comparator)
}
