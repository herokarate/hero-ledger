package com.hero.ledger

import android.content.Context
import java.util.Calendar
import java.util.Locale

/**
 * إنتاج المصنع بالمكن والوزن (0.1.9): الجوني حوالي 750 كيلو،
 * والشيكارة = الكيلو ÷ 30 (المقسوم قابل للتعديل من الإعدادات).
 * الإنتاج مش مربوط بأشخاص — كل سطر مكنة ووزن ووقت.
 */
data class ProductionEntry(
    val id: Long = 0,
    val machine: String,
    val kg: Double,
    val timestamp: Long,
    val note: String = "",
    /** لون الشغل اختياري (0.1.11): أخضر/أحمر/… أو نص حر، فاضي = بلا لون. */
    val color: String = ""
)

data class ParsedProduction(
    val machine: String, val kg: Double, val color: String = "",
    /** شرح الحساب للمراجعة: «800 × 4 = 3,200 كيلو» / «200 شيكارة × 30 = 6,000 كيلو» */
    val calcNote: String = ""
)

/** ألوان الإنتاج المعروفة ونقطة لونها في الواجهة. */
object ProductionColors {
    val KNOWN = listOf(
        "أخضر", "أحمر", "أزرق", "أصفر", "أبيض", "أسود", "برتقالي", "بنفسجي"
    )

    private val variants = mapOf(
        "اخضر" to "أخضر", "خضراء" to "أخضر", "خضرا" to "أخضر",
        "احمر" to "أحمر", "حمراء" to "أحمر", "حمرا" to "أحمر",
        "ازرق" to "أزرق", "زرقاء" to "أزرق", "زرقا" to "أزرق",
        "اصفر" to "أصفر", "صفراء" to "أصفر", "صفرا" to "أصفر",
        "ابيض" to "أبيض", "بيضاء" to "أبيض", "بيضا" to "أبيض",
        "اسود" to "أسود", "سوداء" to "أسود", "سودا" to "أسود",
        "برتقالي" to "برتقالي", "برتقاليه" to "برتقالي",
        "بنفسجي" to "بنفسجي", "موف" to "بنفسجي", "ارجواني" to "بنفسجي"
    ).mapKeys { ArabicText.normalize(it.key) }

    /** اللون القياسي من كلمة منطوقة/مكتوبة، أو null لو مش لون معروف. */
    fun canonical(word: String): String? {
        val norm = ArabicText.normalize(word.trim())
        val bare = if (norm.length > 3 && norm.startsWith("ال")) {
            norm.substring(2)
        } else norm
        return variants[norm] ?: variants[bare]
            ?: KNOWN.firstOrNull { ArabicText.normalize(it) == norm }
    }

    /** لون النقطة في الواجهة — رمادي لأي لون حر غير معروف. */
    fun dotColor(color: String): Int = when (canonical(color) ?: color.trim()) {
        "أخضر" -> android.graphics.Color.parseColor("#2E9E4F")
        "أحمر" -> android.graphics.Color.parseColor("#D32F2F")
        "أزرق" -> android.graphics.Color.parseColor("#1565C0")
        "أصفر" -> android.graphics.Color.parseColor("#E6B800")
        "أبيض" -> android.graphics.Color.parseColor("#FAFAFA")
        "أسود" -> android.graphics.Color.parseColor("#212121")
        "برتقالي" -> android.graphics.Color.parseColor("#EF7D1A")
        "بنفسجي" -> android.graphics.Color.parseColor("#7B1FA2")
        else -> android.graphics.Color.parseColor("#9E9E9E")
    }
}

data class ProductionParseResult(
    val entries: List<ParsedProduction>,
    val leftovers: List<String>
)

/** إعدادات الإنتاج المطوية: أسماء المكن، مقسوم الشيكارة، آخر مكنة. */
object MachineSettings {
    private const val PREFS = "hero_ledger"
    private const val KEY_MACHINES = "production_machines"
    private const val KEY_DIVISOR = "production_divisor"
    private const val KEY_JONI_WEIGHT = "production_joni_weight"
    private const val KEY_LAST = "production_last_machine"
    private const val KEY_INACTIVE = "production_inactive_machines"
    const val DEFAULT_DIVISOR = 30.0
    const val DEFAULT_JONI_WEIGHT = 750.0
    val DEFAULT_MACHINES = listOf("مكنة 1", "مكنة 2")

    fun machines(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_MACHINES, null)
        val list = raw?.split("\n")?.map { it.trim() }?.filter { it.isNotEmpty() }
            ?.distinct()
        return if (list.isNullOrEmpty()) DEFAULT_MACHINES else list
    }

    fun setMachines(context: Context, machines: List<String>) {
        val clean = machines.map { it.trim() }.filter { it.isNotEmpty() }.distinct()
        val finalList = if (clean.isEmpty()) DEFAULT_MACHINES else clean
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        // المكن المخفي يفضل مخفي لو لسه موجود في القائمة
        val inactive = inactiveMachines(context).filter { it in finalList }
        prefs.edit()
            .putString(KEY_MACHINES, finalList.joinToString("\n"))
            .putString(KEY_INACTIVE, inactive.joinToString("\n"))
            .apply()
    }

    /** مكن واقف دلوقتي: مخفي من التسجيل والكروت، وتاريخه محفوظ. */
    fun inactiveMachines(context: Context): List<String> {
        val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_INACTIVE, null)
        val all = machines(context)
        return raw?.split("\n")?.map { it.trim() }
            ?.filter { it.isNotEmpty() && it in all }?.distinct() ?: emptyList()
    }

    fun setInactiveMachines(context: Context, inactive: List<String>) {
        val all = machines(context)
        val clean = inactive.map { it.trim() }
            .filter { it.isNotEmpty() && it in all }.distinct()
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_INACTIVE, clean.joinToString("\n")).apply()
    }

    fun activeMachines(context: Context): List<String> {
        val inactive = inactiveMachines(context).toSet()
        val active = machines(context).filter { it !in inactive }
        return if (active.isEmpty()) machines(context) else active
    }

    fun isActive(context: Context, machine: String): Boolean =
        machine.trim() !in inactiveMachines(context)

    fun setActive(context: Context, machine: String, active: Boolean) {
        val name = machine.trim()
        val inactive = inactiveMachines(context).toMutableList()
        if (active) inactive.remove(name)
        else if (name.isNotEmpty() && name !in inactive) inactive.add(name)
        setInactiveMachines(context, inactive)
    }

    /** اسم المكنة الجاية تلقائياً: أكبر رقم موجود + 1. */
    fun nextMachineName(existing: List<String>): String {
        val maxNumber = existing.mapNotNull { name ->
            Regex("""(\d+)\s*$""").find(name.trim())?.groupValues?.get(1)?.toIntOrNull()
        }.maxOrNull() ?: existing.size
        var candidate = maxNumber + 1
        while ("مكنة $candidate" in existing) candidate++
        return "مكنة $candidate"
    }

    /** يضيف مكنة (نشطة) ويرجع اسمها النهائي. */
    fun addMachine(context: Context, name: String): String {
        val clean = name.trim().ifEmpty { nextMachineName(machines(context)) }
        val all = machines(context)
        if (clean !in all) setMachines(context, all + clean)
        setActive(context, clean, true)
        return clean
    }

    /** اللي يظهر في الكروت: النشط + أي مكنة ليها إنتاج في الفترة (حتى لو مخفية). */
    fun visibleMachines(
        active: List<String>, entryMachines: Collection<String>
    ): List<String> = (active + entryMachines.map { it.trim() })
        .filter { it.isNotEmpty() }.distinct()

    fun divisor(context: Context): Double {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getFloat(KEY_DIVISOR, DEFAULT_DIVISOR.toFloat()).toDouble()
        return if (value > 0) value else DEFAULT_DIVISOR
    }

    fun setDivisor(context: Context, divisor: Double) {
        if (divisor <= 0) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_DIVISOR, divisor.toFloat()).apply()
    }

    /** وزن الجوني الافتراضي بالكيلو (750) — قابل للتعديل من الإعدادات المطوية. */
    fun joniWeight(context: Context): Double {
        val value = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getFloat(KEY_JONI_WEIGHT, DEFAULT_JONI_WEIGHT.toFloat()).toDouble()
        return if (value > 0) value else DEFAULT_JONI_WEIGHT
    }

    fun setJoniWeight(context: Context, weight: Double) {
        if (weight <= 0) return
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putFloat(KEY_JONI_WEIGHT, weight.toFloat()).apply()
    }

    fun lastMachine(context: Context): String {
        val saved = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST, null)?.trim()
        val active = activeMachines(context)
        return if (!saved.isNullOrEmpty() && saved in active) saved else active.first()
    }

    fun setLastMachine(context: Context, machine: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST, machine.trim()).apply()
    }
}

/** حسابات وتنسيق الإنتاج — منطق صافي قابل للاختبار. */
object ProductionMath {

    fun sacks(kg: Double, divisor: Double = MachineSettings.DEFAULT_DIVISOR): Double =
        if (divisor > 0) kg / divisor else 0.0

    /** رقم بلا أصفار زائدة: 100 / 25.5 / 3,000 */
    fun number(value: Double): String {
        val rounded = Math.round(value * 100.0) / 100.0
        return if (rounded == Math.floor(rounded)) {
            String.format(Locale.US, "%,d", rounded.toLong())
        } else {
            String.format(Locale.US, "%,.2f", rounded).trimEnd('0').trimEnd('.')
        }
    }

    fun kgText(kg: Double): String = "${number(kg)} كيلو"

    fun sacksText(kg: Double, divisor: Double = MachineSettings.DEFAULT_DIVISOR): String =
        "${number(sacks(kg, divisor))} شيكارة"

    fun joniCount(
        kg: Double, joniWeight: Double = MachineSettings.DEFAULT_JONI_WEIGHT
    ): Double = if (joniWeight > 0) kg / joniWeight else 0.0

    fun joniText(
        kg: Double, joniWeight: Double = MachineSettings.DEFAULT_JONI_WEIGHT
    ): String = "${number(joniCount(kg, joniWeight))} جوني"

    /** مثال: 6,000 كيلو = 200 شيكارة = 8 جوني */
    fun summaryText(
        kg: Double, divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        joniWeight: Double = MachineSettings.DEFAULT_JONI_WEIGHT
    ): String =
        "${kgText(kg)} = ${sacksText(kg, divisor)} = ${joniText(kg, joniWeight)}"

    /** تحويل إدخال بأي وحدة لكيلو: كيلو | شيكارة (×المقسوم) | جوني (×وزن الجوني). */
    fun toKg(
        value: Double, unit: String,
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        joniWeight: Double = MachineSettings.DEFAULT_JONI_WEIGHT
    ): Double = when (unit) {
        "شيكارة" -> value * divisor
        "جوني" -> value * joniWeight
        else -> value
    }

    fun totalKg(entries: List<ProductionEntry>): Double = entries.sumOf { it.kg }

    data class MachineTotal(
        val machine: String, val kg: Double, val count: Int
    ) {
        fun sacks(divisor: Double = MachineSettings.DEFAULT_DIVISOR): Double =
            ProductionMath.sacks(kg, divisor)
    }

    /** مجموع كل مكنة لوحدها، الأكبر وزناً الأول. */
    fun perMachine(entries: List<ProductionEntry>): List<MachineTotal> =
        entries.groupBy { it.machine.trim() }
            .map { (machine, group) ->
                MachineTotal(machine, group.sumOf { it.kg }, group.size)
            }
            .sortedWith(
                compareByDescending<MachineTotal> { it.kg }.thenBy { it.machine }
            )

    data class ColorTotal(val color: String, val kg: Double, val count: Int)

    /** مجموع كل لون لوحده (بلا لون = «من غير لون»)، الأكبر وزناً الأول. */
    fun perColor(entries: List<ProductionEntry>): List<ColorTotal> =
        entries.groupBy { it.color.trim().ifBlank { "من غير لون" } }
            .map { (color, group) ->
                ColorTotal(color, group.sumOf { it.kg }, group.size)
            }
            .sortedWith(
                compareByDescending<ColorTotal> { it.kg }.thenBy { it.color }
            )

    fun inRange(
        entries: List<ProductionEntry>, start: Long?, endExclusive: Long?
    ): List<ProductionEntry> = entries.filter {
        (start == null || it.timestamp >= start) &&
            (endExclusive == null || it.timestamp < endExclusive)
    }.sortedWith(compareBy({ it.timestamp }, { it.id }))

    fun onDay(entries: List<ProductionEntry>, dayTs: Long): List<ProductionEntry> {
        val start = Format.startOfDay(dayTs)
        return inRange(entries, start, start + 24L * 60 * 60 * 1000)
    }

    fun inWeek(entries: List<ProductionEntry>, weekStartTs: Long): List<ProductionEntry> =
        inRange(entries, weekStartTs, WeekReport.weekEndExclusive(weekStartTs))

    fun inMonth(
        entries: List<ProductionEntry>, year: Int, month: Int
    ): List<ProductionEntry> {
        val (start, end) = MonthReport.monthRange(year, month)
        return inRange(entries, start, end)
    }

    /**
     * قسم الإنتاج في أي مشاركة/تقرير — دايماً موجود حتى لو صفر،
     * عشان المهندس يشوف إنه اتراجع. مثال:
     * 🏭 إنتاج اليوم: 3,000 كيلو = 100 شيكارة (4 جواني)
     * • مكنة 1: 1,500 كيلو = 50 شيكارة
     */
    fun sectionText(
        entries: List<ProductionEntry>,
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        label: String = "الإنتاج"
    ): String {
        val total = totalKg(entries)
        val sb = StringBuilder()
        sb.append(
            "🏭 $label: ${summaryText(total, divisor)}"
        )
        for (machine in perMachine(entries)) {
            sb.appendLine()
            sb.append(
                "• ${machine.machine}: ${summaryText(machine.kg, divisor)}"
            )
            // تفصيلة اللون لكل مكنة لما فيه ألوان مسجلة
            val machineEntries = entries.filter {
                it.machine.trim() == machine.machine
            }
            if (machineEntries.any { it.color.isNotBlank() }) {
                for (colorTotal in perColor(machineEntries)) {
                    sb.appendLine()
                    sb.append(
                        "  - ${colorTotal.color}: " +
                            summaryText(colorTotal.kg, divisor)
                    )
                }
            }
        }
        // صافي كل لون لوحده من كل المكن (0.1.12)، وبعده المجموع الكلي
        if (entries.any { it.color.isNotBlank() }) {
            sb.appendLine()
            sb.append("🎨 صافي كل لون (من كل المكن):")
            for (colorTotal in perColor(entries)) {
                sb.appendLine()
                sb.append(
                    "• ${colorTotal.color}: ${summaryText(colorTotal.kg, divisor)}"
                )
            }
            sb.appendLine()
            sb.append("المجموع الكلي: ${summaryText(total, divisor)}")
        }
        return sb.toString()
    }

    /** سطر واحد مختصر للتعليقات والعناوين. */
    fun lineText(
        entries: List<ProductionEntry>,
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        label: String = "الإنتاج"
    ): String = "🏭 $label: ${summaryText(totalKg(entries), divisor)}"
}

/**
 * فهم كلام الإنتاج: «مكنة واحد 750» / «مكنة اتنين سبعمية وخمسين كيلو» /
 * «عملنا 750» (المكنة الافتراضية آخر مكنة) / «مكنة 1 عملت 750 ومكنة 2 عملت 800».
 * الوزن بالكيلو، والشيكارة تتحسب بعدين بالقسمة على المقسوم.
 */
object ProductionParser {

    private val machineWords = setOf(
        "مكنة", "مكنه", "ماكينة", "ماكينه", "المكنة", "المكنه", "خط", "الخط"
    ).map { ArabicText.normalize(it) }.toSet()

    private val verbs = setOf(
        "عملنا", "عملت", "عمل", "طلعنا", "طلعت", "طلع", "انتجنا", "أنتجنا",
        "انتجت", "أنتجت", "خلصنا", "خلصت", "جاب", "جابت", "سجل", "سجلت"
    ).map { ArabicText.normalize(it) }.toSet()

    private val unitWords = setOf(
        "كيلو", "كيلوجرام", "كجم", "جوني", "جواني", "شيكارة", "شيكاره", "شكارة", "شكاره", "شكاير"
    ).map { ArabicText.normalize(it) }.toSet()

    private val fillers = setOf(
        "النهاردة", "النهارده", "اليوم", "وبعدين", "بعدين", "كمان", "يعني",
        "بص", "طيب", "تمام", "دلوقتي", "و", "ثم", "كده", "كدا", "في", "من",
        "الوردية", "وردية", "الشفت", "شفت",
        "رقم", "نمرة", "نمره", "عدد", "برضو", "بردو", "برضه", "حوالي",
        "تقريبا", "تقريباً", "بس", "كمان", "اللي", "دي", "ده", "هو", "هي"
    ).map { ArabicText.normalize(it) }.toSet()

    private val numberWords = mapOf(
        "واحد" to 1, "واحدة" to 1, "واحده" to 1, "اتنين" to 2, "اثنين" to 2,
        "تلاتة" to 3, "تلاته" to 3, "ثلاثة" to 3, "اربعة" to 4, "أربعة" to 4,
        "خمسة" to 5, "خمسه" to 5, "ستة" to 6, "سته" to 6, "سبعة" to 7,
        "سبعه" to 7, "تمانية" to 8, "ثمانية" to 8, "تسعة" to 9, "تسعه" to 9,
        "عشرة" to 10, "عشره" to 10
    ).mapKeys { ArabicText.normalize(it.key) }

    private val ordinals = mapOf(
        "الاولى" to 1, "الأولى" to 1, "الاولي" to 1, "اول" to 1, "أول" to 1,
        "التانية" to 2, "التانيه" to 2, "الثانية" to 2, "تاني" to 2,
        "التالتة" to 3, "التالته" to 3, "الثالثة" to 3, "تالت" to 3,
        "الرابعة" to 4, "الرابعه" to 4, "رابع" to 4,
        "الخامسة" to 5, "الخامسه" to 5, "خامس" to 5,
        "السادسة" to 6, "السادسه" to 6, "سادس" to 6,
        "السابعة" to 7, "السابعه" to 7, "سابع" to 7,
        "التامنة" to 8, "التامنه" to 8, "تامن" to 8,
        "التاسعة" to 9, "التاسعه" to 9, "تاسع" to 9,
        "العاشرة" to 10, "العاشره" to 10, "عاشر" to 10
    ).mapKeys { ArabicText.normalize(it.key) }

    private val machineNumberIntroducers = setOf(
        "رقم", "نمرة", "نمره", "عدد", "نمرتها", "رقمها"
    ).map { ArabicText.normalize(it) }.toSet()

    private data class Token(val original: String, val norm: String)

    fun parse(
        transcript: String,
        machines: List<String> = MachineSettings.DEFAULT_MACHINES,
        defaultMachine: String = machines.firstOrNull() ?: "مكنة 1",
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        joniWeight: Double = MachineSettings.DEFAULT_JONI_WEIGHT
    ): ProductionParseResult {
        val tokens = tokenize(transcript)
        val norms = tokens.map { it.norm }
        val entries = mutableListOf<ParsedProduction>()
        val leftovers = mutableListOf<String>()
        var currentMachine = defaultMachine
        var currentColor = ""
        var i = 0
        var segmentStart = 0

        fun machineNameFor(number: Int): String {
            // لو فيه مكنة مسماة بنفس الرقم نستخدم اسمها، وإلا «مكنة N»
            val byNumber = machines.firstOrNull {
                ArabicText.normalize(it).endsWith(" $number") ||
                    ArabicText.normalize(it) == "مكنه $number"
            }
            return byNumber ?: "مكنة $number"
        }

        while (i < tokens.size) {
            val norm = norms[i]
            if (norm == "|") {
                segmentStart = i + 1
                i++
                continue
            }
            // مكنة + رقم/كلمة رقم
            val bare = if (norm.length > 2 && norm.startsWith("و")) norm.substring(1) else norm
            if (norm in machineWords || bare in machineWords) {
                // «مكنة رقم تلاتة» / «مكنة نمرة ٣» / «المكنة التالتة» / «مكنة 3»
                var j = i + 1
                if (norms.getOrNull(j) in machineNumberIntroducers) j++
                val next = norms.getOrNull(j)
                val number = next?.toIntOrNull() ?: numberWords[next]
                    ?: ordinals[next]
                if (number != null && number in 1..99) {
                    currentMachine = machineNameFor(number)
                    currentColor = ""
                    i = j + 1
                    segmentStart = i
                    continue
                }
                // اسم مكنة مخصص بعد كلمة مكنة؟ سيبه للوزن اللي جاي
                i++
                continue
            }
            // اسم مكنة مخصص مذكور بنصه
            val namedMachine = machines.firstOrNull { machine ->
                val parts = ArabicText.normalize(machine).split(" ")
                    .filter { it.isNotBlank() }
                parts.isNotEmpty() && i + parts.size <= tokens.size &&
                    norms.subList(i, i + parts.size) == parts &&
                    // «مكنة 1» اتعالجت فوق؛ هنا الأسماء المخصصة بس
                    parts.first() !in machineWords
            }
            if (namedMachine != null) {
                currentMachine = namedMachine
                currentColor = ""
                i += ArabicText.normalize(namedMachine).split(" ").size
                segmentStart = i
                continue
            }
            // لون الشغل: «مكنة واحد أخضر 750» / «لون أخضر» / «750 أخضر»
            val colorWord = ProductionColors.canonical(tokens[i].original)
                ?: ProductionColors.canonical(bare)
            if (colorWord != null) {
                if (entries.isNotEmpty() && entries.last().color.isBlank() &&
                    entries.last().machine == currentMachine &&
                    segmentStart == i
                ) {
                    // لون بعد الوزن على طول يخص آخر سطر
                    val last = entries.removeAt(entries.lastIndex)
                    entries.add(last.copy(color = colorWord))
                } else {
                    currentColor = colorWord
                }
                i++
                continue
            }
            if (norm == ArabicText.normalize("لون") ||
                norm == ArabicText.normalize("اللون")
            ) {
                i++
                continue
            }
            if (norm in verbs || bare in verbs || norm in fillers || norm in unitWords) {
                i++
                continue
            }
            // مثنى الوحدة: «جنيتين أسود» = 2 جوني، «شيكارتين» = 2 شيكارة
            val dualUnit = when (bare) {
                ArabicText.normalize("جنيتين"), ArabicText.normalize("جونيين"),
                ArabicText.normalize("جونيتين") -> "جوني"
                ArabicText.normalize("شيكارتين"),
                ArabicText.normalize("شكارتين") -> "شيكارة"
                else -> null
            }
            if (dualUnit != null) {
                val kg = ProductionMath.toKg(2.0, dualUnit, divisor, joniWeight)
                val factor = if (dualUnit == "شيكارة") divisor else joniWeight
                entries.add(
                    ParsedProduction(
                        currentMachine, kg, currentColor,
                        "2 $dualUnit × ${ProductionMath.number(factor)} = " +
                            ProductionMath.kgText(kg)
                    )
                )
                currentColor = ""
                i++
                segmentStart = i
                continue
            }
            // رقم (أرقام أو كلمات) + وحدة/ضرب اختياري:
            // «750» كيلو / «متين شكارة» / «أربع جواني» / «تمنمية في أربعة»
            val amount = readAmount(norms, i)
            if (amount != null) {
                var (value, next) = amount
                var unit = "كيلو"
                var calcNote = ""
                val unitWord = norms.getOrNull(next)
                val unitOf = unitFor(unitWord)
                if (unitOf != null) {
                    unit = unitOf
                    next++
                }
                // ضرب: «تمنمية في أربعة» = 800 × 4 جواني
                val timesWord = norms.getOrNull(next)
                if (timesWord == ArabicText.normalize("في") ||
                    timesWord == "×" || timesWord == "x"
                ) {
                    val second = readAmount(norms, next + 1)
                    if (second != null) {
                        val baseKg = ProductionMath.toKg(value, unit, divisor, joniWeight)
                        val totalKg = baseKg * second.first
                        calcNote = "${ProductionMath.number(baseKg)} × " +
                            "${ProductionMath.number(second.first)} = " +
                            ProductionMath.kgText(totalKg)
                        entries.add(
                            ParsedProduction(
                                currentMachine, totalKg.coerceAtLeast(0.0),
                                currentColor, calcNote
                            )
                        )
                        currentColor = ""
                        i = second.second
                        // وحدة بعد المضروب فيه (جواني) تتخطى
                        if (unitFor(norms.getOrNull(i)) != null) i++
                        segmentStart = i
                        continue
                    }
                }
                val kg = ProductionMath.toKg(value, unit, divisor, joniWeight)
                if (unit != "كيلو") {
                    val factor = if (unit == "شيكارة") divisor else joniWeight
                    calcNote = "${ProductionMath.number(value)} $unit × " +
                        "${ProductionMath.number(factor)} = ${ProductionMath.kgText(kg)}"
                }
                entries.add(
                    ParsedProduction(
                        currentMachine, kg.coerceAtLeast(0.0), currentColor, calcNote
                    )
                )
                currentColor = ""
                i = next
                segmentStart = i
                continue
            }
            // كلام غير مفهوم: يروح للمراجعة بدل ما يضيع
            leftovers.add(tokens[i].original)
            i++
        }
        if (entries.isEmpty() && leftovers.isEmpty() && transcript.isNotBlank()) {
            leftovers.add(transcript.trim())
        }
        return ProductionParseResult(entries, leftovers)
    }

    private fun unitFor(word: String?): String? = when (word) {
        null -> null
        ArabicText.normalize("شيكارة"), ArabicText.normalize("شيكاره"),
        ArabicText.normalize("شكارة"), ArabicText.normalize("شكاره"),
        ArabicText.normalize("شكاير") -> "شيكارة"
        ArabicText.normalize("جوني"), ArabicText.normalize("جواني") -> "جوني"
        ArabicText.normalize("كيلو"), ArabicText.normalize("كيلوجرام"),
        ArabicText.normalize("كجم") -> "كيلو"
        else -> null
    }

    /** رقم عند الموضع: عشري مكتوب أو مبلغ بالكلمات. يرجع (القيمة، الموضع اللي بعده). */
    private fun readAmount(norms: List<String>, index: Int): Pair<Double, Int>? {
        val word = norms.getOrNull(index) ?: return null
        val decimal = word.toDoubleOrNull()
        if (decimal != null && word.any { it.isDigit() }) {
            return decimal to index + 1
        }
        if (AmountParser.isAmountStart(norms, index)) {
            val parsed = AmountParser.parseAmount(norms, index)
            if (parsed != null) return parsed.first.toDouble() to parsed.second
        }
        return null
    }

    /** هل النص ده كلام إنتاج مكن؟ (لتوجيه النوتة) */
    fun looksLikeProduction(text: String): Boolean {
        val normalized = ArabicText.normalize(text)
        val tokens = normalized.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.any { it in machineWords }) return true
        val hasWeightUnit = tokens.any {
            it in setOf("كيلو", "جوني", "جواني", "شيكارة", "شيكاره")
                .map { w -> ArabicText.normalize(w) }
        }
        val hasVerb = tokens.any { it in verbs }
        return hasWeightUnit && (hasVerb || tokens.any { it.toDoubleOrNull() != null })
    }

    private fun tokenize(text: String): List<Token> {
        var cleaned = text
        // أرقام عربية ← غربية
        cleaned = cleaned.map { ch ->
            when (ch) {
                in '٠'..'٩' -> ('0' + (ch - '٠'))
                in '۰'..'۹' -> ('0' + (ch - '۰'))
                else -> ch
            }
        }.joinToString("")
        cleaned = cleaned.replace(Regex("(?<=\\d),(?=\\d{3}\\b)"), "")
        // علامة عشرية بين أرقام تفضل: 750.5
        cleaned = cleaned.replace(Regex("(?<=\\d)\\.(?=\\d)"), "\u0001")
        cleaned = cleaned.replace(Regex("[،,؛;:.؟?\\n]"), " | ")
        cleaned = cleaned.replace("\u0001", ".")
        cleaned = cleaned.replace("×", " × ").replace("*", " × ")
        cleaned = cleaned.replace(Regex("[!\"'«»()\\[\\]{}/\\\\\\-–—_+=]"), " ")
        cleaned = cleaned.replace(Regex("(?<=\\d)(?=[\\u0600-\\u06FF])"), " ")
        cleaned = cleaned.replace(Regex("(?<=[\\u0600-\\u06FF])(?=\\d)"), " ")
        return cleaned.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { Token(it, ArabicText.normalize(it)) }
            .filter { it.norm.isNotEmpty() }
    }
}

/** فترات خانة الإنتاج — نفس نظام اليوم/الأسبوع/الشهر. */
enum class ProductionPeriod(val label: String) {
    TODAY("النهاردة"), WEEK("الأسبوع"), MONTH("الشهر");

    fun range(
        anchor: Long, weekStartDay: Int = Calendar.SATURDAY
    ): Pair<Long, Long> = when (this) {
        TODAY -> {
            val start = Format.startOfDay(anchor)
            start to start + 24L * 60 * 60 * 1000
        }
        WEEK -> {
            val start = WeekReport.weekStart(anchor, weekStartDay)
            start to WeekReport.weekEndExclusive(start)
        }
        MONTH -> {
            val cal = Calendar.getInstance().apply { timeInMillis = anchor }
            MonthReport.monthRange(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
        }
    }

    fun shift(anchor: Long, steps: Int): Long {
        val cal = Calendar.getInstance().apply { timeInMillis = anchor }
        when (this) {
            TODAY -> cal.add(Calendar.DAY_OF_MONTH, steps)
            WEEK -> cal.add(Calendar.DAY_OF_MONTH, steps * 7)
            MONTH -> cal.add(Calendar.MONTH, steps)
        }
        return cal.timeInMillis
    }

    fun rangeLabel(anchor: Long, weekStartDay: Int = Calendar.SATURDAY): String =
        when (this) {
            TODAY -> Format.dayLabel(anchor)
            WEEK -> WeekReport.rangeLabel(WeekReport.weekStart(anchor, weekStartDay))
            MONTH -> Format.monthYearLabel(anchor)
        }

    fun totalLabel(): String = when (this) {
        TODAY -> "إجمالي إنتاج النهاردة"
        WEEK -> "إجمالي إنتاج الأسبوع"
        MONTH -> "إجمالي إنتاج الشهر"
    }

    fun sectionLabel(): String = when (this) {
        TODAY -> "إنتاج اليوم"
        WEEK -> "إنتاج الأسبوع"
        MONTH -> "إنتاج الشهر"
    }
}
