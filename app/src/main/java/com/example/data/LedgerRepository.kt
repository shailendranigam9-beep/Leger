package com.example.data

import com.google.firebase.Firebase
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.auth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlin.math.max
import kotlin.math.roundToLong

class LedgerRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = Firebase.auth
) {
    private fun requireUserId(expectedUserId: String? = null): String {
        val uid = auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google to continue.")
        if (expectedUserId != null && uid != expectedUserId) {
            throw IllegalStateException("Signed-in account changed. Please try again.")
        }
        return uid
    }

    private fun inventoryCollection(userId: String) =
        db.collection("users").document(userId).collection("inventory")

    private fun billsCollection(userId: String) =
        db.collection("users").document(userId).collection("bills")

    private fun settingsDoc(userId: String) =
        db.collection("users").document(userId).collection("settings").document("profile")

    private fun khataCollection(userId: String) =
        db.collection("users").document(userId).collection("khata")

    private fun khataEntriesCollection(userId: String, customerId: String) =
        khataCollection(userId).document(customerId).collection("entries")

    private fun purchasesCollection(userId: String) =
        db.collection("users").document(userId).collection("purchases")

    private fun purchaseReturnsCollection(userId: String) =
        db.collection("users").document(userId).collection("purchaseReturns")

    private fun voiceShortcutsCollection(userId: String) =
        db.collection("users").document(userId).collection("voiceShortcuts")

    private fun purchaseOrdersCollection(userId: String) =
        db.collection("users").document(userId).collection("purchaseOrders")

    private fun cashEntriesCollection(userId: String) =
        db.collection("users").document(userId).collection("cashEntries")

    private fun itemDemandsCollection(userId: String) =
        db.collection("users").document(userId).collection("itemDemands")

    fun observeInventory(userId: String): Flow<List<InventoryItem>> =
        inventoryCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    InventoryItem::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.name.lowercase() }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/inventory", userId)
                throw error
            }

    fun observeBills(userId: String): Flow<List<Bill>> =
        billsCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Bill::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/bills", userId)
                throw error
            }

    fun observeSettings(userId: String): Flow<BusinessSettings> =
        settingsDoc(userId)
            .snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(
                        BusinessSettings::class.java,
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                    ) ?: BusinessSettings(userId = userId)
                } else {
                    BusinessSettings(userId = userId)
                }
            }
            .catch { error ->
                logStreamError(error, OperationType.GET, "users/$userId/settings/profile", userId)
                throw error
            }

    fun observeKhataAccounts(userId: String): Flow<List<KhataAccount>> =
        khataCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    KhataAccount::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedWith(
                    compareByDescending<KhataAccount> { it.currentBalance }
                        .thenByDescending { it.lastActivityAt ?: Timestamp(0, 0) }
                )
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/khata", userId)
                throw error
            }

    fun observeKhataEntries(userId: String, customerId: String): Flow<List<KhataEntry>> =
        khataEntriesCollection(userId, customerId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    KhataEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/khata/$customerId/entries", userId)
                throw error
            }

    fun observePurchases(userId: String): Flow<List<Purchase>> =
        purchasesCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    Purchase::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/purchases", userId)
                throw error
            }

    fun observePurchaseReturns(userId: String): Flow<List<PurchaseReturn>> =
        purchaseReturnsCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    PurchaseReturn::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/purchaseReturns", userId)
                throw error
            }

    fun observePurchaseOrders(userId: String): Flow<List<PurchaseOrder>> =
        purchaseOrdersCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    PurchaseOrder::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/purchaseOrders", userId)
                throw error
            }

    private fun logStreamError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        expectedUid: String
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == expectedUid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }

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
        val path = if (isCreate) "users/$userId/inventory" else "users/$userId/inventory/$existingId"
        return try {
            val uid = requireUserId(userId)
            val docRef = if (isCreate) {
                inventoryCollection(uid).document()
            } else {
                inventoryCollection(uid).document(existingId)
            }
            if (isCreate) {
                val payload = mapOf(
                    "userId" to uid,
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "category" to cleanCategory,
                    "unitPrice" to roundMoney(unitPrice),
                    "costPrice" to roundMoney(costPrice),
                    "quantity" to quantity,
                    "lowStockThreshold" to lowStockThreshold,
                    "unit" to cleanUnit,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.set(payload).await()
            } else {
                val payload = mapOf(
                    "name" to cleanName,
                    "sku" to cleanSku,
                    "category" to cleanCategory,
                    "unitPrice" to roundMoney(unitPrice),
                    "costPrice" to roundMoney(costPrice),
                    "quantity" to quantity,
                    "lowStockThreshold" to lowStockThreshold,
                    "unit" to cleanUnit,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                docRef.update(payload).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isCreate) OperationType.CREATE else OperationType.UPDATE,
                path
            )
            Result.failure(e)
        }
    }

    suspend fun adjustStockQuantity(
        userId: String,
        itemId: String,
        newQuantity: Long
    ): Result<Unit> {
        val safeQty = max(0L, newQuantity)
        val path = "users/$userId/inventory/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank()) { "Item ID is required." }
            inventoryCollection(uid).document(itemId).update(
                mapOf(
                    "quantity" to safeQty,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteInventoryItem(userId: String, itemId: String): Result<Unit> {
        val path = "users/$userId/inventory/$itemId"
        return try {
            val uid = requireUserId(userId)
            require(itemId.isNotBlank()) { "Item ID is required." }
            inventoryCollection(uid).document(itemId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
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

        val seq = max(1L, currentSettings.nextInvoiceSeq)
        val prefix = currentSettings.invoicePrefix.trim().ifEmpty { "INV" }.take(12)
        val invoiceNumber = "$prefix-$seq"

        val path = "users/$userId/bills"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val billRef = billsCollection(uid).document()

            val postToKhata = recordToKhata && creditAmount > 0.005
            val khataRef = if (postToKhata) {
                if (khataAccountSnapshot != null && khataAccountSnapshot.id.isNotBlank()) {
                    khataCollection(uid).document(khataAccountSnapshot.id)
                } else {
                    khataCollection(uid).document()
                }
            } else null

            val billPayload = mutableMapOf<String, Any>(
                "userId" to uid,
                "invoiceNumber" to invoiceNumber,
                "customerName" to cleanCustomer,
                "customerPhone" to cleanPhone,
                "status" to effectiveStatus.name,
                "items" to items.map { it.toMap() },
                "subtotal" to subtotal,
                "discountPercent" to clampedDiscountPct,
                "discountAmount" to discountAmount,
                "taxPercent" to clampedTaxPct,
                "taxAmount" to taxAmount,
                "total" to total,
                "notes" to cleanNotes,
                "paymentMode" to paymentMode.name,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (effectiveStatus == BillStatus.PAID) {
                billPayload["paidAt"] = FieldValue.serverTimestamp()
            }
            if (postToKhata && khataRef != null) {
                billPayload["amountPaid"] = safePaidNow
                billPayload["creditAmount"] = creditAmount
                billPayload["khataCustomerId"] = khataRef.id
            }
            batch.set(billRef, billPayload)

            // Post credit to Khata account and append immutable ledger entry atomically
            if (postToKhata && khataRef != null) {
                val normalizedKey = normalizeKhataKey(cleanCustomer, cleanPhone).ifEmpty { "customer" }
                val newBalance = roundMoney((khataAccountSnapshot?.currentBalance ?: 0.0) + creditAmount)
                val newTotalCredit = roundMoney((khataAccountSnapshot?.totalCreditGiven ?: 0.0) + creditAmount)

                if (khataAccountSnapshot != null && khataAccountSnapshot.id.isNotBlank()) {
                    batch.update(
                        khataRef,
                        mapOf(
                            "customerName" to cleanCustomer,
                            "customerPhone" to cleanPhone.ifEmpty { khataAccountSnapshot.customerPhone },
                            "normalizedKey" to normalizedKey,
                            "currentBalance" to newBalance,
                            "totalCreditGiven" to newTotalCredit,
                            "lastActivityAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        khataRef,
                        mapOf(
                            "userId" to uid,
                            "customerName" to cleanCustomer,
                            "customerPhone" to cleanPhone,
                            "normalizedKey" to normalizedKey,
                            "currentBalance" to newBalance,
                            "totalCreditGiven" to newTotalCredit,
                            "totalRepaid" to 0.0,
                            "notes" to "",
                            "lastActivityAt" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val entryNote = if (safePaidNow > 0.005) {
                    "Bill $invoiceNumber (paid $safePaidNow now)".take(200)
                } else {
                    "Bill $invoiceNumber (full credit)".take(200)
                }
                val entryRef = khataEntriesCollection(uid, khataRef.id).document()
                batch.set(
                    entryRef,
                    mapOf(
                        "userId" to uid,
                        "customerId" to khataRef.id,
                        "type" to KhataEntryType.CREDIT.name,
                        "amount" to creditAmount,
                        "balanceAfter" to newBalance,
                        "billId" to billRef.id,
                        "invoiceNumber" to invoiceNumber,
                        "note" to entryNote,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Deduct stock atomically when saving a live bill (PENDING or PAID)
            if (effectiveStatus != BillStatus.DRAFT) {
                val inventoryById = inventorySnapshot.associateBy { it.id }
                val qtySoldByItem = mutableMapOf<String, Long>()
                items.forEach { line ->
                    if (line.itemId.isNotBlank() && inventoryById.containsKey(line.itemId)) {
                        qtySoldByItem[line.itemId] = (qtySoldByItem[line.itemId] ?: 0L) + line.quantity
                    }
                }
                qtySoldByItem.forEach { (itemId, soldQty) ->
                    val existing = inventoryById[itemId] ?: return@forEach
                    val updatedQty = max(0L, existing.quantity - soldQty)
                    batch.update(
                        inventoryCollection(uid).document(itemId),
                        mapOf(
                            "quantity" to updatedQty,
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
            }

            // Advance invoice sequence
            val sRef = settingsDoc(uid)
            if (settingsExistsInDb) {
                batch.update(
                    sRef,
                    mapOf(
                        "nextInvoiceSeq" to (seq + 1L),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            } else {
                batch.set(
                    sRef,
                    mapOf(
                        "userId" to uid,
                        "businessName" to currentSettings.businessName.trim().ifEmpty { "My Store" }.take(100),
                        "currencySymbol" to currentSettings.currencySymbol.trim().ifEmpty { "$" }.take(5),
                        "defaultTaxRate" to currentSettings.defaultTaxRate.coerceIn(0.0, 100.0),
                        "invoicePrefix" to prefix,
                        "nextInvoiceSeq" to (seq + 1L),
                        "upiId" to currentSettings.upiId.trim().take(100),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(invoiceNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updateBillStatus(
        userId: String,
        billId: String,
        newStatus: BillStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> {
        val path = "users/$userId/bills/$billId"
        return try {
            val uid = requireUserId(userId)
            require(billId.isNotBlank()) { "Bill ID is required." }
            val updates = mutableMapOf<String, Any>(
                "status" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (paymentMode != null) {
                updates["paymentMode"] = paymentMode.name
            }
            if (newStatus == BillStatus.PAID) {
                updates["paidAt"] = FieldValue.serverTimestamp()
            }
            billsCollection(uid).document(billId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    data class SavedHeldBillRef(
        val billId: String,
        val invoiceNumber: String,
        val isUpdate: Boolean
    )

    /**
     * Parks a new bill as a cloud-synced DRAFT (never deducts inventory stock) or updates an
     * existing held DRAFT bill in place without duplicating it or bumping nextInvoiceSeq.
     */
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
        val path = if (isUpdate) "users/$userId/bills/$existingBillId" else "users/$userId/bills"
        return try {
            val uid = requireUserId(userId)
            if (isUpdate && existingBillId != null) {
                val updates = mapOf<String, Any>(
                    "customerName" to cleanCustomer,
                    "customerPhone" to cleanPhone,
                    "status" to BillStatus.DRAFT.name,
                    "holdTag" to cleanTag,
                    "items" to items.map { it.toMap() },
                    "subtotal" to subtotal,
                    "discountPercent" to clampedDiscountPct,
                    "discountAmount" to discountAmount,
                    "taxPercent" to clampedTaxPct,
                    "taxAmount" to taxAmount,
                    "total" to total,
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                billsCollection(uid).document(existingBillId).update(updates).await()
                Result.success(
                    SavedHeldBillRef(
                        billId = existingBillId,
                        invoiceNumber = existingInvoiceNumber.orEmpty(),
                        isUpdate = true
                    )
                )
            } else {
                val seq = max(1L, currentSettings.nextInvoiceSeq)
                val prefix = currentSettings.invoicePrefix.trim().ifEmpty { "INV" }.take(12)
                val invoiceNumber = "$prefix-$seq"

                val batch = db.batch()
                val billRef = billsCollection(uid).document()
                val payload = mapOf<String, Any>(
                    "userId" to uid,
                    "invoiceNumber" to invoiceNumber,
                    "customerName" to cleanCustomer,
                    "customerPhone" to cleanPhone,
                    "status" to BillStatus.DRAFT.name,
                    "holdTag" to cleanTag,
                    "items" to items.map { it.toMap() },
                    "subtotal" to subtotal,
                    "discountPercent" to clampedDiscountPct,
                    "discountAmount" to discountAmount,
                    "taxPercent" to clampedTaxPct,
                    "taxAmount" to taxAmount,
                    "total" to total,
                    "notes" to cleanNotes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
                batch.set(billRef, payload)

                val sRef = settingsDoc(uid)
                if (settingsExistsInDb) {
                    batch.update(
                        sRef,
                        mapOf(
                            "nextInvoiceSeq" to (seq + 1L),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        sRef,
                        mapOf(
                            "userId" to uid,
                            "businessName" to currentSettings.businessName.trim().ifEmpty { "My Store" }.take(100),
                            "currencySymbol" to currentSettings.currencySymbol.trim().ifEmpty { "$" }.take(5),
                            "defaultTaxRate" to currentSettings.defaultTaxRate.coerceIn(0.0, 100.0),
                            "invoicePrefix" to prefix,
                            "nextInvoiceSeq" to (seq + 1L),
                            "upiId" to currentSettings.upiId.trim().take(100),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                batch.commit().await()
                Result.success(
                    SavedHeldBillRef(
                        billId = billRef.id,
                        invoiceNumber = invoiceNumber,
                        isUpdate = false
                    )
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isUpdate) OperationType.UPDATE else OperationType.CREATE,
                path
            )
            Result.failure(e)
        }
    }

    /**
     * Atomically finalizes a held DRAFT bill into PAID or PENDING (or Khata credit):
     * updates bill amounts/status, clears holdTag, deducts linked inventory stock, and posts Khata entry.
     */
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

        val path = "users/$userId/bills/$billId"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val billRef = billsCollection(uid).document(billId)

            val postToKhata = recordToKhata && creditAmount > 0.005
            val khataRef = if (postToKhata) {
                if (khataAccountSnapshot != null && khataAccountSnapshot.id.isNotBlank()) {
                    khataCollection(uid).document(khataAccountSnapshot.id)
                } else {
                    khataCollection(uid).document()
                }
            } else null

            val updates = mutableMapOf<String, Any>(
                "customerName" to cleanCustomer,
                "customerPhone" to cleanPhone,
                "status" to effectiveStatus.name,
                "holdTag" to "",
                "items" to items.map { it.toMap() },
                "subtotal" to subtotal,
                "discountPercent" to clampedDiscountPct,
                "discountAmount" to discountAmount,
                "taxPercent" to clampedTaxPct,
                "taxAmount" to taxAmount,
                "total" to total,
                "notes" to cleanNotes,
                "paymentMode" to paymentMode.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (effectiveStatus == BillStatus.PAID) {
                updates["paidAt"] = FieldValue.serverTimestamp()
            }
            if (postToKhata && khataRef != null) {
                updates["amountPaid"] = safePaidNow
                updates["creditAmount"] = creditAmount
                updates["khataCustomerId"] = khataRef.id
            }
            batch.update(billRef, updates)

            if (postToKhata && khataRef != null) {
                val normalizedKey = normalizeKhataKey(cleanCustomer, cleanPhone).ifEmpty { "customer" }
                val newBalance = roundMoney((khataAccountSnapshot?.currentBalance ?: 0.0) + creditAmount)
                val newTotalCredit = roundMoney((khataAccountSnapshot?.totalCreditGiven ?: 0.0) + creditAmount)

                if (khataAccountSnapshot != null && khataAccountSnapshot.id.isNotBlank()) {
                    batch.update(
                        khataRef,
                        mapOf(
                            "customerName" to cleanCustomer,
                            "customerPhone" to cleanPhone.ifEmpty { khataAccountSnapshot.customerPhone },
                            "normalizedKey" to normalizedKey,
                            "currentBalance" to newBalance,
                            "totalCreditGiven" to newTotalCredit,
                            "lastActivityAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                } else {
                    batch.set(
                        khataRef,
                        mapOf(
                            "userId" to uid,
                            "customerName" to cleanCustomer,
                            "customerPhone" to cleanPhone,
                            "normalizedKey" to normalizedKey,
                            "currentBalance" to newBalance,
                            "totalCreditGiven" to newTotalCredit,
                            "totalRepaid" to 0.0,
                            "notes" to "",
                            "lastActivityAt" to FieldValue.serverTimestamp(),
                            "createdAt" to FieldValue.serverTimestamp(),
                            "updatedAt" to FieldValue.serverTimestamp()
                        )
                    )
                }

                val entryNote = if (safePaidNow > 0.005) {
                    "Bill $invoiceNumber (paid $safePaidNow now)".take(200)
                } else {
                    "Bill $invoiceNumber (full credit)".take(200)
                }
                val entryRef = khataEntriesCollection(uid, khataRef.id).document()
                batch.set(
                    entryRef,
                    mapOf(
                        "userId" to uid,
                        "customerId" to khataRef.id,
                        "type" to KhataEntryType.CREDIT.name,
                        "amount" to creditAmount,
                        "balanceAfter" to newBalance,
                        "billId" to billId,
                        "invoiceNumber" to invoiceNumber,
                        "note" to entryNote,
                        "createdAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Deduct stock now that the held bill is finalized
            val inventoryById = inventorySnapshot.associateBy { it.id }
            val qtySoldByItem = mutableMapOf<String, Long>()
            items.forEach { line ->
                if (line.itemId.isNotBlank() && inventoryById.containsKey(line.itemId)) {
                    qtySoldByItem[line.itemId] = (qtySoldByItem[line.itemId] ?: 0L) + line.quantity
                }
            }
            qtySoldByItem.forEach { (itemId, soldQty) ->
                val existing = inventoryById[itemId] ?: return@forEach
                val updatedQty = max(0L, existing.quantity - soldQty)
                batch.update(
                    inventoryCollection(uid).document(itemId),
                    mapOf(
                        "quantity" to updatedQty,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(invoiceNumber)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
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
        val path = "users/$userId/bills/$billId"
        return try {
            val uid = requireUserId(userId)
            require(billId.isNotBlank()) { "Bill ID is required." }
            billsCollection(uid).document(billId).update(
                mapOf(
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteBill(userId: String, billId: String): Result<Unit> {
        val path = "users/$userId/bills/$billId"
        return try {
            val uid = requireUserId(userId)
            require(billId.isNotBlank()) { "Bill ID is required." }
            billsCollection(uid).document(billId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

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
        val path = "users/$userId/settings/profile"
        return try {
            val uid = requireUserId(userId)
            val ref = settingsDoc(uid)
            if (existsInDb) {
                ref.update(
                    mapOf(
                        "businessName" to cleanName,
                        "currencySymbol" to cleanCurrency,
                        "defaultTaxRate" to defaultTaxRate.coerceIn(0.0, 100.0),
                        "invoicePrefix" to cleanPrefix,
                        "nextInvoiceSeq" to max(1L, nextInvoiceSeq),
                        "upiId" to cleanUpi,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "businessName" to cleanName,
                        "currencySymbol" to cleanCurrency,
                        "defaultTaxRate" to defaultTaxRate.coerceIn(0.0, 100.0),
                        "invoicePrefix" to cleanPrefix,
                        "nextInvoiceSeq" to max(1L, nextInvoiceSeq),
                        "upiId" to cleanUpi,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (existsInDb) OperationType.UPDATE else OperationType.CREATE,
                path
            )
            Result.failure(e)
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
        val path = "users/$userId/settings/profile"
        return try {
            val uid = requireUserId(userId)
            val ref = settingsDoc(uid)
            if (existsInDb) {
                ref.update(
                    mapOf(
                        "receiptPhone" to cleanPhone,
                        "receiptAddress" to cleanAddress,
                        "receiptGstin" to cleanGstin,
                        "receiptHeaderNote" to cleanHeader,
                        "receiptFooterNote" to cleanFooter,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "businessName" to currentSettings.businessName.trim().ifEmpty { "My Store" }.take(100),
                        "currencySymbol" to currentSettings.currencySymbol.trim().ifEmpty { "$" }.take(5),
                        "defaultTaxRate" to currentSettings.defaultTaxRate.coerceIn(0.0, 100.0),
                        "invoicePrefix" to currentSettings.invoicePrefix.trim().ifEmpty { "INV" }.uppercase().take(12),
                        "nextInvoiceSeq" to max(1L, currentSettings.nextInvoiceSeq),
                        "upiId" to currentSettings.upiId.trim().take(100),
                        "receiptPhone" to cleanPhone,
                        "receiptAddress" to cleanAddress,
                        "receiptGstin" to cleanGstin,
                        "receiptHeaderNote" to cleanHeader,
                        "receiptFooterNote" to cleanFooter,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (existsInDb) OperationType.UPDATE else OperationType.CREATE,
                path
            )
            Result.failure(e)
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
        val path = if (isCreate) "users/$userId/khata" else "users/$userId/khata/$existingId"

        return try {
            val uid = requireUserId(userId)
            val normalizedKey = normalizeKhataKey(cleanName, cleanPhone).ifEmpty { "customer" }
            if (isCreate) {
                val batch = db.batch()
                val docRef = khataCollection(uid).document()
                batch.set(
                    docRef,
                    mapOf(
                        "userId" to uid,
                        "customerName" to cleanName,
                        "customerPhone" to cleanPhone,
                        "normalizedKey" to normalizedKey,
                        "currentBalance" to safeOpening,
                        "totalCreditGiven" to safeOpening,
                        "totalRepaid" to 0.0,
                        "notes" to cleanNotes,
                        "lastActivityAt" to FieldValue.serverTimestamp(),
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
                if (safeOpening > 0.005) {
                    val entryRef = khataEntriesCollection(uid, docRef.id).document()
                    batch.set(
                        entryRef,
                        mapOf(
                            "userId" to uid,
                            "customerId" to docRef.id,
                            "type" to KhataEntryType.CREDIT.name,
                            "amount" to safeOpening,
                            "balanceAfter" to safeOpening,
                            "billId" to "",
                            "invoiceNumber" to "",
                            "note" to "Opening Khata balance",
                            "createdAt" to FieldValue.serverTimestamp()
                        )
                    )
                }
                batch.commit().await()
            } else {
                khataCollection(uid).document(existingId).update(
                    mapOf(
                        "customerName" to cleanName,
                        "customerPhone" to cleanPhone,
                        "normalizedKey" to normalizedKey,
                        "notes" to cleanNotes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, if (isCreate) OperationType.CREATE else OperationType.UPDATE, path)
            Result.failure(e)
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
        if (cleanAmount > account.currentBalance + 0.01) {
            return Result.failure(IllegalArgumentException("Payment cannot exceed the current balance due."))
        }
        val cleanNote = note.trim().take(200)
        val path = "users/$userId/khata/${account.id}"

        return try {
            val uid = requireUserId(userId)
            val newBalance = roundMoney(max(0.0, account.currentBalance - cleanAmount))
            val newTotalRepaid = roundMoney(account.totalRepaid + cleanAmount)
            val entryType = if (isSettlement || newBalance <= 0.005) {
                KhataEntryType.SETTLEMENT
            } else {
                KhataEntryType.PAYMENT
            }

            val batch = db.batch()
            val custRef = khataCollection(uid).document(account.id)
            batch.update(
                custRef,
                mapOf(
                    "currentBalance" to newBalance,
                    "totalRepaid" to newTotalRepaid,
                    "lastActivityAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val entryRef = khataEntriesCollection(uid, account.id).document()
            batch.set(
                entryRef,
                mapOf(
                    "userId" to uid,
                    "customerId" to account.id,
                    "type" to entryType.name,
                    "amount" to cleanAmount,
                    "balanceAfter" to newBalance,
                    "billId" to "",
                    "invoiceNumber" to "",
                    "note" to cleanNote.ifEmpty { entryType.label },
                    "paymentMode" to paymentMode.name,
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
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
        val path = "users/$userId/khata/${account.id}"

        return try {
            val uid = requireUserId(userId)
            val newBalance = roundMoney(account.currentBalance + cleanAmount)
            val newTotalCredit = roundMoney(account.totalCreditGiven + cleanAmount)

            val batch = db.batch()
            val custRef = khataCollection(uid).document(account.id)
            batch.update(
                custRef,
                mapOf(
                    "currentBalance" to newBalance,
                    "totalCreditGiven" to newTotalCredit,
                    "lastActivityAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )
            val entryRef = khataEntriesCollection(uid, account.id).document()
            batch.set(
                entryRef,
                mapOf(
                    "userId" to uid,
                    "customerId" to account.id,
                    "type" to KhataEntryType.CREDIT.name,
                    "amount" to cleanAmount,
                    "balanceAfter" to newBalance,
                    "billId" to "",
                    "invoiceNumber" to "",
                    "note" to cleanNote.ifEmpty { "Manual store credit" },
                    "createdAt" to FieldValue.serverTimestamp()
                )
            )
            batch.commit().await()
            Result.success(newBalance)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteKhataAccount(userId: String, customerId: String): Result<Unit> {
        val path = "users/$userId/khata/$customerId"
        return try {
            val uid = requireUserId(userId)
            require(customerId.isNotBlank()) { "Customer ID is required." }
            val entriesSnap = khataEntriesCollection(uid, customerId).get().await()
            val batch = db.batch()
            entriesSnap.documents.take(400).forEach { doc -> batch.delete(doc.reference) }
            batch.delete(khataCollection(uid).document(customerId))
            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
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

        val path = "users/$userId/purchases"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val purchaseRef = purchasesCollection(uid).document()
            batch.set(
                purchaseRef,
                mapOf(
                    "userId" to uid,
                    "supplierName" to cleanSupplier,
                    "supplierPhone" to cleanPhone,
                    "invoiceNumber" to cleanInvoice,
                    "paymentStatus" to totals.paymentStatus.name,
                    "items" to normalizedItems.map { it.toMap() },
                    "subtotal" to totals.subtotal,
                    "taxPercent" to totals.taxPercent,
                    "taxAmount" to totals.taxAmount,
                    "total" to totals.total,
                    "amountPaid" to totals.amountPaid,
                    "balanceDue" to totals.balanceDue,
                    "notes" to cleanNotes,
                    "paymentMode" to paymentMode.name,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Atomically add stock and update unit cost price for linked inventory items
            val inventoryById = inventorySnapshot.associateBy { it.id }
            val qtyAddedByItem = mutableMapOf<String, Long>()
            val latestCostByItem = mutableMapOf<String, Double>()
            normalizedItems.forEach { line ->
                if (line.itemId.isNotBlank() && inventoryById.containsKey(line.itemId)) {
                    qtyAddedByItem[line.itemId] = (qtyAddedByItem[line.itemId] ?: 0L) + line.quantity
                    latestCostByItem[line.itemId] = line.unitCost
                }
            }
            qtyAddedByItem.forEach { (itemId, addedQty) ->
                val existing = inventoryById[itemId] ?: return@forEach
                val nextQty = (existing.quantity + addedQty).coerceAtMost(10_000_000L)
                val nextCost = roundMoney(latestCostByItem[itemId] ?: existing.costPrice)
                batch.update(
                    inventoryCollection(uid).document(itemId),
                    mapOf(
                        "quantity" to nextQty,
                        "costPrice" to nextCost,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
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
        if (cleanPayment > purchase.balanceDue + 0.01) {
            return Result.failure(IllegalArgumentException("Payment cannot exceed the remaining balance due."))
        }

        val path = "users/$userId/purchases/${purchase.id}"
        return try {
            val uid = requireUserId(userId)
            require(purchase.id.isNotBlank()) { "Purchase ID is required." }
            val nextPaid = roundMoney((purchase.amountPaid + cleanPayment).coerceAtMost(purchase.total))
            val nextDue = roundMoney(max(0.0, purchase.total - nextPaid))
            val nextStatus = if (nextDue <= 0.005) {
                PurchasePaymentStatus.PAID
            } else {
                PurchasePaymentStatus.PARTIAL
            }
            purchasesCollection(uid).document(purchase.id).update(
                mapOf(
                    "amountPaid" to nextPaid,
                    "balanceDue" to nextDue,
                    "paymentStatus" to nextStatus.name,
                    "paymentMode" to paymentMode.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(nextStatus)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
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
        val path = "users/$userId/purchases/$purchaseId"
        return try {
            val uid = requireUserId(userId)
            require(purchaseId.isNotBlank()) { "Purchase ID is required." }
            purchasesCollection(uid).document(purchaseId).update(
                mapOf(
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePurchase(userId: String, purchaseId: String): Result<Unit> {
        val path = "users/$userId/purchases/$purchaseId"
        return try {
            val uid = requireUserId(userId)
            require(purchaseId.isNotBlank()) { "Purchase ID is required." }
            purchasesCollection(uid).document(purchaseId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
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
        val totals = computePurchaseReturnTotals(
            items = normalizedItems,
            taxPercent = taxPercent
        )

        val path = "users/$userId/purchaseReturns"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val returnRef = purchaseReturnsCollection(uid).document()
            batch.set(
                returnRef,
                mapOf(
                    "userId" to uid,
                    "returnNumber" to cleanReturnNo,
                    "linkedPurchaseId" to cleanLinkedId,
                    "linkedInvoiceNumber" to cleanLinkedInv,
                    "supplierName" to cleanSupplier,
                    "supplierPhone" to cleanPhone,
                    "reason" to reason.name,
                    "settlementStatus" to settlementStatus.name,
                    "items" to normalizedItems.map { it.toMap() },
                    "subtotal" to totals.subtotal,
                    "taxPercent" to totals.taxPercent,
                    "taxAmount" to totals.taxAmount,
                    "total" to totals.total,
                    "notes" to cleanNotes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Atomically deduct returned stock from linked inventory items (costPrice preserved)
            val inventoryById = inventorySnapshot.associateBy { it.id }
            val deductions = computeStockDeductions(normalizedItems, inventoryById)
            deductions.forEach { (itemId, nextQty) ->
                batch.update(
                    inventoryCollection(uid).document(itemId),
                    mapOf(
                        "quantity" to nextQty,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            batch.commit().await()
            Result.success(deductions.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePurchaseReturnStatus(
        userId: String,
        returnId: String,
        newStatus: ReturnSettlementStatus,
        paymentMode: PaymentMode? = null
    ): Result<Unit> {
        val path = "users/$userId/purchaseReturns/$returnId"
        return try {
            val uid = requireUserId(userId)
            require(returnId.isNotBlank()) { "Return ID is required." }
            val updates = mutableMapOf<String, Any>(
                "settlementStatus" to newStatus.name,
                "updatedAt" to FieldValue.serverTimestamp()
            )
            if (paymentMode != null) {
                updates["paymentMode"] = paymentMode.name
            }
            purchaseReturnsCollection(uid).document(returnId).update(updates).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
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
        val path = "users/$userId/purchaseReturns/$returnId"
        return try {
            val uid = requireUserId(userId)
            require(returnId.isNotBlank()) { "Return ID is required." }
            purchaseReturnsCollection(uid).document(returnId).update(
                mapOf(
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePurchaseReturn(userId: String, returnId: String): Result<Unit> {
        val path = "users/$userId/purchaseReturns/$returnId"
        return try {
            val uid = requireUserId(userId)
            require(returnId.isNotBlank()) { "Return ID is required." }
            purchaseReturnsCollection(uid).document(returnId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeVoiceShortcuts(userId: String): Flow<List<VoiceShortcut>> =
        voiceShortcutsCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    VoiceShortcut::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedBy { it.label.lowercase() }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/voiceShortcuts", userId)
                throw error
            }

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
        val path = if (isUpdate) "users/$userId/voiceShortcuts/$existingId" else "users/$userId/voiceShortcuts"
        val op = if (isUpdate) OperationType.UPDATE else OperationType.CREATE

        return try {
            val uid = requireUserId(userId)
            val col = voiceShortcutsCollection(uid)
            if (isUpdate) {
                col.document(existingId).update(
                    mapOf(
                        "label" to cleanLabel,
                        "promptText" to cleanPrompt,
                        "defaultStatus" to defaultStatus.name,
                        "languageTag" to cleanLang,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                col.document().set(
                    mapOf(
                        "userId" to uid,
                        "label" to cleanLabel,
                        "promptText" to cleanPrompt,
                        "defaultStatus" to defaultStatus.name,
                        "languageTag" to cleanLang,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, op, path)
            Result.failure(e)
        }
    }

    suspend fun deleteVoiceShortcut(userId: String, shortcutId: String): Result<Unit> {
        val path = "users/$userId/voiceShortcuts/$shortcutId"
        return try {
            val uid = requireUserId(userId)
            require(shortcutId.isNotBlank()) { "Shortcut ID is required." }
            voiceShortcutsCollection(uid).document(shortcutId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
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
        val path = "users/$userId/purchaseOrders"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            drafts.forEach { draft ->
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
                val totals = computePurchaseReturnTotals(
                    items = normalizedItems,
                    taxPercent = draft.taxPercent
                )
                val ref = purchaseOrdersCollection(uid).document()
                batch.set(
                    ref,
                    mapOf(
                        "userId" to uid,
                        "poNumber" to cleanPoNo,
                        "supplierName" to cleanSupplier,
                        "supplierPhone" to cleanPhone,
                        "status" to PurchaseOrderStatus.DRAFT.name,
                        "items" to normalizedItems.map { it.toMap() },
                        "subtotal" to totals.subtotal,
                        "taxPercent" to totals.taxPercent,
                        "taxAmount" to totals.taxAmount,
                        "total" to totals.total,
                        "linkedPurchaseId" to "",
                        "notes" to cleanNotes,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }
            batch.commit().await()
            Result.success(drafts.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.CREATE, path)
            Result.failure(e)
        }
    }

    suspend fun updatePurchaseOrderStatus(
        userId: String,
        orderId: String,
        newStatus: PurchaseOrderStatus
    ): Result<Unit> {
        val path = "users/$userId/purchaseOrders/$orderId"
        return try {
            val uid = requireUserId(userId)
            require(orderId.isNotBlank()) { "Order ID is required." }
            purchaseOrdersCollection(uid).document(orderId).update(
                mapOf(
                    "status" to newStatus.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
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
        val path = "users/$userId/purchaseOrders/$orderId"
        return try {
            val uid = requireUserId(userId)
            require(orderId.isNotBlank()) { "Order ID is required." }
            purchaseOrdersCollection(uid).document(orderId).update(
                mapOf(
                    "notes" to cleanNotes,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deletePurchaseOrder(userId: String, orderId: String): Result<Unit> {
        val path = "users/$userId/purchaseOrders/$orderId"
        return try {
            val uid = requireUserId(userId)
            require(orderId.isNotBlank()) { "Order ID is required." }
            purchaseOrdersCollection(uid).document(orderId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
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
        if (order.orderStatus == PurchaseOrderStatus.RECEIVED) {
            return Result.failure(IllegalArgumentException("This Purchase Order has already been received."))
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

        val path = "users/$userId/purchaseOrders/${order.id}"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val purchaseRef = purchasesCollection(uid).document()
            batch.set(
                purchaseRef,
                mapOf(
                    "userId" to uid,
                    "supplierName" to order.supplierName.trim().take(100),
                    "supplierPhone" to order.supplierPhone.trim().take(30),
                    "invoiceNumber" to cleanInvoice,
                    "paymentStatus" to totals.paymentStatus.name,
                    "items" to normalizedItems.map { it.toMap() },
                    "subtotal" to totals.subtotal,
                    "taxPercent" to totals.taxPercent,
                    "taxAmount" to totals.taxAmount,
                    "total" to totals.total,
                    "amountPaid" to totals.amountPaid,
                    "balanceDue" to totals.balanceDue,
                    "notes" to cleanNotes,
                    "createdAt" to FieldValue.serverTimestamp(),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            // Atomically increment inventory stock and refresh cost prices
            val inventoryById = inventorySnapshot.associateBy { it.id }
            val qtyAddedByItem = mutableMapOf<String, Long>()
            val latestCostByItem = mutableMapOf<String, Double>()
            normalizedItems.forEach { line ->
                if (line.itemId.isNotBlank() && inventoryById.containsKey(line.itemId)) {
                    qtyAddedByItem[line.itemId] = (qtyAddedByItem[line.itemId] ?: 0L) + line.quantity
                    latestCostByItem[line.itemId] = line.unitCost
                }
            }
            qtyAddedByItem.forEach { (itemId, addedQty) ->
                val existing = inventoryById[itemId] ?: return@forEach
                val nextQty = (existing.quantity + addedQty).coerceAtMost(10_000_000L)
                val nextCost = roundMoney(latestCostByItem[itemId] ?: existing.costPrice)
                batch.update(
                    inventoryCollection(uid).document(itemId),
                    mapOf(
                        "quantity" to nextQty,
                        "costPrice" to nextCost,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                )
            }

            // Transition PO to terminal RECEIVED status linked to the new Purchase bill
            batch.update(
                purchaseOrdersCollection(uid).document(order.id),
                mapOf(
                    "status" to PurchaseOrderStatus.RECEIVED.name,
                    "linkedPurchaseId" to purchaseRef.id,
                    "notes" to cleanNotes.ifBlank { order.notes }.take(300),
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            )

            batch.commit().await()
            Result.success(qtyAddedByItem.size)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    // ---- Day Book / Manual Cash Entry Operations ----

    fun observeCashEntries(userId: String): Flow<List<CashEntry>> =
        cashEntriesCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    CashEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedByDescending { it.createdAt ?: Timestamp(0, 0) }
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/cashEntries", userId)
                throw error
            }

    /**
     * Fetches Khata ledger entries for accounts whose lastActivityAt falls on or after [minActivityMillis].
     * Avoids needing a Firestore collectionGroup index while still capturing every repayment on that day.
     */
    suspend fun fetchKhataEntriesForAccounts(
        userId: String,
        accounts: List<KhataAccount>,
        minActivityMillis: Long
    ): Result<List<KhataEntry>> {
        val eligible = accounts.filter { acc ->
            acc.id.isNotBlank() &&
                (acc.lastActivityAt?.toDate()?.time ?: Long.MAX_VALUE) >= minActivityMillis
        }
        if (eligible.isEmpty()) return Result.success(emptyList())

        val path = "users/$userId/khata/*/entries"
        return try {
            val uid = requireUserId(userId)
            val all = mutableListOf<KhataEntry>()
            for (account in eligible) {
                val snap = khataEntriesCollection(uid, account.id).get().await()
                all += snap.toObjects(
                    KhataEntry::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                )
            }
            Result.success(all)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.LIST, path)
            Result.failure(e)
        }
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
        val path = if (isUpdate) "users/$userId/cashEntries/$existingId" else "users/$userId/cashEntries"
        return try {
            val uid = requireUserId(userId)
            val ref = if (isUpdate) {
                cashEntriesCollection(uid).document(existingId!!)
            } else {
                cashEntriesCollection(uid).document()
            }
            if (isUpdate) {
                ref.update(
                    mapOf(
                        "direction" to direction.name,
                        "category" to category.name,
                        "title" to cleanTitle,
                        "amount" to cleanAmount,
                        "paymentMode" to paymentMode.name,
                        "entryDateKey" to entryDateKey,
                        "notes" to cleanNotes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "direction" to direction.name,
                        "category" to category.name,
                        "title" to cleanTitle,
                        "amount" to cleanAmount,
                        "paymentMode" to paymentMode.name,
                        "entryDateKey" to entryDateKey,
                        "notes" to cleanNotes,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isUpdate) OperationType.UPDATE else OperationType.CREATE,
                path
            )
            Result.failure(e)
        }
    }

    suspend fun deleteCashEntry(userId: String, entryId: String): Result<Unit> {
        val path = "users/$userId/cashEntries/$entryId"
        return try {
            val uid = requireUserId(userId)
            require(entryId.isNotBlank()) { "Entry ID is required." }
            cashEntriesCollection(uid).document(entryId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    fun observeItemDemands(userId: String): Flow<List<ItemDemandRequest>> =
        itemDemandsCollection(userId)
            .snapshots()
            .map { snapshot ->
                snapshot.toObjects(
                    ItemDemandRequest::class.java,
                    DocumentSnapshot.ServerTimestampBehavior.ESTIMATE
                ).sortedWith(
                    compareByDescending<ItemDemandRequest> { it.demandPriority == DemandPriority.HIGH }
                        .thenByDescending { (it.updatedAt ?: it.createdAt) ?: Timestamp(0, 0) }
                )
            }
            .catch { error ->
                logStreamError(error, OperationType.LIST, "users/$userId/itemDemands", userId)
                throw error
            }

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
        val path = if (isUpdate) "users/$userId/itemDemands/$existingId" else "users/$userId/itemDemands"
        return try {
            val uid = requireUserId(userId)
            val ref = if (isUpdate) {
                itemDemandsCollection(uid).document(existingId)
            } else {
                itemDemandsCollection(uid).document()
            }
            if (isUpdate) {
                ref.update(
                    mapOf(
                        "itemId" to cleanItemId,
                        "itemName" to cleanName,
                        "requestedQty" to cleanQty,
                        "customerName" to cleanCust,
                        "customerPhone" to cleanPhone,
                        "priority" to priority.name,
                        "status" to status.name,
                        "notes" to cleanNotes,
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            } else {
                ref.set(
                    mapOf(
                        "userId" to uid,
                        "itemId" to cleanItemId,
                        "itemName" to cleanName,
                        "requestedQty" to cleanQty,
                        "customerName" to cleanCust,
                        "customerPhone" to cleanPhone,
                        "priority" to priority.name,
                        "status" to status.name,
                        "notes" to cleanNotes,
                        "createdAt" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp()
                    )
                ).await()
            }
            Result.success(ref.id)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(
                e,
                if (isUpdate) OperationType.UPDATE else OperationType.CREATE,
                path
            )
            Result.failure(e)
        }
    }

    suspend fun updateItemDemandStatus(
        userId: String,
        demandId: String,
        status: DemandStatus
    ): Result<Unit> {
        val path = "users/$userId/itemDemands/$demandId"
        return try {
            val uid = requireUserId(userId)
            require(demandId.isNotBlank()) { "Demand ID is required." }
            itemDemandsCollection(uid).document(demandId).update(
                mapOf(
                    "status" to status.name,
                    "updatedAt" to FieldValue.serverTimestamp()
                )
            ).await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.UPDATE, path)
            Result.failure(e)
        }
    }

    suspend fun deleteItemDemand(userId: String, demandId: String): Result<Unit> {
        val path = "users/$userId/itemDemands/$demandId"
        return try {
            val uid = requireUserId(userId)
            require(demandId.isNotBlank()) { "Demand ID is required." }
            itemDemandsCollection(uid).document(demandId).delete().await()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, OperationType.DELETE, path)
            Result.failure(e)
        }
    }

    private fun roundMoney(value: Double): Double = roundMoneyAmount(value)
}

data class NewPurchaseOrderInput(
    val poNumber: String,
    val supplierName: String,
    val supplierPhone: String,
    val items: List<PurchaseLineItem>,
    val taxPercent: Double,
    val notes: String
)
