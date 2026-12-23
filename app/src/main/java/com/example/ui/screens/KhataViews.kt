package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Chat
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.Phone
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.WarningAmber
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
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.data.BusinessSettings
import com.example.data.KhataAccount
import com.example.data.KhataEntry
import com.example.data.KhataEntryType
import com.example.data.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import kotlinx.coroutines.flow.Flow
import kotlin.math.max

internal enum class KhataTxMode(val title: String, val confirmLabel: String) {
    PAYMENT("Record payment", "Save payment"),
    CREDIT("Give store credit", "Add credit"),
    SETTLEMENT("Settle Khata balance", "Settle full balance")
}

@Composable
fun KhataTabContent(
    khataAccountsState: UiState<List<KhataAccount>>,
    settings: BusinessSettings,
    isBusy: Boolean,
    observeKhataEntries: (String) -> Flow<List<KhataEntry>>,
    onSaveCustomer: (
        existingId: String?,
        name: String,
        phone: String,
        notes: String,
        openingCredit: Double,
        onSuccess: () -> Unit
    ) -> Unit,
    onRecordPayment: (
        account: KhataAccount,
        amount: Double,
        isSettlement: Boolean,
        note: String,
        paymentMode: com.example.data.PaymentMode,
        onSuccess: () -> Unit
    ) -> Unit,
    onRecordCredit: (
        account: KhataAccount,
        amount: Double,
        note: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onDeleteAccount: (customerId: String, customerName: String, onSuccess: () -> Unit) -> Unit,
    onNotify: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val currency = settings.currencySymbol
    val accounts = (khataAccountsState as? UiState.Success)?.data ?: emptyList()

    var searchQuery by remember { mutableStateOf("") }
    var filter by remember { mutableStateOf(KhataFilter.ALL) }
    var sort by remember { mutableStateOf(KhataSort.HIGHEST_DUE) }
    var overdueThresholdDays by remember { mutableIntStateOf(DEFAULT_KHATA_OVERDUE_DAYS) }
    var showCustomerEditor by remember { mutableStateOf(false) }
    var customerToEdit by remember { mutableStateOf<KhataAccount?>(null) }
    var selectedAccountId by remember { mutableStateOf<String?>(null) }
    var reminderTargetAccountId by remember { mutableStateOf<String?>(null) }

    val selectedAccount = accounts.firstOrNull { it.id == selectedAccountId }
    val reminderTargetAccount = accounts.firstOrNull { it.id == reminderTargetAccountId }
    val nowMillis = remember(accounts, overdueThresholdDays, filter, sort) {
        System.currentTimeMillis()
    }

    val totalToCollect = remember(accounts) { accounts.sumOf { max(0.0, it.currentBalance) } }
    val totalRepaidAll = remember(accounts) { accounts.sumOf { max(0.0, it.totalRepaid) } }
    val dueCount = remember(accounts) { accounts.count { it.hasDueBalance } }
    val settledCount = remember(accounts) { accounts.count { !it.hasDueBalance } }
    val overdueCount = remember(accounts, overdueThresholdDays, nowMillis) {
        accounts.count { isKhataOverdue(it, overdueThresholdDays, nowMillis) }
    }

    val filteredAccounts by remember(accounts, searchQuery, filter, sort, overdueThresholdDays, nowMillis) {
        derivedStateOf {
            filterAndSortKhataAccounts(
                accounts = accounts,
                searchQuery = searchQuery,
                filter = filter,
                sort = sort,
                overdueThresholdDays = overdueThresholdDays,
                nowMillis = nowMillis
            )
        }
    }

    val hasActiveFilterOrSearch = searchQuery.isNotBlank() ||
        filter != KhataFilter.ALL ||
        sort != KhataSort.HIGHEST_DUE

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            when (khataAccountsState) {
                is UiState.Loading -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
                is UiState.Error -> {
                    ErrorBanner(message = khataAccountsState.message)
                }
                is UiState.Success -> {
                    if (accounts.isEmpty()) {
                        EmptyStateCard(
                            title = stringResource(R.string.khata_empty_title),
                            description = stringResource(R.string.khata_empty_desc),
                            actionLabel = stringResource(R.string.khata_add_customer),
                            onAction = {
                                customerToEdit = null
                                showCustomerEditor = true
                            }
                        )
                    } else {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp)
                                .padding(top = 4.dp, bottom = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            KhataSummaryHeroCard(
                                totalToCollect = totalToCollect,
                                totalRepaidAll = totalRepaidAll,
                                dueCount = dueCount,
                                overdueCount = overdueCount,
                                overdueThresholdDays = overdueThresholdDays,
                                totalCustomers = accounts.size,
                                currency = currency,
                                onOverdueClick = { filter = KhataFilter.OVERDUE }
                            )

                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { searchQuery = it },
                                placeholder = { Text(stringResource(R.string.khata_search_placeholder)) },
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
                                    .testTag("khata_search_input")
                            )

                            // Status filter chip strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                FilterChip(
                                    selected = filter == KhataFilter.ALL,
                                    onClick = { filter = KhataFilter.ALL },
                                    label = { Text("All (${accounts.size})") },
                                    modifier = Modifier.testTag("khata_filter_all")
                                )
                                FilterChip(
                                    selected = filter == KhataFilter.OVERDUE,
                                    onClick = {
                                        filter = if (filter == KhataFilter.OVERDUE) KhataFilter.ALL else KhataFilter.OVERDUE
                                    },
                                    leadingIcon = if (overdueCount > 0 || filter == KhataFilter.OVERDUE) {
                                        {
                                            Icon(
                                                imageVector = Icons.Rounded.WarningAmber,
                                                contentDescription = null,
                                                tint = if (filter == KhataFilter.OVERDUE) MaterialTheme.colorScheme.onErrorContainer
                                                else MaterialTheme.colorScheme.error,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    label = {
                                        Text(
                                            text = "Overdue ($overdueCount)",
                                            color = if (filter == KhataFilter.OVERDUE) MaterialTheme.colorScheme.onErrorContainer
                                            else if (overdueCount > 0) MaterialTheme.colorScheme.error
                                            else MaterialTheme.colorScheme.onSurface
                                        )
                                    },
                                    modifier = Modifier.testTag("khata_filter_overdue")
                                )
                                FilterChip(
                                    selected = filter == KhataFilter.DUE,
                                    onClick = { filter = KhataFilter.DUE },
                                    label = { Text("Due ($dueCount)") },
                                    modifier = Modifier.testTag("khata_filter_due")
                                )
                                FilterChip(
                                    selected = filter == KhataFilter.SETTLED,
                                    onClick = { filter = KhataFilter.SETTLED },
                                    label = { Text("Settled ($settledCount)") },
                                    modifier = Modifier.testTag("khata_filter_settled")
                                )
                            }

                            // Overdue age threshold selector (7d / 14d / 30d)
                            AnimatedVisibility(
                                visible = filter == KhataFilter.OVERDUE || sort == KhataSort.OVERDUE_FIRST,
                                enter = expandVertically() + fadeIn(),
                                exit = shrinkVertically() + fadeOut()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .horizontalScroll(rememberScrollState()),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = stringResource(R.string.khata_overdue_window),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    KHATA_OVERDUE_THRESHOLDS.forEach { days ->
                                        FilterChip(
                                            selected = overdueThresholdDays == days,
                                            onClick = { overdueThresholdDays = days },
                                            label = {
                                                Text(
                                                    text = "${days}d",
                                                    style = MaterialTheme.typography.labelMedium.copy(
                                                        fontFamily = MonoFontFamily,
                                                        fontWeight = FontWeight.SemiBold
                                                    )
                                                )
                                            },
                                            modifier = Modifier.testTag("khata_overdue_days_$days")
                                        )
                                    }
                                }
                            }

                            // One-tap sort chip strip
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = stringResource(R.string.khata_sort_label),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp)
                                )
                                KhataSort.entries.forEach { sortOption ->
                                    FilterChip(
                                        selected = sort == sortOption,
                                        onClick = { sort = sortOption },
                                        label = { Text(sortOption.label, maxLines = 1) },
                                        modifier = Modifier.testTag("khata_sort_${sortOption.name.lowercase()}")
                                    )
                                }
                            }
                        }

                        if (filteredAccounts.isEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 24.dp, vertical = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = stringResource(R.string.khata_no_matches_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = stringResource(R.string.khata_no_matches_desc),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                if (hasActiveFilterOrSearch) {
                                    Spacer(modifier = Modifier.height(14.dp))
                                    FilledTonalButton(
                                        onClick = {
                                            searchQuery = ""
                                            filter = KhataFilter.ALL
                                            sort = KhataSort.HIGHEST_DUE
                                        },
                                        shape = RoundedCornerShape(12.dp),
                                        modifier = Modifier.testTag("khata_reset_filters_button")
                                    ) {
                                        Text(stringResource(R.string.khata_reset_filters))
                                    }
                                }
                            }
                        } else {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filteredAccounts, key = { it.id }) { account ->
                                    val daysElapsed = daysSinceLastActivity(account, nowMillis)
                                    val overdue = account.hasDueBalance && daysElapsed >= overdueThresholdDays
                                    KhataCustomerCard(
                                        account = account,
                                        currency = currency,
                                        daysElapsed = daysElapsed,
                                        isOverdue = overdue,
                                        onClick = { selectedAccountId = account.id },
                                        onWhatsAppClick = { reminderTargetAccountId = account.id },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = {
                customerToEdit = null
                showCustomerEditor = true
            },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(16.dp)
                .testTag("khata_add_customer_fab")
        ) {
            Icon(
                imageVector = Icons.Rounded.PersonAdd,
                contentDescription = stringResource(R.string.khata_add_customer)
            )
        }
    }

    if (showCustomerEditor) {
        KhataCustomerEditorSheet(
            existing = customerToEdit,
            currency = currency,
            isBusy = isBusy,
            onDismiss = {
                showCustomerEditor = false
                customerToEdit = null
            },
            onSave = { name, phone, notes, openingCredit ->
                onSaveCustomer(customerToEdit?.id, name, phone, notes, openingCredit) {
                    showCustomerEditor = false
                    customerToEdit = null
                }
            }
        )
    }

    selectedAccount?.let { account ->
        KhataLedgerSheet(
            account = account,
            settings = settings,
            isBusy = isBusy,
            entriesFlow = remember(account.id) { observeKhataEntries(account.id) },
            onDismiss = { selectedAccountId = null },
            onEditCustomer = {
                customerToEdit = account
                showCustomerEditor = true
            },
            onOpenWhatsAppReminder = {
                reminderTargetAccountId = account.id
            },
            onRecordPayment = { amount, isSettlement, note, paymentMode, onDone ->
                onRecordPayment(account, amount, isSettlement, note, paymentMode, onDone)
            },
            onRecordCredit = { amount, note, onDone ->
                onRecordCredit(account, amount, note, onDone)
            },
            onDeleteAccount = {
                onDeleteAccount(account.id, account.customerName) {
                    selectedAccountId = null
                }
            },
            onNotify = onNotify
        )
    }

    reminderTargetAccount?.let { account ->
        val daysElapsed = daysSinceLastActivity(account, nowMillis)
        val overdue = account.hasDueBalance && daysElapsed >= overdueThresholdDays
        WhatsAppReminderSheet(
            account = account,
            settings = settings,
            daysElapsed = daysElapsed,
            isOverdue = overdue,
            onDismiss = { reminderTargetAccountId = null },
            onNotify = onNotify
        )
    }
}

@Composable
private fun KhataSummaryHeroCard(
    totalToCollect: Double,
    totalRepaidAll: Double,
    dueCount: Int,
    overdueCount: Int,
    overdueThresholdDays: Int,
    totalCustomers: Int,
    currency: String,
    onOverdueClick: () -> Unit
) {
    val hasDues = totalToCollect > 0.005
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (hasDues) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
        border = BorderStroke(
            1.dp,
            if (hasDues) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)
            else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountBalanceWallet,
                        contentDescription = null,
                        tint = if (hasDues) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = stringResource(R.string.khata_to_collect).uppercase(),
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (hasDues) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = formatCurrency(totalToCollect, currency),
                    style = MaterialTheme.typography.headlineLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = if (hasDues) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = if (dueCount > 0) {
                        "$dueCount customer${if (dueCount == 1) "" else "s"} due • $totalCustomers total"
                    } else {
                        "All $totalCustomers customer account${if (totalCustomers == 1) "" else "s"} settled"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = (if (hasDues) MaterialTheme.colorScheme.onTertiaryContainer
                    else MaterialTheme.colorScheme.onPrimaryContainer).copy(alpha = 0.8f)
                )
                if (overdueCount > 0) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.errorContainer,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .clip(CircleShape)
                            .clickable(onClick = onOverdueClick)
                            .testTag("khata_hero_overdue_pill")
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.WarningAmber,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(13.dp)
                            )
                            Text(
                                text = "$overdueCount overdue (${overdueThresholdDays}d+)",
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    Text(
                        text = "Collected",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatCurrency(totalRepaidAll, currency),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }
    }
}

@Composable
private fun KhataCustomerCard(
    account: KhataAccount,
    currency: String,
    daysElapsed: Int,
    isOverdue: Boolean,
    onClick: () -> Unit,
    onWhatsAppClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initials = remember(account.customerName) { customerInitials(account.customerName) }
    val hasDue = account.hasDueBalance
    val avatarBg = when {
        isOverdue -> MaterialTheme.colorScheme.errorContainer
        hasDue -> MaterialTheme.colorScheme.tertiaryContainer
        else -> MaterialTheme.colorScheme.primaryContainer
    }
    val avatarFg = when {
        isOverdue -> MaterialTheme.colorScheme.onErrorContainer
        hasDue -> MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.onPrimaryContainer
    }
    val borderColor = if (isOverdue) MaterialTheme.colorScheme.error.copy(alpha = 0.3f)
    else MaterialTheme.colorScheme.outlineVariant

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick)
            .testTag("khata_customer_card")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(avatarBg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = initials,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                    color = avatarFg
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = account.customerName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val subtitle = buildString {
                    if (account.customerPhone.isNotBlank()) {
                        append(account.customerPhone)
                        append(" • ")
                    }
                    append(formatDateTime(account.lastActivityAt ?: account.updatedAt))
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            if (hasDue) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = formatCurrency(account.currentBalance, currency),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = if (isOverdue) MaterialTheme.colorScheme.error
                        else MaterialTheme.colorScheme.tertiary
                    )
                    val ageText = formatDueAgeLabel(daysElapsed)
                    if (isOverdue) {
                        StatusBadge(
                            text = "${stringResource(R.string.khata_overdue_badge)} • $ageText",
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.testTag("khata_overdue_badge")
                        )
                    } else {
                        StatusBadge(
                            text = if (daysElapsed <= 0) "DUE TODAY" else "$ageText DUE",
                            containerColor = MaterialTheme.colorScheme.tertiaryContainer,
                            contentColor = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.testTag("khata_days_due_badge")
                        )
                    }
                }
            } else {
                StatusBadge(
                    text = stringResource(R.string.khata_settled_badge),
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            }

            Spacer(modifier = Modifier.width(2.dp))

            IconButton(
                onClick = onWhatsAppClick,
                modifier = Modifier.testTag("khata_card_whatsapp_button")
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.Chat,
                    contentDescription = stringResource(R.string.cd_whatsapp_reminder),
                    tint = if (isOverdue) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KhataCustomerEditorSheet(
    existing: KhataAccount?,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onSave: (name: String, phone: String, notes: String, openingCredit: Double) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember(existing?.id) { mutableStateOf(existing?.customerName ?: "") }
    var phone by remember(existing?.id) { mutableStateOf(existing?.customerPhone ?: "") }
    var notes by remember(existing?.id) { mutableStateOf(existing?.notes ?: "") }
    var openingInput by remember(existing?.id) { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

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
            Text(
                text = if (existing == null) "Add Khata customer" else "Edit Khata customer",
                style = MaterialTheme.typography.headlineMedium
            )

            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it.take(100)
                    errorText = null
                },
                label = { Text("Customer name") },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("khata_editor_name_input")
            )

            OutlinedTextField(
                value = phone,
                onValueChange = { phone = it.take(30) },
                label = { Text("Phone number (optional)") },
                leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("khata_editor_phone_input")
            )

            if (existing == null) {
                OutlinedTextField(
                    value = openingInput,
                    onValueChange = {
                        openingInput = it.filter { c -> c.isDigit() || c == '.' }.take(12)
                        errorText = null
                    },
                    label = { Text("Opening balance due ($currency, optional)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("khata_editor_opening_input")
                )
            }

            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it.take(300) },
                label = { Text("Notes (optional)") },
                maxLines = 2,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )

            if (errorText != null) {
                Text(
                    text = errorText ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(50.dp)
                ) {
                    Text(stringResource(R.string.cancel))
                }
                Button(
                    onClick = {
                        val trimmed = name.trim()
                        val opening = if (openingInput.isBlank()) 0.0 else openingInput.toDoubleOrNull()
                        when {
                            trimmed.isEmpty() -> errorText = "Enter a customer name."
                            existing == null && (opening == null || opening < 0.0) ->
                                errorText = "Enter a valid opening balance."
                            else -> onSave(trimmed, phone.trim(), notes.trim(), opening ?: 0.0)
                        }
                    },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1.3f)
                        .height(50.dp)
                        .testTag("khata_editor_save_button")
                ) {
                    Text(if (existing == null) "Add customer" else stringResource(R.string.save_changes))
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun KhataLedgerSheet(
    account: KhataAccount,
    settings: BusinessSettings,
    isBusy: Boolean,
    entriesFlow: Flow<List<KhataEntry>>,
    onDismiss: () -> Unit,
    onEditCustomer: () -> Unit,
    onOpenWhatsAppReminder: () -> Unit,
    onRecordPayment: (amount: Double, isSettlement: Boolean, note: String, paymentMode: com.example.data.PaymentMode, onDone: () -> Unit) -> Unit,
    onRecordCredit: (amount: Double, note: String, onDone: () -> Unit) -> Unit,
    onDeleteAccount: () -> Unit,
    onNotify: (String) -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val currency = settings.currencySymbol
    val entries by entriesFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    var activeTxMode by remember { mutableStateOf<KhataTxMode?>(null) }
    var activeVoiceMode by remember { mutableStateOf<KhataTxMode?>(null) }
    var showDeleteConfirm by remember { mutableStateOf(false) }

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
            // Header
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(
                            if (account.hasDueBalance) MaterialTheme.colorScheme.tertiaryContainer
                            else MaterialTheme.colorScheme.primaryContainer
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = customerInitials(account.customerName),
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = if (account.hasDueBalance) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = account.customerName,
                        style = MaterialTheme.typography.titleLarge,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (account.customerPhone.isNotBlank()) {
                        Text(
                            text = account.customerPhone,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                IconButton(
                    onClick = onEditCustomer,
                    modifier = Modifier.testTag("khata_edit_customer_button")
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit customer")
                }
                IconButton(
                    onClick = { showDeleteConfirm = true },
                    modifier = Modifier.testTag("khata_delete_customer_button")
                ) {
                    Icon(
                        Icons.Rounded.DeleteOutline,
                        contentDescription = "Delete Khata account",
                        tint = MaterialTheme.colorScheme.error
                    )
                }
            }

            // Live balance hero
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (account.hasDueBalance) MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.72f)
                else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                border = BorderStroke(
                    1.dp,
                    if (account.hasDueBalance) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.25f)
                    else MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = if (account.hasDueBalance) "Balance due" else "All settled",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (account.hasDueBalance) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                            Text(
                                text = formatCurrency(max(0.0, account.currentBalance), currency),
                                style = MaterialTheme.typography.displaySmall.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (account.hasDueBalance) MaterialTheme.colorScheme.onTertiaryContainer
                                else MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (!account.hasDueBalance) {
                            StatusBadge(
                                text = stringResource(R.string.khata_settled_badge),
                                containerColor = MaterialTheme.colorScheme.surface,
                                contentColor = MaterialTheme.colorScheme.primary
                            )
                        }
                    }

                    HorizontalDivider(
                        color = (if (account.hasDueBalance) MaterialTheme.colorScheme.tertiary
                        else MaterialTheme.colorScheme.primary).copy(alpha = 0.18f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "Total credit",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCurrency(account.totalCreditGiven, currency),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                )
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Total repaid",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatCurrency(account.totalRepaid, currency),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            // Action row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilledTonalButton(
                    onClick = { activeTxMode = KhataTxMode.PAYMENT },
                    enabled = !isBusy && account.hasDueBalance,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("khata_record_payment_button")
                ) {
                    Icon(Icons.Rounded.ArrowDownward, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.khata_record_payment), maxLines = 1)
                }

                OutlinedButton(
                    onClick = { activeTxMode = KhataTxMode.CREDIT },
                    enabled = !isBusy,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("khata_give_credit_button")
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Credit", maxLines = 1)
                }

                Button(
                    onClick = { activeTxMode = KhataTxMode.SETTLEMENT },
                    enabled = !isBusy && account.hasDueBalance,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 8.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                        .testTag("khata_settle_button")
                ) {
                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(stringResource(R.string.khata_settle), maxLines = 1)
                }
            }

            // Voice dictation quick shortcut chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.khata_voice_label),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                FilterChip(
                    selected = false,
                    enabled = !isBusy && account.hasDueBalance,
                    onClick = { activeVoiceMode = KhataTxMode.PAYMENT },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.khata_voice_payment), maxLines = 1) },
                    modifier = Modifier.testTag("khata_voice_chip_payment")
                )
                FilterChip(
                    selected = false,
                    enabled = !isBusy,
                    onClick = { activeVoiceMode = KhataTxMode.CREDIT },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.khata_voice_credit), maxLines = 1) },
                    modifier = Modifier.testTag("khata_voice_chip_credit")
                )
                FilterChip(
                    selected = false,
                    enabled = !isBusy && account.hasDueBalance,
                    onClick = { activeVoiceMode = KhataTxMode.SETTLEMENT },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    label = { Text(stringResource(R.string.khata_voice_settle), maxLines = 1) },
                    modifier = Modifier.testTag("khata_voice_chip_settle")
                )
            }

            // Open WhatsApp reminder templates sheet
            OutlinedButton(
                onClick = onOpenWhatsAppReminder,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("khata_share_reminder_button")
            ) {
                Icon(Icons.AutoMirrored.Rounded.Chat, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(stringResource(R.string.whatsapp_reminder_title))
            }

            if (account.notes.isNotBlank()) {
                Text(
                    text = account.notes,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.khata_history_title),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "${entries.size} entr${if (entries.size == 1) "y" else "ies"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            if (entries.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "No credit or payment entries recorded yet.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(entries, key = { it.id }) { entry ->
                        KhataEntryRow(entry = entry, currency = currency)
                    }
                }
            }
        }
    }

    activeTxMode?.let { mode ->
        KhataTransactionDialog(
            mode = mode,
            account = account,
            currency = currency,
            isBusy = isBusy,
            onDismiss = { activeTxMode = null },
            onConfirm = { amount, note, paymentMode ->
                when (mode) {
                    KhataTxMode.PAYMENT -> onRecordPayment(amount, false, note, paymentMode) { activeTxMode = null }
                    KhataTxMode.SETTLEMENT -> onRecordPayment(amount, true, note, paymentMode) { activeTxMode = null }
                    KhataTxMode.CREDIT -> onRecordCredit(amount, note) { activeTxMode = null }
                }
            }
        )
    }

    activeVoiceMode?.let { mode ->
        KhataVoiceEntrySheet(
            account = account,
            initialMode = mode,
            currency = currency,
            isBusy = isBusy,
            onDismiss = { activeVoiceMode = null },
            onConfirm = { finalMode, amount, note ->
                when (finalMode) {
                    KhataTxMode.PAYMENT -> onRecordPayment(amount, false, note, com.example.data.PaymentMode.CASH) { activeVoiceMode = null }
                    KhataTxMode.SETTLEMENT -> onRecordPayment(amount, true, note, com.example.data.PaymentMode.CASH) { activeVoiceMode = null }
                    KhataTxMode.CREDIT -> onRecordCredit(amount, note) { activeVoiceMode = null }
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${account.customerName}'s Khata?") },
            text = {
                Text(
                    if (account.hasDueBalance) {
                        "This customer still has ${formatCurrency(account.currentBalance, currency)} due. Deleting removes their ledger history permanently."
                    } else {
                        "This permanently removes this customer's Khata account and ledger history."
                    }
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeleteAccount()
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
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }
        )
    }
}

@Composable
private fun KhataEntryRow(
    entry: KhataEntry,
    currency: String
) {
    val isCredit = entry.entryType == KhataEntryType.CREDIT
    val accentBg = if (isCredit) MaterialTheme.colorScheme.tertiaryContainer
    else MaterialTheme.colorScheme.primaryContainer
    val accentFg = if (isCredit) MaterialTheme.colorScheme.tertiary
    else MaterialTheme.colorScheme.primary
    val icon = when (entry.entryType) {
        KhataEntryType.CREDIT -> Icons.Rounded.ArrowUpward
        KhataEntryType.PAYMENT -> Icons.Rounded.ArrowDownward
        KhataEntryType.SETTLEMENT -> Icons.Rounded.CheckCircle
    }

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(accentBg),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = entry.entryType.label,
                    tint = accentFg,
                    modifier = Modifier.size(18.dp)
                )
            }

            Spacer(modifier = Modifier.width(10.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = entry.entryType.label,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (entry.invoiceNumber.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.ReceiptLong,
                                    contentDescription = null,
                                    modifier = Modifier.size(10.dp),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = entry.invoiceNumber,
                                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                if (entry.note.isNotBlank()) {
                    Text(
                        text = entry.note,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Text(
                    text = formatDateTime(entry.createdAt),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                )
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(horizontalAlignment = Alignment.End) {
                Text(
                    text = "${if (isCredit) "+" else "−"}${formatCurrency(entry.amount, currency)}",
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = MonoFontFamily,
                        fontWeight = FontWeight.Bold
                    ),
                    color = accentFg
                )
                Text(
                    text = "Bal ${formatCurrency(entry.balanceAfter, currency)}",
                    style = MaterialTheme.typography.labelSmall.copy(fontFamily = MonoFontFamily),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun KhataTransactionDialog(
    mode: KhataTxMode,
    account: KhataAccount,
    currency: String,
    isBusy: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (amount: Double, note: String, paymentMode: com.example.data.PaymentMode) -> Unit
) {
    val currentBal = max(0.0, account.currentBalance)
    var amountInput by remember(mode, account.id) {
        mutableStateOf(if (mode == KhataTxMode.SETTLEMENT) formatPlainDecimal(currentBal) else "")
    }
    var noteInput by remember(mode, account.id) { mutableStateOf("") }
    var paymentMode by remember(mode, account.id) { mutableStateOf(com.example.data.PaymentMode.CASH) }
    var errorText by remember { mutableStateOf<String?>(null) }

    val parsedAmount = if (mode == KhataTxMode.SETTLEMENT) currentBal else (amountInput.toDoubleOrNull() ?: 0.0)
    val previewBalance = when (mode) {
        KhataTxMode.CREDIT -> currentBal + max(0.0, parsedAmount)
        KhataTxMode.PAYMENT -> max(0.0, currentBal - max(0.0, parsedAmount))
        KhataTxMode.SETTLEMENT -> 0.0
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mode.title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = account.customerName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Current due", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatCurrency(currentBal, currency),
                                style = MaterialTheme.typography.labelLarge.copy(fontFamily = MonoFontFamily)
                            )
                        }
                        Text("→", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(horizontalAlignment = Alignment.End) {
                            Text("New balance", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                formatCurrency(previewBalance, currency),
                                style = MaterialTheme.typography.labelLarge.copy(
                                    fontFamily = MonoFontFamily,
                                    fontWeight = FontWeight.Bold
                                ),
                                color = if (previewBalance <= 0.005) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.tertiary
                            )
                        }
                    }
                }

                if (mode != KhataTxMode.SETTLEMENT) {
                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = {
                            amountInput = it.filter { c -> c.isDigit() || c == '.' }.take(12)
                            errorText = null
                        },
                        label = { Text("Amount ($currency)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("khata_tx_amount_input")
                    )

                    if (mode == KhataTxMode.PAYMENT && currentBal > 0.0) {
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf("25%" to 0.25, "50%" to 0.50, "Full" to 1.0).forEach { (label, ratio) ->
                                FilterChip(
                                    selected = false,
                                    onClick = {
                                        amountInput = formatPlainDecimal(currentBal * ratio)
                                        errorText = null
                                    },
                                    label = { Text(label) }
                                )
                            }
                        }
                    }
                }

                OutlinedTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it.take(200) },
                    label = { Text("Note (optional)") },
                    placeholder = {
                        Text(
                            when (mode) {
                                KhataTxMode.CREDIT -> "e.g. Store items on credit"
                                KhataTxMode.PAYMENT -> "e.g. Cash / UPI received"
                                KhataTxMode.SETTLEMENT -> "e.g. Settled in cash"
                            }
                        )
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                if (mode == KhataTxMode.PAYMENT || mode == KhataTxMode.SETTLEMENT) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Payment mode",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        PaymentModeSelector(
                            selectedMode = paymentMode,
                            onSelectMode = { paymentMode = it },
                            testTagPrefix = "khata_tx_mode"
                        )
                    }
                }

                if (errorText != null) {
                    Text(
                        text = errorText ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val amt = if (mode == KhataTxMode.SETTLEMENT) currentBal else amountInput.toDoubleOrNull()
                    when {
                        amt == null || amt <= 0.0 -> errorText = "Enter an amount greater than zero."
                        mode == KhataTxMode.PAYMENT && amt > currentBal + 0.01 ->
                            errorText = "Amount cannot exceed current due (${formatCurrency(currentBal, currency)})."
                        else -> onConfirm(amt, noteInput.trim(), paymentMode)
                    }
                },
                enabled = !isBusy,
                modifier = Modifier.testTag("khata_tx_confirm_button")
            ) {
                Text(mode.confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !isBusy) {
                Text(stringResource(R.string.cancel))
            }
        }
    )
}

private fun customerInitials(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}
