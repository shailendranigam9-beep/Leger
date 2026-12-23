package com.example

import com.example.data.BillStatus
import com.example.data.BusinessSettings
import com.example.data.InventoryItem
import com.example.data.PaymentMode
import com.example.ui.AppDestination
import com.example.voice.LocalVoiceParser
import com.example.voice.VoiceAction
import com.example.voice.VoiceConfirmationFormatter
import com.example.voice.VoiceLocaleOption
import com.example.voice.VoiceParsedLineItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceLogicTest {

    @Test
    fun confirmAndCancelPhrasesWorkInHindiHinglishEnglish() {
        assertTrue(LocalVoiceParser.isConfirmPhrase("Haan save kar do"))
        assertTrue(LocalVoiceParser.isConfirmPhrase("Yes, confirm"))
        assertTrue(LocalVoiceParser.isConfirmPhrase("हाँ सेव करो"))
        assertTrue(LocalVoiceParser.isConfirmPhrase("Theek hai"))
        assertFalse(LocalVoiceParser.isConfirmPhrase("nahi cancel karo"))
        assertFalse(LocalVoiceParser.isConfirmPhrase("Ramesh ka bill banao"))

        assertTrue(LocalVoiceParser.isCancelPhrase("Nahi"))
        assertTrue(LocalVoiceParser.isCancelPhrase("No cancel"))
        assertTrue(LocalVoiceParser.isCancelPhrase("मत करो"))
        assertTrue(LocalVoiceParser.isCancelPhrase("Rehne do"))
        assertFalse(LocalVoiceParser.isCancelPhrase("Haan bilkul"))
    }

    @Test
    fun stopHandsFreeDetectsStopPhrases() {
        assertTrue(LocalVoiceParser.isStopHandsFreePhrase("Stop listening"))
        assertTrue(LocalVoiceParser.isStopHandsFreePhrase("Mic band karo"))
        assertTrue(LocalVoiceParser.isStopHandsFreePhrase("माइक बंद"))
        assertFalse(LocalVoiceParser.isStopHandsFreePhrase("Billing kholo"))
    }

    @Test
    fun parseSelectionIndexHandlesDigitsAndHindiOrdinals() {
        assertEquals(1, LocalVoiceParser.parseSelectionIndex("1", 3))
        assertEquals(1, LocalVoiceParser.parseSelectionIndex("pehla", 3))
        assertEquals(2, LocalVoiceParser.parseSelectionIndex("dusra", 3))
        assertEquals(3, LocalVoiceParser.parseSelectionIndex("third", 3))
        assertNull(LocalVoiceParser.parseSelectionIndex("4", 3))
        assertNull(LocalVoiceParser.parseSelectionIndex("Ramesh Traders", 3))
    }

    @Test
    fun parseFastActionRoutesNavigationAndNeverSwallowsMutations() {
        assertEquals(VoiceAction.NavigateTo(AppDestination.BILLING), LocalVoiceParser.parseFastAction("Billing kholo"))
        assertEquals(VoiceAction.OpenHeldBillsTab, LocalVoiceParser.parseFastAction("Held bills dikhao"))
        assertEquals(VoiceAction.OpenKhataTab, LocalVoiceParser.parseFastAction("Khata kholo"))
        assertEquals(VoiceAction.OpenDayBook, LocalVoiceParser.parseFastAction("Day book kholo"))
        assertEquals(VoiceAction.OpenPrinterSetup, LocalVoiceParser.parseFastAction("Printer setup kholo"))
        assertEquals(VoiceAction.OpenPurchaseReturnsTab, LocalVoiceParser.parseFastAction("Debit note dikhao"))
        assertEquals(VoiceAction.QueryLowStock, LocalVoiceParser.parseFastAction("Low stock dikhao"))
        assertEquals(VoiceAction.GoBack, LocalVoiceParser.parseFastAction("Peeche"))

        // Mutating orders with items/quantities MUST return null so Gemini NLU parses them
        assertNull(LocalVoiceParser.parseFastAction("Ramesh ke liye 2 kg chawal ka paid UPI bill banao"))
        assertNull(LocalVoiceParser.parseFastAction("Suresh ne 500 rupaye cash diye"))
        assertNull(LocalVoiceParser.parseFastAction("Maggi delete kar do"))
    }

    @Test
    fun fuzzyMatchPrefersExactThenContainsThenTokenOverlap() {
        data class Cust(val id: String, val name: String)
        val customers = listOf(
            Cust("1", "Sharma Traders"),
            Cust("2", "Sharma Kirana"),
            Cust("3", "Ramesh Verma")
        )
        assertEquals(listOf(Cust("3", "Ramesh Verma")), LocalVoiceParser.matchEntities("Ramesh ji", customers, { it.name }))
        assertEquals(2, LocalVoiceParser.matchEntities("Sharma", customers, { it.name }).size)
        assertEquals(listOf(Cust("1", "Sharma Traders")), LocalVoiceParser.matchEntities("sharma traders", customers, { it.name }))
    }

    @Test
    fun confirmationFormatterBuildsSafePromptsAndFlagsDeletes() {
        val settings = BusinessSettings(businessName = "Gupta Store", currencySymbol = "₹", defaultTaxRate = 0.0)
        val inv = listOf(InventoryItem(id = "i1", name = "Chawal", unitPrice = 60.0, quantity = 20L, unit = "kg"))

        val createBill = VoiceAction.CreateBill(
            customerName = "Ramesh",
            items = listOf(VoiceParsedLineItem(itemId = "i1", name = "Chawal", quantity = 2L, unitPrice = 60.0, isExplicitPrice = true)),
            status = BillStatus.PAID,
            paymentMode = PaymentMode.UPI
        )
        val billConfirm = VoiceConfirmationFormatter.build(createBill, settings, inv, VoiceLocaleOption.HINGLISH)!!
        assertFalse(billConfirm.isDestructive)
        assertTrue(billConfirm.summaryLines.any { it.contains("120") })
        assertTrue(billConfirm.spokenPrompt.contains("Haan ya Nahi"))

        val deleteAction = VoiceAction.DeleteBill(billRef = "INV-1001", resolvedBillId = "b1", resolvedLabel = "INV-1001 (Ramesh)", resolvedAmount = 500.0)
        val deleteConfirm = VoiceConfirmationFormatter.build(deleteAction, settings, inv, VoiceLocaleOption.ENGLISH)!!
        assertTrue(deleteConfirm.isDestructive)
        assertEquals("Delete", deleteConfirm.confirmLabel)
        assertTrue(deleteConfirm.spokenPrompt.contains("Yes or No"))
    }
}
