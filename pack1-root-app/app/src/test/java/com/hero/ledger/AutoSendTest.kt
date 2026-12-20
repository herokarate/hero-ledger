package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import javax.crypto.KeyGenerator

class AutoSendTest {

    private fun ts(year: Int, month1: Int, day: Int, hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month1 - 1, day, hour, minute, 0)
        return cal.timeInMillis
    }

    // ---------- موعد الإرسال القادم ----------

    @Test
    fun nextRun_beforeTimeToday_afterTimeTomorrow() {
        // الساعة ٨ بالليل ووقت الإرسال ٩: النهاردة ٩
        assertEquals(
            ts(2026, 12, 19, 21),
            AutoSendSchedule.nextRun(ts(2026, 12, 19, 20), 21, 0)
        )
        // الساعة ١٠ بالليل: بكرة ٩
        assertEquals(
            ts(2026, 12, 20, 21),
            AutoSendSchedule.nextRun(ts(2026, 12, 19, 22), 21, 0)
        )
        // بالضبط في الوقت: بكرة (النهاردة بيتبعت بالتعويض)
        assertEquals(
            ts(2026, 12, 20, 21),
            AutoSendSchedule.nextRun(ts(2026, 12, 19, 21), 21, 0)
        )
    }

    @Test
    fun dailyDue_onlyAfterTimeAndNotAlreadySent() {
        val evening = ts(2026, 12, 19, 21, 30)
        assertTrue(AutoSendSchedule.dailyDue(evening, 21, 0, "2026-12-18"))
        // اتبعت النهاردة خلاص: لا تكرار
        assertFalse(AutoSendSchedule.dailyDue(evening, 21, 0, "2026-12-19"))
        // قبل الوقت: مش مستحق
        assertFalse(AutoSendSchedule.dailyDue(ts(2026, 12, 19, 20), 21, 0, ""))
        // تعويض تاني يوم الصبح لو الموبايل كان مقفول: كشف امبارح فات؟
        // الاستحقاق اليومي دايماً لليوم الحالي بعد وقته
        assertFalse(AutoSendSchedule.dailyDue(ts(2026, 12, 20, 8), 21, 0, "2026-12-18"))
    }

    // ---------- كشف الشهر التلقائي ----------

    @Test
    fun monthlyDue_lastDayAfterTime() {
        // ٣١ ديسمبر ٩:٣٠ بالليل
        assertEquals(
            2026 to 11,
            AutoSendSchedule.monthlyDue(ts(2026, 12, 31, 21, 30), 21, 0, "2026-11")
        )
        // قبل الوقت في آخر يوم: لا
        assertNull(AutoSendSchedule.monthlyDue(ts(2026, 12, 31, 20), 21, 0, "2026-11"))
        // اتبعت خلاص: لا تكرار
        assertNull(AutoSendSchedule.monthlyDue(ts(2026, 12, 31, 22), 21, 0, "2026-12"))
        // نص الشهر: لا
        assertNull(AutoSendSchedule.monthlyDue(ts(2026, 12, 15, 22), 21, 0, "2026-11"))
    }

    @Test
    fun monthlyDue_catchUpFirstDaysOfNextMonth() {
        // الموبايل كان مقفول آخر ديسمبر، فتح ٢ يناير: كشف ديسمبر مستحق
        assertEquals(
            2026 to 11,
            AutoSendSchedule.monthlyDue(ts(2027, 1, 2, 10), 21, 0, "2026-11")
        )
        // بعد ٣ أيام: فات التعويض
        assertNull(AutoSendSchedule.monthlyDue(ts(2027, 1, 5, 10), 21, 0, "2026-11"))
        // أول تفعيل من غير سجل سابق: ما نبعتش شهر فات فجأة
        assertNull(AutoSendSchedule.monthlyDue(ts(2027, 1, 2, 10), 21, 0, ""))
    }

    @Test
    fun lastDayOfMonth_februaryLeapAndNormal() {
        assertTrue(AutoSendSchedule.isLastDayOfMonth(ts(2026, 2, 28, 12)))
        assertFalse(AutoSendSchedule.isLastDayOfMonth(ts(2026, 2, 27, 12)))
        assertTrue(AutoSendSchedule.isLastDayOfMonth(ts(2028, 2, 29, 12)))
        assertTrue(AutoSendSchedule.isLastDayOfMonth(ts(2026, 4, 30, 12)))
    }

    @Test
    fun retryDelay_backoffCapped() {
        assertEquals(30L * 60 * 1000, AutoSendSchedule.retryDelayMs(0))
        assertEquals(60L * 60 * 1000, AutoSendSchedule.retryDelayMs(1))
        assertEquals(120L * 60 * 1000, AutoSendSchedule.retryDelayMs(5))
    }

    // ---------- تشفير التوكن ----------

    @Test
    fun cryptoBox_roundTripAndCiphertextDiffers() {
        val key = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val token = "123456789:AAEexampleTokenValueForTestOnly"
        val encrypted = CryptoBox.encrypt(key, token.toByteArray(Charsets.UTF_8))
        assertFalse(String(encrypted, Charsets.UTF_8).contains(token))
        val decrypted = CryptoBox.decrypt(key, encrypted)
        assertEquals(token, String(decrypted, Charsets.UTF_8))
        // كل تشفيرة مختلفة بسبب IV عشوائي
        val encrypted2 = CryptoBox.encrypt(key, token.toByteArray(Charsets.UTF_8))
        assertFalse(encrypted.contentEquals(encrypted2))
    }

    // ---------- تنسيق رسالة تيليجرام ----------

    @Test
    fun splitMessage_longReportChunksUnderLimit() {
        val longText = (1..300).joinToString("\n") { "$it. أحمد عادل — 500 جنيه — 19/12/2026" }
        val chunks = TelegramApi.splitMessage(longText)
        assertTrue(chunks.size > 1)
        assertTrue(chunks.all { it.length <= 4000 })
        assertEquals(listOf("قصير"), TelegramApi.splitMessage("قصير"))
    }

    @Test
    fun monthlyTextReport_grandTotalLabelAndSummary() {
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, ts(2026, 12, 2, 7)),
            Entry(2, "محمد مصطفى", 1500, ts(2026, 12, 19, 17))
        )
        val text = TextShareFormatter.format(
            ReportSettings(title = "كشف مصاريف شهر ديسمبر 2026"),
            "شهر ديسمبر 2026",
            ts(2026, 12, 31, 21),
            rows,
            totalLabel = "المجموع الكلي للشهر"
        )
        assertTrue(text.contains("كشف مصاريف شهر ديسمبر 2026"))
        assertTrue(text.contains("المجموع الكلي للشهر: 2,000 جنيه"))
        assertTrue(text.contains("ملخص كل شخص"))
    }

    // ---------- الكشف المعدّل (0.1.11) ----------

    @Test
    fun amended_backdatedAfterSent_triggersDayWeekMonth() {
        // السبت 19 ديسمبر 2026: يومه وأسبوعه وشهره اتبعتوا، تعديل فيه
        // يستحق التلاتة معدّلين
        val keys = AmendedLogic.amendedKeys(
            listOf(ts(2026, 12, 19, 10)),
            sentDays = setOf("2026-12-19"),
            sentWeeks = setOf("2026-12-19"),
            sentMonths = setOf("2026-12")
        )
        assertEquals(setOf("D:2026-12-19", "W:2026-12-19", "M:2026-12"), keys)
    }

    @Test
    fun amended_notSentPeriod_doesNotTrigger() {
        // فترة ما اتبعتش أصلاً: كشفها الأصلي هيطلع صح، مفيش معدّل
        val keys = AmendedLogic.amendedKeys(
            listOf(ts(2026, 12, 19, 10)),
            sentDays = setOf("2026-12-18"),
            sentWeeks = emptySet(),
            sentMonths = setOf("2026-11")
        )
        assertTrue(keys.isEmpty())
        // يوم اتبعت بس أسبوعه وشهره لأ: اليومي المعدّل بس
        val dayOnly = AmendedLogic.amendedKeys(
            listOf(ts(2026, 12, 19, 10)),
            sentDays = setOf("2026-12-19"),
            sentWeeks = emptySet(),
            sentMonths = emptySet()
        )
        assertEquals(setOf("D:2026-12-19"), dayOnly)
    }

    @Test
    fun amended_batching_debouncesAndDedupes() {
        val t0 = ts(2026, 12, 20, 12)
        var pending = AmendedLogic.mergePending(emptyMap(), setOf("D:2026-12-19"), t0)
        // تعديل تاني بعد دقيقة لنفس الفترة: نفس المفتاح، الاستحقاق يتأجل
        pending = AmendedLogic.mergePending(
            pending, setOf("D:2026-12-19", "W:2026-12-19"), t0 + 60_000
        )
        assertEquals(2, pending.size)
        assertTrue(AmendedLogic.dueKeys(pending, t0 + 90_000).isEmpty())
        assertEquals(
            listOf("D:2026-12-19", "W:2026-12-19"),
            AmendedLogic.dueKeys(pending, t0 + 60_000 + AmendedLogic.DEBOUNCE_MS)
        )
    }

    @Test
    fun amended_pendingQueue_roundTripOffline() {
        // الطابور بيتحفظ ويتقرأ زي ما هو — التعويض بعد الأوفلاين
        val pending = mapOf("D:2026-12-19" to 123456789L, "M:2026-12" to 987654321L)
        assertEquals(pending, AmendedLogic.decodePending(AmendedLogic.encodePending(pending)))
        assertTrue(AmendedLogic.decodePending("").isEmpty())
        assertTrue(AmendedLogic.decodePending("garbage").isEmpty())
    }

    @Test
    fun amended_periodKeyParsing() {
        val dayTs = AmendedLogic.periodStartTs("D:2026-12-19")!!
        assertEquals("2026-12-19", AutoSendSchedule.dayKey(dayTs))
        assertEquals(2026 to 11, AmendedLogic.monthOfKey("M:2026-12"))
        assertNull(AmendedLogic.monthOfKey("D:2026-12-19"))
        assertNull(AmendedLogic.periodStartTs("M:2026-12"))
    }

    @Test
    fun telegramErrors_arabicMessages() {
        assertTrue(TelegramApi.arabicError(401, "Unauthorized").contains("التوكن"))
        assertTrue(
            TelegramApi.arabicError(400, "Bad Request: chat not found").contains("Start")
        )
        assertTrue(
            TelegramApi.arabicError(403, "Forbidden: bot was blocked by the user")
                .contains("حظر")
        )
    }
}
