package com.example

import com.example.data.Bill
import com.example.data.BillLineItem
import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.KhataAccount
import com.example.ui.printing.DiscoveredBluetoothDevice
import com.example.ui.printing.EscPosEncoder
import com.example.ui.printing.ThermalPaperWidth
import com.example.ui.printing.buildSampleReceiptPreview
import com.example.ui.printing.buildThermalReceiptDocument
import com.example.ui.printing.buildUpiPaymentUri
import com.example.ui.printing.formatTwoColumnRow
import com.example.ui.printing.isLikelyThermalPrinterName
import com.example.ui.printing.normalizeThermalCurrencySymbol
import com.example.ui.printing.resolveUpiQrAmount
import com.example.ui.printing.sanitizeEscPosAscii
import com.example.ui.printing.sortDiscoveredBluetoothDevices
import com.example.ui.printing.wrapReceiptText
import com.google.firebase.Timestamp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ThermalReceiptTest {

    private fun sampleBill(
        isKhata: Boolean = false,
        amountPaid: Double = 0.0,
        creditAmount: Double = 0.0
    ) = Bill(
        id = "b1",
        invoiceNumber = "INV-1042",
        customerName = "Ramesh Sharma",
        customerPhone = "9876543210",
        status = if (isKhata) BillStatus.PENDING.name else BillStatus.PAID.name,
        items = listOf(
            BillLineItem(
                itemId = "i1",
                name = "Organic Darjeeling Premium Whole Leaf Tea 500g",
                quantity = 2L,
                unitPrice = 240.0
            ),
            BillLineItem(itemId = "i2", name = "Sugar 1kg", quantity = 1L, unitPrice = 45.5)
        ),
        subtotal = 525.5,
        discountPercent = 5.0,
        discountAmount = 26.28,
        taxPercent = 5.0,
        taxAmount = 24.96,
        total = 524.18,
        notes = "Thank you for visiting!",
        amountPaid = amountPaid,
        creditAmount = creditAmount,
        khataCustomerId = if (isKhata) "khata_1" else "",
        createdAt = Timestamp(1_700_000_000L, 0)
    )

    private fun sampleSettings(upiId: String = "ledgerly@upi") = BusinessSettings(
        businessName = "Ledgerly Mart",
        currencySymbol = "₹",
        upiId = upiId
    )

    @Test
    fun currencyNormalization_andSanitization_preserveEscPosAscii() {
        assertEquals("Rs.", normalizeThermalCurrencySymbol("₹"))
        assertEquals("EUR ", normalizeThermalCurrencySymbol("€"))
        assertEquals("GBP ", normalizeThermalCurrencySymbol("£"))
        assertEquals("$", normalizeThermalCurrencySymbol("$"))

        val cleaned = sanitizeEscPosAscii("Total: ₹524.18 • 2× tea — “fresh”")
        assertTrue(cleaned.all { it.code in 32..126 })
        assertTrue(cleaned.contains("Rs.524.18"))
        assertTrue(cleaned.contains("2x tea"))
    }

    @Test
    fun wrapReceiptText_andTwoColumnRow_respect58mmAnd80mmBounds() {
        val longName = "Organic Darjeeling Premium Whole Leaf Tea 500g"
        val wrapped32 = wrapReceiptText(longName, 32)
        assertTrue(wrapped32.size >= 2)
        assertTrue(wrapped32.all { it.length <= 32 })

        val row32 = formatTwoColumnRow("Subtotal", "Rs.525.50", 32)
        assertEquals(32, row32.length)
        assertTrue(row32.startsWith("Subtotal"))
        assertTrue(row32.endsWith("Rs.525.50"))

        val row48 = formatTwoColumnRow("TOTAL", "Rs.12,450.00", 48)
        assertEquals(48, row48.length)
        assertTrue(row48.startsWith("TOTAL"))
        assertTrue(row48.endsWith("Rs.12,450.00"))
    }

    @Test
    fun buildThermalReceiptDocument_58mmAnd80mm_includeInvoiceKhataAndUpiQr() {
        val bill = sampleBill(isKhata = true, amountPaid = 200.0, creditAmount = 324.18)
        val khata = KhataAccount(id = "khata_1", customerName = "Ramesh Sharma", currentBalance = 1324.18)

        val doc58 = buildThermalReceiptDocument(
            bill = bill,
            settings = sampleSettings(),
            linkedKhataAccount = khata,
            paperWidth = ThermalPaperWidth.MM_58,
            includeUpiQr = true,
            asciiCurrency = true
        )
        val text58 = doc58.lines.joinToString("\n") { it.text }
        assertTrue(text58.contains("LEDGERLY MART"))
        assertTrue(text58.contains("INV-1042"))
        assertTrue(text58.contains("KHATA SUMMARY"))
        assertTrue(text58.contains("Paid now"))
        assertTrue(text58.contains("Added to Khata"))
        assertTrue(text58.contains("Total Khata Due"))
        assertTrue(text58.contains("Rs.1,324.18") || text58.contains("Rs.1324.18"))
        val upiUri58 = checkNotNull(doc58.upiUri)
        assertTrue(upiUri58.contains("pa=ledgerly%40upi"))
        assertTrue(upiUri58.contains("am=324.18"))
        assertEquals(324.18, doc58.upiAmount ?: 0.0, 0.001)
        assertTrue(doc58.lines.filter { !it.isDoubleSize }.all { it.text.length <= 32 })

        val doc80 = buildThermalReceiptDocument(
            bill = bill,
            settings = sampleSettings(),
            linkedKhataAccount = khata,
            paperWidth = ThermalPaperWidth.MM_80,
            includeUpiQr = false,
            asciiCurrency = true
        )
        assertNull(doc80.upiUri)
        assertTrue(doc80.lines.filter { !it.isDoubleSize }.all { it.text.length <= 48 })
    }

    @Test
    fun upiUriBuilder_validatesAddress_andResolvesAmount() {
        assertNull(buildUpiPaymentUri("", "Store", 100.0, "INV-1", "₹"))
        assertNull(buildUpiPaymentUri("invalid-no-at", "Store", 100.0, "INV-1", "₹"))

        val uri = buildUpiPaymentUri("shop@okaxis", "Ledgerly Mart", 524.18, "INV-1042", "₹")
        assertNotNull(uri)
        assertTrue(uri!!.startsWith("upi://pay?pa=shop%40okaxis"))
        assertTrue(uri.contains("&pn=Ledgerly%20Mart"))
        assertTrue(uri.contains("&am=524.18"))
        assertTrue(uri.contains("&cu=INR"))
        assertTrue(uri.contains("&tn=Bill%20INV-1042"))

        assertEquals(524.18, resolveUpiQrAmount(sampleBill(isKhata = false)), 0.001)
        assertEquals(324.18, resolveUpiQrAmount(sampleBill(isKhata = true, amountPaid = 200.0, creditAmount = 324.18)), 0.001)
    }

    @Test
    fun escPosEncoder_emitsInitQrCommandsFeedAndOptionalCut() {
        val doc = buildThermalReceiptDocument(
            bill = sampleBill(isKhata = true, amountPaid = 200.0, creditAmount = 324.18),
            settings = sampleSettings(),
            linkedKhataAccount = KhataAccount(id = "khata_1", currentBalance = 850.0),
            paperWidth = ThermalPaperWidth.MM_80,
            includeUpiQr = true,
            asciiCurrency = true
        )
        val withCut = EscPosEncoder.encode(doc, autoCut = true)
        val withoutCut = EscPosEncoder.encode(doc, autoCut = false)

        // Starts with ESC @ (0x1B, 0x40)
        assertEquals(0x1B.toByte(), withCut[0])
        assertEquals(0x40.toByte(), withCut[1])

        // Ends with partial cut command GS V 66 0 when autoCut = true
        assertEquals(0x1D.toByte(), withCut[withCut.size - 4])
        assertEquals(0x56.toByte(), withCut[withCut.size - 3])
        assertEquals(0x42.toByte(), withCut[withCut.size - 2])
        assertEquals(0x00.toByte(), withCut[withCut.size - 1])

        // No cut command when autoCut = false
        assertFalse(withoutCut.size == withCut.size)
        assertEquals(withCut.size - 4, withoutCut.size)

        // Contains GS ( k QR command header (0x1D, 0x28, 0x6B)
        assertTrue(containsSubsequence(withCut, byteArrayOf(0x1D, 0x28, 0x6B)))

        // Test slip encodes cleanly
        val testSlip = EscPosEncoder.encodeTestSlip("Ledgerly Mart", ThermalPaperWidth.MM_58, autoCut = false)
        assertEquals(0x1B.toByte(), testSlip[0])
        assertEquals(0x40.toByte(), testSlip[1])
        assertTrue(String(testSlip, Charsets.ISO_8859_1).contains("TEST PRINT"))
    }

    @Test
    fun customHeaderFooterAndBusinessInfo_wrapWithin58mmAnd80mmBounds() {
        val customSettings = sampleSettings().copy(
            receiptPhone = "+91 98765 43210",
            receiptAddress = "14 MG Road, Indiranagar, Bengaluru 560038",
            receiptGstin = "29ABCDE1234F1Z5",
            receiptHeaderNote = "Original Tax Invoice\nThank you for visiting our flagship store",
            receiptFooterNote = "Goods once sold will not be returned or exchanged after 7 days."
        )

        val preview58 = buildSampleReceiptPreview(
            settings = customSettings,
            paperWidth = ThermalPaperWidth.MM_58,
            includeUpiQr = true,
            asciiCurrency = true
        )
        val text58 = preview58.lines.joinToString("\n") { it.text }
        assertTrue(text58.contains("Ph: +91 98765 43210"))
        assertTrue(text58.contains("GSTIN: 29ABCDE1234F1Z5"))
        assertTrue(text58.contains("Original Tax Invoice"))
        assertTrue(text58.contains("Goods once sold will not be"))
        assertTrue(text58.contains("KHATA SUMMARY"))
        assertNotNull(preview58.upiUri)
        assertTrue(preview58.lines.filter { !it.isDoubleSize }.all { it.text.length <= 32 })

        val preview80 = buildSampleReceiptPreview(
            settings = customSettings,
            paperWidth = ThermalPaperWidth.MM_80,
            includeUpiQr = false,
            asciiCurrency = true
        )
        assertNull(preview80.upiUri)
        assertTrue(preview80.lines.filter { !it.isDoubleSize }.all { it.text.length <= 48 })
    }

    @Test
    fun bluetoothDiscoveryHelpers_prioritizeThermalPrintersFirst() {
        assertTrue(isLikelyThermalPrinterName("POS-58 Thermal"))
        assertTrue(isLikelyThermalPrinterName("XP-80C"))
        assertTrue(isLikelyThermalPrinterName("RPP02N"))
        assertFalse(isLikelyThermalPrinterName("Galaxy Buds2"))
        assertFalse(isLikelyThermalPrinterName(""))

        val unsorted = listOf(
            DiscoveredBluetoothDevice(name = "Alpha Headset", address = "00:00:00:00:00:01", rssi = -40),
            DiscoveredBluetoothDevice(name = "RPP02N", address = "00:00:00:00:00:02", rssi = -75),
            DiscoveredBluetoothDevice(name = "XPrinter POS-58", address = "00:00:00:00:00:03", rssi = -52),
            DiscoveredBluetoothDevice(name = "Office Speaker", address = "00:00:00:00:00:04", rssi = -50)
        )
        val sorted = sortDiscoveredBluetoothDevices(unsorted)
        assertEquals("XPrinter POS-58", sorted[0].name)
        assertEquals("RPP02N", sorted[1].name)
        assertEquals("Alpha Headset", sorted[2].name)
        assertEquals("Office Speaker", sorted[3].name)
    }

    private fun containsSubsequence(haystack: ByteArray, needle: ByteArray): Boolean {
        if (needle.isEmpty() || haystack.size < needle.size) return false
        for (i in 0..haystack.size - needle.size) {
            var matched = true
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) {
                    matched = false
                    break
                }
            }
            if (matched) return true
        }
        return false
    }
}
