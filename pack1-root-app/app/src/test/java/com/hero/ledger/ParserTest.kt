package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ParserTest {

    private fun entries(text: String) = TranscriptParser.parse(text).entries
    private fun amounts(text: String) = entries(text).map { it.amount }

    // ---------- المثال الأساسي من أحمد ----------

    @Test
    fun ahmedExample_threeEntries() {
        val result = TranscriptParser.parse(
            "أحمد عادل خد خمسمية جنيه محمد مصطفى خد خمسمية فلان خد ألف"
        )
        assertEquals(3, result.entries.size)
        assertEquals(ParsedEntry("أحمد عادل", 500), result.entries[0])
        assertEquals(ParsedEntry("محمد مصطفى", 500), result.entries[1])
        assertEquals(ParsedEntry("فلان", 1000), result.entries[2])
        assertTrue(result.leftovers.isEmpty())
    }

    @Test
    fun ahmedExample_withPunctuationAndNewlines() {
        val result = TranscriptParser.parse(
            "أحمد عادل خد خمسمية جنيه، محمد مصطفى خد خمسمية.\nفلان خد ألف"
        )
        assertEquals(3, result.entries.size)
        assertEquals(listOf(500L, 500L, 1000L), result.entries.map { it.amount })
        assertEquals("محمد مصطفى", result.entries[1].name)
    }

    @Test
    fun keyboardDictation_punctuatedLines() {
        val result = TranscriptParser.parse(
            "أحمد عادل خد خمسمية جنيه.\nمحمد مصطفى خد خمسمية جنيه.\nفلان خد ألف جنيه."
        )
        assertEquals(3, result.entries.size)
        assertEquals(listOf(500L, 500L, 1000L), result.entries.map { it.amount })
        assertTrue(result.leftovers.isEmpty())
    }

    @Test
    fun keyboardDictation_commasAndDigits() {
        val result = TranscriptParser.parse(
            "أحمد عادل خد 500 جنيه, محمد مصطفى خد 1,000 جنيه; فلان خد 250"
        )
        assertEquals(listOf(500L, 1000L, 250L), result.entries.map { it.amount })
    }

    // ---------- الأرقام بالكلمات ----------

    @Test
    fun unitsAndTeensAndTens() {
        assertEquals(listOf(5L), amounts("فلان خد خمسة جنيه"))
        assertEquals(listOf(10L), amounts("فلان خد عشرة"))
        assertEquals(listOf(11L), amounts("فلان خد حداشر"))
        assertEquals(listOf(15L), amounts("فلان خد خمستاشر"))
        assertEquals(listOf(19L), amounts("فلان خد تسعتاشر"))
        assertEquals(listOf(20L), amounts("فلان خد عشرين"))
        assertEquals(listOf(90L), amounts("فلان خد تسعين"))
        assertEquals(listOf(25L), amounts("فلان خد خمسة وعشرين"))
        assertEquals(listOf(99L), amounts("فلان خد تسعة وتسعين"))
    }

    @Test
    fun hundreds_allForms() {
        assertEquals(listOf(100L), amounts("فلان خد مية"))
        assertEquals(listOf(100L), amounts("فلان خد مائة جنيه"))
        assertEquals(listOf(200L), amounts("فلان خد ميتين"))
        assertEquals(listOf(300L), amounts("فلان خد تلتمية"))
        assertEquals(listOf(300L), amounts("فلان خد ثلاثمية"))
        assertEquals(listOf(300L), amounts("فلان خد تلات مية"))
        assertEquals(listOf(400L), amounts("فلان خد ربعمية"))
        assertEquals(listOf(500L), amounts("فلان خد خمسمية"))
        assertEquals(listOf(600L), amounts("فلان خد ستمية"))
        assertEquals(listOf(700L), amounts("فلان خد سبعمية"))
        assertEquals(listOf(800L), amounts("فلان خد تمنمية"))
        assertEquals(listOf(900L), amounts("فلان خد تسعمية"))
        assertEquals(listOf(150L), amounts("فلان خد مية وخمسين"))
        assertEquals(listOf(550L), amounts("فلان خد خمسمية وخمسين"))
        assertEquals(listOf(375L), amounts("فلان خد تلتمية وخمسة وسبعين"))
    }

    @Test
    fun thousands_allForms() {
        assertEquals(listOf(1000L), amounts("فلان خد ألف"))
        assertEquals(listOf(1000L), amounts("فلان خد الف جنيه"))
        assertEquals(listOf(2000L), amounts("فلان خد ألفين"))
        assertEquals(listOf(3000L), amounts("فلان خد تلات آلاف"))
        assertEquals(listOf(3000L), amounts("فلان خد تلاتة آلاف"))
        assertEquals(listOf(5000L), amounts("فلان خد خمسة آلاف"))
        assertEquals(listOf(10000L), amounts("فلان خد عشرة آلاف"))
        assertEquals(listOf(11000L), amounts("فلان خد حداشر ألف"))
        assertEquals(listOf(25000L), amounts("فلان خد خمسة وعشرين ألف"))
        assertEquals(listOf(100000L), amounts("فلان خد مية ألف"))
        assertEquals(listOf(500000L), amounts("فلان خد خمسمية ألف"))
    }

    @Test
    fun compounds() {
        assertEquals(listOf(1500L), amounts("فلان خد ألف وخمسمية"))
        assertEquals(listOf(2300L), amounts("فلان خد ألفين وتلتمية"))
        assertEquals(listOf(5500L), amounts("فلان خد خمسة آلاف وخمسمية"))
        assertEquals(listOf(3225L), amounts("فلان خد تلاتة آلاف وميتين وخمسة وعشرين"))
        assertEquals(listOf(1250L), amounts("فلان خد ألف وميتين وخمسين"))
        assertEquals(listOf(1075L), amounts("فلان خد ألف وخمسة وسبعين"))
    }

    @Test
    fun digits_westernAndArabicIndic() {
        assertEquals(listOf(500L), amounts("فلان خد 500 جنيه"))
        assertEquals(listOf(500L), amounts("فلان خد ٥٠٠ جنيه"))
        assertEquals(listOf(1500L), amounts("فلان خد 1500"))
        assertEquals(listOf(5000L), amounts("فلان خد 5 آلاف"))
        assertEquals(listOf(500L), amounts("فلان خد 500جنيه"))
    }

    // ---------- الأفعال والحشو ----------

    @Test
    fun verbVariants() {
        assertEquals(listOf(500L), amounts("أحمد أخد خمسمية"))
        assertEquals(listOf(500L), amounts("أحمد اخد خمسمية"))
        assertEquals(listOf(500L), amounts("أحمد استلم خمسمية"))
        assertEquals(listOf(500L), amounts("أحمد قبض خمسمية"))
        assertEquals(listOf(500L), amounts("سارة خدت خمسمية"))
        assertEquals(listOf(500L), amounts("أحمد خد مبلغ خمسمية جنيه"))
    }

    @Test
    fun fillersAndConnectors() {
        val result = TranscriptParser.parse(
            "النهاردة أحمد عادل خد خمسمية جنيه وبعدين محمد مصطفى خد ألف وفلان خد ميتين"
        )
        assertEquals(3, result.entries.size)
        assertEquals("أحمد عادل", result.entries[0].name)
        assertEquals("محمد مصطفى", result.entries[1].name)
        assertEquals("فلان", result.entries[2].name)
        assertEquals(listOf(500L, 1000L, 200L), result.entries.map { it.amount })
    }

    @Test
    fun wawAttachedToName() {
        val result = TranscriptParser.parse("أحمد خد خمسمية ومحمد مصطفى خد ألف")
        assertEquals(2, result.entries.size)
        assertEquals("محمد مصطفى", result.entries[1].name)
    }

    @Test
    fun wawNamePreserved() {
        val result = TranscriptParser.parse("وليد حسن خد خمسمية")
        assertEquals("وليد حسن", result.entries[0].name)
        assertEquals(500L, result.entries[0].amount)
    }

    @Test
    fun noVerb_nameThenAmount() {
        val result = TranscriptParser.parse("أحمد عادل خمسمية محمد مصطفى ألف")
        assertEquals(2, result.entries.size)
        assertEquals(ParsedEntry("أحمد عادل", 500), result.entries[0])
        assertEquals(ParsedEntry("محمد مصطفى", 1000), result.entries[1])
    }

    @Test
    fun longName_fourWords() {
        val result = TranscriptParser.parse("محمد أحمد علي حسن خد ألف")
        assertEquals("محمد أحمد علي حسن", result.entries[0].name)
        assertEquals(1000L, result.entries[0].amount)
    }

    // ---------- ما لم يُفهم لا يضيع ----------

    @Test
    fun leftover_surfacedNotDropped() {
        val result = TranscriptParser.parse("أحمد عادل خد خمسمية وكلام مش مفهوم خالص هنا")
        assertEquals(1, result.entries.size)
        assertEquals(500L, result.entries[0].amount)
        assertTrue(result.leftovers.isNotEmpty())
        assertTrue(result.leftovers.joinToString(" ").contains("مش مفهوم"))
    }

    @Test
    fun verbWithoutAmount_defaultsToZero() {
        val result = TranscriptParser.parse("أحمد عادل خد")
        assertEquals(listOf(ParsedEntry("أحمد عادل", 0)), result.entries)
        assertTrue(result.leftovers.isEmpty())
    }

    @Test
    fun nameOnly_defaultsToZero() {
        val result = TranscriptParser.parse("أحمد عادل")
        assertEquals(listOf(ParsedEntry("أحمد عادل", 0)), result.entries)
    }

    @Test
    fun nameOnly_mixedBatch_doesNotSwallowNextName() {
        val result = TranscriptParser.parse("أحمد عادل، محمد خد خمسمية")
        assertEquals(
            listOf(ParsedEntry("أحمد عادل", 0), ParsedEntry("محمد", 500)),
            result.entries
        )
        val lines = TranscriptParser.parse("أحمد عادل\nمحمد مصطفى خد ألف")
        assertEquals(ParsedEntry("أحمد عادل", 0), lines.entries[0])
        assertEquals(ParsedEntry("محمد مصطفى", 1000), lines.entries[1])
    }

    @Test
    fun emptyAndFillerOnly() {
        assertTrue(TranscriptParser.parse("").entries.isEmpty())
        assertTrue(TranscriptParser.parse("النهاردة وبعدين").entries.isEmpty())
    }

    @Test
    fun manyEntries_oneUtterance() {
        val result = TranscriptParser.parse(
            "أحمد خد مية محمد خد ميتين علي خد تلتمية حسن خد ربعمية " +
                "خالد خد خمسمية سامي خد ستمية كريم خد سبعمية عمر خد ألف"
        )
        assertEquals(8, result.entries.size)
        assertEquals(
            listOf(100L, 200L, 300L, 400L, 500L, 600L, 700L, 1000L),
            result.entries.map { it.amount }
        )
        assertEquals(3800L, result.entries.sumOf { it.amount })
    }

    // ---------- المبلغ صفر مسموح ----------

    @Test
    fun zero_wordAndDigits() {
        assertEquals(listOf(0L), amounts("أحمد خد صفر"))
        assertEquals(listOf(0L), amounts("أحمد خد صفر جنيه"))
        assertEquals(listOf(0L), amounts("أحمد خد 0"))
        assertEquals(listOf(0L), amounts("أحمد خد ٠ جنيه"))
    }

    @Test
    fun zero_mixedBatch() {
        val result = entries("أحمد عادل خد صفر محمد مصطفى خد خمسمية فلان خد 0")
        assertEquals(3, result.size)
        assertEquals(listOf(0L, 500L, 0L), result.map { it.amount })
        assertEquals(500L, result.sumOf { it.amount })
    }

    @Test
    fun validation_zeroAllowedNegativeRejected() {
        assertTrue(AmountValidation.isValid(0))
        assertTrue(AmountValidation.isValid(500))
        assertTrue(!AmountValidation.isValid(-1))
        assertTrue(!AmountValidation.isValid(null))
    }
}
