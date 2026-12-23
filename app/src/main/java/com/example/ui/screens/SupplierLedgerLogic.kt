package com.example.ui.screens

import com.example.data.BusinessSettings
import com.example.data.Purchase
import com.example.data.PurchaseReturn
import com.example.data.normalizeKhataKey
import com.example.util.formatCurrency
import com.example.util.formatShortDate
import com.google.firebase.Timestamp
import java.math.BigDecimal
import java.math.RoundingMode

enum class SupplierBalanceStatus(val label: String) {
    PAYABLE("Payable"),
    CREDIT("Credit"),
    SETTLED("Settled")
}

enum class SupplierLedgerFilter(val label: String) {
    ALL("All"),
    PAYABLE("Payable"),
    CREDIT("Credit"),
    SETTLED("Settled")
}

enum class SupplierLedgerSort(val label: String) {
    HIGHEST_BALANCE("Highest balance"),
    TOTAL_PURCHASES("Total purchases"),
    RECENT("Most recent"),
    NAME("Name")
}

data class SupplierLedgerSummary(
    val key: String,
    val displayName: String,
    val phone: String,
    val totalPurchased: Double,
    val totalPaid: Double,
    val openPayable: Double,
    val totalReturns: Double,
    val pendingCredit: Double,
    val netBalance: Double,
    val purchaseCount: Int,
    val returnCount: Int,
    val lastActivityAt: Timestamp?,
    val purchases: List<Purchase>,
    val returns: List<PurchaseReturn>
) {
    val balanceStatus: SupplierBalanceStatus
        get() = when {
            netBalance > 0.005 -> SupplierBalanceStatus.PAYABLE
            netBalance < -0.005 -> SupplierBalanceStatus.CREDIT
            else -> SupplierBalanceStatus.SETTLED
        }

    val isOpenBalance: Boolean
        get() = balanceStatus != SupplierBalanceStatus.SETTLED
}

private class SupplierAccumulator(val key: String) {
    var displayName: String = ""
    var displayNameTime: Long = Long.MIN_VALUE
    var phone: String = ""
    var phoneTime: Long = Long.MIN_VALUE
    var lastActivity: Timestamp? = null
    var totalPurchased: BigDecimal = BigDecimal.ZERO
    var totalPaid: BigDecimal = BigDecimal.ZERO
    var openPayable: BigDecimal = BigDecimal.ZERO
    var totalReturns: BigDecimal = BigDecimal.ZERO
    var pendingCredit: BigDecimal = BigDecimal.ZERO
    val purchases = mutableListOf<Purchase>()
    val returns = mutableListOf<PurchaseReturn>()

    fun touch(name: String, rawPhone: String, ts: Timestamp?) {
        val millis = ts?.toDate()?.time ?: 0L
        val cleanName = name.trim()
        if (cleanName.isNotEmpty() && (displayName.isEmpty() || millis >= displayNameTime)) {
            displayName = cleanName
            displayNameTime = millis
        }
        val cleanPhone = rawPhone.trim()
        if (cleanPhone.isNotEmpty() && (phone.isEmpty() || millis >= phoneTime)) {
            phone = cleanPhone
            phoneTime = millis
        }
        val currentLast = lastActivity
        if (ts != null && (currentLast == null || ts.compareTo(currentLast) > 0)) {
            lastActivity = ts
        }
    }
}

private fun bdMoney(value: Double): BigDecimal =
    if (!value.isFinite()) BigDecimal.ZERO
    else BigDecimal.valueOf(value)

private fun BigDecimal.roundMoney(): Double =
    setScale(2, RoundingMode.HALF_UP).toDouble()

fun normalizeSupplierKey(name: String, phone: String): String {
    return normalizeKhataKey(name, phone).ifEmpty { "unknown supplier" }
}

fun aggregateSupplierLedgers(
    purchases: List<Purchase>,
    returns: List<PurchaseReturn>
): List<SupplierLedgerSummary> {
    val buckets = linkedMapOf<String, SupplierAccumulator>()

    purchases.forEach { purchase ->
        val key = normalizeSupplierKey(purchase.supplierName, purchase.supplierPhone)
        val bucket = buckets.getOrPut(key) { SupplierAccumulator(key) }
        bucket.touch(purchase.supplierName, purchase.supplierPhone, purchase.createdAt)
        bucket.purchases.add(purchase)
        bucket.totalPurchased = bucket.totalPurchased.add(bdMoney(purchase.total))
        bucket.totalPaid = bucket.totalPaid.add(bdMoney(purchase.amountPaid))
        if (purchase.isOpenPayable) {
            bucket.openPayable = bucket.openPayable.add(bdMoney(purchase.balanceDue))
        }
    }

    returns.forEach { ret ->
        val key = normalizeSupplierKey(ret.supplierName, ret.supplierPhone)
        val bucket = buckets.getOrPut(key) { SupplierAccumulator(key) }
        bucket.touch(ret.supplierName, ret.supplierPhone, ret.createdAt)
        bucket.returns.add(ret)
        bucket.totalReturns = bucket.totalReturns.add(bdMoney(ret.total))
        if (ret.isPendingCredit) {
            bucket.pendingCredit = bucket.pendingCredit.add(bdMoney(ret.total))
        }
    }

    return buckets.values.map { bucket ->
        val totalPurchased = bucket.totalPurchased.roundMoney()
        val totalPaid = bucket.totalPaid.roundMoney()
        val openPayable = bucket.openPayable.roundMoney()
        val totalReturns = bucket.totalReturns.roundMoney()
        val pendingCredit = bucket.pendingCredit.roundMoney()
        val netBalance = bucket.openPayable.subtract(bucket.pendingCredit).roundMoney()
        val normalizedNet = if (kotlin.math.abs(netBalance) < 0.005) 0.0 else netBalance

        SupplierLedgerSummary(
            key = bucket.key,
            displayName = bucket.displayName.ifEmpty { "Unknown Supplier" },
            phone = bucket.phone,
            totalPurchased = totalPurchased,
            totalPaid = totalPaid,
            openPayable = openPayable,
            totalReturns = totalReturns,
            pendingCredit = pendingCredit,
            netBalance = normalizedNet,
            purchaseCount = bucket.purchases.size,
            returnCount = bucket.returns.size,
            lastActivityAt = bucket.lastActivity,
            purchases = bucket.purchases.sortedByDescending { it.createdAt ?: Timestamp(0, 0) },
            returns = bucket.returns.sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
        )
    }
}

fun filterAndSortSupplierLedgers(
    suppliers: List<SupplierLedgerSummary>,
    query: String,
    filter: SupplierLedgerFilter,
    sort: SupplierLedgerSort
): List<SupplierLedgerSummary> {
    val q = query.trim().lowercase()
    val filtered = suppliers.filter { s ->
        val matchesFilter = when (filter) {
            SupplierLedgerFilter.ALL -> true
            SupplierLedgerFilter.PAYABLE -> s.balanceStatus == SupplierBalanceStatus.PAYABLE
            SupplierLedgerFilter.CREDIT -> s.balanceStatus == SupplierBalanceStatus.CREDIT
            SupplierLedgerFilter.SETTLED -> s.balanceStatus == SupplierBalanceStatus.SETTLED
        }
        val matchesQuery = q.isEmpty() ||
            s.displayName.lowercase().contains(q) ||
            s.phone.lowercase().contains(q)
        matchesFilter && matchesQuery
    }

    return when (sort) {
        SupplierLedgerSort.HIGHEST_BALANCE -> filtered.sortedWith(
            compareByDescending<SupplierLedgerSummary> { it.netBalance }
                .thenByDescending { it.openPayable }
                .thenBy { it.displayName.lowercase() }
        )
        SupplierLedgerSort.TOTAL_PURCHASES -> filtered.sortedWith(
            compareByDescending<SupplierLedgerSummary> { it.totalPurchased }
                .thenBy { it.displayName.lowercase() }
        )
        SupplierLedgerSort.RECENT -> filtered.sortedWith(
            compareByDescending<SupplierLedgerSummary> { it.lastActivityAt ?: Timestamp(0, 0) }
                .thenBy { it.displayName.lowercase() }
        )
        SupplierLedgerSort.NAME -> filtered.sortedBy { it.displayName.lowercase() }
    }
}

fun formatSupplierStatementText(
    summary: SupplierLedgerSummary,
    settings: BusinessSettings
): String {
    val c = settings.currencySymbol
    val netLabel = when (summary.balanceStatus) {
        SupplierBalanceStatus.PAYABLE -> "Net Payable: ${formatCurrency(summary.netBalance, c)}"
        SupplierBalanceStatus.CREDIT -> "Net Credit Owed: ${formatCurrency(-summary.netBalance, c)}"
        SupplierBalanceStatus.SETTLED -> "Net Balance: Settled (${formatCurrency(0.0, c)})"
    }
    return buildString {
        appendLine("${settings.businessName} — Supplier Ledger Statement")
        appendLine("Supplier: ${summary.displayName}")
        if (summary.phone.isNotBlank()) appendLine("Phone: ${summary.phone}")
        summary.lastActivityAt?.let { appendLine("Last activity: ${formatShortDate(it)}") }
        appendLine("----------------")
        appendLine("Total Purchased (${summary.purchaseCount}): ${formatCurrency(summary.totalPurchased, c)}")
        appendLine("Total Paid: ${formatCurrency(summary.totalPaid, c)}")
        appendLine("Open Unpaid Bills: ${formatCurrency(summary.openPayable, c)}")
        appendLine("Total Returns (${summary.returnCount}): ${formatCurrency(summary.totalReturns, c)}")
        appendLine("Pending Debit Notes: ${formatCurrency(summary.pendingCredit, c)}")
        appendLine("----------------")
        appendLine(netLabel)
    }.trim()
}
