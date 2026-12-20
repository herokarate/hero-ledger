package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** حفظ سريع من النوتة + سياق صوت الموديل (0.1.12). */
class NoteQuickSaveTest {

    @Test
    fun saveCommandAtEnd_strippedAndParsed() {
        val cmd = VoiceCommands.detect("أحمد خمسمية وبطيخة متين احفظ")
        assertNotNull(cmd.command)
        val result = TranscriptParser.parse(cmd.cleanText)
        assertEquals(
            listOf(ParsedEntry("أحمد", 500), ParsedEntry("بطيخة", 200)),
            result.entries
        )
    }

    @Test
    fun convertCommandAtEnd_stripped() {
        val cmd = VoiceCommands.detect("أحمد خمسمية وزريف حوّل لجدول")
        assertNotNull(cmd.command)
        val result = TranscriptParser.parse(cmd.cleanText)
        assertEquals(
            listOf(ParsedEntry("أحمد", 500), ParsedEntry("زريف", 0)),
            result.entries
        )
    }

    @Test
    fun noCommand_noQuickSave() {
        assertNull(VoiceCommands.detect("أحمد خمسمية وبطيخة متين").command)
    }

    @Test
    fun productionQuickSave_parses() {
        val cmd = VoiceCommands.detect("مكنة واحد أخضر تمنمية كيلو احفظ")
        assertNotNull(cmd.command)
        val result = ProductionParser.parse(
            cmd.cleanText, listOf("مكنة 1"), "مكنة 1", 30.0, 750.0
        )
        assertEquals(1, result.entries.size)
        assertEquals(800.0, result.entries[0].kg, 0.001)
        assertEquals("أخضر", result.entries[0].color)
    }

    @Test
    fun audioCtx_matchesKeyboardFormula() {
        // نفس معادلة Hero Keyboard: ثواني×50+64 بين 256 و1500
        assertEquals(256, ModelRecorder.audioCtxFor(16000 * 2))
        assertEquals(564, ModelRecorder.audioCtxFor(16000 * 10))
        assertEquals(1500, ModelRecorder.audioCtxFor(16000 * 40))
        assertTrue(ModelRecorder.audioCtxFor(16000 * 5) < 1500)
    }

    @Test
    fun garbageTrailingWords_stayLeftoverNotZeroPerson() {
        val result = TranscriptParser.parse(
            "أحمد عادل خد خمسمية وكلام مش مفهوم خالص هنا"
        )
        assertEquals(1, result.entries.size)
        assertTrue(result.leftovers.isNotEmpty())
    }
}
