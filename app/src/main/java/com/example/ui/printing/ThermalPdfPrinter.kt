package com.example.ui.printing

import android.content.Context
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.PrintManager
import java.io.FileOutputStream
import kotlin.math.ceil

/**
 * Renders a continuous thermal roll PDF matching the exact 58mm (164pt) or 80mm (226pt) width
 * and hands it to Android's native [PrintManager] for Wi-Fi/USB/Mopria printing or PDF saving.
 */
object ThermalPdfPrinter {

    fun printReceipt(
        context: Context,
        document: ThermalReceiptDocument,
        jobName: String
    ): Result<Unit> = runCatching {
        val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager
            ?: error("Android Print Service is unavailable on this device.")

        val mediaWidthMils = if (document.paperWidth == ThermalPaperWidth.MM_58) 2283 else 3150 // 58mm / 80mm
        val estimatedHeightPts = measureDocumentHeightPts(document)
        val mediaHeightMils = ((estimatedHeightPts / 72f) * 1000f).toInt().coerceAtLeast(3500)

        val mediaSize = PrintAttributes.MediaSize(
            "THERMAL_${document.paperWidth.mm}MM",
            "Thermal ${document.paperWidth.mm}mm",
            mediaWidthMils,
            mediaHeightMils
        )
        val attrs = PrintAttributes.Builder()
            .setMediaSize(mediaSize)
            .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
            .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
            .build()

        printManager.print(jobName, ThermalRollPrintAdapter(document, jobName), attrs)
    }

    private fun measureDocumentHeightPts(document: ThermalReceiptDocument): Int {
        val is58 = document.paperWidth == ThermalPaperWidth.MM_58
        val normalLineH = if (is58) 9.8f else 10.6f
        val doubleLineH = if (is58) 14.5f else 16.0f
        var height = 22f // top + bottom padding

        document.lines.forEach { line ->
            height += if (line.isDoubleSize) doubleLineH else normalLineH
        }
        if (!document.upiUri.isNullOrBlank()) {
            height += 10f
            if (!document.qrCaption.isNullOrBlank()) height += normalLineH + 2f
            height += if (is58) 88f else 108f // QR size
            if (document.upiId.isNotBlank()) height += normalLineH + 4f
        }
        height += 24f
        return ceil(height).toInt().coerceAtLeast(180)
    }

    private class ThermalRollPrintAdapter(
        private val document: ThermalReceiptDocument,
        private val jobName: String
    ) : PrintDocumentAdapter() {

        override fun onLayout(
            oldAttributes: PrintAttributes?,
            newAttributes: PrintAttributes?,
            cancellationSignal: CancellationSignal?,
            callback: LayoutResultCallback,
            extras: Bundle?
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onLayoutCancelled()
                return
            }
            val info = PrintDocumentInfo.Builder("$jobName.pdf")
                .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
                .setPageCount(1)
                .build()
            callback.onLayoutFinished(info, true)
        }

        override fun onWrite(
            pages: Array<out PageRange>?,
            destination: ParcelFileDescriptor,
            cancellationSignal: CancellationSignal?,
            callback: WriteResultCallback
        ) {
            if (cancellationSignal?.isCanceled == true) {
                callback.onWriteCancelled()
                return
            }

            val is58 = document.paperWidth == ThermalPaperWidth.MM_58
            val pageWidth = document.paperWidth.pdfWidthPoints
            val pageHeight = measureDocumentHeightPts(document)
            val horizontalPad = if (is58) 8f else 11f
            val normalSize = if (is58) 7.1f else 7.6f
            val doubleSize = if (is58) 11.2f else 12.6f
            val normalLineH = if (is58) 9.8f else 10.6f
            val doubleLineH = if (is58) 14.5f else 16.0f

            val pdf = PdfDocument()
            try {
                val pageInfo = PdfDocument.PageInfo.Builder(pageWidth, pageHeight, 1).create()
                val page = pdf.startPage(pageInfo)
                val canvas = page.canvas
                canvas.drawColor(Color.WHITE)

                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = Color.BLACK
                    typeface = Typeface.MONOSPACE
                }

                var y = 14f
                document.lines.forEach { line ->
                    paint.textSize = if (line.isDoubleSize) doubleSize else normalSize
                    paint.isFakeBoldText = line.isBold
                    paint.textAlign = if (line.align == ReceiptLineAlign.CENTER) Paint.Align.CENTER else Paint.Align.LEFT
                    val x = if (line.align == ReceiptLineAlign.CENTER) pageWidth / 2f else horizontalPad
                    canvas.drawText(line.text, x, y, paint)
                    y += if (line.isDoubleSize) doubleLineH else normalLineH
                }

                val upiUri = document.upiUri
                if (!upiUri.isNullOrBlank()) {
                    y += 8f
                    paint.textAlign = Paint.Align.CENTER
                    paint.textSize = normalSize
                    if (!document.qrCaption.isNullOrBlank()) {
                        paint.isFakeBoldText = true
                        canvas.drawText(document.qrCaption, pageWidth / 2f, y, paint)
                        y += normalLineH
                    }
                    val qrSide = if (is58) 82f else 100f
                    val qrBitmap = QrCodeBitmapGenerator.generate(upiUri, sizePx = 360)
                    if (qrBitmap != null) {
                        val left = (pageWidth - qrSide) / 2f
                        canvas.drawBitmap(qrBitmap, null, RectF(left, y, left + qrSide, y + qrSide), null)
                        qrBitmap.recycle()
                        y += qrSide + 6f
                    }
                    if (document.upiId.isNotBlank()) {
                        paint.isFakeBoldText = false
                        paint.textSize = normalSize - 0.5f
                        canvas.drawText(document.upiId, pageWidth / 2f, y, paint)
                    }
                }

                pdf.finishPage(page)
                FileOutputStream(destination.fileDescriptor).use { out ->
                    pdf.writeTo(out)
                }
                callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
            } catch (e: Exception) {
                callback.onWriteFailed(e.message ?: "Failed to render thermal receipt PDF.")
            } finally {
                pdf.close()
            }
        }
    }
}
