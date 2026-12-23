package com.example.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Backspace
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Inventory2
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.VoiceShortcut
import com.example.ui.CalcHistoryEntry
import com.example.ui.CalculatorState
import com.example.ui.theme.MonoFontFamily
import com.example.util.SafeExpressionEvaluator
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal
import java.util.Locale

enum class CalcMode(val label: String) {
    STANDARD("Standard"),
    TAX("Tax / GST"),
    MARGIN("Margin")
}

@Composable
fun CalculatorScreen(
    state: CalculatorState,
    settings: BusinessSettings,
    onKey: (String) -> Unit,
    onRecallHistory: (CalcHistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onSendToBill: (String, Double) -> Unit,
    onSendToKhata: (String, Double) -> Unit = { _, _ -> },
    onUseInItem: (Double) -> Unit,
    customVoiceShortcuts: List<VoiceShortcut> = emptyList(),
    onLaunchVoiceShortcut: (VoiceShortcutLaunch) -> Unit = {},
    onAddVoiceShortcut: () -> Unit = {},
    onEditVoiceShortcut: (VoiceShortcut) -> Unit = {},
    onManageVoiceShortcuts: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    var mode by remember { mutableStateOf(CalcMode.STANDARD) }
    val currency = settings.currencySymbol

    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            CalcMode.entries.forEachIndexed { index, calcMode ->
                SegmentedButton(
                    selected = mode == calcMode,
                    onClick = { mode = calcMode },
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = CalcMode.entries.size),
                    modifier = Modifier.testTag("calc_mode_${calcMode.name.lowercase()}")
                ) {
                    Text(calcMode.label, maxLines = 1)
                }
            }
        }

        AnimatedContent(
            targetState = mode,
            label = "calculator_mode_switch",
            modifier = Modifier.weight(1f)
        ) { targetMode ->
            when (targetMode) {
                CalcMode.STANDARD -> StandardCalculatorPane(
                    state = state,
                    currency = currency,
                    customVoiceShortcuts = customVoiceShortcuts,
                    onLaunchVoiceShortcut = onLaunchVoiceShortcut,
                    onAddVoiceShortcut = onAddVoiceShortcut,
                    onEditVoiceShortcut = onEditVoiceShortcut,
                    onManageVoiceShortcuts = onManageVoiceShortcuts,
                    onKey = onKey,
                    onRecallHistory = onRecallHistory,
                    onClearHistory = onClearHistory,
                    onSendToBill = onSendToBill,
                    onSendToKhata = onSendToKhata
                )
                CalcMode.TAX -> TaxCalculatorPane(
                    currency = currency,
                    defaultTaxRate = settings.defaultTaxRate,
                    seedAmount = state.lastEvaluatedValue,
                    onSendToBill = onSendToBill
                )
                CalcMode.MARGIN -> MarginCalculatorPane(
                    currency = currency,
                    seedCost = state.lastEvaluatedValue,
                    onUseInItem = onUseInItem,
                    onSendToBill = onSendToBill
                )
            }
        }
    }
}

@Composable
private fun StandardCalculatorPane(
    state: CalculatorState,
    currency: String,
    customVoiceShortcuts: List<VoiceShortcut>,
    onLaunchVoiceShortcut: (VoiceShortcutLaunch) -> Unit,
    onAddVoiceShortcut: () -> Unit,
    onEditVoiceShortcut: (VoiceShortcut) -> Unit,
    onManageVoiceShortcuts: () -> Unit,
    onKey: (String) -> Unit,
    onRecallHistory: (CalcHistoryEntry) -> Unit,
    onClearHistory: () -> Unit,
    onSendToBill: (String, Double) -> Unit,
    onSendToKhata: (String, Double) -> Unit
) {
    val haptics = LocalHapticFeedback.current
    val currentNumeric = remember(state.expression, state.lastEvaluatedValue) {
        SafeExpressionEvaluator.evaluate(state.expression) ?: state.lastEvaluatedValue
    }

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        VoiceShortcutChipStrip(
            customShortcuts = customVoiceShortcuts,
            onLaunchShortcut = onLaunchVoiceShortcut,
            onAddCustomShortcut = onAddVoiceShortcut,
            onEditCustomShortcut = onEditVoiceShortcut,
            onManageShortcuts = onManageVoiceShortcuts,
            modifier = Modifier.testTag("calc_voice_shortcut_strip")
        )
        // Tape / History strip
        if (state.history.isNotEmpty()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Rounded.History,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(16.dp)
                )
                state.history.take(6).forEach { entry ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerLow,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onRecallHistory(entry) }
                    ) {
                        Text(
                            text = "${entry.expression} = ${entry.result}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                TextButton(onClick = onClearHistory) {
                    Text("Clear", style = MaterialTheme.typography.labelSmall)
                }
            }
        }

        // Display Panel
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.32f)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.End
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "REGISTER",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (currentNumeric != null && currentNumeric > 0.0) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            OutlinedButton(
                                onClick = { onSendToKhata("Calculated Item", currentNumeric) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("calc_send_to_khata_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AccountBalanceWallet,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = stringResource(R.string.calc_send_to_khata),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                            FilledTonalButton(
                                onClick = { onSendToBill("Calculated Item", currentNumeric) },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("calc_send_to_bill_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.AddShoppingCart,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.send_to_bill),
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = state.expression.ifEmpty { "0" },
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontSize = if (state.expression.length > 14) 24.sp else 34.sp,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        textAlign = TextAlign.End,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.testTag("calc_display_text")
                    )
                    if (state.previewResult.isNotEmpty() && !state.justEvaluated) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "= ${state.previewResult}",
                            style = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = MonoFontFamily
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Tactile Keypad
        val rows = listOf(
            listOf("C", "⌫", "%", "÷"),
            listOf("7", "8", "9", "×"),
            listOf("4", "5", "6", "−"),
            listOf("1", "2", "3", "+"),
            listOf("±", "0", ".", "=")
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(0.68f),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            rows.forEach { row ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    row.forEach { key ->
                        val isEquals = key == "="
                        val isOperator = key in listOf("÷", "×", "−", "+")
                        val isUtility = key in listOf("C", "⌫", "%")

                        val bgColor: Color
                        val fgColor: Color
                        when {
                            isEquals -> {
                                bgColor = MaterialTheme.colorScheme.primary
                                fgColor = MaterialTheme.colorScheme.onPrimary
                            }
                            isOperator -> {
                                bgColor = MaterialTheme.colorScheme.primaryContainer
                                fgColor = MaterialTheme.colorScheme.onPrimaryContainer
                            }
                            isUtility -> {
                                bgColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                fgColor = if (key == "C") MaterialTheme.colorScheme.error
                                else MaterialTheme.colorScheme.onSurface
                            }
                            else -> {
                                bgColor = MaterialTheme.colorScheme.surface
                                fgColor = MaterialTheme.colorScheme.onSurface
                            }
                        }

                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = bgColor,
                            border = if (isEquals) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxSize()
                                .clip(RoundedCornerShape(18.dp))
                                .clickable {
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onKey(key)
                                }
                                .testTag("calc_key_$key")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                if (key == "⌫") {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Backspace,
                                        contentDescription = stringResource(R.string.cd_backspace),
                                        tint = fgColor,
                                        modifier = Modifier.size(22.dp)
                                    )
                                } else {
                                    Text(
                                        text = key,
                                        style = MaterialTheme.typography.headlineMedium.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = if (isOperator || isEquals) FontWeight.Bold else FontWeight.SemiBold
                                        ),
                                        color = fgColor
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TaxCalculatorPane(
    currency: String,
    defaultTaxRate: Double,
    seedAmount: Double?,
    onSendToBill: (String, Double) -> Unit
) {
    var amountInput by remember {
        mutableStateOf(if (seedAmount != null && seedAmount > 0.0) formatPlainDecimal(seedAmount) else "100")
    }
    var taxRateInput by remember { mutableStateOf(formatPlainDecimal(defaultTaxRate)) }
    var taxInclusive by remember { mutableStateOf(false) }

    val entered = amountInput.toDoubleOrNull() ?: 0.0
    val rate = (taxRateInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val netAmount: Double
    val taxAmount: Double
    val grossTotal: Double
    if (taxInclusive) {
        grossTotal = entered
        netAmount = if (rate > 0.0) entered / (1.0 + rate / 100.0) else entered
        taxAmount = grossTotal - netAmount
    } else {
        netAmount = entered
        taxAmount = entered * (rate / 100.0)
        grossTotal = netAmount + taxAmount
    }

    val presetRates = listOf(5.0, 8.0, 10.0, 12.0, 18.0, 20.0)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SegmentedButton(
                        selected = !taxInclusive,
                        onClick = { taxInclusive = false },
                        shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2)
                    ) { Text("Add Tax (+)") }
                    SegmentedButton(
                        selected = taxInclusive,
                        onClick = { taxInclusive = true },
                        shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2)
                    ) { Text("Extract Tax") }
                }

                OutlinedTextField(
                    value = amountInput,
                    onValueChange = { amountInput = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                    label = { Text(if (taxInclusive) "Gross amount ($currency)" else "Net amount ($currency)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                OutlinedTextField(
                    value = taxRateInput,
                    onValueChange = { taxRateInput = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Tax / GST rate (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    presetRates.forEach { preset ->
                        FilterChip(
                            selected = (taxRateInput.toDoubleOrNull() ?: -1.0) == preset,
                            onClick = { taxRateInput = formatPlainDecimal(preset) },
                            label = {
                                Text(
                                    "${formatPlainDecimal(preset)}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontFamily = MonoFontFamily)
                                )
                            }
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CalcResultRow("Base / Net price", formatCurrency(netAmount, currency))
                CalcResultRow("Tax (${formatPlainDecimal(rate)}%)", formatCurrency(taxAmount, currency))
                HorizontalDivider(color = MaterialTheme.colorScheme.primary.copy(alpha = 0.22f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Total amount", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text(
                        formatCurrency(grossTotal, currency),
                        style = MaterialTheme.typography.displayMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = { onSendToBill("Taxed Sale Item", netAmount) },
                    enabled = netAmount > 0.0,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Send net price to bill")
                }
            }
        }
    }
}

@Composable
private fun MarginCalculatorPane(
    currency: String,
    seedCost: Double?,
    onUseInItem: (Double) -> Unit,
    onSendToBill: (String, Double) -> Unit
) {
    var costInput by remember {
        mutableStateOf(if (seedCost != null && seedCost > 0.0) formatPlainDecimal(seedCost) else "40")
    }
    var sellingInput by remember { mutableStateOf("65") }
    var discountInput by remember { mutableStateOf("0") }

    val cost = costInput.toDoubleOrNull() ?: 0.0
    val baseSell = sellingInput.toDoubleOrNull() ?: 0.0
    val discountPct = (discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val discountAmt = baseSell * (discountPct / 100.0)
    val finalSell = baseSell - discountAmt
    val profit = finalSell - cost
    val marginPct = if (finalSell > 0.0) (profit / finalSell) * 100.0 else 0.0
    val markupPct = if (cost > 0.0) (profit / cost) * 100.0 else 0.0

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = costInput,
                        onValueChange = { costInput = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text("Cost ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = sellingInput,
                        onValueChange = { sellingInput = it.filter { c -> c.isDigit() || c == '.' }.take(12) },
                        label = { Text("List price ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f)
                    )
                }

                OutlinedTextField(
                    value = discountInput,
                    onValueChange = { discountInput = it.filter { c -> c.isDigit() || c == '.' }.take(6) },
                    label = { Text("Discount (%)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(0.0, 5.0, 10.0, 15.0, 20.0, 25.0).forEach { disc ->
                        FilterChip(
                            selected = (discountInput.toDoubleOrNull() ?: 0.0) == disc,
                            onClick = { discountInput = formatPlainDecimal(disc) },
                            label = { Text("${formatPlainDecimal(disc)}% off") }
                        )
                    }
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = if (profit >= 0.0) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
            else MaterialTheme.colorScheme.errorContainer,
            border = BorderStroke(
                1.dp,
                if (profit >= 0.0) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                else MaterialTheme.colorScheme.error.copy(alpha = 0.25f)
            ),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                CalcResultRow("Final sell price", formatCurrency(finalSell, currency))
                if (discountAmt > 0.0) {
                    CalcResultRow("Customer saves", formatCurrency(discountAmt, currency))
                }
                CalcResultRow("Gross profit", formatCurrency(profit, currency))
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Margin", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            String.format(Locale.getDefault(), "%.1f%%", marginPct),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = if (profit >= 0.0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Markup", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            String.format(Locale.getDefault(), "%.1f%%", markupPct),
                            style = MaterialTheme.typography.headlineLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { onUseInItem(finalSell) },
                        enabled = finalSell > 0.0,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Rounded.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New item")
                    }
                    Button(
                        onClick = { onSendToBill("Priced Item", finalSell) },
                        enabled = finalSell > 0.0,
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier
                            .weight(1f)
                            .height(50.dp)
                    ) {
                        Icon(Icons.Rounded.AddShoppingCart, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Bill it")
                    }
                }
            }
        }
    }
}

@Composable
private fun CalcResultRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold
            )
        )
    }
}
