package com.example.ui.printing

import com.example.data.Bill
import com.example.data.BusinessSettings
import com.example.data.KhataAccount
import com.example.data.roundMoneyAmount
import com.example.util.formatCurrency
import com.example.util.formatDateTime
import com.example.util.formatPlainDecimal
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * Supported thermal roll paper sizes with exact character columns and PDF widths (at 72 dpi).
 */
enum class ThermalPaperWidth(
    val mm: Int,
    val charsPerLine: Int,
    val pdfWidthPoints: Int,
    val qrModuleSize: Int
) {
    MM_58(mm = 58, charsPerLine = 32, pdfWidthPoints = 164, qrModuleSize = 5),
    MM_80(mm = 80, charsPerLine = 48, pdfWidthPoints = 226, qrModuleSize = 6);

    companion object {
        fun fromMm(mm: Int): ThermalPaperWidth =
            entries.firstOrNull { it.mm == mm } ?: MM_58
    }
}

enum class ReceiptLineAlign {
    LEFT,
    CENTER
}

data class ThermalReceiptLine(
    val text: String,
    val align: ReceiptLineAlign = ReceiptLineAlign.LEFT,
    val isBold: Boolean = false,
    val isDoubleSize: Boolean = false
)

/**
 * Pure JVM-testable representation of a printed thermal receipt.
 * Shared verbatim across the on-screen preview, ESC/POS byte encoder, and Android PDF roll printer.
 */
data class ThermalReceiptDocument(
    val paperWidth: ThermalPaperWidth,
    val lines: List<ThermalReceiptLine>,
    val upiUri: String?,
    val upiAmount: Double?,
    val upiId: String,
    val qrCaption: String?
)

/**
 * Converts non-ASCII currency glyphs (like `₹`, `€`, `£`) into safe ASCII equivalents
 * so standard ESC/POS thermal printers never print garbled characters.
 */
fun normalizeThermalCurrencySymbol(rawSymbol: String): String {
    val trimmed = rawSymbol.trim()
    return when {
        trimmed.isEmpty() -> ""
        trimmed == "₹" -> "Rs."
        trimmed == "€" -> "EUR "
        trimmed == "£" -> "GBP "
        trimmed == "¥" -> "JPY "
        trimmed.all { it.code in 32..126 } -> trimmed
        else -> trimmed.map { if (it.code in 32..126) it else '?' }.joinToString("")
    }
}

/**
 * Replaces characters outside printable ASCII (32..126) so raw ESC/POS printers stay crisp.
 */
fun sanitizeEscPosAscii(input: String): String =
    input
        .replace("₹", "Rs.")
        .replace("×", "x")
        .replace("•", "-")
        .replace("—", "-")
        .replace("–", "-")
        .replace("’", "'")
        .replace("“", "\"")
        .replace("”", "\"")
        .map { ch -> if (ch.code in 32..126) ch else ' ' }
        .joinToString("")

/**
 * Determines the payable amount to encode into the receipt UPI QR code.
 * For Khata/partial bills, prioritizes the unpaid Khata credit portion; otherwise uses the bill total.
 */
fun resolveUpiQrAmount(bill: Bill): Double {
    val raw = if (bill.isKhataBill && bill.creditAmount > 0.005) {
        bill.creditAmount
    } else {
        bill.total
    }
    return roundMoneyAmount(raw.coerceAtLeast(0.0))
}

/**
 * RFC-3986 percent-encoding compatible with pure JVM unit tests (avoids `android.net.Uri`).
 */
private fun encodeUriComponent(value: String): String {
    val bytes = value.toByteArray(Charsets.UTF_8)
    val sb = StringBuilder(bytes.size * 2)
    for (b in bytes) {
        val c = b.toInt() and 0xFF
        val isUnreserved = (c in 'A'.code..'Z'.code) ||
            (c in 'a'.code..'z'.code) ||
            (c in '0'.code..'9'.code) ||
            c == '-'.code || c == '_'.code || c == '.'.code || c == '~'.code
        if (isUnreserved) {
            sb.append(c.toChar())
        } else {
            sb.append('%')
            sb.append(HEX_CHARS[(c ushr 4) and 0x0F])
            sb.append(HEX_CHARS[c and 0x0F])
        }
    }
    return sb.toString()
}

private const val HEX_CHARS = "0123456789ABCDEF"

/**
 * Builds a standard UPI deep-link URI for scan-to-pay QR codes.
 * Returns null if [upiId] is blank or missing `@`.
 */
fun buildUpiPaymentUri(
    upiId: String,
    businessName: String,
    amount: Double,
    invoiceNumber: String,
    currencySymbol: String
): String? {
    val cleanUpi = upiId.trim()
    if (cleanUpi.isEmpty() || !cleanUpi.contains("@")) return null

    val cleanName = businessName.trim().ifEmpty { "Store" }.take(60)
    val safeAmount = roundMoneyAmount(amount.coerceAtLeast(0.0))
    val amtStr = BigDecimal.valueOf(safeAmount).setScale(2, RoundingMode.HALF_UP).toPlainString()
    val note = invoiceNumber.trim().ifEmpty { "Invoice" }.let { "Bill $it" }.take(50)
    val currencyCode = if (currencySymbol.contains("₹") || currencySymbol.equals("Rs", ignoreCase = true) || currencySymbol.equals("INR", ignoreCase = true)) {
        "INR"
    } else {
        "INR"
    }

    return buildString {
        append("upi://pay?pa=").append(encodeUriComponent(cleanUpi))
        append("&pn=").append(encodeUriComponent(cleanName))
        if (safeAmount > 0.0) {
            append("&am=").append(amtStr)
        }
        append("&cu=").append(currencyCode)
        append("&tn=").append(encodeUriComponent(note))
    }
}

/**
 * Word-wraps [text] cleanly into lines no longer than [maxWidth] characters.
 */
fun wrapReceiptText(text: String, maxWidth: Int): List<String> {
    val limit = maxWidth.coerceAtLeast(8)
    val trimmed = text.trim()
    if (trimmed.isEmpty()) return emptyList()
    if (trimmed.length <= limit) return listOf(trimmed)

    val result = mutableListOf<String>()
    val words = trimmed.split(Regex("\\s+"))
    var current = StringBuilder()

    for (word in words) {
        if (word.length > limit) {
            if (current.isNotEmpty()) {
                result.add(current.toString())
                current = StringBuilder()
            }
            var idx = 0
            while (idx < word.length) {
                val end = (idx + limit).coerceAtMost(word.length)
                result.add(word.substring(idx, end))
                idx = end
            }
            continue
        }
        if (current.isEmpty()) {
            current.append(word)
        } else if (current.length + 1 + word.length <= limit) {
            current.append(' ').append(word)
        } else {
            result.add(current.toString())
            current = StringBuilder(word)
        }
    }
    if (current.isNotEmpty()) {
        result.add(current.toString())
    }
    return result
}

/**
 * Formats a left/right justified pair to fit strictly inside [width] characters.
 */
fun formatTwoColumnRow(left: String, right: String, width: Int): String {
    val safeRight = right.trim()
    val safeLeft = left.trim()
    if (safeRight.length >= width) return safeRight.take(width)
    val maxLeft = (width - safeRight.length - 1).coerceAtLeast(1)
    val clippedLeft = if (safeLeft.length > maxLeft) safeLeft.take(maxLeft) else safeLeft
    val spaces = (width - clippedLeft.length - safeRight.length).coerceAtLeast(1)
    return clippedLeft + " ".repeat(spaces) + safeRight
}

/**
 * Formats a complete [ThermalReceiptDocument] for either 58mm (32-col) or 80mm (48-col) paper.
 */
fun buildThermalReceiptDocument(
    bill: Bill,
    settings: BusinessSettings,
    linkedKhataAccount: KhataAccount?,
    paperWidth: ThermalPaperWidth,
    includeUpiQr: Boolean,
    asciiCurrency: Boolean = false
): ThermalReceiptDocument {
    val cols = paperWidth.charsPerLine
    val divider = "-".repeat(cols)
    val thickDivider = "=".repeat(cols)
    val currency = if (asciiCurrency) {
        normalizeThermalCurrencySymbol(settings.currencySymbol)
    } else {
        settings.currencySymbol
    }
    val fmtMoney: (Double) -> String = { amount ->
        formatCurrency(roundMoneyAmount(amount), currency)
    }

    val lines = mutableListOf<ThermalReceiptLine>()

    // Store Header
    val storeName = settings.businessName.trim().ifEmpty { "Ledgerly Store" }
    wrapReceiptText(storeName.uppercase(), if (paperWidth == ThermalPaperWidth.MM_58) 16 else 24).forEach {
        lines.add(
            ThermalReceiptLine(
                text = it,
                align = ReceiptLineAlign.CENTER,
                isBold = true,
                isDoubleSize = true
            )
        )
    }
    if (settings.receiptAddress.isNotBlank()) {
        wrapReceiptText(settings.receiptAddress.trim(), cols).forEach {
            lines.add(ThermalReceiptLine(text = it, align = ReceiptLineAlign.CENTER))
        }
    }
    if (settings.receiptPhone.isNotBlank()) {
        lines.add(
            ThermalReceiptLine(
                text = "Ph: ${settings.receiptPhone.trim()}",
                align = ReceiptLineAlign.CENTER
            )
        )
    }
    if (settings.receiptGstin.isNotBlank()) {
        lines.add(
            ThermalReceiptLine(
                text = "GSTIN: ${settings.receiptGstin.trim()}",
                align = ReceiptLineAlign.CENTER
            )
        )
    }
    if (settings.upiId.isNotBlank()) {
        lines.add(
            ThermalReceiptLine(
                text = "UPI: ${settings.upiId.trim()}",
                align = ReceiptLineAlign.CENTER
            )
        )
    }
    if (settings.receiptHeaderNote.isNotBlank()) {
        lines.add(ThermalReceiptLine(divider))
        settings.receiptHeaderNote.trim().lines().forEach { rawLine ->
            wrapReceiptText(rawLine, cols).forEach { wrapped ->
                lines.add(
                    ThermalReceiptLine(
                        text = wrapped,
                        align = ReceiptLineAlign.CENTER,
                        isBold = true
                    )
                )
            }
        }
    }
    lines.add(ThermalReceiptLine(divider))

    // Invoice Metadata
    lines.add(
        ThermalReceiptLine(
            formatTwoColumnRow(
                "INV: ${bill.invoiceNumber.ifBlank { "-" }}",
                bill.billStatus.label.uppercase(),
                cols
            ),
            isBold = true
        )
    )
    lines.add(ThermalReceiptLine("Date: ${formatDateTime(bill.createdAt)}"))
    lines.add(ThermalReceiptLine("Cust: ${bill.customerName.ifBlank { "Walk-in" }}"))
    if (bill.customerPhone.isNotBlank()) {
        lines.add(ThermalReceiptLine("Phone: ${bill.customerPhone.trim()}"))
    }
    lines.add(ThermalReceiptLine(divider))

    // Column Header
    lines.add(
        ThermalReceiptLine(
            formatTwoColumnRow("ITEM / QTY", "AMT", cols),
            isBold = true
        )
    )
    lines.add(ThermalReceiptLine(divider))

    // Line Items
    bill.items.forEach { item ->
        val nameLines = wrapReceiptText(item.name.ifBlank { "Item" }, cols)
        nameLines.forEach { wrapped ->
            lines.add(ThermalReceiptLine(wrapped))
        }
        val qtyDetail = "  ${item.quantity} x ${fmtMoney(item.unitPrice)}"
        lines.add(ThermalReceiptLine(formatTwoColumnRow(qtyDetail, fmtMoney(item.lineTotal), cols)))
    }
    lines.add(ThermalReceiptLine(divider))

    // Financial Breakdown
    lines.add(ThermalReceiptLine(formatTwoColumnRow("Subtotal", fmtMoney(bill.subtotal), cols)))
    if (bill.discountAmount > 0.005) {
        val discLabel = "Discount (${formatPlainDecimal(bill.discountPercent)}%)"
        lines.add(ThermalReceiptLine(formatTwoColumnRow(discLabel, "-${fmtMoney(bill.discountAmount)}", cols)))
    }
    val taxLabel = "Tax (${formatPlainDecimal(bill.taxPercent)}%)"
    lines.add(ThermalReceiptLine(formatTwoColumnRow(taxLabel, fmtMoney(bill.taxAmount), cols)))
    lines.add(ThermalReceiptLine(thickDivider))
    lines.add(
        ThermalReceiptLine(
            text = formatTwoColumnRow("TOTAL", fmtMoney(bill.total), cols),
            isBold = true
        )
    )
    lines.add(ThermalReceiptLine(thickDivider))

    // Khata Balance Block (whenever bill is linked to Khata or has Khata credit)
    if (bill.isKhataBill || linkedKhataAccount != null) {
        lines.add(
            ThermalReceiptLine(
                text = "KHATA SUMMARY",
                align = ReceiptLineAlign.CENTER,
                isBold = true
            )
        )
        if (bill.isKhataBill) {
            lines.add(ThermalReceiptLine(formatTwoColumnRow("Paid now", fmtMoney(bill.amountPaid), cols)))
            lines.add(ThermalReceiptLine(formatTwoColumnRow("Added to Khata", fmtMoney(bill.creditAmount), cols)))
        }
        linkedKhataAccount?.let { acct ->
            lines.add(
                ThermalReceiptLine(
                    text = formatTwoColumnRow("Total Khata Due", fmtMoney(acct.currentBalance), cols),
                    isBold = true
                )
            )
        }
        lines.add(ThermalReceiptLine(divider))
    }

    // Notes
    if (bill.notes.isNotBlank()) {
        wrapReceiptText("Note: ${bill.notes.trim()}", cols).forEach {
            lines.add(ThermalReceiptLine(it))
        }
        lines.add(ThermalReceiptLine(divider))
    }

    // UPI QR Section
    val upiAmount = resolveUpiQrAmount(bill)
    val upiUri = if (includeUpiQr && settings.upiId.isNotBlank()) {
        buildUpiPaymentUri(
            upiId = settings.upiId,
            businessName = storeName,
            amount = upiAmount,
            invoiceNumber = bill.invoiceNumber,
            currencySymbol = settings.currencySymbol
        )
    } else {
        null
    }
    val qrCaption = if (upiUri != null) {
        if (upiAmount > 0.0) "Scan UPI to pay ${fmtMoney(upiAmount)}" else "Scan to pay via UPI"
    } else {
        null
    }

    // Footer
    val footerText = settings.receiptFooterNote.trim()
    if (footerText.isNotEmpty()) {
        footerText.lines().forEach { rawLine ->
            wrapReceiptText(rawLine, cols).forEach { wrapped ->
                lines.add(
                    ThermalReceiptLine(
                        text = wrapped,
                        align = ReceiptLineAlign.CENTER,
                        isBold = true
                    )
                )
            }
        }
    } else {
        lines.add(
            ThermalReceiptLine(
                text = "Thank you for shopping!",
                align = ReceiptLineAlign.CENTER,
                isBold = true
            )
        )
    }
    lines.add(
        ThermalReceiptLine(
            text = "Powered by Ledgerly",
            align = ReceiptLineAlign.CENTER
        )
    )

    return ThermalReceiptDocument(
        paperWidth = paperWidth,
        lines = lines,
        upiUri = upiUri,
        upiAmount = if (upiUri != null && upiAmount > 0.0) upiAmount else null,
        upiId = settings.upiId.trim(),
        qrCaption = qrCaption
    )
}

/**
 * Deterministic sample bill and Khata balance used for live receipt preview and full test prints
 * inside the Thermal Printer Setup screen.
 */
fun buildSampleReceiptPreview(
    settings: BusinessSettings,
    paperWidth: ThermalPaperWidth,
    includeUpiQr: Boolean,
    asciiCurrency: Boolean = false
): ThermalReceiptDocument {
    val taxRate = settings.defaultTaxRate.coerceIn(0.0, 100.0)
    val sampleItems = listOf(
        com.example.data.BillLineItem(
            itemId = "sample_1",
            name = "Whole Leaf Tea 250g",
            quantity = 2L,
            unitPrice = 120.0
        ),
        com.example.data.BillLineItem(
            itemId = "sample_2",
            name = "Refined Sugar 1kg",
            quantity = 1L,
            unitPrice = 45.0
        )
    )
    val subtotal = 285.0
    val taxAmount = roundMoneyAmount(subtotal * taxRate / 100.0)
    val total = roundMoneyAmount(subtotal + taxAmount)
    val sampleBill = Bill(
        id = "sample_bill",
        invoiceNumber = "${settings.invoicePrefix.ifBlank { "INV" }}-${settings.nextInvoiceSeq}",
        customerName = "Ramesh Sharma",
        customerPhone = "9876543210",
        status = com.example.data.BillStatus.PENDING.name,
        items = sampleItems,
        subtotal = subtotal,
        discountPercent = 0.0,
        discountAmount = 0.0,
        taxPercent = taxRate,
        taxAmount = taxAmount,
        total = total,
        notes = "Sample preview receipt",
        amountPaid = 100.0,
        creditAmount = roundMoneyAmount((total - 100.0).coerceAtLeast(0.0)),
        khataCustomerId = "sample_khata",
        createdAt = com.google.firebase.Timestamp.now()
    )
    val sampleKhata = KhataAccount(
        id = "sample_khata",
        customerName = "Ramesh Sharma",
        currentBalance = roundMoneyAmount(total - 100.0 + 450.0)
    )
    return buildThermalReceiptDocument(
        bill = sampleBill,
        settings = settings,
        linkedKhataAccount = sampleKhata,
        paperWidth = paperWidth,
        includeUpiQr = includeUpiQr,
        asciiCurrency = asciiCurrency
    )
}
