package com.example

import com.example.data.KhataAccount
import com.example.ui.screens.ReminderTone
import com.example.ui.screens.buildWhatsAppReminderMessage
import com.example.ui.screens.buildWhatsAppUri
import com.example.ui.screens.defaultReminderTone
import com.example.ui.screens.sanitizePhoneForWhatsApp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KhataWhatsAppReminderTest {

    @Test
    fun defaultToneFollowsCustomerStatus() {
        val due = KhataAccount(currentBalance = 250.0)
        val settled = KhataAccount(currentBalance = 0.0)

        assertEquals(ReminderTone.FIRM_OVERDUE, defaultReminderTone(due, isOverdue = true))
        assertEquals(ReminderTone.FRIENDLY, defaultReminderTone(due, isOverdue = false))
        assertEquals(ReminderTone.THANK_YOU, defaultReminderTone(settled, isOverdue = false))
    }

    @Test
    fun sanitizesPhoneAndBuildsEncodedWhatsAppUri() {
        assertEquals("919876543210", sanitizePhoneForWhatsApp("+91 98765-43210"))
        assertNull(sanitizePhoneForWhatsApp("12345"))
        assertNull(sanitizePhoneForWhatsApp(""))

        val uri = buildWhatsAppUri("919876543210", "Hi Ravi & team")
        assertEquals("https://wa.me/919876543210?text=Hi%20Ravi%20%26%20team", uri)
    }

    @Test
    fun templatesIncludeOptionalUpiAndOverdueDaysCorrectly() {
        val friendlyWithUpi = buildWhatsAppReminderMessage(
            tone = ReminderTone.FRIENDLY,
            storeName = "Green Mart",
            customerName = "Ravi",
            formattedBalance = "₹450.00",
            daysElapsed = 4,
            upiId = "greenmart@upi",
            hasDueBalance = true
        )
        assertTrue(friendlyWithUpi.contains("Ravi"))
        assertTrue(friendlyWithUpi.contains("Green Mart"))
        assertTrue(friendlyWithUpi.contains("₹450.00"))
        assertTrue(friendlyWithUpi.contains("Pay via UPI: greenmart@upi"))

        val firmWithoutUpi = buildWhatsAppReminderMessage(
            tone = ReminderTone.FIRM_OVERDUE,
            storeName = "Green Mart",
            customerName = "Meera",
            formattedBalance = "₹1,200.00",
            daysElapsed = 18,
            upiId = "",
            hasDueBalance = true
        )
        assertTrue(firmWithoutUpi.contains("for 18 days"))
        assertTrue(firmWithoutUpi.contains("overdue"))
        assertFalse(firmWithoutUpi.contains("UPI"))

        val thankYouSettled = buildWhatsAppReminderMessage(
            tone = ReminderTone.THANK_YOU,
            storeName = "Green Mart",
            customerName = "Anil",
            formattedBalance = "₹0.00",
            daysElapsed = 0,
            upiId = "greenmart@upi",
            hasDueBalance = false
        )
        assertTrue(thankYouSettled.contains("thank you"))
        assertFalse(thankYouSettled.contains("Pay via UPI"))
    }
}
