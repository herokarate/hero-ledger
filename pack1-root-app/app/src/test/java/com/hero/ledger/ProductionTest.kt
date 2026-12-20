package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.zip.ZipInputStream

/**
 * إنتاج المكن بالوزن (0.1.9): الجوني كيلو، والشيكارة = الكيلو ÷ 30.
 * لا إنتاج أشخاص في الواجهة، والقيم القديمة محفوظة في البيانات.
 */
class ProductionTest {

    private fun ts(year: Int, month: Int, day: Int, hour: Int): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month - 1, day, hour, 0, 0)
        }.timeInMillis

    private fun docXml(bytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    return zip.readBytes().toString(Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        return ""
    }

    // ---------- تحويل الشيكارة ----------

    @Test
    fun sacks_conversion() {
        assertEquals(25.0, ProductionMath.sacks(750.0, 30.0), 0.001)
        assertEquals(100.0, ProductionMath.sacks(3000.0, 30.0), 0.001)
        assertEquals(0.0, ProductionMath.sacks(0.0, 30.0), 0.001)
        assertEquals(30.0, ProductionMath.sacks(750.0, 25.0), 0.001)
        assertEquals(15.0, ProductionMath.sacks(750.0, 50.0), 0.001)
        assertEquals("750 كيلو = 25 شيكارة = 1 جوني", ProductionMath.summaryText(750.0, 30.0))
        assertEquals(
            "3,000 كيلو = 100 شيكارة = 4 جوني", ProductionMath.summaryText(3000.0, 30.0)
        )
        assertEquals("0 كيلو = 0 شيكارة = 0 جوني", ProductionMath.summaryText(0.0, 30.0))
    }

    // ---------- محلّل كلام الإنتاج ----------

    @Test
    fun parser_machinePhrases() {
        val r1 = ProductionParser.parse("مكنة واحد 750")
        assertEquals(listOf(ParsedProduction("مكنة 1", 750.0)), r1.entries)

        val r2 = ProductionParser.parse("مكنة اتنين سبعمية وخمسين كيلو")
        assertEquals(listOf(ParsedProduction("مكنة 2", 750.0)), r2.entries)

        val r3 = ProductionParser.parse("عملنا 750", defaultMachine = "مكنة 2")
        assertEquals(listOf(ParsedProduction("مكنة 2", 750.0)), r3.entries)

        val r4 = ProductionParser.parse("مكنة واحد 750، مكنة اتنين 800 كيلو")
        assertEquals(2, r4.entries.size)
        assertEquals(ParsedProduction("مكنة 1", 750.0), r4.entries[0])
        assertEquals(ParsedProduction("مكنة 2", 800.0), r4.entries[1])

        assertTrue(ProductionParser.looksLikeProduction("مكنة واحد 750"))
        assertFalse(ProductionParser.looksLikeProduction("أحمد عادل خد خمسمية جنيه"))
    }

    @Test
    fun parser_expenseSpeechNoPersonProduction() {
        val result = TranscriptParser.parse("أحمد عادل عمل خمسين قطعة")
        assertTrue(result.entries.none { it.production > 0 })
        assertTrue(result.leftovers.isNotEmpty() || result.entries.isEmpty())
        assertEquals(
            listOf(ParsedEntry("أحمد عادل", 0, 0)),
            TranscriptParser.parse("أحمد عادل").entries
        )
        assertEquals(
            listOf(ParsedEntry("أحمد", 0, 0)),
            TranscriptParser.parse("أحمد خد").entries
        )
    }

    // ---------- مجاميع كل مكنة والفترات ----------

    @Test
    fun perMachine_periodTotals() {
        val sat = ts(2026, 12, 19, 7)
        val sun = ts(2026, 12, 20, 7)
        val nextMonth = ts(2027, 1, 5, 7)
        val production = listOf(
            ProductionEntry(1, "مكنة 1", 750.0, sat),
            ProductionEntry(2, "مكنة 1", 750.0, sat + 3_600_000),
            ProductionEntry(3, "مكنة 2", 750.0, sat + 7_200_000),
            ProductionEntry(4, "مكنة 2", 750.0, sun),
            ProductionEntry(5, "مكنة 1", 750.0, nextMonth)
        )
        val day = ProductionMath.onDay(production, sat)
        assertEquals(2250.0, ProductionMath.totalKg(day), 0.001)
        assertEquals(
            75.0, ProductionMath.sacks(ProductionMath.totalKg(day), 30.0), 0.001
        )
        val perMachine = ProductionMath.perMachine(day)
        assertEquals(1500.0, perMachine.first { it.machine == "مكنة 1" }.kg, 0.001)
        assertEquals(750.0, perMachine.first { it.machine == "مكنة 2" }.kg, 0.001)
        val week = ProductionMath.inWeek(production, WeekReport.weekStart(sat))
        assertEquals(3000.0, ProductionMath.totalKg(week), 0.001)
        val month = ProductionMath.inMonth(production, 2026, 11)
        assertEquals(3000.0, ProductionMath.totalKg(month), 0.001)
    }

    // ---------- اسأل ----------

    @Test
    fun ask_machineQuestions() {
        val known = listOf("أحمد عادل", "محمد مصطفى")
        val machines = listOf("مكنة 1", "مكنة 2")

        val q1 = QueryParser.parse(
            "مكنة واحد عملت كام شيكارة الأسبوع ده؟", known, machines
        )
        assertEquals(QueryMetric.PRODUCTION, q1.metric)
        assertEquals(QueryIntent.GRAND_TOTAL, q1.intent)
        assertEquals("مكنة 1", q1.matchedMachine)
        assertEquals(QueryPeriod.WEEK, q1.period)

        val q2 = QueryParser.parse("إنتاج النهاردة كام؟", known, machines)
        assertEquals(QueryMetric.PRODUCTION, q2.metric)
        assertEquals(null, q2.matchedMachine)
        assertEquals(QueryPeriod.TODAY, q2.period)

        val q3 = QueryParser.parse("مين عمل أكتر إنتاج الشهر ده؟", known, machines)
        assertEquals(QueryMetric.PRODUCTION, q3.metric)
        assertEquals(QueryIntent.TOP_PERSON, q3.intent)

        val q4 = QueryParser.parse("أحمد عادل خد كام الشهر ده؟", known, machines)
        assertEquals(QueryMetric.EXPENSES, q4.metric)

        assertEquals(
            SearchVoice.Kind.QUESTION,
            SearchVoice.classify("مكنة واحد عملت كام شيكارة الأسبوع ده").kind
        )
        assertEquals(
            SearchVoice.Kind.QUESTION,
            SearchVoice.classify("إنتاج النهاردة كام").kind
        )
    }

    // ---------- المشاركة: مصاريف + إنتاج دايماً مع بعض ----------

    @Test
    fun share_alwaysIncludesProductionEvenZero() {
        val sat = ts(2026, 12, 19, 7)
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, sat, production = 50),
            Entry(2, "محمد مصطفى", 1000, sat + 60_000)
        )
        val zeroText = TextShareFormatter.format(
            ReportSettings(), "يوم الاختبار", sat, rows,
            productionEntries = emptyList(), divisor = 30.0,
            productionLabel = "إنتاج اليوم"
        )
        assertTrue(zeroText.contains("إنتاج اليوم: 0 كيلو = 0 شيكارة"))
        assertFalse(zeroText.contains("50 قطعة"))

        val production = listOf(
            ProductionEntry(1, "مكنة 1", 750.0, sat),
            ProductionEntry(2, "مكنة 1", 750.0, sat + 3_600_000),
            ProductionEntry(3, "مكنة 2", 750.0, sat + 7_200_000),
            ProductionEntry(4, "مكنة 2", 750.0, sat + 10_800_000)
        )
        val text = TextShareFormatter.format(
            ReportSettings(), "يوم الاختبار", sat, rows,
            productionEntries = production, divisor = 30.0,
            productionLabel = "إنتاج اليوم"
        )
        assertTrue(text.contains("إنتاج اليوم: 3,000 كيلو = 100 شيكارة"))
        assertTrue(text.contains("مكنة 1: 1,500 كيلو = 50 شيكارة"))
        assertTrue(text.contains("مكنة 2: 1,500 كيلو = 50 شيكارة"))
        assertTrue(text.contains("أحمد عادل"))
        assertTrue(text.contains("500 جنيه"))

        val week = WeekReport.weekStart(sat)
        val weekly = WeeklyTextFormatter.consolidated(
            ReportSettings(), week, sat, rows,
            productionEntries = production, divisor = 30.0
        )
        assertTrue(weekly.contains("إنتاج الأسبوع: 3,000 كيلو = 100 شيكارة"))

        val person = WeekReport.persons(rows, week).first { it.name == "أحمد عادل" }
        val personText = WeeklyTextFormatter.person(
            ReportSettings(), week, sat, person,
            productionEntries = production, divisor = 30.0
        )
        assertTrue(personText.contains("إنتاج الأسبوع: 3,000 كيلو = 100 شيكارة"))
        assertFalse(personText.contains("50 قطعة"))

        val personZero = WeeklyTextFormatter.person(
            ReportSettings(), week, sat, person,
            productionEntries = emptyList(), divisor = 30.0
        )
        assertTrue(personZero.contains("إنتاج الأسبوع: 0 كيلو = 0 شيكارة"))
    }

    @Test
    fun docx_includesMachineProductionNoPersonColumn() {
        val sat = ts(2026, 12, 19, 7)
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, sat, production = 50),
            Entry(2, "محمد مصطفى", 1000, sat + 60_000)
        )
        val production = listOf(
            ProductionEntry(1, "مكنة 1", 750.0, sat),
            ProductionEntry(2, "مكنة 2", 750.0, sat + 3_600_000)
        )
        val doc = docXml(
            DocxExporter.build(
                "يوم الاختبار", sat, rows,
                productionEntries = production, divisor = 30.0,
                productionLabel = "إنتاج اليوم"
            )
        )
        assertFalse(doc.contains("الإنتاج (قطعة)"))
        assertTrue(doc.contains("1,500 كيلو = 50 شيكارة"))
        assertTrue(doc.contains("مكنة 1"))
        assertTrue(doc.contains("مكنة 2"))

        val zeroDoc = docXml(
            DocxExporter.build(
                "يوم الاختبار", sat, rows,
                productionEntries = emptyList(), divisor = 30.0,
                productionLabel = "إنتاج اليوم"
            )
        )
        assertTrue(zeroDoc.contains("0 كيلو = 0 شيكارة = 0 جوني"))

        val monthly = docXml(
            DocxExporter.buildMonthlyFile(
                2026, 11, sat, rows,
                allProduction = production, divisor = 30.0
            )
        )
        assertTrue(monthly.contains("1,500 كيلو = 50 شيكارة"))
        assertFalse(monthly.contains("الإنتاج (قطعة)"))

        val week = WeekReport.weekStart(sat)
        val weeklyDoc = docXml(
            DocxExporter.buildWeeklyConsolidated(
                week, sat, rows,
                productionEntries = production, divisor = 30.0
            )
        )
        assertTrue(weeklyDoc.contains("1,500 كيلو = 50 شيكارة"))
    }

    // ---------- النسخة الاحتياطية والترحيل ----------

    @Test
    fun backup_fullIncludesProduction_oldDefaults() {
        // org.json بتاع أندرويد مش بيشتغل في اختبارات JVM (stub)،
        // فبنختبر شكل البيانات والافتراضيات اللي النسخ القديمة بتعتمد عليها:
        // نسخة قديمة من غير إنتاج مكن/مكن/مقسوم ترجع بالافتراضيات.
        val sat = ts(2026, 12, 19, 7)
        val rows = listOf(Entry(1, "أحمد عادل", 500, sat, production = 50))
        val oldStyle = Backup.FullBackup(rows)
        assertTrue(oldStyle.production.isEmpty())
        assertEquals(listOf("مكنة 1", "مكنة 2"), oldStyle.machines)
        assertEquals(30.0, oldStyle.divisor, 0.001)
        assertEquals(50L, oldStyle.entries[0].production)

        val full = Backup.FullBackup(
            rows,
            listOf(ProductionEntry(1, "مكنة 1", 750.0, sat)),
            listOf("مكنة 1", "مكنة 2"), 25.0
        )
        assertEquals(750.0, full.production[0].kg, 0.001)
        assertEquals(25.0, full.divisor, 0.001)
    }

    @Test
    fun migration_v3AddsProductionTableKeepsExpenses() {
        assertEquals(4, LedgerDb.DB_VERSION)
        assertTrue(LedgerDb.MIGRATION_1_2.contains("ADD COLUMN production"))
        assertTrue(LedgerDb.CREATE_PRODUCTION_TABLE.contains("CREATE TABLE"))
        assertTrue(LedgerDb.CREATE_PRODUCTION_TABLE.contains("production_entries"))
        assertFalse(LedgerDb.CREATE_PRODUCTION_TABLE.contains("DROP"))
        assertEquals(0L, Entry(name = "فلان", amount = 500, timestamp = 1).production)
    }

    // ---------- إضافة/إخفاء المكن (0.1.10) ----------

    @Test
    fun machines_nextNameAutoIncrements() {
        assertEquals("مكنة 3", MachineSettings.nextMachineName(
            listOf("مكنة 1", "مكنة 2")))
        assertEquals("مكنة 6", MachineSettings.nextMachineName(
            listOf("مكنة 1", "مكنة 5", "خط التعبئة")))
        assertEquals("مكنة 4", MachineSettings.nextMachineName(
            listOf("مكنة 1", "مكنة 3")))
    }

    @Test
    fun machines_hiddenUnlessEntriesInPeriod() {
        // مكنة 2 مخفية: ما تظهرش في الكروت إلا لو ليها إنتاج في الفترة
        assertEquals(
            listOf("مكنة 1"),
            MachineSettings.visibleMachines(listOf("مكنة 1"), emptyList())
        )
        assertEquals(
            listOf("مكنة 1", "مكنة 2"),
            MachineSettings.visibleMachines(listOf("مكنة 1"), listOf("مكنة 2"))
        )
    }

    @Test
    fun backup_inactiveMachinesDefaultEmpty() {
        val backup = Backup.FullBackup(
            emptyList(), emptyList(),
            listOf("مكنة 1", "مكنة 2", "مكنة 3"), 30.0,
            listOf("مكنة 2")
        )
        assertEquals(listOf("مكنة 2"), backup.inactiveMachines)
        assertTrue(Backup.FullBackup(emptyList()).inactiveMachines.isEmpty())
    }

    // ---------- تسجيل يوم فات (0.1.10) ----------

    @Test
    fun recordDate_yesterdayPhraseSetsDate() {
        val now = ts(2026, 12, 20, 13)
        val (date, rest) = RecordDate.parseLeadingYesterday(
            "امبارح أحمد خد خمسمية", now
        )
        assertEquals(ts(2026, 12, 19, 13), date)
        assertEquals("أحمد خد خمسمية", rest)
        val (date2, rest2) = RecordDate.parseLeadingYesterday(
            "أمس مكنة واحد تمنمية", now
        )
        assertEquals(ts(2026, 12, 19, 13), date2)
        assertEquals("مكنة واحد تمنمية", rest2)
    }

    @Test
    fun recordDate_noPhraseKeepsText() {
        val now = ts(2026, 12, 20, 13)
        val (date, rest) = RecordDate.parseLeadingYesterday(
            "أحمد خد خمسمية امبارح", now
        )
        assertEquals(null, date)
        assertEquals("أحمد خد خمسمية امبارح", rest)
        assertTrue(RecordDate.label(now, now).startsWith("النهاردة"))
        assertTrue(
            RecordDate.label(RecordDate.yesterday(now), now)
                .startsWith("امبارح")
        )
    }
}

class ProductionUnitsTest {
    @org.junit.Test fun sacksInputConvertsToKg() {
        val r = ProductionParser.parse("مكنة تلاتة متين شكارة")
        org.junit.Assert.assertEquals(1, r.entries.size)
        org.junit.Assert.assertEquals("مكنة 3", r.entries[0].machine)
        org.junit.Assert.assertEquals(6000.0, r.entries[0].kg, 0.001)
        org.junit.Assert.assertTrue(r.entries[0].calcNote.contains("6,000"))
        org.junit.Assert.assertEquals(8.0, ProductionMath.joniCount(6000.0), 0.001)
    }
    @org.junit.Test fun joniCountInputConverts() {
        val r = ProductionParser.parse("مكنة واحد أربع جواني")
        org.junit.Assert.assertEquals(3000.0, r.entries[0].kg, 0.001)
        org.junit.Assert.assertEquals(100.0, ProductionMath.sacks(3000.0), 0.001)
    }
    @org.junit.Test fun multiplicationPhrase() {
        val r = ProductionParser.parse("مكنة واحد تمنمية في أربعة")
        org.junit.Assert.assertEquals(3200.0, r.entries[0].kg, 0.001)
        org.junit.Assert.assertTrue(r.entries[0].calcNote.contains("800 × 4 = 3,200"))
    }
    @org.junit.Test fun kgStillWorksAndColor() {
        val r = ProductionParser.parse("مكنة واحد أخضر سبعمية وخمسين")
        org.junit.Assert.assertEquals(750.0, r.entries[0].kg, 0.001)
        org.junit.Assert.assertEquals("أخضر", r.entries[0].color)
    }
    @org.junit.Test fun summaryShowsThreeUnits() {
        org.junit.Assert.assertEquals(
            "6,000 كيلو = 200 شيكارة = 8 جوني", ProductionMath.summaryText(6000.0)
        )
    }
}

class ProductionColorBatchTest {
    @org.junit.Test fun twoColorsSameMachine() {
        val r = ProductionParser.parse("مكنة تلاتة أربع جواني أخضر وجنيتين أسود")
        org.junit.Assert.assertEquals(2, r.entries.size)
        org.junit.Assert.assertEquals("مكنة 3", r.entries[0].machine)
        org.junit.Assert.assertEquals(3000.0, r.entries[0].kg, 0.001)
        org.junit.Assert.assertEquals("أخضر", r.entries[0].color)
        org.junit.Assert.assertEquals(1500.0, r.entries[1].kg, 0.001)
        org.junit.Assert.assertEquals("أسود", r.entries[1].color)
    }
    @org.junit.Test fun sectionShowsColorTotalsAndGrand() {
        val entries = listOf(
            ProductionEntry(1, "مكنة 3", 3000.0, 1, color = "أخضر"),
            ProductionEntry(2, "مكنة 3", 1500.0, 2, color = "أسود")
        )
        val text = ProductionMath.sectionText(entries, 30.0, "إنتاج اليوم")
        org.junit.Assert.assertTrue(text.contains("4,500 كيلو = 150 شيكارة = 6 جوني"))
        org.junit.Assert.assertTrue(text.contains("أخضر: 3,000 كيلو = 100 شيكارة = 4 جوني"))
        org.junit.Assert.assertTrue(text.contains("أسود: 1,500 كيلو = 50 شيكارة = 2 جوني"))
        org.junit.Assert.assertTrue(text.contains("صافي كل لون (من كل المكن)"))
        org.junit.Assert.assertTrue(text.contains("المجموع الكلي: 4,500 كيلو = 150 شيكارة = 6 جوني"))
    }
}

class ProductionColorNetTest {
    @org.junit.Test fun colorNetAcrossAllMachines() {
        val entries = listOf(
            ProductionEntry(1, "مكنة 1", 750.0, 1, color = "أخضر"),
            ProductionEntry(2, "مكنة 2", 750.0, 2, color = "أخضر"),
            ProductionEntry(3, "مكنة 1", 1500.0, 3, color = "أسود"),
            ProductionEntry(4, "مكنة 3", 750.0, 4, color = "أزرق")
        )
        val colors = ProductionMath.perColor(entries).associateBy { it.color }
        org.junit.Assert.assertEquals(1500.0, colors["أخضر"]!!.kg, 0.001)
        org.junit.Assert.assertEquals(1500.0, colors["أسود"]!!.kg, 0.001)
        org.junit.Assert.assertEquals(750.0, colors["أزرق"]!!.kg, 0.001)
        val text = ProductionMath.sectionText(entries, 30.0, "إنتاج اليوم")
        org.junit.Assert.assertTrue(text.contains("صافي كل لون (من كل المكن)"))
        org.junit.Assert.assertTrue(text.contains("أخضر: 1,500 كيلو = 50 شيكارة = 2 جوني"))
        org.junit.Assert.assertTrue(text.contains("المجموع الكلي: 3,750 كيلو = 125 شيكارة = 5 جوني"))
    }
}
