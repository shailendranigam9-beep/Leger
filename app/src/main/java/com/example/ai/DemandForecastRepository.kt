package com.example.ai

import android.util.Log
import com.example.data.BusinessSettings
import com.example.data.ItemDemandRequest
import com.example.ui.screens.DemandMetric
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

private const val TAG = "DemandForecastRepo"
private const val PRIMARY_MODEL = "gemini-4-hydrogen"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val FORECAST_TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val FORECAST_NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val FORECAST_TRANSIENT_PHRASES = listOf(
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

data class DemandForecastRecommendation(
    val itemId: String,
    val itemName: String,
    val recommendedOrderQty: Long,
    val estimatedCost: Double,
    val urgency: String, // URGENT, HIGH, NORMAL
    val rationale: String
)

data class DemandForecastReport(
    val headline: String,
    val summary: String,
    val windowDays: Int,
    val estimatedTotalRestockCost: Double,
    val recommendations: List<DemandForecastRecommendation>,
    val slowMoverTip: String,
    val customerFollowUpTip: String
)

class DemandForecastRepository {

    private val forecastSchema by lazy {
        Schema.obj(
            properties = mapOf(
                "headline" to Schema.string(
                    description = "Short punchy headline summarizing the store's restock priority (max 10 words)"
                ),
                "summary" to Schema.string(
                    description = "2 concise sentences explaining key demand drivers and cashflow impact"
                ),
                "estimatedTotalRestockCost" to Schema.double(
                    description = "Approximate total purchase cost of recommended orders in store currency"
                ),
                "slowMoverTip" to Schema.string(
                    description = "One practical suggestion for slow-moving or zero-sales stock"
                ),
                "customerFollowUpTip" to Schema.string(
                    description = "One practical tip for handling waiting customer requests"
                ),
                "recommendations" to Schema.array(
                    items = Schema.obj(
                        properties = mapOf(
                            "itemId" to Schema.string(
                                description = "Exact inventory item ID from the input snapshot, or empty string if new unstocked item"
                            ),
                            "itemName" to Schema.string(
                                description = "Exact product name"
                            ),
                            "recommendedOrderQty" to Schema.integer(
                                description = "Recommended order quantity >= 1"
                            ),
                            "estimatedCost" to Schema.double(
                                description = "Estimated purchase cost for recommendedOrderQty"
                            ),
                            "urgency" to Schema.enumeration(
                                values = listOf("URGENT", "HIGH", "NORMAL"),
                                description = "Reorder urgency tier"
                            ),
                            "rationale" to Schema.string(
                                description = "Brief reason referencing sales pace, days left, open POs, or waiting customer demand"
                            )
                        )
                    ),
                    description = "Up to 8 highest-priority restock recommendations"
                )
            ),
            optionalProperties = listOf("slowMoverTip", "customerFollowUpTip", "recommendations")
        )
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = content {
                text(
                    "You are a sharp retail inventory planner for Indian shopkeepers using Ledgerly. " +
                        "Analyze the provided live demand snapshot (sales velocity, days of stock cover, open POs, and waiting customer requests) " +
                        "and return one structured JSON forecast. Ground every number strictly in the snapshot. " +
                        "Never invent item IDs or unrealistic quantities. Keep notes concise, practical, and easy to act on."
                )
            },
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = forecastSchema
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
            if ("app check" in message || FORECAST_NON_TRANSIENT_HTTP_REGEX.containsMatchIn(message)) {
                return false
            }
            return FORECAST_TRANSIENT_HTTP_REGEX.containsMatchIn(message) ||
                FORECAST_TRANSIENT_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary demand forecast model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary demand forecast model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateDemandForecast(
        settings: BusinessSettings,
        metrics: List<DemandMetric>,
        waitingRequests: List<ItemDemandRequest>,
        windowDays: Int
    ): DemandForecastReport {
        ensureFirebaseAiAvailable()
        val snapshot = buildForecastSnapshot(settings, metrics, waitingRequests, windowDays)
        val rawJson = runWithFallback { model ->
            val buffer = StringBuilder()
            model.generateContentStream(snapshot).collect { chunk ->
                buffer.append(chunk.text.orEmpty())
            }
            buffer.toString()
        }
        if (rawJson.isBlank()) {
            throw IllegalStateException("AI forecast returned an empty response. Please try again.")
        }
        return decodeForecast(JSONObject(rawJson), windowDays)
    }

    private fun buildForecastSnapshot(
        settings: BusinessSettings,
        metrics: List<DemandMetric>,
        waitingRequests: List<ItemDemandRequest>,
        windowDays: Int
    ): String = buildString {
        appendLine("Store: ${settings.businessName} | Currency: ${settings.currencySymbol} | Sales Window: last $windowDays days")
        appendLine("Total tracked SKUs: ${metrics.size} | Urgent reorder SKUs: ${metrics.count { it.needsReorderNow }} | Active customer requests: ${waitingRequests.size}")
        appendLine()
        appendLine("[Item Velocity & Stock Snapshot (top 40)]")
        metrics.take(40).forEach { m ->
            val cover = m.daysOfCover?.let { String.format("%.1f days", it) } ?: "no sales"
            appendLine(
                "id=${m.item.id} | name=${m.item.name} | stock=${m.item.quantity} ${m.item.unit} | " +
                    "lowAt=${m.item.lowStockThreshold} | sold=${m.unitsSold} | rate=${String.format("%.2f", m.dailyRate)}/day | " +
                    "cover=$cover | waitingQty=${m.waitingCustomerQty} | openPoQty=${m.onOpenPoQty} | " +
                    "formulaSuggest=${m.suggestedOrderQty} | cost=${m.item.costPrice} | tier=${m.velocityTier.label}"
            )
        }
        if (waitingRequests.isNotEmpty()) {
            appendLine()
            appendLine("[Active Waiting Customer Requests (up to 25)]")
            waitingRequests.take(25).forEach { req ->
                appendLine(
                    "itemId=${req.itemId} | item=${req.itemName} | qty=${req.requestedQty} | " +
                        "priority=${req.demandPriority.label} | status=${req.demandStatus.label} | customer=${req.customerName}"
                )
            }
        }
    }

    private fun decodeForecast(json: JSONObject, windowDays: Int): DemandForecastReport {
        val recs = mutableListOf<DemandForecastRecommendation>()
        val arr = json.optJSONArray("recommendations")
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("itemName", "").trim()
                if (name.isEmpty()) continue
                val qty = obj.optLong("recommendedOrderQty", 1L).coerceAtLeast(1L)
                val cost = obj.optDouble("estimatedCost", 0.0).let { if (it.isNaN() || it < 0.0) 0.0 else it }
                val urgency = obj.optString("urgency", "NORMAL").trim().uppercase()
                val rationale = obj.optString("rationale", "").trim()
                recs.add(
                    DemandForecastRecommendation(
                        itemId = obj.optString("itemId", "").trim(),
                        itemName = name,
                        recommendedOrderQty = qty,
                        estimatedCost = cost,
                        urgency = if (urgency in setOf("URGENT", "HIGH", "NORMAL")) urgency else "NORMAL",
                        rationale = rationale
                    )
                )
                if (recs.size >= 8) break
            }
        }
        val estTotal = json.optDouble("estimatedTotalRestockCost", 0.0)
            .let { if (it.isNaN() || it < 0.0) recs.sumOf { r -> r.estimatedCost } else it }
        return DemandForecastReport(
            headline = json.optString("headline", "Restock Forecast").trim().ifEmpty { "Restock Forecast" },
            summary = json.optString("summary", "").trim(),
            windowDays = windowDays,
            estimatedTotalRestockCost = estTotal,
            recommendations = recs,
            slowMoverTip = json.optString("slowMoverTip", "").trim(),
            customerFollowUpTip = json.optString("customerFollowUpTip", "").trim()
        )
    }
}
