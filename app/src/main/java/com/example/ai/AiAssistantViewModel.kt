package com.example.ai

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.Bill
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.ItemDemandRequest
import com.example.ui.screens.DemandMetric
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.content
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "AiAssistantVM"

data class AiChatBubble(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val isStreaming: Boolean = false
)

sealed interface AiHealthState {
    data object Idle : AiHealthState
    data object Loading : AiHealthState
    data class Success(val report: AiHealthReport) : AiHealthState
    data class Error(val message: String) : AiHealthState
}

sealed interface AiChatState {
    data object Idle : AiChatState
    data object Loading : AiChatState
    data class Error(val message: String) : AiChatState
}

sealed interface VoiceParseState {
    data object Idle : VoiceParseState
    data object Parsing : VoiceParseState
    data class Ready(val bill: ParsedVoiceBill) : VoiceParseState
    data class Error(val message: String) : VoiceParseState
}

sealed interface DemandForecastState {
    data object Idle : DemandForecastState
    data object Loading : DemandForecastState
    data class Success(val report: DemandForecastReport) : DemandForecastState
    data class Error(val message: String) : DemandForecastState
}

class AiAssistantViewModel(
    private val aiRepository: LedgerAiRepository = LedgerAiRepository(),
    private val demandForecastRepository: DemandForecastRepository = DemandForecastRepository()
) : ViewModel() {

    private var messageCounter = 0L
    private val modelHistory = mutableListOf<Content>()

    private val _messages = MutableStateFlow<List<AiChatBubble>>(emptyList())
    val messages: StateFlow<List<AiChatBubble>> = _messages.asStateFlow()

    private val _chatState = MutableStateFlow<AiChatState>(AiChatState.Idle)
    val chatState: StateFlow<AiChatState> = _chatState.asStateFlow()

    private val _healthState = MutableStateFlow<AiHealthState>(AiHealthState.Idle)
    val healthState: StateFlow<AiHealthState> = _healthState.asStateFlow()

    private val _voiceParseState = MutableStateFlow<VoiceParseState>(VoiceParseState.Idle)
    val voiceParseState: StateFlow<VoiceParseState> = _voiceParseState.asStateFlow()

    private val _demandForecastState = MutableStateFlow<DemandForecastState>(DemandForecastState.Idle)
    val demandForecastState: StateFlow<DemandForecastState> = _demandForecastState.asStateFlow()

    fun sendPrompt(
        question: String,
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        bills: List<Bill>
    ) {
        val clean = question.trim()
        if (clean.isEmpty() || _chatState.value is AiChatState.Loading) return

        val userBubble = AiChatBubble(id = ++messageCounter, isUser = true, text = clean)
        val assistantId = ++messageCounter
        _messages.update { it + userBubble }
        _chatState.value = AiChatState.Loading

        val snapshot = aiRepository.buildStoreSnapshot(settings, inventory, bills)

        viewModelScope.launch {
            var assistantAdded = false
            try {
                val reply = aiRepository.streamChatReply(
                    history = modelHistory.toList(),
                    userQuestion = clean,
                    storeSnapshot = snapshot,
                    onPartialText = { partial ->
                        if (partial.isNotBlank()) {
                            if (!assistantAdded) {
                                assistantAdded = true
                                _messages.update {
                                    it + AiChatBubble(
                                        id = assistantId,
                                        isUser = false,
                                        text = partial,
                                        isStreaming = true
                                    )
                                }
                            } else {
                                _messages.update { list ->
                                    list.map { bubble ->
                                        if (bubble.id == assistantId) {
                                            bubble.copy(text = partial, isStreaming = true)
                                        } else bubble
                                    }
                                }
                            }
                        }
                    }
                )

                if (reply.isNotBlank()) {
                    _messages.update { list ->
                        if (list.any { it.id == assistantId }) {
                            list.map { b -> if (b.id == assistantId) b.copy(text = reply, isStreaming = false) else b }
                        } else {
                            list + AiChatBubble(id = assistantId, isUser = false, text = reply, isStreaming = false)
                        }
                    }
                    modelHistory.add(content("user") { text(clean) })
                    modelHistory.add(content("model") { text(reply) })
                    _chatState.value = AiChatState.Idle
                } else {
                    _chatState.value = AiChatState.Error("Gemini returned an empty response. Please try again.")
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Chat timed out after fallback", e)
                _messages.update { list -> list.filterNot { it.id == assistantId && it.isStreaming } }
                _chatState.value = AiChatState.Error("Request timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Chat generation failed", e)
                _messages.update { list -> list.filterNot { it.id == assistantId && it.isStreaming } }
                _chatState.value = AiChatState.Error(
                    e.localizedMessage ?: "Could not reach Gemini. Please check your connection."
                )
            }
        }
    }

    fun runHealthCheck(
        settings: BusinessSettings,
        inventory: List<InventoryItem>,
        bills: List<Bill>
    ) {
        if (_healthState.value is AiHealthState.Loading) return
        _healthState.value = AiHealthState.Loading
        val snapshot = aiRepository.buildStoreSnapshot(settings, inventory, bills)

        viewModelScope.launch {
            try {
                val report = aiRepository.generateHealthReport(snapshot)
                _healthState.value = AiHealthState.Success(report)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Health check timed out after fallback", e)
                _healthState.value = AiHealthState.Error("Health check timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Health check failed", e)
                _healthState.value = AiHealthState.Error(
                    e.localizedMessage ?: "Failed to generate health check."
                )
            }
        }
    }

    fun clearChat() {
        modelHistory.clear()
        _messages.value = emptyList()
        _chatState.value = AiChatState.Idle
    }

    fun parseVoiceBill(
        transcript: String,
        settings: BusinessSettings,
        inventory: List<InventoryItem>
    ) {
        val clean = transcript.trim()
        if (clean.isEmpty()) {
            _voiceParseState.value = VoiceParseState.Error("Speak or type an order first.")
            return
        }
        if (_voiceParseState.value is VoiceParseState.Parsing) return
        _voiceParseState.value = VoiceParseState.Parsing

        viewModelScope.launch {
            try {
                val parsed = aiRepository.parseVoiceOrderToBill(
                    transcript = clean,
                    settings = settings,
                    inventory = inventory
                )
                _voiceParseState.value = VoiceParseState.Ready(parsed)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Voice bill parsing timed out", e)
                _voiceParseState.value = VoiceParseState.Error("Parsing timed out. Please try again.")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Voice bill parsing failed", e)
                _voiceParseState.value = VoiceParseState.Error(
                    e.localizedMessage ?: "Could not understand the order. Try stating quantity and item name."
                )
            }
        }
    }

    fun clearVoiceParse() {
        _voiceParseState.value = VoiceParseState.Idle
    }

    fun generateDemandForecast(
        settings: BusinessSettings,
        metrics: List<DemandMetric>,
        waitingRequests: List<ItemDemandRequest>,
        windowDays: Int
    ) {
        if (_demandForecastState.value is DemandForecastState.Loading) return
        if (metrics.isEmpty() && waitingRequests.isEmpty()) {
            _demandForecastState.value = DemandForecastState.Error(
                "Add inventory items or customer requests before generating a forecast."
            )
            return
        }
        _demandForecastState.value = DemandForecastState.Loading
        viewModelScope.launch {
            try {
                val report = demandForecastRepository.generateDemandForecast(
                    settings = settings,
                    metrics = metrics,
                    waitingRequests = waitingRequests,
                    windowDays = windowDays
                )
                _demandForecastState.value = DemandForecastState.Success(report)
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Demand forecast timed out after fallback", e)
                _demandForecastState.value = DemandForecastState.Error(
                    "Forecast timed out. Please try again."
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Demand forecast failed", e)
                _demandForecastState.value = DemandForecastState.Error(
                    e.localizedMessage ?: "Could not generate AI forecast. Check your connection and try again."
                )
            }
        }
    }

    fun clearDemandForecast() {
        _demandForecastState.value = DemandForecastState.Idle
    }
}
