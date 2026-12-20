package com.hero.ledger

import android.content.Context
import java.util.Calendar

/**
 * إعداد بداية الأسبوع: هم بيحاسبوا بالاسبوع، فالأسبوع عندهم يبدأ السبت
 * وينتهي الجمعة (افتراضياً) وقابل للتغيير من الإعدادات.
 */
object WeekSettings {
    private const val PREFS = "hero_ledger"
    private const val KEY_START_DAY = "week_start_day"

    /** Calendar.DAY_OF_WEEK لبداية الأسبوع — الافتراضي السبت. */
    fun startDay(context: Context): Int {
        val stored = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_START_DAY, Calendar.SATURDAY)
        return if (stored in Calendar.SUNDAY..Calendar.SATURDAY) stored else Calendar.SATURDAY
    }

    fun setStartDay(context: Context, dayOfWeek: Int) {
        if (dayOfWeek !in Calendar.SUNDAY..Calendar.SATURDAY) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putInt(KEY_START_DAY, dayOfWeek).apply()
    }

    /** ترتيب العرض في الإعدادات: السبت أولاً ثم بقية الأيام. */
    val DISPLAY_ORDER: List<Int> = listOf(
        Calendar.SATURDAY, Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
        Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY
    )
}

/** كشف شخص واحد داخل أسبوع: مجموعه وعملياته وتوزيعها على أيام الأسبوع. */
data class PersonWeek(
    val name: String,
    val total: Long,
    val count: Int,
    /** عملياته في الأسبوع بترتيب وقتها. */
    val entries: List<Entry>,
    /** إجمالي كل يوم من أيام الأسبوع السبعة (صفر لليوم الفاضي). */
    val dailyTotals: List<Long>,
    val dailyCounts: List<Int>,
    /** مجموع إنتاج الأسبوع (عدد فقط). */
    val productionTotal: Long = entries.sumOf { it.production },
    val dailyProduction: List<Long> = List(7) { 0L }
)

/**
 * كشف الأسبوع: أسبوع حساب كامل من يوم البداية المختار ٠٠:٠٠ لآخر اليوم
 * السابع، وكل شخص لوحده بمجموعه — عشان الحساب الأسبوعي لكل واحد.
 */
object WeekReport {

    /** بداية الأسبوع اللي فيه [ts] (بداية يوم البداية بالميللي). */
    fun weekStart(ts: Long, startDayOfWeek: Int = Calendar.SATURDAY): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = Format.startOfDay(ts)
        }
        val diff = (cal.get(Calendar.DAY_OF_WEEK) - startDayOfWeek + 7) % 7
        cal.add(Calendar.DAY_OF_MONTH, -diff)
        return Format.startOfDay(cal.timeInMillis)
    }

    /** بداية اليوم الأخير في الأسبوع. */
    fun lastDayStart(weekStartTs: Long): Long = shiftDays(weekStartTs, 6)

    /** نهاية الأسبوع (غير شاملة): بداية الأسبوع اللي بعده. */
    fun weekEndExclusive(weekStartTs: Long): Long = shiftDays(weekStartTs, 7)

    fun shiftDays(dayTs: Long, days: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = Format.startOfDay(dayTs)
            add(Calendar.DAY_OF_MONTH, days)
        }
        return Format.startOfDay(cal.timeInMillis)
    }

    fun shiftWeek(weekStartTs: Long, weeks: Int): Long = shiftDays(weekStartTs, weeks * 7)

    /** بدايات أيام الأسبوع السبعة بترتيبها. */
    fun dayStarts(weekStartTs: Long): List<Long> =
        (0..6).map { shiftDays(weekStartTs, it) }

    /** مثال: من السبت 19 ديسمبر إلى الجمعة 25 ديسمبر */
    fun rangeLabel(weekStartTs: Long): String =
        "من ${Format.dayMonthLabel(weekStartTs)} إلى " +
            Format.dayMonthLabel(lastDayStart(weekStartTs))

    /** مثال: أسبوع السبت 19 ديسمبر إلى الجمعة 25 ديسمبر 2026 */
    fun titleLabel(weekStartTs: Long): String {
        val endCal = Calendar.getInstance().apply { timeInMillis = lastDayStart(weekStartTs) }
        return "أسبوع ${rangeLabel(weekStartTs)} ${endCal.get(Calendar.YEAR)}"
    }

    fun weekKey(weekStartTs: Long): String = Format.fileDate(weekStartTs)

    fun isCurrentWeek(
        weekStartTs: Long,
        startDayOfWeek: Int = Calendar.SATURDAY,
        now: Long = System.currentTimeMillis()
    ): Boolean = weekStart(now, startDayOfWeek) == Format.startOfDay(weekStartTs)

    /** هل [ts] هو آخر يوم في أسبوعه (يوم إقفال الحساب)؟ */
    fun isLastDay(ts: Long, startDayOfWeek: Int = Calendar.SATURDAY): Boolean =
        Format.startOfDay(ts) == lastDayStart(weekStart(ts, startDayOfWeek))

    /** عمليات الأسبوع المطلوب فقط، بترتيبها الزمني. */
    fun entriesInWeek(entries: List<Entry>, weekStartTs: Long): List<Entry> {
        val start = Format.startOfDay(weekStartTs)
        val end = weekEndExclusive(start)
        return entries.filter { it.timestamp in start until end }
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
    }

    fun grandTotal(entries: List<Entry>): Long = entries.sumOf { it.amount }

    fun grandProduction(entries: List<Entry>): Long = entries.sumOf { it.production }

    /**
     * الأسابيع المتاحة للاختيار: الأسبوع الحالي أولاً دائماً، وبعده أي
     * أسبوع فيه عمليات من الأحدث للأقدم.
     */
    fun availableWeeks(
        entries: List<Entry>,
        startDayOfWeek: Int = Calendar.SATURDAY,
        now: Long = System.currentTimeMillis()
    ): List<Long> {
        val current = weekStart(now, startDayOfWeek)
        val others = sortedSetOf<Long>(reverseOrder())
        for (entry in entries) {
            val week = weekStart(entry.timestamp, startDayOfWeek)
            if (week != current) others.add(week)
        }
        return listOf(current) + others.toList()
    }

    /**
     * كل شخص لوحده في الأسبوع: المجموع وعدد المرات والتوزيع اليومي،
     * الأكبر مجموعاً أولاً. الصياغات المختلفة لنفس الاسم تتجمع مع بعض.
     */
    fun persons(
        weekEntries: List<Entry>, weekStartTs: Long,
        onlyPositive: Boolean = false
    ): List<PersonWeek> {
        val days = dayStarts(weekStartTs)
        return weekEntries.groupBy { NameNormalizer.normalizeName(it.name) }
            .values.map { group ->
                val sorted = group.sortedWith(compareBy({ it.timestamp }, { it.id }))
                val dailyTotals = MutableList(7) { 0L }
                val dailyCounts = MutableList(7) { 0 }
                val dailyProduction = MutableList(7) { 0L }
                for (entry in sorted) {
                    val index = days.indexOf(Format.startOfDay(entry.timestamp))
                    if (index in 0..6) {
                        dailyTotals[index] += entry.amount
                        dailyCounts[index] += 1
                        dailyProduction[index] += entry.production
                    }
                }
                PersonWeek(
                    name = group.groupingBy { it.name }.eachCount()
                        .maxByOrNull { it.value }!!.key,
                    total = sorted.sumOf { it.amount },
                    count = sorted.size,
                    entries = sorted,
                    dailyTotals = dailyTotals,
                    dailyCounts = dailyCounts,
                    productionTotal = sorted.sumOf { it.production },
                    dailyProduction = dailyProduction
                )
            }
            .filter { !onlyPositive || it.total > 0 }
            .sortedWith(compareByDescending<PersonWeek> { it.total }.thenBy { it.name })
    }

    /** كشف شخص بعينه في أسبوع — أو null لو ما خدش حاجة الأسبوع ده. */
    fun personWeek(
        allEntries: List<Entry>,
        personName: String,
        weekStartTs: Long,
        canonicalOf: (String) -> String? = { null }
    ): PersonWeek? {
        val norm = NameNormalizer.normalizeName(personName)
        val rows = entriesInWeek(allEntries, weekStartTs).filter { entry ->
            NameNormalizer.normalizeName(entry.name) == norm ||
                canonicalOf(entry.name) == personName
        }
        if (rows.isEmpty()) return null
        return persons(rows, weekStartTs).firstOrNull()?.copy(name = personName)
    }
}
