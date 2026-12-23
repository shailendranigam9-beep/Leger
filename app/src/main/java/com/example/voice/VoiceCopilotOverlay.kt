package com.example.voice

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.HeadsetMic
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.ui.theme.MonoFontFamily

private val QUICK_EXAMPLES = listOf(
    "Billing kholo",
    "Held bills dikhao",
    "Low stock dikhao",
    "Day Book kholo",
    "Khata kholo"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceCopilotOverlay(
    uiState: VoiceUiState,
    isDockOpen: Boolean,
    handsFreeEnabled: Boolean,
    handsFreePausedByLifecycle: Boolean,
    ttsEnabled: Boolean,
    localeOption: VoiceLocaleOption,
    lastTranscript: String,
    lastCaption: String,
    hasMicPermission: Boolean,
    useRail: Boolean,
    onOrbClick: () -> Unit,
    onOrbLongClick: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onToggleTts: () -> Unit,
    onSelectLocale: (VoiceLocaleOption) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onSubmitTypedCommand: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onSelectDisambiguation: (VoiceDisambiguationOption) -> Unit,
    onCloseDock: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isListening = uiState is VoiceUiState.Listening
    val isProcessing = uiState is VoiceUiState.Processing

    Box(modifier = modifier.fillMaxSize()) {
        // 1. Slim Hands-Free status pill anchored just below the status bar
        AnimatedVisibility(
            visible = handsFreeEnabled,
            enter = fadeIn() + slideInVertically { -it },
            exit = fadeOut() + slideOutVertically { -it },
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 8.dp, start = 16.dp, end = 16.dp)
        ) {
            HandsFreeStatusPill(
                uiState = uiState,
                isPaused = handsFreePausedByLifecycle,
                onPauseClick = onToggleHandsFree
            )
        }

        // 2. Floating Voice Orb (visible whenever the dock is collapsed)
        AnimatedVisibility(
            visible = !isDockOpen,
            enter = scaleIn(spring(stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = scaleOut(spring(stiffness = Spring.StiffnessMedium)) + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .navigationBarsPadding()
                .padding(
                    start = if (useRail) 96.dp else 16.dp,
                    bottom = if (useRail) 20.dp else 94.dp
                )
        ) {
            FloatingVoiceOrb(
                isListening = isListening,
                handsFreeEnabled = handsFreeEnabled,
                onClick = onOrbClick,
                onLongClick = onOrbLongClick
            )
        }

        // 3. Expandable Voice Command Dock
        AnimatedVisibility(
            visible = isDockOpen,
            enter = slideInVertically(
                animationSpec = spring(dampingRatio = Spring.DampingRatioLowBouncy, stiffness = Spring.StiffnessMediumLow)
            ) { it / 2 } + fadeIn(),
            exit = slideOutVertically { it / 2 } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .imePadding()
                .padding(
                    start = if (useRail) 88.dp else 12.dp,
                    end = 12.dp,
                    bottom = if (useRail) 16.dp else 88.dp
                )
        ) {
            VoiceCommandDockCard(
                uiState = uiState,
                handsFreeEnabled = handsFreeEnabled,
                ttsEnabled = ttsEnabled,
                localeOption = localeOption,
                lastTranscript = lastTranscript,
                lastCaption = lastCaption,
                hasMicPermission = hasMicPermission,
                isProcessing = isProcessing,
                onRequestMicPermission = onRequestMicPermission,
                onToggleHandsFree = onToggleHandsFree,
                onToggleTts = onToggleTts,
                onSelectLocale = onSelectLocale,
                onStartListening = onStartListening,
                onStopListening = onStopListening,
                onSubmitTypedCommand = onSubmitTypedCommand,
                onConfirmPending = onConfirmPending,
                onCancelPending = onCancelPending,
                onSelectDisambiguation = onSelectDisambiguation,
                onClose = onCloseDock
            )
        }
    }
}

@Composable
private fun HandsFreeStatusPill(
    uiState: VoiceUiState,
    isPaused: Boolean,
    onPauseClick: () -> Unit
) {
    val label = when {
        isPaused -> stringResource(R.string.voice_hands_free_paused)
        uiState is VoiceUiState.Listening -> stringResource(R.string.voice_hands_free_listening)
        uiState is VoiceUiState.Processing -> stringResource(R.string.voice_hands_free_thinking)
        uiState is VoiceUiState.Speaking -> stringResource(R.string.voice_hands_free_speaking)
        uiState is VoiceUiState.AwaitingConfirmation -> stringResource(R.string.voice_hands_free_confirm)
        else -> stringResource(R.string.voice_hands_free_ready)
    }

    val infiniteTransition = rememberInfiniteTransition(label = "hf_pulse")
    val dotScale by infiniteTransition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(tween(750), RepeatMode.Reverse),
        label = "hf_dot"
    )

    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shadowElevation = 4.dp,
        modifier = Modifier.testTag("hands_free_status_pill")
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 2.dp, bottom = 2.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .scale(if (isPaused) 1f else dotScale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onPrimaryContainer,
                maxLines = 1
            )
            Spacer(modifier = Modifier.width(4.dp))
            IconButton(
                onClick = onPauseClick,
                modifier = Modifier.testTag("hands_free_pause_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Pause,
                    contentDescription = stringResource(R.string.cd_pause_hands_free),
                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FloatingVoiceOrb(
    isListening: Boolean,
    handsFreeEnabled: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val infiniteTransition = rememberInfiniteTransition(label = "orb_pulse")
    val ringScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.24f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse),
        label = "orb_ring"
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(64.dp)
    ) {
        if (isListening || handsFreeEnabled) {
            Box(
                modifier = Modifier
                    .size(56.dp)
                    .scale(ringScale)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
            )
        }
        Surface(
            shape = CircleShape,
            color = if (handsFreeEnabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
            shadowElevation = 6.dp,
            border = BorderStroke(
                1.5.dp,
                MaterialTheme.colorScheme.surface.copy(alpha = 0.85f)
            ),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(54.dp)
                .clip(CircleShape)
                .combinedClickable(
                    onClick = onClick,
                    onLongClick = onLongClick
                )
                .testTag("voice_orb_button")
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (handsFreeEnabled) Icons.Rounded.HeadsetMic else Icons.Rounded.Mic,
                    contentDescription = stringResource(R.string.cd_open_voice_copilot),
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
        }
    }
}

@Composable
private fun VoiceCommandDockCard(
    uiState: VoiceUiState,
    handsFreeEnabled: Boolean,
    ttsEnabled: Boolean,
    localeOption: VoiceLocaleOption,
    lastTranscript: String,
    lastCaption: String,
    hasMicPermission: Boolean,
    isProcessing: Boolean,
    onRequestMicPermission: () -> Unit,
    onToggleHandsFree: () -> Unit,
    onToggleTts: () -> Unit,
    onSelectLocale: (VoiceLocaleOption) -> Unit,
    onStartListening: () -> Unit,
    onStopListening: () -> Unit,
    onSubmitTypedCommand: (String) -> Unit,
    onConfirmPending: () -> Unit,
    onCancelPending: () -> Unit,
    onSelectDisambiguation: (VoiceDisambiguationOption) -> Unit,
    onClose: () -> Unit
) {
    var typedCommand by remember { mutableStateOf("") }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .widthIn(max = 560.dp)
            .testTag("voice_command_dock")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header row: title + Hands-Free + TTS mute + Close
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(
                    imageVector = if (uiState is VoiceUiState.Listening) Icons.Rounded.GraphicEq else Icons.Rounded.Mic,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.voice_copilot_title),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                FilterChip(
                    selected = handsFreeEnabled,
                    onClick = onToggleHandsFree,
                    label = {
                        Text(
                            text = stringResource(R.string.voice_hands_free_label),
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.HeadsetMic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    modifier = Modifier.testTag("voice_hands_free_toggle")
                )
                IconButton(
                    onClick = onToggleTts,
                    modifier = Modifier.testTag("voice_tts_toggle")
                ) {
                    Icon(
                        imageVector = if (ttsEnabled) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeOff,
                        contentDescription = stringResource(R.string.cd_toggle_voice_replies),
                        tint = if (ttsEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("voice_dock_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.cd_close_voice_copilot),
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            // Locale selector chips
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
            ) {
                VoiceLocaleOption.entries.forEach { opt ->
                    FilterChip(
                        selected = opt == localeOption,
                        onClick = { onSelectLocale(opt) },
                        label = { Text(opt.shortLabel, maxLines = 1) },
                        modifier = Modifier.testTag("voice_lang_${opt.name.lowercase()}")
                    )
                }
            }

            // State-specific body
            when (uiState) {
                is VoiceUiState.Listening -> {
                    ListeningBar(
                        partialTranscript = uiState.partialTranscript,
                        rmsLevel = uiState.rmsLevel,
                        onStop = onStopListening
                    )
                }

                is VoiceUiState.Processing -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(MaterialTheme.colorScheme.surface)
                            .padding(12.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Samajh raha hoon…",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (uiState.transcript.isNotBlank()) {
                                Text(
                                    text = "“${uiState.transcript}”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }

                is VoiceUiState.AwaitingConfirmation -> {
                    VoiceConfirmationCard(
                        confirmation = uiState.confirmation,
                        onConfirm = onConfirmPending,
                        onCancel = onCancelPending
                    )
                }

                is VoiceUiState.Disambiguating -> {
                    DisambiguationCard(
                        prompt = uiState.prompt,
                        options = uiState.options,
                        onSelect = onSelectDisambiguation,
                        onCancel = onCancelPending
                    )
                }

                is VoiceUiState.Error -> {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = uiState.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(
                                onClick = onStartListening,
                                modifier = Modifier.testTag("voice_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Retry")
                            }
                        }
                    }
                }

                is VoiceUiState.Speaking -> {
                    Text(
                        text = uiState.message,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                }

                VoiceUiState.Idle -> {
                    if (!hasMicPermission) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(12.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.voice_mic_perm_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Button(
                                    onClick = onRequestMicPermission,
                                    modifier = Modifier.testTag("voice_grant_mic_button")
                                ) {
                                    Text("Allow")
                                }
                            }
                        }
                    } else if (lastCaption.isNotBlank()) {
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            if (lastTranscript.isNotBlank()) {
                                Text(
                                    text = "You: “$lastTranscript”",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Text(
                                text = lastCaption,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.voice_idle_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    // Quick example chips
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState())
                    ) {
                        QUICK_EXAMPLES.forEach { example ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surface,
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                                modifier = Modifier
                                    .minimumInteractiveComponentSize()
                                    .clip(CircleShape)
                                    .clickable { onSubmitTypedCommand(example) }
                            ) {
                                Text(
                                    text = example,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Bottom input row: mic button + typed fallback field + send
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (uiState is VoiceUiState.Listening) {
                        MaterialTheme.colorScheme.error
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .size(48.dp)
                        .clip(CircleShape)
                        .clickable {
                            if (uiState is VoiceUiState.Listening) onStopListening() else onStartListening()
                        }
                        .testTag("voice_dock_mic_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (uiState is VoiceUiState.Listening) Icons.Rounded.Stop else Icons.Rounded.Mic,
                            contentDescription = stringResource(R.string.cd_voice_mic_toggle),
                            tint = Color.White,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = typedCommand,
                    onValueChange = { typedCommand = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.voice_typed_placeholder),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    enabled = !isProcessing,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (typedCommand.isNotBlank()) {
                                onSubmitTypedCommand(typedCommand)
                                typedCommand = ""
                            }
                        }
                    ),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("voice_typed_input")
                )

                IconButton(
                    onClick = {
                        if (typedCommand.isNotBlank()) {
                            onSubmitTypedCommand(typedCommand)
                            typedCommand = ""
                        }
                    },
                    enabled = typedCommand.isNotBlank() && !isProcessing,
                    modifier = Modifier.testTag("voice_typed_send_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.Send,
                        contentDescription = stringResource(R.string.cd_send_voice_command),
                        tint = if (typedCommand.isNotBlank()) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun ListeningBar(
    partialTranscript: String,
    rmsLevel: Float,
    onStop: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            // Live 4-bar equalizer responding to speech RMS level
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.height(24.dp)
            ) {
                val heights = listOf(0.45f, 0.9f, 0.65f, 0.8f)
                heights.forEach { mult ->
                    val barHeight = (6f + (18f * mult * (0.25f + 0.75f * rmsLevel))).dp
                    Box(
                        modifier = Modifier
                            .width(4.dp)
                            .height(barHeight)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (partialTranscript.isBlank()) "Sun raha hoon… bolein" else "“$partialTranscript”",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            TextButton(
                onClick = onStop,
                modifier = Modifier.testTag("voice_stop_listen_button")
            ) {
                Text("Stop")
            }
        }
    }
}

@Composable
private fun VoiceConfirmationCard(
    confirmation: PendingVoiceConfirmation,
    onConfirm: () -> Unit,
    onCancel: () -> Unit
) {
    val containerColor = if (confirmation.isDestructive) {
        MaterialTheme.colorScheme.errorContainer
    } else {
        MaterialTheme.colorScheme.surface
    }
    val accentColor = if (confirmation.isDestructive) {
        MaterialTheme.colorScheme.error
    } else {
        MaterialTheme.colorScheme.primary
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        border = BorderStroke(1.5.dp, accentColor.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_confirmation_card")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = if (confirmation.isDestructive) Icons.Rounded.DeleteOutline else Icons.Rounded.Check,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = confirmation.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (confirmation.isDestructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                )
            }

            HorizontalDivider(color = accentColor.copy(alpha = 0.18f))

            confirmation.summaryLines.forEach { line ->
                val isNumericLine = line.contains("Total:") || line.contains("Amount:") ||
                    line.contains("Payment") || line.contains("Balance") || line.contains("New Stock:")
                Text(
                    text = line,
                    style = if (isNumericLine) {
                        MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.SemiBold
                        )
                    } else {
                        MaterialTheme.typography.bodySmall
                    },
                    color = if (confirmation.isDestructive) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface
                )
            }

            Text(
                text = stringResource(R.string.voice_confirm_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("voice_confirm_cancel_button")
                ) {
                    Text(stringResource(R.string.voice_cancel_cta), maxLines = 1)
                }
                Button(
                    onClick = onConfirm,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = accentColor,
                        contentColor = Color.White
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("voice_confirm_accept_button")
                ) {
                    Text(confirmation.confirmLabel, maxLines = 1)
                }
            }
        }
    }
}

@Composable
private fun DisambiguationCard(
    prompt: String,
    options: List<VoiceDisambiguationOption>,
    onSelect: (VoiceDisambiguationOption) -> Unit,
    onCancel: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("voice_disambiguation_card")
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = prompt,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface
            )
            options.forEach { opt ->
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onSelect(opt) }
                        .testTag("voice_disambig_option_${opt.index}")
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer,
                            modifier = Modifier.size(28.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text(
                                    text = opt.index.toString(),
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = opt.label,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (opt.subtitle.isNotBlank()) {
                                Text(
                                    text = opt.subtitle,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
            TextButton(
                onClick = onCancel,
                modifier = Modifier
                    .align(Alignment.End)
                    .testTag("voice_disambig_cancel_button")
            ) {
                Text(stringResource(R.string.voice_cancel_cta))
            }
        }
    }
}
