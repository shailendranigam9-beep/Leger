package com.example.ui.printing

import java.io.ByteArrayOutputStream

/**
 * Raw ESC/POS command encoder compatible with standard 58mm and 80mm Bluetooth thermal printers
 * (Xprinter, Rugtek, Sunmi, Epson, generic SPP ESC/POS printers).
 */
object EscPosEncoder {

    private val CMD_INIT = byteArrayOf(0x1B, 0x40)                 // ESC @
    private val CMD_ALIGN_LEFT = byteArrayOf(0x1B, 0x61, 0x00)     // ESC a 0
    private val CMD_ALIGN_CENTER = byteArrayOf(0x1B, 0x61, 0x01)   // ESC a 1
    private val CMD_BOLD_ON = byteArrayOf(0x1B, 0x45, 0x01)        // ESC E 1
    private val CMD_BOLD_OFF = byteArrayOf(0x1B, 0x45, 0x00)       // ESC E 0
    private val CMD_SIZE_NORMAL = byteArrayOf(0x1D, 0x21, 0x00)    // GS ! 0
    private val CMD_SIZE_DOUBLE = byteArrayOf(0x1D, 0x21, 0x11)    // GS ! 17 (2x W & H)
    private val CMD_FEED_4 = byteArrayOf(0x1B, 0x64, 0x04)         // ESC d 4
    private val CMD_PARTIAL_CUT = byteArrayOf(0x1D, 0x56, 0x42, 0x00) // GS V 66 0

    /**
     * Encodes a [ThermalReceiptDocument] into a complete ESC/POS byte buffer.
     * Note: caller should pass a document built with `asciiCurrency = true` for broad printer support.
     */
    fun encode(document: ThermalReceiptDocument, autoCut: Boolean): ByteArray {
        val out = ByteArrayOutputStream(1024)
        out.write(CMD_INIT)

        document.lines.forEach { line ->
            out.write(if (line.align == ReceiptLineAlign.CENTER) CMD_ALIGN_CENTER else CMD_ALIGN_LEFT)
            out.write(if (line.isBold) CMD_BOLD_ON else CMD_BOLD_OFF)
            out.write(if (line.isDoubleSize) CMD_SIZE_DOUBLE else CMD_SIZE_NORMAL)

            val safeText = sanitizeEscPosAscii(line.text)
            out.write(safeText.toByteArray(Charsets.US_ASCII))
            out.write('\n'.code)
        }

        // Reset text formatting before optional QR block
        out.write(CMD_SIZE_NORMAL)
        out.write(CMD_BOLD_OFF)

        val upiUri = document.upiUri
        if (!upiUri.isNullOrBlank()) {
            out.write('\n'.code)
            out.write(CMD_ALIGN_CENTER)
            document.qrCaption?.let { caption ->
                out.write(CMD_BOLD_ON)
                out.write(sanitizeEscPosAscii(caption).toByteArray(Charsets.US_ASCII))
                out.write('\n'.code)
                out.write(CMD_BOLD_OFF)
            }
            out.write(encodeQrCode(upiUri, moduleSize = document.paperWidth.qrModuleSize))
            out.write('\n'.code)
            if (document.upiId.isNotBlank()) {
                out.write(sanitizeEscPosAscii(document.upiId).toByteArray(Charsets.US_ASCII))
                out.write('\n'.code)
            }
            out.write('\n'.code)
        }

        out.write(CMD_ALIGN_LEFT)
        out.write(CMD_FEED_4)
        if (autoCut) {
            out.write(CMD_PARTIAL_CUT)
        }
        return out.toByteArray()
    }

    /**
     * Generates a compact alignment test slip for verifying Bluetooth printer connection and paper width.
     */
    fun encodeTestSlip(
        businessName: String,
        paperWidth: ThermalPaperWidth,
        autoCut: Boolean
    ): ByteArray {
        val cols = paperWidth.charsPerLine
        val rule = "-".repeat(cols)
        val lines = listOf(
            ThermalReceiptLine(
                text = businessName.trim().ifEmpty { "LEDGERLY" }.take(if (paperWidth == ThermalPaperWidth.MM_58) 16 else 24),
                align = ReceiptLineAlign.CENTER,
                isBold = true,
                isDoubleSize = true
            ),
            ThermalReceiptLine("TEST PRINT", align = ReceiptLineAlign.CENTER, isBold = true),
            ThermalReceiptLine(rule),
            ThermalReceiptLine(formatTwoColumnRow("Paper Width", "${paperWidth.mm} mm", cols)),
            ThermalReceiptLine(formatTwoColumnRow("Columns", "$cols chars", cols)),
            ThermalReceiptLine(formatTwoColumnRow("Status", "CONNECTED", cols)),
            ThermalReceiptLine(rule),
            ThermalReceiptLine("1234567890".repeat(cols / 10 + 1).take(cols)),
            ThermalReceiptLine(rule),
            ThermalReceiptLine("Thermal printer ready!", align = ReceiptLineAlign.CENTER, isBold = true)
        )
        return encode(
            document = ThermalReceiptDocument(
                paperWidth = paperWidth,
                lines = lines,
                upiUri = null,
                upiAmount = null,
                upiId = "",
                qrCaption = null
            ),
            autoCut = autoCut
        )
    }

    /**
     * Native ESC/POS QR code command sequence (`GS ( k`).
     * Works natively across Epson, Xprinter, Rugtek, Sunmi, and standard ESC/POS printers.
     */
    fun encodeQrCode(data: String, moduleSize: Int = 5): ByteArray {
        val payload = data.toByteArray(Charsets.UTF_8)
        val out = ByteArrayOutputStream(payload.size + 64)
        val clampedSize = moduleSize.coerceIn(3, 8)

        // 1. Select QR model 2: GS ( k 4 0 49 65 50 0
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x04, 0x00, 0x31, 0x41, 0x32, 0x00))

        // 2. Set module size: GS ( k 3 0 49 67 n
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x43, clampedSize.toByte()))

        // 3. Set error correction level M (49): GS ( k 3 0 49 69 49
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x45, 0x31))

        // 4. Store QR data: GS ( k pL pH 49 80 48 [data]
        val storeLen = payload.size + 3
        val pL = (storeLen and 0xFF).toByte()
        val pH = ((storeLen ushr 8) and 0xFF).toByte()
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, pL, pH, 0x31, 0x50, 0x30))
        out.write(payload)

        // 5. Print QR symbol: GS ( k 3 0 49 81 48
        out.write(byteArrayOf(0x1D, 0x28, 0x6B, 0x03, 0x00, 0x31, 0x51, 0x30))

        return out.toByteArray()
    }
}
