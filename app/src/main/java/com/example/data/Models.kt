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
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    val billStatus: BillStatus get() = BillStatus.fromRaw(status)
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
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)
