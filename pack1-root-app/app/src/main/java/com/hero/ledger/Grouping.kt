package com.hero.ledger

import java.util.Calendar

/** جدول يوم واحد: كل عمليات اليوم في جدول واحد مهما اختلف وقت التسجيل. */
data class DayTable(
    val dayStart: Long,
    /** العمليات بترتيب وقتها داخل اليوم: الصبح فوق والمغرب تحت. */
    val entries: List<Entry>,
    val total: Long,
    val production: Long = entries.sumOf { it.production }
)

/**
 * تجميع العمليات في جداول أيام: تسجيل ٧ الصبح وتسجيل ٥ المغرب في نفس اليوم
 * يقعان في نفس الجدول تلقائياً، وأول تسجيل في يوم جديد يفتح جدولاً جديداً.
 */
object DayGrouping {

    fun groupByDay(entries: List<Entry>): List<DayTable> =
        entries.groupBy { Format.startOfDay(it.timestamp) }
            .entries.sortedByDescending { it.key }
            .map { (day, dayEntries) ->
                val sorted = dayEntries.sortedWith(compareBy({ it.timestamp }, { it.id }))
                DayTable(day, sorted, sorted.sumOf { it.amount })
            }

    /** أيام فيها عمليات، الأحدث أولاً — لشريط أزرار الأيام. */
    fun daysWithEntries(entries: List<Entry>): List<Long> =
        entries.map { Format.startOfDay(it.timestamp) }.distinct().sortedDescending()
}

/** كشف الشهر: تجميع كل عمليات شهر واحد في جدول موحّد بمجموع كلي. */
object MonthReport {

    /** [بداية الشهر، بداية الشهر اللي بعده) بالميللي ثانية. month من 0 إلى 11. */
    fun monthRange(year: Int, month: Int): Pair<Long, Long> {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        return start to cal.timeInMillis
    }

    /** عمليات الشهر المطلوب فقط، بترتيبها الزمني من أول الشهر لآخره. */
    fun entriesInMonth(entries: List<Entry>, year: Int, month: Int): List<Entry> {
        val (start, end) = monthRange(year, month)
        return entries.filter { it.timestamp in start until end }
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
    }

    fun grandTotal(entries: List<Entry>): Long = entries.sumOf { it.amount }

    fun grandProduction(entries: List<Entry>): Long = entries.sumOf { it.production }

    /** الشهور المتاحة للاختيار: الشهر الحالي دائماً + أي شهر فيه عمليات، الأحدث أولاً. */
    fun availableMonths(entries: List<Entry>, now: Long = System.currentTimeMillis()): List<Pair<Int, Int>> {
        val months = sortedSetOf(compareByDescending<Pair<Int, Int>> { it.first * 12 + it.second })
        val cal = Calendar.getInstance()
        cal.timeInMillis = now
        months.add(cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH))
        for (entry in entries) {
            cal.timeInMillis = entry.timestamp
            months.add(cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH))
        }
        return months.toList()
    }

    fun isCurrentMonth(year: Int, month: Int, now: Long = System.currentTimeMillis()): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        return cal.get(Calendar.YEAR) == year && cal.get(Calendar.MONTH) == month
    }
}

/** بيانات صفحة كشف يوم كاملة: عمليات اليوم وملخص أشخاصه وإجماليه. */
data class DayPageData(
    val dayStart: Long,
    val entries: List<Entry>,
    val total: Long,
    val persons: List<PersonSummary.PersonTotal>,
    val production: Long = entries.sumOf { it.production }
)

object DayPage {

    /** عمليات يوم واحد بترتيب وقتها + ملخص كل شخص فيه (الأكبر أولاً). */
    fun build(allEntries: List<Entry>, dayTs: Long): DayPageData {
        val dayStart = Format.startOfDay(dayTs)
        val rows = allEntries
            .filter { Format.startOfDay(it.timestamp) == dayStart }
            .sortedWith(compareBy({ it.timestamp }, { it.id }))
        return DayPageData(
            dayStart = dayStart,
            entries = rows,
            total = rows.sumOf { it.amount },
            persons = PersonSummary.totals(rows)
        )
    }

    /** اليوم اللي قبله/بعده (بداية اليوم بالميللي). */
    fun shiftDay(dayTs: Long, days: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = Format.startOfDay(dayTs)
            add(Calendar.DAY_OF_MONTH, days)
        }
        return Format.startOfDay(cal.timeInMillis)
    }

    /** هل اليوم ده في المستقبل (بعد النهاردة)؟ */
    fun isFutureDay(dayTs: Long, now: Long = System.currentTimeMillis()): Boolean =
        Format.startOfDay(dayTs) > Format.startOfDay(now)

    /** إجمالي شخص في شهر اليوم المعروض — لبطاقة الشخص عند الدوس عليه. */
    fun personMonthTotal(
        allEntries: List<Entry>,
        personName: String,
        dayTs: Long
    ): Pair<Long, Int> {
        val cal = Calendar.getInstance().apply { timeInMillis = dayTs }
        val rows = MonthReport.entriesInMonth(
            allEntries, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH)
        ).filter {
            NameNormalizer.normalizeName(it.name) ==
                NameNormalizer.normalizeName(personName)
        }
        return rows.sumOf { it.amount } to rows.size
    }
}

/** بيانات رسم كشف الشهر: إجمالي كل يوم في الشهر + مقارنة بالشهر اللي قبله. */
object MonthChart {

    fun daysInMonth(year: Int, month: Int): Int {
        val cal = Calendar.getInstance().apply {
            clear()
            set(Calendar.YEAR, year)
            set(Calendar.MONTH, month)
            set(Calendar.DAY_OF_MONTH, 1)
        }
        return cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /** قائمة بطول أيام الشهر: إجمالي كل يوم (صفر للأيام الفاضية). */
    fun dailyTotals(entries: List<Entry>, year: Int, month: Int): List<Long> {
        val totals = MutableList(daysInMonth(year, month)) { 0L }
        val cal = Calendar.getInstance()
        for (entry in MonthReport.entriesInMonth(entries, year, month)) {
            cal.timeInMillis = entry.timestamp
            val day = cal.get(Calendar.DAY_OF_MONTH)
            if (day in 1..totals.size) totals[day - 1] += entry.amount
        }
        return totals
    }

    fun previousMonth(year: Int, month: Int): Pair<Int, Int> =
        if (month == 0) (year - 1) to 11 else year to (month - 1)

    /** فرق الشهر الحالي عن اللي قبله (موجب = زيادة). */
    fun comparison(entries: List<Entry>, year: Int, month: Int): Triple<Long, Long, Long> {
        val current = MonthReport.grandTotal(
            MonthReport.entriesInMonth(entries, year, month)
        )
        val (py, pm) = previousMonth(year, month)
        val previous = MonthReport.grandTotal(
            MonthReport.entriesInMonth(entries, py, pm)
        )
        return Triple(current, previous, current - previous)
    }
}

/** شهر واحد داخل كشف «الكل»: عملياته ومجموعه وعدد أشخاصه. */
data class MonthGroup(
    val year: Int,
    val month: Int,
    val entries: List<Entry>,
    val total: Long,
    val peopleCount: Int,
    val production: Long = entries.sumOf { it.production }
)

/** كشف الكل: كل العمليات من أول يوم، مجمّعة بالشهور الأحدث أولاً. */
object AllTimeReport {

    fun grandTotal(entries: List<Entry>): Long = entries.sumOf { it.amount }

    fun grandProduction(entries: List<Entry>): Long = entries.sumOf { it.production }

    fun months(entries: List<Entry>): List<MonthGroup> {
        val cal = Calendar.getInstance()
        return entries.groupBy { entry ->
            cal.timeInMillis = entry.timestamp
            cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH)
        }.entries
            .sortedWith(
                compareByDescending<Map.Entry<Pair<Int, Int>, List<Entry>>> { it.key.first }
                    .thenByDescending { it.key.second }
            )
            .map { (key, rows) ->
                val sorted = rows.sortedWith(
                    compareBy({ it.timestamp }, { it.id })
                )
                MonthGroup(
                    year = key.first,
                    month = key.second,
                    entries = sorted,
                    total = sorted.sumOf { it.amount },
                    peopleCount = PersonSummary.totals(sorted).size
                )
            }
    }

    fun firstEntryTs(entries: List<Entry>): Long? =
        entries.minOfOrNull { it.timestamp }
}

/** سطر واحد لشخص في يوم واحد: مجموع مراته في اليوم، والتفاصيل محفوظة. */
data class PersonDayRow(
    val name: String,
    val dayStart: Long,
    val entries: List<Entry>,
    val total: Long = entries.sumOf { it.amount }
)

/**
 * نفس الشخص كذا مرة في نفس اليوم = سطر واحد بمجموعه (0.1.11).
 * العمليات الأصلية محفوظة منفصلة للتفاصيل والتعديل والحذف.
 * ترتيب السطور بأول عملية لكل شخص في اليوم.
 */
object PersonDayGrouping {
    fun group(entries: List<Entry>): List<PersonDayRow> {
        val sorted = entries.sortedWith(compareBy({ it.timestamp }, { it.id }))
        val byKey = LinkedHashMap<Pair<Long, String>, MutableList<Entry>>()
        for (entry in sorted) {
            val key = Format.startOfDay(entry.timestamp) to
                NameNormalizer.normalizeName(entry.name)
            byKey.getOrPut(key) { mutableListOf() }.add(entry)
        }
        return byKey.map { (key, group) ->
            PersonDayRow(
                name = group.groupingBy { it.name }.eachCount()
                    .maxByOrNull { it.value }!!.key,
                dayStart = key.first,
                entries = group
            )
        }
    }
}
