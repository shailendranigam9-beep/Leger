package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.CalendarToday
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Bill
import com.example.data.BusinessSettings
import com.example.data.CashCategory
import com.example.data.CashDirection
import com.example.data.CashEntry
import com.example.data.KhataAccount
import com.example.data.KhataEntry
import com.example.data.PaymentMode
import com.example.data.Purchase
import com.example.data.PurchaseReturn
import com.example.data.UiState
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.ErrorBanner
import com.example.ui.components.StatusBadge
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import java.util.TimeZone

/**
 * Compact live Today's Cash Flow summary card rendered on OverviewScreen.
 * Tapping anywhere on the card opens the full-screen Day Book.
 */
@Composable
fun TodayCashFlowCard(
    summary: DayBookSummary,
    currencySymbol: String,
    isLoading: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val netPositive = summary.netFlow >= -0.005
    val netSign = if (netPositive) "+" else "-"
    val cashNet = summary.byMode[PaymentMode.CASH]?.net ?: 0.0
    val upiNet = summary.byMode[PaymentMode.UPI]?.net ?: 0.0
    val cardNet = summary.byMode[PaymentMode.CARD]?.net ?: 0.0

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .clickable(onClick = onClick)
            .testTag("overview_day_book_card")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.AccountBalanceWallet,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.day_book_card_title),
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (summary.totalCount == 0) {
                                "Tap to log cash in or expense"
                            } else {
                                "${summary.totalCount} entries today"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                if (isLoading) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp
                    )
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Open",
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                            contentDescription = "Open Day Book",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // Net / In / Out strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MiniFlowPill(
                    label = "Net",
                    value = "$netSign${formatCurrency(kotlin.math.abs(summary.netFlow), currencySymbol)}",
                    bgColor = if (netPositive) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.errorContainer,
                    fgColor = if (netPositive) MaterialTheme.colorScheme.onPrimaryContainer
                    else MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.weight(1.15f)
                )
                MiniFlowPill(
                    label = "In",
                    value = formatCurrency(summary.totalIn, currencySymbol),
                    bgColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    fgColor = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.weight(1f)
                )
                MiniFlowPill(
                    label = "Out",
                    value = formatCurrency(summary.totalOut, currencySymbol),
                    bgColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    fgColor = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f)
                )
            }

            // Cash / UPI / Card compact split row
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                ModeMiniChip("Cash", formatCurrency(cashNet, currencySymbol), Modifier.weight(1f))
                ModeMiniChip("UPI", formatCurrency(upiNet, currencySymbol), Modifier.weight(1f))
                ModeMiniChip("Card", formatCurrency(cardNet, currencySymbol), Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun MiniFlowPill(
    label: String,
    value: String,
    bgColor: androidx.compose.ui.graphics.Color,
    fgColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = bgColor
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = fgColor.copy(alpha = 0.8f)
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = fgColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ModeMiniChip(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.width(4.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DayBookScreen(
    billsState: UiState<List<Bill>>,
    khataAccountsState: UiState<List<KhataAccount>>,
    khataEntriesForDate: List<KhataEntry>,
    isKhataEntriesLoading: Boolean,
    purchasesState: UiState<List<Purchase>>,
    purchaseReturnsState: UiState<List<PurchaseReturn>>,
    cashEntriesState: UiState<List<CashEntry>>,
    settings: BusinessSettings,
    isBusy: Boolean,
    onRefreshKhataForDate: (String) -> Unit,
    onSaveCashEntry: (
        existingId: String?,
        direction: CashDirection,
        category: CashCategory,
        title: String,
        amount: Double,
        paymentMode: PaymentMode,
        entryDateKey: String,
        notes: String,
        onSuccess: () -> Unit
    ) -> Unit,
    onDeleteCashEntry: (String, () -> Unit) -> Unit,
    onNotice: (String) -> Unit,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    val todayKey = remember { todayDateKey() }
    var selectedDateKey by remember { mutableStateOf(todayKey) }
    var typeFilter by remember { mutableStateOf(DayBookFilter.ALL) }
    var modeFilter by remember { mutableStateOf<PaymentMode?>(null) }
    var showBreakdown by remember { mutableStateOf(false) }
    var showDatePicker by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showEntrySheet by remember { mutableStateOf(false) }
    var editingCashEntry by remember { mutableStateOf<CashEntry?>(null) }

    val bills = (billsState as? UiState.Success)?.data ?: emptyList()
    val khataAccounts = (khataAccountsState as? UiState.Success)?.data ?: emptyList()
    val purchases = (purchasesState as? UiState.Success)?.data ?: emptyList()
    val returns = (purchaseReturnsState as? UiState.Success)?.data ?: emptyList()
    val cashEntries = (cashEntriesState as? UiState.Success)?.data ?: emptyList()

    val khataActivityKey = remember(khataAccounts) {
        khataAccounts.map { "${it.id}:${it.lastActivityAt?.seconds ?: 0L}" }
    }
    LaunchedEffect(selectedDateKey, khataActivityKey) {
        onRefreshKhataForDate(selectedDateKey)
    }

    val summary by remember(selectedDateKey, bills, khataAccounts, khataEntriesForDate, purchases, returns, cashEntries) {
        derivedStateOf {
            buildDayBookSummary(
                dateKey = selectedDateKey,
                bills = bills,
                khataAccounts = khataAccounts,
                khataEntries = khataEntriesForDate,
                purchases = purchases,
                purchaseReturns = returns,
                cashEntries = cashEntries
            )
        }
    }

    val filteredRows by remember(summary, typeFilter, modeFilter) {
        derivedStateOf {
            filterDayBookRows(summary.rows, typeFilter, modeFilter)
        }
    }

    val currency = settings.currencySymbol
    val isFutureDisabled = selectedDateKey >= todayKey

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = stringResource(R.string.day_book_title),
                            style = MaterialTheme.typography.headlineSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = formatDayBookFullDate(selectedDateKey),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("day_book_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Back"
                        )
                    }
                },
                actions = {
                    IconButton(
                        onClick = { showShareSheet = true },
                        modifier = Modifier.testTag("day_book_share_eod_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Share,
                            contentDescription = stringResource(R.string.cd_share_day_book),
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = {
                    editingCashEntry = null
                    showEntrySheet = true
                },
                icon = { Icon(Icons.Rounded.Add, contentDescription = null) },
                text = { Text(stringResource(R.string.day_book_fab_label)) },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.testTag("day_book_add_entry_fab")
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (cashEntriesState is UiState.Error) {
                item { ErrorBanner(message = cashEntriesState.message) }
            }

            // Date Navigation Strip
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(
                            onClick = { selectedDateKey = shiftDateKey(selectedDateKey, -1) },
                            modifier = Modifier.testTag("day_book_prev_day")
                        ) {
                            Icon(Icons.Rounded.ChevronLeft, contentDescription = "Previous day")
                        }

                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showDatePicker = true }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("day_book_date_picker_trigger"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.CalendarToday,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = formatDayBookDateLabel(selectedDateKey, todayKey),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (selectedDateKey != todayKey) {
                                TextButton(
                                    onClick = { selectedDateKey = todayKey },
                                    modifier = Modifier.testTag("day_book_today_button")
                                ) {
                                    Text("Today", style = MaterialTheme.typography.labelLarge)
                                }
                            }
                            IconButton(
                                onClick = {
                                    if (!isFutureDisabled) {
                                        selectedDateKey = shiftDateKey(selectedDateKey, 1)
                                    }
                                },
                                enabled = !isFutureDisabled,
                                modifier = Modifier.testTag("day_book_next_day")
                            ) {
                                Icon(Icons.Rounded.ChevronRight, contentDescription = "Next day")
                            }
                        }
                    }
                }
            }

            // Hero Net Cash Flow Card
            item {
                val netPositive = summary.netFlow >= -0.005
                val netSign = if (netPositive) "+" else "-"
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Box(
                        modifier = Modifier
                            .background(
                                Brush.linearGradient(
                                    colors = listOf(
                                        MaterialTheme.colorScheme.primary,
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.86f)
                                    )
                                )
                            )
                            .padding(20.dp)
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column {
                                    Text(
                                        text = "Net cash flow",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "$netSign${formatCurrency(kotlin.math.abs(summary.netFlow), currency)}",
                                        style = MaterialTheme.typography.displaySmall.copy(
                                            fontFamily = MonoFontFamily,
                                            fontWeight = FontWeight.Bold
                                        ),
                                        color = MaterialTheme.colorScheme.onPrimary
                                    )
                                }
                                if (isKhataEntriesLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(20.dp),
                                        color = MaterialTheme.colorScheme.onPrimary,
                                        strokeWidth = 2.dp
                                    )
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                HeroDayBookPill(
                                    label = "Money In (${summary.inCount})",
                                    value = formatCurrency(summary.totalIn, currency),
                                    modifier = Modifier.weight(1f)
                                )
                                HeroDayBookPill(
                                    label = "Money Out (${summary.outCount})",
                                    value = formatCurrency(summary.totalOut, currency),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }

            // 3-Column Payment Mode Filter Cards
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PaymentMode.entries.forEach { mode ->
                        val ms = summary.byMode[mode] ?: PaymentModeSummary(mode)
                        val selected = modeFilter == mode
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (selected) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surface
                            },
                            border = BorderStroke(
                                width = if (selected) 1.5.dp else 1.dp,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.outlineVariant
                                }
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .clickable {
                                    modeFilter = if (selected) null else mode
                                }
                                .testTag("day_book_mode_card_${mode.name.lowercase()}")
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Icon(
                                        imageVector = paymentModeIcon(mode),
                                        contentDescription = null,
                                        tint = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.primary
                                        },
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Text(
                                        text = mode.shortLabel,
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onPrimaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.onSurface
                                        }
                                    )
                                }
                                Text(
                                    text = formatCurrency(ms.net, currency),
                                    style = MaterialTheme.typography.titleSmall.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${ms.count} txns",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.78f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }

            // Expandable Source Breakdown Card
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { showBreakdown = !showBreakdown }
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Category breakdown",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold)
                            )
                            Icon(
                                imageVector = if (showBreakdown) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                                contentDescription = if (showBreakdown) "Collapse breakdown" else "Expand breakdown"
                            )
                        }
                        AnimatedVisibility(visible = showBreakdown) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp)
                                    .padding(bottom = 14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                BreakdownRow("Sales collected", summary.salesIn, currency, isPositive = true)
                                BreakdownRow("Khata received", summary.khataIn, currency, isPositive = true)
                                BreakdownRow("Supplier refunds", summary.refundsIn, currency, isPositive = true)
                                BreakdownRow("Manual cash in", summary.manualIn, currency, isPositive = true)
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                                BreakdownRow("Supplier payments", summary.purchasesOut, currency, isPositive = false)
                                BreakdownRow("Expenses & cash out", summary.manualOut, currency, isPositive = false)
                            }
                        }
                    }
                }
            }

            // Filter Chips Row
            item {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    DayBookFilter.entries.forEach { filter ->
                        FilterChip(
                            selected = typeFilter == filter,
                            onClick = { typeFilter = filter },
                            label = { Text(filter.label) },
                            modifier = Modifier.testTag("day_book_filter_${filter.name.lowercase()}")
                        )
                    }
                    if (modeFilter != null) {
                        FilterChip(
                            selected = true,
                            onClick = { modeFilter = null },
                            label = { Text("Clear ${modeFilter?.shortLabel}") }
                        )
                    }
                }
            }

            // Entries Timeline
            if (filteredRows.isEmpty()) {
                item {
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = MaterialTheme.colorScheme.surface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        EmptyStateCard(
                            title = "No cash movement on this date",
                            description = "Paid bills, Khata payments, supplier payments, and manual cash entries appear here automatically.",
                            actionLabel = "Add cash entry",
                            onAction = {
                                editingCashEntry = null
                                showEntrySheet = true
                            }
                        )
                    }
                }
            } else {
                items(filteredRows, key = { it.id }) { row ->
                    DayBookEntryCard(
                        row = row,
                        currency = currency,
                        onClick = {
                            if (row.isManual && row.sourceCashEntry != null) {
                                editingCashEntry = row.sourceCashEntry
                                showEntrySheet = true
                            }
                        }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(84.dp)) }
        }
    }

    if (showDatePicker) {
        val initialMillis = remember(selectedDateKey) {
            dateKeyToStartMillis(selectedDateKey, TimeZone.getTimeZone("UTC"))
        }
        val datePickerState = rememberDatePickerState(initialSelectedDateMillis = initialMillis)
        DatePickerDialog(
            onDismissRequest = { showDatePicker = false },
            confirmButton = {
                TextButton(
                    onClick = {
                        datePickerState.selectedDateMillis?.let { millis ->
                            selectedDateKey = epochMillisToDateKey(millis, TimeZone.getTimeZone("UTC"))
                        }
                        showDatePicker = false
                    }
                ) {
                    Text("Apply")
                }
            },
            dismissButton = {
                TextButton(onClick = { showDatePicker = false }) {
                    Text("Cancel")
                }
            }
        ) {
            DatePicker(state = datePickerState)
        }
    }

    if (showEntrySheet) {
        CashEntryEditorSheet(
            existingEntry = editingCashEntry,
            defaultDateKey = selectedDateKey,
            currencySymbol = currency,
            isBusy = isBusy,
            onSave = { existingId, direction, category, title, amount, paymentMode, entryDateKey, notes ->
                onSaveCashEntry(
                    existingId,
                    direction,
                    category,
                    title,
                    amount,
                    paymentMode,
                    entryDateKey,
                    notes
                ) {
                    showEntrySheet = false
                    editingCashEntry = null
                }
            },
            onDelete = { entryId ->
                onDeleteCashEntry(entryId) {
                    showEntrySheet = false
                    editingCashEntry = null
                }
            },
            onDismiss = {
                showEntrySheet = false
                editingCashEntry = null
            }
        )
    }

    if (showShareSheet) {
        DayBookShareSheet(
            businessName = settings.businessName,
            summary = summary,
            currencySymbol = currency,
            onNotice = onNotice,
            onDismiss = { showShareSheet = false }
        )
    }
}

@Composable
private fun HeroDayBookPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.14f)
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.8f)
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.titleSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun BreakdownRow(
    label: String,
    amount: Double,
    currency: String,
    isPositive: Boolean
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = if (amount <= 0.005) formatCurrency(0.0, currency)
            else "${if (isPositive) "+" else "-"}${formatCurrency(amount, currency)}",
            style = MaterialTheme.typography.bodySmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.SemiBold
            ),
            color = when {
                amount <= 0.005 -> MaterialTheme.colorScheme.onSurfaceVariant
                isPositive -> MaterialTheme.colorScheme.primary
                else -> MaterialTheme.colorScheme.error
            }
        )
    }
}

@Composable
private fun DayBookEntryCard(
    row: DayBookRow,
    currency: String,
    onClick: () -> Unit
) {
    val isIn = row.direction == CashDirection.IN
    val amountPrefix = if (isIn) "+" else "-"
    val amountColor = if (isIn) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
    val (badgeBg, badgeFg) = if (isIn) {
        MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    val timeText = formatEntryTime(row.timestampMillis)

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .then(if (row.isManual) Modifier.clickable(onClick = onClick) else Modifier)
            .testTag("day_book_row_${row.id}")
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = badgeBg,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isIn) Icons.Rounded.ArrowDownward else Icons.Rounded.ArrowUpward,
                        contentDescription = null,
                        tint = badgeFg,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = row.title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = buildString {
                        append(row.subtitle)
                        if (timeText.isNotEmpty()) {
                            append(" • ")
                            append(timeText)
                        }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StatusBadge(
                        text = row.source.label.uppercase(),
                        containerColor = badgeBg,
                        contentColor = badgeFg
                    )
                    PaymentModeBadge(mode = row.paymentMode)
                    if (row.isManual) {
                        Text(
                            text = "Tap to edit",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Text(
                text = "$amountPrefix${formatCurrency(row.amount, currency)}",
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = amountColor,
                maxLines = 1
            )
        }
    }
}
