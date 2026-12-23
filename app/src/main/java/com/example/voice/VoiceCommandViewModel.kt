package com.example.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Bill
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.KhataAccount
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.ReturnSettlementStatus
import com.example.ui.AppDestination
import com.example.ui.BillingTabTarget
import com.example.ui.InventoryTabTarget
import com.example.util.formatCurrency
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

private const val TAG = "VoiceCommandVM"
private const val HANDS_FREE_REARM_DELAY_MS = 450L

data class VoiceDataSnapshot(
    val settings: BusinessSettings,
    val inventory: List<InventoryItem>,
    val bills: List<Bill>,
    val khataAccounts: List<KhataAccount>,
    val purchases: List<Purchase>,
    val purchaseReturns: List<PurchaseReturn>,
    val screenContext: VoiceScreenContext
)

interface VoiceHostBridge {
    fun getSnapshot(): VoiceDataSnapshot
    fun navigateTo(destination: AppDestination)
    fun openBillingTab(tab: BillingTabTarget)
    fun openInventoryTab(tab: InventoryTabTarget)
    fun openDayBook()
    fun openPrinterSetup()
    fun openSettings()
    fun openAutoPoGenerator()
    fun openItemDemand()
    fun goBack()
    fun resumeHeldBill(bill: Bill)
    fun openPrintSheet(bill: Bill)
    fun openWhatsAppReminder(account: KhataAccount)

    fun createBill(action: VoiceAction.CreateBill, settings: BusinessSettings, inventory: List<InventoryItem>)
    fun markBillPaid(billId: String, mode: PaymentMode)
    fun deleteBill(billId: String)
    fun holdBill(action: VoiceAction.HoldBill, settings: BusinessSettings, inventory: List<InventoryItem>)
    fun finalizeHeldBill(bill: Bill, status: BillStatus, mode: PaymentMode, recordToKhata: Boolean, khataAccount: KhataAccount?)

    fun recordKhataPayment(account: KhataAccount, amount: Double, mode: PaymentMode, note: String)
    fun recordKhataCredit(account: KhataAccount?, customerName: String, amount: Double, note: String)
    fun settleKhataAccount(account: KhataAccount, mode: PaymentMode)
    fun deleteKhataAccount(account: KhataAccount)

    fun addInventoryItem(action: VoiceAction.AddInventoryItem)
    fun adjustInventoryStock(item: InventoryItem, delta: Long?, targetQuantity: Long?)
    fun deleteInventoryItem(item: InventoryItem)

    fun createPurchase(action: VoiceAction.CreatePurchase, inventory: List<InventoryItem>)
    fun recordPurchasePayment(purchase: Purchase, amount: Double, mode: PaymentMode)
    fun createPurchaseReturn(action: VoiceAction.CreatePurchaseReturn, inventory: List<InventoryItem>)
    fun updatePurchaseReturnStatus(purchaseReturn: PurchaseReturn, status: ReturnSettlementStatus, mode: PaymentMode)
    fun logItemDemand(action: VoiceAction.LogItemDemand)
}

class VoiceCommandViewModel(
    context: Context,
    private val aiRepository: VoiceIntentAiRepository = VoiceIntentAiRepository()
) : ViewModel() {

    private val prefs = VoicePrefs(context)
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _isDockOpen = MutableStateFlow(false)
    val isDockOpen: StateFlow<Boolean> = _isDockOpen.asStateFlow()

    private val _handsFreeEnabled = MutableStateFlow(false)
    val handsFreeEnabled: StateFlow<Boolean> = _handsFreeEnabled.asStateFlow()

    private val _handsFreePausedByLifecycle = MutableStateFlow(false)
    val handsFreePausedByLifecycle: StateFlow<Boolean> = _handsFreePausedByLifecycle.asStateFlow()

    private val _ttsEnabled = MutableStateFlow(prefs.ttsEnabled)
    val ttsEnabled: StateFlow<Boolean> = _ttsEnabled.asStateFlow()

    private val _localeOption = MutableStateFlow(prefs.selectedLocale)
    val localeOption: StateFlow<VoiceLocaleOption> = _localeOption.asStateFlow()

    private val _uiState = MutableStateFlow<VoiceUiState>(VoiceUiState.Idle)
    val uiState: StateFlow<VoiceUiState> = _uiState.asStateFlow()

    private val _lastTranscript = MutableStateFlow("")
    val lastTranscript: StateFlow<String> = _lastTranscript.asStateFlow()

    private val _lastCaption = MutableStateFlow("")
    val lastCaption: StateFlow<String> = _lastCaption.asStateFlow()

    private var pendingConfirmation: PendingVoiceConfirmation? = null
    private var pendingDisambiguation: List<VoiceDisambiguationOption> = emptyList()
    private var hostBridge: VoiceHostBridge? = null
    private var hasMicPermission = false
    private var isHostResumed = true
    private var pendingRearmAfterSpeak = false
    private var activeSpeakUtteranceId = ""
    private var consecutiveErrorCount = 0

    private val engine = VoiceEngine(
        context = context,
        onReady = {
            _uiState.value = VoiceUiState.Listening()
        },
        onPartial = { partial ->
            _lastTranscript.value = partial
            val current = _uiState.value
            val rms = (current as? VoiceUiState.Listening)?.rmsLevel ?: 0f
            _uiState.value = VoiceUiState.Listening(partialTranscript = partial, rmsLevel = rms)
        },
        onRmsChanged = { rms ->
            val current = _uiState.value
            if (current is VoiceUiState.Listening) {
                _uiState.value = current.copy(rmsLevel = rms)
            }
        },
        onFinalResult = { text ->
            consecutiveErrorCount = 0
            _lastTranscript.value = text
            handleTranscript(text)
        },
        onError = { message, code ->
            handleRecognitionError(message, code)
        },
        onSpeakingChanged = { speaking ->
            if (!speaking && _uiState.value is VoiceUiState.Speaking) {
                _uiState.value = restoreIdleOrPendingState()
            }
        },
        onSpeechCompleted = { utteranceId ->
            if (utteranceId.isEmpty() || utteranceId == activeSpeakUtteranceId || activeSpeakUtteranceId.isEmpty()) {
                val shouldRearm = pendingRearmAfterSpeak
                pendingRearmAfterSpeak = false
                if (shouldRearm && canAutoListen()) {
                    scheduleRearmListening(HANDS_FREE_REARM_DELAY_MS)
                }
            }
        }
    )

    val isRecognitionAvailable: Boolean
        get() = engine.isRecognitionAvailable

    fun attachHostBridge(bridge: VoiceHostBridge) {
        hostBridge = bridge
    }

    fun setMicPermissionGranted(granted: Boolean) {
        hasMicPermission = granted
    }

    fun openDockAndListen() {
        _isDockOpen.value = true
        if (hasMicPermission) {
            startListeningInternal()
        } else {
            _uiState.value = VoiceUiState.Idle
        }
    }

    fun closeDock() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingRearmAfterSpeak = false
        engine.stopListening()
        engine.stopSpeaking()
        pendingConfirmation = null
        pendingDisambiguation = emptyList()
        _isDockOpen.value = false
        _uiState.value = VoiceUiState.Idle
    }

    fun toggleHandsFree() {
        val next = !_handsFreeEnabled.value
        _handsFreeEnabled.value = next
        _handsFreePausedByLifecycle.value = false
        consecutiveErrorCount = 0
        if (next) {
            _isDockOpen.value = true
            if (hasMicPermission) {
                speakOrContinue(
                    message = if (_localeOption.value == VoiceLocaleOption.ENGLISH) {
                        "Hands-free mode on. I'm listening."
                    } else {
                        "Hands-free chalu hai. Boliye."
                    },
                    rearmAfter = true
                )
            } else {
                _uiState.value = VoiceUiState.Error("Hands-free ke liye microphone permission chahiye.")
            }
        } else {
            pendingRearmAfterSpeak = false
            mainHandler.removeCallbacksAndMessages(null)
            engine.stopListening()
            _uiState.value = restoreIdleOrPendingState()
        }
    }

    fun setLocale(option: VoiceLocaleOption) {
        _localeOption.value = option
        prefs.selectedLocale = option
        if (_uiState.value is VoiceUiState.Listening) {
            startListeningInternal()
        }
    }

    fun toggleTts() {
        val next = !_ttsEnabled.value
        _ttsEnabled.value = next
        prefs.ttsEnabled = next
        if (!next) {
            pendingRearmAfterSpeak = false
            engine.stopSpeaking()
            if (_uiState.value is VoiceUiState.Speaking) {
                _uiState.value = restoreIdleOrPendingState()
            }
        }
    }

    fun startListening() {
        _isDockOpen.value = true
        consecutiveErrorCount = 0
        if (!hasMicPermission) {
            _uiState.value = VoiceUiState.Error("Microphone permission chahiye. Niche command type kar sakte hain.")
            return
        }
        startListeningInternal()
    }

    fun stopListening() {
        pendingRearmAfterSpeak = false
        mainHandler.removeCallbacksAndMessages(null)
        engine.stopListening()
        _uiState.value = restoreIdleOrPendingState()
    }

    fun submitTypedCommand(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        _isDockOpen.value = true
        _lastTranscript.value = clean
        engine.stopListening()
        engine.stopSpeaking()
        handleTranscript(clean)
    }

    fun confirmPendingAction() {
        val confirmation = pendingConfirmation ?: return
        pendingConfirmation = null
        executeConfirmedAction(confirmation.action)
    }

    fun cancelPendingAction() {
        if (pendingConfirmation == null && pendingDisambiguation.isEmpty()) return
        pendingConfirmation = null
        pendingDisambiguation = emptyList()
        val msg = if (_localeOption.value == VoiceLocaleOption.ENGLISH) {
            "Okay, cancelled."
        } else {
            "Theek hai, cancel kar diya."
        }
        _lastCaption.value = msg
        _uiState.value = VoiceUiState.Idle
        speakOrContinue(msg, rearmAfter = _handsFreeEnabled.value)
    }

    fun selectDisambiguationOption(option: VoiceDisambiguationOption) {
        pendingDisambiguation = emptyList()
        processResolvedAction(option.action, spokenHint = "")
    }

    fun onHostPaused() {
        isHostResumed = false
        pendingRearmAfterSpeak = false
        mainHandler.removeCallbacksAndMessages(null)
        engine.stopListening()
        engine.stopSpeaking()
        if (_handsFreeEnabled.value) {
            _handsFreePausedByLifecycle.value = true
        }
    }

    fun onHostResumed() {
        isHostResumed = true
        if (_handsFreeEnabled.value && _handsFreePausedByLifecycle.value) {
            _handsFreePausedByLifecycle.value = false
            if (canAutoListen()) {
                scheduleRearmListening(350L)
            }
        }
    }

    private fun startListeningInternal() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingRearmAfterSpeak = false
        _uiState.value = VoiceUiState.Listening()
        engine.startListening(_localeOption.value)
    }

    private fun canAutoListen(): Boolean =
        isHostResumed && _handsFreeEnabled.value && !_handsFreePausedByLifecycle.value && hasMicPermission

    private fun scheduleRearmListening(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (canAutoListen() && _uiState.value !is VoiceUiState.Processing) {
                startListeningInternal()
            }
        }, delayMs)
    }

    private fun restoreIdleOrPendingState(): VoiceUiState {
        pendingConfirmation?.let { return VoiceUiState.AwaitingConfirmation(it) }
        if (pendingDisambiguation.isNotEmpty()) {
            return VoiceUiState.Disambiguating(
                prompt = "Kaun sa select karein?",
                options = pendingDisambiguation
            )
        }
        return VoiceUiState.Idle
    }

    private fun handleRecognitionError(message: String, code: Int) {
        if (code == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
            hasMicPermission = false
            _handsFreeEnabled.value = false
            _uiState.value = VoiceUiState.Error(message)
            return
        }
        if (canAutoListen() && (code == SpeechRecognizer.ERROR_NO_MATCH || code == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)) {
            consecutiveErrorCount++
            if (consecutiveErrorCount <= 4) {
                _lastCaption.value = message
                scheduleRearmListening(650L)
                return
            } else {
                // Avoid battery drain if shop is silent/noisy for several cycles
                _handsFreeEnabled.value = false
                consecutiveErrorCount = 0
                _uiState.value = VoiceUiState.Error("Koi command nahi mila — hands-free pause kar diya.")
                return
            }
        }
        _uiState.value = VoiceUiState.Error(message)
    }

    private fun handleTranscript(transcript: String) {
        // 1. Always allow stopping hands-free immediately
        if (LocalVoiceParser.isStopHandsFreePhrase(transcript)) {
            executeStopHandsFree()
            return
        }

        // 2. If awaiting confirmation, handle Haan / Nahi first with zero network latency
        if (pendingConfirmation != null) {
            when {
                LocalVoiceParser.isConfirmPhrase(transcript) -> {
                    confirmPendingAction()
                    return
                }
                LocalVoiceParser.isCancelPhrase(transcript) -> {
                    cancelPendingAction()
                    return
                }
            }
        }

        // 3. If disambiguating, handle numbered pick or cancel
        if (pendingDisambiguation.isNotEmpty()) {
            if (LocalVoiceParser.isCancelPhrase(transcript)) {
                cancelPendingAction()
                return
            }
            val picked = LocalVoiceParser.parseSelectionIndex(transcript, pendingDisambiguation.size)
            if (picked != null) {
                selectDisambiguationOption(pendingDisambiguation[picked - 1])
                return
            }
        }

        // 4. Fast deterministic local routing (nav, back, low stock query)
        val fast = LocalVoiceParser.parseFastAction(transcript)
        if (fast != null) {
            pendingConfirmation = null
            pendingDisambiguation = emptyList()
            processResolvedAction(fast, spokenHint = "")
            return
        }

        // 5. Gemini Firebase AI Logic structured intent parsing
        val bridge = hostBridge ?: return
        val snapshot = bridge.getSnapshot()
        _uiState.value = VoiceUiState.Processing(transcript)
        viewModelScope.launch {
            try {
                val result = aiRepository.parseVoiceCommand(
                    transcript = transcript,
                    screenContext = snapshot.screenContext,
                    settings = snapshot.settings,
                    inventory = snapshot.inventory,
                    bills = snapshot.bills,
                    khataAccounts = snapshot.khataAccounts,
                    purchases = snapshot.purchases,
                    purchaseReturns = snapshot.purchaseReturns,
                    preferredLocale = _localeOption.value
                )
                pendingConfirmation = null
                pendingDisambiguation = emptyList()
                processResolvedAction(result.action, spokenHint = result.spokenReply)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice AI intent parsing timed out", e)
                val msg = "Samajhne mein zyada samay laga. Dobara bolein."
                _uiState.value = VoiceUiState.Error(msg)
                speakOrContinue(msg, rearmAfter = _handsFreeEnabled.value)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice AI intent parsing failed", e)
                val msg = e.localizedMessage?.take(120) ?: "Command samajh nahi aaya. Dobara koshish karein."
                _uiState.value = VoiceUiState.Error(msg)
                speakOrContinue("Network ya AI error. Dobara bolein.", rearmAfter = false)
            }
        }
    }

    private fun processResolvedAction(action: VoiceAction, spokenHint: String) {
        val bridge = hostBridge ?: return
        val snap = bridge.getSnapshot()
        val isEnglish = _localeOption.value == VoiceLocaleOption.ENGLISH

        when (action) {
            is VoiceAction.StopHandsFree -> executeStopHandsFree()
            is VoiceAction.ConfirmPending -> confirmPendingAction()
            is VoiceAction.CancelPending -> cancelPendingAction()
            is VoiceAction.Clarify -> {
                _lastCaption.value = action.question
                _uiState.value = VoiceUiState.Idle
                speakOrContinue(action.question, rearmAfter = _handsFreeEnabled.value)
            }

            // Immediate Navigation
            is VoiceAction.NavigateTo -> {
                bridge.navigateTo(action.destination)
                val reply = spokenHint.ifBlank {
                    when (action.destination) {
                        AppDestination.OVERVIEW -> if (isEnglish) "Opening Overview." else "Overview khol diya."
                        AppDestination.INVENTORY -> if (isEnglish) "Opening Inventory." else "Inventory khol diya."
                        AppDestination.BILLING -> if (isEnglish) "Opening Billing." else "Billing khol diya."
                        AppDestination.CALCULATOR -> if (isEnglish) "Opening Calculator." else "Calculator khol diya."
                    }
                }
                finishReadOnlyReply(reply)
            }
            VoiceAction.OpenDayBook -> {
                bridge.openDayBook()
                finishReadOnlyReply(if (isEnglish) "Opening Day Book." else "Day Book khol diya.")
            }
            VoiceAction.OpenPrinterSetup -> {
                bridge.openPrinterSetup()
                finishReadOnlyReply(if (isEnglish) "Opening Printer Setup." else "Printer setup khol diya.")
            }
            VoiceAction.OpenSettings -> {
                bridge.openSettings()
                finishReadOnlyReply(if (isEnglish) "Opening Settings." else "Settings khol di.")
            }
            VoiceAction.OpenHeldBillsTab -> {
                bridge.openBillingTab(BillingTabTarget.HELD)
                finishReadOnlyReply(if (isEnglish) "Showing held bills." else "Held bills dikha raha hoon.")
            }
            VoiceAction.OpenKhataTab -> {
                bridge.openBillingTab(BillingTabTarget.KHATA)
                finishReadOnlyReply(if (isEnglish) "Opening Khata." else "Khata khol diya.")
            }
            VoiceAction.OpenPurchasesTab -> {
                bridge.openInventoryTab(InventoryTabTarget.PURCHASES)
                finishReadOnlyReply(if (isEnglish) "Opening Purchases." else "Purchases khol diye.")
            }
            VoiceAction.OpenPurchaseReturnsTab -> {
                bridge.openInventoryTab(InventoryTabTarget.RETURNS)
                finishReadOnlyReply(if (isEnglish) "Opening Debit Notes." else "Debit notes khol diye.")
            }
            VoiceAction.OpenPurchaseOrdersTab -> {
                bridge.openInventoryTab(InventoryTabTarget.ORDERS)
                finishReadOnlyReply(if (isEnglish) "Opening Purchase Orders." else "Purchase orders khol diye.")
            }
            VoiceAction.OpenAutoPoGenerator -> {
                bridge.openAutoPoGenerator()
                finishReadOnlyReply(if (isEnglish) "Opening Auto PO Generator." else "Auto PO generator khol diya.")
            }
            VoiceAction.OpenItemDemand -> {
                bridge.openItemDemand()
                finishReadOnlyReply(if (isEnglish) "Opening Item Demand." else "Item Demand khol diya.")
            }
            VoiceAction.GoBack -> {
                bridge.goBack()
                finishReadOnlyReply(if (isEnglish) "Going back." else "Peeche aa gaye.")
            }

            // Read-only Queries
            VoiceAction.QueryLowStock -> {
                val lowItems = snap.inventory.filter { it.isOutOfStock || it.isLowStock }
                bridge.openInventoryTab(InventoryTabTarget.LOW_STOCK)
                val reply = if (lowItems.isEmpty()) {
                    if (isEnglish) "All items are well stocked." else "Sabhi items ka stock theek hai."
                } else {
                    val sample = lowItems.take(3).joinToString(", ") { "${it.name} (${it.quantity})" }
                    if (isEnglish) {
                        "${lowItems.size} items are low or out of stock: $sample."
                    } else {
                        "${lowItems.size} items kam hain: $sample."
                    }
                }
                finishReadOnlyReply(reply)
            }

            is VoiceAction.QueryKhataBalance -> {
                val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                when {
                    matches.isEmpty() -> finishReadOnlyReply("${action.customerName} ka Khata nahi mila.")
                    matches.size > 1 -> showDisambiguation(
                        prompt = "Kaun se customer ka balance dekhna hai?",
                        options = matches.take(4).mapIndexed { idx, acct ->
                            VoiceDisambiguationOption(
                                index = idx + 1,
                                label = acct.customerName,
                                subtitle = "Due: ${formatCurrency(acct.currentBalance, snap.settings.currencySymbol)}",
                                action = VoiceAction.QueryKhataBalance(acct.customerName)
                            )
                        }
                    )
                    else -> {
                        val acct = matches.first()
                        val bal = formatCurrency(acct.currentBalance, snap.settings.currencySymbol)
                        bridge.openBillingTab(BillingTabTarget.KHATA)
                        val reply = if (acct.currentBalance <= 0.005) {
                            "${acct.customerName} ka koi baaki nahi hai."
                        } else {
                            "${acct.customerName} par $bal baaki hai."
                        }
                        finishReadOnlyReply(reply)
                    }
                }
            }

            // Held bill resume (read/navigation — opens in composer, does NOT save)
            is VoiceAction.ResumeHeldBill -> {
                val held = snap.bills.filter { it.isHeld }
                val matches = resolveBills(action.billRefOrTag, held)
                when {
                    matches.isEmpty() -> {
                        bridge.openBillingTab(BillingTabTarget.HELD)
                        finishReadOnlyReply("Held bill nahi mila. List dikha di hai.")
                    }
                    matches.size > 1 -> showDisambiguation(
                        prompt = "Kaun sa held bill wapas kholna hai?",
                        options = matches.take(4).mapIndexed { idx, bill ->
                            VoiceDisambiguationOption(
                                index = idx + 1,
                                label = bill.holdTag.ifBlank { bill.customerName.ifBlank { bill.invoiceNumber } },
                                subtitle = formatCurrency(bill.total, snap.settings.currencySymbol),
                                action = VoiceAction.ResumeHeldBill(bill.id, resolvedBillId = bill.id, resolvedLabel = bill.holdTag.ifBlank { bill.invoiceNumber })
                            )
                        }
                    )
                    else -> {
                        val target = matches.first()
                        bridge.resumeHeldBill(target)
                        finishReadOnlyReply("${target.holdTag.ifBlank { target.customerName }} wala bill khol diya.")
                    }
                }
            }

            // Mutating / Print / WhatsApp actions -> resolve entity -> ALWAYS confirm!
            else -> resolveAndRequestConfirmation(action, snap)
        }
    }

    private fun resolveAndRequestConfirmation(action: VoiceAction, snap: VoiceDataSnapshot) {
        val currency = snap.settings.currencySymbol
        val activeBills = snap.bills.filterNot { it.isHeld }
        val heldBills = snap.bills.filter { it.isHeld }

        val resolved: VoiceAction = when (action) {
            is VoiceAction.MarkBillPaid -> {
                if (action.resolvedBillId.isNotBlank()) action
                else {
                    val matches = resolveBills(action.billRef, activeBills.filter { it.billStatus != BillStatus.PAID }.ifEmpty { activeBills })
                    if (matches.isEmpty()) { finishReadOnlyReply("Bill ${action.billRef} nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa bill paid mark karein?", matches.take(4).mapIndexed { i, b ->
                            VoiceDisambiguationOption(i + 1, "${b.invoiceNumber} • ${b.customerName}", formatCurrency(b.total, currency),
                                action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})", resolvedAmount = b.total))
                        })
                        return
                    }
                    val b = matches.first()
                    action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})", resolvedAmount = b.total)
                }
            }

            is VoiceAction.DeleteBill -> {
                if (action.resolvedBillId.isNotBlank()) action
                else {
                    val matches = resolveBills(action.billRef, snap.bills)
                    if (matches.isEmpty()) { finishReadOnlyReply("Bill ${action.billRef} nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa bill delete karein?", matches.take(4).mapIndexed { i, b ->
                            VoiceDisambiguationOption(i + 1, "${b.invoiceNumber} • ${b.customerName}", formatCurrency(b.total, currency),
                                action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})", resolvedAmount = b.total))
                        })
                        return
                    }
                    val b = matches.first()
                    action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})", resolvedAmount = b.total)
                }
            }

            is VoiceAction.PrintBill -> {
                if (action.resolvedBillId.isNotBlank()) action
                else {
                    val matches = resolveBills(action.billRef, activeBills.ifEmpty { snap.bills })
                    if (matches.isEmpty()) { finishReadOnlyReply("Print karne ke liye koi bill nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa bill print karein?", matches.take(4).mapIndexed { i, b ->
                            VoiceDisambiguationOption(i + 1, "${b.invoiceNumber} • ${b.customerName}", formatCurrency(b.total, currency),
                                action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})"))
                        })
                        return
                    }
                    val b = matches.first()
                    action.copy(resolvedBillId = b.id, resolvedLabel = "${b.invoiceNumber} (${b.customerName})")
                }
            }

            is VoiceAction.FinalizeHeldBill -> {
                if (action.resolvedBillId.isNotBlank()) action
                else {
                    val matches = resolveBills(action.billRefOrTag, heldBills)
                    if (matches.isEmpty()) { finishReadOnlyReply("Held bill ${action.billRefOrTag} nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa held bill finalize karein?", matches.take(4).mapIndexed { i, b ->
                            VoiceDisambiguationOption(i + 1, b.holdTag.ifBlank { b.customerName }, formatCurrency(b.total, currency),
                                action.copy(resolvedBillId = b.id, resolvedLabel = b.holdTag.ifBlank { b.invoiceNumber }, resolvedAmount = b.total))
                        })
                        return
                    }
                    val b = matches.first()
                    action.copy(resolvedBillId = b.id, resolvedLabel = b.holdTag.ifBlank { b.invoiceNumber }, resolvedAmount = b.total)
                }
            }

            is VoiceAction.RecordKhataPayment -> {
                if (action.resolvedCustomerId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                    if (matches.isEmpty()) { finishReadOnlyReply("${action.customerName} ka Khata account nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kis customer ka payment hai?", matches.take(4).mapIndexed { i, a ->
                            VoiceDisambiguationOption(i + 1, a.customerName, "Due: ${formatCurrency(a.currentBalance, currency)}",
                                action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName))
                        })
                        return
                    }
                    val a = matches.first()
                    action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName)
                }
            }

            is VoiceAction.RecordKhataCredit -> {
                if (action.resolvedCustomerId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                    when {
                        matches.size > 1 -> {
                            showDisambiguation("Kis customer ko udhaar likhein?", matches.take(4).mapIndexed { i, a ->
                                VoiceDisambiguationOption(i + 1, a.customerName, "Due: ${formatCurrency(a.currentBalance, currency)}",
                                    action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName))
                            })
                            return
                        }
                        matches.size == 1 -> action.copy(resolvedCustomerId = matches.first().id, resolvedCustomerName = matches.first().customerName)
                        else -> action.copy(resolvedCustomerName = action.customerName)
                    }
                }
            }

            is VoiceAction.SettleKhataAccount -> {
                if (action.resolvedCustomerId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                    if (matches.isEmpty()) { finishReadOnlyReply("${action.customerName} ka Khata nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kis customer ka khata settle karein?", matches.take(4).mapIndexed { i, a ->
                            VoiceDisambiguationOption(i + 1, a.customerName, "Due: ${formatCurrency(a.currentBalance, currency)}",
                                action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance))
                        })
                        return
                    }
                    val a = matches.first()
                    if (a.currentBalance <= 0.005) { finishReadOnlyReply("${a.customerName} ka koi baaki nahi hai."); return }
                    action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance)
                }
            }

            is VoiceAction.SendWhatsAppReminder -> {
                if (action.resolvedCustomerId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                    if (matches.isEmpty()) { finishReadOnlyReply("${action.customerName} ka Khata account nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kise WhatsApp reminder bhejein?", matches.take(4).mapIndexed { i, a ->
                            VoiceDisambiguationOption(i + 1, a.customerName, "Due: ${formatCurrency(a.currentBalance, currency)}",
                                action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance))
                        })
                        return
                    }
                    val a = matches.first()
                    action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance)
                }
            }

            is VoiceAction.DeleteKhataAccount -> {
                if (action.resolvedCustomerId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.customerName, snap.khataAccounts, { it.customerName }, { it.customerPhone })
                    if (matches.isEmpty()) { finishReadOnlyReply("${action.customerName} ka Khata nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kis customer ka khata delete karein?", matches.take(4).mapIndexed { i, a ->
                            VoiceDisambiguationOption(i + 1, a.customerName, "Due: ${formatCurrency(a.currentBalance, currency)}",
                                action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance))
                        })
                        return
                    }
                    val a = matches.first()
                    action.copy(resolvedCustomerId = a.id, resolvedCustomerName = a.customerName, resolvedBalance = a.currentBalance)
                }
            }

            is VoiceAction.AdjustInventoryStock -> {
                if (action.resolvedItemId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.itemName, snap.inventory, { it.name }, { it.sku })
                    if (matches.isEmpty()) { finishReadOnlyReply("Item ${action.itemName} inventory mein nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kis item ka stock update karein?", matches.take(4).mapIndexed { i, item ->
                            VoiceDisambiguationOption(i + 1, item.name, "Stock: ${item.quantity} ${item.unit}",
                                action.copy(resolvedItemId = item.id, resolvedItemName = item.name, currentQuantity = item.quantity, unit = item.unit))
                        })
                        return
                    }
                    val item = matches.first()
                    action.copy(resolvedItemId = item.id, resolvedItemName = item.name, currentQuantity = item.quantity, unit = item.unit)
                }
            }

            is VoiceAction.DeleteInventoryItem -> {
                if (action.resolvedItemId.isNotBlank()) action
                else {
                    val matches = LocalVoiceParser.matchEntities(action.itemName, snap.inventory, { it.name }, { it.sku })
                    if (matches.isEmpty()) { finishReadOnlyReply("Item ${action.itemName} inventory mein nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa item delete karein?", matches.take(4).mapIndexed { i, item ->
                            VoiceDisambiguationOption(i + 1, item.name, "Stock: ${item.quantity} ${item.unit}",
                                action.copy(resolvedItemId = item.id, resolvedItemName = item.name))
                        })
                        return
                    }
                    val item = matches.first()
                    action.copy(resolvedItemId = item.id, resolvedItemName = item.name)
                }
            }

            is VoiceAction.RecordPurchasePayment -> {
                if (action.resolvedPurchaseId.isNotBlank()) action
                else {
                    val matches = resolvePurchases(action.purchaseRef, snap.purchases)
                    if (matches.isEmpty()) { finishReadOnlyReply("Supplier purchase ${action.purchaseRef} nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kis purchase ka payment karein?", matches.take(4).mapIndexed { i, p ->
                            VoiceDisambiguationOption(i + 1, "${p.supplierName} • ${p.invoiceNumber}", "Due: ${formatCurrency(p.balanceDue, currency)}",
                                action.copy(resolvedPurchaseId = p.id, resolvedLabel = "${p.supplierName} (${p.invoiceNumber})"))
                        })
                        return
                    }
                    val p = matches.first()
                    action.copy(resolvedPurchaseId = p.id, resolvedLabel = "${p.supplierName} (${p.invoiceNumber})")
                }
            }

            is VoiceAction.UpdatePurchaseReturnStatus -> {
                if (action.resolvedReturnId.isNotBlank()) action
                else {
                    val matches = resolveReturns(action.returnRef, snap.purchaseReturns)
                    if (matches.isEmpty()) { finishReadOnlyReply("Debit note ${action.returnRef} nahi mila."); return }
                    if (matches.size > 1) {
                        showDisambiguation("Kaun sa debit note update karein?", matches.take(4).mapIndexed { i, r ->
                            VoiceDisambiguationOption(i + 1, "${r.returnNumber} • ${r.supplierName}", r.status.label,
                                action.copy(resolvedReturnId = r.id, resolvedLabel = "${r.returnNumber} (${r.supplierName})"))
                        })
                        return
                    }
                    val r = matches.first()
                    action.copy(resolvedReturnId = r.id, resolvedLabel = "${r.returnNumber} (${r.supplierName})")
                }
            }

            else -> action
        }

        val confirmation = VoiceConfirmationFormatter.build(
            action = resolved,
            settings = snap.settings,
            inventory = snap.inventory,
            locale = _localeOption.value
        ) ?: return

        pendingConfirmation = confirmation
        _lastCaption.value = confirmation.spokenPrompt
        _uiState.value = VoiceUiState.AwaitingConfirmation(confirmation)
        speakOrContinue(confirmation.spokenPrompt, rearmAfter = _handsFreeEnabled.value)
    }

    private fun executeConfirmedAction(action: VoiceAction) {
        val bridge = hostBridge ?: return
        val snap = bridge.getSnapshot()
        val isEnglish = _localeOption.value == VoiceLocaleOption.ENGLISH

        val reply = when (action) {
            is VoiceAction.CreateBill -> {
                bridge.createBill(action, snap.settings, snap.inventory)
                if (isEnglish) "Bill saved." else "Bill save ho gaya."
            }
            is VoiceAction.MarkBillPaid -> {
                bridge.markBillPaid(action.resolvedBillId, action.paymentMode)
                if (isEnglish) "Bill marked paid." else "Bill paid mark kar diya."
            }
            is VoiceAction.DeleteBill -> {
                bridge.deleteBill(action.resolvedBillId)
                if (isEnglish) "Bill deleted." else "Bill delete ho gaya."
            }
            is VoiceAction.HoldBill -> {
                bridge.holdBill(action, snap.settings, snap.inventory)
                if (isEnglish) "Bill placed on hold." else "Bill hold par rakh diya."
            }
            is VoiceAction.FinalizeHeldBill -> {
                val bill = snap.bills.firstOrNull { it.id == action.resolvedBillId }
                if (bill != null) {
                    val acct = snap.khataAccounts.firstOrNull {
                        LocalVoiceParser.normalize(it.customerName) == LocalVoiceParser.normalize(bill.customerName)
                    }
                    bridge.finalizeHeldBill(bill, action.targetStatus, action.paymentMode, action.recordToKhata, acct)
                    if (isEnglish) "Held bill finalized." else "Held bill finalize ho gaya."
                } else "Held bill nahi mila."
            }
            is VoiceAction.PrintBill -> {
                val bill = snap.bills.firstOrNull { it.id == action.resolvedBillId }
                if (bill != null) {
                    bridge.openPrintSheet(bill)
                    if (isEnglish) "Opening print sheet." else "Print sheet khol di."
                } else "Bill nahi mila."
            }
            is VoiceAction.RecordKhataPayment -> {
                val acct = snap.khataAccounts.firstOrNull { it.id == action.resolvedCustomerId }
                if (acct != null) {
                    bridge.recordKhataPayment(acct, action.amount, action.paymentMode, action.note)
                    if (isEnglish) "Payment recorded." else "Khata payment save ho gaya."
                } else "Customer nahi mila."
            }
            is VoiceAction.RecordKhataCredit -> {
                val acct = action.resolvedCustomerId.takeIf { it.isNotBlank() }?.let { id ->
                    snap.khataAccounts.firstOrNull { it.id == id }
                }
                bridge.recordKhataCredit(acct, action.resolvedCustomerName.ifBlank { action.customerName }, action.amount, action.note)
                if (isEnglish) "Credit recorded." else "Udhaar entry save ho gayi."
            }
            is VoiceAction.SettleKhataAccount -> {
                val acct = snap.khataAccounts.firstOrNull { it.id == action.resolvedCustomerId }
                if (acct != null) {
                    bridge.settleKhataAccount(acct, action.paymentMode)
                    if (isEnglish) "Khata settled." else "Khata settle ho gaya."
                } else "Customer nahi mila."
            }
            is VoiceAction.SendWhatsAppReminder -> {
                val acct = snap.khataAccounts.firstOrNull { it.id == action.resolvedCustomerId }
                if (acct != null) {
                    bridge.openWhatsAppReminder(acct)
                    if (isEnglish) "Opening WhatsApp reminder." else "WhatsApp reminder khol diya."
                } else "Customer nahi mila."
            }
            is VoiceAction.DeleteKhataAccount -> {
                val acct = snap.khataAccounts.firstOrNull { it.id == action.resolvedCustomerId }
                if (acct != null) {
                    bridge.deleteKhataAccount(acct)
                    if (isEnglish) "Khata account deleted." else "Khata delete ho gaya."
                } else "Customer nahi mila."
            }
            is VoiceAction.AddInventoryItem -> {
                bridge.addInventoryItem(action)
                if (isEnglish) "Item added to inventory." else "Item inventory mein add ho gaya."
            }
            is VoiceAction.AdjustInventoryStock -> {
                val item = snap.inventory.firstOrNull { it.id == action.resolvedItemId }
                if (item != null) {
                    bridge.adjustInventoryStock(item, action.delta, action.targetQuantity)
                    if (isEnglish) "Stock updated." else "Stock update ho gaya."
                } else "Item nahi mila."
            }
            is VoiceAction.DeleteInventoryItem -> {
                val item = snap.inventory.firstOrNull { it.id == action.resolvedItemId }
                if (item != null) {
                    bridge.deleteInventoryItem(item)
                    if (isEnglish) "Item deleted." else "Item delete ho gaya."
                } else "Item nahi mila."
            }
            is VoiceAction.CreatePurchase -> {
                bridge.createPurchase(action, snap.inventory)
                if (isEnglish) "Purchase saved." else "Purchase save ho gaya."
            }
            is VoiceAction.RecordPurchasePayment -> {
                val p = snap.purchases.firstOrNull { it.id == action.resolvedPurchaseId }
                if (p != null) {
                    bridge.recordPurchasePayment(p, action.amount, action.paymentMode)
                    if (isEnglish) "Supplier payment recorded." else "Supplier payment save ho gaya."
                } else "Purchase nahi mila."
            }
            is VoiceAction.CreatePurchaseReturn -> {
                bridge.createPurchaseReturn(action, snap.inventory)
                if (isEnglish) "Debit note created." else "Debit note ban gaya."
            }
            is VoiceAction.UpdatePurchaseReturnStatus -> {
                val r = snap.purchaseReturns.firstOrNull { it.id == action.resolvedReturnId }
                if (r != null) {
                    bridge.updatePurchaseReturnStatus(r, action.newStatus, action.paymentMode)
                    if (isEnglish) "Debit note updated." else "Debit note update ho gaya."
                } else "Debit note nahi mila."
            }
            is VoiceAction.LogItemDemand -> {
                bridge.logItemDemand(action)
                if (isEnglish) "Item demand saved." else "Item demand save ho gayi."
            }
            else -> ""
        }

        _lastCaption.value = reply
        _uiState.value = VoiceUiState.Idle
        if (reply.isNotBlank()) {
            speakOrContinue(reply, rearmAfter = _handsFreeEnabled.value)
        }
    }

    private fun showDisambiguation(prompt: String, options: List<VoiceDisambiguationOption>) {
        pendingDisambiguation = options
        _lastCaption.value = prompt
        _uiState.value = VoiceUiState.Disambiguating(prompt = prompt, options = options)
        val spokenList = options.take(3).joinToString(". ") { "${it.index}, ${it.label}" }
        speakOrContinue("$prompt $spokenList", rearmAfter = _handsFreeEnabled.value)
    }

    private fun finishReadOnlyReply(reply: String) {
        _lastCaption.value = reply
        _uiState.value = VoiceUiState.Idle
        speakOrContinue(reply, rearmAfter = _handsFreeEnabled.value)
    }

    private fun executeStopHandsFree() {
        _handsFreeEnabled.value = false
        _handsFreePausedByLifecycle.value = false
        pendingRearmAfterSpeak = false
        mainHandler.removeCallbacksAndMessages(null)
        engine.stopListening()
        val msg = if (_localeOption.value == VoiceLocaleOption.ENGLISH) "Hands-free stopped." else "Hands-free band kar diya."
        _lastCaption.value = msg
        _uiState.value = VoiceUiState.Idle
        speakOrContinue(msg, rearmAfter = false)
    }

    private fun speakOrContinue(message: String, rearmAfter: Boolean) {
        if (!_ttsEnabled.value || message.isBlank()) {
            pendingRearmAfterSpeak = false
            if (rearmAfter && canAutoListen()) {
                scheduleRearmListening(HANDS_FREE_REARM_DELAY_MS)
            }
            return
        }
        pendingRearmAfterSpeak = rearmAfter
        engine.speak(message, _localeOption.value) { id ->
            activeSpeakUtteranceId = id
        }
    }

    private fun resolveBills(ref: String, list: List<Bill>): List<Bill> {
        if (list.isEmpty()) return emptyList()
        if (ref.equals("LATEST", ignoreCase = true) || ref.isBlank()) return listOf(list.first())
        val byId = list.firstOrNull { it.id == ref }
        if (byId != null) return listOf(byId)
        return LocalVoiceParser.matchEntities(
            query = ref,
            candidates = list,
            nameSelector = { it.holdTag.ifBlank { it.customerName } },
            altKeySelector = { "${it.invoiceNumber} ${it.customerName}" }
        )
    }

    private fun resolvePurchases(ref: String, list: List<Purchase>): List<Purchase> {
        if (list.isEmpty()) return emptyList()
        if (ref.equals("LATEST", ignoreCase = true) || ref.isBlank()) return listOf(list.first())
        return LocalVoiceParser.matchEntities(
            query = ref,
            candidates = list,
            nameSelector = { it.supplierName },
            altKeySelector = { it.invoiceNumber }
        )
    }

    private fun resolveReturns(ref: String, list: List<PurchaseReturn>): List<PurchaseReturn> {
        if (list.isEmpty()) return emptyList()
        if (ref.equals("LATEST", ignoreCase = true) || ref.isBlank()) return listOf(list.first())
        return LocalVoiceParser.matchEntities(
            query = ref,
            candidates = list,
            nameSelector = { it.supplierName },
            altKeySelector = { it.returnNumber }
        )
    }

    override fun onCleared() {
        super.onCleared()
        mainHandler.removeCallbacksAndMessages(null)
        engine.destroy()
    }
}
