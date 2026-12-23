package com.example

import com.example.ui.screens.KhataTxMode
import com.example.ui.screens.computeProjectedKhataBalance
import com.example.ui.screens.parseKhataVoiceTranscript
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataVoiceParserTest {

    @Test
    fun parsesDigitsDecimalsCommasAndPaymentMethods() {
        val p1 = parseKhataVoiceTranscript("500 cash received", KhataTxMode.PAYMENT, 1200.0)
        assertEquals(500.0, p1.amount!!, 0.001)
        assertEquals("Cash", p1.paymentMethod)
        assertEquals("Cash payment", p1.note)
        assertFalse(p1.detectedModeConflict)

        val p2 = parseKhataVoiceTranscript("₹1,250.50 via GPay", KhataTxMode.PAYMENT, 2000.0)
        assertEquals(1250.50, p2.amount!!, 0.001)
        assertEquals("GPay", p2.paymentMethod)
        assertEquals("GPay payment", p2.note)

        val p3 = parseKhataVoiceTranscript("2.5k UPI", KhataTxMode.PAYMENT, 3000.0)
        assertEquals(2500.0, p3.amount!!, 0.001)
        assertEquals("UPI", p3.paymentMethod)
    }

    @Test
    fun parsesHindiAndEnglishNumberWords() {
        val p1 = parseKhataVoiceTranscript("paanch sau UPI", KhataTxMode.PAYMENT, 1000.0)
        assertEquals(500.0, p1.amount!!, 0.001)
        assertEquals("UPI", p1.paymentMethod)

        val p2 = parseKhataVoiceTranscript("dedh sau chai patti", KhataTxMode.CREDIT, 200.0)
        assertEquals(150.0, p2.amount!!, 0.001)
        assertEquals("Chai patti", p2.note)

        val p3 = parseKhataVoiceTranscript("dhai hazaar cash", KhataTxMode.PAYMENT, 5000.0)
        assertEquals(2500.0, p3.amount!!, 0.001)

        val p4 = parseKhataVoiceTranscript("two hundred fifty bread and milk", KhataTxMode.CREDIT, 100.0)
        assertEquals(250.0, p4.amount!!, 0.001)
        assertTrue(p4.note.contains("bread", ignoreCase = true))
        assertTrue(p4.note.contains("milk", ignoreCase = true))

        val p5 = parseKhataVoiceTranscript("saade teen sau sugar", KhataTxMode.CREDIT, 0.0)
        assertEquals(350.0, p5.amount!!, 0.001)
    }

    @Test
    fun settleDefaultsToFullBalanceAndDetectsModeConflicts() {
        val settle = parseKhataVoiceTranscript("poora hisab clear UPI", KhataTxMode.SETTLEMENT, 475.50)
        assertEquals(475.50, settle.amount!!, 0.001)
        assertTrue(settle.usedFullBalanceDefault)
        assertEquals("UPI", settle.paymentMethod)
        assertEquals("Settled via UPI", settle.note)

        val conflictCredit = parseKhataVoiceTranscript("200 udhar sugar", KhataTxMode.PAYMENT, 500.0)
        assertEquals(200.0, conflictCredit.amount!!, 0.001)
        assertTrue(conflictCredit.detectedModeConflict)
        assertEquals(KhataTxMode.CREDIT, conflictCredit.suggestedMode)

        val conflictPayment = parseKhataVoiceTranscript("300 jama cash", KhataTxMode.CREDIT, 500.0)
        assertTrue(conflictPayment.detectedModeConflict)
        assertEquals(KhataTxMode.PAYMENT, conflictPayment.suggestedMode)
    }

    @Test
    fun computesExactProjectedBalanceAndHandlesEmptyInput() {
        val empty = parseKhataVoiceTranscript("   ", KhataTxMode.PAYMENT, 500.0)
        assertNull(empty.amount)
        assertFalse(empty.usedFullBalanceDefault)

        assertEquals(250.0, computeProjectedKhataBalance(500.0, 250.0, KhataTxMode.PAYMENT), 0.0)
        assertEquals(0.0, computeProjectedKhataBalance(100.0, 150.0, KhataTxMode.PAYMENT), 0.0)
        assertEquals(650.0, computeProjectedKhataBalance(500.0, 150.0, KhataTxMode.CREDIT), 0.0)
        assertEquals(0.0, computeProjectedKhataBalance(450.75, 450.75, KhataTxMode.SETTLEMENT), 0.0)
        assertEquals(14.01, computeProjectedKhataBalance(10.0, 4.01, KhataTxMode.CREDIT), 0.0)
    }
}
