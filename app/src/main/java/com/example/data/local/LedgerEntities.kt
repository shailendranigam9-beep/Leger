package com.example.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.example.data.Bill
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.CashCategory
import com.example.data.CashDirection
import com.example.data.CashEntry
import com.example.data.DemandPriority
import com.example.data.DemandStatus
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.data.KhataAccount
import com.example.data.KhataEntry
import com.example.data.KhataEntryType
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.data.VoiceShortcut

@Entity(tableName = "inventory_items")
data class InventoryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val name: String,
    val sku: String = "",
    val category: String = "General",
    val unitPrice: Double = 0.0,
    val costPrice: Double = 0.0,
    val quantity: Long = 0L,
    val lowStockThreshold: Long = 5L,
    val unit: String = "pcs",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): InventoryItem = InventoryItem(
        id = id,
        userId = userId,
        name = name,
        sku = sku,
        category = category,
        unitPrice = unitPrice,
        costPrice = costPrice,
        quantity = quantity,
        lowStockThreshold = lowStockThreshold,
        unit = unit,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "bills")
data class BillEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val invoiceNumber: String,
    val customerName: String = "",
    val customerPhone: String = "",
    val status: String = BillStatus.PENDING.name,
    val itemsJson: String = "[]",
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
    val paidAtMs: Long? = null,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): Bill = Bill(
        id = id,
        userId = userId,
        invoiceNumber = invoiceNumber,
        customerName = customerName,
        customerPhone = customerPhone,
        status = status,
        items = decodeBillLineItems(itemsJson),
        subtotal = subtotal,
        discountPercent = discountPercent,
        discountAmount = discountAmount,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        total = total,
        notes = notes,
        amountPaid = amountPaid,
        creditAmount = creditAmount,
        khataCustomerId = khataCustomerId,
        holdTag = holdTag,
        paymentMode = paymentMode,
        paidAt = paidAtMs.toTimestampOrNull(),
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(
    tableName = "khata_accounts",
    indices = [Index(value = ["normalizedKey"])]
)
data class KhataAccountEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val customerName: String,
    val customerPhone: String = "",
    val normalizedKey: String = "",
    val currentBalance: Double = 0.0,
    val totalCreditGiven: Double = 0.0,
    val totalRepaid: Double = 0.0,
    val notes: String = "",
    val lastActivityAtMs: Long,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): KhataAccount = KhataAccount(
        id = id,
        userId = userId,
        customerName = customerName,
        customerPhone = customerPhone,
        normalizedKey = normalizedKey,
        currentBalance = currentBalance,
        totalCreditGiven = totalCreditGiven,
        totalRepaid = totalRepaid,
        notes = notes,
        lastActivityAt = lastActivityAtMs.toTimestampOrNull(),
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(
    tableName = "khata_entries",
    indices = [Index(value = ["customerId"]), Index(value = ["createdAtMs"])]
)
data class KhataEntryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val customerId: String,
    val type: String = KhataEntryType.CREDIT.name,
    val amount: Double = 0.0,
    val balanceAfter: Double = 0.0,
    val billId: String = "",
    val invoiceNumber: String = "",
    val note: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    val createdAtMs: Long
) {
    fun toModel(): KhataEntry = KhataEntry(
        id = id,
        userId = userId,
        customerId = customerId,
        type = type,
        amount = amount,
        balanceAfter = balanceAfter,
        billId = billId,
        invoiceNumber = invoiceNumber,
        note = note,
        paymentMode = paymentMode,
        createdAt = createdAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "business_settings")
data class BusinessSettingsEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val businessName: String = "My Store",
    val currencySymbol: String = "₹",
    val defaultTaxRate: Double = 0.0,
    val invoicePrefix: String = "INV",
    val nextInvoiceSeq: Long = 1001L,
    val upiId: String = "",
    val receiptPhone: String = "",
    val receiptAddress: String = "",
    val receiptGstin: String = "",
    val receiptHeaderNote: String = "",
    val receiptFooterNote: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): BusinessSettings = BusinessSettings(
        id = id,
        userId = userId,
        businessName = businessName,
        currencySymbol = currencySymbol,
        defaultTaxRate = defaultTaxRate,
        invoicePrefix = invoicePrefix,
        nextInvoiceSeq = nextInvoiceSeq,
        upiId = upiId,
        receiptPhone = receiptPhone,
        receiptAddress = receiptAddress,
        receiptGstin = receiptGstin,
        receiptHeaderNote = receiptHeaderNote,
        receiptFooterNote = receiptFooterNote,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "purchases")
data class PurchaseEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val supplierName: String,
    val supplierPhone: String = "",
    val invoiceNumber: String = "",
    val paymentStatus: String = PurchasePaymentStatus.UNPAID.name,
    val itemsJson: String = "[]",
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val amountPaid: Double = 0.0,
    val balanceDue: Double = 0.0,
    val notes: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): Purchase = Purchase(
        id = id,
        userId = userId,
        supplierName = supplierName,
        supplierPhone = supplierPhone,
        invoiceNumber = invoiceNumber,
        paymentStatus = paymentStatus,
        items = decodePurchaseLineItems(itemsJson),
        subtotal = subtotal,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        total = total,
        amountPaid = amountPaid,
        balanceDue = balanceDue,
        notes = notes,
        paymentMode = paymentMode,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "purchase_returns")
data class PurchaseReturnEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val returnNumber: String = "",
    val linkedPurchaseId: String = "",
    val linkedInvoiceNumber: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val reason: String = PurchaseReturnReason.DAMAGED.name,
    val settlementStatus: String = ReturnSettlementStatus.PENDING_CREDIT.name,
    val itemsJson: String = "[]",
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val notes: String = "",
    val paymentMode: String = PaymentMode.CASH.name,
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): PurchaseReturn = PurchaseReturn(
        id = id,
        userId = userId,
        returnNumber = returnNumber,
        linkedPurchaseId = linkedPurchaseId,
        linkedInvoiceNumber = linkedInvoiceNumber,
        supplierName = supplierName,
        supplierPhone = supplierPhone,
        reason = reason,
        settlementStatus = settlementStatus,
        items = decodePurchaseLineItems(itemsJson),
        subtotal = subtotal,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        total = total,
        notes = notes,
        paymentMode = paymentMode,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "voice_shortcuts")
data class VoiceShortcutEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val label: String,
    val promptText: String = "",
    val defaultStatus: String = BillStatus.PENDING.name,
    val languageTag: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): VoiceShortcut = VoiceShortcut(
        id = id,
        userId = userId,
        label = label,
        promptText = promptText,
        defaultStatus = defaultStatus,
        languageTag = languageTag,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "purchase_orders")
data class PurchaseOrderEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val poNumber: String = "",
    val supplierName: String = "",
    val supplierPhone: String = "",
    val status: String = PurchaseOrderStatus.DRAFT.name,
    val itemsJson: String = "[]",
    val subtotal: Double = 0.0,
    val taxPercent: Double = 0.0,
    val taxAmount: Double = 0.0,
    val total: Double = 0.0,
    val linkedPurchaseId: String = "",
    val notes: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): PurchaseOrder = PurchaseOrder(
        id = id,
        userId = userId,
        poNumber = poNumber,
        supplierName = supplierName,
        supplierPhone = supplierPhone,
        status = status,
        items = decodePurchaseLineItems(itemsJson),
        subtotal = subtotal,
        taxPercent = taxPercent,
        taxAmount = taxAmount,
        total = total,
        linkedPurchaseId = linkedPurchaseId,
        notes = notes,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "cash_entries")
data class CashEntryEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val direction: String = CashDirection.OUT.name,
    val category: String = CashCategory.EXPENSE.name,
    val title: String = "",
    val amount: Double = 0.0,
    val paymentMode: String = PaymentMode.CASH.name,
    val entryDateKey: String = "",
    val notes: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): CashEntry = CashEntry(
        id = id,
        userId = userId,
        direction = direction,
        category = category,
        title = title,
        amount = amount,
        paymentMode = paymentMode,
        entryDateKey = entryDateKey,
        notes = notes,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}

@Entity(tableName = "item_demands")
data class ItemDemandEntity(
    @PrimaryKey val id: String,
    val userId: String,
    val itemId: String = "",
    val itemName: String = "",
    val requestedQty: Long = 1L,
    val customerName: String = "",
    val customerPhone: String = "",
    val priority: String = DemandPriority.NORMAL.name,
    val status: String = DemandStatus.WAITING.name,
    val notes: String = "",
    val createdAtMs: Long,
    val updatedAtMs: Long
) {
    fun toModel(): ItemDemandRequest = ItemDemandRequest(
        id = id,
        userId = userId,
        itemId = itemId,
        itemName = itemName,
        requestedQty = requestedQty,
        customerName = customerName,
        customerPhone = customerPhone,
        priority = priority,
        status = status,
        notes = notes,
        createdAt = createdAtMs.toTimestampOrNull(),
        updatedAt = updatedAtMs.toTimestampOrNull()
    )
}
