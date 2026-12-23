package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BillStatus
import com.example.data.VoiceShortcut

data class VoiceShortcutLaunch(
    val id: String,
    val label: String,
    val hintText: String,
    val promptPrefix: String = "",
    val defaultStatus: BillStatus? = null,
    val languageTag: String? = null,
    val autoStartMic: Boolean = true,
    val isCustom: Boolean = false
)

val builtInVoicePresets: List<VoiceShortcutLaunch> = listOf(
    VoiceShortcutLaunch(
        id = "preset_multi_item",
        label = "Multi-item",
        hintText = "Say multiple items & quantities, e.g. \"2 sugar, 3 milk, 1 bread\"",
        defaultStatus = null,
        autoStartMic = true
    ),
    VoiceShortcutLaunch(
        id = "preset_paid",
        label = "Paid Order",
        hintText = "Dictate items for an instant PAID bill",
        defaultStatus = BillStatus.PAID,
        autoStartMic = true
    ),
    VoiceShortcutLaunch(
        id = "preset_pending",
        label = "Pending Bill",
        hintText = "Dictate customer name & items for a PENDING bill",
        defaultStatus = BillStatus.PENDING,
        autoStartMic = true
    ),
    VoiceShortcutLaunch(
        id = "preset_discount",
        label = "With Discount",
        hintText = "Include discount %, e.g. \"3 soap, 2 oil, 10% discount\"",
        defaultStatus = null,
        autoStartMic = true
    )
)

fun VoiceShortcut.toLaunchConfig(): VoiceShortcutLaunch = VoiceShortcutLaunch(
    id = "custom_$id",
    label = label,
    hintText = if (promptText.isNotBlank()) "Prefix: \"$promptText\" • speak extra items or tap Parse"
    else "Default: ${billStatus.label} • dictate items and quantities",
    promptPrefix = promptText,
    defaultStatus = billStatus,
    languageTag = languageTag.takeIf { it.isNotBlank() },
    autoStartMic = true,
    isCustom = true
)

/**
 * Merges a custom shortcut's base prefix with recognized speech without duplicating the prefix.
 */
fun mergeVoiceTranscript(prefix: String, spoken: String): String {
    val cleanPrefix = prefix.trim()
    val cleanSpoken = spoken.trim()
    if (cleanPrefix.isEmpty()) return cleanSpoken
    if (cleanSpoken.isEmpty()) return cleanPrefix
    if (cleanSpoken.lowercase().startsWith(cleanPrefix.lowercase())) {
        return cleanSpoken
    }
    val separator = if (cleanPrefix.endsWith(",") || cleanPrefix.endsWith(".")) " " else ", "
    return "$cleanPrefix$separator$cleanSpoken".take(500)
}

private val explicitStatusKeywords = Regex(
    "\\b(paid|pay|cash|upi|card|received|done|pending|unpaid|credit|udhar|udhaar|khata|draft|quote|estimate)\\b",
    RegexOption.IGNORE_CASE
)

/**
 * Appends a subtle default-status hint for the AI order parser only when the merchant did not
 * explicitly mention a payment or draft status in the transcript.
 */
fun applyShortcutStatusHint(transcript: String, defaultStatus: BillStatus?): String {
    val clean = transcript.trim()
    if (clean.isEmpty() || defaultStatus == null) return clean
    if (explicitStatusKeywords.containsMatchIn(clean)) return clean
    return "$clean (${defaultStatus.label.lowercase()} bill)"
}

fun validateVoiceShortcutInput(label: String, promptText: String): String? {
    val cleanLabel = label.trim()
    val cleanPrompt = promptText.trim()
    return when {
        cleanLabel.isEmpty() -> "Enter a short label for the shortcut chip."
        cleanLabel.length > 28 -> "Keep the label to 28 characters or fewer."
        cleanPrompt.length > 200 -> "Keep the prefix/hint to 200 characters or fewer."
        else -> null
    }
}

private val shortcutLanguageChoices = listOf(
    "Auto" to "",
    "Hinglish / EN" to "en-IN",
    "हिन्दी" to "hi-IN",
    "English (US)" to "en-US"
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VoiceShortcutChipStrip(
    customShortcuts: List<VoiceShortcut>,
    onLaunchShortcut: (VoiceShortcutLaunch) -> Unit,
    onAddCustomShortcut: () -> Unit,
    onEditCustomShortcut: (VoiceShortcut) -> Unit,
    onManageShortcuts: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        builtInVoicePresets.forEach { preset ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onLaunchShortcut(preset) }
                    )
                    .testTag("voice_chip_${preset.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Mic,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = preset.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        maxLines = 1
                    )
                }
            }
        }

        customShortcuts.forEach { shortcut ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.85f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .heightIn(min = 40.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .combinedClickable(
                        onClick = { onLaunchShortcut(shortcut.toLaunchConfig()) },
                        onLongClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            onEditCustomShortcut(shortcut)
                        }
                    )
                    .testTag("voice_chip_custom_${shortcut.id}")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Bookmark,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = shortcut.label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Add custom chip
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .heightIn(min = 40.dp)
                .clip(RoundedCornerShape(14.dp))
                .combinedClickable(onClick = onAddCustomShortcut)
                .testTag("voice_chip_add_custom")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = stringResource(R.string.voice_shortcut_add),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    maxLines = 1
                )
            }
        }

        if (customShortcuts.isNotEmpty()) {
            IconButton(
                onClick = onManageShortcuts,
                modifier = Modifier.testTag("voice_shortcuts_manage_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Tune,
                    contentDescription = stringResource(R.string.cd_manage_voice_shortcuts),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceShortcutEditorSheet(
    existing: VoiceShortcut?,
    onSave: (
        existingId: String?,
        label: String,
        promptText: String,
        defaultStatus: BillStatus,
        languageTag: String
    ) -> Unit,
    onDelete: ((String) -> Unit)? = null,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var label by remember(existing?.id) { mutableStateOf(existing?.label.orEmpty()) }
    var promptText by remember(existing?.id) { mutableStateOf(existing?.promptText.orEmpty()) }
    var selectedStatus by remember(existing?.id) {
        mutableStateOf(existing?.billStatus ?: BillStatus.PAID)
    }
    var selectedLangTag by remember(existing?.id) {
        mutableStateOf(existing?.languageTag.orEmpty())
    }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (existing == null) stringResource(R.string.voice_shortcut_new_title)
                    else stringResource(R.string.voice_shortcut_edit_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                if (existing != null && onDelete != null) {
                    IconButton(
                        onClick = { confirmDelete = true },
                        modifier = Modifier.testTag("voice_shortcut_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_voice_shortcut),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            OutlinedTextField(
                value = label,
                onValueChange = {
                    label = it.take(28)
                    errorMessage = null
                },
                label = { Text(stringResource(R.string.voice_shortcut_label_field)) },
                placeholder = { Text("e.g. Tea Pack, Rahul Regular") },
                singleLine = true,
                supportingText = { Text("${label.trim().length}/28") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_shortcut_label_input")
            )

            OutlinedTextField(
                value = promptText,
                onValueChange = {
                    promptText = it.take(200)
                    errorMessage = null
                },
                label = { Text(stringResource(R.string.voice_shortcut_prompt_field)) },
                placeholder = { Text("e.g. 2 chai patti, 1 sugar, 1 milk") },
                minLines = 2,
                maxLines = 4,
                supportingText = { Text("${promptText.trim().length}/200 • Merged with whatever you speak") },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("voice_shortcut_prompt_input")
            )

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.voice_shortcut_status_field),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(BillStatus.PAID, BillStatus.PENDING, BillStatus.DRAFT).forEach { status ->
                        FilterChip(
                            selected = selectedStatus == status,
                            onClick = { selectedStatus = status },
                            label = { Text(status.label) },
                            modifier = Modifier.testTag("voice_shortcut_status_${status.name.lowercase()}")
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.voice_shortcut_lang_field),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    shortcutLanguageChoices.forEach { (display, tag) ->
                        FilterChip(
                            selected = selectedLangTag == tag,
                            onClick = { selectedLangTag = tag },
                            label = { Text(display, maxLines = 1) }
                        )
                    }
                }
            }

            if (errorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage.orEmpty(),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            Button(
                onClick = {
                    val err = validateVoiceShortcutInput(label, promptText)
                    if (err != null) {
                        errorMessage = err
                    } else {
                        onSave(
                            existing?.id,
                            label.trim(),
                            promptText.trim(),
                            selectedStatus,
                            selectedLangTag
                        )
                    }
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("voice_shortcut_save_button")
            ) {
                Text(if (existing == null) "Save shortcut" else stringResource(R.string.save_changes))
            }
        }
    }

    if (confirmDelete && existing != null && onDelete != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete \"${existing.label}\"?") },
            text = { Text("This removes the shortcut chip from both Calculator and Billing screens.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = false
                        onDelete(existing.id)
                    }
                ) {
                    Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VoiceShortcutManageSheet(
    customShortcuts: List<VoiceShortcut>,
    onUseShortcut: (VoiceShortcutLaunch) -> Unit,
    onAddNew: () -> Unit,
    onEdit: (VoiceShortcut) -> Unit,
    onDelete: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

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
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.voice_shortcut_manage_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                TextButton(onClick = onAddNew) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Add")
                }
            }

            if (customShortcuts.isEmpty()) {
                Text(
                    text = "No custom shortcuts yet. Create one for repeat multi-item bundles.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(vertical = 12.dp)
                )
            } else {
                customShortcuts.forEach { shortcut ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = shortcut.label,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val sub = buildString {
                                    append(shortcut.billStatus.label)
                                    if (shortcut.promptText.isNotBlank()) {
                                        append(" • ")
                                        append(shortcut.promptText)
                                    }
                                }
                                Text(
                                    text = sub,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { onUseShortcut(shortcut.toLaunchConfig()) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Mic,
                                        contentDescription = stringResource(R.string.voice_shortcut_use_now),
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                }
                                IconButton(onClick = { onEdit(shortcut) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = stringResource(R.string.cd_edit_voice_shortcut)
                                    )
                                }
                                IconButton(onClick = { onDelete(shortcut.id) }) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_delete_voice_shortcut),
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                            }
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
                }
            }
        }
    }
}
