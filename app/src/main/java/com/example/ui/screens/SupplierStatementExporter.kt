package com.example.ui.screens

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import androidx.core.content.FileProvider
import com.example.util.formatCurrency
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

private const val EXPORT_DIR_NAME = "exports"
private const val STALE_EXPORT_AGE_MS = 24L * 60L * 60L * 1000L

private const val PAGE_WIDTH = 595   // A4 portrait width in points (72 dpi)
private const val PAGE_HEIGHT = 842  // A4 portrait height in points (72 dpi)
private const val MARGIN_H = 32f
private const val MARGIN_TOP = 32f
private const val MARGIN_BOTTOM = 44f
private const val CONTENT_WIDTH = PAGE_WIDTH - (MARGIN_H * 2f)

private const val COLOR_BRAND = 0xFF0F766E.toInt()       // Deep teal accent (print-safe)
private const val COLOR_BRAND_LIGHT = 0xFFE6F4F2.toInt() // Soft tinted band
private const val COLOR_INK = 0xFF111827.toInt()         // Primary text
private const val COLOR_MUTED = 0xFF6B7280.toInt()       // Secondary text
private const val COLOR_BORDER = 0xFFD1D5DB.toInt()      // Hairline border
private const val COLOR_ZEBRA = 0xFFF9FAFB.toInt()       // Subtle row striping
private const val COLOR_ERROR = 0xFFB91C1C.toInt()       // Payable / due
private const val COLOR_CREDIT = 0xFF92400E.toInt()      // Credit owed / return
private const val COLOR_WHITE = Color.WHITE

fun exportAndPrepareShareUri(
    context: Context,
    report: SupplierStatementReport,
    format: StatementExportFormat
): Pair<File, android.net.Uri> {
    val exportDir = File(context.cacheDir, EXPORT_DIR_NAME).apply { mkdirs() }
    pruneStaleExports(exportDir)

    val fileName = sanitizeStatementFileName(report.supplierName, format, report.generatedAtMillis)
    val file = File(exportDir, fileName)

    when (format) {
        StatementExportFormat.CSV -> {
            val csv = formatSupplierStatementCsv(report)
            file.writeText(csv, Charsets.UTF_8)
        }
        StatementExportFormat.PDF -> {
            renderSupplierStatementPdf(report, file)
        }
    }

    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, file)
    return file to uri
}

fun launchExportShareSheet(
    context: Context,
    fileName: String,
    uri: android.net.Uri,
    format: StatementExportFormat,
    supplierName: String
): Boolean {
    val shareIntent = Intent(Intent.ACTION_SEND).apply {
        type = format.mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        putExtra(Intent.EXTRA_SUBJECT, "$supplierName — Supplier Statement (${format.label})")
        clipData = ClipData.newUri(context.contentResolver, fileName, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    return try {
        val chooser = Intent.createChooser(shareIntent, "Share ${format.label} statement").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(chooser)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

private fun pruneStaleExports(dir: File) {
    val cutoff = System.currentTimeMillis() - STALE_EXPORT_AGE_MS
    dir.listFiles()?.forEach { f ->
        if (f.isFile && f.lastModified() < cutoff) {
            f.delete()
        }
    }
}

private fun truncateToWidth(text: String, paint: Paint, maxWidth: Float): String {
    if (paint.measureText(text) <= maxWidth) return text
    val ellipsis = "…"
    var end = text.length
    while (end > 0 && paint.measureText(text.substring(0, end) + ellipsis) > maxWidth) {
        end--
    }
    return if (end <= 0) ellipsis else text.substring(0, end) + ellipsis
}

private fun renderSupplierStatementPdf(report: SupplierStatementReport, outputFile: File) {
    val pdf = PdfDocument()
    val dateFmt = SimpleDateFormat("MMM d, yyyy", Locale.getDefault())
    val generatedFmt = SimpleDateFormat("MMM d, yyyy • h:mm a", Locale.getDefault())
    val currency = report.currencySymbol

    // Pre-configure paints
    val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_WHITE
        textSize = 18f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val headerSubPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD1FAE5.toInt()
        textSize = 9.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val sectionTitlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_INK
        textSize = 10f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_INK
        textSize = 9f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val kpiLabelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_MUTED
        textSize = 7.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val kpiValuePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_INK
        textSize = 12f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.BOLD)
    }
    val thPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_WHITE
        textSize = 7.5f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.BOLD)
    }
    val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_INK
        textSize = 7.8f
        typeface = Typeface.create(Typeface.SANS_SERIF, Typeface.NORMAL)
    }
    val monoCellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_INK
        textSize = 7.6f
        typeface = Typeface.create(Typeface.MONOSPACE, Typeface.NORMAL)
    }
    val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = COLOR_BORDER
        style = Paint.Style.STROKE
        strokeWidth = 0.7f
    }

    // Column layout summing to CONTENT_WIDTH (531f)
    // Date(62) | Type(54) | Ref(68) | Status(57) | Bill(62) | Paid(62) | Return(62) | Running Net(70+34)
    val colWidths = floatArrayOf(62f, 56f, 76f, 61f, 66f, 66f, 66f, 78f)
    val colHeaders = arrayOf("Date", "Type", "Reference", "Status", "Bill", "Paid", "Return", "Running Net")
    val colRightAlign = booleanArrayOf(false, false, false, false, true, true, true, true)
    val colStarts = FloatArray(colWidths.size)
    var accX = MARGIN_H
    for (i in colWidths.indices) {
        colStarts[i] = accX
        accX += colWidths[i]
    }

    fun drawTableHeader(canvas: Canvas, topY: Float): Float {
        val headerH = 22f
        fillPaint.color = COLOR_BRAND
        canvas.drawRoundRect(
            RectF(MARGIN_H, topY, MARGIN_H + CONTENT_WIDTH, topY + headerH),
            4f, 4f, fillPaint
        )
        val baseline = topY + 14.5f
        for (i in colHeaders.indices) {
            val label = colHeaders[i]
            if (colRightAlign[i]) {
                val w = thPaint.measureText(label)
                canvas.drawText(label, colStarts[i] + colWidths[i] - 5f - w, baseline, thPaint)
            } else {
                canvas.drawText(label, colStarts[i] + 5f, baseline, thPaint)
            }
        }
        return topY + headerH
    }

    fun drawFooter(canvas: Canvas, pageNumber: Int, totalPages: Int) {
        val lineY = PAGE_HEIGHT - 28f
        canvas.drawLine(MARGIN_H, lineY, MARGIN_H + CONTENT_WIDTH, lineY, strokePaint)
        val left = "Generated ${generatedFmt.format(Date(report.generatedAtMillis))} • ${report.businessName}"
        canvas.drawText(left, MARGIN_H, PAGE_HEIGHT - 16f, mutedPaint)
        val right = "Page $pageNumber of $totalPages"
        val rw = mutedPaint.measureText(right)
        canvas.drawText(right, MARGIN_H + CONTENT_WIDTH - rw, PAGE_HEIGHT - 16f, mutedPaint)
    }

    // Calculate pagination ahead of time so footers show exact "Page X of Y"
    val rowHeight = 20f
    val firstPageTableStartY = 236f
    val nextPageTableStartY = 74f
    val maxTableBottomY = PAGE_HEIGHT - MARGIN_BOTTOM

    val pagesRows = mutableListOf<List<SupplierStatementRow>>()
    if (report.rows.isEmpty()) {
        pagesRows.add(emptyList())
    } else {
        var idx = 0
        while (idx < report.rows.size) {
            val startY = if (pagesRows.isEmpty()) firstPageTableStartY else nextPageTableStartY
            val available = maxTableBottomY - (startY + 22f)
            val capacity = (available / rowHeight).toInt().coerceAtLeast(1)
            val end = (idx + capacity).coerceAtMost(report.rows.size)
            pagesRows.add(report.rows.subList(idx, end))
            idx = end
        }
    }

    val totalPages = pagesRows.size

    pagesRows.forEachIndexed { pageIndex, chunk ->
        val pageNum = pageIndex + 1
        val pageInfo = PdfDocument.PageInfo.Builder(PAGE_WIDTH, PAGE_HEIGHT, pageNum).create()
        val page = pdf.startPage(pageInfo)
        val canvas = page.canvas

        var y: Float
        if (pageIndex == 0) {
            // Top Brand Banner
            fillPaint.color = COLOR_BRAND
            canvas.drawRoundRect(
                RectF(MARGIN_H, MARGIN_TOP, MARGIN_H + CONTENT_WIDTH, MARGIN_TOP + 68f),
                8f, 8f, fillPaint
            )
            canvas.drawText(
                truncateToWidth(report.businessName, titlePaint, 340f),
                MARGIN_H + 14f, MARGIN_TOP + 27f, titlePaint
            )
            if (report.businessUpiId.isNotBlank()) {
                canvas.drawText(
                    truncateToWidth("UPI: ${report.businessUpiId}", headerSubPaint, 340f),
                    MARGIN_H + 14f, MARGIN_TOP + 45f, headerSubPaint
                )
            }
            val badgeLabel = "SUPPLIER STATEMENT"
            val bw = headerSubPaint.measureText(badgeLabel)
            canvas.drawText(badgeLabel, MARGIN_H + CONTENT_WIDTH - 14f - bw, MARGIN_TOP + 26f, headerSubPaint)
            val periodShort = truncateToWidth(report.periodLabel, headerSubPaint, 175f)
            val pw = headerSubPaint.measureText(periodShort)
            canvas.drawText(periodShort, MARGIN_H + CONTENT_WIDTH - 14f - pw, MARGIN_TOP + 44f, headerSubPaint)

            // Supplier Info Card
            y = MARGIN_TOP + 78f
            fillPaint.color = COLOR_ZEBRA
            val supRect = RectF(MARGIN_H, y, MARGIN_H + CONTENT_WIDTH, y + 48f)
            canvas.drawRoundRect(supRect, 6f, 6f, fillPaint)
            canvas.drawRoundRect(supRect, 6f, 6f, strokePaint)

            canvas.drawText("SUPPLIER", MARGIN_H + 12f, y + 15f, kpiLabelPaint)
            canvas.drawText(
                truncateToWidth(report.supplierName, sectionTitlePaint, 300f),
                MARGIN_H + 12f, y + 30f, sectionTitlePaint
            )
            val supMeta = buildString {
                if (report.supplierPhone.isNotBlank()) append("Phone: ${report.supplierPhone}   •   ")
                append("${report.purchaseCount} bill${if (report.purchaseCount == 1) "" else "s"}")
                append("   •   ${report.returnCount} return${if (report.returnCount == 1) "" else "s"}")
            }
            canvas.drawText(truncateToWidth(supMeta, mutedPaint, 320f), MARGIN_H + 12f, y + 42f, mutedPaint)

            val statusLabel = when (report.balanceStatus) {
                SupplierBalanceStatus.PAYABLE -> "PAYABLE"
                SupplierBalanceStatus.CREDIT -> "CREDIT OWED"
                SupplierBalanceStatus.SETTLED -> "SETTLED"
            }
            val netDisplay = when (report.balanceStatus) {
                SupplierBalanceStatus.PAYABLE -> formatCurrency(report.netBalance, currency)
                SupplierBalanceStatus.CREDIT -> formatCurrency(-report.netBalance, currency)
                SupplierBalanceStatus.SETTLED -> formatCurrency(0.0, currency)
            }
            val statusColor = when (report.balanceStatus) {
                SupplierBalanceStatus.PAYABLE -> COLOR_ERROR
                SupplierBalanceStatus.CREDIT -> COLOR_CREDIT
                SupplierBalanceStatus.SETTLED -> COLOR_BRAND
            }
            val statusW = kpiLabelPaint.measureText(statusLabel)
            kpiLabelPaint.color = statusColor
            canvas.drawText(statusLabel, MARGIN_H + CONTENT_WIDTH - 12f - statusW, y + 16f, kpiLabelPaint)
            kpiLabelPaint.color = COLOR_MUTED

            val netPaint = Paint(kpiValuePaint).apply {
                color = statusColor
                textSize = 14f
            }
            val nw = netPaint.measureText(netDisplay)
            canvas.drawText(netDisplay, MARGIN_H + CONTENT_WIDTH - 12f - nw, y + 36f, netPaint)

            // 4-Tile KPI Summary Strip
            y += 58f
            val gap = 8f
            val tileW = (CONTENT_WIDTH - gap * 3f) / 4f
            val tileH = 44f
            val kpis = listOf(
                Triple("TOTAL PURCHASED", formatCurrency(report.totalPurchased, currency), COLOR_INK),
                Triple("TOTAL PAID", formatCurrency(report.totalPaid, currency), COLOR_BRAND),
                Triple("OPEN UNPAID BILLS", formatCurrency(report.openPayable, currency), if (report.openPayable > 0.005) COLOR_ERROR else COLOR_INK),
                Triple("PENDING CREDIT", formatCurrency(report.pendingCredit, currency), if (report.pendingCredit > 0.005) COLOR_CREDIT else COLOR_INK)
            )
            kpis.forEachIndexed { i, (label, value, color) ->
                val tx = MARGIN_H + i * (tileW + gap)
                val rect = RectF(tx, y, tx + tileW, y + tileH)
                fillPaint.color = COLOR_BRAND_LIGHT
                canvas.drawRoundRect(rect, 6f, 6f, fillPaint)
                canvas.drawRoundRect(rect, 6f, 6f, strokePaint)
                canvas.drawText(label, tx + 9f, y + 15f, kpiLabelPaint)
                kpiValuePaint.color = color
                kpiValuePaint.textSize = 10.5f
                canvas.drawText(truncateToWidth(value, kpiValuePaint, tileW - 18f), tx + 9f, y + 33f, kpiValuePaint)
            }
            kpiValuePaint.color = COLOR_INK

            y += tileH + 14f
            canvas.drawText("Transaction Ledger (${report.totalTransactions})", MARGIN_H, y, sectionTitlePaint)
            y += 8f
        } else {
            // Continuation header
            canvas.drawText(
                "${report.supplierName} — Supplier Statement (continued)",
                MARGIN_H, MARGIN_TOP + 12f, sectionTitlePaint
            )
            canvas.drawText(report.periodLabel, MARGIN_H, MARGIN_TOP + 24f, mutedPaint)
            y = nextPageTableStartY
        }

        y = drawTableHeader(canvas, y)

        if (chunk.isEmpty()) {
            val emptyBox = RectF(MARGIN_H, y + 6f, MARGIN_H + CONTENT_WIDTH, y + 48f)
            fillPaint.color = COLOR_ZEBRA
            canvas.drawRoundRect(emptyBox, 6f, 6f, fillPaint)
            canvas.drawRoundRect(emptyBox, 6f, 6f, strokePaint)
            val msg = "No purchases or debit notes recorded in the selected date range."
            val mw = bodyPaint.measureText(msg)
            canvas.drawText(msg, MARGIN_H + (CONTENT_WIDTH - mw) / 2f, y + 30f, bodyPaint)
        } else {
            chunk.forEachIndexed { rowIdx, row ->
                val rowTop = y + rowIdx * rowHeight
                val rowBottom = rowTop + rowHeight
                if (rowIdx % 2 == 1) {
                    fillPaint.color = COLOR_ZEBRA
                    canvas.drawRect(MARGIN_H, rowTop, MARGIN_H + CONTENT_WIDTH, rowBottom, fillPaint)
                }
                canvas.drawLine(MARGIN_H, rowBottom, MARGIN_H + CONTENT_WIDTH, rowBottom, strokePaint)

                val baseline = rowTop + 13f
                val dateText = row.date?.toDate()?.let { dateFmt.format(it) } ?: "—"
                val billText = if (row.billAmount > 0.004) formatCurrency(row.billAmount, currency) else "—"
                val paidText = if (row.paidAmount > 0.004) formatCurrency(row.paidAmount, currency) else "—"
                val returnText = if (row.returnAmount > 0.004) "-${formatCurrency(row.returnAmount, currency)}" else "—"
                val runText = when {
                    row.runningNet > 0.005 -> formatCurrency(row.runningNet, currency)
                    row.runningNet < -0.005 -> "-${formatCurrency(-row.runningNet, currency)}"
                    else -> formatCurrency(0.0, currency)
                }

                val values = arrayOf(dateText, row.typeLabel, row.reference, row.statusLabel, billText, paidText, returnText, runText)
                for (c in values.indices) {
                    val p = if (colRightAlign[c]) monoCellPaint else cellPaint
                    p.color = when {
                        c == 1 && row.isReturn -> COLOR_CREDIT
                        c == 6 && row.returnAmount > 0.004 -> COLOR_CREDIT
                        c == 7 && row.runningNet > 0.005 -> COLOR_ERROR
                        c == 7 && row.runningNet < -0.005 -> COLOR_CREDIT
                        c == 7 -> COLOR_BRAND
                        else -> COLOR_INK
                    }
                    val text = truncateToWidth(values[c], p, colWidths[c] - 8f)
                    if (colRightAlign[c]) {
                        val tw = p.measureText(text)
                        canvas.drawText(text, colStarts[c] + colWidths[c] - 5f - tw, baseline, p)
                    } else {
                        canvas.drawText(text, colStarts[c] + 5f, baseline, p)
                    }
                }
            }
            // Note row below final table on the last page summarizing the total returns figure
            if (pageNum == totalPages) {
                val summaryY = y + chunk.size * rowHeight + 16f
                if (summaryY + 24f < PAGE_HEIGHT - MARGIN_BOTTOM) {
                    val lineText = "Total Returns: ${formatCurrency(report.totalReturns, currency)}  •  " +
                        "Pending Debit Notes: ${formatCurrency(report.pendingCredit, currency)}  •  " +
                        "Formula: Unpaid Bills − Pending Debit Notes"
                    canvas.drawText(truncateToWidth(lineText, mutedPaint, CONTENT_WIDTH), MARGIN_H, summaryY, mutedPaint)
                }
            }
        }

        drawFooter(canvas, pageNum, totalPages)
        pdf.finishPage(page)
    }

    FileOutputStream(outputFile).use { out ->
        pdf.writeTo(out)
    }
    pdf.close()
}
