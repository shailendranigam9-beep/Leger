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
        inventorySnapshot: List<InventoryItem>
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

        val clampedDiscountPct = discountPercent.coerceIn(0.0, 100.0)
        val clampedTaxPct = taxPercent.coerceIn(0.0, 100.0)
        val subtotal = roundMoney(items.sumOf { it.quantity * it.unitPrice })
        val discountAmount = roundMoney(subtotal * (clampedDiscountPct / 100.0))
        val taxableAmount = max(0.0, subtotal - discountAmount)
        val taxAmount = roundMoney(taxableAmount * (clampedTaxPct / 100.0))
        val total = roundMoney(taxableAmount + taxAmount)

        val seq = max(1L, currentSettings.nextInvoiceSeq)
        val prefix = currentSettings.invoicePrefix.trim().ifEmpty { "INV" }.take(12)
        val invoiceNumber = "$prefix-$seq"

        val path = "users/$userId/bills"
        return try {
            val uid = requireUserId(userId)
            val batch = db.batch()
            val billRef = billsCollection(uid).document()
            val billPayload = mapOf(
                "userId" to uid,
                "invoiceNumber" to invoiceNumber,
                "customerName" to cleanCustomer,
                "customerPhone" to cleanPhone,
                "status" to status.name,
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
            batch.set(billRef, billPayload)

            // Deduct stock atomically when saving a live bill (PENDING or PAID)
            if (status != BillStatus.DRAFT) {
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
        newStatus: BillStatus
    ): Result<Unit> {
        val path = "users/$userId/bills/$billId"
        return try {
            val uid = requireUserId(userId)
            require(billId.isNotBlank()) { "Bill ID is required." }
            billsCollection(uid).document(billId).update(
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
        nextInvoiceSeq: Long
    ): Result<Unit> {
        val cleanName = businessName.trim()
        val cleanCurrency = currencySymbol.trim()
        val cleanPrefix = invoicePrefix.trim().uppercase()
        if (cleanName.isEmpty() || cleanName.length > 100) {
            return Result.failure(IllegalArgumentException("Business name must be 1–100 characters."))
        }
        if (cleanCurrency.isEmpty() || cleanCurrency.length > 5) {
            return Result.failure(IllegalArgumentException("Currency symbol must be 1–5 characters."))
        }
        if (cleanPrefix.isEmpty() || cleanPrefix.length > 12) {
            return Result.failure(IllegalArgumentException("Invoice prefix must be 1–12 characters."))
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

    private fun roundMoney(value: Double): Double =
        (value * 100.0).roundToLong() / 100.0
}
