package com.hero.ledger

import java.text.DateFormatSymbols
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** تنسيق الأرقام والتواريخ — أرقام غربية واضحة للمدير والمشرف. */
object Format {
    private val moneyFmt = DecimalFormat("#,##0", DecimalFormatSymbols(Locale.US))
    private val dateFmt = SimpleDateFormat("dd/MM/yyyy", Locale.US)
    private val fileDateFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
    private val weekdays = DateFormatSymbols(Locale("ar", "EG")).weekdays

    fun money(amount: Long): String = moneyFmt.format(amount)
    fun moneyWithCurrency(amount: Long): String = moneyFmt.format(amount) + " جنيه"
    /** عدد إنتاج مع وحدته. مثال: 50 قطعة */
    fun production(quantity: Long, unit: String = "قطعة"): String =
        moneyFmt.format(quantity) + " " + unit.ifBlank { "قطعة" }

    /** متوسط الإنتاج اليومي في الفترة (عدد فقط). مثال: متوسط يومي 12.5 قطعة */
    fun dailyAverageProduction(
        quantity: Long, periodDays: Int, unit: String = "قطعة"
    ): String {
        if (periodDays <= 0) return production(quantity, unit)
        val avg = quantity.toDouble() / periodDays
        val text = if (avg == avg.toLong().toDouble()) {
            moneyFmt.format(avg.toLong())
        } else {
            String.format(Locale.US, "%.1f", avg)
        }
        return "متوسط يومي $text ${unit.ifBlank { "قطعة" }}"
    }
    fun date(ts: Long): String = dateFmt.format(Date(ts))
    fun fileDate(ts: Long): String = fileDateFmt.format(Date(ts))

    fun time(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        var hour = cal.get(Calendar.HOUR_OF_DAY)
        val minute = cal.get(Calendar.MINUTE)
        val suffix = if (hour < 12) "ص" else "م"
        hour %= 12
        if (hour == 0) hour = 12
        return String.format(Locale.US, "%d:%02d %s", hour, minute, suffix)
    }

    /** مثال: السبت 19/12/2026 */
    fun dayLabel(ts: Long): String = "${weekdayName(ts)} ${date(ts)}"

    /** اسم اليوم بالعربي. مثال: السبت */
    fun weekdayName(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return weekdays[cal.get(Calendar.DAY_OF_WEEK)]
    }

    /** اسم يوم من رقم Calendar.DAY_OF_WEEK (1=الأحد ... 7=السبت). */
    fun weekdayNameOf(dayOfWeek: Int): String = weekdays[dayOfWeek.coerceIn(1, 7)]

    /** مثال: السبت 19 ديسمبر */
    fun dayMonthLabel(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return "${weekdayName(ts)} ${cal.get(Calendar.DAY_OF_MONTH)} " +
            monthName(cal.get(Calendar.MONTH))
    }

    fun startOfDay(ts: Long): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = ts
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        return cal.timeInMillis
    }

    fun sameDay(a: Long, b: Long): Boolean = startOfDay(a) == startOfDay(b)

    private val monthNames = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
    )

    /** month من 0 إلى 11. مثال: ديسمبر */
    fun monthName(month: Int): String = monthNames[month.coerceIn(0, 11)]

    /** مثال: ديسمبر 2026 */
    fun monthYearLabel(year: Int, month: Int): String = "${monthName(month)} $year"

    fun monthYearLabel(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return monthYearLabel(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
    }

    /** تاريخ قصير لخلية الجدول. مثال: 19/12 */
    fun shortDate(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return String.format(
            Locale.US, "%d/%d",
            cal.get(Calendar.DAY_OF_MONTH), cal.get(Calendar.MONTH) + 1
        )
    }
}
