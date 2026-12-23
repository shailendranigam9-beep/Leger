package com.example.ai

import android.util.Log
import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.util.formatCurrency
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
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
import java.util.Locale

private const val TAG = "LedgerAiRepo"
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

data class AiHealthReport(
    val status: String,
    val headline: String,
    val estimatedRestockCost: String,
    val priorityActions: List<String>
)

data class ParsedVoiceBill(
    val customerName: String,
    val customerPhone: String,
    val status: BillStatus,
    val discountPercent: Double,
    val notes: String,
    val items: List<BillLineItem>,
    val transcript: String
)

class LedgerAiRepository {

    private val systemPrompt = content {
        text(
            "You are Ledgerly's concise retail billing and inventory advisor. " +
                "Help small business owners analyze their stock, spot low-margin items, plan restocks, " +
                "and draft polite payment reminder messages. " +
                "Always ground answers strictly in the live store snapshot provided. " +
                "Keep replies practical, brief, and clearly structured without markdown tables."
        )
    }

    private fun createChatModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryChatModel by lazy {
        createChatModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackChatModel by lazy {
        createChatModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val healthCheckSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "status" to Schema.enumeration(
                    values = listOf("Strong", "Steady", "Needs Attention"),
                    description = "Overall business stock and billing health status"
                ),
                "headline" to Schema.string(
                    description = "Short single-sentence summary of the store's current state"
                ),
                "estimatedRestockCost" to Schema.string(
                    description = "Formatted estimated cost to restock urgent items or N/A"
                ),
                "priorityActions" to Schema.array(
                    items = Schema.string(description = "A concrete, actionable step under 120 characters"),
                    description = "3 to 4 prioritized actions the owner should take next"
                )
            )
        )
    }

    private fun createHealthModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = healthCheckSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryHealthModel by lazy {
        createHealthModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackHealthModel by lazy {
        createHealthModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

    private val voiceBillSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "customerName" to Schema.string(
                    description = "Customer name mentioned in the order, or 'Walk-in Customer' if not stated"
                ),
                "customerPhone" to Schema.string(
                    description = "Customer phone number if mentioned, otherwise empty string"
                ),
                "status" to Schema.enumeration(
                    values = listOf("DRAFT", "PENDING", "PAID"),
                    description = "Use PAID if paid/cash/UPI/received mentioned, DRAFT if draft/quote, else PENDING"
                ),
                "discountPercent" to Schema.double(
                    description = "Discount percentage from 0 to 100 if mentioned, else 0"
                ),
                "notes" to Schema.string(
                    description = "Payment method or short order note if mentioned, else empty string"
                ),
                "items" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "inventoryItemId" to Schema.string(
                                description = "Exact id from the inventory catalog if matched, otherwise empty string"
                            ),
                            "name" to Schema.string(
                                description = "Product name (use exact catalog name when matched)"
                            ),
                            "quantity" to Schema.integer(
                                description = "Quantity ordered (at least 1)"
                            ),
                            "unitPrice" to Schema.double(
                                description = "Unit selling price (use catalog price when matched unless overridden by voice)"
                            )
                        )
                    ),
                    description = "Line items extracted from the spoken order"
                )
            )
        )
    }

    private fun createVoiceBillModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You extract structured retail invoices from spoken orders in English, Hindi, or Hinglish. " +
                        "Match spoken product names to the provided inventory catalog whenever reasonably close, " +
                        "reusing the exact inventoryItemId, name, and unitPrice unless the speaker states a different price. " +
                        "For items not in the catalog, leave inventoryItemId empty and extract the spoken name and price (0 if not given). " +
                        "Handle Hindi number words like ek=1, do=2, teen=3, char=4, paanch=5, chhe=6, saat=7, aath=8, nau=9, das=10. " +
                        "Never invent items that were not mentioned."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = voiceBillSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryVoiceBillModel by lazy {
        createVoiceBillModel(PRIMARY_MODEL, ThinkingLevel.LOW)
    }

    private val fallbackVoiceBillModel by lazy {
        createVoiceBillModel(FALLBACK_MODEL, ThinkingLevel.MINIMAL)
    }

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

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    fun buildStoreSnapshot(
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        bills: List<Bill>
    ): String {
        val currency = settings.currencySymbol
        val paidRevenue = bills.filter { it.billStatus == BillStatus.PAID }.sumOf { it.total }
        val pendingBills = bills.filter { it.billStatus == BillStatus.PENDING }
        val pendingTotal = pendingBills.sumOf { it.total }
        val lowItems = inventory.filter { it.isOutOfStock || it.isLowStock }
        val totalStockValue = inventory.sumOf { it.stockValue }

        return buildString {
            appendLine("Store: ${settings.businessName}")
            appendLine("Currency: $currency | Default Tax: ${settings.defaultTaxRate}%")
            appendLine("Paid Revenue: ${formatCurrency(paidRevenue, currency)}")
            appendLine("Pending Invoices: ${pendingBills.size} totaling ${formatCurrency(pendingTotal, currency)}")
            appendLine("Inventory: ${inventory.size} SKUs worth ${formatCurrency(totalStockValue, currency)} at retail")
            appendLine("Low/Out of Stock Count: ${lowItems.size}")

            if (inventory.isNotEmpty()) {
                appendLine("Top Inventory Sample (max 25):")
                inventory.take(25).forEach { item ->
                    val margin = String.format(Locale.getDefault(), "%.0f%%", item.profitMarginPercent)
                    appendLine(
                        "- ${item.name} (${item.category}): qty=${item.quantity} ${item.unit}, " +
                            "lowAt=${item.lowStockThreshold}, sell=${formatCurrency(item.unitPrice, currency)}, " +
                            "cost=${formatCurrency(item.costPrice, currency)}, margin=$margin"
                    )
                }
            } else {
                appendLine("Inventory is currently empty.")
            }

            if (bills.isNotEmpty()) {
                appendLine("Recent Bills (max 15):")
                bills.take(15).forEach { bill ->
                    appendLine(
                        "- ${bill.invoiceNumber} | ${bill.customerName} | ${bill.status} | " +
                            "total=${formatCurrency(bill.total, currency)} | items=${bill.items.size}"
                    )
                }
            } else {
                appendLine("No bills created yet.")
            }
        }
    }

    suspend fun streamChatReply(
        history: List<Content>,
        userQuestion: String,
        storeSnapshot: String,
        onPartialText: (String) -> Unit
    ): String {
        ensureFirebaseAiAvailable()
        val groundedMessage = buildString {
            appendLine("[Current Store Snapshot]")
            appendLine(storeSnapshot)
            appendLine()
            appendLine("[Owner Request]")
            append(userQuestion)
        }

        return runWithFallback(
            primary = primaryChatModel,
            fallback = fallbackChatModel
        ) { model ->
            val chat = model.startChat(history = history)
            val buffer = StringBuilder()
            chat.sendMessageStream(groundedMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialText(buffer.toString())
                }
            }
            buffer.toString()
        }
    }

    suspend fun generateHealthReport(storeSnapshot: String): AiHealthReport {
        ensureFirebaseAiAvailable()
        val prompt = buildString {
            appendLine("Review this store snapshot and return a concise health check.")
            appendLine("Estimate restock cost for out-of-stock and low-stock SKUs (using cost * units needed to reach 2x threshold), or 'N/A' if none.")
            appendLine()
            append(storeSnapshot)
        }

        val jsonString = runWithFallback(
            primary = primaryHealthModel,
            fallback = fallbackHealthModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Model returned an empty health check response.")
        }

        val json = JSONObject(jsonString)
        val status = json.optString("status", "Steady")
        val headline = json.optString("headline", "Your store data has been reviewed.")
        val restockCost = json.optString("estimatedRestockCost", "N/A")
        val actionsArray = json.optJSONArray("priorityActions")
        val actions = if (actionsArray != null) {
            (0 until actionsArray.length()).mapNotNull { i ->
                actionsArray.optString(i).takeIf { it.isNotBlank() }
            }
        } else {
            emptyList()
        }

        return AiHealthReport(
            status = status,
            headline = headline,
            estimatedRestockCost = restockCost,
            priorityActions = actions
        )
    }

    suspend fun parseVoiceOrderToBill(
        transcript: String,
        settings: BusinessSettings,
        inventory: List<InventoryItem>
    ): ParsedVoiceBill {
        ensureFirebaseAiAvailable()
        val catalogText = if (inventory.isEmpty()) {
            "(Catalog is currently empty; create custom line items with empty inventoryItemId.)"
        } else {
            buildString {
                inventory.take(80).forEach { item ->
                    appendLine(
                        "id=${item.id} | name=${item.name} | sku=${item.sku} | " +
                            "price=${item.unitPrice} | unit=${item.unit} | stock=${item.quantity}"
                    )
                }
            }
        }

        val prompt = buildString {
            appendLine("Currency: ${settings.currencySymbol}")
            appendLine("[Inventory Catalog]")
            appendLine(catalogText)
            appendLine()
            appendLine("[Spoken Order Transcript]")
            append(transcript.trim())
        }

        val jsonString = runWithFallback(
            primary = primaryVoiceBillModel,
            fallback = fallbackVoiceBillModel
        ) { model ->
            val buffer = StringBuilder()
            model.generateContentStream(prompt).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }

        if (jsonString.isBlank()) {
            throw IllegalStateException("Could not parse spoken order. Please try speaking again.")
        }

        val json = JSONObject(jsonString)
        val inventoryById = inventory.associateBy { it.id }

        val customerName = json.optString("customerName", "Walk-in Customer")
            .trim()
            .ifEmpty { "Walk-in Customer" }
            .take(100)
        val customerPhone = json.optString("customerPhone", "").trim().take(30)
        val status = BillStatus.fromRaw(json.optString("status", BillStatus.PENDING.name))
        val discountPercent = json.optDouble("discountPercent", 0.0)
            .let { if (it.isNaN()) 0.0 else it }
            .coerceIn(0.0, 100.0)
        val notes = json.optString("notes", "").trim().take(300)

        val itemsArray = json.optJSONArray("items")
        val parsedItems = mutableListOf<BillLineItem>()
        if (itemsArray != null) {
            for (i in 0 until itemsArray.length()) {
                val obj = itemsArray.optJSONObject(i) ?: continue
                val rawId = obj.optString("inventoryItemId", "").trim()
                val matchedInv = if (rawId.isNotBlank()) inventoryById[rawId] else null
                val name = obj.optString("name", matchedInv?.name ?: "")
                    .trim()
                    .ifEmpty { matchedInv?.name ?: "" }
                    .take(100)
                if (name.isEmpty()) continue
                val qty = obj.optLong("quantity", 1L).coerceAtLeast(1L)
                val rawPrice = obj.optDouble("unitPrice", matchedInv?.unitPrice ?: 0.0)
                val unitPrice = if (rawPrice.isNaN() || rawPrice < 0.0) {
                    matchedInv?.unitPrice ?: 0.0
                } else {
                    rawPrice
                }
                parsedItems.add(
                    BillLineItem(
                        itemId = matchedInv?.id ?: "",
                        name = matchedInv?.name?.takeIf { rawPrice <= 0.0 || name.equals(it, true) } ?: name,
                        quantity = qty,
                        unitPrice = unitPrice
                    )
                )
                if (parsedItems.size >= 50) break
            }
        }

        if (parsedItems.isEmpty()) {
            throw IllegalStateException("No items detected in the spoken order. Try saying quantity, item name, and price.")
        }

        return ParsedVoiceBill(
            customerName = customerName,
            customerPhone = customerPhone,
            status = status,
            discountPercent = discountPercent,
            notes = notes,
            items = parsedItems,
            transcript = transcript.trim()
        )
    }
}
