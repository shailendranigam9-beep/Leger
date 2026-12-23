package com.example.data

import android.content.Context
import android.util.Log
import com.google.firebase.Timestamp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.Date
import java.util.UUID
import kotlin.math.max

/**
 * Local offline-first LedgerRepository backed by an atomic JSON file in app internal storage.
 * No login, Firebase Auth, Firestore, or google-services.json required.
 */
class LedgerRepository(private val dbFile: File) {

    constructor(context: Context) : this(File(context.applicationContext.filesDir, DB_FILE_NAME))

    companion object {
        const val LOCAL_USER_ID = "local_user"
        private const val DB_FILE_NAME = "ledgerly_local_db.json"
        private const val TAG = "LocalLedgerRepo"

        @Volatile
        private var instance: LedgerRepository? = null

        fun getInstance(context: Context): LedgerRepository =
            instance ?: synchronized(this) {
                instance ?: LedgerRepository(context.applicationContext).also { instance = it }
            }
    }

    private data class LocalDatabaseState(
        val inventory: List<InventoryItem> = emptyList(),
        val bills: List<Bill> = emptyList(),
        val settings: BusinessSettings = BusinessSettings(userId = LOCAL_USER_ID),
        val khataAccounts: List<KhataAccount> = emptyList(),
        val khataEntries: Map<String, List<KhataEntry>> = emptyMap(),
        val purchases: List<Purchase> = emptyList(),
        val purchaseReturns: List<PurchaseReturn> = emptyList(),
        val voiceShortcuts: List<VoiceShortcut> = emptyList(),
        val purchaseOrders: List<PurchaseOrder> = emptyList(),
        val cashEntries: List<CashEntry> = emptyList(),
        val itemDemands: List<ItemDemandRequest> = emptyList()
    )

    private val mutex = Mutex()
    @Volatile
    private var loaded = false

    private val stateFlow = MutableStateFlow(LocalDatabaseState())

    private fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(20)
    private fun nowTs(): Timestamp = Timestamp.now()

    private suspend fun ensureLoaded() {
        if (loaded) return
        mutex.withLock {
            ensureLoadedLocked()
        }
    }

    private suspend fun ensureLoadedLocked() {
        if (loaded) return
        val restored = withContext(Dispatchers.IO) {
            if (!dbFile.exists()) {
                LocalDatabaseState()
            } else {
                try {
                    val raw = dbFile.readText(Charsets.UTF_8)
                    if (raw.isBlank()) LocalDatabaseState() else decodeState(JSONObject(raw))
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to read local DB, backing up corrupt file", e)
                    runCatching {
                        dbFile.copyTo(File(dbFile.parentFile, "$DB_FILE_NAME.bak"), overwrite = true)
                    }
                    LocalDatabaseState()
                }
            }
        }
        stateFlow.value = restored
        loaded = true
    }

    private suspend fun <T> mutate(transform: (LocalDatabaseState) -> Pair<LocalDatabaseState, T>): T =
        mutex.withLock {
            ensureLoadedLocked()
            val (nextState, result) = transform(stateFlow.value)
            withContext(Dispatchers.IO) {
                writeAtomically(nextState)
            }
            stateFlow.value = nextState
            result
        }

    private fun writeAtomically(state: LocalDatabaseState) {
        val parent = dbFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val tmpFile = File(parent ?: dbFile.absoluteFile.parentFile, "${dbFile.name}.tmp")
        val jsonText = encodeState(state).toString()
        FileOutputStream(tmpFile).use { fos ->
            fos.write(jsonText.toByteArray(Charsets.UTF_8))
            fos.flush()
            runCatching { fos.fd.sync() }
        }
        if (!tmpFile.renameTo(dbFile)) {
            tmpFile.copyTo(dbFile, overwrite = true)
            tmpFile.delete()
        }
    }

    // ---- Reactive Streams ----

    fun observeInventory(userId: String): Flow<List<InventoryItem>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.inventory.sortedBy { it.name.lowercase() } })
    }

    fun observeBills(userId: String): Flow<List<Bill>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.bills.sortedByDescending { it.createdAt ?: Timestamp(0, 0) } })
    }

    fun observeSettings(userId: String): Flow<BusinessSettings> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { it.settings })
    }

    fun observeKhataAccounts(userId: String): Flow<List<KhataAccount>> = flow {
        ensureLoaded()
        emitAll(
            stateFlow.map { s ->
                s.khataAccounts.sortedWith(
                    compareByDescending<KhataAccount> { it.currentBalance }
                        .thenByDescending { it.lastActivityAt ?: Timestamp(0, 0) }
                )
            }
        )
    }

    fun observeKhataEntries(userId: String, customerId: String): Flow<List<KhataEntry>> = flow {
        ensureLoaded()
        emitAll(
            stateFlow.map { s ->
                (s.khataEntries[customerId] ?: emptyList())
                    .sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
        )
    }

    fun observePurchases(userId: String): Flow<List<Purchase>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.purchases.sortedByDescending { it.createdAt ?: Timestamp(0, 0) } })
    }

    fun observePurchaseReturns(userId: String): Flow<List<PurchaseReturn>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.purchaseReturns.sortedByDescending { it.createdAt ?: Timestamp(0, 0) } })
    }

    fun observePurchaseOrders(userId: String): Flow<List<PurchaseOrder>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.purchaseOrders.sortedByDescending { it.createdAt ?: Timestamp(0, 0) } })
    }

    fun observeVoiceShortcuts(userId: String): Flow<List<VoiceShortcut>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.voiceShortcuts.sortedBy { it.label.lowercase() } })
    }

    fun observeCashEntries(userId: String): Flow<List<CashEntry>> = flow {
        ensureLoaded()
        emitAll(stateFlow.map { s -> s.cashEntries.sortedByDescending { it.createdAt ?: Timestamp(0, 0) } })
    }

    fun observeItemDemands(userId: String): Flow<List<ItemDemandRequest>> = flow {
        ensureLoaded()
        emitAll(
            stateFlow.map { s ->
                s.itemDemands.sortedWith(
                    compareByDescending<ItemDemandRequest> { it.demandPriority == DemandPriority.HIGH }
                        .thenByDescending { (it.updatedAt ?: it.createdAt) ?: Timestamp(0, 0) }
                )
            }
        )
    }

    // ---- Inventory Operations ----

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
        if (cleanSku.length > 40) {
            return Result.failure(IllegalArgumentException("SKU must be 40 characters or fewer."))
        }
        if (cleanCategory.length > 50) {
            return Result.failure(IllegalArgumentException("Category must be 50 characters or fewer."))
        }
        if (cleanUnit.length > 20) {
            return Result.failure(IllegalArgumentException("Unit must be 20 characters or fewer."))
        }
        if (unitPrice < 0.0 || costPrice < 0.0) {
            return Result.failure(IllegalArgumentException("Prices cannot be negative."))
        }
        if (quantity < 0L || lowStockThreshold < 0L) {
            return Result.failure(IllegalArgumentException("Quantities cannot be negative."))
        }

        val isCreate = existingId.isNullOrBlank()
        return runSafe {
            mutate { state ->
                val now = nowTs()
                val nextInventory = if (isCreate) {
                    state.inventory + InventoryItem(
                        id = newId(),
                        userId = LOCAL_USER_ID,
                        name = cleanName,
                        sku = cleanSku,
                        category = cleanCategory,
                        unitPrice = roundMoney(unitPrice),
                        costPrice = roundMoney(costPrice),
                        quantity = quantity,
                        lowStockThreshold = lowStockThreshold,
                        unit = cleanUnit,
                        createdAt = now,
                        updatedAt = now
                    )
                } else {
                    state.inventory.map { item ->
                        if (item.id == existingId) {
                            item.copy(
                                name = cleanName,
                                sku = cleanSku,
                                category = cleanCategory,
                                unitPrice = roundMoney(unitPrice),
                                costPrice = roundMoney(costPrice),
                                quantity = quantity,
                                lowStockThreshold = lowStockThreshold,
                                unit = cleanUnit,
                                updatedAt = now
                            )
                        } else item
                    }
                }
                state.copy(inventory = nextInventory) to Unit
            }
        }
    }

    suspend fun adjustStockQuantity(
        userId: String,
        itemId: String,
        newQuantity: Long
    ): Result<Unit> {
        val safeQty = max(0L, newQuantity)
        return runSafe {
            require(itemId.isNotBlank()) { "Item ID is required." }
            mutate { state ->
                val now = nowTs()
                state.copy(
                    inventory = state.inventory.map { item ->
                        if (item.id == itemId) item.copy(quantity = safeQty, updatedAt = now) else item
                    }
                ) to Unit
            }
        }
    }

    suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit> = runSafe {
        require(itemId.isNotBlank()) { "Item ID is required." }
        mutate { state ->
            state.copy(inventory = state.inventory.filterNot { it.id == itemId }) to Unit
        }
    }

    // ---- Billing Operations ----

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
        val cleanCustomer = customerName.trim().ifEmpty { "Walk-in Customer" }
        val cleanPhone = customerPhone.trim()
        val cleanNotes = notes.trim()
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one line item to create a bill."))
        }
        if (items.size > 50) {
            return Result.failure(IllegalArgumentException("Maximum 50 line items per invoice."))
        }
        if (cleanCustomer.length > 100) {
            return Result.failure(IllegalArgumentException("Customer name must be 100 characters or fewer."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone must be 30 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        if (recordToKhata && customerName.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a customer name to record Khata store credit."))
        }

        val clampedDiscountPct = discountPercent.coerceIn(0.0, 100.0)
        val clampedTaxPct = taxPercent.coerceIn(0.0, 100.0)
        val subtotal = roundMoney(items.sumOf { it.quantity * it.unitPrice })
        val discountAmount = roundMoney(subtotal * (clampedDiscountPct / 100.0))
        val taxableAmount = max(0.0, subtotal - discountAmount)
        val taxAmount = roundMoney(taxableAmount * (clampedTaxPct / 100.0))
        val total = roundMoney(taxableAmount + taxAmount)

        val safePaidNow = if (recordToKhata) roundMoney(amountPaidNow.coerceIn(0.0, total)) else 0.0
        val creditAmount = if (recordToKhata) roundMoney(max(0.0, total - safePaidNow)) else 0.0
        val effectiveStatus = when {
            recordToKhata && creditAmount <= 0.005 -> BillStatus.PAID
            recordToKhata -> BillStatus.PENDING
            else -> status
        }

        return runSafe {
            mutate { state ->
                val now = nowTs()
                val liveSettings = state.settings
                val seq = max(1L, liveSettings.nextInvoiceSeq)
                val prefix = liveSettings.invoicePrefix.trim().ifEmpty { "INV" }.take(12)
                val invoiceNumber = "$prefix-$seq"
                val billId = newId()

                val postToKhata = recordToKhata && creditAmount > 0.005
                var nextKhataAccounts = state.khataAccounts
                var nextKhataEntries = state.khataEntries
                var khataCustomerId = ""

                if (postToKhata) {
                    val existingAccount = khataAccountSnapshot?.id
                        ?.takeIf { it.isNotBlank() }
                        ?.let { id -> state.khataAccounts.firstOrNull { it.id == id } ?: khataAccountSnapshot }
                    val targetId = existingAccount?.id?.takeIf { it.isNotBlank() } ?: newId()
                    khataCustomerId = targetId
                    val normalizedKey = normalizeKhataKey(cleanCustomer, cleanPhone).ifEmpty { "customer" }
                    val newBalance = roundMoney((existingAccount?.currentBalance ?: 0.0) + creditAmount)
                    val newTotalCredit = roundMoney((existingAccount?.totalCreditGiven ?: 0.0) + creditAmount)

                    nextKhataAccounts = if (existingAccount != null && state.khataAccounts.any { it.id == targetId }) {
                        state.khataAccounts.map { acct ->
                            if (acct.id == targetId) {
                                acct.copy(
                                    customerName = cleanCustomer,
                                    customerPhone = cleanPhone.ifEmpty { acct.customerPhone },
                                    normalizedKey = normalizedKey,
                                    currentBalance = newBalance,
                                    totalCreditGiven = newTotalCredit,
                                    lastActivityAt = now,
                                    updatedAt = now
                                )
                            } else acct
                        }
                    } else {
                        state.khataAccounts + KhataAccount(
                            id = targetId,
                            userId = LOCAL_USER_ID,
                            customerName = cleanCustomer,
                            customerPhone = cleanPhone,
                            normalizedKey = normalizedKey,
                            currentBalance = newBalance,
                            totalCreditGiven = newTotalCredit,
                            totalRepaid = existingAccount?.totalRepaid ?: 0.0,
                            notes = existingAccount?.notes.orEmpty(),
                            lastActivityAt = now,
                            createdAt = existingAccount?.createdAt ?: now,
                            updatedAt = now
                        )
                    }

                    val entryNote = if (safePaidNow > 0.005) {
                        "Bill $invoiceNumber (paid $safePaidNow now)".take(200)
                    } else {
                        "Bill $invoiceNumber (full credit)".take(200)
                    }
                    val entry = KhataEntry(
                        id = newId(),
                        userId = LOCAL_USER_ID,
                        customerId = targetId,
                        type = KhataEntryType.CREDIT.name,
                        amount = creditAmount,
                        balanceAfter = newBalance,
                        billId = billId,
                        invoiceNumber = invoiceNumber,
                        note = entryNote,
                        paymentMode = paymentMode.name,
                        createdAt = now
                    )
                    nextKhataEntries = nextKhataEntries + (targetId to ((nextKhataEntries[targetId] ?: emptyList()) + entry))
                }

                val newBill = Bill(
                    id = billId,
                    userId = LOCAL_USER_ID,
                    invoiceNumber = invoiceNumber,
                    customerName = cleanCustomer,
                    customerPhone = cleanPhone,
                    status = effectiveStatus.name,
                    items = items,
                    subtotal = subtotal,
                    discountPercent = clampedDiscountPct,
                    discountAmount = discountAmount,
                    taxPercent = clampedTaxPct,
                    taxAmount = taxAmount,
                    total = total,
                    notes = cleanNotes,
                    amountPaid = if (postToKhata) safePaidNow else 0.0,
                    creditAmount = if (postToKhata) creditAmount else 0.0,
                    khataCustomerId = khataCustomerId,
                    paymentMode = paymentMode.name,
                    paidAt = if (effectiveStatus == BillStatus.PAID) now else null,
                    createdAt = now,
                    updatedAt = now
                )

                val nextInventory = if (effectiveStatus != BillStatus.DRAFT) {
                    applyStockDeduction(state.inventory, items, now)
                } else {
                    state.inventory
                }

                val nextSettings = liveSettings.copy(
                    id = liveSettings.id.ifBlank { "profile" },
                    userId = LOCAL_USER_ID,
                    businessName = liveSettings.businessName.trim().ifEmpty { "My Store" }.take(100),
                    currencySymbol = liveSettings.currencySymbol.trim().ifEmpty { "$" }.take(5),
                    defaultTaxRate = liveSettings.defaultTaxRate.coerceIn(0.0, 100.0),
                    invoicePrefix = prefix,
                    nextInvoiceSeq = seq + 1L,
                    upiId = liveSettings.upiId.trim().take(100),
                    createdAt = liveSettings.createdAt ?: now,
                    updatedAt = now
                )

                state.copy(
                    inventory = nextInventory,
                    bills = state.bills + newBill,
                    khataAccounts = nextKhataAccounts,
                    khataEntries = nextKhataEntries,
                    settings = nextSettings
                ) to invoiceNumber
            }
        }
    }

    suspend fun updateBillStatus(
        userId: String,
        billId: String,
        newStatus: BillStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> = runSafe {
        require(billId.isNotBlank()) { "Bill ID is required." }
        mutate { state ->
            val now = nowTs()
            state.copy(
                bills = state.bills.map { bill ->
                    if (bill.id == billId) {
                        bill.copy(
                            status = newStatus.name,
                            paymentMode = paymentMode?.name ?: bill.paymentMode,
                            paidAt = if (newStatus == BillStatus.PAID) now else bill.paidAt,
                            updatedAt = now
                        )
                    } else bill
                }
            ) to Unit
        }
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
        val cleanCustomer = customerName.trim().ifEmpty { "Walk-in Customer" }
        val cleanPhone = customerPhone.trim()
        val cleanNotes = notes.trim()
        val cleanTag = holdTag.trim()
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one item before holding a bill."))
        }
        if (items.size > 50) {
            return Result.failure(IllegalArgumentException("Maximum 50 line items per bill."))
        }
        if (cleanTag.length > 40) {
            return Result.failure(IllegalArgumentException("Hold tag must be 40 characters or fewer."))
        }
        if (cleanCustomer.length > 100) {
            return Result.failure(IllegalArgumentException("Customer name must be 100 characters or fewer."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone must be 30 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }

        val clampedDiscountPct = discountPercent.coerceIn(0.0, 100.0)
        val clampedTaxPct = taxPercent.coerceIn(0.0, 100.0)
        val subtotal = roundMoney(items.sumOf { it.quantity * it.unitPrice })
        val discountAmount = roundMoney(subtotal * (clampedDiscountPct / 100.0))
        val taxableAmount = max(0.0, subtotal - discountAmount)
        val taxAmount = roundMoney(taxableAmount * (clampedTaxPct / 100.0))
        val total = roundMoney(taxableAmount + taxAmount)

        val isUpdate = !existingBillId.isNullOrBlank()
        return runSafe {
            mutate { state ->
                val now = nowTs()
                if (isUpdate && existingBillId != null) {
                    val nextBills = state.bills.map { bill ->
                        if (bill.id == existingBillId) {
                            bill.copy(
                                customerName = cleanCustomer,
                                customerPhone = cleanPhone,
                                status = BillStatus.DRAFT.name,
                                holdTag = cleanTag,
                                items = items,
                                subtotal = subtotal,
                                discountPercent = clampedDiscountPct,
                                discountAmount = discountAmount,
                                taxPercent = clampedTaxPct,
                                taxAmount = taxAmount,
                                total = total,
                                notes = cleanNotes,
                                updatedAt = now
                            )
                        } else bill
                    }
                    state.copy(bills = nextBills) to SavedHeldBillRef(
                        billId = existingBillId,
                        invoiceNumber = existingInvoiceNumber.orEmpty(),
                        isUpdate = true
                    )
                } else {
                    val liveSettings = state.settings
                    val seq = max(1L, liveSettings.nextInvoiceSeq)
                    val prefix = liveSettings.invoicePrefix.trim().ifEmpty { "INV" }.take(12)
                    val invoiceNumber = "$prefix-$seq"
                    val billId = newId()
                    val newBill = Bill(
                        id = billId,
                        userId = LOCAL_USER_ID,
                        invoiceNumber = invoiceNumber,
                        customerName = cleanCustomer,
                        customerPhone = cleanPhone,
                        status = BillStatus.DRAFT.name,
                        holdTag = cleanTag,
                        items = items,
                        subtotal = subtotal,
                        discountPercent = clampedDiscountPct,
                        discountAmount = discountAmount,
                        taxPercent = clampedTaxPct,
                        taxAmount = taxAmount,
                        total = total,
                        notes = cleanNotes,
                        createdAt = now,
                        updatedAt = now
                    )
                    val nextSettings = liveSettings.copy(
                        id = liveSettings.id.ifBlank { "profile" },
                        userId = LOCAL_USER_ID,
                        businessName = liveSettings.businessName.trim().ifEmpty { "My Store" }.take(100),
                        currencySymbol = liveSettings.currencySymbol.trim().ifEmpty { "$" }.take(5),
                        defaultTaxRate = liveSettings.defaultTaxRate.coerceIn(0.0, 100.0),
                        invoicePrefix = prefix,
                        nextInvoiceSeq = seq + 1L,
                        upiId = liveSettings.upiId.trim().take(100),
                        createdAt = liveSettings.createdAt ?: now,
                        updatedAt = now
                    )
                    state.copy(
                        bills = state.bills + newBill,
                        settings = nextSettings
                    ) to SavedHeldBillRef(
                        billId = billId,
                        invoiceNumber = invoiceNumber,
                        isUpdate = false
                    )
                }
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
        require(targetStatus != BillStatus.DRAFT) { "Use saveOrUpdateHeldBill for DRAFT status." }
        val cleanCustomer = customerName.trim().ifEmpty { "Walk-in Customer" }
        val cleanPhone = customerPhone.trim()
        val cleanNotes = notes.trim()
        if (billId.isBlank()) {
            return Result.failure(IllegalArgumentException("Held bill ID is required."))
        }
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one line item to finalize this bill."))
        }
        if (items.size > 50) {
            return Result.failure(IllegalArgumentException("Maximum 50 line items per invoice."))
        }
        if (recordToKhata && customerName.trim().isEmpty()) {
            return Result.failure(IllegalArgumentException("Enter a customer name to record Khata store credit."))
        }

        val clampedDiscountPct = discountPercent.coerceIn(0.0, 100.0)
        val clampedTaxPct = taxPercent.coerceIn(0.0, 100.0)
        val subtotal = roundMoney(items.sumOf { it.quantity * it.unitPrice })
        val discountAmount = roundMoney(subtotal * (clampedDiscountPct / 100.0))
        val taxableAmount = max(0.0, subtotal - discountAmount)
        val taxAmount = roundMoney(taxableAmount * (clampedTaxPct / 100.0))
        val total = roundMoney(taxableAmount + taxAmount)

        val safePaidNow = if (recordToKhata) roundMoney(amountPaidNow.coerceIn(0.0, total)) else 0.0
        val creditAmount = if (recordToKhata) roundMoney(max(0.0, total - safePaidNow)) else 0.0
        val effectiveStatus = when {
            recordToKhata && creditAmount <= 0.005 -> BillStatus.PAID
            recordToKhata -> BillStatus.PENDING
            else -> targetStatus
        }

        return runSafe {
            mutate { state ->
                val now = nowTs()
                val postToKhata = recordToKhata && creditAmount > 0.005
                var nextKhataAccounts = state.khataAccounts
                var nextKhataEntries = state.khataEntries
                var khataCustomerId = ""

                if (postToKhata) {
                    val existingAccount = khataAccountSnapshot?.id
                        ?.takeIf { it.isNotBlank() }
                        ?.let { id -> state.khataAccounts.firstOrNull { it.id == id } ?: khataAccountSnapshot }
                    val targetId = existingAccount?.id?.takeIf { it.isNotBlank() } ?: newId()
                    khataCustomerId = targetId
                    val normalizedKey = normalizeKhataKey(cleanCustomer, cleanPhone).ifEmpty { "customer" }
                    val newBalance = roundMoney((existingAccount?.currentBalance ?: 0.0) + creditAmount)
                    val newTotalCredit = roundMoney((existingAccount?.totalCreditGiven ?: 0.0) + creditAmount)

                    nextKhataAccounts = if (existingAccount != null && state.khataAccounts.any { it.id == targetId }) {
                        state.khataAccounts.map { acct ->
                            if (acct.id == targetId) {
                                acct.copy(
                                    customerName = cleanCustomer,
                                    customerPhone = cleanPhone.ifEmpty { acct.customerPhone },
                                    normalizedKey = normalizedKey,
                                    currentBalance = newBalance,
                                    totalCreditGiven = newTotalCredit,
                                    lastActivityAt = now,
                                    updatedAt = now
                                )
                            } else acct
                        }
                    } else {
                        state.khataAccounts + KhataAccount(
                            id = targetId,
                            userId = LOCAL_USER_ID,
                            customerName = cleanCustomer,
                            customerPhone = cleanPhone,
                            normalizedKey = normalizedKey,
                            currentBalance = newBalance,
                            totalCreditGiven = newTotalCredit,
                            totalRepaid = existingAccount?.totalRepaid ?: 0.0,
                            notes = existingAccount?.notes.orEmpty(),
                            lastActivityAt = now,
                            createdAt = existingAccount?.createdAt ?: now,
                            updatedAt = now
                        )
                    }

                    val entryNote = if (safePaidNow > 0.005) {
                        "Bill $invoiceNumber (paid $safePaidNow now)".take(200)
                    } else {
                        "Bill $invoiceNumber (full credit)".take(200)
                    }
                    val entry = KhataEntry(
                        id = newId(),
                        userId = LOCAL_USER_ID,
                        customerId = targetId,
                        type = KhataEntryType.CREDIT.name,
                        amount = creditAmount,
                        balanceAfter = newBalance,
                        billId = billId,
                        invoiceNumber = invoiceNumber,
                        note = entryNote,
                        paymentMode = paymentMode.name,
                        createdAt = now
                    )
                    nextKhataEntries = nextKhataEntries + (targetId to ((nextKhataEntries[targetId] ?: emptyList()) + entry))
                }

                val nextBills = state.bills.map { bill ->
                    if (bill.id == billId) {
                        bill.copy(
                            customerName = cleanCustomer,
                            customerPhone = cleanPhone,
                            status = effectiveStatus.name,
                            holdTag = "",
                            items = items,
                            subtotal = subtotal,
                            discountPercent = clampedDiscountPct,
                            discountAmount = discountAmount,
                            taxPercent = clampedTaxPct,
                            taxAmount = taxAmount,
                            total = total,
                            notes = cleanNotes,
                            amountPaid = if (postToKhata) safePaidNow else bill.amountPaid,
                            creditAmount = if (postToKhata) creditAmount else bill.creditAmount,
                            khataCustomerId = if (postToKhata) khataCustomerId else bill.khataCustomerId,
                            paymentMode = paymentMode.name,
                            paidAt = if (effectiveStatus == BillStatus.PAID) now else bill.paidAt,
                            updatedAt = now
                        )
                    } else bill
                }

                val nextInventory = applyStockDeduction(state.inventory, items, now)

                state.copy(
                    bills = nextBills,
                    inventory = nextInventory,
                    khataAccounts = nextKhataAccounts,
                    khataEntries = nextKhataEntries
                ) to invoiceNumber
            }
        }
    }

    suspend fun updateBillNotes(
        userId: String,
        billId: String,
        notes: String
    ): Result<Unit> {
        val cleanNotes = notes.trim()
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        return runSafe {
            require(billId.isNotBlank()) { "Bill ID is required." }
            mutate { state ->
                val now = nowTs()
                state.copy(
                    bills = state.bills.map { bill ->
                        if (bill.id == billId) bill.copy(notes = cleanNotes, updatedAt = now) else bill
                    }
                ) to Unit
            }
        }
    }

    suspend fun deleteBill(userId: String, billId: String): Result<Unit> = runSafe {
        require(billId.isNotBlank()) { "Bill ID is required." }
        mutate { state ->
            state.copy(bills = state.bills.filterNot { it.id == billId }) to Unit
        }
    }

    // ---- Settings Operations ----

    suspend fun saveSettings(
        userId: String,
        existsInDb: Boolean,
        businessName: String,
        currencySymbol: String,
        defaultTaxRate: Double,
        invoicePrefix: String,
        nextInvoiceSeq: Long,
        upiId: String = ""
    ): Result<Unit> {
        val cleanName = businessName.trim()
        val cleanCurrency = currencySymbol.trim()
        val cleanPrefix = invoicePrefix.trim().uppercase()
        val cleanUpi = upiId.trim()
        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Business name must be 1–100 characters."))
        }
        if (cleanCurrency.isEmpty() || cleanCurrency.length > 5) {
            return Result.failure(IllegalArgumentException("Currency symbol must be 1–5 characters."))
        }
        if (cleanPrefix.isEmpty() || cleanPrefix.length > 12) {
            return Result.failure(IllegalArgumentException("Invoice prefix must be 1–12 characters."))
        }
        if (cleanUpi.length > 100) {
            return Result.failure(IllegalArgumentException("UPI ID must be 100 characters or fewer."))
        }
        return runSafe {
            mutate { state ->
                val now = nowTs()
                val cur = state.settings
                state.copy(
                    settings = cur.copy(
                        id = cur.id.ifBlank { "profile" },
                        userId = LOCAL_USER_ID,
                        businessName = cleanName,
                        currencySymbol = cleanCurrency,
                        defaultTaxRate = defaultTaxRate.coerceIn(0.0, 100.0),
                        invoicePrefix = cleanPrefix,
                        nextInvoiceSeq = max(1L, nextInvoiceSeq),
                        upiId = cleanUpi,
                        createdAt = cur.createdAt ?: now,
                        updatedAt = now
                    )
                ) to Unit
            }
        }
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
    ): Result<Unit> {
        val cleanPhone = receiptPhone.trim()
        val cleanAddress = receiptAddress.trim()
        val cleanGstin = receiptGstin.trim()
        val cleanHeader = receiptHeaderNote.trim()
        val cleanFooter = receiptFooterNote.trim()
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Receipt phone must be 30 characters or fewer."))
        }
        if (cleanAddress.length > 160) {
            return Result.failure(IllegalArgumentException("Receipt address must be 160 characters or fewer."))
        }
        if (cleanGstin.length > 30) {
            return Result.failure(IllegalArgumentException("GSTIN / Tax ID must be 30 characters or fewer."))
        }
        if (cleanHeader.length > 200) {
            return Result.failure(IllegalArgumentException("Header note must be 200 characters or fewer."))
        }
        if (cleanFooter.length > 200) {
            return Result.failure(IllegalArgumentException("Footer note must be 200 characters or fewer."))
        }
        return runSafe {
            mutate { state ->
                val now = nowTs()
                val cur = state.settings
                state.copy(
                    settings = cur.copy(
                        id = cur.id.ifBlank { "profile" },
                        userId = LOCAL_USER_ID,
                        businessName = cur.businessName.trim().ifEmpty { "My Store" }.take(100),
                        currencySymbol = cur.currencySymbol.trim().ifEmpty { "$" }.take(5),
                        defaultTaxRate = cur.defaultTaxRate.coerceIn(0.0, 100.0),
                        invoicePrefix = cur.invoicePrefix.trim().ifEmpty { "INV" }.uppercase().take(12),
                        nextInvoiceSeq = max(1L, cur.nextInvoiceSeq),
                        upiId = cur.upiId.trim().take(100),
                        receiptPhone = cleanPhone,
                        receiptAddress = cleanAddress,
                        receiptGstin = cleanGstin,
                        receiptHeaderNote = cleanHeader,
                        receiptFooterNote = cleanFooter,
                        createdAt = cur.createdAt ?: now,
                        updatedAt = now
                    )
                ) to Unit
            }
        }
    }

    // ---- Khata / Store Credit Operations ----

    suspend fun saveKhataCustomer(
        userId: String,
        existingId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
        openingCredit: Double = 0.0
    ): Result<Unit> {
        val cleanName = customerName.trim()
        val cleanPhone = customerPhone.trim()
        val cleanNotes = notes.trim()
        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Customer name must be 1–100 characters."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone must be 30 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        val safeOpening = roundMoney(openingCredit.coerceAtLeast(0.0))
        val isCreate = existingId.isNullOrBlank()

        return runSafe {
            mutate { state ->
                val now = nowTs()
                val normalizedKey = normalizeKhataKey(cleanName, cleanPhone).ifEmpty { "customer" }
                if (isCreate) {
                    val targetId = newId()
                    val acct = KhataAccount(
                        id = targetId,
                        userId = LOCAL_USER_ID,
                        customerName = cleanName,
                        customerPhone = cleanPhone,
                        normalizedKey = normalizedKey,
                        currentBalance = safeOpening,
                        totalCreditGiven = safeOpening,
                        totalRepaid = 0.0,
                        notes = cleanNotes,
                        lastActivityAt = now,
                        createdAt = now,
                        updatedAt = now
                    )
                    val nextEntries = if (safeOpening > 0.005) {
                        val openingEntry = KhataEntry(
                            id = newId(),
                            userId = LOCAL_USER_ID,
                            customerId = targetId,
                            type = KhataEntryType.CREDIT.name,
                            amount = safeOpening,
                            balanceAfter = safeOpening,
                            note = "Opening Khata balance",
                            createdAt = now
                        )
                        state.khataEntries + (targetId to listOf(openingEntry))
                    } else {
                        state.khataEntries
                    }
                    state.copy(
                        khataAccounts = state.khataAccounts + acct,
                        khataEntries = nextEntries
                    ) to Unit
                } else {
                    state.copy(
                        khataAccounts = state.khataAccounts.map { acct ->
                            if (acct.id == existingId) {
                                acct.copy(
                                    customerName = cleanName,
                                    customerPhone = cleanPhone,
                                    normalizedKey = normalizedKey,
                                    notes = cleanNotes,
                                    updatedAt = now
                                )
                            } else acct
                        }
                    ) to Unit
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
    ): Result<Double> {
        val cleanAmount = roundMoney(amount)
        if (cleanAmount <= 0.0) {
            return Result.failure(IllegalArgumentException("Enter a payment amount greater than zero."))
        }
        val cleanNote = note.trim().take(200)

        return runSafe {
            mutate { state ->
                val live = state.khataAccounts.firstOrNull { it.id == account.id } ?: account
                require(cleanAmount <= live.currentBalance + 0.01) {
                    "Payment cannot exceed the current balance due."
                }
                val now = nowTs()
                val newBalance = roundMoney(max(0.0, live.currentBalance - cleanAmount))
                val newTotalRepaid = roundMoney(live.totalRepaid + cleanAmount)
                val entryType = if (isSettlement || newBalance <= 0.005) {
                    KhataEntryType.SETTLEMENT
                } else {
                    KhataEntryType.PAYMENT
                }
                val nextAccounts = state.khataAccounts.map { acct ->
                    if (acct.id == live.id) {
                        acct.copy(
                            currentBalance = newBalance,
                            totalRepaid = newTotalRepaid,
                            lastActivityAt = now,
                            updatedAt = now
                        )
                    } else acct
                }
                val entry = KhataEntry(
                    id = newId(),
                    userId = LOCAL_USER_ID,
                    customerId = live.id,
                    type = entryType.name,
                    amount = cleanAmount,
                    balanceAfter = newBalance,
                    note = cleanNote.ifEmpty { entryType.label },
                    paymentMode = paymentMode.name,
                    createdAt = now
                )
                val nextEntries = state.khataEntries + (live.id to ((state.khataEntries[live.id] ?: emptyList()) + entry))
                state.copy(khataAccounts = nextAccounts, khataEntries = nextEntries) to newBalance
            }
        }
    }

    suspend fun recordStandaloneKhataCredit(
        userId: String,
        account: KhataAccount,
        amount: Double,
        note: String
    ): Result<Double> {
        val cleanAmount = roundMoney(amount)
        if (cleanAmount <= 0.0) {
            return Result.failure(IllegalArgumentException("Enter a credit amount greater than zero."))
        }
        val cleanNote = note.trim().take(200)

        return runSafe {
            mutate { state ->
                val live = state.khataAccounts.firstOrNull { it.id == account.id } ?: account
                val now = nowTs()
                val newBalance = roundMoney(live.currentBalance + cleanAmount)
                val newTotalCredit = roundMoney(live.totalCreditGiven + cleanAmount)
                val nextAccounts = state.khataAccounts.map { acct ->
                    if (acct.id == live.id) {
                        acct.copy(
                            currentBalance = newBalance,
                            totalCreditGiven = newTotalCredit,
                            lastActivityAt = now,
                            updatedAt = now
                        )
                    } else acct
                }
                val entry = KhataEntry(
                    id = newId(),
                    userId = LOCAL_USER_ID,
                    customerId = live.id,
                    type = KhataEntryType.CREDIT.name,
                    amount = cleanAmount,
                    balanceAfter = newBalance,
                    note = cleanNote.ifEmpty { "Manual store credit" },
                    createdAt = now
                )
                val nextEntries = state.khataEntries + (live.id to ((state.khataEntries[live.id] ?: emptyList()) + entry))
                state.copy(khataAccounts = nextAccounts, khataEntries = nextEntries) to newBalance
            }
        }
    }

    suspend fun deleteKhataAccount(userId: String, customerId: String): Result<Unit> = runSafe {
        require(customerId.isNotBlank()) { "Customer ID is required." }
        mutate { state ->
            state.copy(
                khataAccounts = state.khataAccounts.filterNot { it.id == customerId },
                khataEntries = state.khataEntries - customerId
            ) to Unit
        }
    }

    // ---- Purchase / Supplier Restock Operations ----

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
        val cleanPhone = supplierPhone.trim()
        val cleanInvoice = invoiceNumber.trim()
        val cleanNotes = notes.trim()
        if (cleanSupplier.isEmpty() || cleanSupplier.length > 100) {
            return Result.failure(IllegalArgumentException("Supplier name must be 1–100 characters."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone must be 30 characters or fewer."))
        }
        if (cleanInvoice.length > 40) {
            return Result.failure(IllegalArgumentException("Invoice number must be 40 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one item to save a purchase."))
        }
        if (items.size > 50) {
            return Result.failure(IllegalArgumentException("Maximum 50 line items per purchase."))
        }
        if (items.any { it.quantity <= 0L || it.unitCost < 0.0 || it.name.trim().isEmpty() }) {
            return Result.failure(IllegalArgumentException("Every item needs a name, quantity above 0, and non-negative cost."))
        }

        val normalizedItems = items.map {
            PurchaseLineItem(
                itemId = it.itemId,
                name = it.name.trim().take(120),
                quantity = it.quantity,
                unitCost = roundMoney(it.unitCost)
            )
        }
        val totals = computePurchaseTotals(
            items = normalizedItems,
            taxPercent = taxPercent,
            selectedStatus = paymentStatus,
            partialPaidNow = amountPaidNow
        )

        return runSafe {
            mutate { state ->
                val now = nowTs()
                val purchase = Purchase(
                    id = newId(),
                    userId = LOCAL_USER_ID,
                    supplierName = cleanSupplier,
                    supplierPhone = cleanPhone,
                    invoiceNumber = cleanInvoice,
                    paymentStatus = totals.paymentStatus.name,
                    items = normalizedItems,
                    subtotal = totals.subtotal,
                    taxPercent = totals.taxPercent,
                    taxAmount = totals.taxAmount,
                    total = totals.total,
                    amountPaid = totals.amountPaid,
                    balanceDue = totals.balanceDue,
                    notes = cleanNotes,
                    paymentMode = paymentMode.name,
                    createdAt = now,
                    updatedAt = now
                )
                val nextInventory = applyPurchaseRestock(state.inventory, normalizedItems, now).first
                state.copy(
                    purchases = state.purchases + purchase,
                    inventory = nextInventory
                ) to Unit
            }
        }
    }

    suspend fun recordPurchasePayment(
        userId: String,
        purchase: Purchase,
        additionalPayment: Double,
        paymentMode: PaymentMode = PaymentMode.CASH
    ): Result<PurchasePaymentStatus> {
        val cleanPayment = roundMoney(additionalPayment)
        if (cleanPayment <= 0.0) {
            return Result.failure(IllegalArgumentException("Enter a payment amount greater than zero."))
        }
        return runSafe {
            require(purchase.id.isNotBlank()) { "Purchase ID is required." }
            mutate { state ->
                val live = state.purchases.firstOrNull { it.id == purchase.id } ?: purchase
                require(cleanPayment <= live.balanceDue + 0.01) {
                    "Payment cannot exceed the remaining balance due."
                }
                val now = nowTs()
                val nextPaid = roundMoney((live.amountPaid + cleanPayment).coerceAtMost(live.total))
                val nextDue = roundMoney(max(0.0, live.total - nextPaid))
                val nextStatus = if (nextDue <= 0.005) PurchasePaymentStatus.PAID else PurchasePaymentStatus.PARTIAL
                val nextPurchases = state.purchases.map { p ->
                    if (p.id == live.id) {
                        p.copy(
                            amountPaid = nextPaid,
                            balanceDue = nextDue,
                            paymentStatus = nextStatus.name,
                            paymentMode = paymentMode.name,
                            updatedAt = now
                        )
                    } else p
                }
                state.copy(purchases = nextPurchases) to nextStatus
            }
        }
    }

    suspend fun updatePurchaseNotes(
        userId: String,
        purchaseId: String,
        notes: String
    ): Result<Unit> {
        val cleanNotes = notes.trim()
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        return runSafe {
            require(purchaseId.isNotBlank()) { "Purchase ID is required." }
            mutate { state ->
                val now = nowTs()
                state.copy(
                    purchases = state.purchases.map { p ->
                        if (p.id == purchaseId) p.copy(notes = cleanNotes, updatedAt = now) else p
                    }
                ) to Unit
            }
        }
    }

    suspend fun deletePurchase(userId: String, purchaseId: String): Result<Unit> = runSafe {
        require(purchaseId.isNotBlank()) { "Purchase ID is required." }
        mutate { state ->
            state.copy(purchases = state.purchases.filterNot { it.id == purchaseId }) to Unit
        }
    }

    // ---- Purchase Return / Debit Note Operations ----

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
        val cleanReturnNo = returnNumber.trim()
        val cleanLinkedId = linkedPurchaseId.trim()
        val cleanLinkedInv = linkedInvoiceNumber.trim()
        val cleanSupplier = supplierName.trim()
        val cleanPhone = supplierPhone.trim()
        val cleanNotes = notes.trim()

        if (cleanSupplier.isEmpty() || cleanSupplier.length > 100) {
            return Result.failure(IllegalArgumentException("Supplier name must be 1–100 characters."))
        }
        if (cleanReturnNo.length > 40 || cleanLinkedInv.length > 40) {
            return Result.failure(IllegalArgumentException("Reference numbers must be 40 characters or fewer."))
        }
        if (cleanLinkedId.length > 128) {
            return Result.failure(IllegalArgumentException("Linked purchase reference is invalid."))
        }
        if (cleanPhone.length > 30) {
            return Result.failure(IllegalArgumentException("Phone must be 30 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        if (items.isEmpty()) {
            return Result.failure(IllegalArgumentException("Add at least one returned item."))
        }
        if (items.size > 50) {
            return Result.failure(IllegalArgumentException("Maximum 50 line items per debit note."))
        }
        if (items.any { it.quantity <= 0L || it.unitCost < 0.0 || it.name.trim().isEmpty() }) {
            return Result.failure(IllegalArgumentException("Every item needs a name, quantity above 0, and non-negative cost."))
        }

        val normalizedItems = items.map {
            PurchaseLineItem(
                itemId = it.itemId,
                name = it.name.trim().take(120),
                quantity = it.quantity,
                unitCost = roundMoney(it.unitCost)
            )
        }
        val totals = computePurchaseReturnTotals(items = normalizedItems, taxPercent = taxPercent)

        return runSafe {
            mutate { state ->
                val now = nowTs()
                val purchaseReturn = PurchaseReturn(
                    id = newId(),
                    userId = LOCAL_USER_ID,
                    returnNumber = cleanReturnNo,
                    linkedPurchaseId = cleanLinkedId,
                    linkedInvoiceNumber = cleanLinkedInv,
                    supplierName = cleanSupplier,
                    supplierPhone = cleanPhone,
                    reason = reason.name,
                    settlementStatus = settlementStatus.name,
                    items = normalizedItems,
                    subtotal = totals.subtotal,
                    taxPercent = totals.taxPercent,
                    taxAmount = totals.taxAmount,
                    total = totals.total,
                    notes = cleanNotes,
                    createdAt = now,
                    updatedAt = now
                )
                val inventoryById = state.inventory.associateBy { it.id }
                val deductions = computeStockDeductions(normalizedItems, inventoryById)
                val nextInventory = state.inventory.map { item ->
                    val nextQty = deductions[item.id]
                    if (nextQty != null) item.copy(quantity = nextQty, updatedAt = now) else item
                }
                state.copy(
                    purchaseReturns = state.purchaseReturns + purchaseReturn,
                    inventory = nextInventory
                ) to deductions.size
            }
        }
    }

    suspend fun updatePurchaseReturnStatus(
        userId: String,
        returnId: String,
        newStatus: ReturnSettlementStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> = runSafe {
        require(returnId.isNotBlank()) { "Return ID is required." }
        mutate { state ->
            val now = nowTs()
            state.copy(
                purchaseReturns = state.purchaseReturns.map { ret ->
                    if (ret.id == returnId) {
                        ret.copy(
                            settlementStatus = newStatus.name,
                            paymentMode = paymentMode?.name ?: ret.paymentMode,
                            updatedAt = now
                        )
                    } else ret
                }
            ) to Unit
        }
    }

    suspend fun updatePurchaseReturnNotes(
        userId: String,
        returnId: String,
        notes: String
    ): Result<Unit> {
        val cleanNotes = notes.trim()
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        return runSafe {
            require(returnId.isNotBlank()) { "Return ID is required." }
            mutate { state ->
                val now = nowTs()
                state.copy(
                    purchaseReturns = state.purchaseReturns.map { ret ->
                        if (ret.id == returnId) ret.copy(notes = cleanNotes, updatedAt = now) else ret
                    }
                ) to Unit
            }
        }
    }

    suspend fun deletePurchaseReturn(userId: String, returnId: String): Result<Unit> = runSafe {
        require(returnId.isNotBlank()) { "Return ID is required." }
        mutate { state ->
            state.copy(purchaseReturns = state.purchaseReturns.filterNot { it.id == returnId }) to Unit
        }
    }

    // ---- Voice Shortcut Operations ----

    suspend fun saveVoiceShortcut(
        userId: String,
        existingId: String?,
        label: String,
        promptText: String,
        defaultStatus: BillStatus,
        languageTag: String
    ): Result<Unit> {
        val cleanLabel = label.trim()
        val cleanPrompt = promptText.trim()
        val cleanLang = languageTag.trim()
        if (cleanLabel.isEmpty() || cleanLabel.length > 28) {
            return Result.failure(IllegalArgumentException("Shortcut label must be 1–28 characters."))
        }
        if (cleanPrompt.length > 200) {
            return Result.failure(IllegalArgumentException("Dictation prompt must be 200 characters or fewer."))
        }
        if (cleanLang.length > 16) {
            return Result.failure(IllegalArgumentException("Invalid speech language code."))
        }

        val isUpdate = !existingId.isNullOrBlank()
        return runSafe {
            mutate { state ->
                val now = nowTs()
                val nextShortcuts = if (isUpdate) {
                    state.voiceShortcuts.map { sc ->
                        if (sc.id == existingId) {
                            sc.copy(
                                label = cleanLabel,
                                promptText = cleanPrompt,
                                defaultStatus = defaultStatus.name,
                                languageTag = cleanLang,
                                updatedAt = now
                            )
                        } else sc
                    }
                } else {
                    state.voiceShortcuts + VoiceShortcut(
                        id = newId(),
                        userId = LOCAL_USER_ID,
                        label = cleanLabel,
                        promptText = cleanPrompt,
                        defaultStatus = defaultStatus.name,
                        languageTag = cleanLang,
                        createdAt = now,
                        updatedAt = now
                    )
                }
                state.copy(voiceShortcuts = nextShortcuts) to Unit
            }
        }
    }

    suspend fun deleteVoiceShortcut(userId: String, shortcutId: String): Result<Unit> = runSafe {
        require(shortcutId.isNotBlank()) { "Shortcut ID is required." }
        mutate { state ->
            state.copy(voiceShortcuts = state.voiceShortcuts.filterNot { it.id == shortcutId }) to Unit
        }
    }

    // ---- Purchase Order Operations ----

    suspend fun createPurchaseOrdersBatch(
        userId: String,
        drafts: List<NewPurchaseOrderInput>
    ): Result<Int> {
        if (drafts.isEmpty()) {
            return Result.failure(IllegalArgumentException("Select at least one supplier order to create."))
        }
        return runSafe {
            mutate { state ->
                val now = nowTs()
                val created = drafts.map { draft ->
                    val cleanSupplier = draft.supplierName.trim()
                    val cleanPhone = draft.supplierPhone.trim()
                    val cleanPoNo = draft.poNumber.trim()
                    val cleanNotes = draft.notes.trim()
                    require(cleanSupplier.isNotEmpty() && cleanSupplier.length <= 100) {
                        "Supplier name must be 1–100 characters."
                    }
                    require(cleanPhone.length <= 30) { "Phone must be 30 characters or fewer." }
                    require(cleanPoNo.length <= 40) { "PO number must be 40 characters or fewer." }
                    require(cleanNotes.length <= 300) { "Notes must be 300 characters or fewer." }
                    require(draft.items.isNotEmpty() && draft.items.size <= 50) {
                        "Each PO must have 1–50 line items."
                    }
                    require(draft.items.all { it.quantity > 0L && it.unitCost >= 0.0 && it.name.trim().isNotEmpty() }) {
                        "Every item needs a name, quantity above 0, and non-negative cost."
                    }
                    val normalizedItems = draft.items.map { line ->
                        PurchaseLineItem(
                            itemId = line.itemId,
                            name = line.name.trim().take(120),
                            quantity = line.quantity,
                            unitCost = roundMoney(line.unitCost)
                        )
                    }
                    val totals = computePurchaseReturnTotals(items = normalizedItems, taxPercent = draft.taxPercent)
                    PurchaseOrder(
                        id = newId(),
                        userId = LOCAL_USER_ID,
                        poNumber = cleanPoNo,
                        supplierName = cleanSupplier,
                        supplierPhone = cleanPhone,
                        status = PurchaseOrderStatus.DRAFT.name,
                        items = normalizedItems,
                        subtotal = totals.subtotal,
                        taxPercent = totals.taxPercent,
                        taxAmount = totals.taxAmount,
                        total = totals.total,
                        linkedPurchaseId = "",
                        notes = cleanNotes,
                        createdAt = now,
                        updatedAt = now
                    )
                }
                state.copy(purchaseOrders = state.purchaseOrders + created) to created.size
            }
        }
    }

    suspend fun updatePurchaseOrderStatus(
        userId: String,
        orderId: String,
        newStatus: PurchaseOrderStatus
    ): Result<Unit> = runSafe {
        require(orderId.isNotBlank()) { "Order ID is required." }
        mutate { state ->
            val now = nowTs()
            state.copy(
                purchaseOrders = state.purchaseOrders.map { po ->
                    if (po.id == orderId) po.copy(status = newStatus.name, updatedAt = now) else po
                }
            ) to Unit
        }
    }

    suspend fun updatePurchaseOrderNotes(
        userId: String,
        orderId: String,
        notes: String
    ): Result<Unit> {
        val cleanNotes = notes.trim()
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        return runSafe {
            require(orderId.isNotBlank()) { "Order ID is required." }
            mutate { state ->
                val now = nowTs()
                state.copy(
                    purchaseOrders = state.purchaseOrders.map { po ->
                        if (po.id == orderId) po.copy(notes = cleanNotes, updatedAt = now) else po
                    }
                ) to Unit
            }
        }
    }

    suspend fun deletePurchaseOrder(userId: String, orderId: String): Result<Unit> = runSafe {
        require(orderId.isNotBlank()) { "Order ID is required." }
        mutate { state ->
            state.copy(purchaseOrders = state.purchaseOrders.filterNot { it.id == orderId }) to Unit
        }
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
        if (order.id.isBlank()) {
            return Result.failure(IllegalArgumentException("Invalid Purchase Order."))
        }
        val cleanInvoice = invoiceNumber.trim()
        val cleanNotes = notes.trim()
        if (cleanInvoice.length > 40) {
            return Result.failure(IllegalArgumentException("Invoice number must be 40 characters or fewer."))
        }
        if (cleanNotes.length > 300) {
            return Result.failure(IllegalArgumentException("Notes must be 300 characters or fewer."))
        }
        if (order.items.isEmpty() || order.items.size > 50) {
            return Result.failure(IllegalArgumentException("Purchase Order must contain 1–50 items."))
        }

        val normalizedItems = order.items.map { line ->
            PurchaseLineItem(
                itemId = line.itemId,
                name = line.name.trim().take(120),
                quantity = line.quantity.coerceAtLeast(1L),
                unitCost = roundMoney(line.unitCost.coerceAtLeast(0.0))
            )
        }
        val totals = computePurchaseTotals(
            items = normalizedItems,
            taxPercent = taxPercent,
            selectedStatus = paymentStatus,
            partialPaidNow = amountPaidNow
        )

        return runSafe {
            mutate { state ->
                val liveOrder = state.purchaseOrders.firstOrNull { it.id == order.id } ?: order
                require(liveOrder.orderStatus != PurchaseOrderStatus.RECEIVED) {
                    "This Purchase Order has already been received."
                }
                val now = nowTs()
                val purchaseId = newId()
                val purchase = Purchase(
                    id = purchaseId,
                    userId = LOCAL_USER_ID,
                    supplierName = liveOrder.supplierName.trim().take(100),
                    supplierPhone = liveOrder.supplierPhone.trim().take(30),
                    invoiceNumber = cleanInvoice,
                    paymentStatus = totals.paymentStatus.name,
                    items = normalizedItems,
                    subtotal = totals.subtotal,
                    taxPercent = totals.taxPercent,
                    taxAmount = totals.taxAmount,
                    total = totals.total,
                    amountPaid = totals.amountPaid,
                    balanceDue = totals.balanceDue,
                    notes = cleanNotes,
                    createdAt = now,
                    updatedAt = now
                )
                val (nextInventory, touchedCount) = applyPurchaseRestock(state.inventory, normalizedItems, now)
                val nextOrders = state.purchaseOrders.map { po ->
                    if (po.id == liveOrder.id) {
                        po.copy(
                            status = PurchaseOrderStatus.RECEIVED.name,
                            linkedPurchaseId = purchaseId,
                            notes = cleanNotes.ifBlank { po.notes }.take(300),
                            updatedAt = now
                        )
                    } else po
                }
                state.copy(
                    purchases = state.purchases + purchase,
                    inventory = nextInventory,
                    purchaseOrders = nextOrders
                ) to touchedCount
            }
        }
    }

    // ---- Day Book / Cash Entry Operations ----

    suspend fun fetchKhataEntriesForAccounts(
        userId: String,
        accounts: List<KhataAccount>,
        minActivityMillis: Long
    ): Result<List<KhataEntry>> = runSafe {
        ensureLoaded()
        val state = stateFlow.value
        val eligibleIds = accounts.filter { acc ->
            acc.id.isNotBlank() &&
                (acc.lastActivityAt?.toDate()?.time ?: Long.MAX_VALUE) >= minActivityMillis
        }.map { it.id }
        eligibleIds.flatMap { id -> state.khataEntries[id] ?: emptyList() }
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
        val cleanNotes = notes.trim()
        val cleanAmount = roundMoney(amount)
        if (cleanTitle.isEmpty() || cleanTitle.length > 80) {
            return Result.failure(IllegalArgumentException("Enter a title between 1 and 80 characters."))
        }
        if (cleanAmount <= 0.0 || cleanAmount > 100_000_000.0) {
            return Result.failure(IllegalArgumentException("Enter an amount greater than zero."))
        }
        if (!Regex("^[0-9]{4}-[0-9]{2}-[0-9]{2}$").matches(entryDateKey)) {
            return Result.failure(IllegalArgumentException("Invalid entry date."))
        }
        if (cleanNotes.length > 240) {
            return Result.failure(IllegalArgumentException("Notes must be 240 characters or fewer."))
        }

        val isUpdate = !existingId.isNullOrBlank()
        return runSafe {
            mutate { state ->
                val now = nowTs()
                if (isUpdate && existingId != null) {
                    val nextEntries = state.cashEntries.map { entry ->
                        if (entry.id == existingId) {
                            entry.copy(
                                direction = direction.name,
                                category = category.name,
                                title = cleanTitle,
                                amount = cleanAmount,
                                paymentMode = paymentMode.name,
                                entryDateKey = entryDateKey,
                                notes = cleanNotes,
                                updatedAt = now
                            )
                        } else entry
                    }
                    state.copy(cashEntries = nextEntries) to existingId
                } else {
                    val id = newId()
                    val entry = CashEntry(
                        id = id,
                        userId = LOCAL_USER_ID,
                        direction = direction.name,
                        category = category.name,
                        title = cleanTitle,
                        amount = cleanAmount,
                        paymentMode = paymentMode.name,
                        entryDateKey = entryDateKey,
                        notes = cleanNotes,
                        createdAt = now,
                        updatedAt = now
                    )
                    state.copy(cashEntries = state.cashEntries + entry) to id
                }
            }
        }
    }

    suspend fun deleteCashEntry(userId: String, entryId: String): Result<Unit> = runSafe {
        require(entryId.isNotBlank()) { "Entry ID is required." }
        mutate { state ->
            state.copy(cashEntries = state.cashEntries.filterNot { it.id == entryId }) to Unit
        }
    }

    // ---- Item Demand Operations ----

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
        val cleanName = itemName.trim()
        val cleanItemId = itemId.trim().take(128)
        val cleanCust = customerName.trim().take(100)
        val cleanPhone = customerPhone.trim().take(30)
        val cleanNotes = notes.trim().take(240)
        val cleanQty = requestedQty.coerceIn(1L, 1_000_000L)
        if (cleanName.isEmpty() || cleanName.length > 120) {
            return Result.failure(IllegalArgumentException("Enter an item name between 1 and 120 characters."))
        }
        val isUpdate = !existingId.isNullOrBlank()
        return runSafe {
            mutate { state ->
                val now = nowTs()
                if (isUpdate && existingId != null) {
                    val nextDemands = state.itemDemands.map { req ->
                        if (req.id == existingId) {
                            req.copy(
                                itemId = cleanItemId,
                                itemName = cleanName,
                                requestedQty = cleanQty,
                                customerName = cleanCust,
                                customerPhone = cleanPhone,
                                priority = priority.name,
                                status = status.name,
                                notes = cleanNotes,
                                updatedAt = now
                            )
                        } else req
                    }
                    state.copy(itemDemands = nextDemands) to existingId
                } else {
                    val id = newId()
                    val req = ItemDemandRequest(
                        id = id,
                        userId = LOCAL_USER_ID,
                        itemId = cleanItemId,
                        itemName = cleanName,
                        requestedQty = cleanQty,
                        customerName = cleanCust,
                        customerPhone = cleanPhone,
                        priority = priority.name,
                        status = status.name,
                        notes = cleanNotes,
                        createdAt = now,
                        updatedAt = now
                    )
                    state.copy(itemDemands = state.itemDemands + req) to id
                }
            }
        }
    }

    suspend fun updateItemDemandStatus(
        userId: String,
        demandId: String,
        status: DemandStatus
    ): Result<Unit> = runSafe {
        require(demandId.isNotBlank()) { "Demand ID is required." }
        mutate { state ->
            val now = nowTs()
            state.copy(
                itemDemands = state.itemDemands.map { req ->
                    if (req.id == demandId) req.copy(status = status.name, updatedAt = now) else req
                }
            ) to Unit
        }
    }

    suspend fun deleteItemDemand(userId: String, demandId: String): Result<Unit> = runSafe {
        require(demandId.isNotBlank()) { "Demand ID is required." }
        mutate { state ->
            state.copy(itemDemands = state.itemDemands.filterNot { it.id == demandId }) to Unit
        }
    }

    // ---- Helpers ----

    private fun applyStockDeduction(
        inventory: List<InventoryItem>,
        items: List<BillLineItem>,
        now: Timestamp
    ): List<InventoryItem> {
        val qtySoldByItem = mutableMapOf<String, Long>()
        val existingIds = inventory.map { it.id }.toSet()
        items.forEach { line ->
            if (line.itemId.isNotBlank() && line.itemId in existingIds) {
                qtySoldByItem[line.itemId] = (qtySoldByItem[line.itemId] ?: 0L) + line.quantity
            }
        }
        if (qtySoldByItem.isEmpty()) return inventory
        return inventory.map { item ->
            val sold = qtySoldByItem[item.id]
            if (sold != null) item.copy(quantity = max(0L, item.quantity - sold), updatedAt = now) else item
        }
    }

    private fun applyPurchaseRestock(
        inventory: List<InventoryItem>,
        items: List<PurchaseLineItem>,
        now: Timestamp
    ): Pair<List<InventoryItem>, Int> {
        val existingIds = inventory.map { it.id }.toSet()
        val qtyAddedByItem = mutableMapOf<String, Long>()
        val latestCostByItem = mutableMapOf<String, Double>()
        items.forEach { line ->
            if (line.itemId.isNotBlank() && line.itemId in existingIds) {
                qtyAddedByItem[line.itemId] = (qtyAddedByItem[line.itemId] ?: 0L) + line.quantity
                latestCostByItem[line.itemId] = line.unitCost
            }
        }
        if (qtyAddedByItem.isEmpty()) return inventory to 0
        val updated = inventory.map { item ->
            val added = qtyAddedByItem[item.id]
            if (added != null) {
                item.copy(
                    quantity = (item.quantity + added).coerceAtMost(10_000_000L),
                    costPrice = roundMoney(latestCostByItem[item.id] ?: item.costPrice),
                    updatedAt = now
                )
            } else item
        }
        return updated to qtyAddedByItem.size
    }

    private suspend inline fun <T> runSafe(block: () -> T): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Log.e(TAG, "Local DB operation failed", e)
        Result.failure(e)
    }

    private fun roundMoney(value: Double): Double = roundMoneyAmount(value)

    // ---- JSON Serialization ----

    private fun Timestamp?.toMillisOrNull(): Long? = this?.toDate()?.time

    private fun JSONObject.optTs(key: String): Timestamp? =
        if (has(key) && !isNull(key)) Timestamp(Date(optLong(key, 0L))) else null

    private fun JSONObject.safeDouble(key: String, default: Double = 0.0): Double {
        val v = optDouble(key, default)
        return if (v.isFinite()) v else default
    }

    private fun encodeState(state: LocalDatabaseState): JSONObject = JSONObject().apply {
        put("version", 1)
        put("settings", JSONObject().apply {
            val s = state.settings
            put("id", s.id)
            put("userId", s.userId)
            put("businessName", s.businessName)
            put("currencySymbol", s.currencySymbol)
            put("defaultTaxRate", s.defaultTaxRate)
            put("invoicePrefix", s.invoicePrefix)
            put("nextInvoiceSeq", s.nextInvoiceSeq)
            put("upiId", s.upiId)
            put("receiptPhone", s.receiptPhone)
            put("receiptAddress", s.receiptAddress)
            put("receiptGstin", s.receiptGstin)
            put("receiptHeaderNote", s.receiptHeaderNote)
            put("receiptFooterNote", s.receiptFooterNote)
            s.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
            s.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
        })
        put("inventory", JSONArray().apply {
            state.inventory.forEach { item ->
                put(JSONObject().apply {
                    put("id", item.id)
                    put("userId", item.userId)
                    put("name", item.name)
                    put("sku", item.sku)
                    put("category", item.category)
                    put("unitPrice", item.unitPrice)
                    put("costPrice", item.costPrice)
                    put("quantity", item.quantity)
                    put("lowStockThreshold", item.lowStockThreshold)
                    put("unit", item.unit)
                    item.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    item.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("bills", JSONArray().apply {
            state.bills.forEach { b ->
                put(JSONObject().apply {
                    put("id", b.id)
                    put("userId", b.userId)
                    put("invoiceNumber", b.invoiceNumber)
                    put("customerName", b.customerName)
                    put("customerPhone", b.customerPhone)
                    put("status", b.status)
                    put("items", encodeBillItems(b.items))
                    put("subtotal", b.subtotal)
                    put("discountPercent", b.discountPercent)
                    put("discountAmount", b.discountAmount)
                    put("taxPercent", b.taxPercent)
                    put("taxAmount", b.taxAmount)
                    put("total", b.total)
                    put("notes", b.notes)
                    put("amountPaid", b.amountPaid)
                    put("creditAmount", b.creditAmount)
                    put("khataCustomerId", b.khataCustomerId)
                    put("holdTag", b.holdTag)
                    put("paymentMode", b.paymentMode)
                    b.paidAt.toMillisOrNull()?.let { put("paidAt", it) }
                    b.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    b.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("khataAccounts", JSONArray().apply {
            state.khataAccounts.forEach { a ->
                put(JSONObject().apply {
                    put("id", a.id)
                    put("userId", a.userId)
                    put("customerName", a.customerName)
                    put("customerPhone", a.customerPhone)
                    put("normalizedKey", a.normalizedKey)
                    put("currentBalance", a.currentBalance)
                    put("totalCreditGiven", a.totalCreditGiven)
                    put("totalRepaid", a.totalRepaid)
                    put("notes", a.notes)
                    a.lastActivityAt.toMillisOrNull()?.let { put("lastActivityAt", it) }
                    a.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    a.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("khataEntries", JSONObject().apply {
            state.khataEntries.forEach { (custId, list) ->
                put(custId, JSONArray().apply {
                    list.forEach { e ->
                        put(JSONObject().apply {
                            put("id", e.id)
                            put("userId", e.userId)
                            put("customerId", e.customerId)
                            put("type", e.type)
                            put("amount", e.amount)
                            put("balanceAfter", e.balanceAfter)
                            put("billId", e.billId)
                            put("invoiceNumber", e.invoiceNumber)
                            put("note", e.note)
                            put("paymentMode", e.paymentMode)
                            e.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                        })
                    }
                })
            }
        })
        put("purchases", JSONArray().apply {
            state.purchases.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("userId", p.userId)
                    put("supplierName", p.supplierName)
                    put("supplierPhone", p.supplierPhone)
                    put("invoiceNumber", p.invoiceNumber)
                    put("paymentStatus", p.paymentStatus)
                    put("items", encodePurchaseItems(p.items))
                    put("subtotal", p.subtotal)
                    put("taxPercent", p.taxPercent)
                    put("taxAmount", p.taxAmount)
                    put("total", p.total)
                    put("amountPaid", p.amountPaid)
                    put("balanceDue", p.balanceDue)
                    put("notes", p.notes)
                    put("paymentMode", p.paymentMode)
                    p.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    p.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("purchaseReturns", JSONArray().apply {
            state.purchaseReturns.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("userId", r.userId)
                    put("returnNumber", r.returnNumber)
                    put("linkedPurchaseId", r.linkedPurchaseId)
                    put("linkedInvoiceNumber", r.linkedInvoiceNumber)
                    put("supplierName", r.supplierName)
                    put("supplierPhone", r.supplierPhone)
                    put("reason", r.reason)
                    put("settlementStatus", r.settlementStatus)
                    put("items", encodePurchaseItems(r.items))
                    put("subtotal", r.subtotal)
                    put("taxPercent", r.taxPercent)
                    put("taxAmount", r.taxAmount)
                    put("total", r.total)
                    put("notes", r.notes)
                    put("paymentMode", r.paymentMode)
                    r.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    r.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("voiceShortcuts", JSONArray().apply {
            state.voiceShortcuts.forEach { sc ->
                put(JSONObject().apply {
                    put("id", sc.id)
                    put("userId", sc.userId)
                    put("label", sc.label)
                    put("promptText", sc.promptText)
                    put("defaultStatus", sc.defaultStatus)
                    put("languageTag", sc.languageTag)
                    sc.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    sc.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("purchaseOrders", JSONArray().apply {
            state.purchaseOrders.forEach { po ->
                put(JSONObject().apply {
                    put("id", po.id)
                    put("userId", po.userId)
                    put("poNumber", po.poNumber)
                    put("supplierName", po.supplierName)
                    put("supplierPhone", po.supplierPhone)
                    put("status", po.status)
                    put("items", encodePurchaseItems(po.items))
                    put("subtotal", po.subtotal)
                    put("taxPercent", po.taxPercent)
                    put("taxAmount", po.taxAmount)
                    put("total", po.total)
                    put("linkedPurchaseId", po.linkedPurchaseId)
                    put("notes", po.notes)
                    po.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    po.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("cashEntries", JSONArray().apply {
            state.cashEntries.forEach { c ->
                put(JSONObject().apply {
                    put("id", c.id)
                    put("userId", c.userId)
                    put("direction", c.direction)
                    put("category", c.category)
                    put("title", c.title)
                    put("amount", c.amount)
                    put("paymentMode", c.paymentMode)
                    put("entryDateKey", c.entryDateKey)
                    put("notes", c.notes)
                    c.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    c.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
        put("itemDemands", JSONArray().apply {
            state.itemDemands.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("userId", d.userId)
                    put("itemId", d.itemId)
                    put("itemName", d.itemName)
                    put("requestedQty", d.requestedQty)
                    put("customerName", d.customerName)
                    put("customerPhone", d.customerPhone)
                    put("priority", d.priority)
                    put("status", d.status)
                    put("notes", d.notes)
                    d.createdAt.toMillisOrNull()?.let { put("createdAt", it) }
                    d.updatedAt.toMillisOrNull()?.let { put("updatedAt", it) }
                })
            }
        })
    }

    private fun encodeBillItems(items: List<BillLineItem>): JSONArray = JSONArray().apply {
        items.forEach { line ->
            put(JSONObject().apply {
                put("itemId", line.itemId)
                put("name", line.name)
                put("quantity", line.quantity)
                put("unitPrice", line.unitPrice)
            })
        }
    }

    private fun encodePurchaseItems(items: List<PurchaseLineItem>): JSONArray = JSONArray().apply {
        items.forEach { line ->
            put(JSONObject().apply {
                put("itemId", line.itemId)
                put("name", line.name)
                put("quantity", line.quantity)
                put("unitCost", line.unitCost)
            })
        }
    }

    private fun decodeBillItems(arr: JSONArray?): List<BillLineItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            BillLineItem(
                itemId = o.optString("itemId"),
                name = o.optString("name"),
                quantity = o.optLong("quantity", 1L),
                unitPrice = o.safeDouble("unitPrice")
            )
        }
    }

    private fun decodePurchaseItems(arr: JSONArray?): List<PurchaseLineItem> {
        if (arr == null) return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            PurchaseLineItem(
                itemId = o.optString("itemId"),
                name = o.optString("name"),
                quantity = o.optLong("quantity", 1L),
                unitCost = o.safeDouble("unitCost")
            )
        }
    }

    private fun decodeState(root: JSONObject): LocalDatabaseState {
        val settingsObj = root.optJSONObject("settings")
        val settings = if (settingsObj != null) {
            BusinessSettings(
                id = settingsObj.optString("id"),
                userId = settingsObj.optString("userId", LOCAL_USER_ID),
                businessName = settingsObj.optString("businessName", "My Store"),
                currencySymbol = settingsObj.optString("currencySymbol", "$"),
                defaultTaxRate = settingsObj.safeDouble("defaultTaxRate", 8.0),
                invoicePrefix = settingsObj.optString("invoicePrefix", "INV"),
                nextInvoiceSeq = settingsObj.optLong("nextInvoiceSeq", 1001L),
                upiId = settingsObj.optString("upiId"),
                receiptPhone = settingsObj.optString("receiptPhone"),
                receiptAddress = settingsObj.optString("receiptAddress"),
                receiptGstin = settingsObj.optString("receiptGstin"),
                receiptHeaderNote = settingsObj.optString("receiptHeaderNote"),
                receiptFooterNote = settingsObj.optString("receiptFooterNote"),
                createdAt = settingsObj.optTs("createdAt"),
                updatedAt = settingsObj.optTs("updatedAt")
            )
        } else {
            BusinessSettings(userId = LOCAL_USER_ID)
        }

        val inventoryArr = root.optJSONArray("inventory")
        val inventory = if (inventoryArr != null) {
            (0 until inventoryArr.length()).mapNotNull { i ->
                val o = inventoryArr.optJSONObject(i) ?: return@mapNotNull null
                InventoryItem(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    name = o.optString("name"),
                    sku = o.optString("sku"),
                    category = o.optString("category", "General"),
                    unitPrice = o.safeDouble("unitPrice"),
                    costPrice = o.safeDouble("costPrice"),
                    quantity = o.optLong("quantity", 0L),
                    lowStockThreshold = o.optLong("lowStockThreshold", 5L),
                    unit = o.optString("unit", "pcs"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val billsArr = root.optJSONArray("bills")
        val bills = if (billsArr != null) {
            (0 until billsArr.length()).mapNotNull { i ->
                val o = billsArr.optJSONObject(i) ?: return@mapNotNull null
                Bill(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    invoiceNumber = o.optString("invoiceNumber"),
                    customerName = o.optString("customerName"),
                    customerPhone = o.optString("customerPhone"),
                    status = o.optString("status", BillStatus.PENDING.name),
                    items = decodeBillItems(o.optJSONArray("items")),
                    subtotal = o.safeDouble("subtotal"),
                    discountPercent = o.safeDouble("discountPercent"),
                    discountAmount = o.safeDouble("discountAmount"),
                    taxPercent = o.safeDouble("taxPercent"),
                    taxAmount = o.safeDouble("taxAmount"),
                    total = o.safeDouble("total"),
                    notes = o.optString("notes"),
                    amountPaid = o.safeDouble("amountPaid"),
                    creditAmount = o.safeDouble("creditAmount"),
                    khataCustomerId = o.optString("khataCustomerId"),
                    holdTag = o.optString("holdTag"),
                    paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
                    paidAt = o.optTs("paidAt"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val khataArr = root.optJSONArray("khataAccounts")
        val khataAccounts = if (khataArr != null) {
            (0 until khataArr.length()).mapNotNull { i ->
                val o = khataArr.optJSONObject(i) ?: return@mapNotNull null
                KhataAccount(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    customerName = o.optString("customerName"),
                    customerPhone = o.optString("customerPhone"),
                    normalizedKey = o.optString("normalizedKey"),
                    currentBalance = o.safeDouble("currentBalance"),
                    totalCreditGiven = o.safeDouble("totalCreditGiven"),
                    totalRepaid = o.safeDouble("totalRepaid"),
                    notes = o.optString("notes"),
                    lastActivityAt = o.optTs("lastActivityAt"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val khataEntriesObj = root.optJSONObject("khataEntries")
        val khataEntries = mutableMapOf<String, List<KhataEntry>>()
        if (khataEntriesObj != null) {
            val keys = khataEntriesObj.keys()
            while (keys.hasNext()) {
                val custId = keys.next()
                val arr = khataEntriesObj.optJSONArray(custId) ?: continue
                khataEntries[custId] = (0 until arr.length()).mapNotNull { i ->
                    val o = arr.optJSONObject(i) ?: return@mapNotNull null
                    KhataEntry(
                        id = o.optString("id"),
                        userId = o.optString("userId", LOCAL_USER_ID),
                        customerId = o.optString("customerId", custId),
                        type = o.optString("type", KhataEntryType.CREDIT.name),
                        amount = o.safeDouble("amount"),
                        balanceAfter = o.safeDouble("balanceAfter"),
                        billId = o.optString("billId"),
                        invoiceNumber = o.optString("invoiceNumber"),
                        note = o.optString("note"),
                        paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
                        createdAt = o.optTs("createdAt")
                    )
                }
            }
        }

        val purchasesArr = root.optJSONArray("purchases")
        val purchases = if (purchasesArr != null) {
            (0 until purchasesArr.length()).mapNotNull { i ->
                val o = purchasesArr.optJSONObject(i) ?: return@mapNotNull null
                Purchase(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    supplierName = o.optString("supplierName"),
                    supplierPhone = o.optString("supplierPhone"),
                    invoiceNumber = o.optString("invoiceNumber"),
                    paymentStatus = o.optString("paymentStatus", PurchasePaymentStatus.UNPAID.name),
                    items = decodePurchaseItems(o.optJSONArray("items")),
                    subtotal = o.safeDouble("subtotal"),
                    taxPercent = o.safeDouble("taxPercent"),
                    taxAmount = o.safeDouble("taxAmount"),
                    total = o.safeDouble("total"),
                    amountPaid = o.safeDouble("amountPaid"),
                    balanceDue = o.safeDouble("balanceDue"),
                    notes = o.optString("notes"),
                    paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val returnsArr = root.optJSONArray("purchaseReturns")
        val purchaseReturns = if (returnsArr != null) {
            (0 until returnsArr.length()).mapNotNull { i ->
                val o = returnsArr.optJSONObject(i) ?: return@mapNotNull null
                PurchaseReturn(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    returnNumber = o.optString("returnNumber"),
                    linkedPurchaseId = o.optString("linkedPurchaseId"),
                    linkedInvoiceNumber = o.optString("linkedInvoiceNumber"),
                    supplierName = o.optString("supplierName"),
                    supplierPhone = o.optString("supplierPhone"),
                    reason = o.optString("reason", PurchaseReturnReason.DAMAGED.name),
                    settlementStatus = o.optString("settlementStatus", ReturnSettlementStatus.PENDING_CREDIT.name),
                    items = decodePurchaseItems(o.optJSONArray("items")),
                    subtotal = o.safeDouble("subtotal"),
                    taxPercent = o.safeDouble("taxPercent"),
                    taxAmount = o.safeDouble("taxAmount"),
                    total = o.safeDouble("total"),
                    notes = o.optString("notes"),
                    paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val shortcutsArr = root.optJSONArray("voiceShortcuts")
        val voiceShortcuts = if (shortcutsArr != null) {
            (0 until shortcutsArr.length()).mapNotNull { i ->
                val o = shortcutsArr.optJSONObject(i) ?: return@mapNotNull null
                VoiceShortcut(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    label = o.optString("label"),
                    promptText = o.optString("promptText"),
                    defaultStatus = o.optString("defaultStatus", BillStatus.PENDING.name),
                    languageTag = o.optString("languageTag"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val ordersArr = root.optJSONArray("purchaseOrders")
        val purchaseOrders = if (ordersArr != null) {
            (0 until ordersArr.length()).mapNotNull { i ->
                val o = ordersArr.optJSONObject(i) ?: return@mapNotNull null
                PurchaseOrder(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    poNumber = o.optString("poNumber"),
                    supplierName = o.optString("supplierName"),
                    supplierPhone = o.optString("supplierPhone"),
                    status = o.optString("status", PurchaseOrderStatus.DRAFT.name),
                    items = decodePurchaseItems(o.optJSONArray("items")),
                    subtotal = o.safeDouble("subtotal"),
                    taxPercent = o.safeDouble("taxPercent"),
                    taxAmount = o.safeDouble("taxAmount"),
                    total = o.safeDouble("total"),
                    linkedPurchaseId = o.optString("linkedPurchaseId"),
                    notes = o.optString("notes"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val cashArr = root.optJSONArray("cashEntries")
        val cashEntries = if (cashArr != null) {
            (0 until cashArr.length()).mapNotNull { i ->
                val o = cashArr.optJSONObject(i) ?: return@mapNotNull null
                CashEntry(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    direction = o.optString("direction", CashDirection.OUT.name),
                    category = o.optString("category", CashCategory.EXPENSE.name),
                    title = o.optString("title"),
                    amount = o.safeDouble("amount"),
                    paymentMode = o.optString("paymentMode", PaymentMode.CASH.name),
                    entryDateKey = o.optString("entryDateKey"),
                    notes = o.optString("notes"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        val demandsArr = root.optJSONArray("itemDemands")
        val itemDemands = if (demandsArr != null) {
            (0 until demandsArr.length()).mapNotNull { i ->
                val o = demandsArr.optJSONObject(i) ?: return@mapNotNull null
                ItemDemandRequest(
                    id = o.optString("id"),
                    userId = o.optString("userId", LOCAL_USER_ID),
                    itemId = o.optString("itemId"),
                    itemName = o.optString("itemName"),
                    requestedQty = o.optLong("requestedQty", 1L),
                    customerName = o.optString("customerName"),
                    customerPhone = o.optString("customerPhone"),
                    priority = o.optString("priority", DemandPriority.NORMAL.name),
                    status = o.optString("status", DemandStatus.WAITING.name),
                    notes = o.optString("notes"),
                    createdAt = o.optTs("createdAt"),
                    updatedAt = o.optTs("updatedAt")
                )
            }
        } else emptyList()

        return LocalDatabaseState(
            inventory = inventory,
            bills = bills,
            settings = settings,
            khataAccounts = khataAccounts,
            khataEntries = khataEntries,
            purchases = purchases,
            purchaseReturns = purchaseReturns,
            voiceShortcuts = voiceShortcuts,
            purchaseOrders = purchaseOrders,
            cashEntries = cashEntries,
            itemDemands = itemDemands
        )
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
