package com.example.ui.analytics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.MonoFontFamily
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.roundToInt

private const val GRID_STEPS = 4

@Composable
internal fun SalesTrendCanvas(
    summary: SalesTrendSummary,
    currencySymbol: String,
    chartType: SalesChartType,
    showPaid: Boolean,
    showPending: Boolean,
    selectedIndex: Int?,
    animationKey: Any,
    onSelectIndex: (Int?) -> Unit,
    chartContentDescription: String,
    modifier: Modifier = Modifier
) {
    val points = summary.points
    if (points.isEmpty()) return

    val paidColor = MaterialTheme.colorScheme.primary
    val pendingColor = MaterialTheme.colorScheme.tertiary
    val gridColor = MaterialTheme.colorScheme.outlineVariant
    val labelColor = MaterialTheme.colorScheme.onSurfaceVariant
    val surfaceColor = MaterialTheme.colorScheme.surface
    val highlightBandColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)

    val axisTextStyle = remember(labelColor) {
        TextStyle(
            fontFamily = MonoFontFamily,
            fontSize = 10.sp,
            color = labelColor
        )
    }

    val textMeasurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val haptic = LocalHapticFeedback.current

    val ceiling = remember(summary, showPaid, showPending) {
        summary.niceCeilingFor(showPaid, showPending)
    }

    // Reserve left gutter based on longest Y-axis label width so currency symbols never clip
    val longestTickText = remember(ceiling, currencySymbol) {
        formatCompactCurrency(ceiling, currencySymbol)
    }
    val leftPaddingPx = remember(longestTickText, axisTextStyle, density) {
        val measured = textMeasurer.measure(longestTickText, style = axisTextStyle).size.width
        with(density) { (measured.toDp() + 10.dp).coerceAtLeast(40.dp).toPx() }
    }
    val rightPaddingPx = with(density) { 10.dp.toPx() }
    val topPaddingPx = with(density) { 12.dp.toPx() }
    val bottomPaddingPx = with(density) { 26.dp.toPx() }

    val revealState = remember(animationKey) { mutableFloatStateOf(0f) }
    LaunchedEffect(animationKey) {
        revealState.floatValue = 0f
        animate(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
        ) { value, _ -> revealState.floatValue = value }
    }
    val progress = revealState.floatValue.coerceIn(0f, 1f)

    fun resolveIndex(touchX: Float, canvasWidth: Int): Int {
        val plotWidth = (canvasWidth - leftPaddingPx - rightPaddingPx).coerceAtLeast(1f)
        val clamped = (touchX - leftPaddingPx).coerceIn(0f, plotWidth)
        return when {
            points.size <= 1 -> 0
            chartType == SalesChartType.BAR -> {
                val slotWidth = plotWidth / points.size
                (clamped / slotWidth).toInt().coerceIn(0, points.lastIndex)
            }
            else -> {
                ((clamped / plotWidth) * (points.size - 1))
                    .roundToInt()
                    .coerceIn(0, points.lastIndex)
            }
        }
    }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics { contentDescription = chartContentDescription }
            .pointerInput(points.size, chartType, leftPaddingPx, rightPaddingPx) {
                detectTapGestures { offset ->
                    val idx = resolveIndex(offset.x, size.width)
                    val next = if (selectedIndex == idx) null else idx
                    onSelectIndex(next)
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
            .pointerInput(points.size, chartType, leftPaddingPx, rightPaddingPx) {
                var lastReported: Int? = null
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val idx = resolveIndex(offset.x, size.width)
                        lastReported = idx
                        onSelectIndex(idx)
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val idx = resolveIndex(change.position.x, size.width)
                        if (idx != lastReported) {
                            lastReported = idx
                            onSelectIndex(idx)
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                    }
                )
            }
    ) {
        val plotLeft = leftPaddingPx
        val plotRight = (size.width - rightPaddingPx).coerceAtLeast(plotLeft + 1f)
        val plotTop = topPaddingPx
        val plotBottom = (size.height - bottomPaddingPx).coerceAtLeast(plotTop + 1f)
        val plotWidth = plotRight - plotLeft
        val plotHeight = plotBottom - plotTop

        drawYAxisAndGrid(
            plotLeft = plotLeft,
            plotRight = plotRight,
            plotTop = plotTop,
            plotBottom = plotBottom,
            ceiling = ceiling,
            currencySymbol = currencySymbol,
            gridColor = gridColor,
            axisTextStyle = axisTextStyle,
            textMeasurer = textMeasurer
        )

        val xAt: (Int) -> Float = { index ->
            when {
                points.size <= 1 -> plotLeft + plotWidth / 2f
                chartType == SalesChartType.BAR -> {
                    val slot = plotWidth / points.size
                    plotLeft + slot * index + slot / 2f
                }
                else -> plotLeft + (plotWidth * index) / (points.size - 1)
            }
        }
        val yAt: (Double) -> Float = { value ->
            val ratio = (value / ceiling).coerceIn(0.0, 1.0).toFloat()
            plotBottom - ratio * plotHeight
        }

        // Selected day guide / highlight band
        if (selectedIndex != null && selectedIndex in points.indices) {
            val focusX = xAt(selectedIndex)
            if (chartType == SalesChartType.BAR) {
                val slotWidth = plotWidth / points.size
                drawRect(
                    color = highlightBandColor,
                    topLeft = Offset(focusX - slotWidth / 2f, plotTop),
                    size = Size(slotWidth, plotHeight)
                )
            } else {
                drawLine(
                    color = gridColor.copy(alpha = 0.95f),
                    start = Offset(focusX, plotTop),
                    end = Offset(focusX, plotBottom),
                    strokeWidth = 1.25.dp.toPx(),
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))
                )
            }
        }

        when (chartType) {
            SalesChartType.AREA_LINE -> {
                clipRect(
                    left = plotLeft - 4.dp.toPx(),
                    top = 0f,
                    right = plotLeft + (plotWidth + 8.dp.toPx()) * progress,
                    bottom = plotBottom + 4.dp.toPx()
                ) {
                    if (showPending) {
                        val pendingOffsets = points.mapIndexed { i, p -> Offset(xAt(i), yAt(p.pendingTotal)) }
                        drawAreaLineSeries(
                            offsets = pendingOffsets,
                            baselineY = plotBottom,
                            color = pendingColor,
                            fillAlphaTop = 0.16f
                        )
                    }
                    if (showPaid) {
                        val paidOffsets = points.mapIndexed { i, p -> Offset(xAt(i), yAt(p.paidTotal)) }
                        drawAreaLineSeries(
                            offsets = paidOffsets,
                            baselineY = plotBottom,
                            color = paidColor,
                            fillAlphaTop = 0.24f
                        )
                    }
                }

                // Draw dots cleanly above clipped line reveal once mostly revealed
                if (progress > 0.25f) {
                    if (showPending) {
                        drawSeriesMarkers(
                            points = points,
                            xAt = xAt,
                            yAt = { p -> yAt(p.pendingTotal) },
                            valueAt = { p -> p.pendingTotal },
                            selectedIndex = selectedIndex,
                            seriesColor = pendingColor,
                            surfaceColor = surfaceColor
                        )
                    }
                    if (showPaid) {
                        drawSeriesMarkers(
                            points = points,
                            xAt = xAt,
                            yAt = { p -> yAt(p.paidTotal) },
                            valueAt = { p -> p.paidTotal },
                            selectedIndex = selectedIndex,
                            seriesColor = paidColor,
                            surfaceColor = surfaceColor
                        )
                    }
                }
            }

            SalesChartType.BAR -> {
                drawGroupedBars(
                    points = points,
                    plotWidth = plotWidth,
                    plotBottom = plotBottom,
                    xAt = xAt,
                    yAt = yAt,
                    showPaid = showPaid,
                    showPending = showPending,
                    paidColor = paidColor,
                    pendingColor = pendingColor,
                    selectedIndex = selectedIndex,
                    progress = progress
                )
            }
        }

        drawXAxisLabels(
            points = points,
            plotLeft = plotLeft,
            plotRight = plotRight,
            plotBottom = plotBottom,
            xAt = xAt,
            selectedIndex = selectedIndex,
            axisTextStyle = axisTextStyle,
            activeLabelColor = paidColor,
            textMeasurer = textMeasurer
        )
    }
}

private fun DrawScope.drawYAxisAndGrid(
    plotLeft: Float,
    plotRight: Float,
    plotTop: Float,
    plotBottom: Float,
    ceiling: Double,
    currencySymbol: String,
    gridColor: Color,
    axisTextStyle: TextStyle,
    textMeasurer: TextMeasurer
) {
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f))
    val plotHeight = plotBottom - plotTop

    for (step in 0..GRID_STEPS) {
        val ratio = step.toFloat() / GRID_STEPS.toFloat()
        val y = plotBottom - ratio * plotHeight
        val isBaseline = step == 0

        drawLine(
            color = if (isBaseline) gridColor else gridColor.copy(alpha = 0.65f),
            start = Offset(plotLeft, y),
            end = Offset(plotRight, y),
            strokeWidth = if (isBaseline) 1.2.dp.toPx() else 0.9.dp.toPx(),
            pathEffect = if (isBaseline) null else dashEffect
        )

        val tickVal = ceiling * ratio
        val label = formatCompactCurrency(tickVal, currencySymbol)
        val measured = textMeasurer.measure(label, style = axisTextStyle)
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(
                x = (plotLeft - measured.size.width - 8.dp.toPx()).coerceAtLeast(0f),
                y = y - measured.size.height / 2f
            )
        )
    }
}

private fun DrawScope.drawAreaLineSeries(
    offsets: List<Offset>,
    baselineY: Float,
    color: Color,
    fillAlphaTop: Float
) {
    if (offsets.isEmpty()) return

    val linePath = buildClampedBezierPath(offsets, baselineY)
    val fillPath = Path().apply {
        addPath(linePath)
        lineTo(offsets.last().x, baselineY)
        lineTo(offsets.first().x, baselineY)
        close()
    }

    drawPath(
        path = fillPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                color.copy(alpha = fillAlphaTop),
                color.copy(alpha = 0.0f)
            ),
            startY = offsets.minOf { it.y },
            endY = baselineY
        )
    )

    drawPath(
        path = linePath,
        color = color,
        style = Stroke(
            width = 2.5.dp.toPx(),
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}

/**
 * Uses horizontal tangent control points clamped vertically within each segment's y-range so
 * smooth curves never overshoot below the zero revenue baseline.
 */
private fun buildClampedBezierPath(points: List<Offset>, baselineY: Float): Path {
    val path = Path()
    val first = points.first()
    path.moveTo(first.x, first.y)

    if (points.size == 1) {
        return path
    }

    for (i in 0 until points.lastIndex) {
        val p0 = points[i]
        val p1 = points[i + 1]
        val midX = (p0.x + p1.x) / 2f
        val y0 = p0.y.coerceAtMost(baselineY)
        val y1 = p1.y.coerceAtMost(baselineY)
        path.cubicTo(
            midX, y0,
            midX, y1,
            p1.x, y1
        )
    }
    return path
}

private fun DrawScope.drawSeriesMarkers(
    points: List<DailySalesPoint>,
    xAt: (Int) -> Float,
    yAt: (DailySalesPoint) -> Float,
    valueAt: (DailySalesPoint) -> Double,
    selectedIndex: Int?,
    seriesColor: Color,
    surfaceColor: Color
) {
    val peakValue = points.maxOfOrNull(valueAt) ?: 0.0
    val showAllNonZero = points.size <= 7

    for (i in points.indices) {
        val p = points[i]
        val value = valueAt(p)
        val isSelected = selectedIndex == i
        val isPeak = peakValue > 0.0 && value == peakValue

        if (!isSelected && !isPeak && !(showAllNonZero && value > 0.0)) continue

        val center = Offset(xAt(i), yAt(p))
        if (isSelected) {
            drawCircle(
                color = seriesColor.copy(alpha = 0.22f),
                radius = 9.dp.toPx(),
                center = center
            )
            drawCircle(
                color = seriesColor,
                radius = 5.dp.toPx(),
                center = center
            )
            drawCircle(
                color = surfaceColor,
                radius = 2.2.dp.toPx(),
                center = center
            )
        } else {
            drawCircle(
                color = surfaceColor,
                radius = 4.dp.toPx(),
                center = center
            )
            drawCircle(
                color = seriesColor,
                radius = 3.dp.toPx(),
                center = center
            )
        }
    }
}

private fun DrawScope.drawGroupedBars(
    points: List<DailySalesPoint>,
    plotWidth: Float,
    plotBottom: Float,
    xAt: (Int) -> Float,
    yAt: (Double) -> Float,
    showPaid: Boolean,
    showPending: Boolean,
    paidColor: Color,
    pendingColor: Color,
    selectedIndex: Int?,
    progress: Float
) {
    val activeSeriesCount = (if (showPaid) 1 else 0) + (if (showPending) 1 else 0)
    if (activeSeriesCount == 0) return

    val slotWidth = plotWidth / max(points.size, 1)
    val groupWidth = (slotWidth * if (points.size <= 7) 0.62f else if (points.size <= 14) 0.68f else 0.76f)
        .coerceAtMost(with(this) { 36.dp.toPx() })
    val innerGap = if (activeSeriesCount == 2) (slotWidth * 0.08f).coerceIn(1.dp.toPx(), 4.dp.toPx()) else 0f
    val barWidth = ((groupWidth - innerGap) / activeSeriesCount).coerceAtLeast(2.dp.toPx())
    val corner = CornerRadius(barWidth.coerceAtMost(6.dp.toPx()) / 2f, barWidth.coerceAtMost(6.dp.toPx()) / 2f)

    for (i in points.indices) {
        val point = points[i]
        val centerX = xAt(i)
        val groupLeft = centerX - (barWidth * activeSeriesCount + innerGap) / 2f
        val dimOthers = selectedIndex != null && selectedIndex != i
        val alphaMultiplier = if (dimOthers) 0.45f else 1f

        var slotCursor = groupLeft
        if (showPaid) {
            val rawHeight = (plotBottom - yAt(point.paidTotal)) * progress
            if (rawHeight > 0.5f) {
                val h = max(rawHeight, 2.dp.toPx())
                drawRoundRect(
                    color = paidColor.copy(alpha = alphaMultiplier),
                    topLeft = Offset(slotCursor, plotBottom - h),
                    size = Size(barWidth, h),
                    cornerRadius = corner
                )
            }
            slotCursor += barWidth + innerGap
        }
        if (showPending) {
            val rawHeight = (plotBottom - yAt(point.pendingTotal)) * progress
            if (rawHeight > 0.5f) {
                val h = max(rawHeight, 2.dp.toPx())
                drawRoundRect(
                    color = pendingColor.copy(alpha = alphaMultiplier),
                    topLeft = Offset(slotCursor, plotBottom - h),
                    size = Size(barWidth, h),
                    cornerRadius = corner
                )
            }
        }
    }
}

private fun DrawScope.drawXAxisLabels(
    points: List<DailySalesPoint>,
    plotLeft: Float,
    plotRight: Float,
    plotBottom: Float,
    xAt: (Int) -> Float,
    selectedIndex: Int?,
    axisTextStyle: TextStyle,
    activeLabelColor: Color,
    textMeasurer: TextMeasurer
) {
    val labelStep = when {
        points.size <= 7 -> 1
        points.size <= 14 -> 3
        else -> ceil(points.size / 5.5).toInt().coerceAtLeast(5)
    }

    val yTop = plotBottom + 8.dp.toPx()

    for (i in points.indices) {
        val isLast = i == points.lastIndex
        val shouldDraw = (i % labelStep == 0) || isLast
        if (!shouldDraw) continue
        // Avoid crowding the penultimate label directly into the final day label
        if (!isLast && i + labelStep > points.lastIndex && points.size > 7 && (points.lastIndex - i) < labelStep / 2 + 1) {
            continue
        }

        val isSelected = selectedIndex == i
        val style = if (isSelected) axisTextStyle.copy(color = activeLabelColor) else axisTextStyle
        val measured = textMeasurer.measure(points[i].shortLabel, style = style)
        val rawX = xAt(i) - measured.size.width / 2f
        val clampedX = rawX.coerceIn(plotLeft, (plotRight - measured.size.width).coerceAtLeast(plotLeft))
        drawText(
            textLayoutResult = measured,
            topLeft = Offset(clampedX, yTop)
        )
    }
}
