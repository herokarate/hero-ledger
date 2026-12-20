package com.hero.ledger

import android.content.Context

/** بيانات الكشف التي تُدخل مرة واحدة وتظهر في Word ونص الواتساب. */
data class ReportSettings(
    val title: String = "كشف مصاريف",
    val supervisor: String = "",
    val site: String = ""
) {
    companion object {
        private const val PREFS = "hero_ledger"

        fun load(context: Context): ReportSettings {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            return ReportSettings(
                title = prefs.getString("report_title", "كشف مصاريف")?.ifBlank { "كشف مصاريف" }
                    ?: "كشف مصاريف",
                supervisor = prefs.getString("report_supervisor", "") ?: "",
                site = prefs.getString("report_site", "") ?: ""
            )
        }

        fun save(context: Context, settings: ReportSettings) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString("report_title", settings.title.trim())
                .putString("report_supervisor", settings.supervisor.trim())
                .putString("report_site", settings.site.trim())
                .apply()
        }
    }
}

/** وحدة الإنتاج (عدد فقط — بلا سعر وبلا صافي)، من الإعدادات المطوية. */
object ProductionSettings {
    private const val PREFS = "hero_ledger"
    private const val KEY_UNIT = "production_unit"
    const val DEFAULT_UNIT = "قطعة"

    fun unit(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_UNIT, DEFAULT_UNIT)?.trim()?.ifBlank { DEFAULT_UNIT }
            ?: DEFAULT_UNIT

    fun setUnit(context: Context, unit: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_UNIT, unit.trim().ifBlank { DEFAULT_UNIT }).apply()
    }
}

/** ملخص إجمالي كل شخص في الفترة، تنازلياً. */
object PersonSummary {
    data class PersonTotal(
        val name: String, val total: Long, val count: Int,
        val production: Long = 0
    )

    fun totals(rows: List<Entry>): List<PersonTotal> =
        rows.groupBy { NameNormalizer.normalizeName(it.name) }
            .values.map { group ->
                PersonTotal(
                    // الصياغة الأكثر تكراراً هي المعروضة
                    name = group.groupingBy { it.name }.eachCount()
                        .maxByOrNull { it.value }!!.key,
                    total = group.sumOf { it.amount },
                    count = group.size,
                    production = group.sumOf { it.production }
                )
            }
            .sortedWith(compareByDescending<PersonTotal> { it.total }.thenBy { it.name })

    /**
     * ملخص «اللي خدوا فعلاً» (0.1.12): الصفر حضور — يظهر في الجدول
     * الرئيسي قدام اسمه، لكن ما يتكررش في قسم الملخص.
     */
    fun summaryTotals(rows: List<Entry>): List<PersonTotal> =
        totals(rows).filter { it.total > 0 }
}

/**
 * كشف التكرار المحتمل في شاشة المراجعة: نفس الشخص + نفس المبلغ
 * في نفس اليوم (محفوظ قبل كده أو مكرر داخل نفس الدفعة).
 * تنبيه فقط — الحفظ مسموح دائماً.
 */
object DuplicateChecker {

    fun flaggedIndices(
        batch: List<Pair<String, Long>>,
        existingSameDay: List<Entry>
    ): Set<Int> {
        val flagged = mutableSetOf<Int>()
        val existingKeys = existingSameDay
            .map { NameNormalizer.normalizeName(it.name) to it.amount }
            .toSet()
        val seenInBatch = mutableMapOf<Pair<String, Long>, Int>()
        batch.forEachIndexed { index, (name, amount) ->
            if (name.isBlank() || amount <= 0) return@forEachIndexed
            val key = NameNormalizer.normalizeName(name) to amount
            if (key in existingKeys) flagged.add(index)
            val firstIndex = seenInBatch[key]
            if (firstIndex != null) {
                flagged.add(firstIndex)
                flagged.add(index)
            } else {
                seenInBatch[key] = index
            }
        }
        return flagged
    }
}

/** نص واتساب جاهز للإرسال للمدير. */
object TextShareFormatter {

    fun format(
        settings: ReportSettings,
        periodLabel: String,
        generatedAt: Long,
        rows: List<Entry>,
        totalLabel: String = "الإجمالي",
        unit: String = ProductionSettings.DEFAULT_UNIT,
        periodDays: Int = 0,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        productionLabel: String = "الإنتاج",
        daily: Boolean? = null
    ): String {
        val sorted = rows.sortedWith(compareBy({ it.timestamp }, { it.id }))
        val total = sorted.sumOf { it.amount }
        val sb = StringBuilder()
        sb.appendLine(settings.title.ifBlank { "كشف مصاريف" })
        sb.appendLine(periodLabel)
        if (settings.supervisor.isNotBlank()) sb.appendLine("المشرف: ${settings.supervisor}")
        if (settings.site.isNotBlank()) sb.appendLine("الموقع: ${settings.site}")
        sb.appendLine("——————————")
        val groups = PersonDayGrouping.group(sorted)
        // نوع الفترة صريح من المستدعي؛ الاستنتاج احتياطي بس عشان
        // أسبوع/شهر فيه عمليات يوم واحد ما يفقدش ملخصه
        val isDaily = daily ?: (sorted.map { Format.startOfDay(it.timestamp) }
            .distinct().size <= 1)
        if (isDaily) {
            // كشف يومي: قائمة واحدة نضيفة، كل اسم مرة واحدة بمبلغه
            // (الصفر حضور)، وبعدها الحضور وإجمالي المصاريف — بلا ملخص مكرر
            sb.appendLine("الاسم | الحضور | المصاريف")
            groups.forEach { group ->
                sb.appendLine(
                    "${group.name} | ✓ | " +
                        Format.moneyWithCurrency(group.total)
                )
            }
            sb.appendLine("——————————")
            sb.appendLine("الحضور: ${groups.size}")
            sb.appendLine("إجمالي المصاريف: ${Format.moneyWithCurrency(total)}")
        } else {
            groups.forEachIndexed { index, group ->
                val first = group.entries.first()
                if (group.entries.size == 1) {
                    val note = if (first.note.isBlank()) "" else " (${first.note})"
                    sb.appendLine(
                        "${index + 1}. ${first.name}$note — " +
                            "${Format.moneyWithCurrency(first.amount)}" +
                            " — ${Format.date(first.timestamp)} " +
                            Format.time(first.timestamp)
                    )
                } else {
                    val details = group.entries.joinToString(" + ") {
                        "${Format.money(it.amount)} ${Format.time(it.timestamp)}"
                    }
                    sb.appendLine(
                        "${index + 1}. ${group.name} — " +
                            "${Format.moneyWithCurrency(group.total)}" +
                            " — ${Format.date(first.timestamp)} ($details)"
                    )
                }
            }
            sb.appendLine("——————————")
            sb.appendLine("$totalLabel: ${Format.moneyWithCurrency(total)} (${sorted.size} عملية)")
            val summary = PersonSummary.summaryTotals(sorted)
            if (summary.size > 1) {
                sb.appendLine()
                sb.appendLine("ملخص كل شخص:")
                for (person in summary) {
                    sb.appendLine(
                        "• ${person.name}: مصاريف ${Format.moneyWithCurrency(person.total)}" +
                            " (${person.count} مرة)"
                    )
                }
                sb.appendLine("الإجمالي الكلي: ${Format.moneyWithCurrency(total)}")
            }
        }
        // الإنتاج دايماً مع المصاريف في نفس الرسالة — حتى لو صفر
        sb.appendLine()
        sb.appendLine(
            ProductionMath.sectionText(productionEntries, divisor, productionLabel)
        )
        return sb.toString().trim()
    }
}

/**
 * تنبيه مبلغ كبير غير معتاد في المراجعة — لا يمنع الحفظ أبداً.
 * يقارن بمبالغ نفس الشخص قبل كده: أكبر من ٣ أضعاف الوسيط،
 * أو صفر زيادة (المبلغ ÷ ١٠ قريب من معتاده).
 */
object LargeAmountChecker {

    data class Warning(val message: String)

    fun median(amounts: List<Long>): Long {
        if (amounts.isEmpty()) return 0
        val sorted = amounts.sorted()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid]
        else (sorted[mid - 1] + sorted[mid]) / 2
    }

    /**
     * [history] مبالغ سابقة لنفس الشخص. يحتاج ٣ عمليات سابقة على الأقل
     * عشان نحكم على «المعتاد» — من غير تاريخ كفاية مفيش تنبيه.
     */
    fun check(amount: Long, history: List<Long>): Warning? {
        if (amount <= 0 || history.size < 3) return null
        val usual = median(history)
        if (usual <= 0) return null
        val extraZero = amount % 10L == 0L && amount >= 1000 &&
            (amount / 10) in (usual / 2)..(usual * 2)
        return when {
            extraZero -> Warning(
                "⚠️ مبلغ كبير، متأكد؟ ${Format.moneyWithCurrency(amount)} — " +
                    "معتاده حوالي ${Format.moneyWithCurrency(usual)}. " +
                    "ممكن يكون صفر زيادة (${Format.moneyWithCurrency(amount / 10)}؟). " +
                    "لو صح، احفظ عادي."
            )
            amount > usual * 3 && amount - usual >= 500 -> Warning(
                "⚠️ مبلغ كبير، متأكد؟ ${Format.moneyWithCurrency(amount)} — " +
                    "أكبر بكتير من معتاده (حوالي ${Format.moneyWithCurrency(usual)}). " +
                    "لو صح، احفظ عادي."
            )
            else -> null
        }
    }

    /** فحص صفوف دفعة كاملة مقابل تاريخ كل شخص في قاعدة البيانات. */
    fun flaggedWarnings(
        batch: List<Pair<String, Long>>,
        historyByPerson: (String) -> List<Long>
    ): Map<Int, String> {
        val result = mutableMapOf<Int, String>()
        batch.forEachIndexed { index, (name, amount) ->
            if (name.isBlank() || amount <= 0) return@forEachIndexed
            check(amount, historyByPerson(name))?.let { result[index] = it.message }
        }
        return result
    }
}

/** أكثر الأشخاص تكراراً — أزرار سريعة في الإضافة اليدوية. */
object FrequentPeople {

    fun topNames(entries: List<Entry>, limit: Int = 6): List<String> {
        if (entries.isEmpty() || limit <= 0) return emptyList()
        return entries.groupBy { NameNormalizer.normalizeName(it.name) }
            .values.map { group ->
                val display = group.groupingBy { it.name }.eachCount()
                    .maxByOrNull { it.value }!!.key
                Triple(display, group.size, group.maxOf { it.timestamp })
            }
            .sortedWith(
                compareByDescending<Triple<String, Int, Long>> { it.second }
                    .thenByDescending { it.third }
            )
            .take(limit)
            .map { it.first }
    }
}

/** ألوان دوائر الأشخاص — ثابتة لكل شخص من اسمه، متناسقة مع الهوية. */
object PersonAvatar {
    val COLORS = listOf(
        "#0B4F3A", "#0E6B4F", "#B98A2F", "#7A5C2E",
        "#2E6B6B", "#5B7A4F", "#8A5A44", "#446B8A"
    )

    fun colorHex(name: String): String {
        val norm = NameNormalizer.normalizeName(name)
        var hash = 0
        for (ch in norm) hash = hash * 31 + ch.code
        return COLORS[kotlin.math.abs(hash) % COLORS.size]
    }
}

/**
 * نص كشف الأسبوع: كل شخص لوحده بمجموعه الأسبوعي وتوزيعه اليومي وعملياته،
 * عشان الحساب الأسبوعي لكل واحد على حدة.
 */
object WeeklyTextFormatter {

    /** سطر التوزيع اليومي: السبت 500 • الأحد 0 • ... */
    fun dailyBreakdown(person: PersonWeek, weekStartTs: Long): String {
        val days = WeekReport.dayStarts(weekStartTs)
        return days.mapIndexed { index, day ->
            "${Format.weekdayName(day)} ${Format.money(person.dailyTotals[index])}"
        }.joinToString(" • ")
    }

    private fun header(
        sb: StringBuilder, settings: ReportSettings, title: String,
        weekStartTs: Long, generatedAt: Long
    ) {
        sb.appendLine(title)
        sb.appendLine(WeekReport.rangeLabel(weekStartTs))
        if (settings.supervisor.isNotBlank()) sb.appendLine("المشرف: ${settings.supervisor}")
        if (settings.site.isNotBlank()) sb.appendLine("الموقع: ${settings.site}")
        sb.appendLine(
            "تاريخ الإنشاء: ${Format.dayLabel(generatedAt)} — ${Format.time(generatedAt)}"
        )
    }

    private fun personSection(
        sb: StringBuilder, person: PersonWeek, weekStartTs: Long,
        numbered: Int? = null
    ) {
        val prefix = if (numbered != null) "$numbered. " else ""
        sb.appendLine(
            "$prefix${person.name} — مجموع الأسبوع: " +
                "${Format.moneyWithCurrency(person.total)} (${person.count} مرة)"
        )
        sb.appendLine("التوزيع اليومي: ${dailyBreakdown(person, weekStartTs)}")
        for (entry in person.entries) {
            val note = if (entry.note.isBlank()) "" else " (${entry.note})"
            sb.appendLine(
                "• ${Format.weekdayName(entry.timestamp)} ${Format.date(entry.timestamp)} " +
                    "${Format.time(entry.timestamp)} — " +
                    "${Format.moneyWithCurrency(entry.amount)}$note"
            )
        }
    }

    /** كشف الأسبوع الموحّد: قسم لكل شخص + المجموع الكلي للأسبوع. */
    fun consolidated(
        settings: ReportSettings,
        weekStartTs: Long,
        generatedAt: Long,
        rows: List<Entry>,
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): String {
        val persons = WeekReport.persons(rows, weekStartTs, onlyPositive = true)
        val total = rows.sumOf { it.amount }
        val sb = StringBuilder()
        header(sb, settings, "كشف الأسبوع — حساب كل شخص لوحده", weekStartTs, generatedAt)
        sb.appendLine("——————————")
        if (persons.isEmpty()) {
            sb.appendLine("مفيش عمليات في الأسبوع ده.")
        }
        persons.forEachIndexed { index, person ->
            if (index > 0) sb.appendLine()
            personSection(sb, person, weekStartTs, numbered = index + 1)
        }
        sb.appendLine("——————————")
        sb.appendLine(
            "المجموع الكلي للأسبوع: ${Format.moneyWithCurrency(total)} " +
                "(${rows.size} عملية، ${persons.size} شخص)"
        )
        sb.appendLine()
        sb.appendLine(
            ProductionMath.sectionText(productionEntries, divisor, "إنتاج الأسبوع")
        )
        return sb.toString().trim()
    }

    /** كشف شخص واحد لوحده في الأسبوع. */
    fun person(
        settings: ReportSettings,
        weekStartTs: Long,
        generatedAt: Long,
        person: PersonWeek,
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): String {
        val sb = StringBuilder()
        header(sb, settings, "كشف ${person.name} — الأسبوع", weekStartTs, generatedAt)
        sb.appendLine("——————————")
        personSection(sb, person, weekStartTs)
        sb.appendLine("——————————")
        sb.appendLine(
            "مجموع ${person.name} في الأسبوع: ${Format.moneyWithCurrency(person.total)}"
        )
        sb.appendLine()
        sb.appendLine(
            ProductionMath.sectionText(productionEntries, divisor, "إنتاج الأسبوع")
        )
        return sb.toString().trim()
    }
}
