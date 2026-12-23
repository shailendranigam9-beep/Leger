package com.example.voice

import android.content.Context
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.DemandPriority
import com.example.data.PaymentMode
import com.example.data.PurchaseLineItem
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.ui.AppDestination

enum class VoiceLocaleOption(
    val shortLabel: String,
    val languageTag: String,
    val ttsLanguage: String,
    val ttsCountry: String
) {
    HINGLISH("Hinglish", "en-IN", "hi", "IN"),
    HINDI("हिन्दी", "hi-IN", "hi", "IN"),
    ENGLISH("English", "en-US", "en", "IN");

    companion object {
        fun fromTag(tag: String?): VoiceLocaleOption =
            entries.firstOrNull { it.languageTag == tag } ?: HINGLISH
    }
}

class VoicePrefs(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    var selectedLocale: VoiceLocaleOption
        get() = VoiceLocaleOption.fromTag(prefs.getString(KEY_LOCALE, VoiceLocaleOption.HINGLISH.languageTag))
        set(value) {
            prefs.edit().putString(KEY_LOCALE, value.languageTag).apply()
        }

    var ttsEnabled: Boolean
        get() = prefs.getBoolean(KEY_TTS_ENABLED, true)
        set(value) {
            prefs.edit().putBoolean(KEY_TTS_ENABLED, value).apply()
        }

    companion object {
        private const val PREFS_NAME = "ledgerly_voice_prefs"
        private const val KEY_LOCALE = "voice_locale_tag"
        private const val KEY_TTS_ENABLED = "voice_tts_enabled"
    }
}

data class VoiceScreenContext(
    val destination: AppDestination,
    val overlayName: String = ""
) {
    val label: String
        get() = if (overlayName.isNotBlank()) overlayName else destination.name
}

data class VoiceParsedLineItem(
    val itemId: String = "",
    val name: String,
    val quantity: Long = 1L,
    val unitPrice: Double = 0.0,
    val isExplicitPrice: Boolean = false
) {
    fun toBillLineItem(fallbackUnitPrice: Double = 0.0): BillLineItem = BillLineItem(
        itemId = itemId,
        name = name,
        quantity = quantity.coerceAtLeast(1L),
        unitPrice = if (unitPrice > 0.0 || isExplicitPrice) unitPrice.coerceAtLeast(0.0) else fallbackUnitPrice
    )

    fun toPurchaseLineItem(fallbackUnitCost: Double = 0.0): PurchaseLineItem = PurchaseLineItem(
        itemId = itemId,
        name = name,
        quantity = quantity.coerceAtLeast(1L),
        unitCost = if (unitPrice > 0.0 || isExplicitPrice) unitPrice.coerceAtLeast(0.0) else fallbackUnitCost
    )
}

sealed interface VoiceAction {
    // Navigation & UI
    data class NavigateTo(val destination: AppDestination) : VoiceAction
    data object OpenDayBook : VoiceAction
    data object OpenPrinterSetup : VoiceAction
    data object OpenSettings : VoiceAction
    data object OpenHeldBillsTab : VoiceAction
    data object OpenKhataTab : VoiceAction
    data object OpenPurchasesTab : VoiceAction
    data object OpenPurchaseReturnsTab : VoiceAction
    data object OpenPurchaseOrdersTab : VoiceAction
    data object OpenAutoPoGenerator : VoiceAction
    data object OpenItemDemand : VoiceAction
    data object GoBack : VoiceAction
    data object StopHandsFree : VoiceAction

    // Billing, Held Bills & Printing
    data class CreateBill(
        val customerName: String,
        val customerPhone: String = "",
        val items: List<VoiceParsedLineItem>,
        val status: BillStatus = BillStatus.PENDING,
        val paymentMode: PaymentMode = PaymentMode.CASH,
        val discountPercent: Double = 0.0,
        val recordToKhata: Boolean = false,
        val notes: String = ""
    ) : VoiceAction

    data class MarkBillPaid(
        val billRef: String,
        val resolvedBillId: String = "",
        val resolvedLabel: String = "",
        val resolvedAmount: Double = 0.0,
        val paymentMode: PaymentMode = PaymentMode.CASH
    ) : VoiceAction

    data class DeleteBill(
        val billRef: String,
        val resolvedBillId: String = "",
        val resolvedLabel: String = "",
        val resolvedAmount: Double = 0.0
    ) : VoiceAction

    data class HoldBill(
        val holdTag: String,
        val customerName: String = "",
        val customerPhone: String = "",
        val items: List<VoiceParsedLineItem>,
        val discountPercent: Double = 0.0,
        val notes: String = ""
    ) : VoiceAction

    data class ResumeHeldBill(
        val billRefOrTag: String,
        val resolvedBillId: String = "",
        val resolvedLabel: String = ""
    ) : VoiceAction

    data class FinalizeHeldBill(
        val billRefOrTag: String,
        val resolvedBillId: String = "",
        val resolvedLabel: String = "",
        val resolvedAmount: Double = 0.0,
        val targetStatus: BillStatus = BillStatus.PAID,
        val paymentMode: PaymentMode = PaymentMode.CASH,
        val recordToKhata: Boolean = false
    ) : VoiceAction

    data class PrintBill(
        val billRef: String,
        val resolvedBillId: String = "",
        val resolvedLabel: String = ""
    ) : VoiceAction

    // Khata & WhatsApp Reminders
    data class RecordKhataPayment(
        val customerName: String,
        val resolvedCustomerId: String = "",
        val resolvedCustomerName: String = "",
        val amount: Double,
        val paymentMode: PaymentMode = PaymentMode.CASH,
        val note: String = ""
    ) : VoiceAction

    data class RecordKhataCredit(
        val customerName: String,
        val resolvedCustomerId: String = "",
        val resolvedCustomerName: String = "",
        val amount: Double,
        val note: String = ""
    ) : VoiceAction

    data class SettleKhataAccount(
        val customerName: String,
        val resolvedCustomerId: String = "",
        val resolvedCustomerName: String = "",
        val resolvedBalance: Double = 0.0,
        val paymentMode: PaymentMode = PaymentMode.CASH
    ) : VoiceAction

    data class QueryKhataBalance(
        val customerName: String
    ) : VoiceAction

    data class SendWhatsAppReminder(
        val customerName: String,
        val resolvedCustomerId: String = "",
        val resolvedCustomerName: String = "",
        val resolvedBalance: Double = 0.0,
        val customNote: String = ""
    ) : VoiceAction

    data class DeleteKhataAccount(
        val customerName: String,
        val resolvedCustomerId: String = "",
        val resolvedCustomerName: String = "",
        val resolvedBalance: Double = 0.0
    ) : VoiceAction

    // Inventory, Purchases & Debit Notes
    data class AddInventoryItem(
        val name: String,
        val unitPrice: Double,
        val costPrice: Double = 0.0,
        val quantity: Long = 0L,
        val unit: String = "pcs",
        val category: String = "General",
        val lowStockThreshold: Long = 5L
    ) : VoiceAction

    data class AdjustInventoryStock(
        val itemName: String,
        val resolvedItemId: String = "",
        val resolvedItemName: String = "",
        val currentQuantity: Long = 0L,
        val delta: Long? = null,
        val targetQuantity: Long? = null,
        val unit: String = "pcs"
    ) : VoiceAction

    data class DeleteInventoryItem(
        val itemName: String,
        val resolvedItemId: String = "",
        val resolvedItemName: String = ""
    ) : VoiceAction

    data class CreatePurchase(
        val supplierName: String,
        val supplierPhone: String = "",
        val items: List<VoiceParsedLineItem>,
        val paymentStatus: PurchasePaymentStatus = PurchasePaymentStatus.UNPAID,
        val paymentMode: PaymentMode = PaymentMode.CASH,
        val amountPaidNow: Double = 0.0,
        val notes: String = ""
    ) : VoiceAction

    data class RecordPurchasePayment(
        val purchaseRef: String,
        val resolvedPurchaseId: String = "",
        val resolvedLabel: String = "",
        val amount: Double,
        val paymentMode: PaymentMode = PaymentMode.CASH
    ) : VoiceAction

    data class CreatePurchaseReturn(
        val supplierName: String,
        val items: List<VoiceParsedLineItem>,
        val reason: PurchaseReturnReason = PurchaseReturnReason.DAMAGED,
        val notes: String = ""
    ) : VoiceAction

    data class UpdatePurchaseReturnStatus(
        val returnRef: String,
        val resolvedReturnId: String = "",
        val resolvedLabel: String = "",
        val newStatus: ReturnSettlementStatus = ReturnSettlementStatus.REFUNDED,
        val paymentMode: PaymentMode = PaymentMode.CASH
    ) : VoiceAction

    data class LogItemDemand(
        val itemName: String,
        val itemId: String = "",
        val requestedQty: Long = 1L,
        val customerName: String = "",
        val customerPhone: String = "",
        val priority: DemandPriority = DemandPriority.NORMAL,
        val notes: String = ""
    ) : VoiceAction

    data object QueryLowStock : VoiceAction

    // Control
    data object ConfirmPending : VoiceAction
    data object CancelPending : VoiceAction
    data class Clarify(val question: String) : VoiceAction
}

data class VoiceDisambiguationOption(
    val index: Int,
    val label: String,
    val subtitle: String = "",
    val action: VoiceAction
)

data class PendingVoiceConfirmation(
    val action: VoiceAction,
    val title: String,
    val summaryLines: List<String>,
    val spokenPrompt: String,
    val isDestructive: Boolean = false,
    val confirmLabel: String = "Confirm"
)

data class VoiceIntentResult(
    val action: VoiceAction,
    val spokenReply: String = ""
)

sealed interface VoiceUiState {
    data object Idle : VoiceUiState
    data class Listening(
        val partialTranscript: String = "",
        val rmsLevel: Float = 0f
    ) : VoiceUiState
    data class Processing(val transcript: String) : VoiceUiState
    data class Disambiguating(
        val prompt: String,
        val options: List<VoiceDisambiguationOption>
    ) : VoiceUiState
    data class AwaitingConfirmation(
        val confirmation: PendingVoiceConfirmation
    ) : VoiceUiState
    data class Speaking(val message: String) : VoiceUiState
    data class Error(
        val message: String,
        val recoverable: Boolean = true
    ) : VoiceUiState
}
