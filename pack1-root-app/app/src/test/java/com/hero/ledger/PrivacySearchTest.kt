package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Test

class PrivacySearchTest {

    // ---------- مايك البحث: سؤال ولا اسم؟ ----------

    @Test
    fun searchVoice_hisabPrefixQuestion() {
        val r = SearchVoice.classify("حساب أحمد النهاردة كام")
        assertEquals(SearchVoice.Kind.QUESTION, r.kind)
    }

    @Test
    fun searchVoice_personWeekQuestion() {
        val r = SearchVoice.classify("أحمد خد كام الأسبوع ده")
        assertEquals(SearchVoice.Kind.QUESTION, r.kind)
    }

    @Test
    fun searchVoice_grandTotalQuestion() {
        val r = SearchVoice.classify("إجمالي الشهر كام؟")
        assertEquals(SearchVoice.Kind.QUESTION, r.kind)
    }

    @Test
    fun searchVoice_topPersonQuestion() {
        val r = SearchVoice.classify("مين خد أكتر الأسبوع ده")
        assertEquals(SearchVoice.Kind.QUESTION, r.kind)
    }

    @Test
    fun searchVoice_hisabAloneIsQuestion() {
        val r = SearchVoice.classify("حساب محمد مصطفى")
        assertEquals(SearchVoice.Kind.QUESTION, r.kind)
    }

    @Test
    fun searchVoice_plainNameFilters() {
        val r = SearchVoice.classify("أحمد عادل")
        assertEquals(SearchVoice.Kind.NAME, r.kind)
        assertEquals("أحمد عادل", r.text)
    }

    @Test
    fun searchVoice_searchPrefixStripped() {
        val r = SearchVoice.classify("ابحث عن محمد")
        assertEquals(SearchVoice.Kind.NAME, r.kind)
        assertEquals("محمد", r.text)
    }

    @Test
    fun searchVoice_singleNameFilters() {
        val r = SearchVoice.classify("فلان")
        assertEquals(SearchVoice.Kind.NAME, r.kind)
        assertEquals("فلان", r.text)
    }

    // ---------- إخفاء المبالغ ----------

    @Test
    fun moneyMask_hiddenShowsDots() {
        assertEquals("•••", MoneyMask.money(1500, hidden = true))
        assertEquals("•••", MoneyMask.moneyWithCurrency(1500, hidden = true))
    }

    @Test
    fun moneyMask_visibleShowsAmount() {
        assertEquals("1,500", MoneyMask.money(1500, hidden = false))
        assertEquals("1,500 جنيه", MoneyMask.moneyWithCurrency(1500, hidden = false))
    }

}
