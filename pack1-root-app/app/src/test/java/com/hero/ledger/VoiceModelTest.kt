package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VoiceModelTest {
    @Test fun autoUsesGoogleWhenAvailable() {
        assertFalse(VoiceModel.shouldUseModel(VoiceModel.ENGINE_AUTO, true, true))
    }
    @Test fun autoFallsToModelWithoutGoogle() {
        assertTrue(VoiceModel.shouldUseModel(VoiceModel.ENGINE_AUTO, false, true))
        assertFalse(VoiceModel.shouldUseModel(VoiceModel.ENGINE_AUTO, false, false))
    }
    @Test fun modelFirstAndGoogleOnly() {
        assertTrue(VoiceModel.shouldUseModel(VoiceModel.ENGINE_MODEL, true, true))
        assertFalse(VoiceModel.shouldUseModel(VoiceModel.ENGINE_MODEL, true, false))
        assertFalse(VoiceModel.shouldUseModel(VoiceModel.ENGINE_GOOGLE, false, true))
    }
    @Test fun headerValidation() {
        val buf = ByteBuffer.allocate(48).order(ByteOrder.LITTLE_ENDIAN)
        buf.putInt(0x67676d6c); buf.putInt(51866); buf.putInt(1500); buf.putInt(768)
        buf.putInt(12); buf.putInt(12); buf.putInt(448); buf.putInt(768)
        buf.putInt(12); buf.putInt(12); buf.putInt(80)
        assertNull(VoiceModel.validateHeader(buf.array(), 264_464_624L))
        assertNotNull(VoiceModel.validateHeader(ByteArray(48), 264_464_624L))
        assertNotNull(VoiceModel.validateHeader(buf.array(), 1000L))
    }
    @Test fun downloadStatePercent() {
        val running = VoiceModel.DownloadState.Running(
            VoiceModel.RECOMMENDED, 132_232_312L, 264_464_624L
        )
        assertEquals(50, running.percent)
    }
    @Test fun wrongFileRejectedByHeader() {
        // ملف نصي/غلط: رأس مش GGML يترفض برسالة واضحة
        val problem = VoiceModel.validateHeader(
            "ده مش موديل".toByteArray().copyOf(48), 50L * 1024 * 1024
        )
        assertNotNull(problem)
        assertTrue(problem!!.contains("GGML"))
    }
    @Test fun catalogSizes() {
        assertEquals(252, VoiceModel.RECOMMENDED.sizeMb)
        assertEquals(167, VoiceModel.LIGHT.sizeMb)
    }
}

class LangTest {
    @org.junit.Test fun translatesMainFlows() {
        org.junit.Assert.assertEquals("Home", Lang.translate("الرئيسية"))
        org.junit.Assert.assertEquals("🎤 Record expenses", Lang.translate("🎤 سجّل مصاريف"))
        org.junit.Assert.assertEquals("kg", Lang.translate("كيلو"))
    }
    @org.junit.Test fun unknownStaysArabic() {
        org.junit.Assert.assertEquals("أحمد عادل", Lang.translate("أحمد عادل"))
    }
}
