package com.example.ui.screens

import android.content.Intent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocalShipping
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.PurchaseReturn
import com.example.data.ReturnSettlementStatus
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import com.example.util.formatShortDate

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewPurchaseActionSheet(
    onDismiss: () -> Unit,
    onNewPurchase: () -> Unit,
    onNewDebitNote: () -> Unit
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
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp)
                .navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = "Add record",
                style = MaterialTheme.typography.headlineSmall
            )
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onNewPurchase)
                    .testTag("action_new_purchase")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalShipping,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.purchase_add_title),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                        Text(
                            text = "Add stock from a supplier bill and update cost prices",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.8f)
                        )
                    }
                }
            }
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable(onClick = onNewDebitNote)
                    .testTag("action_new_debit_note")
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.AssignmentReturn,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.size(26.dp)
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.purchase_new_debit_note),
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        Text(
                            text = "Log damaged or unsold returns and auto-deduct stock",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onTertiaryContainer.copy(alpha = 0.82f)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun PurchaseReturnCard(
    purchaseReturn: PurchaseReturn,
    currency: String,
    onClick: () -> Unit
) {
    val (statusBg, statusFg) = returnStatusColors(purchaseReturn.status)
    val itemCount = purchaseReturn.items.sumOf { it.quantity }
    val borderColor = if (purchaseReturn.isPendingCredit) {
        MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("purchase_return_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = stringResource(R.string.purchase_return_badge),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        StatusBadge(
                            text = purchaseReturn.status.label.uppercase(),
                            containerColor = statusBg,
                            contentColor = statusFg
                        )
                    }
                    Text(
                        text = purchaseReturn.supplierName,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = buildString {
                        if (purchaseReturn.returnNumber.isNotBlank()) append("${purchaseReturn.returnNumber} • ")
                        if (purchaseReturn.linkedInvoiceNumber.isNotBlank()) append("Bill #${purchaseReturn.linkedInvoiceNumber} • ")
                        append(purchaseReturn.returnReason.label)
                        append(" • ")
                        append(formatShortDate(purchaseReturn.createdAt))
                    }
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "-${formatCurrency(purchaseReturn.total, currency)}",
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (purchaseReturn.isPendingCredit) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "$itemCount unit${if (itemCount == 1L) "" else "s"} returned",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PurchaseReturnDetailSheet(
    purchaseReturn: PurchaseReturn,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onUpdateStatus: (ReturnSettlementStatus) -> Unit,
    onSaveNotes: (String) -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val currency = settings.currencySymbol
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var notesDraft by remember(purchaseReturn.id, purchaseReturn.notes) { mutableStateOf(purchaseReturn.notes) }
    val (statusBg, statusFg) = returnStatusColors(purchaseReturn.status)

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusBadge(
                            text = stringResource(R.string.purchase_return_badge),
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer
                        )
                        StatusBadge(
                            text = purchaseReturn.status.label.uppercase(),
                            containerColor = statusBg,
                            contentColor = statusFg
                        )
                    }
                    Text(
                        text = purchaseReturn.supplierName,
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    val subtitle = buildString {
                        if (purchaseReturn.returnNumber.isNotBlank()) append("${purchaseReturn.returnNumber} • ")
                        if (purchaseReturn.linkedInvoiceNumber.isNotBlank()) append("Bill #${purchaseReturn.linkedInvoiceNumber} • ")
                        append(formatDateTime(purchaseReturn.createdAt))
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "Reason: ${purchaseReturn.returnReason.label}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (purchaseReturn.supplierPhone.isNotBlank()) {
                        Text(
                            text = purchaseReturn.supplierPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Row {
                    IconButton(
                        onClick = {
                            val summary = buildDebitNoteShareText(purchaseReturn, settings)
                            val intent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, summary)
                            }
                            context.startActivity(Intent.createChooser(intent, "Share Debit Note"))
                        },
                        modifier = Modifier.testTag("return_share_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_debit_note)
                        )
                    }
                    IconButton(
                        onClick = onRequestDelete,
                        modifier = Modifier.testTag("return_delete_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_debit_note),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            // Itemized summary
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Returned items (${purchaseReturn.items.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    purchaseReturn.items.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = line.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${line.quantity} × ${formatCurrency(line.unitCost, currency)}",
                                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = formatCurrency(line.lineTotal, currency),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow("Subtotal", formatCurrency(purchaseReturn.subtotal, currency))
                    if (purchaseReturn.taxPercent > 0.0) {
                        SummaryRow(
                            "Tax (${formatPlainDecimal(purchaseReturn.taxPercent)}%)",
                            formatCurrency(purchaseReturn.taxAmount, currency)
                        )
                    }
                    SummaryRow(
                        label = "Debit Note total",
                        value = formatCurrency(purchaseReturn.total, currency),
                        emphasize = true,
                        valueColor = if (purchaseReturn.isPendingCredit) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Settlement status progression actions
            if (purchaseReturn.isPendingCredit) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalButton(
                        onClick = { onUpdateStatus(ReturnSettlementStatus.ADJUSTED) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("return_mark_adjusted_button")
                    ) {
                        Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.purchase_mark_adjusted), maxLines = 1)
                    }
                    Button(
                        onClick = { onUpdateStatus(ReturnSettlementStatus.REFUNDED) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("return_mark_refunded_button")
                    ) {
                        Icon(
                            Icons.Rounded.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(stringResource(R.string.purchase_mark_refunded), maxLines = 1)
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { onUpdateStatus(ReturnSettlementStatus.PENDING_CREDIT) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("return_reopen_pending_button")
                ) {
                    Icon(
                        Icons.Rounded.Restore,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.purchase_reopen_pending))
                }
            }

            OutlinedTextField(
                value = notesDraft,
                onValueChange = { notesDraft = it.take(300) },
                label = { Text("Notes") },
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            if (notesDraft.trim() != purchaseReturn.notes.trim()) {
                OutlinedButton(
                    onClick = { onSaveNotes(notesDraft) },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("return_save_notes_button")
                ) {
                    Text("Save notes")
                }
            }
        }
    }
}

@Composable
private fun returnStatusColors(status: ReturnSettlementStatus) = when (status) {
    ReturnSettlementStatus.PENDING_CREDIT ->
        MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    ReturnSettlementStatus.ADJUSTED, ReturnSettlementStatus.REFUNDED ->
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
}

private fun buildDebitNoteShareText(purchaseReturn: PurchaseReturn, settings: BusinessSettings): String {
    val c = settings.currencySymbol
    return buildString {
        appendLine("${settings.businessName} — Debit Note / Purchase Return")
        if (purchaseReturn.returnNumber.isNotBlank()) appendLine("Debit Note #: ${purchaseReturn.returnNumber}")
        if (purchaseReturn.linkedInvoiceNumber.isNotBlank()) appendLine("Ref Bill #: ${purchaseReturn.linkedInvoiceNumber}")
        appendLine("Supplier: ${purchaseReturn.supplierName}")
        if (purchaseReturn.supplierPhone.isNotBlank()) appendLine("Phone: ${purchaseReturn.supplierPhone}")
        appendLine("Date: ${formatDateTime(purchaseReturn.createdAt)}")
        appendLine("Reason: ${purchaseReturn.returnReason.label}")
        appendLine("Status: ${purchaseReturn.status.label}")
        appendLine("----------------")
        purchaseReturn.items.forEach { item ->
            appendLine("${item.name} — ${item.quantity} x ${formatCurrency(item.unitCost, c)} = ${formatCurrency(item.lineTotal, c)}")
        }
        appendLine("----------------")
        appendLine("Subtotal: ${formatCurrency(purchaseReturn.subtotal, c)}")
        if (purchaseReturn.taxPercent > 0.0) {
            appendLine("Tax (${formatPlainDecimal(purchaseReturn.taxPercent)}%): ${formatCurrency(purchaseReturn.taxAmount, c)}")
        }
        appendLine("Total Credit Claim: ${formatCurrency(purchaseReturn.total, c)}")
        if (purchaseReturn.notes.isNotBlank()) appendLine("Notes: ${purchaseReturn.notes}")
    }.trim()
}
