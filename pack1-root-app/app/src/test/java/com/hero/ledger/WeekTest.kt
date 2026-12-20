package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.zip.ZipInputStream

/**
 * كشف الأسبوع: حدود الأسبوع بالسبت، تغيير يوم البداية، مجاميع كل شخص،
 * محتوى Word، أسماء الملفات، واستحقاق إرسال تيليجرام الأسبوعي.
 * 19 ديسمبر 2026 يوم سبت، و25 ديسمبر جمعة، و26 سبت.
 */
class WeekTest {

    private fun ts(year: Int, month1: Int, day: Int, hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month1 - 1, day, hour, minute, 0)
        return cal.timeInMillis
    }

    private fun entry(id: Long, name: String, amount: Long, ts: Long) =
        Entry(id = id, name = name, amount = amount, timestamp = ts)

    // ---------- حدود الأسبوع (السبت افتراضياً) ----------

    @Test
    fun saturdayStartsNewWeek_fridayBelongsToPrevious() {
        val saturday = ts(2026, 12, 19, 9)   // سبت
        val friday = ts(2026, 12, 25, 23, 59) // جمعة آخر الأسبوع
        val nextSaturday = ts(2026, 12, 26, 0, 1)
        val fridayBefore = ts(2026, 12, 18, 12) // جمعة الأسبوع اللي قبله

        assertEquals(
            Format.startOfDay(saturday),
            WeekReport.weekStart(saturday, Calendar.SATURDAY)
        )
        assertEquals(
            Format.startOfDay(saturday),
            WeekReport.weekStart(friday, Calendar.SATURDAY)
        )
        assertEquals(
            Format.startOfDay(nextSaturday),
            WeekReport.weekStart(nextSaturday, Calendar.SATURDAY)
        )
        // الجمعة اللي قبل السبت تنتمي للأسبوع اللي قبله
        assertEquals(
            WeekReport.shiftWeek(Format.startOfDay(saturday), -1),
            WeekReport.weekStart(fridayBefore, Calendar.SATURDAY)
        )
        assertTrue(WeekReport.isLastDay(friday, Calendar.SATURDAY))
        assertFalse(WeekReport.isLastDay(saturday, Calendar.SATURDAY))
    }

    @Test
    fun rangeLabel_saturdayToFriday() {
        val week = WeekReport.weekStart(ts(2026, 12, 21, 10), Calendar.SATURDAY)
        assertEquals(
            "من السبت 19 ديسمبر إلى الجمعة 25 ديسمبر",
            WeekReport.rangeLabel(week)
        )
    }

    @Test
    fun configurableStartDay_mondayWeek() {
        // لو الأسبوع يبدأ الاثنين: السبت 19 والجمعة 25 في نفس الأسبوع
        // اللي بدأ الاثنين 14 ديسمبر وينتهي الأحد 20... لا: الاثنين 14 + 6 = الأحد 20
        // فالسبت 19 داخل أسبوع الاثنين 14، والجمعة 25 في أسبوع الاثنين 21
        val saturday = ts(2026, 12, 19, 9)
        val friday = ts(2026, 12, 25, 9)
        assertEquals(
            Format.startOfDay(ts(2026, 12, 14, 0)),
            WeekReport.weekStart(saturday, Calendar.MONDAY)
        )
        assertEquals(
            Format.startOfDay(ts(2026, 12, 21, 0)),
            WeekReport.weekStart(friday, Calendar.MONDAY)
        )
        assertTrue(WeekReport.isLastDay(ts(2026, 12, 20, 9), Calendar.MONDAY))
    }

    @Test
    fun periodWeekAndQueryWeek_useConfiguredWeek() {
        val friday = ts(2026, 12, 25, 12)
        assertEquals(
            Format.startOfDay(ts(2026, 12, 19, 0)),
            Period.WEEK.startMillis(friday, Calendar.SATURDAY)
        )
        val (start, end) = QueryPeriod.WEEK.range(friday, Calendar.SATURDAY)
        assertEquals(Format.startOfDay(ts(2026, 12, 19, 0)), start)
        assertEquals(Format.startOfDay(ts(2026, 12, 26, 0)), end)
        assertTrue(
            QueryPeriod.WEEK.detailedLabel(friday, Calendar.SATURDAY)
                .contains("من السبت 19 ديسمبر إلى الجمعة 25 ديسمبر")
        )
    }

    // ---------- مجاميع كل شخص ----------

    private fun sampleRows(): List<Entry> = listOf(
        entry(1, "أحمد عادل", 500, ts(2026, 12, 19, 7)),   // سبت
        entry(2, "محمد مصطفى", 700, ts(2026, 12, 19, 17)), // سبت
        entry(3, "أحمد عادل", 300, ts(2026, 12, 20, 9)),   // أحد
        entry(4, "احمد عادل", 200, ts(2026, 12, 25, 9)),   // جمعة، صياغة تانية
        entry(5, "محمد مصطفى", 100, ts(2026, 12, 26, 9)),  // سبت الأسبوع الجاي
        entry(6, "فلان", 999, ts(2026, 12, 18, 9))         // جمعة الأسبوع اللي فات
    )

    @Test
    fun persons_weeklyTotalsCountsAndDailyBreakdown_sortedDescending() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        val rows = WeekReport.entriesInWeek(sampleRows(), week)
        assertEquals(4, rows.size)
        assertEquals(1700L, WeekReport.grandTotal(rows))

        val persons = WeekReport.persons(rows, week)
        assertEquals(2, persons.size)
        // أحمد الأول: 500 + 300 + 200 (الصياغتين اتجمعوا)
        assertEquals("أحمد عادل", persons[0].name)
        assertEquals(1000L, persons[0].total)
        assertEquals(3, persons[0].count)
        assertEquals(listOf(500L, 300L, 0L, 0L, 0L, 0L, 200L), persons[0].dailyTotals)
        assertEquals("محمد مصطفى", persons[1].name)
        assertEquals(700L, persons[1].total)
        assertEquals(listOf(700L, 0L, 0L, 0L, 0L, 0L, 0L), persons[1].dailyTotals)
    }

    @Test
    fun personWeek_singlePersonOrNull() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        val ahmed = WeekReport.personWeek(sampleRows(), "أحمد عادل", week)
        assertEquals(1000L, ahmed!!.total)
        assertEquals(3, ahmed.entries.size)
        assertNull(WeekReport.personWeek(sampleRows(), "فلان", week))
    }

    @Test
    fun availableWeeks_currentAlwaysPlusWeeksWithData() {
        val now = ts(2026, 12, 23, 12) // أربعاء
        val weeks = WeekReport.availableWeeks(sampleRows(), Calendar.SATURDAY, now)
        assertEquals(Format.startOfDay(ts(2026, 12, 19, 0)), weeks[0])
        assertTrue(weeks.contains(Format.startOfDay(ts(2026, 12, 26, 0))))
        assertTrue(weeks.contains(Format.startOfDay(ts(2026, 12, 12, 0))))
    }

    // ---------- نص وWord وأسماء ملفات ----------

    @Test
    fun weeklyText_consolidatedAndPerson() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        val rows = WeekReport.entriesInWeek(sampleRows(), week)
        val generatedAt = ts(2026, 12, 25, 21)
        val consolidated = WeeklyTextFormatter.consolidated(
            ReportSettings(), week, generatedAt, rows
        )
        assertTrue(consolidated.contains("كشف الأسبوع"))
        assertTrue(consolidated.contains("من السبت 19 ديسمبر إلى الجمعة 25 ديسمبر"))
        assertTrue(consolidated.contains("أحمد عادل"))
        assertTrue(consolidated.contains("محمد مصطفى"))
        assertTrue(consolidated.contains("المجموع الكلي للأسبوع"))
        assertTrue(consolidated.contains("1,700"))

        val person = WeekReport.persons(rows, week).first()
        val personText = WeeklyTextFormatter.person(
            ReportSettings(), week, generatedAt, person
        )
        assertTrue(personText.contains("كشف أحمد عادل"))
        assertFalse(personText.contains("محمد مصطفى"))
        assertTrue(personText.contains("السبت 500"))
    }

    private fun docxDocumentXml(bytes: ByteArray): String {
        ZipInputStream(bytes.inputStream()).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    return zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        error("document.xml missing")
    }

    @Test
    fun weeklyDocx_consolidatedHasSectionPerPerson() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        val rows = WeekReport.entriesInWeek(sampleRows(), week)
        val xml = docxDocumentXml(
            DocxExporter.buildWeeklyConsolidated(week, ts(2026, 12, 25, 21), rows)
        )
        assertTrue(xml.contains("كشف الأسبوع"))
        assertTrue(xml.contains("أحمد عادل"))
        assertTrue(xml.contains("محمد مصطفى"))
        assertTrue(xml.contains("المجموع الكلي للأسبوع"))
        assertTrue(xml.contains("اليوم"))
        assertTrue(xml.contains("الجمعة"))
    }

    @Test
    fun weeklyDocx_personOnly() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        val rows = WeekReport.entriesInWeek(sampleRows(), week)
        val person = WeekReport.persons(rows, week).first()
        val xml = docxDocumentXml(
            DocxExporter.buildPersonWeek(week, ts(2026, 12, 25, 21), person)
        )
        assertTrue(xml.contains("كشف أحمد عادل"))
        assertFalse(xml.contains("محمد مصطفى"))
        assertTrue(xml.contains("مجموع الأسبوع"))
    }

    @Test
    fun weeklyFileNames() {
        val week = WeekReport.weekStart(ts(2026, 12, 19, 0), Calendar.SATURDAY)
        assertEquals(
            "كشف-أحمد-عادل-أسبوع-2026-12-19.docx",
            DownloadsFiles.personWeekDocx("أحمد عادل", week)
        )
        assertEquals(
            "كشف-الأسبوع-2026-12-19.docx",
            DownloadsFiles.weekConsolidatedDocx(week)
        )
        assertEquals(
            "Download/مصاريف المصنع/أسبوعي/",
            DownloadsFiles.relativePath("مصاريف المصنع", DownloadsFiles.WEEKLY_SUBFOLDER)
        )
        assertEquals(
            "كشف-أ-ب-أسبوع-2026-12-19.docx",
            DownloadsFiles.personWeekDocx("أ/ب", week)
        )
    }

    // ---------- إرسال تيليجرام الأسبوعي ----------

    @Test
    fun weeklyDue_lastDayAfterSendTime_onlyOnce() {
        val fridayEvening = ts(2026, 12, 25, 21, 5)
        val week = Format.startOfDay(ts(2026, 12, 19, 0))
        assertEquals(
            week,
            AutoSendSchedule.weeklyDue(fridayEvening, 21, 0, "", Calendar.SATURDAY)
        )
        // قبل وقت الإرسال: لا
        assertNull(
            AutoSendSchedule.weeklyDue(ts(2026, 12, 25, 20, 0), 21, 0, "", Calendar.SATURDAY)
        )
        // اتبعت خلاص: لا تكرار
        assertNull(
            AutoSendSchedule.weeklyDue(
                fridayEvening, 21, 0, WeekReport.weekKey(week), Calendar.SATURDAY
            )
        )
        // نص الأسبوع: لا
        assertNull(
            AutoSendSchedule.weeklyDue(ts(2026, 12, 22, 22, 0), 21, 0, "", Calendar.SATURDAY)
        )
    }

    @Test
    fun weeklyDue_catchUpFirstDaysOfNextWeek_needsPriorRecord() {
        val sunday = ts(2026, 12, 27, 10) // أحد، تاني يوم في الأسبوع الجديد
        val previousWeek = Format.startOfDay(ts(2026, 12, 19, 0))
        // فيه سجل إرسال أسبوعي سابق لأسبوع أقدم: يعوّض الأسبوع اللي فات
        assertEquals(
            previousWeek,
            AutoSendSchedule.weeklyDue(
                sunday, 21, 0, "2026-12-12", Calendar.SATURDAY
            )
        )
        // من غير سجل سابق: ما يبعتش أسبوع قديم فجأة أول مرة
        assertNull(
            AutoSendSchedule.weeklyDue(sunday, 21, 0, "", Calendar.SATURDAY)
        )
        // بعد ٣ أيام من الأسبوع الجديد: لا تعويض
        assertNull(
            AutoSendSchedule.weeklyDue(
                ts(2026, 12, 30, 10), 21, 0, "2026-12-12", Calendar.SATURDAY
            )
        )
    }

    // ---------- كشف الكل ----------

    @Test
    fun allTime_monthsGroupedDescendingWithTotals() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 11, 5, 9)),
            entry(2, "محمد مصطفى", 700, ts(2026, 12, 19, 9)),
            entry(3, "أحمد عادل", 300, ts(2026, 12, 20, 9)),
            entry(4, "فلان", 100, ts(2027, 1, 2, 9))
        )
        val months = AllTimeReport.months(rows)
        assertEquals(3, months.size)
        assertEquals(2027 to 0, months[0].year to months[0].month)
        assertEquals(100L, months[0].total)
        assertEquals(2026 to 11, months[1].year to months[1].month)
        assertEquals(1000L, months[1].total)
        assertEquals(2, months[1].peopleCount)
        assertEquals(500L, months[2].total)
        assertEquals(1600L, AllTimeReport.grandTotal(rows))
    }
}
