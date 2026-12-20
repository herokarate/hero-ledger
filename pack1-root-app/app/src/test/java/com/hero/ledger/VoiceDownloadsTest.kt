package com.hero.ledger

import android.speech.SpeechRecognizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class VoiceDownloadsTest {

    private fun ts(year: Int, month1: Int, day: Int, hour: Int): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month1 - 1, day, hour, 0, 0)
        return cal.timeInMillis
    }

    private fun entry(id: Long, name: String, amount: Long, ts: Long) =
        Entry(id = id, name = name, amount = amount, timestamp = ts)

    // ---------- رجوع الصوت (عطل «العربي غير مدعوم» في اسأل) ----------

    @Test
    fun languageNotSupported_onDevice_fallsBackToDefaultService() {
        // نفس سيناريو موبايل أحمد: متعرّف على الجهاز من غير عربي
        assertEquals(
            VoiceFallback.Action.FALLBACK_TO_DEFAULT,
            VoiceFallback.decide(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                usingOnDevice = true, alreadyFellBack = false, language = "ar-EG"
            )
        )
    }

    @Test
    fun languageNotSupported_defaultService_retriesGenericArabic() {
        assertEquals(
            VoiceFallback.Action.RETRY_GENERIC_ARABIC,
            VoiceFallback.decide(
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                usingOnDevice = false, alreadyFellBack = true, language = "ar-EG"
            )
        )
        assertEquals("ar", VoiceFallback.nextLanguage("ar-EG"))
        assertNull(VoiceFallback.nextLanguage("ar"))
    }

    @Test
    fun languageNotSupported_genericAlsoFails_hardError() {
        assertEquals(
            VoiceFallback.Action.HARD_ERROR,
            VoiceFallback.decide(
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                usingOnDevice = false, alreadyFellBack = true, language = "ar"
            )
        )
    }

    @Test
    fun networkError_onDevice_fallsBackOnce() {
        assertEquals(
            VoiceFallback.Action.FALLBACK_TO_DEFAULT,
            VoiceFallback.decide(
                SpeechRecognizer.ERROR_NETWORK,
                usingOnDevice = true, alreadyFellBack = false, language = "ar-EG"
            )
        )
        assertEquals(
            VoiceFallback.Action.HARD_ERROR,
            VoiceFallback.decide(
                SpeechRecognizer.ERROR_NETWORK,
                usingOnDevice = false, alreadyFellBack = true, language = "ar-EG"
            )
        )
    }

    // ---------- اختيار صوت النطق العربي ----------

    @Test
    fun ttsPicker_prefersEgyptianThenGenericThenAnyArabic() {
        val voices = listOf(
            TtsVoiceInfo("en-us", "en-US", 400),
            TtsVoiceInfo("ar-sa", "ar-SA", 400),
            TtsVoiceInfo("ar-eg", "ar-EG", 200)
        )
        assertEquals("ar-eg", TtsVoicePicker.choose(voices)?.name)
        assertEquals(
            "ar-sa",
            TtsVoicePicker.choose(voices.filter { it.name != "ar-eg" })?.name
        )
        assertNull(TtsVoicePicker.choose(listOf(TtsVoiceInfo("en", "en-US"))))
        assertNull(TtsVoicePicker.choose(emptyList()))
    }

    // ---------- أسماء ملفات التنزيلات والتحديث في المكان ----------

    @Test
    fun downloadsFileNames_dayAndMonth() {
        assertEquals(
            "كشف-يوم-2026-12-19.docx",
            DownloadsFiles.dayDocx(ts(2026, 12, 19, 17))
        )
        assertEquals(
            "كشف-يوم-2026-12-19.txt",
            DownloadsFiles.dayTxt(ts(2026, 12, 19, 7))
        )
        assertEquals("كشف-مصاريف-ديسمبر-2026.docx", DownloadsFiles.monthDocx(2026, 11))
        assertEquals("كشف-مصاريف-يناير-2027.txt", DownloadsFiles.monthTxt(2027, 0))
    }

    @Test
    fun downloadsFolder_sanitizedWithDefault() {
        assertEquals("مصاريف المصنع", DownloadsFiles.sanitizeFolder(""))
        assertEquals("مصاريف المصنع", DownloadsFiles.sanitizeFolder("  "))
        assertEquals("كشوفات الشغل", DownloadsFiles.sanitizeFolder("كشوفات/الشغل"))
        assertEquals(
            "Download/مصاريف المصنع/",
            DownloadsFiles.relativePath("مصاريف المصنع")
        )
    }

    @Test
    fun downloadsSave_existingFileUpdatesInPlace() {
        assertEquals(
            DownloadsFiles.SaveDecision.UPDATE_IN_PLACE,
            DownloadsFiles.decide(existingFound = true)
        )
        assertEquals(
            DownloadsFiles.SaveDecision.CREATE_NEW,
            DownloadsFiles.decide(existingFound = false)
        )
    }

    // ---------- صفحة اليوم والشخص ----------

    @Test
    fun dayPage_personsSortedDescAndTotal() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 12, 19, 7)),
            entry(2, "محمد مصطفى", 1000, ts(2026, 12, 19, 17)),
            entry(3, "أحمد عادل", 300, ts(2026, 12, 19, 18)),
            entry(4, "فلان", 999, ts(2026, 12, 18, 10))
        )
        val page = DayPage.build(rows, ts(2026, 12, 19, 23))
        assertEquals(1800L, page.total)
        assertEquals(3, page.entries.size)
        assertEquals("محمد مصطفى", page.persons[0].name)
        assertEquals(800L, page.persons[1].total)
        assertEquals(2, page.persons[1].count)
        // تنقل الأيام
        assertEquals(
            Format.startOfDay(ts(2026, 12, 18, 5)),
            DayPage.shiftDay(page.dayStart, -1)
        )
        assertTrue(DayPage.isFutureDay(ts(2026, 12, 20, 1), ts(2026, 12, 19, 23)))
    }

    @Test
    fun personMonthTotal_matchesNormalizedName() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 12, 2, 7)),
            entry(2, "احمد عادل", 300, ts(2026, 12, 19, 7)),
            entry(3, "أحمد عادل", 999, ts(2026, 11, 30, 7))
        )
        val (total, count) = DayPage.personMonthTotal(rows, "أحمد عادل", ts(2026, 12, 19, 9))
        assertEquals(800L, total)
        assertEquals(2, count)
    }

    // ---------- تنبيه المبلغ الكبير ----------

    @Test
    fun largeAmount_extraZeroWarns() {
        val history = listOf(500L, 500L, 600L, 400L)
        val warning = LargeAmountChecker.check(5000, history)
        assertNotNull(warning)
        assertTrue(warning!!.message.contains("مبلغ كبير، متأكد؟"))
        assertTrue(warning.message.contains("صفر زيادة"))
    }

    @Test
    fun largeAmount_farAboveUsualWarns_normalDoesNot() {
        val history = listOf(500L, 500L, 600L, 400L)
        assertNotNull(LargeAmountChecker.check(2000, history))
        assertNull(LargeAmountChecker.check(500, history))
        assertNull(LargeAmountChecker.check(900, history))
    }

    @Test
    fun largeAmount_needsHistory() {
        assertNull(LargeAmountChecker.check(50000, emptyList()))
        assertNull(LargeAmountChecker.check(50000, listOf(500L, 500L)))
    }

    // ---------- الأشخاص المتكررون ----------

    @Test
    fun frequentPeople_byCountThenRecency() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 12, 1, 7)),
            entry(2, "احمد عادل", 500, ts(2026, 12, 2, 7)),
            entry(3, "أحمد عادل", 500, ts(2026, 12, 3, 7)),
            entry(4, "محمد مصطفى", 500, ts(2026, 12, 19, 7)),
            entry(5, "فلان", 500, ts(2026, 12, 18, 7))
        )
        val top = FrequentPeople.topNames(rows, limit = 2)
        assertEquals(listOf("أحمد عادل", "محمد مصطفى"), top)
    }

    // ---------- رسم الشهر ----------

    @Test
    fun monthChart_dailyTotalsAndComparison() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 12, 1, 7)),
            entry(2, "محمد مصطفى", 700, ts(2026, 12, 1, 17)),
            entry(3, "فلان", 300, ts(2026, 12, 31, 9)),
            entry(4, "فلان", 1000, ts(2026, 11, 15, 9))
        )
        val daily = MonthChart.dailyTotals(rows, 2026, 11)
        assertEquals(31, daily.size)
        assertEquals(1200L, daily[0])
        assertEquals(0L, daily[1])
        assertEquals(300L, daily[30])
        val (current, previous, diff) = MonthChart.comparison(rows, 2026, 11)
        assertEquals(1500L, current)
        assertEquals(1000L, previous)
        assertEquals(500L, diff)
        assertEquals(2025 to 11, MonthChart.previousMonth(2026, 0))
        assertEquals(29, MonthChart.daysInMonth(2028, 1)) // سنة كبيسة
    }
}

class AppLockTest {

    @org.junit.Test
    fun pinHash_verifyAndReject() {
        val stored = PinHasher.hash("1234")
        org.junit.Assert.assertTrue(PinHasher.verify("1234", stored))
        org.junit.Assert.assertFalse(PinHasher.verify("1235", stored))
        org.junit.Assert.assertFalse(PinHasher.verify("1234", "garbage"))
        // ملح عشوائي: نفس الرقم بهاش مختلف كل مرة، ومفيش نص صريح
        org.junit.Assert.assertTrue(stored != PinHasher.hash("1234"))
        org.junit.Assert.assertFalse(stored.contains("1234"))
    }

    @org.junit.Test
    fun pinFormat_fourToSixDigits() {
        org.junit.Assert.assertTrue(PinHasher.isValidPinFormat("1234"))
        org.junit.Assert.assertTrue(PinHasher.isValidPinFormat("123456"))
        org.junit.Assert.assertFalse(PinHasher.isValidPinFormat("123"))
        org.junit.Assert.assertFalse(PinHasher.isValidPinFormat("1234567"))
        org.junit.Assert.assertFalse(PinHasher.isValidPinFormat("12a4"))
    }

    @org.junit.Test
    fun attemptDelay_escalatesAfterFive() {
        org.junit.Assert.assertEquals(0L, AttemptPolicy.delayMs(4))
        org.junit.Assert.assertEquals(30_000L, AttemptPolicy.delayMs(5))
        org.junit.Assert.assertEquals(60_000L, AttemptPolicy.delayMs(6))
        org.junit.Assert.assertTrue(
            AttemptPolicy.delayMs(9) > AttemptPolicy.delayMs(8)
        )
        org.junit.Assert.assertEquals(
            20_000L, AttemptPolicy.remainingMs(5, 1_000L, 11_000L)
        )
        org.junit.Assert.assertEquals(
            0L, AttemptPolicy.remainingMs(5, 1_000L, 99_000L)
        )
    }

    @org.junit.Test
    fun lockPolicy_launchAndTimeouts() {
        // أول تشغيل والقفل مفعّل = يقفل
        org.junit.Assert.assertTrue(
            LockPolicy.shouldLock(true, false, 0L, 1000L, LockPolicy.Timeout.IMMEDIATE)
        )
        // مقفول من الإعدادات = ما يقفلش أبداً
        org.junit.Assert.assertFalse(
            LockPolicy.shouldLock(false, false, 0L, 1000L, LockPolicy.Timeout.IMMEDIATE)
        )
        // فوراً: أي رجوع من الخلفية يقفل
        org.junit.Assert.assertTrue(
            LockPolicy.shouldLock(true, true, 1000L, 1001L, LockPolicy.Timeout.IMMEDIATE)
        )
        // بعد دقيقة: قبلها لأ، بعدها أيوه
        org.junit.Assert.assertFalse(
            LockPolicy.shouldLock(true, true, 0L + 1000L, 30_000L, LockPolicy.Timeout.ONE_MINUTE)
        )
        org.junit.Assert.assertTrue(
            LockPolicy.shouldLock(true, true, 1000L, 1000L + 60_000L, LockPolicy.Timeout.ONE_MINUTE)
        )
        org.junit.Assert.assertFalse(
            LockPolicy.shouldLock(true, true, 1000L, 1000L + 60_000L, LockPolicy.Timeout.FIVE_MINUTES)
        )
    }

    @org.junit.Test
    fun avatarColor_deterministicPerPerson() {
        org.junit.Assert.assertEquals(
            PersonAvatar.colorHex("أحمد عادل"), PersonAvatar.colorHex("احمد عادل")
        )
    }
}
