package com.example.ui.analytics

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ShowChart
import androidx.compose.material.icons.automirrored.rounded.TrendingDown
import androidx.compose.material.icons.automirrored.rounded.TrendingUp
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.Bill
import com.example.ui.theme.MonoFontFamily
import com.example.util.formatCurrency
import kotlin.math.abs
import kotlin.math.roundToInt

@Composable
fun SalesAnalyticsCard(
    bills: List<Bill>,
    currencySymbol: String,
    isLoading: Boolean,
    onCreateBill: () -> Unit,
    modifier: Modifier = Modifier
) {
    var selectedRange by remember { mutableStateOf(SalesTimeRange.WEEK) }
    var chartType by remember { mutableStateOf(SalesChartType.AREA_LINE) }
    var showPaid by remember { mutableStateOf(true) }
    var showPending by remember { mutableStateOf(true) }
    var selectedDayIndex by remember { mutableStateOf<Int?>(null) }

    val summary = remember(bills, selectedRange) {
        aggregateSalesTrends(bills = bills, range = selectedRange)
    }

    val safeSelectedIndex = selectedDayIndex?.takeIf { it in summary.points.indices }
    val selectedPoint = safeSelectedIndex?.let { summary.points[it] }

    val paidColor = MaterialTheme.colorScheme.primary
    val pendingColor = MaterialTheme.colorScheme.tertiary

    val activeDaysCount = summary.range.days
    val avgLabelValue = when {
        showPaid && showPending -> (summary.totalPaid + summary.totalPending) / activeDaysCount
        showPaid -> summary.avgDailyPaid
        else -> summary.avgDailyPending
    }
    val peakDay = when {
        showPaid && showPending -> summary.peakCombinedDay
        showPaid -> summary.peakPaidDay
        else -> summary.peakPendingDay
    }
    val peakAmount = peakDay?.let {
        when {
            showPaid && showPending -> it.combinedTotal
            showPaid -> it.paidTotal
            else -> it.pendingTotal
        }
    }

    val chartContentDescription =
        "${selectedRange.label} sales trend. Paid ${formatCurrency(summary.totalPaid, currencySymbol)}, " +
            "Pending ${formatCurrency(summary.totalPending, currencySymbol)}."

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier
            .fillMaxWidth()
            .testTag("sales_analytics_card")
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header + Chart Type Segmented Toggle
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.analytics_title),
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = stringResource(R.string.analytics_subtitle),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { chartType = SalesChartType.AREA_LINE },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (chartType == SalesChartType.AREA_LINE) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                contentColor = if (chartType == SalesChartType.AREA_LINE) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ),
                            modifier = Modifier.testTag("analytics_chart_type_area")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ShowChart,
                                contentDescription = stringResource(R.string.cd_chart_type_area),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = { chartType = SalesChartType.BAR },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = if (chartType == SalesChartType.BAR) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    Color.Transparent
                                },
                                contentColor = if (chartType == SalesChartType.BAR) {
                                    MaterialTheme.colorScheme.onPrimaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                }
                            ),
                            modifier = Modifier.testTag("analytics_chart_type_bar")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.BarChart,
                                contentDescription = stringResource(R.string.cd_chart_type_bar),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }

            // Timeframe Selector Row + Delta Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SalesTimeRange.entries.forEach { range ->
                        val isSelected = selectedRange == range
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) {
                                MaterialTheme.colorScheme.primary
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)
                            },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .widthIn(min = 48.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable {
                                    selectedRange = range
                                    selectedDayIndex = null
                                }
                                .testTag("analytics_range_${range.label.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(
                                    text = range.label,
                                    style = MaterialTheme.typography.labelLarge.copy(
                                        fontFamily = MonoFontFamily,
                                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.onPrimary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }

                DeltaTrendBadge(
                    paidDeltaPercent = summary.paidDeltaPercent,
                    hasPaidSales = summary.totalPaid > 0.0
                )
            }

            // Interactive Series Summary / Legend Pills (guard prevents turning both off)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                SeriesLegendPill(
                    label = stringResource(R.string.analytics_paid),
                    amount = formatCurrency(summary.totalPaid, currencySymbol),
                    dotColor = paidColor,
                    active = showPaid,
                    onClick = {
                        if (showPaid && !showPending) return@SeriesLegendPill
                        showPaid = !showPaid
                    },
                    testTag = "analytics_legend_paid",
                    modifier = Modifier.weight(1f)
                )
                SeriesLegendPill(
                    label = stringResource(R.string.analytics_pending),
                    amount = formatCurrency(summary.totalPending, currencySymbol),
                    dotColor = pendingColor,
                    active = showPending,
                    onClick = {
                        if (showPending && !showPaid) return@SeriesLegendPill
                        showPending = !showPending
                    },
                    testTag = "analytics_legend_pending",
                    modifier = Modifier.weight(1f)
                )
            }

            // Chart Plot Area
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                val containerWidthPx = with(LocalDensity.current) { maxWidth.toPx() }

                SalesTrendCanvas(
                    summary = summary,
                    currencySymbol = currencySymbol,
                    chartType = chartType,
                    showPaid = showPaid,
                    showPending = showPending,
                    selectedIndex = safeSelectedIndex,
                    animationKey = "${selectedRange.name}_${chartType.name}_${showPaid}_${showPending}",
                    onSelectIndex = { selectedDayIndex = it },
                    chartContentDescription = chartContentDescription,
                    modifier = Modifier.fillMaxSize()
                )

                if (isLoading && !summary.hasAnySales) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)),
                        contentAlignment = Alignment.Center
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(26.dp),
                            strokeWidth = 2.5.dp,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                } else if (!summary.hasAnySales) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = 16.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = stringResource(R.string.analytics_empty_title),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FilledTonalButton(
                                    onClick = onCreateBill,
                                    shape = RoundedCornerShape(12.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                                    modifier = Modifier
                                        .heightIn(min = 48.dp)
                                        .testTag("analytics_empty_create_bill")
                                ) {
                                    Text(
                                        text = stringResource(R.string.analytics_create_bill),
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                        }
                    }
                }

                // Floating Tooltip Overlay (clamped horizontally inside card bounds)
                androidx.compose.animation.AnimatedVisibility(
                    visible = selectedPoint != null && summary.hasAnySales,
                    enter = fadeIn(),
                    exit = fadeOut(),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    selectedPoint?.let { point ->
                        val density = LocalDensity.current
                        val tooltipWidthPx = with(density) { 164.dp.toPx() }
                        val ratio = when {
                            summary.points.size <= 1 -> 0.5f
                            chartType == SalesChartType.BAR ->
                                ((safeSelectedIndex ?: 0) + 0.5f) / summary.points.size.toFloat()
                            else ->
                                (safeSelectedIndex ?: 0).toFloat() / (summary.points.size - 1).toFloat()
                        }
                        val preferredX = (containerWidthPx * ratio) - (tooltipWidthPx / 2f)
                        val clampedX = preferredX.coerceIn(0f, (containerWidthPx - tooltipWidthPx).coerceAtLeast(0f))

                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surface,
                            tonalElevation = 6.dp,
                            shadowElevation = 6.dp,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                            modifier = Modifier
                                .offset { IntOffset(clampedX.roundToInt(), with(density) { 2.dp.roundToPx() }) }
                                .width(164.dp)
                                .clickable { selectedDayIndex = null }
                                .testTag("analytics_tooltip")
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = point.fullDateLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                if (showPaid) {
                                    TooltipMetricRow(
                                        dotColor = paidColor,
                                        label = "${stringResource(R.string.analytics_paid)} (${point.paidCount})",
                                        value = formatCurrency(point.paidTotal, currencySymbol)
                                    )
                                }
                                if (showPending) {
                                    TooltipMetricRow(
                                        dotColor = pendingColor,
                                        label = "${stringResource(R.string.analytics_pending)} (${point.pendingCount})",
                                        value = formatCurrency(point.pendingTotal, currencySymbol)
                                    )
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

            // Footer Strip: Avg / day & Peak day
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(R.string.analytics_avg_per_day),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = formatCurrency(avgLabelValue, currencySymbol),
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    horizontalAlignment = Alignment.End,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = stringResource(R.string.analytics_peak_day),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = if (peakDay != null && peakAmount != null) {
                            "${peakDay.fullDateLabel} • ${formatCompactCurrency(peakAmount, currencySymbol)}"
                        } else {
                            "—"
                        },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFamily = MonoFontFamily,
                            fontWeight = FontWeight.Bold
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
private fun SeriesLegendPill(
    label: String,
    amount: String,
    dotColor: Color,
    active: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (active) {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
        } else {
            Color.Transparent
        },
        border = BorderStroke(
            1.dp,
            if (active) dotColor.copy(alpha = 0.35f) else MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = modifier
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .alpha(if (active) 1f else 0.52f)
            .testTag(testTag)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(dotColor)
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium.copy(
                        textDecoration = if (active) TextDecoration.None else TextDecoration.LineThrough
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(
                text = amount,
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.Bold
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun DeltaTrendBadge(
    paidDeltaPercent: Double?,
    hasPaidSales: Boolean
) {
    if (paidDeltaPercent == null && !hasPaidSales) return

    val isPositive = paidDeltaPercent == null || paidDeltaPercent >= 0.0
    val containerColor = if (isPositive) {
        MaterialTheme.colorScheme.primaryContainer
    } else {
        MaterialTheme.colorScheme.errorContainer
    }
    val contentColor = if (isPositive) {
        MaterialTheme.colorScheme.onPrimaryContainer
    } else {
        MaterialTheme.colorScheme.onErrorContainer
    }

    val text = if (paidDeltaPercent == null) {
        stringResource(R.string.analytics_new_sales)
    } else {
        val rounded = abs(paidDeltaPercent).roundToInt()
        if (paidDeltaPercent >= 0) "+$rounded%" else "-$rounded%"
    }

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = containerColor
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = if (isPositive) {
                    Icons.AutoMirrored.Rounded.TrendingUp
                } else {
                    Icons.AutoMirrored.Rounded.TrendingDown
                },
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
            Text(
                text = text,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFamily = MonoFontFamily,
                    fontWeight = FontWeight.SemiBold
                ),
                color = contentColor
            )
        }
    }
}

@Composable
private fun TooltipMetricRow(
    dotColor: Color,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(dotColor)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall.copy(
                fontFamily = MonoFontFamily,
                fontWeight = FontWeight.Bold
            ),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1
        )
    }
}
