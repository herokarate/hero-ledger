package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class GroupingTest {

    private fun ts(year: Int, month1: Int, day: Int, hour: Int, minute: Int = 0): Long {
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(year, month1 - 1, day, hour, minute, 0)
        return cal.timeInMillis
    }

    private fun entry(id: Long, name: String, amount: Long, ts: Long) =
        Entry(id = id, name = name, amount = amount, timestamp = ts)

    // ---------- جداول الأيام ----------

    @Test
    fun sameDayMorningAndEvening_oneTableChronological() {
        // ٧ الصبح و٥ المغرب في نفس اليوم = جدول واحد، الصبح فوق
        val evening = entry(2, "محمد مصطفى", 500, ts(2026, 12, 19, 17))
        val morning = entry(1, "أحمد عادل", 500, ts(2026, 12, 19, 7))
        val tables = DayGrouping.groupByDay(listOf(evening, morning))
        assertEquals(1, tables.size)
        assertEquals(listOf("أحمد عادل", "محمد مصطفى"), tables[0].entries.map { it.name })
        assertEquals(1000L, tables[0].total)
        assertEquals(Format.startOfDay(ts(2026, 12, 19, 7)), tables[0].dayStart)
    }

    @Test
    fun nextDayOpensNewTable_daysDescending() {
        val tables = DayGrouping.groupByDay(
            listOf(
                entry(1, "أحمد عادل", 500, ts(2026, 12, 19, 23, 59)),
                entry(2, "محمد مصطفى", 700, ts(2026, 12, 20, 0, 1)),
                entry(3, "فلان", 300, ts(2026, 12, 18, 10))
            )
        )
        assertEquals(3, tables.size)
        // الأحدث يوماً أولاً
        assertEquals(Format.startOfDay(ts(2026, 12, 20, 0)), tables[0].dayStart)
        assertEquals(Format.startOfDay(ts(2026, 12, 19, 0)), tables[1].dayStart)
        assertEquals(Format.startOfDay(ts(2026, 12, 18, 0)), tables[2].dayStart)
        assertEquals(700L, tables[0].total)
    }

    @Test
    fun dayTableTotal_sumsOnlyThatDay() {
        val tables = DayGrouping.groupByDay(
            listOf(
                entry(1, "أ", 100, ts(2026, 12, 19, 7)),
                entry(2, "ب", 250, ts(2026, 12, 19, 17)),
                entry(3, "ج", 999, ts(2026, 12, 20, 7))
            )
        )
        assertEquals(999L, tables[0].total)
        assertEquals(350L, tables[1].total)
        assertTrue(DayGrouping.groupByDay(emptyList()).isEmpty())
    }

    // ---------- كشف الشهر ----------

    @Test
    fun monthBoundaries_firstAndLastDayIn_otherMonthsOut() {
        val all = listOf(
            entry(1, "آخر يوم نوفمبر", 100, ts(2026, 11, 30, 23, 59)),
            entry(2, "أول ديسمبر", 200, ts(2026, 12, 1, 0, 0)),
            entry(3, "نص ديسمبر", 300, ts(2026, 12, 15, 12)),
            entry(4, "آخر ديسمبر", 400, ts(2026, 12, 31, 23, 59)),
            entry(5, "أول يناير", 500, ts(2027, 1, 1, 0, 0))
        )
        val december = MonthReport.entriesInMonth(all, 2026, 11) // month 0-based: 11 = ديسمبر
        assertEquals(listOf(2L, 3L, 4L), december.map { it.id })
        assertEquals(900L, MonthReport.grandTotal(december))
    }

    @Test
    fun monthReport_chronologicalAndPersonSummary() {
        val all = listOf(
            entry(3, "أحمد عادل", 500, ts(2026, 12, 20, 17)),
            entry(1, "أحمد عادل", 500, ts(2026, 12, 2, 7)),
            entry(2, "محمد مصطفى", 1000, ts(2026, 12, 10, 9))
        )
        val month = MonthReport.entriesInMonth(all, 2026, 11)
        assertEquals(listOf(1L, 2L, 3L), month.map { it.id })
        assertEquals(2000L, MonthReport.grandTotal(month))
        val summary = PersonSummary.totals(month)
        // تعادل في المجموع: الترتيب بالأبجدية بعد المجموع
        assertEquals(2, summary.size)
        assertEquals(1000L, summary[0].total)
        val ahmed = summary.first { it.name == "أحمد عادل" }
        assertEquals(1000L, ahmed.total)
        assertEquals(2, ahmed.count)
    }

    @Test
    fun availableMonths_currentAlwaysIncluded_descending() {
        val now = ts(2026, 12, 19, 12)
        val months = MonthReport.availableMonths(
            listOf(
                entry(1, "أ", 100, ts(2026, 10, 5, 9)),
                entry(2, "ب", 100, ts(2026, 11, 5, 9))
            ),
            now
        )
        assertEquals(listOf(2026 to 11, 2026 to 10, 2026 to 9), months)
        // من غير أي بيانات: الشهر الحالي موجود
        assertEquals(listOf(2026 to 11), MonthReport.availableMonths(emptyList(), now))
        assertTrue(MonthReport.isCurrentMonth(2026, 11, now))
    }

    @Test
    fun monthDocx_containsTitleGrandTotalAndSummary() {
        val rows = listOf(
            entry(1, "أحمد عادل", 500, ts(2026, 12, 2, 7)),
            entry(2, "محمد مصطفى", 500, ts(2026, 12, 19, 17)),
            entry(3, "أحمد عادل", 1000, ts(2026, 12, 31, 9))
        )
        val bytes = DocxExporter.build(
            "كشف مصاريف شهر ديسمبر 2026",
            ts(2026, 12, 31, 20),
            rows,
            ReportSettings(title = "كشف مصاريف شهر ديسمبر 2026"),
            totalLabel = "المجموع الكلي للشهر"
        )
        val xml = unzipDocumentXml(bytes)
        assertTrue(xml.contains("كشف مصاريف شهر ديسمبر 2026"))
        assertTrue(xml.contains("المجموع الكلي للشهر"))
        assertTrue(xml.contains("2,000"))
        assertTrue(xml.contains("أحمد عادل"))
        assertTrue(xml.contains("ملخص كل شخص"))
    }

    private fun unzipDocumentXml(bytes: ByteArray): String {
        java.util.zip.ZipInputStream(bytes.inputStream()).use { zip ->
            var e = zip.nextEntry
            while (e != null) {
                if (e.name == "word/document.xml") return zip.readBytes().toString(Charsets.UTF_8)
                e = zip.nextEntry
            }
        }
        throw AssertionError("word/document.xml not found")
    }
}

class PersonDayGroupingTest {
    @org.junit.Test fun samePersonSameDayOneRow() {
        val morning = java.util.Calendar.getInstance().apply {
            set(2026, 11, 20, 8, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val evening = morning + 9 * 60 * 60 * 1000L
        val rows = PersonDayGrouping.group(
            listOf(
                Entry(1, "أحمد عادل", 500, morning),
                Entry(2, "محمد مصطفى", 300, morning + 1000),
                Entry(3, "أحمد عادل", 200, evening)
            )
        )
        org.junit.Assert.assertEquals(2, rows.size)
        org.junit.Assert.assertEquals("أحمد عادل", rows[0].name)
        org.junit.Assert.assertEquals(700L, rows[0].total)
        org.junit.Assert.assertEquals(2, rows[0].entries.size)
    }
    @org.junit.Test fun differentDaysSeparateRows() {
        val day = java.util.Calendar.getInstance().apply {
            set(2026, 11, 20, 8, 0, 0); set(java.util.Calendar.MILLISECOND, 0)
        }.timeInMillis
        val rows = PersonDayGrouping.group(
            listOf(
                Entry(1, "أحمد عادل", 500, day),
                Entry(2, "أحمد عادل", 200, day + 24 * 60 * 60 * 1000L)
            )
        )
        org.junit.Assert.assertEquals(2, rows.size)
    }
}
