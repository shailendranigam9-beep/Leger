package com.example.ui

import android.util.Log
import androidx.compose.material3.SnackbarDuration
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Bill
import com.example.data.BillLineItem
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
import com.example.data.LedgerRepository
import com.example.data.NewPurchaseOrderInput
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchaseLineItem
import com.example.data.PurchaseOrder
import com.example.data.PurchaseOrderStatus
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.data.UiState
import com.example.data.VoiceShortcut
import com.example.ui.screens.dateKeyToStartMillis
import com.example.util.SafeExpressionEvaluator
import com.example.util.formatNumber
import com.example.util.formatPlainDecimal
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class AppDestination {
    OVERVIEW,
    INVENTORY,
    BILLING,
    CALCULATOR
}

enum class BillingTabTarget {
    INVOICES,
    HELD,
    KHATA
}

enum class InventoryTabTarget {
    STOCK,
    LOW_STOCK,
    PURCHASES,
    RETURNS,
    ORDERS,
    DEMAND
}

data class CalcHistoryEntry(
    val id: Long,
    val expression: String,
    val result: String,
    val numericResult: Double
)

data class CalculatorState(
    val expression: String = "",
    val previewResult: String = "",
    val lastEvaluatedValue: Double? = null,
    val justEvaluated: Boolean = false,
    val history: List<CalcHistoryEntry> = emptyList()
)

data class PendingBillDraft(
    val customItemName: String = "Calculated Item",
    val customUnitPrice: Double = 0.0,
    val customerName: String = "",
    val customerPhone: String = "",
    val discountPercent: Double = 0.0,
    val notes: String = "",
    val items: List<BillLineItem> = emptyList(),
    val recordToKhata: Boolean = false
)

data class SnackbarEvent(
    val message: String,
    val actionLabel: String? = null,
    val duration: SnackbarDuration = SnackbarDuration.Short,
    val onAction: (() -> Unit)? = null
)

class LedgerViewModel(
    private val repository: LedgerRepository,
    val currentUserId: String
) : ViewModel() {

    private var settingsExistsInDb = false

    val inventoryState: StateFlow<UiState<List<InventoryItem>>> = repository.observeInventory(currentUserId)
        .map<List<InventoryItem>, UiState<List<InventoryItem>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Inventory stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load inventory."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val billsState: StateFlow<UiState<List<Bill>>> = repository.observeBills(currentUserId)
        .map<List<Bill>, UiState<List<Bill>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Bills stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load bills."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val khataAccountsState: StateFlow<UiState<List<KhataAccount>>> = repository.observeKhataAccounts(currentUserId)
        .map<List<KhataAccount>, UiState<List<KhataAccount>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Khata stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load Khata accounts."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    fun observeKhataEntries(customerId: String): Flow<List<KhataEntry>> =
        repository.observeKhataEntries(currentUserId, customerId)

    val purchasesState: StateFlow<UiState<List<Purchase>>> = repository.observePurchases(currentUserId)
        .map<List<Purchase>, UiState<List<Purchase>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Purchases stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load purchases."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val voiceShortcutsState: StateFlow<UiState<List<VoiceShortcut>>> =
        repository.observeVoiceShortcuts(currentUserId)
            .map<List<VoiceShortcut>, UiState<List<VoiceShortcut>>> { UiState.Success(it) }
            .catch { error ->
                val fsError = unwrapFirestoreError(error)
                if (fsError == null && error is CancellationException) throw error
                val root = fsError ?: error
                Log.w(TAG, "Voice shortcuts stream error", root)
                emit(UiState.Error(root.message ?: "Unable to load voice shortcuts."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
                initialValue = UiState.Loading
            )

    val purchaseReturnsState: StateFlow<UiState<List<PurchaseReturn>>> = repository.observePurchaseReturns(currentUserId)
        .map<List<PurchaseReturn>, UiState<List<PurchaseReturn>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Purchase returns stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load debit notes."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val purchaseOrdersState: StateFlow<UiState<List<PurchaseOrder>>> = repository.observePurchaseOrders(currentUserId)
        .map<List<PurchaseOrder>, UiState<List<PurchaseOrder>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Purchase orders stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load purchase orders."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val cashEntriesState: StateFlow<UiState<List<CashEntry>>> = repository.observeCashEntries(currentUserId)
        .map<List<CashEntry>, UiState<List<CashEntry>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Cash entries stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load cash entries."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    val itemDemandsState: StateFlow<UiState<List<ItemDemandRequest>>> = repository.observeItemDemands(currentUserId)
        .map<List<ItemDemandRequest>, UiState<List<ItemDemandRequest>>> { UiState.Success(it) }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            val root = fsError ?: error
            Log.w(TAG, "Item demands stream error", root)
            emit(UiState.Error(root.message ?: "Unable to load item demand requests."))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = UiState.Loading
        )

    private val _dayBookKhataEntries = MutableStateFlow<List<KhataEntry>>(emptyList())
    val dayBookKhataEntries: StateFlow<List<KhataEntry>> = _dayBookKhataEntries.asStateFlow()

    private val _isDayBookKhataLoading = MutableStateFlow(false)
    val isDayBookKhataLoading: StateFlow<Boolean> = _isDayBookKhataLoading.asStateFlow()

    fun refreshDayBookKhataEntries(dateKey: String) {
        val accounts = (khataAccountsState.value as? UiState.Success)?.data ?: return
        val startMillis = dateKeyToStartMillis(dateKey)
        if (startMillis <= 0L) return
        viewModelScope.launch {
            _isDayBookKhataLoading.value = true
            val result = repository.fetchKhataEntriesForAccounts(
                userId = currentUserId,
                accounts = accounts,
                minActivityMillis = startMillis
            )
            _isDayBookKhataLoading.value = false
            result.onSuccess { entries ->
                _dayBookKhataEntries.value = entries
            }.onFailure { err ->
                Log.w(TAG, "Failed to load Day Book Khata entries", err)
            }
        }
    }

    fun saveCashEntry(
        existingId: String?,
        direction: CashDirection,
        category: CashCategory,
        title: String,
        amount: Double,
        paymentMode: PaymentMode,
        entryDateKey: String,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveCashEntry(
                userId = currentUserId,
                existingId = existingId,
                direction = direction,
                category = category,
                title = title,
                amount = amount,
                paymentMode = paymentMode,
                entryDateKey = entryDateKey,
                notes = notes
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage(
                    if (existingId.isNullOrBlank()) "Added ${direction.label} entry"
                    else "Updated cash entry"
                )
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save cash entry.")
            }
        }
    }

    fun deleteCashEntry(entryId: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteCashEntry(currentUserId, entryId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Cash entry deleted")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete cash entry.")
            }
        }
    }

    val settingsState: StateFlow<BusinessSettings> = repository.observeSettings(currentUserId)
        .map { settings ->
            settingsExistsInDb = settings.createdAt != null || settings.id.isNotBlank()
            settings
        }
        .catch { error ->
            val fsError = unwrapFirestoreError(error)
            if (fsError == null && error is CancellationException) throw error
            Log.w(TAG, "Settings stream error", fsError ?: error)
            emit(BusinessSettings(userId = currentUserId))
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS),
            initialValue = BusinessSettings(userId = currentUserId)
        )

    private val _selectedDestination = MutableStateFlow(AppDestination.OVERVIEW)
    val selectedDestination: StateFlow<AppDestination> = _selectedDestination.asStateFlow()

    private val _showNewBillSheet = MutableStateFlow(false)
    val showNewBillSheet: StateFlow<Boolean> = _showNewBillSheet.asStateFlow()

    private val _showNewItemSheet = MutableStateFlow(false)
    val showNewItemSheet: StateFlow<Boolean> = _showNewItemSheet.asStateFlow()

    private val _prefilledBillDraft = MutableStateFlow<PendingBillDraft?>(null)
    val prefilledBillDraft: StateFlow<PendingBillDraft?> = _prefilledBillDraft.asStateFlow()

    private val _prefilledItemPrice = MutableStateFlow<Double?>(null)
    val prefilledItemPrice: StateFlow<Double?> = _prefilledItemPrice.asStateFlow()

    private val _prefilledItemSku = MutableStateFlow<String?>(null)
    val prefilledItemSku: StateFlow<String?> = _prefilledItemSku.asStateFlow()

    private val _itemToEditFromOutside = MutableStateFlow<InventoryItem?>(null)
    val itemToEditFromOutside: StateFlow<InventoryItem?> = _itemToEditFromOutside.asStateFlow()

    private val _openAutoPoTrigger = MutableStateFlow(false)
    val openAutoPoTrigger: StateFlow<Boolean> = _openAutoPoTrigger.asStateFlow()

    private val _billingTabTarget = MutableStateFlow<BillingTabTarget?>(null)
    val billingTabTarget: StateFlow<BillingTabTarget?> = _billingTabTarget.asStateFlow()

    private val _inventoryTabTarget = MutableStateFlow<InventoryTabTarget?>(null)
    val inventoryTabTarget: StateFlow<InventoryTabTarget?> = _inventoryTabTarget.asStateFlow()

    private val _heldBillToResume = MutableStateFlow<Bill?>(null)
    val heldBillToResume: StateFlow<Bill?> = _heldBillToResume.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _restockingItemIds = MutableStateFlow<Set<String>>(emptySet())
    val restockingItemIds: StateFlow<Set<String>> = _restockingItemIds.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<SnackbarEvent>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<SnackbarEvent> = _snackbarEvents.asSharedFlow()

    private fun emitMessage(message: String) {
        _snackbarEvents.tryEmit(SnackbarEvent(message = message))
    }

    fun notifyMessage(message: String) {
        emitMessage(message)
    }

    // Calculator State
    private val _calcState = MutableStateFlow(CalculatorState())
    val calcState: StateFlow<CalculatorState> = _calcState.asStateFlow()
    private var historyCounter = 0L

    fun navigateTo(destination: AppDestination) {
        _selectedDestination.value = destination
    }

    fun openNewBillComposer(prefill: PendingBillDraft? = null) {
        _prefilledBillDraft.value = prefill
        _selectedDestination.value = AppDestination.BILLING
        _showNewBillSheet.value = true
    }

    fun consumeNewBillSheet() {
        _showNewBillSheet.value = false
    }

    fun consumePrefilledBillDraft() {
        _prefilledBillDraft.value = null
    }

    fun openNewItemEditor(prefillPrice: Double? = null, prefillSku: String? = null) {
        _prefilledItemPrice.value = prefillPrice
        _prefilledItemSku.value = prefillSku
        _itemToEditFromOutside.value = null
        _selectedDestination.value = AppDestination.INVENTORY
        _showNewItemSheet.value = true
    }

    fun openEditItemEditor(item: InventoryItem) {
        _prefilledItemPrice.value = null
        _prefilledItemSku.value = null
        _itemToEditFromOutside.value = item
        _selectedDestination.value = AppDestination.INVENTORY
        _showNewItemSheet.value = true
    }

    fun consumeNewItemSheet() {
        _showNewItemSheet.value = false
    }

    fun consumePrefilledItemPrice() {
        _prefilledItemPrice.value = null
    }

    fun consumePrefilledItemSku() {
        _prefilledItemSku.value = null
    }

    fun consumeItemToEditFromOutside() {
        _itemToEditFromOutside.value = null
    }

    fun openAutoPoGenerator() {
        _selectedDestination.value = AppDestination.INVENTORY
        _openAutoPoTrigger.value = true
    }

    fun consumeAutoPoTrigger() {
        _openAutoPoTrigger.value = false
    }

    fun requestBillingTab(target: BillingTabTarget) {
        _selectedDestination.value = AppDestination.BILLING
        _billingTabTarget.value = target
    }

    fun consumeBillingTab() {
        _billingTabTarget.value = null
    }

    fun requestInventoryTab(target: InventoryTabTarget) {
        _selectedDestination.value = AppDestination.INVENTORY
        _inventoryTabTarget.value = target
    }

    fun consumeInventoryTab() {
        _inventoryTabTarget.value = null
    }

    fun requestResumeHeldBill(bill: Bill) {
        _selectedDestination.value = AppDestination.BILLING
        _heldBillToResume.value = bill
    }

    fun consumeResumeHeldBill() {
        _heldBillToResume.value = null
    }

    // ---- Inventory Actions ----

    fun saveInventoryItem(
        existingId: String?,
        name: String,
        sku: String,
        category: String,
        unitPrice: Double,
        costPrice: Double,
        quantity: Long,
        lowStockThreshold: Long,
        unit: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveInventoryItem(
                userId = currentUserId,
                existingId = existingId,
                name = name,
                sku = sku,
                category = category,
                unitPrice = unitPrice,
                costPrice = costPrice,
                quantity = quantity,
                lowStockThreshold = lowStockThreshold,
                unit = unit
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage(if (existingId.isNullOrBlank()) "Item added to inventory" else "Item updated")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save item.")
            }
        }
    }

    fun adjustStock(item: InventoryItem, delta: Long) {
        val nextQty = (item.quantity + delta).coerceAtLeast(0L)
        if (nextQty == item.quantity) return
        viewModelScope.launch {
            val result = repository.adjustStockQuantity(currentUserId, item.id, nextQty)
            result.onFailure { err ->
                emitMessage(err.message ?: "Could not update stock.")
            }
        }
    }

    fun quickRestockItem(item: InventoryItem, addQuantity: Long) {
        if (addQuantity <= 0L || item.id.isBlank()) return
        if (item.id in _restockingItemIds.value) return

        val previousQty = item.quantity
        val nextQty = (previousQty + addQuantity).coerceAtMost(MAX_STOCK_QUANTITY)
        if (nextQty == previousQty) return

        viewModelScope.launch {
            _restockingItemIds.update { it + item.id }
            val result = repository.adjustStockQuantity(currentUserId, item.id, nextQty)
            _restockingItemIds.update { it - item.id }

            result.onSuccess {
                _snackbarEvents.tryEmit(
                    SnackbarEvent(
                        message = "Restocked ${item.name} (+$addQuantity ${item.unit} → $nextQty)",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Long,
                        onAction = {
                            restoreStockQuantity(
                                itemId = item.id,
                                itemName = item.name,
                                unit = item.unit,
                                previousQuantity = previousQty
                            )
                        }
                    )
                )
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not restock ${item.name}.")
            }
        }
    }

    fun restoreStockQuantity(
        itemId: String,
        itemName: String,
        unit: String,
        previousQuantity: Long
    ) {
        if (itemId.isBlank()) return
        viewModelScope.launch {
            _restockingItemIds.update { it + itemId }
            val result = repository.adjustStockQuantity(currentUserId, itemId, previousQuantity.coerceAtLeast(0L))
            _restockingItemIds.update { it - itemId }

            result.onSuccess {
                emitMessage("Restock undone ($itemName back to $previousQuantity $unit)")
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not undo restock.")
            }
        }
    }

    fun deleteInventoryItem(itemId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteInventoryItem(currentUserId, itemId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Item removed")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete item.")
            }
        }
    }

    // ---- Billing Actions ----

    fun createBill(
        customerName: String,
        customerPhone: String,
        status: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        recordToKhata: Boolean = false,
        amountPaidNow: Double = 0.0,
        khataAccountSnapshot: KhataAccount? = null,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: () -> Unit
    ) {
        val inventorySnapshot = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        val settings = settingsState.value
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createBill(
                userId = currentUserId,
                currentSettings = settings,
                settingsExistsInDb = settingsExistsInDb,
                customerName = customerName,
                customerPhone = customerPhone,
                status = status,
                items = items,
                discountPercent = discountPercent,
                taxPercent = taxPercent,
                notes = notes,
                inventorySnapshot = inventorySnapshot,
                recordToKhata = recordToKhata,
                amountPaidNow = amountPaidNow,
                khataAccountSnapshot = khataAccountSnapshot,
                paymentMode = paymentMode
            )
            _isBusy.value = false
            result.onSuccess { invoiceNum ->
                val message = if (recordToKhata) {
                    "Saved $invoiceNum to ${customerName.trim().ifEmpty { "customer" }}'s Khata"
                } else {
                    "Created $invoiceNum (${status.label})"
                }
                emitMessage(message)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not create bill.")
            }
        }
    }

    fun holdBill(
        existingBillId: String?,
        existingInvoiceNumber: String?,
        holdTag: String,
        customerName: String,
        customerPhone: String,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        onSuccess: (billId: String, invoiceNumber: String) -> Unit
    ) {
        val settings = settingsState.value
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveOrUpdateHeldBill(
                userId = currentUserId,
                currentSettings = settings,
                settingsExistsInDb = settingsExistsInDb,
                existingBillId = existingBillId,
                existingInvoiceNumber = existingInvoiceNumber,
                holdTag = holdTag,
                customerName = customerName,
                customerPhone = customerPhone,
                items = items,
                discountPercent = discountPercent,
                taxPercent = taxPercent,
                notes = notes
            )
            _isBusy.value = false
            result.onSuccess { ref ->
                val label = holdTag.trim().ifEmpty {
                    customerName.trim().ifEmpty { ref.invoiceNumber }
                }
                emitMessage(if (ref.isUpdate) "Updated held bill ($label)" else "Bill held as $label")
                onSuccess(ref.billId, ref.invoiceNumber)
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not hold bill.")
            }
        }
    }

    fun finalizeHeldBill(
        billId: String,
        invoiceNumber: String,
        customerName: String,
        customerPhone: String,
        targetStatus: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        recordToKhata: Boolean = false,
        amountPaidNow: Double = 0.0,
        khataAccountSnapshot: KhataAccount? = null,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: (String) -> Unit
    ) {
        val inventorySnapshot = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.finalizeHeldBill(
                userId = currentUserId,
                billId = billId,
                invoiceNumber = invoiceNumber,
                customerName = customerName,
                customerPhone = customerPhone,
                targetStatus = targetStatus,
                items = items,
                discountPercent = discountPercent,
                taxPercent = taxPercent,
                notes = notes,
                inventorySnapshot = inventorySnapshot,
                recordToKhata = recordToKhata,
                amountPaidNow = amountPaidNow,
                khataAccountSnapshot = khataAccountSnapshot,
                paymentMode = paymentMode
            )
            _isBusy.value = false
            result.onSuccess { invNum ->
                val message = if (recordToKhata) {
                    "Finalized $invNum to ${customerName.trim().ifEmpty { "customer" }}'s Khata"
                } else {
                    "Finalized $invNum (${targetStatus.label}) & updated stock"
                }
                emitMessage(message)
                onSuccess(invNum)
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not finalize held bill.")
            }
        }
    }

    fun markBillPaid(
        billId: String,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateBillStatus(currentUserId, billId, BillStatus.PAID, paymentMode)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Invoice marked as Paid (${paymentMode.label})")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not update invoice status.")
            }
        }
    }

    fun updateBillNotes(billId: String, notes: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateBillNotes(currentUserId, billId, notes)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Invoice notes saved")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save notes.")
            }
        }
    }

    fun deleteBill(billId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteBill(currentUserId, billId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Invoice deleted")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete invoice.")
            }
        }
    }

    // ---- Khata / Store Credit Actions ----

    fun saveKhataCustomer(
        existingId: String?,
        customerName: String,
        customerPhone: String,
        notes: String,
        openingCredit: Double = 0.0,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveKhataCustomer(
                userId = currentUserId,
                existingId = existingId,
                customerName = customerName,
                customerPhone = customerPhone,
                notes = notes,
                openingCredit = openingCredit
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage(if (existingId.isNullOrBlank()) "Khata customer added" else "Customer updated")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save customer.")
            }
        }
    }

    fun recordKhataPayment(
        account: KhataAccount,
        amount: Double,
        isSettlement: Boolean,
        note: String,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.recordKhataPayment(
                userId = currentUserId,
                account = account,
                amount = amount,
                isSettlement = isSettlement,
                note = note,
                paymentMode = paymentMode
            )
            _isBusy.value = false
            result.onSuccess { remaining ->
                val message = if (remaining <= 0.005) {
                    "${account.customerName}'s Khata settled"
                } else {
                    "Payment recorded for ${account.customerName}"
                }
                emitMessage(message)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not record payment.")
            }
        }
    }

    fun recordStandaloneKhataCredit(
        account: KhataAccount,
        amount: Double,
        note: String,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.recordStandaloneKhataCredit(
                userId = currentUserId,
                account = account,
                amount = amount,
                note = note
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Credit added to ${account.customerName}'s Khata")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not add credit.")
            }
        }
    }

    fun deleteKhataAccount(customerId: String, customerName: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteKhataAccount(currentUserId, customerId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Removed $customerName's Khata account")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete Khata account.")
            }
        }
    }

    // ---- Purchase / Supplier Restock Actions ----

    fun createPurchase(
        supplierName: String,
        supplierPhone: String,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        items: List<PurchaseLineItem>,
        taxPercent: Double,
        notes: String,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: () -> Unit
    ) {
        val inventorySnapshot = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createPurchase(
                userId = currentUserId,
                supplierName = supplierName,
                supplierPhone = supplierPhone,
                invoiceNumber = invoiceNumber,
                paymentStatus = paymentStatus,
                amountPaidNow = amountPaidNow,
                items = items,
                taxPercent = taxPercent,
                notes = notes,
                inventorySnapshot = inventorySnapshot,
                paymentMode = paymentMode
            )
            _isBusy.value = false
            result.onSuccess {
                val linkedCount = items.count { line ->
                    line.itemId.isNotBlank() && inventorySnapshot.any { it.id == line.itemId }
                }
                val msg = if (linkedCount > 0) {
                    "Purchase saved — stock & cost prices updated"
                } else {
                    "Purchase saved"
                }
                emitMessage(msg)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save purchase.")
            }
        }
    }

    fun recordPurchasePayment(
        purchase: Purchase,
        amount: Double,
        paymentMode: PaymentMode = PaymentMode.CASH,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.recordPurchasePayment(
                userId = currentUserId,
                purchase = purchase,
                additionalPayment = amount,
                paymentMode = paymentMode
            )
            _isBusy.value = false
            result.onSuccess { status ->
                val msg = if (status == PurchasePaymentStatus.PAID) {
                    "${purchase.supplierName} purchase marked Paid"
                } else {
                    "Payment recorded for ${purchase.supplierName}"
                }
                emitMessage(msg)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not record payment.")
            }
        }
    }

    fun updatePurchaseNotes(purchaseId: String, notes: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePurchaseNotes(currentUserId, purchaseId, notes)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Purchase notes saved")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save notes.")
            }
        }
    }

    fun deletePurchase(purchaseId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deletePurchase(currentUserId, purchaseId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Purchase deleted")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete purchase.")
            }
        }
    }

    // ---- Purchase Return / Debit Note Actions ----

    fun createPurchaseReturn(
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
        onSuccess: () -> Unit
    ) {
        val inventorySnapshot = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createPurchaseReturn(
                userId = currentUserId,
                returnNumber = returnNumber,
                linkedPurchaseId = linkedPurchaseId,
                linkedInvoiceNumber = linkedInvoiceNumber,
                supplierName = supplierName,
                supplierPhone = supplierPhone,
                reason = reason,
                settlementStatus = settlementStatus,
                items = items,
                taxPercent = taxPercent,
                notes = notes,
                inventorySnapshot = inventorySnapshot
            )
            _isBusy.value = false
            result.onSuccess { deductedCount ->
                val msg = if (deductedCount > 0) {
                    "Debit Note saved — stock deducted"
                } else {
                    "Debit Note saved"
                }
                emitMessage(msg)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save Debit Note.")
            }
        }
    }

    fun updatePurchaseReturnStatus(
        returnId: String,
        newStatus: ReturnSettlementStatus,
        paymentMode: PaymentMode? = null,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePurchaseReturnStatus(currentUserId, returnId, newStatus, paymentMode)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Marked ${newStatus.label}")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not update status.")
            }
        }
    }

    fun updatePurchaseReturnNotes(
        returnId: String,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePurchaseReturnNotes(currentUserId, returnId, notes)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Debit Note notes saved")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save notes.")
            }
        }
    }

    fun deletePurchaseReturn(returnId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deletePurchaseReturn(currentUserId, returnId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Debit Note deleted")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete Debit Note.")
            }
        }
    }

    // ---- Purchase Order Actions ----

    fun createPurchaseOrders(
        drafts: List<NewPurchaseOrderInput>,
        onSuccess: () -> Unit
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.createPurchaseOrdersBatch(currentUserId, drafts)
            _isBusy.value = false
            result.onSuccess { count ->
                emitMessage(if (count == 1) "1 draft PO created" else "$count draft POs created")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not create purchase orders.")
            }
        }
    }

    fun updatePurchaseOrderStatus(
        orderId: String,
        newStatus: PurchaseOrderStatus,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePurchaseOrderStatus(currentUserId, orderId, newStatus)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("PO marked ${newStatus.label}")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not update PO status.")
            }
        }
    }

    fun updatePurchaseOrderNotes(
        orderId: String,
        notes: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updatePurchaseOrderNotes(currentUserId, orderId, notes)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("PO notes saved")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save PO notes.")
            }
        }
    }

    fun deletePurchaseOrder(orderId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deletePurchaseOrder(currentUserId, orderId)
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Purchase order deleted")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not delete purchase order.")
            }
        }
    }

    fun convertPurchaseOrderToPurchase(
        order: PurchaseOrder,
        invoiceNumber: String,
        paymentStatus: PurchasePaymentStatus,
        amountPaidNow: Double,
        taxPercent: Double,
        notes: String,
        onSuccess: () -> Unit
    ) {
        val inventorySnapshot = (inventoryState.value as? UiState.Success)?.data ?: emptyList()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.convertPurchaseOrderToPurchase(
                userId = currentUserId,
                order = order,
                invoiceNumber = invoiceNumber,
                paymentStatus = paymentStatus,
                amountPaidNow = amountPaidNow,
                taxPercent = taxPercent,
                notes = notes,
                inventorySnapshot = inventorySnapshot
            )
            _isBusy.value = false
            result.onSuccess { updatedItems ->
                val ref = order.poNumber.ifBlank { "PO" }
                val msg = if (updatedItems > 0) {
                    "$ref received — Purchase bill saved & stock updated"
                } else {
                    "$ref received — Purchase bill saved"
                }
                emitMessage(msg)
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not convert PO to purchase bill.")
            }
        }
    }

    // ---- Settings Actions ----

    fun saveSettings(
        businessName: String,
        currencySymbol: String,
        defaultTaxRate: Double,
        invoicePrefix: String,
        upiId: String = "",
        onSuccess: () -> Unit
    ) {
        val current = settingsState.value
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveSettings(
                userId = currentUserId,
                existsInDb = settingsExistsInDb,
                businessName = businessName,
                currencySymbol = currencySymbol,
                defaultTaxRate = defaultTaxRate,
                invoicePrefix = invoicePrefix,
                nextInvoiceSeq = current.nextInvoiceSeq,
                upiId = upiId
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Business settings saved")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save settings.")
            }
        }
    }

    fun saveReceiptTemplateSettings(
        receiptPhone: String,
        receiptAddress: String,
        receiptGstin: String,
        receiptHeaderNote: String,
        receiptFooterNote: String,
        onSuccess: () -> Unit = {}
    ) {
        val current = settingsState.value
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveReceiptTemplateSettings(
                userId = currentUserId,
                existsInDb = settingsExistsInDb,
                currentSettings = current,
                receiptPhone = receiptPhone,
                receiptAddress = receiptAddress,
                receiptGstin = receiptGstin,
                receiptHeaderNote = receiptHeaderNote,
                receiptFooterNote = receiptFooterNote
            )
            _isBusy.value = false
            result.onSuccess {
                emitMessage("Receipt settings saved & synced")
                onSuccess()
            }.onFailure { err ->
                emitMessage(err.message ?: "Could not save receipt settings.")
            }
        }
    }

    // ---- Calculator Actions ----

    fun onCalcKey(key: String) {
        _calcState.update { state ->
            when (key) {
                "C" -> CalculatorState(history = state.history)
                "⌫" -> {
                    if (state.expression.isEmpty()) state
                    else {
                        val updated = state.expression.dropLast(1)
                        val eval = SafeExpressionEvaluator.evaluate(updated)
                        state.copy(
                            expression = updated,
                            previewResult = eval?.let(::formatNumber) ?: "",
                            lastEvaluatedValue = eval,
                            justEvaluated = false
                        )
                    }
                }
                "=" -> {
                    val eval = SafeExpressionEvaluator.evaluate(state.expression) ?: return@update state
                    val formatted = formatNumber(eval)
                    val entry = CalcHistoryEntry(
                        id = ++historyCounter,
                        expression = state.expression,
                        result = formatted,
                        numericResult = eval
                    )
                    state.copy(
                        expression = formatPlainDecimal(eval),
                        previewResult = "",
                        lastEvaluatedValue = eval,
                        justEvaluated = true,
                        history = (listOf(entry) + state.history).take(12)
                    )
                }
                "±" -> {
                    val eval = SafeExpressionEvaluator.evaluate(state.expression)
                    if (eval == null) {
                        val toggled = if (state.expression.startsWith("-")) state.expression.drop(1) else "-${state.expression}"
                        state.copy(expression = toggled, justEvaluated = false)
                    } else {
                        val negated = -eval
                        state.copy(
                            expression = formatPlainDecimal(negated),
                            previewResult = "",
                            lastEvaluatedValue = negated,
                            justEvaluated = true
                        )
                    }
                }
                "+", "−", "×", "÷" -> {
                    val base = state.expression.ifEmpty { "0" }
                    val cleaned = if (base.last() in listOf('+', '−', '×', '÷', '-', '*', '/')) {
                        base.dropLast(1)
                    } else base
                    val updated = cleaned + key
                    val eval = SafeExpressionEvaluator.evaluate(updated)
                    state.copy(
                        expression = updated,
                        previewResult = eval?.let(::formatNumber) ?: "",
                        justEvaluated = false
                    )
                }
                "%" -> {
                    val updated = if (state.expression.isEmpty() || state.expression.last() in listOf('+', '−', '×', '÷')) {
                        state.expression
                    } else {
                        state.expression + "%"
                    }
                    val eval = SafeExpressionEvaluator.evaluate(updated)
                    state.copy(
                        expression = updated,
                        previewResult = eval?.let(::formatNumber) ?: "",
                        lastEvaluatedValue = eval,
                        justEvaluated = false
                    )
                }
                "." -> {
                    val base = if (state.justEvaluated) "0" else state.expression
                    val currentToken = base.takeLastWhile { it.isDigit() || it == '.' }
                    if (currentToken.contains('.')) {
                        state
                    } else {
                        val addition = if (currentToken.isEmpty()) "0." else "."
                        val updated = base + addition
                        val eval = SafeExpressionEvaluator.evaluate(updated)
                        state.copy(
                            expression = updated,
                            previewResult = eval?.let(::formatNumber) ?: "",
                            justEvaluated = false
                        )
                    }
                }
                else -> {
                    // Digits or "00"
                    val base = if (state.justEvaluated) "" else state.expression
                    if (base.length >= 28) return@update state
                    val updated = if (base == "0" && key != ".") key else base + key
                    val eval = SafeExpressionEvaluator.evaluate(updated)
                    state.copy(
                        expression = updated,
                        previewResult = eval?.let(::formatNumber) ?: "",
                        lastEvaluatedValue = eval,
                        justEvaluated = false
                    )
                }
            }
        }
    }

    fun recallCalcHistory(entry: CalcHistoryEntry) {
        _calcState.update { state ->
            state.copy(
                expression = formatPlainDecimal(entry.numericResult),
                previewResult = "",
                lastEvaluatedValue = entry.numericResult,
                justEvaluated = true
            )
        }
    }

    fun clearCalcHistory() {
        _calcState.update { it.copy(history = emptyList()) }
    }

    fun saveVoiceShortcut(
        existingId: String?,
        label: String,
        promptText: String,
        defaultStatus: BillStatus,
        languageTag: String,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            val result = repository.saveVoiceShortcut(
                userId = currentUserId,
                existingId = existingId,
                label = label,
                promptText = promptText,
                defaultStatus = defaultStatus,
                languageTag = languageTag
            )
            result.onSuccess {
                notifyMessage(if (existingId.isNullOrBlank()) "Shortcut added" else "Shortcut updated")
                onSuccess()
            }.onFailure { err ->
                notifyMessage(err.message ?: "Could not save shortcut.")
            }
        }
    }

    fun deleteVoiceShortcut(shortcutId: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            val result = repository.deleteVoiceShortcut(currentUserId, shortcutId)
            result.onSuccess {
                notifyMessage("Shortcut deleted")
                onSuccess()
            }.onFailure { err ->
                notifyMessage(err.message ?: "Could not delete shortcut.")
            }
        }
    }

    // ---- Item Demand Actions ----

    fun saveItemDemand(
        existingId: String? = null,
        itemId: String = "",
        itemName: String,
        requestedQty: Long,
        customerName: String = "",
        customerPhone: String = "",
        priority: DemandPriority = DemandPriority.NORMAL,
        status: DemandStatus = DemandStatus.WAITING,
        notes: String = "",
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveItemDemand(
                userId = currentUserId,
                existingId = existingId,
                itemId = itemId,
                itemName = itemName,
                requestedQty = requestedQty,
                customerName = customerName,
                customerPhone = customerPhone,
                priority = priority,
                status = status,
                notes = notes
            )
            _isBusy.value = false
            result.onSuccess {
                notifyMessage(if (existingId.isNullOrBlank()) "Demand logged for $itemName" else "Demand updated")
                onSuccess()
            }.onFailure { err ->
                notifyMessage(err.message ?: "Could not save item demand.")
            }
        }
    }

    fun updateItemDemandStatus(
        demandId: String,
        status: DemandStatus,
        onSuccess: () -> Unit = {}
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateItemDemandStatus(currentUserId, demandId, status)
            _isBusy.value = false
            result.onSuccess {
                notifyMessage("Marked as ${status.label}")
                onSuccess()
            }.onFailure { err ->
                notifyMessage(err.message ?: "Could not update status.")
            }
        }
    }

    fun deleteItemDemand(demandId: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteItemDemand(currentUserId, demandId)
            _isBusy.value = false
            result.onSuccess {
                notifyMessage("Demand request deleted")
                onSuccess()
            }.onFailure { err ->
                notifyMessage(err.message ?: "Could not delete demand request.")
            }
        }
    }

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private companion object {
        const val TAG = "LedgerVM"
        const val STOP_TIMEOUT_MS = 5000L
        const val MAX_STOCK_QUANTITY = 1_000_000L
    }
}
