package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.LocalOffer
import androidx.compose.material.icons.rounded.PauseCircleOutline
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.InventoryItem
import com.example.data.KhataAccount
import com.example.data.PaymentMode
import com.example.data.roundMoneyAmount
import com.example.ui.PendingBillDraft
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatPlainDecimal
import kotlin.math.max

const val MAX_OPEN_BILL_TABS = 10
val QUICK_HOLD_TAGS = listOf("Browsing", "Table 1", "Table 2", "Waiting", "Checking")

/**
 * In-memory draft snapshot for one open tab inside the Multi-Bill Composer.
 * Linked to a Firestore document when [existingBillId] is non-null (resumed held bill).
 */
data class ComposerBillTab(
    val tabId: String,
    val existingBillId: String? = null,
    val existingInvoiceNumber: String? = null,
    val holdTag: String = "",
    val customerName: String = "",
    val customerPhone: String = "",
    val items: List<BillLineItem> = emptyList(),
    val discountInput: String = "0",
    val taxInput: String = "0",
    val notes: String = "",
    val recordToKhata: Boolean = false,
    val paidNowInput: String = "0",
    val selectedKhataAccount: KhataAccount? = null,
    val paymentMode: PaymentMode = PaymentMode.CASH,
    val isDirty: Boolean = false
) {
    val isHeldInCloud: Boolean get() = !existingBillId.isNullOrBlank()
    val hasContent: Boolean
        get() = items.isNotEmpty() ||
            customerName.isNotBlank() ||
            holdTag.isNotBlank() ||
            notes.isNotBlank()
}

fun computeComposerTabLabel(tab: ComposerBillTab, index: Int): String = when {
    tab.holdTag.isNotBlank() -> tab.holdTag.trim()
    tab.customerName.isNotBlank() -> tab.customerName.trim()
    !tab.existingInvoiceNumber.isNullOrBlank() -> tab.existingInvoiceNumber
    else -> "Bill ${index + 1}"
}

fun computeHeldBillLabel(bill: Bill, fallbackIndex: Int): String = when {
    bill.holdTag.isNotBlank() -> bill.holdTag.trim()
    bill.customerName.isNotBlank() &&
        !bill.customerName.equals("Walk-in Customer", ignoreCase = true) -> bill.customerName.trim()
    else -> "Hold ${fallbackIndex + 1}"
}

fun computeComposerGrandTotal(tab: ComposerBillTab): Double {
    val subtotal = tab.items.sumOf { it.lineTotal }
    val discountPct = (tab.discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val taxPct = (tab.taxInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
    val taxable = max(0.0, subtotal - subtotal * (discountPct / 100.0))
    return roundMoneyAmount(taxable + taxable * (taxPct / 100.0))
}

fun computeComposerItemCount(tab: ComposerBillTab): Long =
    tab.items.sumOf { it.quantity.coerceAtLeast(0L) }

fun formatRelativeHoldTime(timestampMillis: Long, nowMillis: Long): String {
    if (timestampMillis <= 0L) return "Just now"
    val diffSec = max(0L, (nowMillis - timestampMillis) / 1000L)
    return when {
        diffSec < 60L -> "Just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86_400L -> "${diffSec / 3600L}h ago"
        else -> "${diffSec / 86_400L}d ago"
    }
}

fun hasSoftStockWarning(line: BillLineItem, inventory: List<InventoryItem>): Boolean {
    if (line.itemId.isBlank()) return false
    val inv = inventory.firstOrNull { it.id == line.itemId } ?: return false
    return line.quantity > inv.quantity
}

fun billToComposerTab(bill: Bill, tabId: String): ComposerBillTab = ComposerBillTab(
    tabId = tabId,
    existingBillId = bill.id,
    existingInvoiceNumber = bill.invoiceNumber,
    holdTag = bill.holdTag,
    customerName = if (bill.customerName.equals("Walk-in Customer", ignoreCase = true)) "" else bill.customerName,
    customerPhone = bill.customerPhone,
    items = bill.items,
    discountInput = if (bill.discountPercent > 0.0) formatPlainDecimal(bill.discountPercent) else "0",
    taxInput = formatPlainDecimal(bill.taxPercent),
    notes = bill.notes,
    recordToKhata = false,
    paidNowInput = "0",
    selectedKhataAccount = null,
    isDirty = false
)

fun draftToComposerTab(
    draft: PendingBillDraft?,
    defaultTaxRate: Double,
    tabId: String
): ComposerBillTab {
    val seedItems = when {
        draft == null -> emptyList()
        draft.items.isNotEmpty() -> draft.items
        draft.customUnitPrice > 0.0 -> listOf(
            BillLineItem(
                itemId = "",
                name = draft.customItemName,
                quantity = 1L,
                unitPrice = draft.customUnitPrice
            )
        )
        else -> emptyList()
    }
    return ComposerBillTab(
        tabId = tabId,
        customerName = draft?.customerName.orEmpty(),
        customerPhone = draft?.customerPhone.orEmpty(),
        items = seedItems,
        discountInput = if (draft != null && draft.discountPercent > 0.0) {
            formatPlainDecimal(draft.discountPercent)
        } else "0",
        taxInput = formatPlainDecimal(defaultTaxRate),
        notes = draft?.notes.orEmpty(),
        recordToKhata = draft?.recordToKhata ?: false,
        isDirty = seedItems.isNotEmpty()
    )
}

/**
 * Reuses an already-open tab for [bill] when possible; otherwise appends a new tab
 * (up to [MAX_OPEN_BILL_TABS]). Returns the updated tab list and active tabId.
 */
fun findOrOpenHeldBillTab(
    currentTabs: List<ComposerBillTab>,
    bill: Bill,
    newTabId: String
): Pair<List<ComposerBillTab>, String> {
    val existing = currentTabs.firstOrNull { it.existingBillId == bill.id }
    if (existing != null) return currentTabs to existing.tabId
    val opened = billToComposerTab(bill, newTabId)
    // If there is only a single pristine empty tab, replace it so the merchant stays focused
    if (currentTabs.size == 1 && !currentTabs.first().hasContent && !currentTabs.first().isHeldInCloud) {
        return listOf(opened) to opened.tabId
    }
    return (currentTabs + opened) to opened.tabId
}

@Composable
internal fun HeldBillsStrip(
    heldBills: List<Bill>,
    currency: String,
    onResumeBill: (Bill) -> Unit,
    onDeleteBill: (Bill) -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(visible = heldBills.isNotEmpty(), modifier = modifier) {
        val nowMs = System.currentTimeMillis()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.PauseCircleOutline,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.secondary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.held_bills_title, heldBills.size),
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = MaterialTheme.colorScheme.onSurface
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                heldBills.forEachIndexed { idx, bill ->
                    val label = computeHeldBillLabel(bill, idx)
                    val itemCount = bill.items.sumOf { it.quantity.coerceAtLeast(0L) }
                    val updatedMs = (bill.updatedAt ?: bill.createdAt)?.toDate()?.time ?: 0L
                    val elapsed = formatRelativeHoldTime(updatedMs, nowMs)

                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .widthIn(min = 172.dp, max = 224.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable { onResumeBill(bill) }
                            .testTag("held_bill_card_${bill.id}")
                    ) {
                        Column(
                            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = { onDeleteBill(bill) },
                                    modifier = Modifier.testTag("held_bill_delete_${bill.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.DeleteOutline,
                                        contentDescription = stringResource(R.string.cd_discard_held_bill),
                                        tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (bill.customerName.isNotBlank() &&
                                !bill.customerName.equals(label, ignoreCase = true) &&
                                !bill.customerName.equals("Walk-in Customer", ignoreCase = true)
                            ) {
                                Text(
                                    text = bill.customerName,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.85f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(end = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "$itemCount item${if (itemCount == 1L) "" else "s"} • $elapsed",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f)
                                )
                                Text(
                                    text = formatCurrency(bill.total, currency),
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun ComposerBillTabStrip(
    tabs: List<ComposerBillTab>,
    activeTabId: String,
    currency: String,
    onSelectTab: (String) -> Unit,
    onAddTab: () -> Unit,
    onCloseTab: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEachIndexed { idx, tab ->
            val isActive = tab.tabId == activeTabId
            val label = computeComposerTabLabel(tab, idx)
            val total = computeComposerGrandTotal(tab)
            val bg = if (isActive) {
                MaterialTheme.colorScheme.primaryContainer
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
            val borderCol = if (isActive) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
            val fg = if (isActive) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            }

            Surface(
                shape = RoundedCornerShape(12.dp),
                color = bg,
                border = BorderStroke(if (isActive) 1.5.dp else 1.dp, borderCol),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectTab(tab.tabId) }
                    .testTag("composer_tab_$idx")
            ) {
                Row(
                    modifier = Modifier.padding(
                        start = 10.dp,
                        end = if (tabs.size > 1) 2.dp else 10.dp,
                        top = 6.dp,
                        bottom = 6.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    if (tab.isDirty) {
                        Box(
                            modifier = Modifier
                                .size(7.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                        )
                    } else if (tab.isHeldInCloud) {
                        Icon(
                            imageVector = Icons.Rounded.PauseCircleOutline,
                            contentDescription = null,
                            tint = fg.copy(alpha = 0.8f),
                            modifier = Modifier.size(14.dp)
                        )
                    }
                    Column {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium
                            ),
                            color = fg,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.widthIn(max = 108.dp)
                        )
                        Text(
                            text = formatCurrency(total, currency),
                            style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                            color = fg.copy(alpha = 0.8f)
                        )
                    }
                    if (tabs.size > 1) {
                        IconButton(
                            onClick = { onCloseTab(tab.tabId) },
                            modifier = Modifier.testTag("composer_tab_close_$idx")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = stringResource(R.string.cd_close_bill_tab),
                                tint = fg.copy(alpha = 0.7f),
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }
            }
        }

        val canAdd = tabs.size < MAX_OPEN_BILL_TABS
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                if (canAdd) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
                else MaterialTheme.colorScheme.outlineVariant
            ),
            modifier = Modifier
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable(enabled = canAdd, onClick = onAddTab)
                .testTag("composer_add_tab_button")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Add,
                    contentDescription = stringResource(R.string.cd_new_bill_tab),
                    tint = if (canAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.composer_new_tab),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = if (canAdd) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
internal fun HoldTagSection(
    holdTag: String,
    onHoldTagChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        OutlinedTextField(
            value = holdTag,
            onValueChange = { onHoldTagChange(it.take(40)) },
            label = { Text(stringResource(R.string.hold_tag_label)) },
            placeholder = { Text(stringResource(R.string.hold_tag_placeholder)) },
            leadingIcon = {
                Icon(
                    imageVector = Icons.Rounded.LocalOffer,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
            },
            trailingIcon = {
                if (holdTag.isNotEmpty()) {
                    IconButton(onClick = { onHoldTagChange("") }) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear hold tag",
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("bill_hold_tag_input")
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            QUICK_HOLD_TAGS.forEach { preset ->
                FilterChip(
                    selected = holdTag.equals(preset, ignoreCase = true),
                    onClick = {
                        onHoldTagChange(if (holdTag.equals(preset, ignoreCase = true)) "" else preset)
                    },
                    label = { Text(preset, maxLines = 1) },
                    modifier = Modifier.testTag("hold_tag_chip_${preset.lowercase().replace(" ", "_")}")
                )
            }
        }
    }
}
