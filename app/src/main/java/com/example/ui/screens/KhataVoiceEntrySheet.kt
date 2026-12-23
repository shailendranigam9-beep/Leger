package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.KhataAccount
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal
import kotlin.math.max

private val khataSpeechLangs = listOf(
    "Hinglish / EN" to "en-IN",
    "हिन्दी" to "hi-IN",
    "English (US)" to "en-US",
    "Auto" to null
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun KhataVoiceEntrySheet(
    account: KhataAccount,
    initialMode: KhataTxMode,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (mode: KhataTxMode, amount: Double, note: String) -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currentBalance = max(0.0, account.currentBalance)

    var selectedMode by remember(initialMode) { mutableStateOf(initialMode) }
    var selectedLangTag by remember { mutableStateOf<String?>("en-IN") }
    var transcript by remember { mutableStateOf("") }
    var isListening by remember { mutableStateOf(false) }
    var micError by remember { mutableStateOf<String?>(null) }
    var autoStartDone by remember { mutableStateOf(false) }

    var showPreview by remember(initialMode) {
        mutableStateOf(initialMode == KhataTxMode.SETTLEMENT && currentBalance > 0.005)
    }
    var amountInput by remember(initialMode) {
        mutableStateOf(
            if (initialMode == KhataTxMode.SETTLEMENT && currentBalance > 0.005) {
                formatPlainDecimal(currentBalance)
            } else ""
        )
    }
    var noteInput by remember { mutableStateOf("") }
    var suggestedConflictMode by remember { mutableStateOf<KhataTxMode?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }

    val applyParsed: (String) -> Unit = { spokenText ->
        val parsed = parseKhataVoiceTranscript(
            transcript = spokenText,
            initialMode = selectedMode,
            currentBalance = currentBalance
        )
        parsed.amount?.let { amountInput = formatPlainDecimal(it) }
        if (parsed.note.isNotBlank()) noteInput = parsed.note
        suggestedConflictMode = if (parsed.detectedModeConflict) {
            // Only offer switching to PAYMENT/SETTLEMENT if there is a due balance
            if (parsed.suggestedMode == KhataTxMode.CREDIT || currentBalance > 0.005) {
                parsed.suggestedMode
            } else null
        } else null
        showPreview = true
        formError = if (parsed.amount == null) {
            "Couldn't detect an amount. Enter it below or speak again."
        } else null
    }

    val recognitionAvailable = remember(context) {
        SpeechRecognizer.isRecognitionAvailable(context)
    }
    val speechRecognizer = remember(context, recognitionAvailable) {
        if (recognitionAvailable) SpeechRecognizer.createSpeechRecognizer(context) else null
    }

    DisposableEffect(speechRecognizer) {
        val listener = object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                isListening = true
                micError = null
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}

            override fun onEndOfSpeech() {
                isListening = false
            }

            override fun onError(error: Int) {
                isListening = false
                micError = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic or type below."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected. Tap mic to try again."
                    SpeechRecognizer.ERROR_AUDIO -> "Microphone audio issue. Try typing below."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                        "Speech recognition unavailable right now. You can type the entry below."
                    else -> "Could not start voice input. You can type the entry below."
                }
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val spoken = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!spoken.isNullOrEmpty()) {
                    transcript = spoken
                    micError = null
                    applyParsed(spoken)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                if (!partial.isNullOrEmpty()) {
                    transcript = partial
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        }

        speechRecognizer?.setRecognitionListener(listener)
        onDispose {
            try {
                speechRecognizer?.stopListening()
                speechRecognizer?.cancel()
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
        }
    }

    val startListening: () -> Unit = {
        val recognizer = speechRecognizer
        if (recognizer == null) {
            micError = "Voice recognition isn't available on this device. Type your entry below."
        } else {
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                selectedLangTag?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
            }
            try {
                micError = null
                isListening = true
                recognizer.startListening(intent)
            } catch (_: Exception) {
                isListening = false
                micError = "Unable to launch microphone. Type your entry below."
            }
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            startListening()
        } else {
            micError = "Microphone permission denied. Type your entry below."
        }
    }

    val requestMicStart: () -> Unit = {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            startListening()
        } else {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LaunchedEffect(initialMode, speechRecognizer) {
        if (!autoStartDone) {
            autoStartDone = true
            requestMicStart()
        }
    }

    val pulseTransition = rememberInfiniteTransition(label = "khata_mic_pulse")
    val pulseScale by pulseTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.18f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 650),
            repeatMode = RepeatMode.Reverse
        ),
        label = "khata_pulse_scale"
    )

    val parsedAmountForPreview = if (selectedMode == KhataTxMode.SETTLEMENT) {
        currentBalance
    } else {
        amountInput.trim().toDoubleOrNull() ?: 0.0
    }
    val projectedBalance = computeProjectedKhataBalance(
        currentBalance = currentBalance,
        amount = parsedAmountForPreview,
        mode = selectedMode
    )

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding()
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.khata_voice_sheet_title),
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${account.customerName} • Due ${formatCurrency(currentBalance, currency)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Rounded.Close, contentDescription = stringResource(R.string.cd_close))
                }
            }

            // Mode selector pills
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    KhataTxMode.PAYMENT to stringResource(R.string.khata_voice_payment),
                    KhataTxMode.CREDIT to stringResource(R.string.khata_voice_credit),
                    KhataTxMode.SETTLEMENT to stringResource(R.string.khata_voice_settle)
                ).forEach { (mode, label) ->
                    val enabled = mode == KhataTxMode.CREDIT || currentBalance > 0.005
                    FilterChip(
                        selected = selectedMode == mode,
                        onClick = {
                            if (!enabled) return@FilterChip
                            selectedMode = mode
                            suggestedConflictMode = null
                            formError = null
                            if (mode == KhataTxMode.SETTLEMENT && currentBalance > 0.005) {
                                amountInput = formatPlainDecimal(currentBalance)
                                showPreview = true
                            }
                        },
                        enabled = enabled,
                        label = { Text(label, maxLines = 1) },
                        modifier = Modifier.testTag("khata_voice_mode_${mode.name.lowercase()}")
                    )
                }
            }

            // Language chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                khataSpeechLangs.forEach { (label, tag) ->
                    FilterChip(
                        selected = selectedLangTag == tag,
                        onClick = { selectedLangTag = tag },
                        label = { Text(label, maxLines = 1) }
                    )
                }
            }

            // Pulsing mic button
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .padding(vertical = 4.dp)
                    .size(92.dp)
            ) {
                if (isListening) {
                    Box(
                        modifier = Modifier
                            .size(84.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                    )
                }
                Surface(
                    shape = CircleShape,
                    color = if (isListening) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    tonalElevation = 4.dp,
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (isListening) {
                                try {
                                    speechRecognizer?.stopListening()
                                } catch (_: Exception) {
                                }
                                isListening = false
                            } else {
                                requestMicStart()
                            }
                        }
                        .testTag("khata_voice_mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isListening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = if (isListening) "Stop listening" else "Start dictation",
                            tint = if (isListening) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onPrimary,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }
            }

            Text(
                text = when {
                    isListening -> "Listening… tap to stop"
                    selectedMode == KhataTxMode.SETTLEMENT -> "Say \"poora hisab clear UPI\" or payment note"
                    selectedMode == KhataTxMode.PAYMENT -> "Say amount & method, e.g. \"500 cash\" or \"paanch sau UPI\""
                    else -> "Say amount & item, e.g. \"dedh sau chai patti\""
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (isListening) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (micError != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = micError.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(10.dp)
                    )
                }
            }

            // Editable transcript + Parse offline
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = transcript,
                    onValueChange = { transcript = it.take(240) },
                    label = { Text("Spoken text") },
                    placeholder = { Text("e.g. paanch sau UPI") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("khata_voice_transcript_input")
                )
                OutlinedButton(
                    onClick = { applyParsed(transcript) },
                    enabled = transcript.isNotBlank(),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .testTag("khata_voice_parse_button")
                ) {
                    Text(stringResource(R.string.khata_voice_parse), maxLines = 1)
                }
            }

            // Editable confirmation preview card
            if (showPreview) {
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = if (selectedMode == KhataTxMode.CREDIT) {
                        MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.48f)
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    },
                    border = BorderStroke(
                        1.dp,
                        if (selectedMode == KhataTxMode.CREDIT) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.3f)
                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.3f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("khata_voice_preview_card")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (suggestedConflictMode != null) {
                            val alt = suggestedConflictMode!!
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 10.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "Sounds like ${alt.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.weight(1f)
                                    )
                                    TextButton(
                                        onClick = {
                                            selectedMode = alt
                                            suggestedConflictMode = null
                                            if (alt == KhataTxMode.SETTLEMENT) {
                                                amountInput = formatPlainDecimal(currentBalance)
                                            }
                                        },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    ) {
                                        Text("Switch")
                                    }
                                }
                            }
                        }

                        if (selectedMode != KhataTxMode.SETTLEMENT) {
                            OutlinedTextField(
                                value = amountInput,
                                onValueChange = {
                                    amountInput = it.filter { ch -> ch.isDigit() || ch == '.' }.take(12)
                                    formError = null
                                },
                                label = { Text("Amount ($currency)") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                                trailingIcon = if (selectedMode == KhataTxMode.PAYMENT && currentBalance > 0.005) {
                                    {
                                        TextButton(
                                            onClick = {
                                                amountInput = formatPlainDecimal(currentBalance)
                                                formError = null
                                            }
                                        ) {
                                            Text("Full", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                } else null,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("khata_voice_amount_input")
                            )
                        }

                        OutlinedTextField(
                            value = noteInput,
                            onValueChange = { noteInput = it.take(200) },
                            label = { Text("Note (optional)") },
                            placeholder = {
                                Text(
                                    when (selectedMode) {
                                        KhataTxMode.PAYMENT -> "e.g. Cash / UPI received"
                                        KhataTxMode.CREDIT -> "e.g. Items on credit"
                                        KhataTxMode.SETTLEMENT -> "e.g. Settled in full"
                                    }
                                )
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("khata_voice_note_input")
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))

                        // Balance Before -> After transition
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column {
                                Text(
                                    text = "Balance update",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = formatCurrency(currentBalance, currency),
                                        style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
                                    )
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                                        contentDescription = null,
                                        modifier = Modifier.size(14.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        text = if (projectedBalance < 0.005) "Settled (${formatCurrency(0.0, currency)})"
                                        else formatCurrency(projectedBalance, currency),
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = if (projectedBalance < 0.005) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }

                        if (formError != null) {
                            Text(
                                text = formError.orEmpty(),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        Button(
                            onClick = {
                                val amt = if (selectedMode == KhataTxMode.SETTLEMENT) currentBalance
                                else amountInput.trim().toDoubleOrNull()
                                when {
                                    amt == null || amt <= 0.0 -> {
                                        formError = "Enter a valid amount greater than 0."
                                    }
                                    selectedMode == KhataTxMode.PAYMENT && amt > currentBalance + 0.01 -> {
                                        formError = "Payment cannot exceed due balance (${formatCurrency(currentBalance, currency)})."
                                    }
                                    else -> {
                                        onConfirm(selectedMode, amt, noteInput.trim())
                                    }
                                }
                            },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("khata_voice_confirm_button")
                        ) {
                            Text(stringResource(R.string.khata_voice_confirm))
                        }
                    }
                }
            }
        }
    }
}
