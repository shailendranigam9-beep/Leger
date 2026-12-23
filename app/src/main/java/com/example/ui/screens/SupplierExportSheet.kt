package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BusinessSettings
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SupplierExportSheet(
    supplier: SupplierLedgerSummary,
    settings: BusinessSettings,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol

    var selectedFormat by remember { mutableStateOf(StatementExportFormat.PDF) }
    var selectedPreset by remember { mutableStateOf(StatementDatePreset.ALL_TIME) }
    var customStartUtc by remember { mutableStateOf<Long?>(null) }
    var customEndUtc by remember { mutableStateOf<Long?>(null) }
    var showDatePicker by remember { mutableStateOf(false) }

    var isExporting by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    val resolvedRange = remember(selectedPreset, customStartUtc, customEndUtc) {
        resolveStatementDateRange(
            preset = selectedPreset,
            customStartUtcMillis = customStartUtc,
            customEndUtcMillis = customEndUtc
        )
    }

    val previewReport = remember(supplier, settings, resolvedRange) {
        buildSupplierStatementReport(
            supplier = supplier,
            settings = settings,
            dateRange = resolvedRange
        )
    }

    val genericErrorText = stringResource(R.string.export_error_generic)
    val noAppErrorText = stringResource(R.string.export_error_no_app)

    ModalBottomSheet(
        onDismissRequest = { if (!isExporting) onDismiss() },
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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Header
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = stringResource(R.string.export_statement_title),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = supplier.displayName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            // Format selection
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = stringResource(R.string.export_format_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FormatOptionCard(
                        icon = Icons.Rounded.PictureAsPdf,
                        title = stringResource(R.string.export_format_pdf),
                        subtitle = stringResource(R.string.export_format_pdf_desc),
                        selected = selectedFormat == StatementExportFormat.PDF,
                        enabled = !isExporting,
                        onClick = {
                            selectedFormat = StatementExportFormat.PDF
                            errorMessage = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_format_pdf")
                    )
                    FormatOptionCard(
                        icon = Icons.Rounded.TableChart,
                        title = stringResource(R.string.export_format_csv),
                        subtitle = stringResource(R.string.export_format_csv_desc),
                        selected = selectedFormat == StatementExportFormat.CSV,
                        enabled = !isExporting,
                        onClick = {
                            selectedFormat = StatementExportFormat.CSV
                            errorMessage = null
                        },
                        modifier = Modifier
                            .weight(1f)
                            .testTag("export_format_csv")
                    )
                }
            }

            // Date range presets
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = stringResource(R.string.export_date_range_label),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    StatementDatePreset.entries.forEach { preset ->
                        val isCustom = preset == StatementDatePreset.CUSTOM
                        FilterChip(
                            selected = selectedPreset == preset,
                            onClick = {
                                if (isExporting) return@FilterChip
                                errorMessage = null
                                if (isCustom) {
                                    showDatePicker = true
                                } else {
                                    selectedPreset = preset
                                }
                            },
                            leadingIcon = if (isCustom) {
                                {
                                    Icon(
                                        imageVector = Icons.Rounded.CalendarMonth,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            } else null,
                            label = {
                                Text(
                                    when (preset) {
                                        StatementDatePreset.ALL_TIME -> stringResource(R.string.export_range_all_time)
                                        StatementDatePreset.THIS_MONTH -> stringResource(R.string.export_range_this_month)
                                        StatementDatePreset.LAST_30_DAYS -> stringResource(R.string.export_range_last_30_days)
                                        StatementDatePreset.LAST_90_DAYS -> stringResource(R.string.export_range_last_90_days)
                                        StatementDatePreset.CUSTOM -> stringResource(R.string.export_range_custom)
                                    }
                                )
                            },
                            modifier = Modifier.testTag("export_range_${preset.name.lowercase()}")
                        )
                    }
                }
            }

            // Live statement preview card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = previewReport.periodLabel,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${previewReport.totalTransactions} row${if (previewReport.totalTransactions == 1) "" else "s"}",
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    SummaryRow(
                        label = "Purchased (${previewReport.purchaseCount})",
                        value = formatCurrency(previewReport.totalPurchased, currency)
                    )
                    SummaryRow(
                        label = "Returns (${previewReport.returnCount})",
                        value = formatCurrency(previewReport.totalReturns, currency),
                        valueColor = if (previewReport.totalReturns > 0.005) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onSurface
                    )
                    val (netLabel, netDisplay, netColor) = when (previewReport.balanceStatus) {
                        SupplierBalanceStatus.PAYABLE -> Triple(
                            "Net Payable",
                            formatCurrency(previewReport.netBalance, currency),
                            MaterialTheme.colorScheme.error
                        )
                        SupplierBalanceStatus.CREDIT -> Triple(
                            "Credit Owed",
                            formatCurrency(-previewReport.netBalance, currency),
                            MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        SupplierBalanceStatus.SETTLED -> Triple(
                            "Net Balance",
                            "Settled",
                            MaterialTheme.colorScheme.primary
                        )
                    }
                    SummaryRow(
                        label = netLabel,
                        value = netDisplay,
                        emphasize = true,
                        valueColor = netColor
                    )
                }
            }

            if (previewReport.totalTransactions == 0) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.55f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = stringResource(R.string.export_empty_period_notice),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(12.dp)
                    )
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

            // Primary export button
            Button(
                onClick = {
                    if (isExporting) return@Button
                    errorMessage = null
                    isExporting = true
                    val reportSnapshot = previewReport.copy(generatedAtMillis = System.currentTimeMillis())
                    val formatSnapshot = selectedFormat
                    scope.launch {
                        val result = runCatching {
                            withContext(Dispatchers.IO) {
                                exportAndPrepareShareUri(context, reportSnapshot, formatSnapshot)
                            }
                        }
                        isExporting = false
                        result.onSuccess { (file, uri) ->
                            val launched = launchExportShareSheet(
                                context = context,
                                fileName = file.name,
                                uri = uri,
                                format = formatSnapshot,
                                supplierName = reportSnapshot.supplierName
                            )
                            if (launched) {
                                onDismiss()
                            } else {
                                errorMessage = noAppErrorText
                            }
                        }.onFailure {
                            errorMessage = genericErrorText
                        }
                    }
                },
                enabled = !isExporting,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .testTag("export_confirm_button")
            ) {
                if (isExporting) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Generating ${selectedFormat.label}…")
                } else {
                    Icon(
                        imageVector = if (selectedFormat == StatementExportFormat.PDF) Icons.Rounded.PictureAsPdf
                        else Icons.Rounded.TableChart,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (selectedFormat == StatementExportFormat.PDF) {
                            stringResource(R.string.export_cta_pdf)
                        } else {
                            stringResource(R.string.export_cta_csv)
                        }
                    )
                }
            }

            // Secondary quick plain-text share option
            TextButton(
                onClick = {
                    if (isExporting) return@TextButton
                    val text = formatStatementReportPlainText(previewReport)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "${supplier.displayName} — Supplier Statement")
                        putExtra(Intent.EXTRA_TEXT, text)
                    }
                    try {
                        context.startActivity(Intent.createChooser(intent, "Share statement"))
                        onDismiss()
                    } catch (_: ActivityNotFoundException) {
                        errorMessage = noAppErrorText
                    }
                },
                enabled = !isExporting,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .heightIn(min = 48.dp)
                    .testTag("export_share_text_button")
            ) {
                Icon(
                    imageVector = Icons.Rounded.Share,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.export_share_plain_text))
            }
        }
    }

    if (showDatePicker) {
        val pickerState = rememberDateRangePickerState(
            initialSelectedStartDateMillis = customStartUtc,
            initialSelectedEndDateMillis = customEndUtc
        )
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        val start = pickerState.selectedStartDateMillis
                        if (start != null) {
                            customStartUtc = start
                            customEndUtc = pickerState.selectedEndDateMillis ?: start
                            selectedPreset = StatementDatePreset.CUSTOM
                        }
                        showDatePicker = false
                    },
                    enabled = pickerState.selectedStartDateMillis != null,
                    modifier = Modifier.testTag("export_apply_dates_button")
                ) {
                    Text(stringResource(R.string.export_apply_dates))
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        ) {
            DateRangePicker(
                state = pickerState,
                title = {
                    Text(
                        text = stringResource(R.string.export_pick_dates),
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp)
                    )
                },
                showModeToggle = true,
                modifier = Modifier.height(460.dp)
            )
        }
    }
}

@Composable
private fun FormatOptionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val container = if (selected) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
    else MaterialTheme.colorScheme.surface
    val borderColor = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.outlineVariant
    val iconTint = if (selected) MaterialTheme.colorScheme.primary
    else MaterialTheme.colorScheme.onSurfaceVariant

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, borderColor),
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled, onClick = onClick)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
                if (selected) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}
