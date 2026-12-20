package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FoldedTableTest {

    @Test
    fun `collapsed header shows title count and open hint`() {
        assertEquals(
            "📋 جدول الأسبوع (10 عملية)  ▾ افتح",
            FoldedTable.headerText("جدول الأسبوع", 10, expanded = false)
        )
    }

    @Test
    fun `expanded header shows close hint`() {
        assertEquals(
            "📋 جدول الشهر (3 عملية)  ▴ اقفل",
            FoldedTable.headerText("جدول الشهر", 3, expanded = true)
        )
    }

    @Test
    fun `description announces folded and expanded state`() {
        assertTrue(
            FoldedTable.description("جدول اليوم", 5, false)
                .contains("مطوي، دوس للفتح")
        )
        assertTrue(
            FoldedTable.description("جدول اليوم", 5, true)
                .contains("مفتوح، دوس للقفل")
        )
    }
}
