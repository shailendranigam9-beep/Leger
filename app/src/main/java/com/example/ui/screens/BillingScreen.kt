package com.example.ui.screens

import android.content.Intent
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import com.example.ui.printing.ThermalPrintSheet
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.KhataAccount
import com.example.data.KhataEntry
import com.example.data.UiState
import com.example.data.VoiceShortcut
import com.example.ui.PendingBillDraft
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.components.StockStepper
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import kotlinx.coroutines.flow.Flow
import kotlin.math.max

private enum class BillingSubTab {
    INVOICES,
    KHATA
}

@Composable
fun BillingScreen(
    billsState: UiState<List<Bill>>,
    inventoryState: UiState<List<InventoryItem>>,
    khataAccountsState: UiState<List<KhataAccount>>,
    settings: BusinessSettings,
    isBusy: Boolean,
    openComposerTrigger: Boolean,
    prefilledDraft: PendingBillDraft?,
    onComposerTriggerConsumed: () -> Unit,
    onPrefilledDraftConsumed: () -> Unit,
    requestedSubTab: com.example.ui.BillingTabTarget? = null,
    onRequestedSubTabConsumed: () -> Unit = {},
    resumeHeldBillTrigger: Bill? = null,
    onResumeHeldBillConsumed: () -> Unit = {},
    onOpenCalculator: () -> Unit,
    onOpenVoiceBilling: () -> Unit,
    onOpenScanner: () -> Unit = {},
    customVoiceShortcuts: List<VoiceShortcut> = emptyList(),
    onLaunchVoiceShortcut: (VoiceShortcutLaunch) -> Unit = {},
    onAddVoiceShortcut: () -> Unit = {},
    onEditVoiceShortcut: (VoiceShortcut) -> Unit = {},
    onManageVoiceShortcuts: () -> Unit = {},
    observeKhataEntries: (String) -> Flow<List<KhataEntry>>,
    onCreateBill: (
        customerName: String,
        customerPhone: String,
        status: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        recordToKhata: Boolean,
        amountPaidNow: Double,
        khataAccountSnapshot: KhataAccount?,
        paymentMode: com.example.data.PaymentMode,
        onSuccess: () -> Unit
    ) -> Unit,
    onHoldBill: (
        existingBillId: String?,
        existingInvoiceNumber: String?,
        holdTag: String,
        customerName: String,
        customerPhone: String,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        onSuccess: (billId: String, invoiceNumber: String) -> Unit
    ) -> Unit,
    onFinalizeHeldBill: (
        billId: String,
        invoiceNumber: String,
        customerName: String,
        customerPhone: String,
        targetStatus: BillStatus,
        items: List<BillLineItem>,
        discountPercent: Double,
        taxPercent: Double,
        notes: String,
        recordToKhata: Boolean,
        amountPaidNow: Double,
        khataAccountSnapshot: KhataAccount?,
        paymentMode: com.example.data.PaymentMode,
        onSuccess: () -> Unit
    ) -> Unit,
    onMarkPaid: (String, com.example.data.PaymentMode, () -> Unit) -> Unit,
    onUpdateNotes: (String, String, () -> Unit) -> Unit,
    onDeleteBill: (String, () -> Unit) -> Unit,
    onSaveKhataCustomer: (
        existingId: String?,
        name: String,
        phone: String,
        notes: String,
        openingCredit: Double,
        onSuccess: () -> Unit
    ) -> Unit,
    onRecordKhataPayment: (
        account: KhataAccount,
        amount: Double,
        isSettlement: Boolean,
        note: String,
        paymentMode: com.example.data.PaymentMode,
        onSuccess: () -> Unit
    ) -> Unit,
    onRecordStandaloneKhataCredit: (
        account: KhataAccount,
        amount: Double,
        note: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onDeleteKhataAccount: (customerId: String, customerName: String, onSuccess: () -> Unit) -> Unit,
    onNotify: (String) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val bills = (billsState as? UiState.Success)?.data ?: emptyList()
    val inventory = (inventoryState as? UiState.Success)?.data ?: emptyList()
    val khataAccounts = (khataAccountsState as? UiState.Success)?.data ?: emptyList()
    val khataDueCount = remember(khataAccounts) { khataAccounts.count { it.hasDueBalance } }

    var activeSubTab by remember { mutableStateOf(BillingSubTab.INVOICES) }
    var searchQuery by remember { mutableStateOf("") }
    var statusFilter by remember { mutableStateOf<BillStatus?>(null) }
    var showComposer by remember { mutableStateOf(false) }
    var nextTabSeq by remember { mutableStateOf(1) }
    var composerTabs by remember {
        mutableStateOf(listOf(draftToComposerTab(null, settings.defaultTaxRate, "tab_0")))
    }
    var activeTabId by remember { mutableStateOf("tab_0") }
    var selectedBillId by remember { mutableStateOf<String?>(null) }
    var billToDelete by remember { mutableStateOf<Bill?>(null) }
    var billToPrint by remember { mutableStateOf<Bill?>(null) }

    val selectedBill = bills.firstOrNull { it.id == selectedBillId }
    val heldBills by remember(bills) {
        derivedStateOf {
            bills.filter { it.isHeld }
                .sortedByDescending { (it.updatedAt ?: it.createdAt)?.toDate()?.time ?: 0L }
        }
    }

    fun openBlankTabOrFocusComposer(draft: PendingBillDraft?) {
        val newId = "tab_${nextTabSeq++}"
        val freshTab = draftToComposerTab(draft, settings.defaultTaxRate, newId)
        composerTabs = if (draft != null) {
            if (composerTabs.size == 1 && !composerTabs.first().hasContent && !composerTabs.first().isHeldInCloud) {
                listOf(freshTab)
            } else {
                (composerTabs + freshTab).takeLast(MAX_OPEN_BILL_TABS)
            }
        } else if (composerTabs.isEmpty()) {
            listOf(freshTab)
        } else {
            composerTabs
        }
        activeTabId = if (draft != null) freshTab.tabId else composerTabs.last().tabId
        showComposer = true
    }

    fun resumeHeldBill(bill: Bill) {
        val newId = "tab_${nextTabSeq++}"
        val (updatedTabs, targetId) = findOrOpenHeldBillTab(composerTabs, bill, newId)
        composerTabs = updatedTabs
        activeTabId = targetId
        showComposer = true
    }

    LaunchedEffect(openComposerTrigger) {
        if (openComposerTrigger) {
            openBlankTabOrFocusComposer(prefilledDraft)
            onComposerTriggerConsumed()
            if (prefilledDraft != null) onPrefilledDraftConsumed()
        }
    }

    LaunchedEffect(requestedSubTab) {
        when (requestedSubTab) {
            com.example.ui.BillingTabTarget.INVOICES -> {
                activeSubTab = BillingSubTab.INVOICES
                statusFilter = null
                onRequestedSubTabConsumed()
            }
            com.example.ui.BillingTabTarget.HELD -> {
                activeSubTab = BillingSubTab.INVOICES
                statusFilter = BillStatus.DRAFT
                onRequestedSubTabConsumed()
            }
            com.example.ui.BillingTabTarget.KHATA -> {
                activeSubTab = BillingSubTab.KHATA
                onRequestedSubTabConsumed()
            }
            null -> Unit
        }
    }

    LaunchedEffect(resumeHeldBillTrigger) {
        resumeHeldBillTrigger?.let { bill ->
            activeSubTab = BillingSubTab.INVOICES
            resumeHeldBill(bill)
            onResumeHeldBillConsumed()
        }
    }

    val filteredBills by remember(bills, searchQuery, statusFilter) {
        derivedStateOf {
            val q = searchQuery.trim().lowercase()
            bills.filter { bill ->
                val matchesStatus = statusFilter == null || bill.billStatus == statusFilter
                val matchesQuery = q.isEmpty() ||
                    bill.customerName.lowercase().contains(q) ||
                    bill.invoiceNumber.lowercase().contains(q) ||
                    bill.holdTag.lowercase().contains(q)
                matchesStatus && matchesQuery
            }
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        SingleChoiceSegmentedButtonRow(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
        ) {
            SegmentedButton(
                selected = activeSubTab == BillingSubTab.INVOICES,
                onClick = { activeSubTab = BillingSubTab.INVOICES },
                shape = SegmentedButtonDefaults.itemShape(index = 0, count = 2),
                modifier = Modifier.testTag("billing_tab_invoices")
            ) {
                Text(stringResource(R.string.billing_tab_invoices), maxLines = 1)
            }
            SegmentedButton(
                selected = activeSubTab == BillingSubTab.KHATA,
                onClick = { activeSubTab = BillingSubTab.KHATA },
                shape = SegmentedButtonDefaults.itemShape(index = 1, count = 2),
                modifier = Modifier.testTag("billing_tab_khata")
            ) {
                val label = if (khataDueCount > 0) {
                    "${stringResource(R.string.billing_tab_khata)} ($khataDueCount)"
                } else {
                    stringResource(R.string.billing_tab_khata)
                }
                Text(label, maxLines = 1)
            }
        }

        if (activeSubTab == BillingSubTab.KHATA) {
            KhataTabContent(
                khataAccountsState = khataAccountsState,
                settings = settings,
                isBusy = isBusy,
                observeKhataEntries = observeKhataEntries,
                onSaveCustomer = onSaveKhataCustomer,
                onRecordPayment = onRecordKhataPayment,
                onRecordCredit = onRecordStandaloneKhataCredit,
                onDeleteAccount = onDeleteKhataAccount,
                onNotify = onNotify,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            )
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
            ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search customer or invoice #") },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = stringResource(R.string.cd_clear_search)
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("billing_search_input")
                )

                VoiceShortcutChipStrip(
                    customShortcuts = customVoiceShortcuts,
                    onLaunchShortcut = onLaunchVoiceShortcut,
                    onAddCustomShortcut = onAddVoiceShortcut,
                    onEditCustomShortcut = onEditVoiceShortcut,
                    onManageShortcuts = onManageVoiceShortcuts,
                    modifier = Modifier.testTag("billing_voice_shortcut_strip")
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    FilterChip(
                        selected = statusFilter == null,
                        onClick = { statusFilter = null },
                        label = { Text("All (${bills.size})") }
                    )
                    BillStatus.entries.forEach { st ->
                        val count = bills.count { it.billStatus == st }
                        val chipLabel = if (st == BillStatus.DRAFT) "Held ($count)" else "${st.label} ($count)"
                        FilterChip(
                            selected = statusFilter == st,
                            onClick = { statusFilter = st },
                            label = { Text(chipLabel) }
                        )
                    }
                }
            }

            // Quick-resume strip for cloud-synced Held/Parked bills
            HeldBillsStrip(
                heldBills = heldBills,
                currency = currency,
                onResumeBill = ::resumeHeldBill,
                onDeleteBill = { billToDelete = it },
                modifier = Modifier.testTag("billing_held_strip")
            )

            when (billsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    ErrorBanner(message = billsState.message)
                }
                is UiState.Success -> {
                    if (filteredBills.isEmpty()) {
                        EmptyStateCard(
                            title = if (bills.isEmpty()) stringResource(R.string.empty_bills_title)
                            else "No matching invoices",
                            description = if (bills.isEmpty()) stringResource(R.string.empty_bills_desc)
                            else "Try another search query or status tab.",
                            actionLabel = if (bills.isEmpty()) "New bill" else null,
                            onAction = if (bills.isEmpty()) {
                                { openBlankTabOrFocusComposer(null) }
                            } else null
                        )
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            item {
                                Text(
                                    text = "${filteredBills.size} invoice${if (filteredBills.size == 1) "" else "s"} • Sum ${formatCurrency(filteredBills.sumOf { it.total }, currency)}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                                )
                            }
                            items(filteredBills, key = { it.id }) { bill ->
                                BillListCard(
                                    bill = bill,
                                    currency = currency,
                                    onClick = { selectedBillId = bill.id }
                                )
                            }
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp),
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            FloatingActionButton(
                onClick = onOpenScanner,
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("scan_bill_fab")
            ) {
                Icon(Icons.Rounded.QrCodeScanner, contentDescription = stringResource(R.string.cd_open_scanner))
            }
            FloatingActionButton(
                onClick = onOpenVoiceBilling,
                containerColor = MaterialTheme.colorScheme.primaryContainer,
                contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .size(52.dp)
                    .testTag("voice_bill_fab")
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = "Voice billing")
            }
            FloatingActionButton(
                onClick = { openBlankTabOrFocusComposer(null) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.testTag("new_bill_fab")
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Create new bill")
            }
        }
    }
    }
    }

    if (showComposer) {
        MultiBillComposerSheet(
            settings = settings,
            inventory = inventory,
            khataAccounts = khataAccounts,
            tabs = composerTabs,
            activeTabId = activeTabId,
            isBusy = isBusy,
            onUpdateTabs = { nextTabs, nextActiveId ->
                composerTabs = nextTabs
                activeTabId = nextActiveId
            },
            onCreateBlankTab = {
                if (composerTabs.size < MAX_OPEN_BILL_TABS) {
                    val newId = "tab_${nextTabSeq++}"
                    val blank = draftToComposerTab(null, settings.defaultTaxRate, newId)
                    composerTabs = composerTabs + blank
                    activeTabId = newId
                }
            },
            onOpenCalculator = {
                showComposer = false
                onOpenCalculator()
            },
            onDismiss = { showComposer = false },
            onHoldTab = { tab ->
                val discountPct = (tab.discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                val taxPct = (tab.taxInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                onHoldBill(
                    tab.existingBillId,
                    tab.existingInvoiceNumber,
                    tab.holdTag,
                    tab.customerName,
                    tab.customerPhone,
                    tab.items,
                    discountPct,
                    taxPct,
                    tab.notes
                ) { _, _ ->
                    val remaining = composerTabs.filterNot { it.tabId == tab.tabId }
                    if (remaining.isEmpty()) {
                        val freshId = "tab_${nextTabSeq++}"
                        composerTabs = listOf(draftToComposerTab(null, settings.defaultTaxRate, freshId))
                        activeTabId = freshId
                        showComposer = false
                    } else {
                        composerTabs = remaining
                        activeTabId = remaining.last().tabId
                    }
                }
            },
            onFinalizeTab = { tab, targetStatus ->
                val discountPct = (tab.discountInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                val taxPct = (tab.taxInput.toDoubleOrNull() ?: 0.0).coerceIn(0.0, 100.0)
                val paidNow = (tab.paidNowInput.toDoubleOrNull() ?: 0.0).coerceAtLeast(0.0)
                val matchedKhata = tab.selectedKhataAccount?.takeIf {
                    it.customerName.equals(tab.customerName.trim(), ignoreCase = true) ||
                        (tab.customerPhone.isNotBlank() && it.customerPhone == tab.customerPhone.trim())
                }
                val afterFinalize = {
                    val remaining = composerTabs.filterNot { it.tabId == tab.tabId }
                    if (remaining.isEmpty()) {
                        val freshId = "tab_${nextTabSeq++}"
                        composerTabs = listOf(draftToComposerTab(null, settings.defaultTaxRate, freshId))
                        activeTabId = freshId
                        showComposer = false
                    } else {
                        composerTabs = remaining
                        activeTabId = remaining.last().tabId
                    }
                    if (tab.recordToKhata) {
                        activeSubTab = BillingSubTab.KHATA
                    }
                }

                if (!tab.existingBillId.isNullOrBlank()) {
                    onFinalizeHeldBill(
                        tab.existingBillId,
                        tab.existingInvoiceNumber.orEmpty(),
                        tab.customerName,
                        tab.customerPhone,
                        targetStatus,
                        tab.items,
                        discountPct,
                        taxPct,
                        tab.notes,
                        tab.recordToKhata,
                        paidNow,
                        matchedKhata,
                        tab.paymentMode,
                        afterFinalize
                    )
                } else {
                    onCreateBill(
                        tab.customerName,
                        tab.customerPhone,
                        targetStatus,
                        tab.items,
                        discountPct,
                        taxPct,
                        tab.notes,
                        tab.recordToKhata,
                        paidNow,
                        matchedKhata,
                        tab.paymentMode,
                        afterFinalize
                    )
                }
            }
        )
    }

    selectedBill?.let { bill ->
        BillDetailSheet(
            bill = bill,
            settings = settings,
            isBusy = isBusy,
            onDismiss = { selectedBillId = null },
            onResumeHeld = {
                selectedBillId = null
                resumeHeldBill(bill)
            },
            onPrintClick = { billToPrint = bill },
            onMarkPaid = { mode -> onMarkPaid(bill.id, mode) {} },
            onSaveNotes = { updatedNotes -> onUpdateNotes(bill.id, updatedNotes) {} },
            onRequestDelete = { billToDelete = bill }
        )
    }

    billToPrint?.let { bill ->
        val linkedKhata = remember(bill.khataCustomerId, khataAccounts) {
            if (bill.khataCustomerId.isNotBlank()) {
                khataAccounts.firstOrNull { it.id == bill.khataCustomerId }
            } else {
                null
            }
        }
        ThermalPrintSheet(
            bill = bill,
            settings = settings,
            linkedKhataAccount = linkedKhata,
            onDismiss = { billToPrint = null },
            onNotify = onNotify
        )
    }

    billToDelete?.let { target ->
        AlertDialog(
            onDismissRequest = { billToDelete = null },
            title = { Text("Delete ${target.invoiceNumber}?") },
            text = { Text("This permanently removes the invoice record for ${target.customerName}.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteBill(target.id) {
                            billToDelete = null
                            selectedBillId = null
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                        contentColor = MaterialTheme.colorScheme.onError
                    )
                ) {
                    Text(stringResource(R.string.delete))
                }
            },
            dismissButton = {
                TextButton(onClick = { billToDelete = null }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun BillListCard(
    bill: Bill,
    currency: String,
    onClick: () -> Unit
) {
    val (badgeBg, badgeFg) = statusColors(bill.billStatus)
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("bill_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = bill.invoiceNumber,
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary
                    )
                    StatusBadge(
                        text = if (bill.isHeld) "HELD" else bill.billStatus.label.uppercase(),
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                    if (bill.holdTag.isNotBlank()) {
                        StatusBadge(
                            text = bill.holdTag,
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                    if (bill.isKhataBill) {
                        StatusBadge(
                            text = "KHATA",
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                            contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = bill.customerName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${bill.items.size} item${if (bill.items.size == 1) "" else "s"} • ${formatDateTime(bill.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(modifier = Modifier.width(12.dp))
            Text(
                text = formatCurrency(bill.total, currency),
                style = MaterialTheme.typography.titleLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun statusColors(status: BillStatus) = when (status) {
    BillStatus.PAID -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    BillStatus.PENDING -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
    BillStatus.DRAFT -> MaterialTheme.colorScheme.surfaceVariant to MaterialTheme.colorScheme.onSurfaceVariant
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BillDetailSheet(
    bill: Bill,
    settings: BusinessSettings,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onResumeHeld: () -> Unit,
    onPrintClick: () -> Unit,
    onMarkPaid: (com.example.data.PaymentMode) -> Unit,
    onSaveNotes: (String) -> Unit,
    onRequestDelete: () -> Unit
) {
    val context = LocalContext.current
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol
    val (badgeBg, badgeFg) = statusColors(bill.billStatus)
    var noteDraft by remember(bill.id, bill.notes) { mutableStateOf(bill.notes) }
    var selectedPaidMode by remember(bill.id) { mutableStateOf(bill.resolvedPaymentMode) }

    val receiptText = remember(bill, settings) {
        buildString {
            appendLine(settings.businessName)
            appendLine("Invoice: ${bill.invoiceNumber} (${bill.billStatus.label})")
            appendLine("Customer: ${bill.customerName}")
            if (bill.customerPhone.isNotBlank()) appendLine("Phone: ${bill.customerPhone}")
            appendLine("Date: ${formatDateTime(bill.createdAt)}")
            appendLine("----------------------------")
            bill.items.forEach { item ->
                appendLine("${item.name}  x${item.quantity}  ${formatCurrency(item.lineTotal, currency)}")
            }
            appendLine("----------------------------")
            appendLine("Subtotal: ${formatCurrency(bill.subtotal, currency)}")
            if (bill.discountAmount > 0.0) {
                appendLine("Discount: -${formatCurrency(bill.discountAmount, currency)}")
            }
            appendLine("Tax (${formatPlainDecimal(bill.taxPercent)}%): ${formatCurrency(bill.taxAmount, currency)}")
            appendLine("TOTAL: ${formatCurrency(bill.total, currency)}")
            if (bill.isKhataBill) {
                appendLine("Paid now: ${formatCurrency(bill.amountPaid, currency)}")
                appendLine("Added to Khata: ${formatCurrency(bill.creditAmount, currency)}")
            }
            if (bill.notes.isNotBlank()) appendLine("Notes: ${bill.notes}")
        }
    }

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
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(bill.invoiceNumber, style = MaterialTheme.typography.headlineMedium)
                        StatusBadge(
                            text = bill.billStatus.label.uppercase(),
                            containerColor = badgeBg,
                            contentColor = badgeFg
                        )
                        if (bill.isKhataBill) {
                            StatusBadge(
                                text = "KHATA",
                                containerColor = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer
                            )
                        }
                    }
                    Text(
                        text = formatDateTime(bill.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Row {
                    IconButton(
                        onClick = onPrintClick,
                        modifier = Modifier.testTag("bill_detail_print_button")
                    ) {
                        Icon(
                            Icons.Rounded.Print,
                            contentDescription = stringResource(R.string.cd_print_bill),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = {
                        val sendIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_SUBJECT, "Invoice ${bill.invoiceNumber}")
                            putExtra(Intent.EXTRA_TEXT, receiptText)
                        }
                        context.startActivity(Intent.createChooser(sendIntent, "Share receipt"))
                    }) {
                        Icon(
                            Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_bill)
                        )
                    }
                    IconButton(onClick = onRequestDelete) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = stringResource(R.string.cd_delete_item),
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(bill.customerName, style = MaterialTheme.typography.titleMedium)
                    if (bill.customerPhone.isNotBlank()) {
                        Text(
                            bill.customerPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    bill.items.forEach { line ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "${line.name}  ×${line.quantity}",
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                text = formatCurrency(line.lineTotal, currency),
                                style = MaterialTheme.typography.bodyMedium.copy(fontFamily = MonoFontFamily)
                            )
                        }
                    }
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    SummaryRow("Subtotal", formatCurrency(bill.subtotal, currency))
                    if (bill.discountAmount > 0.0) {
                        SummaryRow("Discount (${formatPlainDecimal(bill.discountPercent)}%)", "-${formatCurrency(bill.discountAmount, currency)}")
                    }
                    SummaryRow("Tax (${formatPlainDecimal(bill.taxPercent)}%)", formatCurrency(bill.taxAmount, currency))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Total", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            formatCurrency(bill.total, currency),
                            style = MaterialTheme.typography.titleLarge.copy(
                                fontFamily = MonoFontFamily,
                                fontWeight = FontWeight.Bold
                            ),
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (bill.isKhataBill) {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                        SummaryRow("Paid now", formatCurrency(bill.amountPaid, currency))
                        SummaryRow("Added to Khata", formatCurrency(bill.creditAmount, currency))
                    }
                }
            }

            OutlinedTextField(
                value = noteDraft,
                onValueChange = { noteDraft = it.take(300) },
                label = { Text("Invoice notes") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (bill.billStatus != BillStatus.PAID) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "Payment mode",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PaymentModeSelector(
                        selectedMode = selectedPaidMode,
                        onSelectMode = { selectedPaidMode = it },
                        testTagPrefix = "bill_detail_paid_mode"
                    )
                }
            } else {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Collected via",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    PaymentModeBadge(mode = bill.resolvedPaymentMode)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = { onSaveNotes(noteDraft) },
                    enabled = !isBusy && noteDraft != bill.notes,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text("Save notes")
                }
                if (bill.billStatus != BillStatus.PAID) {
                    Button(
                        onClick = { onMarkPaid(selectedPaidMode) },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1.2f)
                            .height(50.dp)
                            .testTag("detail_mark_paid_button")
                    ) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Mark Paid")
                    }
                }
            }

            if (bill.isHeld) {
                Button(
                    onClick = onResumeHeld,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                        .testTag("bill_detail_resume_held_cta")
                ) {
                    Text(stringResource(R.string.resume_held_cta), fontWeight = FontWeight.SemiBold)
                }
            }

            FilledTonalButton(
                onClick = onPrintClick,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("bill_detail_print_receipt_cta")
            ) {
                Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Print thermal receipt", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun SummaryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Medium
            )
        )
    }
}
