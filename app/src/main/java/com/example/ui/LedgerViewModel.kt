package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.LedgerRepository
import com.example.data.UiState
import com.example.util.SafeExpressionEvaluator
import com.example.util.formatNumber
import com.example.util.formatPlainDecimal
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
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
    val items: List<BillLineItem> = emptyList()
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

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _snackbarEvents = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val snackbarEvents: SharedFlow<String> = _snackbarEvents.asSharedFlow()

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

    fun openNewItemEditor(prefillPrice: Double? = null) {
        _prefilledItemPrice.value = prefillPrice
        _selectedDestination.value = AppDestination.INVENTORY
        _showNewItemSheet.value = true
    }

    fun consumeNewItemSheet() {
        _showNewItemSheet.value = false
    }

    fun consumePrefilledItemPrice() {
        _prefilledItemPrice.value = null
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
                _snackbarEvents.tryEmit(if (existingId.isNullOrBlank()) "Item added to inventory" else "Item updated")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not save item.")
            }
        }
    }

    fun adjustStock(item: InventoryItem, delta: Long) {
        val nextQty = (item.quantity + delta).coerceAtLeast(0L)
        if (nextQty == item.quantity) return
        viewModelScope.launch {
            val result = repository.adjustStockQuantity(currentUserId, item.id, nextQty)
            result.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not update stock.")
            }
        }
    }

    fun deleteInventoryItem(itemId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteInventoryItem(currentUserId, itemId)
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Item removed")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not delete item.")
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
                inventorySnapshot = inventorySnapshot
            )
            _isBusy.value = false
            result.onSuccess { invoiceNum ->
                _snackbarEvents.tryEmit("Created $invoiceNum (${status.label})")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not create bill.")
            }
        }
    }

    fun markBillPaid(billId: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateBillStatus(currentUserId, billId, BillStatus.PAID)
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Invoice marked as Paid")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not update invoice status.")
            }
        }
    }

    fun updateBillNotes(billId: String, notes: String, onSuccess: () -> Unit = {}) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.updateBillNotes(currentUserId, billId, notes)
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Invoice notes saved")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not save notes.")
            }
        }
    }

    fun deleteBill(billId: String, onSuccess: () -> Unit) {
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.deleteBill(currentUserId, billId)
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Invoice deleted")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not delete invoice.")
            }
        }
    }

    // ---- Settings Actions ----

    fun saveSettings(
        businessName: String,
        currencySymbol: String,
        defaultTaxRate: Double,
        invoicePrefix: String,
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
                nextInvoiceSeq = current.nextInvoiceSeq
            )
            _isBusy.value = false
            result.onSuccess {
                _snackbarEvents.tryEmit("Business settings saved")
                onSuccess()
            }.onFailure { err ->
                _snackbarEvents.tryEmit(err.message ?: "Could not save settings.")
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

    private fun unwrapFirestoreError(error: Throwable): FirebaseFirestoreException? =
        generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()

    private companion object {
        const val TAG = "LedgerVM"
        const val STOP_TIMEOUT_MS = 5000L
    }
}
