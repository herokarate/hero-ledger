package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QueryParserTest {

    private val known = listOf("أحمد عادل", "محمد مصطفى", "فلان حسن")

    @Test
    fun personTotal_thisMonth() {
        val q = QueryParser.parse("أحمد عادل خد كام الشهر ده؟", known)
        assertEquals(QueryIntent.PERSON_TOTAL, q.intent)
        assertEquals(listOf("أحمد عادل"), q.matchedPersons)
        assertEquals(QueryPeriod.MONTH, q.period)
        assertTrue(q.periodExplicit)
    }

    @Test
    fun personTotal_today_firstNameOnly() {
        val q = QueryParser.parse("محمد خد كام النهاردة؟", known)
        assertEquals(QueryIntent.PERSON_TOTAL, q.intent)
        assertEquals(listOf("محمد مصطفى"), q.matchedPersons)
        assertEquals(QueryPeriod.TODAY, q.period)
    }

    @Test
    fun grandTotal_today() {
        val q = QueryParser.parse("إجمالي النهاردة كام؟", known)
        assertEquals(QueryIntent.GRAND_TOTAL, q.intent)
        assertEquals(QueryPeriod.TODAY, q.period)
    }

    @Test
    fun topPerson_thisWeek() {
        val q = QueryParser.parse("مين خد أكتر الأسبوع ده؟", known)
        assertEquals(QueryIntent.TOP_PERSON, q.intent)
        assertEquals(QueryPeriod.WEEK, q.period)
    }

    @Test
    fun periods_yesterdayLastMonthAll() {
        assertEquals(
            QueryPeriod.YESTERDAY,
            QueryParser.parse("أحمد عادل خد كام امبارح؟", known).period
        )
        assertEquals(
            QueryPeriod.LAST_MONTH,
            QueryParser.parse("أحمد عادل خد كام الشهر اللي فات؟", known).period
        )
        assertEquals(
            QueryPeriod.ALL,
            QueryParser.parse("أحمد عادل خد كام الكل؟", known).period
        )
    }

    @Test
    fun noPeriod_defaultsToCurrentMonth_notExplicit() {
        val q = QueryParser.parse("أحمد عادل خد كام؟", known)
        assertEquals(QueryPeriod.MONTH, q.period)
        assertFalse(q.periodExplicit)
    }

    @Test
    fun multiPerson_oneQuestion() {
        val q = QueryParser.parse(
            "أحمد عادل ومحمد مصطفى خدوا كام الشهر ده؟", known
        )
        assertEquals(QueryIntent.PERSON_TOTAL, q.intent)
        assertEquals(listOf("أحمد عادل", "محمد مصطفى"), q.matchedPersons)
        assertEquals(QueryPeriod.MONTH, q.period)
    }

    @Test
    fun spellingVariant_matchesCanonical() {
        val q = QueryParser.parse("احمد عادل خد كام الشهر ده", known)
        assertEquals(listOf("أحمد عادل"), q.matchedPersons)
    }

    @Test
    fun unknownName_candidatesAndSuggestions() {
        val q = QueryParser.parse("أحمد عادلل خد كام الشهر ده؟", known)
        assertEquals(QueryIntent.PERSON_TOTAL, q.intent)
        assertTrue(q.matchedPersons.isEmpty())
        assertTrue(q.unknownCandidates.isNotEmpty())
        assertTrue(q.closestSuggestions.contains("أحمد عادل"))
    }

    @Test
    fun completelyUnknownName_noGuessing() {
        val q = QueryParser.parse("زكريا نجيب خد كام الشهر ده؟", known)
        assertTrue(q.matchedPersons.isEmpty())
        assertTrue(q.unknownCandidates.isNotEmpty())
    }

    @Test
    fun emptyQuestion_unknown() {
        val q = QueryParser.parse("كام؟", known)
        assertEquals(QueryIntent.UNKNOWN, q.intent)
    }

    @Test
    fun periodRanges_sane() {
        val now = System.currentTimeMillis()
        val (todayStart, todayEnd) = QueryPeriod.TODAY.range(now)
        assertTrue(todayStart!! <= now && now < todayEnd!!)
        val (yStart, yEnd) = QueryPeriod.YESTERDAY.range(now)
        assertEquals(todayStart, yEnd)
        assertTrue(yStart!! < yEnd!!)
        val (mStart, mEnd) = QueryPeriod.MONTH.range(now)
        assertTrue(mStart!! <= now && now < mEnd!!)
        val (lmStart, lmEnd) = QueryPeriod.LAST_MONTH.range(now)
        assertEquals(mStart, lmEnd)
        assertTrue(lmStart!! < lmEnd!!)
        val (allStart, allEnd) = QueryPeriod.ALL.range(now)
        assertEquals(null, allStart)
        assertEquals(null, allEnd)
    }
}
