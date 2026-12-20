package com.hero.ledger

/** عملية صرف واحدة: شخص خد مبلغ. لا توجد أرصدة ولا دفعات راجعة. */
data class Entry(
    val id: Long = 0,
    val name: String,
    val amount: Long, // بالجنيه، عدد صحيح — صفر مسموح
    val timestamp: Long,
    val note: String = "",
    /** عدد الإنتاج فقط (قطع/كراتين...) — بلا سعر وبلا صافي. صفر مسموح. */
    val production: Long = 0
)

enum class Period(val label: String) {
    TODAY("النهاردة"),
    WEEK("الأسبوع"),
    MONTH("الشهر"),
    ALL("الكل");

    /**
     * بداية الفترة بالميللي ثانية، أو null للكل.
     * الأسبوع هو أسبوع الحساب نفسه (يبدأ باليوم المختار في الإعدادات،
     * الافتراضي السبت) — نفس تعريف كشف الأسبوع بالظبط.
     */
    fun startMillis(
        now: Long = System.currentTimeMillis(),
        weekStartDay: Int = java.util.Calendar.SATURDAY
    ): Long? {
        val cal = java.util.Calendar.getInstance().apply { timeInMillis = now }
        return when (this) {
            TODAY -> Format.startOfDay(now)
            WEEK -> WeekReport.weekStart(now, weekStartDay)
            MONTH -> {
                cal.set(java.util.Calendar.DAY_OF_MONTH, 1)
                Format.startOfDay(cal.timeInMillis)
            }
            ALL -> null
        }
    }

    fun exportLabel(
        now: Long = System.currentTimeMillis(),
        weekStartDay: Int = java.util.Calendar.SATURDAY
    ): String = when (this) {
        TODAY -> "يوم ${Format.dayLabel(now)}"
        WEEK -> WeekReport.titleLabel(WeekReport.weekStart(now, weekStartDay))
        MONTH -> "شهر ${Format.date(now).substring(3)}"
        ALL -> "كل العمليات حتى ${Format.date(now)}"
    }
}
