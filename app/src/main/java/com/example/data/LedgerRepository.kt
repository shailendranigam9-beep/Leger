package com.example.data

import androidx.room.withTransaction
import com.example.data.local.BillEntity
import com.example.data.local.BusinessSettingsEntity
import com.example.data.local.CashEntryEntity
import com.example.data.local.InventoryEntity
import com.example.data.local.ItemDemandEntity
import com.example.data.local.KhataAccountEntity
import com.example.data.local.KhataEntryEntity
import com.example.data.local.LedgerDatabase
import com.example.data.local.PurchaseEntity
import com.example.data.local.PurchaseOrderEntity
import com.example.data.local.PurchaseReturnEntity
import com.example.data.local.VoiceShortcutEntity
import com.example.data.local.encodeBillLineItems
import com.example.data.local.encodePurchaseLineItems
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.util.UUID
import kotlin.math.max

/**
 * Local-only Room/SQLite implementation of LedgerRepository.
 * Keeps all store records securely on-device without requiring Google Sign-In.
 */
class LedgerRepository(
    private val db: LedgerDatabase
) {
    private val dao = db.ledgerDao()

    private fun newId(): String = UUID.randomUUID().toString()
    private fun nowMs(): Long = System.currentTimeMillis()
    private fun roundMoney(value: Double): Double = roundMoneyAmount(value)

    // ---- Reactive Streams ----

    fun observeInventory(userId: String): Flow<List<InventoryItem>> =
        dao.observeInventory().map { rows -> rows.map { it.toModel() } }

    fun observeBills(userId: String): Flow<List<Bill>> =
        dao.observeBills().map { rows -> rows.map { it.toModel() } }

    fun observeSettings(userId: String): Flow<BusinessSettings> =
        dao.observeSettings().map { row ->
            row?.toModel() ?: BusinessSettings(userId = userId, currencySymbol = "₹")
        }

    fun observeKhataAccounts(userId: String): Flow<List<KhataAccount>> =
        dao.observeKhataAccounts().map { rows -> rows.map { it.toModel() } }

    fun observeKhataEntries(userId: String, customerId: String): Flow<List<KhataEntry>> =
        dao.observeKhataEntries(customerId).map { rows -> rows.map { it.toModel() } }

    fun observePurchases(userId: String): Flow<List<Purchase>> =
        dao.observePurchases().map { rows -> rows.map { it.toModel() } }

    fun observePurchaseReturns(userId: String): Flow<List<PurchaseReturn>> =
        dao.observePurchaseReturns().map { rows -> rows.map { it.toModel() } }

    fun observePurchaseOrders(userId: String): Flow<List<PurchaseOrder>> =
        dao.observePurchaseOrders().map { rows -> rows.map { it.toModel() } }

    fun observeVoiceShortcuts(userId: String): Flow<List<VoiceShortcut>> =
        dao.observeVoiceShortcuts().map { rows -> rows.map { it.toModel() } }

    fun observeCashEntries(userId: String): Flow<List<CashEntry>> =
        dao.observeCashEntries().map { rows -> rows.map { it.toModel() } }

    fun observeItemDemands(userId: String): Flow<List<ItemDemandRequest>> =
        dao.observeItemDemands().map { rows -> rows.map { it.toModel() } }

    // ---- Inventory ----

    suspend fun saveInventoryItem(
        userId: String,
        existingId: String?,
        name: String,
        sku: String,
        category: String,
        unitPrice: Double,
        costPrice: Double,
        quantity: Long,
        lowStockThreshold: Long,
        unit: String
    ): Result<Unit> {
        val cleanName = name.trim()
        val cleanSku = sku.trim()
        val cleanCategory = category.trim().ifEmpty { "General" }
        val cleanUnit = unit.trim().ifEmpty { "pcs" }
        if (cleanName.isEmpty() || cleanName.length > 120) {
            return Result.failure(IllegalArgumentException("Product name must be 1–120 characters."))
        }
        if (unitPrice < 0.0 || !unitPrice.isFinite() || costPrice < 0.0 || !costPrice.isFinite()) {
            return Result.failure(IllegalArgumentException("Prices cannot be negative."))
        }
        return runSafe {
            val now = nowMs()
            val id = existingId?.takeIf { it.isNotBlank() } ?: newId()
            val existing = existingId?.takeIf { it.isNotBlank() }?.let { dao.getInventoryById(it) }
            dao.upsertInventory(
                InventoryEntity(
                    id = id,
                    userId = userId,
                    name = cleanName,
                    sku = cleanSku.take(40),
                    category = cleanCategory.take(50),
                    unitPrice = roundMoney(unitPrice),
                    costPrice = roundMoney(costPrice),
                    quantity = quantity.coerceIn(0L, 10_000_000L),
                    lowStockThreshold = lowStockThreshold.coerceIn(0L, 1_000_000L),
                    unit = cleanUnit.take(20),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
        }
    }

    suspend fun adjustStockQuantity(
        userId: String,
        itemId: String,
        newQuantity: Long
    ): Result<Unit> = runSafe {
        dao.updateInventoryQty(itemId, newQuantity.coerceIn(0L, 10_000_000L), nowMs())
    }

    suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit> = runSafe {
        dao.deleteInventory(itemId)
    }

    // ---- Billing ----

    private data class BillTotals(
        val items: List<BillLineItem>,
        val subtotal: Double,
        val discountPercent: Double,
        val discountAmount: Double,
        val taxPercent: Double,
        val taxAmount: Double,
        val total: Double
    )

    private fun computeBillTotals(
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double
    ): BillTotals {
        val cleanItems = items.map {
            BillLineItem(
                itemId = it.itemId,
                name = it.name.trim().take(120),
                quantity = it.quantity.coerceAtLeast(1L),
                unitPrice = roundMoney(it.unitPrice.coerceAtLeast(0.0))
            )
        }
        val safeDiscPct = discountPercent.coerceIn(0.0, 100.0)
        val safeTaxPct = taxPercent.coerceIn(0.0, 100.0)
        val subtotal = roundMoney(cleanItems.sumOf { it.quantity * it.unitPrice })
        val discountAmount = roundMoney(subtotal * (safeDiscPct / 100.0))
        val taxable = max(0.0, subtotal - discountAmount)
        val taxAmount = roundMoney(taxable * (safeTaxPct / 100.0))
        val total = roundMoney(taxable + taxAmount)
        return BillTotals(cleanItems, subtotal, safeDiscPct, discountAmount, safeTaxPct, taxAmount, total)
    }

    private suspend fun nextInvoiceAndBumpSeq(userId: String, fallbackSettings: BusinessSettings, now: Long): String {
        val stored = dao.getSettings()
        val prefix = (stored?.invoicePrefix ?: fallbackSettings.invoicePrefix).trim().ifEmpty { "INV" }
        val seq = (stored?.nextInvoiceSeq ?: fallbackSettings.nextInvoiceSeq).coerceAtLeast(1L)
        val invoiceNumber = "$prefix-$seq"
        dao.upsertSettings(
            BusinessSettingsEntity(
                id = "profile",
                userId = userId,
                businessName = stored?.businessName ?: fallbackSettings.businessName,
                currencySymbol = stored?.currencySymbol ?: fallbackSettings.currencySymbol,
                defaultTaxRate = stored?.defaultTaxRate ?: fallbackSettings.defaultTaxRate,
                invoicePrefix = prefix,
                nextInvoiceSeq = seq + 1L,
                upiId = stored?.upiId ?: fallbackSettings.upiId,
                receiptPhone = stored?.receiptPhone ?: fallbackSettings.receiptPhone,
                receiptAddress = stored?.receiptAddress ?: fallbackSettings.receiptAddress,
                receiptGstin = stored?.receiptGstin ?: fallbackSettings.receiptGstin,
                receiptHeaderNote = stored?.receiptHeaderNote ?: fallbackSettings.receiptHeaderNote,
                receiptFooterNote = stored?.receiptFooterNote ?: fallbackSettings.receiptFooterNote,
                createdAtMs = stored?.createdAtMs ?: now,
                updatedAtMs = now
            )
        )
        return invoiceNumber
    }

    private suspend fun applyStockAndKhataInTx(
        userId: String,
        billId: String,
        invoiceNumber: String,
        customerName: String,
        customerPhone: String,
        items: List<BillLineItem>,
        total: Double,
        recordToKhata: Boolean,
        amountPaidNow: Double,
        khataAccountSnapshot: KhataAccount?,
        paymentMode: PaymentMode,
        now: Long
    ): Triple<Double, Double, String> {
        // Deduct stock for linked inventory items
        val deductById = mutableMapOf<String, Long>()
        items.forEach { line ->
            if (line.itemId.isNotBlank() && line.quantity > 0L) {
                deductById[line.itemId] = (deductById[line.itemId] ?: 0L) + line.quantity
            }
        }
        deductById.forEach { (itemId, qty) ->
            val current = dao.getInventoryById(itemId) ?: return@forEach
            dao.updateInventoryQty(itemId, (current.quantity - qty).coerceAtLeast(0L), now)
        }

        if (!recordToKhata) {
            val paid = roundMoney(amountPaidNow.coerceIn(0.0, total))
            return Triple(paid, 0.0, "")
        }

        val paid = roundMoney(amountPaidNow.coerceIn(0.0, total))
        val credit = roundMoney(max(0.0, total - paid))
        if (credit <= 0.005) {
            return Triple(paid, 0.0, khataAccountSnapshot?.id.orEmpty())
        }

        val normKey = normalizeKhataKey(customerName, customerPhone)
        val existingAcct = khataAccountSnapshot?.id?.takeIf { it.isNotBlank() }?.let { dao.getKhataAccountById(it) }
            ?: if (normKey.isNotEmpty()) dao.getKhataAccountByKey(normKey) else null

        val acctId = existingAcct?.id ?: newId()
        val newBalance = roundMoney((existingAcct?.currentBalance ?: 0.0) + credit)
        val newCreditTotal = roundMoney((existingAcct?.totalCreditGiven ?: 0.0) + credit)
        dao.upsertKhataAccount(
            KhataAccountEntity(
                id = acctId,
                userId = userId,
                customerName = existingAcct?.customerName ?: customerName.ifBlank { "Customer" },
                customerPhone = existingAcct?.customerPhone?.ifBlank { customerPhone } ?: customerPhone,
                normalizedKey = existingAcct?.normalizedKey?.ifBlank { normKey } ?: normKey,
                currentBalance = newBalance,
                totalCreditGiven = newCreditTotal,
                totalRepaid = existingAcct?.totalRepaid ?: 0.0,
                notes = existingAcct?.notes.orEmpty(),
                lastActivityAtMs = now,
                createdAtMs = existingAcct?.createdAtMs ?: now,
                updatedAtMs = now
            )
        )
        dao.upsertKhataEntry(
            KhataEntryEntity(
                id = newId(),
                userId = userId,
                customerId = acctId,
                type = KhataEntryType.CREDIT.name,
                amount = credit,
                balanceAfter = newBalance,
                billId = billId,
                invoiceNumber = invoiceNumber,
                note = "Bill $invoiceNumber",
                paymentMode = paymentMode.name,
                createdAtMs = now
            )
        )
        return Triple(paid, credit, acctId)
    }

    suspend fun createBill(
        userId: String,
        currentSettings: BusinessSettings,
        settingsExistsInDb: Boolean,
        customerName: String,
        customerPhone: String,
        status: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        inventorySnapshot: List<InventoryItem>,
        recordToKhata: Boolean = false,
        amountPaidNow: Double = 0.0,
        khataAccountSnapshot: KhataAccount? = null,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<String> {
        val cleanCustomer = customerName.trim().ifEmpty { "Walk-in Customer" }.take(100)
        val cleanPhone = customerPhone.trim().take(30)
        val cleanNotes = notes.trim().take(300)
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one item."))

        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val billId = newId()
                val totals = computeBillTotals(items, discountPercent, taxPercent)
                val invoiceNumber = nextInvoiceAndBumpSeq(userId, currentSettings, now)
                val initialPaid = when {
                    recordToKhata -> amountPaidNow
                    status == BillStatus.PAID -> totals.total
                    else -> 0.0
                }
                val (paid, credit, khataId) = applyStockAndKhataInTx(
                    userId = userId,
                    billId = billId,
                    invoiceNumber = invoiceNumber,
                    customerName = cleanCustomer,
                    customerPhone = cleanPhone,
                    items = totals.items,
                    total = totals.total,
                    recordToKhata = recordToKhata,
                    amountPaidNow = initialPaid,
                    khataAccountSnapshot = khataAccountSnapshot,
                    paymentMode = paymentMode,
                    now = now
                )
                val effectiveStatus = when {
                    recordToKhata && credit > 0.005 -> BillStatus.PENDING
                    status == BillStatus.PAID || paid >= totals.total - 0.005 -> BillStatus.PAID
                    else -> status
                }
                dao.upsertBill(
                    BillEntity(
                        id = billId,
                        userId = userId,
                        invoiceNumber = invoiceNumber,
                        customerName = cleanCustomer,
                        customerPhone = cleanPhone,
                        status = effectiveStatus.name,
                        itemsJson = encodeBillLineItems(totals.items),
                        subtotal = totals.subtotal,
                        discountPercent = totals.discountPercent,
                        discountAmount = totals.discountAmount,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        notes = cleanNotes,
                        amountPaid = paid,
                        creditAmount = credit,
                        khataCustomerId = khataId,
                        holdTag = "",
                        paymentMode = paymentMode.name,
                        paidAtMs = if (effectiveStatus == BillStatus.PAID || paid > 0.005) now else null,
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                )
                invoiceNumber
            }
        }
    }

    suspend fun updateBillStatus(
        userId: String,
        billId: String,
        newStatus: BillStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> = runSafe {
        val existing = dao.getBillById(billId) ?: return@runSafe
        val now = nowMs()
        dao.updateBill(
            existing.copy(
                status = newStatus.name,
                amountPaid = if (newStatus == BillStatus.PAID) existing.total else existing.amountPaid,
                paymentMode = paymentMode?.name ?: existing.paymentMode,
                paidAtMs = if (newStatus == BillStatus.PAID) (existing.paidAtMs ?: now) else existing.paidAtMs,
                updatedAtMs = now
            )
        )
    }

    data class SavedHeldBillRef(
        val billId: String,
        val invoiceNumber: String,
        val isUpdate: Boolean
    )

    suspend fun saveOrUpdateHeldBill(
        userId: String,
        currentSettings: BusinessSettings,
        settingsExistsInDb: Boolean,
        existingBillId: String?,
        existingInvoiceNumber: String?,
        holdTag: String,
        customerName: String,
        customerPhone: String,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String
    ): Result<SavedHeldBillRef> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one item to hold."))
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val totals = computeBillTotals(items, discountPercent, taxPercent)
                val existing = existingBillId?.takeIf { it.isNotBlank() }?.let { dao.getBillById(it) }
                val isUpdate = existing != null
                val billId = existing?.id ?: newId()
                val invoiceNumber = existing?.invoiceNumber
                    ?: existingInvoiceNumber?.takeIf { it.isNotBlank() }
                    ?: nextInvoiceAndBumpSeq(userId, currentSettings, now)
                dao.upsertBill(
                    BillEntity(
                        id = billId,
                        userId = userId,
                        invoiceNumber = invoiceNumber,
                        customerName = customerName.trim().ifEmpty { "Walk-in Customer" }.take(100),
                        customerPhone = customerPhone.trim().take(30),
                        status = BillStatus.DRAFT.name,
                        itemsJson = encodeBillLineItems(totals.items),
                        subtotal = totals.subtotal,
                        discountPercent = totals.discountPercent,
                        discountAmount = totals.discountAmount,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        notes = notes.trim().take(300),
                        amountPaid = 0.0,
                        creditAmount = 0.0,
                        khataCustomerId = "",
                        holdTag = holdTag.trim().take(60),
                        paymentMode = PaymentMode.CASH.name,
                        paidAtMs = null,
                        createdAtMs = existing?.createdAtMs ?: now,
                        updatedAtMs = now
                    )
                )
                SavedHeldBillRef(billId = billId, invoiceNumber = invoiceNumber, isUpdate = isUpdate)
            }
        }
    }

    suspend fun finalizeHeldBill(
        userId: String,
        billId: String,
        invoiceNumber: String,
        customerName: String,
        customerPhone: String,
        targetStatus: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        inventorySnapshot: List<InventoryItem>,
        recordToKhata: Boolean = false,
        amountPaidNow: Double = 0.0,
        khataAccountSnapshot: KhataAccount? = null,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<String> {
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one item."))
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val existing = dao.getBillById(billId)
                    ?: throw IllegalStateException("Held bill not found.")
                val totals = computeBillTotals(items, discountPercent, taxPercent)
                val cleanCustomer = customerName.trim().ifEmpty { "Walk-in Customer" }.take(100)
                val cleanPhone = customerPhone.trim().take(30)
                val initialPaid = when {
                    recordToKhata -> amountPaidNow
                    targetStatus == BillStatus.PAID -> totals.total
                    else -> 0.0
                }
                val (paid, credit, khataId) = applyStockAndKhataInTx(
                    userId = userId,
                    billId = billId,
                    invoiceNumber = invoiceNumber.ifBlank { existing.invoiceNumber },
                    customerName = cleanCustomer,
                    customerPhone = cleanPhone,
                    items = totals.items,
                    total = totals.total,
                    recordToKhata = recordToKhata,
                    amountPaidNow = initialPaid,
                    khataAccountSnapshot = khataAccountSnapshot,
                    paymentMode = paymentMode,
                    now = now
                )
                val effectiveStatus = when {
                    recordToKhata && credit > 0.005 -> BillStatus.PENDING
                    targetStatus == BillStatus.PAID || paid >= totals.total - 0.005 -> BillStatus.PAID
                    else -> BillStatus.PENDING
                }
                dao.updateBill(
                    existing.copy(
                        customerName = cleanCustomer,
                        customerPhone = cleanPhone,
                        status = effectiveStatus.name,
                        itemsJson = encodeBillLineItems(totals.items),
                        subtotal = totals.subtotal,
                        discountPercent = totals.discountPercent,
                        discountAmount = totals.discountAmount,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        notes = notes.trim().take(300),
                        amountPaid = paid,
                        creditAmount = credit,
                        khataCustomerId = khataId,
                        holdTag = "",
                        paymentMode = paymentMode.name,
                        paidAtMs = if (effectiveStatus == BillStatus.PAID || paid > 0.005) now else null,
                        updatedAtMs = now
                    )
                )
                existing.invoiceNumber
            }
        }
    }

    suspend fun updateBillNotes(userId: String, billId: String, notes: String): Result<Unit> = runSafe {
        val existing = dao.getBillById(billId) ?: return@runSafe
        dao.updateBill(existing.copy(notes = notes.trim().take(300), updatedAtMs = nowMs()))
    }

    suspend fun deleteBill(userId: String, billId: String): Result<Unit> = runSafe {
        dao.deleteBill(billId)
    }

    // ---- Settings ----

    suspend fun saveSettings(
        userId: String,
        existsInDb: Boolean,
        businessName: String,
        currencySymbol: String,
        defaultTaxRate: Double,
        invoicePrefix: String,
        nextInvoiceSeq: Long,
        upiId: String = ""
    ): Result<Unit> = runSafe {
        val now = nowMs()
        val stored = dao.getSettings()
        dao.upsertSettings(
            BusinessSettingsEntity(
                id = "profile",
                userId = userId,
                businessName = businessName.trim().ifEmpty { "My Store" }.take(100),
                currencySymbol = currencySymbol.trim().ifEmpty { "₹" }.take(8),
                defaultTaxRate = defaultTaxRate.coerceIn(0.0, 100.0),
                invoicePrefix = invoicePrefix.trim().ifEmpty { "INV" }.take(12),
                nextInvoiceSeq = max(stored?.nextInvoiceSeq ?: 1001L, nextInvoiceSeq).coerceAtLeast(1L),
                upiId = upiId.trim().take(100),
                receiptPhone = stored?.receiptPhone.orEmpty(),
                receiptAddress = stored?.receiptAddress.orEmpty(),
                receiptGstin = stored?.receiptGstin.orEmpty(),
                receiptHeaderNote = stored?.receiptHeaderNote.orEmpty(),
                receiptFooterNote = stored?.receiptFooterNote.orEmpty(),
                createdAtMs = stored?.createdAtMs ?: now,
                updatedAtMs = now
            )
        )
    }

    suspend fun saveReceiptTemplateSettings(
        userId: String,
        existsInDb: Boolean,
        currentSettings: BusinessSettings,
        receiptPhone: String,
        receiptAddress: String,
        receiptGstin: String,
        receiptHeaderNote: String,
        receiptFooterNote: String
    ): Result<Unit> = runSafe {
        val now = nowMs()
        val stored = dao.getSettings()
        dao.upsertSettings(
            BusinessSettingsEntity(
                id = "profile",
                userId = userId,
                businessName = stored?.businessName ?: currentSettings.businessName,
                currencySymbol = stored?.currencySymbol ?: currentSettings.currencySymbol,
                defaultTaxRate = stored?.defaultTaxRate ?: currentSettings.defaultTaxRate,
                invoicePrefix = stored?.invoicePrefix ?: currentSettings.invoicePrefix,
                nextInvoiceSeq = stored?.nextInvoiceSeq ?: currentSettings.nextInvoiceSeq,
                upiId = stored?.upiId ?: currentSettings.upiId,
                receiptPhone = receiptPhone.trim().take(30),
                receiptAddress = receiptAddress.trim().take(200),
                receiptGstin = receiptGstin.trim().take(30),
                receiptHeaderNote = receiptHeaderNote.trim().take(160),
                receiptFooterNote = receiptFooterNote.trim().take(160),
                createdAtMs = stored?.createdAtMs ?: now,
                updatedAtMs = now
            )
        )
    }

    // ---- Khata ----

    suspend fun saveKhataCustomer(
        userId: String,
        existingId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
        openingCredit: Double = 0.0
    ): Result<Unit> {
        val cleanName = customerName.trim()
        if (cleanName.isEmpty()) return Result.failure(IllegalArgumentException("Customer name is required."))
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val existing = existingId?.takeIf { it.isNotBlank() }?.let { dao.getKhataAccountById(it) }
                val id = existing?.id ?: newId()
                val cleanPhone = customerPhone.trim().take(30)
                val openCredit = if (existing == null) roundMoney(openingCredit.coerceAtLeast(0.0)) else 0.0
                dao.upsertKhataAccount(
                    KhataAccountEntity(
                        id = id,
                        userId = userId,
                        customerName = cleanName.take(100),
                        customerPhone = cleanPhone,
                        normalizedKey = normalizeKhataKey(cleanName, cleanPhone),
                        currentBalance = existing?.currentBalance ?: openCredit,
                        totalCreditGiven = existing?.totalCreditGiven ?: openCredit,
                        totalRepaid = existing?.totalRepaid ?: 0.0,
                        notes = notes.trim().take(300),
                        lastActivityAtMs = now,
                        createdAtMs = existing?.createdAtMs ?: now,
                        updatedAtMs = now
                    )
                )
                if (existing == null && openCredit > 0.005) {
                    dao.upsertKhataEntry(
                        KhataEntryEntity(
                            id = newId(),
                            userId = userId,
                            customerId = id,
                            type = KhataEntryType.CREDIT.name,
                            amount = openCredit,
                            balanceAfter = openCredit,
                            note = "Opening balance",
                            paymentMode = PaymentMode.CASH.name,
                            createdAtMs = now
                        )
                    )
                }
            }
        }
    }

    suspend fun recordKhataPayment(
        userId: String,
        account: KhataAccount,
        amount: Double,
        isSettlement: Boolean,
        note: String,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<Double> = runSafe {
        db.withTransaction {
            val now = nowMs()
            val current = dao.getKhataAccountById(account.id)
                ?: throw IllegalStateException("Khata account not found.")
            val payAmt = roundMoney(
                if (isSettlement) current.currentBalance
                else amount.coerceIn(0.0, current.currentBalance)
            )
            if (payAmt <= 0.005) return@withTransaction current.currentBalance
            val nextBal = roundMoney(max(0.0, current.currentBalance - payAmt))
            val nextRepaid = roundMoney(current.totalRepaid + payAmt)
            dao.upsertKhataAccount(
                current.copy(
                    currentBalance = nextBal,
                    totalRepaid = nextRepaid,
                    lastActivityAtMs = now,
                    updatedAtMs = now
                )
            )
            dao.upsertKhataEntry(
                KhataEntryEntity(
                    id = newId(),
                    userId = userId,
                    customerId = current.id,
                    type = if (isSettlement || nextBal <= 0.005) KhataEntryType.SETTLEMENT.name else KhataEntryType.PAYMENT.name,
                    amount = payAmt,
                    balanceAfter = nextBal,
                    note = note.trim().take(300),
                    paymentMode = paymentMode.name,
                    createdAtMs = now
                )
            )
            nextBal
        }
    }

    suspend fun recordStandaloneKhataCredit(
        userId: String,
        account: KhataAccount,
        amount: Double,
        note: String
    ): Result<Double> {
        val cleanAmt = roundMoney(amount)
        if (cleanAmt <= 0.0) return Result.failure(IllegalArgumentException("Credit amount must be greater than zero."))
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val current = dao.getKhataAccountById(account.id)
                    ?: throw IllegalStateException("Khata account not found.")
                val nextBal = roundMoney(current.currentBalance + cleanAmt)
                val nextGiven = roundMoney(current.totalCreditGiven + cleanAmt)
                dao.upsertKhataAccount(
                    current.copy(
                        currentBalance = nextBal,
                        totalCreditGiven = nextGiven,
                        lastActivityAtMs = now,
                        updatedAtMs = now
                    )
                )
                dao.upsertKhataEntry(
                    KhataEntryEntity(
                        id = newId(),
                        userId = userId,
                        customerId = current.id,
                        type = KhataEntryType.CREDIT.name,
                        amount = cleanAmt,
                        balanceAfter = nextBal,
                        note = note.trim().take(300),
                        paymentMode = PaymentMode.CASH.name,
                        createdAtMs = now
                    )
                )
                nextBal
            }
        }
    }

    suspend fun deleteKhataAccount(userId: String, customerId: String): Result<Unit> = runSafe {
        db.withTransaction {
            dao.deleteKhataEntriesForCustomer(customerId)
            dao.deleteKhataAccount(customerId)
        }
    }

    // ---- Purchases ----

    suspend fun createPurchase(
        userId: String,
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        inventorySnapshot: List<InventoryItem>,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<Unit> {
        val cleanSupplier = supplierName.trim()
        if (cleanSupplier.isEmpty()) return Result.failure(IllegalArgumentException("Supplier name is required."))
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one item."))
        val normalized = items.map {
            PurchaseLineItem(it.itemId, it.name.trim().take(120), it.quantity.coerceAtLeast(1L), roundMoney(it.unitCost.coerceAtLeast(0.0)))
        }
        val totals = computePurchaseTotals(normalized, taxPercent, paymentStatus, amountPaidNow)
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                dao.upsertPurchase(
                    PurchaseEntity(
                        id = newId(),
                        userId = userId,
                        supplierName = cleanSupplier.take(100),
                        supplierPhone = supplierPhone.trim().take(30),
                        invoiceNumber = invoiceNumber.trim().take(40),
                        paymentStatus = totals.paymentStatus.name,
                        itemsJson = encodePurchaseLineItems(normalized),
                        subtotal = totals.subtotal,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        amountPaid = totals.amountPaid,
                        balanceDue = totals.balanceDue,
                        notes = notes.trim().take(300),
                        paymentMode = paymentMode.name,
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                )
                normalized.forEach { line ->
                    if (line.itemId.isNotBlank()) {
                        val existing = dao.getInventoryById(line.itemId) ?: return@forEach
                        dao.updateInventoryQtyAndCost(
                            id = line.itemId,
                            quantity = (existing.quantity + line.quantity).coerceAtMost(10_000_000L),
                            costPrice = roundMoney(line.unitCost),
                            updatedAtMs = now
                        )
                    }
                }
            }
        }
    }

    suspend fun recordPurchasePayment(
        userId: String,
        purchase: Purchase,
        additionalPayment: Double,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<PurchasePaymentStatus> = runSafe {
        val now = nowMs()
        val existing = dao.getPurchaseById(purchase.id)
            ?: throw IllegalStateException("Purchase not found.")
        val addAmt = roundMoney(additionalPayment.coerceIn(0.0, existing.balanceDue))
        val nextPaid = roundMoney(existing.amountPaid + addAmt)
        val nextDue = roundMoney(max(0.0, existing.total - nextPaid))
        val nextStatus = when {
            nextDue <= 0.005 -> PurchasePaymentStatus.PAID
            nextPaid <= 0.005 -> PurchasePaymentStatus.UNPAID
            else -> PurchasePaymentStatus.PARTIAL
        }
        dao.upsertPurchase(
            existing.copy(
                amountPaid = nextPaid,
                balanceDue = nextDue,
                paymentStatus = nextStatus.name,
                paymentMode = paymentMode.name,
                updatedAtMs = now
            )
        )
        nextStatus
    }

    suspend fun updatePurchaseNotes(userId: String, purchaseId: String, notes: String): Result<Unit> = runSafe {
        val existing = dao.getPurchaseById(purchaseId) ?: return@runSafe
        dao.upsertPurchase(existing.copy(notes = notes.trim().take(300), updatedAtMs = nowMs()))
    }

    suspend fun deletePurchase(userId: String, purchaseId: String): Result<Unit> = runSafe {
        dao.deletePurchase(purchaseId)
    }

    // ---- Purchase Returns (Debit Notes) ----

    suspend fun createPurchaseReturn(
        userId: String,
        returnNumber: String,
        linkedPurchaseId: String,
        linkedInvoiceNumber: String,
        supplierName: String,
        supplierPhone: String,
        reason: PurchaseReturnReason,
        settlementStatus: ReturnSettlementStatus,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        inventorySnapshot: List<InventoryItem>
    ): Result<Int> {
        val cleanSupplier = supplierName.trim()
        if (cleanSupplier.isEmpty()) return Result.failure(IllegalArgumentException("Supplier name is required."))
        if (items.isEmpty()) return Result.failure(IllegalArgumentException("Add at least one item."))
        val normalized = items.map {
            PurchaseLineItem(it.itemId, it.name.trim().take(120), it.quantity.coerceAtLeast(1L), roundMoney(it.unitCost.coerceAtLeast(0.0)))
        }
        val totals = computePurchaseReturnTotals(normalized, taxPercent)
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val invById = inventorySnapshot.associateBy { it.id }
                val deductions = computeStockDeductions(normalized, invById)
                dao.upsertPurchaseReturn(
                    PurchaseReturnEntity(
                        id = newId(),
                        userId = userId,
                        returnNumber = returnNumber.trim().take(40),
                        linkedPurchaseId = linkedPurchaseId,
                        linkedInvoiceNumber = linkedInvoiceNumber.trim().take(40),
                        supplierName = cleanSupplier.take(100),
                        supplierPhone = supplierPhone.trim().take(30),
                        reason = reason.name,
                        settlementStatus = settlementStatus.name,
                        itemsJson = encodePurchaseLineItems(normalized),
                        subtotal = totals.subtotal,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        notes = notes.trim().take(300),
                        paymentMode = PaymentMode.CASH.name,
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                )
                deductions.forEach { (itemId, nextQty) ->
                    dao.updateInventoryQty(itemId, nextQty.coerceAtLeast(0L), now)
                }
                deductions.size
            }
        }
    }

    suspend fun updatePurchaseReturnStatus(
        userId: String,
        returnId: String,
        newStatus: ReturnSettlementStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> = runSafe {
        val existing = dao.getPurchaseReturnById(returnId) ?: return@runSafe
        dao.upsertPurchaseReturn(
            existing.copy(
                settlementStatus = newStatus.name,
                paymentMode = paymentMode?.name ?: existing.paymentMode,
                updatedAtMs = nowMs()
            )
        )
    }

    suspend fun updatePurchaseReturnNotes(userId: String, returnId: String, notes: String): Result<Unit> = runSafe {
        val existing = dao.getPurchaseReturnById(returnId) ?: return@runSafe
        dao.upsertPurchaseReturn(existing.copy(notes = notes.trim().take(300), updatedAtMs = nowMs()))
    }

    suspend fun deletePurchaseReturn(userId: String, returnId: String): Result<Unit> = runSafe {
        dao.deletePurchaseReturn(returnId)
    }

    // ---- Voice Shortcuts ----

    suspend fun saveVoiceShortcut(
        userId: String,
        existingId: String?,
        label: String,
        promptText: String,
        defaultStatus: BillStatus,
        languageTag: String
    ): Result<Unit> {
        val cleanLabel = label.trim()
        if (cleanLabel.isEmpty()) return Result.failure(IllegalArgumentException("Shortcut label is required."))
        return runSafe {
            val now = nowMs()
            val existing = existingId?.takeIf { it.isNotBlank() }?.let { dao.getVoiceShortcutById(it) }
            dao.upsertVoiceShortcut(
                VoiceShortcutEntity(
                    id = existing?.id ?: newId(),
                    userId = userId,
                    label = cleanLabel.take(60),
                    promptText = promptText.trim().take(240),
                    defaultStatus = defaultStatus.name,
                    languageTag = languageTag.trim().take(20),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
        }
    }

    suspend fun deleteVoiceShortcut(userId: String, shortcutId: String): Result<Unit> = runSafe {
        dao.deleteVoiceShortcut(shortcutId)
    }

    // ---- Purchase Orders ----

    suspend fun createPurchaseOrdersBatch(
        userId: String,
        drafts: List<NewPurchaseOrderInput>
    ): Result<Int> {
        if (drafts.isEmpty()) return Result.failure(IllegalArgumentException("No purchase orders to create."))
        return runSafe {
            val now = nowMs()
            val entities = drafts.map { draft ->
                val normalized = draft.items.map {
                    PurchaseLineItem(it.itemId, it.name.trim().take(120), it.quantity.coerceAtLeast(1L), roundMoney(it.unitCost.coerceAtLeast(0.0)))
                }
                val totals = computePurchaseReturnTotals(normalized, draft.taxPercent)
                PurchaseOrderEntity(
                    id = newId(),
                    userId = userId,
                    poNumber = draft.poNumber.trim().take(40),
                    supplierName = draft.supplierName.trim().ifEmpty { "Pending Supplier" }.take(100),
                    supplierPhone = draft.supplierPhone.trim().take(30),
                    status = PurchaseOrderStatus.DRAFT.name,
                    itemsJson = encodePurchaseLineItems(normalized),
                    subtotal = totals.subtotal,
                    taxPercent = totals.taxPercent,
                    taxAmount = totals.taxAmount,
                    total = totals.total,
                    linkedPurchaseId = "",
                    notes = draft.notes.trim().take(300),
                    createdAtMs = now,
                    updatedAtMs = now
                )
            }
            dao.upsertPurchaseOrders(entities)
            entities.size
        }
    }

    suspend fun updatePurchaseOrderStatus(
        userId: String,
        orderId: String,
        newStatus: PurchaseOrderStatus
    ): Result<Unit> = runSafe {
        val existing = dao.getPurchaseOrderById(orderId) ?: return@runSafe
        if (existing.status == PurchaseOrderStatus.RECEIVED.name) {
            throw IllegalStateException("Received purchase orders are locked.")
        }
        dao.upsertPurchaseOrder(existing.copy(status = newStatus.name, updatedAtMs = nowMs()))
    }

    suspend fun updatePurchaseOrderNotes(userId: String, orderId: String, notes: String): Result<Unit> = runSafe {
        val existing = dao.getPurchaseOrderById(orderId) ?: return@runSafe
        dao.upsertPurchaseOrder(existing.copy(notes = notes.trim().take(300), updatedAtMs = nowMs()))
    }

    suspend fun deletePurchaseOrder(userId: String, orderId: String): Result<Unit> = runSafe {
        dao.deletePurchaseOrder(orderId)
    }

    suspend fun convertPurchaseOrderToPurchase(
        userId: String,
        order: PurchaseOrder,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        taxPercent: Double,
        notes: String,
        inventorySnapshot: List<InventoryItem>
    ): Result<Int> {
        if (order.id.isBlank()) return Result.failure(IllegalArgumentException("Invalid Purchase Order."))
        if (order.orderStatus == PurchaseOrderStatus.RECEIVED) {
            return Result.failure(IllegalArgumentException("This Purchase Order has already been received."))
        }
        val normalized = order.items.map {
            PurchaseLineItem(it.itemId, it.name.trim().take(120), it.quantity.coerceAtLeast(1L), roundMoney(it.unitCost.coerceAtLeast(0.0)))
        }
        val totals = computePurchaseTotals(normalized, taxPercent, paymentStatus, amountPaidNow)
        return runSafe {
            db.withTransaction {
                val now = nowMs()
                val existingPo = dao.getPurchaseOrderById(order.id)
                    ?: throw IllegalStateException("Purchase Order not found.")
                val purchaseId = newId()
                dao.upsertPurchase(
                    PurchaseEntity(
                        id = purchaseId,
                        userId = userId,
                        supplierName = order.supplierName.trim().take(100),
                        supplierPhone = order.supplierPhone.trim().take(30),
                        invoiceNumber = invoiceNumber.trim().take(40),
                        paymentStatus = totals.paymentStatus.name,
                        itemsJson = encodePurchaseLineItems(normalized),
                        subtotal = totals.subtotal,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        amountPaid = totals.amountPaid,
                        balanceDue = totals.balanceDue,
                        notes = notes.trim().take(300),
                        paymentMode = PaymentMode.CASH.name,
                        createdAtMs = now,
                        updatedAtMs = now
                    )
                )
                var updatedItems = 0
                normalized.forEach { line ->
                    if (line.itemId.isNotBlank()) {
                        val inv = dao.getInventoryById(line.itemId) ?: return@forEach
                        dao.updateInventoryQtyAndCost(
                            id = line.itemId,
                            quantity = (inv.quantity + line.quantity).coerceAtMost(10_000_000L),
                            costPrice = roundMoney(line.unitCost),
                            updatedAtMs = now
                        )
                        updatedItems++
                    }
                }
                dao.upsertPurchaseOrder(
                    existingPo.copy(
                        status = PurchaseOrderStatus.RECEIVED.name,
                        linkedPurchaseId = purchaseId,
                        notes = notes.trim().ifBlank { existingPo.notes }.take(300),
                        updatedAtMs = now
                    )
                )
                updatedItems
            }
        }
    }

    // ---- Day Book / Cash Entries ----

    suspend fun fetchKhataEntriesForAccounts(
        userId: String,
        accounts: List<KhataAccount>,
        minActivityMillis: Long
    ): Result<List<KhataEntry>> = runSafe {
        dao.getKhataEntriesSince(minActivityMillis).map { it.toModel() }
    }

    suspend fun saveCashEntry(
        userId: String,
        existingId: String?,
        direction: CashDirection,
        category: CashCategory,
        title: String,
        amount: Double,
        paymentMode: PaymentMode,
        entryDateKey: String,
        notes: String
    ): Result<String> {
        val cleanTitle = title.trim()
        val cleanAmount = roundMoney(amount)
        if (cleanTitle.isEmpty()) return Result.failure(IllegalArgumentException("Enter a title."))
        if (cleanAmount <= 0.0) return Result.failure(IllegalArgumentException("Amount must be greater than 0."))
        return runSafe {
            val now = nowMs()
            val existing = existingId?.takeIf { it.isNotBlank() }?.let { dao.getCashEntryById(it) }
            val id = existing?.id ?: newId()
            dao.upsertCashEntry(
                CashEntryEntity(
                    id = id,
                    userId = userId,
                    direction = direction.name,
                    category = category.name,
                    title = cleanTitle.take(100),
                    amount = cleanAmount,
                    paymentMode = paymentMode.name,
                    entryDateKey = entryDateKey.trim().take(12),
                    notes = notes.trim().take(300),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            id
        }
    }

    suspend fun deleteCashEntry(userId: String, entryId: String): Result<Unit> = runSafe {
        dao.deleteCashEntry(entryId)
    }

    // ---- Item Demands ----

    suspend fun saveItemDemand(
        userId: String,
        existingId: String?,
        itemId: String,
        itemName: String,
        requestedQty: Long,
        customerName: String,
        customerPhone: String,
        priority: DemandPriority,
        status: DemandStatus,
        notes: String
    ): Result<String> {
        val cleanItem = itemName.trim()
        if (cleanItem.isEmpty()) return Result.failure(IllegalArgumentException("Item name is required."))
        if (requestedQty < 1L) return Result.failure(IllegalArgumentException("Quantity must be at least 1."))
        return runSafe {
            val now = nowMs()
            val existing = existingId?.takeIf { it.isNotBlank() }?.let { dao.getItemDemandById(it) }
            val id = existing?.id ?: newId()
            dao.upsertItemDemand(
                ItemDemandEntity(
                    id = id,
                    userId = userId,
                    itemId = itemId.trim(),
                    itemName = cleanItem.take(120),
                    requestedQty = requestedQty.coerceIn(1L, 1_000_000L),
                    customerName = customerName.trim().take(100),
                    customerPhone = customerPhone.trim().take(30),
                    priority = priority.name,
                    status = status.name,
                    notes = notes.trim().take(300),
                    createdAtMs = existing?.createdAtMs ?: now,
                    updatedAtMs = now
                )
            )
            id
        }
    }

    suspend fun updateItemDemandStatus(
        userId: String,
        demandId: String,
        status: DemandStatus
    ): Result<Unit> = runSafe {
        val existing = dao.getItemDemandById(demandId) ?: return@runSafe
        dao.upsertItemDemand(existing.copy(status = status.name, updatedAtMs = nowMs()))
    }

    suspend fun deleteItemDemand(userId: String, demandId: String): Result<Unit> = runSafe {
        dao.deleteItemDemand(demandId)
    }

    private suspend inline fun <T> runSafe(crossinline block: suspend () -> T): Result<T> =
        try {
            Result.success(block())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
}

data class NewPurchaseOrderInput(
    val poNumber: String,
    val supplierName: String,
    val supplierPhone: String,
    val items: List<PurchaseLineItem>,
    val taxPercent: Double,
    val notes: String
)
