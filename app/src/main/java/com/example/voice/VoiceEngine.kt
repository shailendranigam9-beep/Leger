package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.Locale
import java.util.UUID

private const val TAG = "VoiceEngine"

/**
 * Coordinates Android SpeechRecognizer and TextToSpeech with strict echo prevention:
 * - Cancels TTS before starting recognition.
 * - Cancels recognition before speaking.
 * - Invokes [onSpeechCompleted] on the main thread when TTS finishes so hands-free mode
 *   can wait briefly and re-arm safely.
 */
class VoiceEngine(
    context: Context,
    private val onReady: () -> Unit,
    private val onPartial: (String) -> Unit,
    private val onRmsChanged: (Float) -> Unit,
    private val onFinalResult: (String) -> Unit,
    private val onError: (String, Int) -> Unit,
    private val onSpeakingChanged: (Boolean) -> Unit,
    private val onSpeechCompleted: (String) -> Unit
) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var isListening = false
    private var isDestroyed = false

    val isRecognitionAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(appContext)

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(appContext) { status ->
                if (isDestroyed) return@TextToSpeech
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            mainHandler.post {
                                if (!isDestroyed) onSpeakingChanged(true)
                            }
                        }

                        override fun onDone(utteranceId: String?) {
                            mainHandler.post {
                                if (!isDestroyed) {
                                    onSpeakingChanged(false)
                                    onSpeechCompleted(utteranceId.orEmpty())
                                }
                            }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            mainHandler.post {
                                if (!isDestroyed) {
                                    onSpeakingChanged(false)
                                    onSpeechCompleted(utteranceId.orEmpty())
                                }
                            }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            mainHandler.post {
                                if (!isDestroyed) {
                                    onSpeakingChanged(false)
                                    onSpeechCompleted(utteranceId.orEmpty())
                                }
                            }
                        }
                    })
                } else {
                    Log.w(TAG, "TTS initialization returned status=$status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (isDestroyed || !isRecognitionAvailable) return null
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(appContext).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        isListening = true
                        onReady()
                    }

                    override fun onBeginningOfSpeech() {}

                    override fun onRmsChanged(rmsdB: Float) {
                        val normalized = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                        onRmsChanged(normalized)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        isListening = false
                    }

                    override fun onError(error: Int) {
                        isListening = false
                        val message = when (error) {
                            SpeechRecognizer.ERROR_NO_MATCH -> "Awaaz clear nahi aayi. Dobara bolein."
                            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Kuch sunai nahi diya."
                            SpeechRecognizer.ERROR_AUDIO -> "Microphone audio error. Mic check karein."
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission chahiye."
                            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                                "Speech network offline hai. Niche command type kar sakte hain."
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Mic busy hai. Ek second baad koshish karein."
                            else -> "Voice input start nahi hua. Dobara koshish karein."
                        }
                        onError(message, error)
                    }

                    override fun onResults(results: Bundle?) {
                        isListening = false
                        val text = results
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (text.isNotEmpty()) {
                            onFinalResult(text)
                        } else {
                            onError("Awaaz clear nahi aayi. Dobara bolein.", SpeechRecognizer.ERROR_NO_MATCH)
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            ?.trim()
                            .orEmpty()
                        if (partial.isNotEmpty()) onPartial(partial)
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }
        }
        return speechRecognizer
    }

    fun startListening(locale: VoiceLocaleOption) {
        if (isDestroyed) return
        mainHandler.post {
            stopSpeaking()
            val recognizer = ensureRecognizer()
            if (recognizer == null) {
                onError("Is device par Speech Recognition uplabdh nahi hai.", SpeechRecognizer.ERROR_CLIENT)
                return@post
            }
            try {
                if (isListening) {
                    recognizer.cancel()
                    isListening = false
                }
                val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                    putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                    putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE, locale.languageTag)
                    putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, locale.languageTag)
                }
                recognizer.startListening(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to start SpeechRecognizer", e)
                isListening = false
                onError("Microphone start nahi ho paya.", SpeechRecognizer.ERROR_CLIENT)
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            try {
                if (isListening) {
                    speechRecognizer?.cancel()
                    isListening = false
                }
            } catch (e: Exception) {
                Log.w(TAG, "Error cancelling recognizer", e)
            }
        }
    }

    fun speak(text: String, locale: VoiceLocaleOption, onDoneId: (String) -> Unit = {}) {
        if (isDestroyed || text.isBlank()) {
            onSpeechCompleted("")
            return
        }
        mainHandler.post {
            stopListening()
            val engine = tts
            if (!ttsReady || engine == null) {
                onSpeakingChanged(false)
                onSpeechCompleted("")
                return@post
            }
            try {
                val targetLocale = Locale.Builder()
                    .setLanguage(locale.ttsLanguage)
                    .setRegion(locale.ttsCountry)
                    .build()
                val res = engine.isLanguageAvailable(targetLocale)
                when {
                    res >= TextToSpeech.LANG_AVAILABLE -> engine.language = targetLocale
                    engine.isLanguageAvailable(Locale.Builder().setLanguage("en").setRegion("IN").build()) >= TextToSpeech.LANG_AVAILABLE ->
                        engine.language = Locale.Builder().setLanguage("en").setRegion("IN").build()
                    else -> engine.language = Locale.getDefault()
                }
                val utteranceId = UUID.randomUUID().toString()
                onDoneId(utteranceId)
                engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (e: Exception) {
                Log.e(TAG, "TTS speak failed", e)
                onSpeakingChanged(false)
                onSpeechCompleted("")
            }
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
            onSpeakingChanged(false)
        } catch (e: Exception) {
            Log.w(TAG, "Error stopping TTS", e)
        }
    }

    fun destroy() {
        isDestroyed = true
        mainHandler.removeCallbacksAndMessages(null)
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Error destroying SpeechRecognizer", e)
        }
        speechRecognizer = null
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (e: Exception) {
            Log.w(TAG, "Error shutting down TTS", e)
        }
        tts = null
    }
}
