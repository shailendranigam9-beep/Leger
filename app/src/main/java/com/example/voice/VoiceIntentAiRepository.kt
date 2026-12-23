package com.example.voice

import android.util.Log
import com.example.ai.ensureFirebaseAiAvailable
import com.example.data.Bill
import com.example.ai.ensureFirebaseAiAvailable
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.DemandPriority
import com.example.data.InventoryItem
import com.example.data.KhataAccount
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchasePaymentStatus
import com.example.data.PurchaseReturn
import com.example.data.PurchaseReturnReason
import com.example.data.ReturnSettlementStatus
import com.example.ui.AppDestination
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout
import org.json.JSONObject

private const val TAG = "VoiceIntentAiRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

private val INTENT_VALUES = listOf(
    "NAVIGATE_OVERVIEW",
    "NAVIGATE_INVENTORY",
    "NAVIGATE_BILLING",
    "NAVIGATE_CALCULATOR",
    "OPEN_DAY_BOOK",
    "OPEN_PRINTER_SETUP",
    "OPEN_SETTINGS",
    "OPEN_HELD_BILLS",
    "OPEN_KHATA",
    "OPEN_PURCHASES",
    "OPEN_PURCHASE_RETURNS",
    "OPEN_PURCHASE_ORDERS",
    "OPEN_AUTO_PO",
    "OPEN_ITEM_DEMAND",
    "GO_BACK",
    "STOP_HANDS_FREE",
    "CREATE_BILL",
    "MARK_BILL_PAID",
    "DELETE_BILL",
    "HOLD_BILL",
    "RESUME_HELD_BILL",
    "FINALIZE_HELD_BILL",
    "PRINT_BILL",
    "RECORD_KHATA_PAYMENT",
    "RECORD_KHATA_CREDIT",
    "SETTLE_KHATA_ACCOUNT",
    "QUERY_KHATA_BALANCE",
    "SEND_WHATSAPP_REMINDER",
    "DELETE_KHATA_ACCOUNT",
    "ADD_INVENTORY_ITEM",
    "ADJUST_INVENTORY_STOCK",
    "DELETE_INVENTORY_ITEM",
    "CREATE_PURCHASE",
    "RECORD_PURCHASE_PAYMENT",
    "CREATE_PURCHASE_RETURN",
    "UPDATE_PURCHASE_RETURN_STATUS",
    "LOG_ITEM_DEMAND",
    "QUERY_LOW_STOCK",
    "CLARIFY"
)

class VoiceIntentAiRepository {

    private val intentSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "intent" to Schema.enumeration(
                    values = INTENT_VALUES,
                    description = "Exact action intent matching the user's spoken command"
                ),
                "spokenReply" to Schema.string(
                    description = "Short natural reply or clarifying question in Hinglish/Hindi or English matching the user's language"
                ),
                "targetRef" to Schema.string(
                    description = "Invoice number, hold tag, PO/return ref, customer name, supplier name, or item name when referencing an existing record"
                ),
                "customerName" to Schema.string(
                    description = "Customer name if mentioned, else empty string"
                ),
                "customerPhone" to Schema.string(
                    description = "Phone number if mentioned, else empty string"
                ),
                "supplierName" to Schema.string(
                    description = "Supplier name for purchase or debit note if mentioned, else empty string"
                ),
                "holdTag" to Schema.string(
                    description = "Tag/table label for HOLD_BILL e.g. 'Table 2' or 'Red Shirt'"
                ),
                "billStatus" to Schema.enumeration(
                    values = listOf("PAID", "PENDING", "DRAFT"),
                    description = "Bill status: PAID if paid/cash/UPI/card, DRAFT if held/parked, else PENDING"
                ),
                "paymentMode" to Schema.enumeration(
                    values = listOf("CASH", "UPI", "CARD"),
                    description = "Payment mode mentioned (UPI/GPay/PhonePe -> UPI, Card -> CARD, else CASH)"
                ),
                "purchaseStatus" to Schema.enumeration(
                    values = listOf("PAID", "PARTIAL", "UNPAID"),
                    description = "Purchase payment status"
                ),
                "returnReason" to Schema.enumeration(
                    values = listOf("DAMAGED", "EXPIRED", "UNSOLD", "WRONG_ITEM", "OTHER"),
                    description = "Reason for purchase return / debit note"
                ),
                "returnStatus" to Schema.enumeration(
                    values = listOf("PENDING_CREDIT", "ADJUSTED", "REFUNDED"),
                    description = "Settlement status for debit note update"
                ),
                "recordToKhata" to Schema.boolean(
                    description = "True if bill should be recorded on customer Khata credit"
                ),
                "amount" to Schema.double(
                    description = "Primary currency amount (Khata payment/credit, purchase payment, partial paid, or new item selling price)"
                ),
                "costPrice" to Schema.double(
                    description = "Cost price for ADD_INVENTORY_ITEM if mentioned, else 0"
                ),
                "discountPercent" to Schema.double(
                    description = "Discount percentage 0..100 if mentioned, else 0"
                ),
                "quantityDelta" to Schema.integer(
                    description = "Signed stock delta for ADJUST_INVENTORY_STOCK (positive to add, negative to reduce), 0 if using targetQuantity"
                ),
                "targetQuantity" to Schema.integer(
                    description = "Exact new stock quantity for ADJUST_INVENTORY_STOCK when user says 'set stock to X', else -1"
                ),
                "unit" to Schema.string(
                    description = "Unit like pcs, kg, packet, litre, bottle; default 'pcs'"
                ),
                "category" to Schema.string(
                    description = "Category for ADD_INVENTORY_ITEM; default 'General'"
                ),
                "notes" to Schema.string(
                    description = "Short note/reason if stated, else empty string"
                ),
                "demandPriority" to Schema.enumeration(
                    values = listOf("NORMAL", "HIGH"),
                    description = "Priority for LOG_ITEM_DEMAND: HIGH if urgent/asap/zaroori, else NORMAL"
                ),
                "items" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "itemId" to Schema.string(
                                description = "Exact inventory item id if matched from catalog, else empty string"
                            ),
                            "name" to Schema.string(
                                description = "Item name (use exact catalog name when matched)"
                            ),
                            "quantity" to Schema.integer(
                                description = "Quantity >= 1"
                            ),
                            "unitPrice" to Schema.double(
                                description = "Unit selling price (bills) or unit cost (purchases/returns). 0 if not mentioned."
                            ),
                            "explicitPrice" to Schema.boolean(
                                description = "True only if speaker explicitly stated a price/cost for this item"
                            )
                        )
                    ),
                    description = "Line items for CREATE_BILL, HOLD_BILL, CREATE_PURCHASE, or CREATE_PURCHASE_RETURN"
                )
            ),
            optionalProperties = listOf(
                "customerName", "customerPhone", "supplierName", "holdTag",
                "billStatus", "paymentMode", "purchaseStatus", "returnReason",
                "returnStatus", "recordToKhata", "amount", "costPrice",
                "discountPercent", "quantityDelta", "targetQuantity", "unit",
                "category", "notes", "demandPriority", "items", "targetRef"
            )
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are the voice command router for Ledgerly, an Indian retail billing, inventory, Khata, purchase, and debit note app. " +
                        "Convert Hindi, Hinglish, or English speech into one structured intent JSON object grounded strictly in the provided store snapshot. " +
                        "Rules:\n" +
                        "1. Understand Hindi number words: ek=1, do=2, teen=3, char=4, paanch=5, chhe=6, saat=7, aath=8, nau=9, das=10, bees=20, pachaas=50, sau=100, hazaar=1000.\n" +
                        "2. Match products/customers/suppliers/bills/held bills against the snapshot whenever reasonably close, preserving exact itemId and name.\n" +
                        "3. 'last bill print karo' -> PRINT_BILL with targetRef='LATEST'.\n" +
                        "4. If user mentions UPI/GPay/PhonePe/Paytm/online -> paymentMode=UPI; card -> CARD; else CASH.\n" +
                        "5. 'udhaar/khata pe bill banao' -> CREATE_BILL with recordToKhata=true and billStatus=PENDING.\n" +
                        "6. If user asks to delete a bill, khata, or item -> use the exact DELETE_* intent; do NOT execute anything yourself.\n" +
                        "7. If a required field is genuinely missing (e.g. Khata payment with no amount, or bill with no items), return intent='CLARIFY' with a short friendly spokenReply asking for the missing detail.\n" +
                        "8. Match reply language naturally: Hindi/Hinglish input -> concise Hinglish spokenReply; English input -> concise English spokenReply.\n" +
                        "9. Never invent items, prices, customers, or IDs not mentioned or present in the snapshot.\n" +
                        "10. 'Sharma ji ke liye 2 kg sugar demand mein likho' or 'customer wants 5 milk note it' -> LOG_ITEM_DEMAND with item name, quantity, customerName, demandPriority."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = intentSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy { createModel(PRIMARY_MODEL, ThinkingLevel.LOW) }
    private val fallbackModel by lazy { createModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL) }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary voice intent model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary voice intent model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun parseVoiceCommand(
        transcript: String,
        screenContext: VoiceScreenContext,
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        bills: List<Bill>,
        khataAccounts: List<KhataAccount>,
        purchases: List<Purchase>,
        purchaseReturns: List<PurchaseReturn>,
        preferredLocale: VoiceLocaleOption
    ): VoiceIntentResult {
        ensureFirebaseAiAvailable()
        val snapshot = buildCompactContext(
            screenContext = screenContext,
            settings = settings,
            inventory = inventory,
            bills = bills,
            khataAccounts = khataAccounts,
            purchases = purchases,
            purchaseReturns = purchaseReturns,
            preferredLocale = preferredLocale
        )

        val prompt = buildString {
            appendLine(snapshot)
            appendLine()
            appendLine("[Spoken Command]")
            append(transcript.trim())
        }

        val jsonString = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Voice AI returned an empty response. Please try again.")
        }

        val json = JSONObject(jsonString)
        return decodeIntentJson(json, inventory)
    }

    private fun buildCompactContext(
        screenContext: VoiceScreenContext,
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        bills: List<Bill>,
        khataAccounts: List<KhataAccount>,
        purchases: List<Purchase>,
        purchaseReturns: List<PurchaseReturn>,
        preferredLocale: VoiceLocaleOption
    ): String = buildString {
        appendLine("Current Screen: ${screenContext.label}")
        appendLine("Preferred Language: ${preferredLocale.shortLabel} (${preferredLocale.languageTag})")
        appendLine("Store: ${settings.businessName} | Currency: ${settings.currencySymbol} | Tax: ${settings.defaultTaxRate}%")

        if (inventory.isNotEmpty()) {
            appendLine("[Inventory (${inventory.size} items, showing up to 60)]")
            inventory.take(60).forEach { item ->
                appendLine("id=${item.id} | name=${item.name} | qty=${item.quantity} ${item.unit} | sell=${item.unitPrice} | cost=${item.costPrice}")
            }
        }

        if (khataAccounts.isNotEmpty()) {
            appendLine("[Khata Accounts (${khataAccounts.size}, showing up to 40)]")
            khataAccounts.take(40).forEach { acct ->
                appendLine("name=${acct.customerName} | due=${acct.currentBalance}")
            }
        }

        val heldBills = bills.filter { it.isHeld }
        if (heldBills.isNotEmpty()) {
            appendLine("[Held Bills]")
            heldBills.take(15).forEach { b ->
                appendLine("inv=${b.invoiceNumber} | tag=${b.holdTag} | customer=${b.customerName} | total=${b.total}")
            }
        }

        val activeBills = bills.filterNot { it.isHeld }
        if (activeBills.isNotEmpty()) {
            appendLine("[Recent Bills]")
            activeBills.take(15).forEach { b ->
                appendLine("inv=${b.invoiceNumber} | customer=${b.customerName} | status=${b.status} | total=${b.total}")
            }
        }

        if (purchases.isNotEmpty()) {
            appendLine("[Recent Purchases]")
            purchases.take(12).forEach { p ->
                appendLine("inv=${p.invoiceNumber} | supplier=${p.supplierName} | status=${p.paymentStatus} | due=${p.balanceDue} | total=${p.total}")
            }
        }

        if (purchaseReturns.isNotEmpty()) {
            appendLine("[Recent Debit Notes]")
            purchaseReturns.take(10).forEach { r ->
                appendLine("ref=${r.returnNumber} | supplier=${r.supplierName} | status=${r.settlementStatus} | total=${r.total}")
            }
        }
    }

    private fun decodeIntentJson(json: JSONObject, inventory: List<InventoryItem>): VoiceIntentResult {
        val intent = json.optString("intent", "CLARIFY").trim()
        val spokenReply = json.optString("spokenReply", "").trim()
        val targetRef = json.optString("targetRef", "").trim()
        val customerName = json.optString("customerName", "").trim().ifEmpty { targetRef }
        val customerPhone = json.optString("customerPhone", "").trim().take(30)
        val supplierName = json.optString("supplierName", "").trim().ifEmpty { targetRef }
        val holdTag = json.optString("holdTag", "").trim()
        val billStatus = BillStatus.fromRaw(json.optString("billStatus", BillStatus.PENDING.name))
        val paymentMode = PaymentMode.fromRaw(json.optString("paymentMode", PaymentMode.CASH.name))
        val purchaseStatus = PurchasePaymentStatus.fromRaw(json.optString("purchaseStatus", PurchasePaymentStatus.UNPAID.name))
        val returnReason = PurchaseReturnReason.fromRaw(json.optString("returnReason", PurchaseReturnReason.DAMAGED.name))
        val returnStatus = ReturnSettlementStatus.fromRaw(json.optString("returnStatus", ReturnSettlementStatus.REFUNDED.name))
        val recordToKhata = json.optBoolean("recordToKhata", false)
        val amount = json.optDouble("amount", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
        val costPrice = json.optDouble("costPrice", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
        val discountPercent = json.optDouble("discountPercent", 0.0).let { if (it.isNaN()) 0.0 else it }.coerceIn(0.0, 100.0)
        val qtyDelta = json.optLong("quantityDelta", 0L)
        val targetQtyRaw = json.optLong("targetQuantity", -1L)
        val unit = json.optString("unit", "pcs").trim().ifEmpty { "pcs" }.take(20)
        val category = json.optString("category", "General").trim().ifEmpty { "General" }.take(40)
        val notes = json.optString("notes", "").trim().take(300)

        val invById = inventory.associateBy { it.id }
        val parsedItems = mutableListOf<VoiceParsedLineItem>()
        val itemsArr = json.optJSONArray("items")
        if (itemsArr != null) {
            for (i in 0 until itemsArr.length()) {
                val obj = itemsArr.optJSONObject(i) ?: continue
                val rawId = obj.optString("itemId", "").trim()
                val inv = if (rawId.isNotBlank()) invById[rawId] else null
                val name = obj.optString("name", inv?.name ?: "").trim().ifEmpty { inv?.name ?: "" }.take(100)
                if (name.isEmpty()) continue
                val qty = obj.optLong("quantity", 1L).coerceAtLeast(1L)
                val rawPrice = obj.optDouble("unitPrice", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
                val explicitPrice = obj.optBoolean("explicitPrice", rawPrice > 0.0)
                parsedItems.add(
                    VoiceParsedLineItem(
                        itemId = inv?.id ?: "",
                        name = inv?.name?.takeIf { !explicitPrice || name.equals(it, true) } ?: name,
                        quantity = qty,
                        unitPrice = rawPrice,
                        isExplicitPrice = explicitPrice
                    )
                )
                if (parsedItems.size >= 40) break
            }
        }

        val action: VoiceAction = when (intent) {
            "NAVIGATE_OVERVIEW" -> VoiceAction.NavigateTo(AppDestination.OVERVIEW)
            "NAVIGATE_INVENTORY" -> VoiceAction.NavigateTo(AppDestination.INVENTORY)
            "NAVIGATE_BILLING" -> VoiceAction.NavigateTo(AppDestination.BILLING)
            "NAVIGATE_CALCULATOR" -> VoiceAction.NavigateTo(AppDestination.CALCULATOR)
            "OPEN_DAY_BOOK" -> VoiceAction.OpenDayBook
            "OPEN_PRINTER_SETUP" -> VoiceAction.OpenPrinterSetup
            "OPEN_SETTINGS" -> VoiceAction.OpenSettings
            "OPEN_HELD_BILLS" -> VoiceAction.OpenHeldBillsTab
            "OPEN_KHATA" -> VoiceAction.OpenKhataTab
            "OPEN_PURCHASES" -> VoiceAction.OpenPurchasesTab
            "OPEN_PURCHASE_RETURNS" -> VoiceAction.OpenPurchaseReturnsTab
            "OPEN_PURCHASE_ORDERS" -> VoiceAction.OpenPurchaseOrdersTab
            "OPEN_AUTO_PO" -> VoiceAction.OpenAutoPoGenerator
            "OPEN_ITEM_DEMAND" -> VoiceAction.OpenItemDemand
            "GO_BACK" -> VoiceAction.GoBack
            "STOP_HANDS_FREE" -> VoiceAction.StopHandsFree
            "QUERY_LOW_STOCK" -> VoiceAction.QueryLowStock

            "CREATE_BILL" -> if (parsedItems.isEmpty()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Kaun se items aur quantity ka bill banana hai?" })
            } else {
                VoiceAction.CreateBill(
                    customerName = customerName.ifBlank { "Walk-in Customer" },
                    customerPhone = customerPhone,
                    items = parsedItems,
                    status = if (recordToKhata) BillStatus.PENDING else billStatus,
                    paymentMode = paymentMode,
                    discountPercent = discountPercent,
                    recordToKhata = recordToKhata,
                    notes = notes
                )
            }

            "MARK_BILL_PAID" -> VoiceAction.MarkBillPaid(
                billRef = targetRef.ifBlank { customerName.ifBlank { "LATEST" } },
                paymentMode = paymentMode
            )

            "DELETE_BILL" -> if (targetRef.isBlank() && customerName.isBlank()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Kaun sa bill delete karna hai?" })
            } else {
                VoiceAction.DeleteBill(billRef = targetRef.ifBlank { customerName })
            }

            "HOLD_BILL" -> if (parsedItems.isEmpty()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Hold karne wale bill ke items batayein." })
            } else {
                VoiceAction.HoldBill(
                    holdTag = holdTag.ifBlank { customerName.ifBlank { "Hold Bill" } },
                    customerName = customerName,
                    customerPhone = customerPhone,
                    items = parsedItems,
                    discountPercent = discountPercent,
                    notes = notes
                )
            }

            "RESUME_HELD_BILL" -> VoiceAction.ResumeHeldBill(
                billRefOrTag = holdTag.ifBlank { targetRef.ifBlank { customerName } }
            )

            "FINALIZE_HELD_BILL" -> VoiceAction.FinalizeHeldBill(
                billRefOrTag = holdTag.ifBlank { targetRef.ifBlank { customerName } },
                targetStatus = if (recordToKhata) BillStatus.PENDING else BillStatus.PAID,
                paymentMode = paymentMode,
                recordToKhata = recordToKhata
            )

            "PRINT_BILL" -> VoiceAction.PrintBill(
                billRef = targetRef.ifBlank { customerName.ifBlank { "LATEST" } }
            )

            "RECORD_KHATA_PAYMENT" -> when {
                customerName.isBlank() -> VoiceAction.Clarify(spokenReply.ifBlank { "Kis customer se payment mila?" })
                amount <= 0.0 -> VoiceAction.Clarify(spokenReply.ifBlank { "$customerName se kitne rupaye mile?" })
                else -> VoiceAction.RecordKhataPayment(
                    customerName = customerName,
                    amount = amount,
                    paymentMode = paymentMode,
                    note = notes
                )
            }

            "RECORD_KHATA_CREDIT" -> when {
                customerName.isBlank() -> VoiceAction.Clarify(spokenReply.ifBlank { "Kis customer ke khate mein udhaar likhna hai?" })
                amount <= 0.0 -> VoiceAction.Clarify(spokenReply.ifBlank { "$customerName ke khate mein kitna udhaar likhna hai?" })
                else -> VoiceAction.RecordKhataCredit(
                    customerName = customerName,
                    amount = amount,
                    note = notes
                )
            }

            "SETTLE_KHATA_ACCOUNT" -> if (customerName.isBlank()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Kis customer ka khata settle karna hai?" })
            } else {
                VoiceAction.SettleKhataAccount(
                    customerName = customerName,
                    paymentMode = paymentMode
                )
            }

            "QUERY_KHATA_BALANCE" -> if (customerName.isBlank()) {
                VoiceAction.OpenKhataTab
            } else {
                VoiceAction.QueryKhataBalance(customerName = customerName)
            }

            "SEND_WHATSAPP_REMINDER" -> if (customerName.isBlank()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Kis customer ko WhatsApp reminder bhejna hai?" })
            } else {
                VoiceAction.SendWhatsAppReminder(
                    customerName = customerName,
                    customNote = notes
                )
            }

            "DELETE_KHATA_ACCOUNT" -> if (customerName.isBlank()) {
                VoiceAction.Clarify(spokenReply.ifBlank { "Kis customer ka khata delete karna hai?" })
            } else {
                VoiceAction.DeleteKhataAccount(customerName = customerName)
            }

            "ADD_INVENTORY_ITEM" -> {
                val itemName = parsedItems.firstOrNull()?.name ?: targetRef
                if (itemName.isBlank()) {
                    VoiceAction.Clarify(spokenReply.ifBlank { "Naye item ka naam aur price batayein." })
                } else {
                    val qty = if (targetQtyRaw >= 0L) targetQtyRaw else qtyDelta.coerceAtLeast(0L)
                    VoiceAction.AddInventoryItem(
                        name = itemName,
                        unitPrice = amount.takeIf { it > 0.0 } ?: parsedItems.firstOrNull()?.unitPrice ?: 0.0,
                        costPrice = costPrice,
                        quantity = qty.takeIf { it > 0L } ?: parsedItems.firstOrNull()?.quantity ?: 0L,
                        unit = unit,
                        category = category
                    )
                }
            }

            "ADJUST_INVENTORY_STOCK" -> {
                val itemName = targetRef.ifBlank { parsedItems.firstOrNull()?.name.orEmpty() }
                if (itemName.isBlank()) {
                    VoiceAction.Clarify(spokenReply.ifBlank { "Kis item ka stock update karna hai?" })
                } else {
                    VoiceAction.AdjustInventoryStock(
                        itemName = itemName,
                        delta = if (targetQtyRaw >= 0L) null else qtyDelta.takeIf { it != 0L } ?: parsedItems.firstOrNull()?.quantity,
                        targetQuantity = targetQtyRaw.takeIf { it >= 0L },
                        unit = unit
                    )
                }
            }

            "DELETE_INVENTORY_ITEM" -> {
                val itemName = targetRef.ifBlank { parsedItems.firstOrNull()?.name.orEmpty() }
                if (itemName.isBlank()) {
                    VoiceAction.Clarify(spokenReply.ifBlank { "Kaun sa item delete karna hai?" })
                } else {
                    VoiceAction.DeleteInventoryItem(itemName = itemName)
                }
            }

            "CREATE_PURCHASE" -> when {
                supplierName.isBlank() -> VoiceAction.Clarify(spokenReply.ifBlank { "Supplier ka naam batayein." })
                parsedItems.isEmpty() -> VoiceAction.Clarify(spokenReply.ifBlank { "Kharide gaye items aur rate batayein." })
                else -> VoiceAction.CreatePurchase(
                    supplierName = supplierName,
                    items = parsedItems,
                    paymentStatus = purchaseStatus,
                    paymentMode = paymentMode,
                    amountPaidNow = if (purchaseStatus == PurchasePaymentStatus.PARTIAL) amount else 0.0,
                    notes = notes
                )
            }

            "RECORD_PURCHASE_PAYMENT" -> when {
                targetRef.isBlank() && supplierName.isBlank() -> VoiceAction.Clarify(spokenReply.ifBlank { "Kis supplier purchase ka payment karna hai?" })
                amount <= 0.0 -> VoiceAction.Clarify(spokenReply.ifBlank { "Kitna payment record karna hai?" })
                else -> VoiceAction.RecordPurchasePayment(
                    purchaseRef = targetRef.ifBlank { supplierName },
                    amount = amount,
                    paymentMode = paymentMode
                )
            }

            "CREATE_PURCHASE_RETURN" -> when {
                supplierName.isBlank() -> VoiceAction.Clarify(spokenReply.ifBlank { "Kis supplier ko return note banana hai?" })
                parsedItems.isEmpty() -> VoiceAction.Clarify(spokenReply.ifBlank { "Return karne wale items batayein." })
                else -> VoiceAction.CreatePurchaseReturn(
                    supplierName = supplierName,
                    items = parsedItems,
                    reason = returnReason,
                    notes = notes
                )
            }

            "UPDATE_PURCHASE_RETURN_STATUS" -> VoiceAction.UpdatePurchaseReturnStatus(
                returnRef = targetRef.ifBlank { supplierName },
                newStatus = returnStatus,
                paymentMode = paymentMode
            )

            "LOG_ITEM_DEMAND" -> {
                val firstLine = parsedItems.firstOrNull()
                val demandItemName = firstLine?.name?.takeIf { it.isNotBlank() } ?: targetRef
                if (demandItemName.isBlank()) {
                    VoiceAction.Clarify(spokenReply.ifBlank { "Kis item ki demand likhni hai?" })
                } else {
                    val qty = (firstLine?.quantity ?: qtyDelta.takeIf { it > 0L } ?: targetQtyRaw.takeIf { it > 0L } ?: 1L).coerceAtLeast(1L)
                    val priority = DemandPriority.fromRaw(json.optString("demandPriority", DemandPriority.NORMAL.name))
                    val rawCust = json.optString("customerName", "").trim()
                    VoiceAction.LogItemDemand(
                        itemName = demandItemName,
                        itemId = firstLine?.itemId.orEmpty(),
                        requestedQty = qty,
                        customerName = rawCust,
                        customerPhone = customerPhone,
                        priority = priority,
                        notes = notes
                    )
                }
            }

            else -> VoiceAction.Clarify(
                spokenReply.ifBlank { "Samajh nahi aaya. Kripya apna command dobara bolein." }
            )
        }

        return VoiceIntentResult(action = action, spokenReply = spokenReply)
    }
}
