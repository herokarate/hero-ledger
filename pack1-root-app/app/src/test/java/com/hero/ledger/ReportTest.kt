package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReportTest {

    // ---------- توحيد الأسماء ----------

    @Test
    fun nameNormalization_variantsMatch() {
        assertEquals(
            NameNormalizer.normalizeName("أحمد عادل"),
            NameNormalizer.normalizeName("احمد عادل")
        )
        assertEquals(
            NameNormalizer.normalizeName("فاطمة الزهراء"),
            NameNormalizer.normalizeName("فاطمه الزهراء")
        )
        assertEquals(
            NameNormalizer.normalizeName("على حسن"),
            NameNormalizer.normalizeName("علي حسن")
        )
        assertEquals(
            NameNormalizer.normalizeName("مُحمد  مصطفى"),
            NameNormalizer.normalizeName("محمد مصطفى")
        )
    }

    @Test
    fun nameSuggestion_exactVariantAndClose() {
        val known = listOf("أحمد عادل", "محمد مصطفى", "فاطمة حسن")
        assertEquals("أحمد عادل", NameNormalizer.findSuggestion("احمد عادل", known))
        assertEquals("فاطمة حسن", NameNormalizer.findSuggestion("فاطمه حسن", known))
        // اختلاف حرف واحد
        assertEquals("محمد مصطفى", NameNormalizer.findSuggestion("محمد مصطفيي", known))
        // نفس الصياغة بالضبط: لا اقتراح
        assertNull(NameNormalizer.findSuggestion("أحمد عادل", known))
        // شخص مختلف تماماً: لا اقتراح
        assertNull(NameNormalizer.findSuggestion("خالد سمير", known))
    }

    // ---------- كشف التكرار ----------

    @Test
    fun duplicate_existingSameDay_flagged() {
        val existing = listOf(Entry(1, "أحمد عادل", 500, 1000))
        val batch = listOf("احمد عادل" to 500L, "محمد مصطفى" to 500L)
        val flagged = DuplicateChecker.flaggedIndices(batch, existing)
        assertEquals(setOf(0), flagged)
    }

    @Test
    fun duplicate_withinBatch_bothFlagged() {
        val batch = listOf("أحمد عادل" to 500L, "محمد" to 200L, "أحمد عادل" to 500L)
        val flagged = DuplicateChecker.flaggedIndices(batch, emptyList())
        assertEquals(setOf(0, 2), flagged)
    }

    @Test
    fun duplicate_differentAmountOrPerson_notFlagged() {
        val existing = listOf(Entry(1, "أحمد عادل", 500, 1000))
        val batch = listOf("أحمد عادل" to 300L, "محمد مصطفى" to 500L)
        assertTrue(DuplicateChecker.flaggedIndices(batch, existing).isEmpty())
    }

    // ---------- ملخص كل شخص ----------

    @Test
    fun personSummary_totalsSortedDesc_variantsUnified() {
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, 1000),
            Entry(2, "محمد مصطفى", 1000, 2000),
            Entry(3, "احمد عادل", 300, 3000),
            Entry(4, "فلان", 200, 4000)
        )
        val summary = PersonSummary.totals(rows)
        assertEquals(3, summary.size)
        assertEquals("محمد مصطفى", summary[0].name)
        assertEquals(1000L, summary[0].total)
        // أحمد بصياغتين = شخص واحد بإجمالي 800
        assertEquals(800L, summary[1].total)
        assertEquals(2, summary[1].count)
        assertEquals(200L, summary[2].total)
    }

    // ---------- نص الواتساب ----------

    @Test
    fun textShare_formattedWithSummaryAndIdentity() {
        val now = System.currentTimeMillis()
        val settings = ReportSettings(
            title = "كشف مصاريف الموقع",
            supervisor = "أستاذ أحمد",
            site = "موقع التجمع"
        )
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, now),
            Entry(2, "محمد مصطفى", 500, now + 60_000),
            Entry(3, "أحمد عادل", 1000, now + 120_000)
        )
        val text = TextShareFormatter.format(settings, "يوم الاختبار", now, rows)
        assertTrue(text.contains("كشف مصاريف الموقع"))
        assertTrue(text.contains("المشرف: أستاذ أحمد"))
        assertTrue(text.contains("الموقع: موقع التجمع"))
        // كشف يومي: قائمة واحدة الاسم | الحضور | المصاريف، بلا ملخص مكرر
        assertTrue(text.contains("الاسم | الحضور | المصاريف"))
        assertTrue(text.contains("أحمد عادل | ✓ | 1,500 جنيه"))
        assertTrue(text.contains("محمد مصطفى | ✓ | 500 جنيه"))
        assertTrue(text.contains("الحضور: 2"))
        assertTrue(text.contains("إجمالي المصاريف: 2,000 جنيه"))
        assertTrue(!text.contains("ملخص كل شخص"))
        assertTrue(text.contains("الإنتاج: 0 كيلو = 0 شيكارة"))
        // الأسبوع/الشهر (daily=false) يحتفظ بملخص كل شخص
        val period = TextShareFormatter.format(
            settings, "أسبوع الاختبار", now, rows, daily = false
        )
        assertTrue(period.contains("ملخص كل شخص:"))
        assertTrue(period.contains("أحمد عادل: مصاريف 1,500 جنيه"))
    }

    @Test
    fun textShare_singlePerson_noSummaryBlock() {
        val now = System.currentTimeMillis()
        val rows = listOf(Entry(1, "أحمد عادل", 500, now))
        val text = TextShareFormatter.format(ReportSettings(), "النهاردة", now, rows)
        assertTrue(text.contains("كشف مصاريف"))
        assertTrue(text.contains("أحمد عادل | ✓ | 500 جنيه"))
        assertTrue(text.contains("إجمالي المصاريف: 500 جنيه"))
        assertTrue(!text.contains("ملخص كل شخص"))
    }

    // ---------- المبلغ صفر ----------

    @Test
    fun zeroEntry_countsInSummaryAndTotals() {
        val now = System.currentTimeMillis()
        val rows = listOf(
            Entry(1, "أحمد عادل", 0, now),
            Entry(2, "أحمد عادل", 500, now + 60_000),
            Entry(3, "محمد مصطفى", 0, now + 120_000)
        )
        val summary = PersonSummary.totals(rows)
        assertEquals(2, summary.size)
        val ahmed = summary.first { it.name == "أحمد عادل" }
        assertEquals(500L, ahmed.total)
        assertEquals(2, ahmed.count)
        val mohamed = summary.first { it.name == "محمد مصطفى" }
        assertEquals(0L, mohamed.total)
        assertEquals(1, mohamed.count)
        assertEquals(500L, rows.sumOf { it.amount })
        val text = TextShareFormatter.format(ReportSettings(), "النهاردة", now, rows)
        // اليومي: أحمد مرة واحدة بمجموعه، ومحمد صفر حضور
        assertTrue(text.contains("أحمد عادل | ✓ | 500 جنيه"))
        assertTrue(text.contains("محمد مصطفى | ✓ | 0 جنيه"))
        assertTrue(text.contains("الحضور: 2"))
    }

    @Test
    fun zeroEntry_noDuplicateOrLargeWarnings() {
        val now = System.currentTimeMillis()
        val existing = listOf(Entry(1, "أحمد عادل", 0, now))
        val flagged = DuplicateChecker.flaggedIndices(
            listOf("أحمد عادل" to 0L, "أحمد عادل" to 0L), existing
        )
        assertTrue(flagged.isEmpty())
        assertTrue(LargeAmountChecker.check(0, listOf(500, 500, 500)) == null)
        assertTrue(
            LargeAmountChecker.flaggedWarnings(listOf("أحمد عادل" to 0L)) {
                listOf(500, 500, 500)
            }.isEmpty()
        )
    }
}
