package com.example

import com.example.data.BillStatus
import com.example.data.VoiceShortcut
import com.example.ui.screens.applyShortcutStatusHint
import com.example.ui.screens.builtInVoicePresets
import com.example.ui.screens.mergeVoiceTranscript
import com.example.ui.screens.toLaunchConfig
import com.example.ui.screens.validateVoiceShortcutInput
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceShortcutLogicTest {

    @Test
    fun mergeVoiceTranscriptAvoidsDuplicatesAndFormatsSeparators() {
        assertEquals("2 sugar, 1 milk", mergeVoiceTranscript("", "2 sugar, 1 milk"))
        assertEquals("1 bread", mergeVoiceTranscript("1 bread", ""))
        assertEquals("1 bread, 2 eggs paid", mergeVoiceTranscript("1 bread", "2 eggs paid"))
        assertEquals("1 bread, 2 eggs", mergeVoiceTranscript("1 bread,", "2 eggs"))
        assertEquals("1 bread, 2 eggs", mergeVoiceTranscript("1 bread", "1 bread, 2 eggs"))
    }

    @Test
    fun statusHintAppliesOnlyWhenSpeechOmitsPaymentStatus() {
        assertEquals("2 sugar, 1 milk (paid bill)", applyShortcutStatusHint("2 sugar, 1 milk", BillStatus.PAID))
        assertEquals("2 sugar, 1 milk (pending bill)", applyShortcutStatusHint("2 sugar, 1 milk", BillStatus.PENDING))
        assertEquals("2 sugar, 1 milk", applyShortcutStatusHint("2 sugar, 1 milk", null))

        // Explicit spoken status must NOT be overridden
        assertEquals("2 sugar, 1 milk cash", applyShortcutStatusHint("2 sugar, 1 milk cash", BillStatus.PENDING))
        assertEquals("2 sugar, 1 milk pending", applyShortcutStatusHint("2 sugar, 1 milk pending", BillStatus.PAID))
        assertEquals("2 sugar, 1 milk udhar", applyShortcutStatusHint("2 sugar, 1 milk udhar", BillStatus.PAID))
        assertEquals("2 sugar draft quote", applyShortcutStatusHint("2 sugar draft quote", BillStatus.PAID))
    }

    @Test
    fun validatesShortcutInputBoundsProperly() {
        assertNotNull(validateVoiceShortcutInput("   ", ""))
        assertNotNull(validateVoiceShortcutInput("A".repeat(29), ""))
        assertNotNull(validateVoiceShortcutInput("Morning", "P".repeat(201)))
        assertNull(validateVoiceShortcutInput("Tea Pack", "2 chai patti, 1 sugar"))
        assertNull(validateVoiceShortcutInput("Quick Cash", ""))
    }

    @Test
    fun presetsAndCustomLaunchConfigMapCleanly() {
        assertTrue(builtInVoicePresets.size >= 4)
        assertTrue(builtInVoicePresets.all { it.autoStartMic })

        val custom = VoiceShortcut(
            id = "sc_1",
            label = "Tea Pack",
            promptText = "2 chai, 1 sugar",
            defaultStatus = BillStatus.PAID.name,
            languageTag = "hi-IN"
        )
        val cfg = custom.toLaunchConfig()
        assertEquals("Tea Pack", cfg.label)
        assertEquals("2 chai, 1 sugar", cfg.promptPrefix)
        assertEquals(BillStatus.PAID, cfg.defaultStatus)
        assertEquals("hi-IN", cfg.languageTag)
        assertTrue(cfg.isCustom)
        assertTrue(cfg.autoStartMic)
    }
}
