package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class BillStatus(val label: String) {
    DRAFT("Draft"),
    PENDING("Pending"),
    PAID("Paid");

    companion object {
        fun fromRaw(raw: String): BillStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class InventoryItem(
    @DocumentId val id: String = "",
    val userId: String = "",
    val name: String = "",
    val sku: String = "",
    val category: String = "General",
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val quantity: Long = 0L,
    val lowStockThreshold: Long = 5L,
    val unit: String = "pcs",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val stockValue: Double get() = unitPrice * quantity
    val isOutOfStock: Boolean get() = quantity <= 0L
    val isLowStock: Boolean get() = quantity in 1..lowStockThreshold
    val profitMarginPercent: Double
        get() = if (unitPrice <= 0.0) 0.0 else ((unitPrice - costPrice) / unitPrice) * 100.0
}

@Keep
@IgnoreExtraProperties
data class BillLineItem(
    val itemId: String = "",
    val name: String = "",
    val quantity: Long = 1L,
    val unitPrice: Double = 0.0
) {
    val lineTotal: Double get() = quantity * unitPrice

    fun toMap(): Map<String, Any> = mapOf(
        "itemId" to itemId,
        "name" to name,
        "quantity" to quantity,
        "unitPrice" to unitPrice
    )
}

@Keep
@IgnoreExtraProperties
data class Bill(
    @DocumentId val id: String = "",
    val userId: String = "",
    val invoiceNumber: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val status: String = BillStatus.PENDING.name,
    val items: List<BillLineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val discountPercent: Double = 0.0,
    val discountAmount: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val notes: String = "",
    val amountPaid: Double = 0.0,
    val creditAmount: Double = 0.0,
    val khataCustomerId: String = "",
    val holdTag: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    val paidAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val billStatus: BillStatus get() = BillStatus.fromRaw(status)
    val isKhataBill: Boolean get() = creditAmount > 0.0 || khataCustomerId.isNotBlank()
    val isHeld: Boolean get() = billStatus == BillStatus.DRAFT
    val resolvedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
}

enum class KhataEntryType(val label: String) {
    CREDIT("Credit Given"),
    PAYMENT("Payment Received"),
    SETTLEMENT("Full Settlement");

    companion object {
        fun fromRaw(raw: String): KhataEntryType =
            entries.firstOrNull { it.name == raw } ?: CREDIT
    }
}

@Keep
@IgnoreExtraProperties
data class KhataAccount(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val normalizedKey: String = "",
    val currentBalance: Double = 0.0,
    val totalCreditGiven: Double = 0.0,
    val totalRepaid: Double = 0.0,
    val notes: String = "",
    @ServerTimestamp val lastActivityAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val hasDueBalance: Boolean get() = currentBalance > 0.005
}

@Keep
@IgnoreExtraProperties
data class KhataEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val customerId: String = "",
    val type: String = KhataEntryType.CREDIT.name,
    val amount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val billId: String = "",
    val invoiceNumber: String = "",
    val note: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    @ServerTimestamp val createdAt: Timestamp? = null
) {
    val entryType: KhataEntryType get() = KhataEntryType.fromRaw(type)
    val resolvedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
}

@Keep
@IgnoreExtraProperties
data class BusinessSettings(
    @DocumentId val id: String = "",
    val userId: String = "",
    val businessName: String = "My Store",
    val currencySymbol: String = "$",
    val defaultTaxRate: Double = 8.0,
    val invoicePrefix: String = "INV",
    val nextInvoiceSeq: Long = 1001L,
    val upiId: String = "",
    val receiptPhone: String = "",
    val receiptAddress: String = "",
    val receiptGstin: String = "",
    val receiptHeaderNote: String = "",
    val receiptFooterNote: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

fun normalizeKhataKey(name: String, phone: String): String {
    val digits = phone.filter(Char::isDigit)
    return if (digits.length >= 7) {
        digits.take(30)
    } else {
        name.trim().lowercase().replace(Regex("\\s+"), " ").take(120)
    }
}

enum class PurchasePaymentStatus(val label: String) {
    PAID("Paid"),
    PARTIAL("Partial"),
    UNPAID("Unpaid");

    companion object {
        fun fromRaw(raw: String): PurchasePaymentStatus =
            entries.firstOrNull { it.name == raw } ?: UNPAID
    }
}

@Keep
@IgnoreExtraProperties
data class PurchaseLineItem(
    val itemId: String = "",
    val name: String = "",
    val quantity: Long = 1L,
    val unitCost: Double = 0.0
) {
    val lineTotal: Double get() = quantity * unitCost

    fun toMap(): Map<String, Any> = mapOf(
        "itemId" to itemId,
        "name" to name,
        "quantity" to quantity,
        "unitCost" to unitCost
    )
}

@Keep
@IgnoreExtraProperties
data class Purchase(
    @DocumentId val id: String = "",
    val userId: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val invoiceNumber: String = "",
    val paymentStatus: String = PurchasePaymentStatus.UNPAID.name,
    val items: List<PurchaseLineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val amountPaid: Double = 0.0,
    val balanceDue: Double = 0.0,
    val notes: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val status: PurchasePaymentStatus get() = PurchasePaymentStatus.fromRaw(paymentStatus)
    val isOpenPayable: Boolean get() = balanceDue > 0.005 && status != PurchasePaymentStatus.PAID
    val resolvedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
}

data class PurchaseTotals(
    val subtotal: Double,
    val taxPercent: Double,
    val taxAmount: Double,
    val total: Double,
    val amountPaid: Double,
    val balanceDue: Double,
    val paymentStatus: PurchasePaymentStatus
)

fun roundMoneyAmount(value: Double): Double =
    if (!value.isFinite()) 0.0
    else java.math.BigDecimal.valueOf(value)
        .setScale(2, java.math.RoundingMode.HALF_UP)
        .toDouble()

fun computePurchaseTotals(
    items: List<PurchaseLineItem>,
    taxPercent: Double,
    selectedStatus: PurchasePaymentStatus,
    partialPaidNow: Double
): PurchaseTotals {
    val safeTaxPct = taxPercent.coerceIn(0.0, 100.0)
    val subtotalBd = items.fold(java.math.BigDecimal.ZERO) { acc, line ->
        val qty = java.math.BigDecimal.valueOf(line.quantity.coerceAtLeast(0L))
        val cost = java.math.BigDecimal.valueOf(line.unitCost.coerceAtLeast(0.0))
        acc.add(qty.multiply(cost))
    }.setScale(2, java.math.RoundingMode.HALF_UP)
    val subtotal = subtotalBd.toDouble()
    val taxAmount = subtotalBd
        .multiply(java.math.BigDecimal.valueOf(safeTaxPct))
        .divide(java.math.BigDecimal.valueOf(100L), 2, java.math.RoundingMode.HALF_UP)
        .toDouble()
    val total = roundMoneyAmount(subtotal + taxAmount)

    val paid = when (selectedStatus) {
        PurchasePaymentStatus.PAID -> total
        PurchasePaymentStatus.UNPAID -> 0.0
        PurchasePaymentStatus.PARTIAL -> roundMoneyAmount(partialPaidNow.coerceIn(0.0, total))
    }
    val due = roundMoneyAmount(kotlin.math.max(0.0, total - paid))
    val effectiveStatus = when {
        due <= 0.005 -> PurchasePaymentStatus.PAID
        paid <= 0.005 -> PurchasePaymentStatus.UNPAID
        else -> PurchasePaymentStatus.PARTIAL
    }

    return PurchaseTotals(
        subtotal = subtotal,
        taxPercent = safeTaxPct,
        taxAmount = taxAmount,
        total = total,
        amountPaid = paid,
        balanceDue = due,
        paymentStatus = effectiveStatus
    )
}

enum class PurchaseReturnReason(val label: String) {
    DAMAGED("Damaged"),
    EXPIRED("Expired"),
    UNSOLD("Unsold"),
    WRONG_ITEM("Wrong item"),
    OTHER("Other");

    companion object {
        fun fromRaw(raw: String): PurchaseReturnReason =
            entries.firstOrNull { it.name == raw } ?: DAMAGED
    }
}

enum class ReturnSettlementStatus(val label: String) {
    PENDING_CREDIT("Pending Credit"),
    ADJUSTED("Adjusted"),
    REFUNDED("Refunded");

    companion object {
        fun fromRaw(raw: String): ReturnSettlementStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING_CREDIT
    }
}

@Keep
@IgnoreExtraProperties
data class PurchaseReturn(
    @DocumentId val id: String = "",
    val userId: String = "",
    val returnNumber: String = "",
    val linkedPurchaseId: String = "",
    val linkedInvoiceNumber: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val reason: String = PurchaseReturnReason.DAMAGED.name,
    val settlementStatus: String = ReturnSettlementStatus.PENDING_CREDIT.name,
    val items: List<PurchaseLineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val notes: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val returnReason: PurchaseReturnReason get() = PurchaseReturnReason.fromRaw(reason)
    val status: ReturnSettlementStatus get() = ReturnSettlementStatus.fromRaw(settlementStatus)
    val isPendingCredit: Boolean get() = status == ReturnSettlementStatus.PENDING_CREDIT
    val resolvedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
}

data class PurchaseReturnTotals(
    val subtotal: Double,
    val taxPercent: Double,
    val taxAmount: Double,
    val total: Double
)

fun computePurchaseReturnTotals(
    items: List<PurchaseLineItem>,
    taxPercent: Double
): PurchaseReturnTotals {
    val safeTaxPct = taxPercent.coerceIn(0.0, 100.0)
    val subtotalBd = items.fold(java.math.BigDecimal.ZERO) { acc, line ->
        val qty = java.math.BigDecimal.valueOf(line.quantity.coerceAtLeast(0L))
        val cost = java.math.BigDecimal.valueOf(line.unitCost.coerceAtLeast(0.0))
        acc.add(qty.multiply(cost))
    }.setScale(2, java.math.RoundingMode.HALF_UP)
    val subtotal = subtotalBd.toDouble()
    val taxAmount = subtotalBd
        .multiply(java.math.BigDecimal.valueOf(safeTaxPct))
        .divide(java.math.BigDecimal.valueOf(100L), 2, java.math.RoundingMode.HALF_UP)
        .toDouble()
    val total = roundMoneyAmount(subtotal + taxAmount)
    return PurchaseReturnTotals(
        subtotal = subtotal,
        taxPercent = safeTaxPct,
        taxAmount = taxAmount,
        total = total
    )
}

/**
 * Aggregates returned quantities by linked inventory itemId and computes each item's
 * resulting stock quantity clamped safely at 0.
 */
fun computeStockDeductions(
    items: List<PurchaseLineItem>,
    inventoryById: Map<String, InventoryItem>
): Map<String, Long> {
    val qtyReturnedByItem = mutableMapOf<String, Long>()
    items.forEach { line ->
        if (line.itemId.isNotBlank() && inventoryById.containsKey(line.itemId) && line.quantity > 0L) {
            qtyReturnedByItem[line.itemId] = (qtyReturnedByItem[line.itemId] ?: 0L) + line.quantity
        }
    }
    return qtyReturnedByItem.mapValues { (itemId, returnedQty) ->
        val currentQty = inventoryById[itemId]?.quantity ?: 0L
        (currentQty - returnedQty).coerceAtLeast(0L)
    }
}

@Keep
@IgnoreExtraProperties
data class VoiceShortcut(
    @DocumentId val id: String = "",
    val userId: String = "",
    val label: String = "",
    val promptText: String = "",
    val defaultStatus: String = BillStatus.PENDING.name,
    val languageTag: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val billStatus: BillStatus get() = BillStatus.fromRaw(defaultStatus)
}

enum class PurchaseOrderStatus(val label: String) {
    DRAFT("Draft"),
    SENT("Sent"),
    RECEIVED("Received");

    companion object {
        fun fromRaw(raw: String): PurchaseOrderStatus =
            entries.firstOrNull { it.name == raw } ?: DRAFT
    }
}

@Keep
@IgnoreExtraProperties
data class PurchaseOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val poNumber: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val status: String = PurchaseOrderStatus.DRAFT.name,
    val items: List<PurchaseLineItem> = emptyList(),
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val linkedPurchaseId: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val orderStatus: PurchaseOrderStatus get() = PurchaseOrderStatus.fromRaw(status)
    val isActiveOrder: Boolean get() = orderStatus != PurchaseOrderStatus.RECEIVED
}

enum class PaymentMode(val label: String, val shortLabel: String) {
    CASH("Cash", "Cash"),
    UPI("UPI", "UPI"),
    CARD("Card", "Card");

    companion object {
        fun fromRaw(raw: String?): PaymentMode =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: CASH
    }
}

enum class CashDirection(val label: String) {
    IN("Cash In"),
    OUT("Cash Out");

    companion object {
        fun fromRaw(raw: String?): CashDirection =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OUT
    }
}

enum class CashCategory(val label: String, val defaultDirection: CashDirection) {
    SALES_EXTRA("Extra Sale", CashDirection.IN),
    OWNER_CAPITAL("Owner Capital", CashDirection.IN),
    EXPENSE("General Expense", CashDirection.OUT),
    RENT("Rent", CashDirection.OUT),
    UTILITIES("Utilities", CashDirection.OUT),
    SALARY("Staff / Salary", CashDirection.OUT),
    TRANSPORT("Transport", CashDirection.OUT),
    TEA_SNACKS("Tea & Snacks", CashDirection.OUT),
    WITHDRAWAL("Owner Withdrawal", CashDirection.OUT),
    BANK_DEPOSIT("Bank Deposit", CashDirection.OUT),
    OTHER("Other", CashDirection.OUT);

    companion object {
        fun fromRaw(raw: String?): CashCategory =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: OTHER

        fun forDirection(direction: CashDirection): List<CashCategory> = when (direction) {
            CashDirection.IN -> listOf(SALES_EXTRA, OWNER_CAPITAL, OTHER)
            CashDirection.OUT -> listOf(EXPENSE, TEA_SNACKS, RENT, UTILITIES, SALARY, TRANSPORT, WITHDRAWAL, BANK_DEPOSIT, OTHER)
        }
    }
}

@Keep
@IgnoreExtraProperties
data class CashEntry(
    @DocumentId val id: String = "",
    val userId: String = "",
    val direction: String = CashDirection.OUT.name,
    val category: String = CashCategory.EXPENSE.name,
    val title: String = "",
    val amount: Double = 0.0,
    val paymentMode: String = PaymentMode.CASH.name,
    val entryDateKey: String = "",
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val cashDirection: CashDirection get() = CashDirection.fromRaw(direction)
    val cashCategory: CashCategory get() = CashCategory.fromRaw(category)
    val resolvedPaymentMode: PaymentMode get() = PaymentMode.fromRaw(paymentMode)
}

enum class DemandPriority(val label: String) {
    NORMAL("Normal"),
    HIGH("High");

    companion object {
        fun fromRaw(raw: String?): DemandPriority =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: NORMAL
    }
}

enum class DemandStatus(val label: String) {
    WAITING("Waiting"),
    ORDERED("Ordered"),
    READY("Ready"),
    NOTIFIED("Notified"),
    FULFILLED("Fulfilled");

    companion object {
        fun fromRaw(raw: String?): DemandStatus =
            entries.firstOrNull { it.name.equals(raw, ignoreCase = true) } ?: WAITING
    }
}

@Keep
@IgnoreExtraProperties
data class ItemDemandRequest(
    @DocumentId val id: String = "",
    val userId: String = "",
    val itemId: String = "",
    val itemName: String = "",
    val requestedQty: Long = 1L,
    val customerName: String = "",
    val customerPhone: String = "",
    val priority: String = DemandPriority.NORMAL.name,
    val status: String = DemandStatus.WAITING.name,
    val notes: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val demandPriority: DemandPriority get() = DemandPriority.fromRaw(priority)
    val demandStatus: DemandStatus get() = DemandStatus.fromRaw(status)
}

