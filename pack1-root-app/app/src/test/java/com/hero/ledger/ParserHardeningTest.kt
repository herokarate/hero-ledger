package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserHardeningTest {
    @Test fun ahmedExactExample() {
        val r = ProductionParser.parse("مكنة رقم تلاتة عملت ألف وخمسمية")
        assertEquals(1, r.entries.size)
        assertEquals("مكنة 3", r.entries[0].machine)
        assertEquals(1500.0, r.entries[0].kg, 0.001)
        assertTrue(r.leftovers.isEmpty())
    }
    @Test fun machineVariants() {
        assertEquals("مكنة 3", ProductionParser.parse("مكنة 3 عملت 750").entries[0].machine)
        assertEquals("مكنة 3", ProductionParser.parse("المكنة التالتة طلعت سبعمية وخمسين").entries[0].machine)
        assertEquals(750.0, ProductionParser.parse("المكنة التالتة طلعت سبعمية وخمسين").entries[0].kg, 0.001)
        assertEquals("مكنة 3", ProductionParser.parse("مكنة نمرة ٣ عملت متين شكارة").entries[0].machine)
        assertEquals(6000.0, ProductionParser.parse("مكنة نمرة ٣ عملت متين شكارة").entries[0].kg, 0.001)
    }
    @Test fun compoundsAndFillers() {
        assertEquals(3000.0, ProductionParser.parse("مكنة واحد عملت تلات تلاف يعني كده").entries[0].kg, 0.001)
        assertEquals(1500.0, ProductionParser.parse("مكنة اتنين برضو ألف وخمسمية كيلو").entries[0].kg, 0.001)
    }
    @Test fun mixedBatchNoCommas() {
        val r = ProductionParser.parse(
            "مكنة واحد أخضر تمنمية في أربعة مكنة اتنين متين شكارة أسود مكنة تلاتة أربع جواني"
        )
        assertEquals(3, r.entries.size)
        assertEquals(3200.0, r.entries[0].kg, 0.001)
        assertEquals("أخضر", r.entries[0].color)
        assertEquals(6000.0, r.entries[1].kg, 0.001)
        assertEquals("أسود", r.entries[1].color)
        assertEquals(3000.0, r.entries[2].kg, 0.001)
    }
    @Test fun unclearFragmentNotDropped() {
        val r = ProductionParser.parse("مكنة واحد كلام غريب")
        assertTrue(r.leftovers.isNotEmpty())
    }
    @Test fun expensesRobust() {
        val r = TranscriptParser.parse("أحمد عادل خد ألف وخمسمية جنيه محمد مصطفى استلم 500 فلان أخد متين")
        assertEquals(3, r.entries.size)
        assertEquals(1500L, r.entries[0].amount)
        assertEquals(500L, r.entries[1].amount)
        assertEquals(200L, r.entries[2].amount)
    }
    @Test fun parseIsFast() {
        val text = (1..50).joinToString(" ") { "مكنة واحد عملت سبعمية وخمسين" }
        val start = System.nanoTime()
        val r = ProductionParser.parse(text)
        val ms = (System.nanoTime() - start) / 1_000_000
        assertEquals(50, r.entries.size)
        assertTrue("parse took ${ms}ms", ms < 1000)
    }
}

class NicknameParserTest {
    @org.junit.Test fun nicknameToday() {
        val r = TranscriptParser.parse("بطيخة خد النهاردة خمسمية جنيه")
        org.junit.Assert.assertEquals(1, r.entries.size)
        org.junit.Assert.assertEquals("بطيخة", r.entries[0].name)
        org.junit.Assert.assertEquals(500L, r.entries[0].amount)
    }
    @org.junit.Test fun gotHisMoneyNoAmount() {
        val r = TranscriptParser.parse("بطيخة حصل على ماله النهاردة")
        org.junit.Assert.assertEquals(1, r.entries.size)
        org.junit.Assert.assertEquals("بطيخة", r.entries[0].name)
        org.junit.Assert.assertEquals(0L, r.entries[0].amount)
    }
    @org.junit.Test fun verbVariants() {
        org.junit.Assert.assertEquals(500L,
            TranscriptParser.parse("بطيخة حصل على خمسمية").entries[0].amount)
        org.junit.Assert.assertEquals(500L,
            TranscriptParser.parse("بطيخة اتصرف له خمسمية جنيه").entries[0].amount)
        org.junit.Assert.assertEquals(500L,
            TranscriptParser.parse("بطيخة قبض خمسمية").entries[0].amount)
    }
    @org.junit.Test fun amountFirst() {
        val r = TranscriptParser.parse("خمسمية جنيه لبطيخة")
        org.junit.Assert.assertEquals("بطيخة", r.entries[0].name)
        org.junit.Assert.assertEquals(500L, r.entries[0].amount)
    }
    @org.junit.Test fun yesterdayAnywhere() {
        val (date, clean) = RecordDate.parseAnywhereYesterday("بطيخة خد امبارح خمسمية")
        org.junit.Assert.assertTrue(date != null)
        org.junit.Assert.assertEquals("بطيخة خد خمسمية", clean)
    }
    @org.junit.Test fun knownNameCanonical() {
        val r = TranscriptParser.parse("بطيخه خد خمسمية", knownNames = listOf("بطيخة"))
        org.junit.Assert.assertEquals("بطيخة", r.entries[0].name)
    }
}

class VoiceCommandsTest {
    @org.junit.Test fun convertVariants() {
        org.junit.Assert.assertEquals(VoiceCommands.Command.CONVERT,
            VoiceCommands.detect("حوّل لجدول").command)
        org.junit.Assert.assertEquals(VoiceCommands.Command.CONVERT,
            VoiceCommands.detect("أحمد خد خمسمية خلصت كلام").command)
        org.junit.Assert.assertEquals("أحمد خد خمسمية",
            VoiceCommands.detect("أحمد خد خمسمية خلصت كلام").cleanText)
        org.junit.Assert.assertEquals(VoiceCommands.Command.CONVERT,
            VoiceCommands.detect("خلاص كده").command)
    }
    @org.junit.Test fun saveVariants() {
        org.junit.Assert.assertEquals(VoiceCommands.Command.SAVE,
            VoiceCommands.detect("احفظ").command)
        org.junit.Assert.assertEquals("مكنة واحد 750",
            VoiceCommands.detect("مكنة واحد 750 احفظ").cleanText)
    }
    @org.junit.Test fun noCommandInNormalSpeech() {
        org.junit.Assert.assertEquals(null,
            VoiceCommands.detect("أحمد عادل خد خمسمية جنيه").command)
    }
}

class DictationSegmentationTest {
    private fun pairs(text: String, known: List<String> = emptyList()) =
        TranscriptParser.parse(text, knownNames = known).entries
            .map { it.name to it.amount }

    @org.junit.Test fun nameNumberBatchOneGo() {
        org.junit.Assert.assertEquals(
            listOf("أحمد" to 500L, "بطيخة" to 500L, "زريف" to 500L),
            pairs("أحمد خد خمسمية وبطيخة خمسمية وزريف خمسمية")
        )
    }
    @org.junit.Test fun verbsOptional() {
        org.junit.Assert.assertEquals(
            listOf("أحمد" to 500L, "بطيخة" to 500L, "زريف" to 500L),
            pairs("أحمد خمسمية بطيخة خمسمية زريف خمسمية")
        )
    }
    @org.junit.Test fun nameWithoutNumberIsZeroAttendance() {
        org.junit.Assert.assertEquals(
            listOf("أحمد" to 500L, "بطيخة" to 0L, "زريف" to 200L),
            pairs("أحمد خمسمية وبطيخة وزريف متين")
        )
    }
    @org.junit.Test fun trailingNamesZero() {
        org.junit.Assert.assertEquals(
            listOf("أحمد" to 500L, "بطيخة" to 0L, "زريف" to 0L),
            pairs("أحمد خمسمية وبطيخة وزريف")
        )
    }
    @org.junit.Test fun multiwordKnownNameAnchoring() {
        org.junit.Assert.assertEquals(
            listOf("أحمد عادل" to 500L, "محمد مصطفى" to 0L, "بطيخة" to 200L),
            pairs(
                "أحمد عادل خمسمية ومحمد مصطفى وبطيخة متين",
                known = listOf("أحمد عادل", "محمد مصطفى", "بطيخة")
            )
        )
    }
    @org.junit.Test fun wawOriginalNameNotSplit() {
        org.junit.Assert.assertEquals(
            listOf("وليد" to 500L, "وجيه" to 200L),
            pairs("وليد خمسمية ووجيه متين")
        )
    }
    @org.junit.Test fun digitsAndWordsMixed() {
        org.junit.Assert.assertEquals(
            listOf("أحمد" to 500L, "بطيخة" to 0L, "زريف" to 200L),
            pairs("أحمد 500 وبطيخة وزريف 200")
        )
    }
}

class ZeroAttendanceSummaryTest {
    @org.junit.Test fun summaryOnlyPositiveMainTableEveryone() {
        val rows = listOf(
            Entry(1, "أحمد", 500, 1000),
            Entry(2, "بطيخة", 0, 2000),
            Entry(3, "زريف", 200, 3000)
        )
        val summary = PersonSummary.summaryTotals(rows)
        org.junit.Assert.assertEquals(listOf("أحمد", "زريف"), summary.map { it.name })
        val text = TextShareFormatter.format(
            ReportSettings(), "يوم", 4000, rows
        )
        // كشف يومي: قائمة واحدة، بطيخة بصفر مرة واحدة، حضور وإجمالي، بلا ملخص
        org.junit.Assert.assertEquals(1, text.split("بطيخة").size - 1)
        org.junit.Assert.assertTrue(text.contains("الحضور: 3"))
        org.junit.Assert.assertTrue(text.contains("إجمالي المصاريف:"))
        org.junit.Assert.assertFalse(text.contains("ملخص كل شخص"))
    }
    @org.junit.Test fun weekSummaryOnlyPositive() {
        val weekStart = WeekReport.weekStart(1_700_000_000_000L)
        val rows = listOf(
            Entry(1, "أحمد", 500, weekStart + 1000),
            Entry(2, "بطيخة", 0, weekStart + 2000)
        )
        val persons = WeekReport.persons(rows, weekStart, onlyPositive = true)
        org.junit.Assert.assertEquals(listOf("أحمد"), persons.map { it.name })
        // من غير الفلتر الحضور موجود
        org.junit.Assert.assertEquals(
            2, WeekReport.persons(rows, weekStart).size
        )
    }
}
