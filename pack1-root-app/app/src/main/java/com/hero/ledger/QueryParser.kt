package com.hero.ledger

import java.util.Calendar

/** فترات السؤال الصوتي. الافتراضي عند عدم التحديد: الشهر الحالي، ويُذكر في الإجابة. */
enum class QueryPeriod(val label: String) {
    TODAY("النهاردة"),
    YESTERDAY("امبارح"),
    WEEK("الأسبوع ده"),
    MONTH("الشهر ده"),
    LAST_MONTH("الشهر اللي فات"),
    ALL("كل الفترات");

    /**
     * [من، إلى) بالميللي ثانية — null يعني بلا حد.
     * الأسبوع هو أسبوع الحساب (يبدأ باليوم المختار، الافتراضي السبت)
     * من أوله لآخره، نفس تعريف كشف الأسبوع.
     */
    fun range(
        now: Long = System.currentTimeMillis(),
        weekStartDay: Int = Calendar.SATURDAY
    ): Pair<Long?, Long?> {
        val todayStart = Format.startOfDay(now)
        val dayMs = 24L * 60 * 60 * 1000
        return when (this) {
            TODAY -> todayStart to todayStart + dayMs
            YESTERDAY -> (todayStart - dayMs) to todayStart
            WEEK -> {
                val start = WeekReport.weekStart(now, weekStartDay)
                start to WeekReport.weekEndExclusive(start)
            }
            MONTH -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = now
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val start = Format.startOfDay(cal.timeInMillis)
                cal.add(Calendar.MONTH, 1)
                start to Format.startOfDay(cal.timeInMillis)
            }
            LAST_MONTH -> {
                val cal = Calendar.getInstance().apply {
                    timeInMillis = now
                    set(Calendar.DAY_OF_MONTH, 1)
                }
                val end = Format.startOfDay(cal.timeInMillis)
                cal.add(Calendar.MONTH, -1)
                Format.startOfDay(cal.timeInMillis) to end
            }
            ALL -> null to null
        }
    }

    fun detailedLabel(
        now: Long = System.currentTimeMillis(),
        weekStartDay: Int = Calendar.SATURDAY
    ): String = when (this) {
        TODAY -> "النهاردة (${Format.dayLabel(now)})"
        YESTERDAY -> "امبارح (${Format.dayLabel(now - 24L * 60 * 60 * 1000)})"
        WEEK -> "الأسبوع ده (${WeekReport.rangeLabel(WeekReport.weekStart(now, weekStartDay))})"
        MONTH -> "الشهر ده (${Format.date(now).substring(3)})"
        LAST_MONTH -> {
            val cal = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.MONTH, -1)
            }
            "الشهر اللي فات (${Format.date(cal.timeInMillis).substring(3)})"
        }
        ALL -> "كل الفترات"
    }
}

enum class QueryIntent { PERSON_TOTAL, GRAND_TOTAL, TOP_PERSON, UNKNOWN }

/** السؤال عن المصاريف ولا عن إنتاج المكن؟ */
enum class QueryMetric { EXPENSES, PRODUCTION }

data class ParsedQuery(
    val intent: QueryIntent,
    val period: QueryPeriod,
    val periodExplicit: Boolean,
    /** أشخاص معروفون تم التعرف عليهم في السؤال بصياغتهم الصحيحة. */
    val matchedPersons: List<String>,
    /** أسماء في السؤال غير معروفة في البيانات. */
    val unknownCandidates: List<String>,
    /** أقرب أسماء معروفة للمرشحين غير المعروفين — تُعرض كأزرار بدل التخمين. */
    val closestSuggestions: List<String>,
    val metric: QueryMetric = QueryMetric.EXPENSES,
    /** مكنة محددة في سؤال الإنتاج، بصياغتها في الإعدادات. */
    val matchedMachine: String? = null
)

/**
 * فهم أسئلة مثل: "أحمد عادل خد كام الشهر ده؟" / "إجمالي النهاردة كام؟" /
 * "مين خد أكتر الأسبوع ده؟" — قواعد محلية فقط، بدون أي ذكاء اصطناعي أو سحابة.
 */
object QueryParser {

    private fun norm(text: String): String = NameNormalizer.normalizeName(text)

    private val questionWords = setOf(
        "كام", "قد", "ايه", "إيه", "مين", "خد", "خدوا", "اخد", "أخد", "استلم",
        "قبض", "صرف", "صرفنا", "اجمالي", "إجمالي", "المجموع", "مجموع",
        "الشهر", "الاسبوع", "الأسبوع", "ده", "دي", "النهارده", "النهاردة",
        "اليوم", "امبارح", "امس", "أمس", "اللي", "فات", "الماضي", "الحالي",
        "الكل", "كل", "في", "من", "على", "اكتر", "أكتر", "واحد", "المصاريف",
        "مصاريف", "حساب", "عاوز", "اعرف", "أعرف", "قولي", "قول", "لي", "هو",
        "هي", "بقى", "طيب", "يعني", "لو", "سمحت", "فضلك",
        "انتاج", "إنتاج", "عمل", "عملت", "عملنا", "انتج", "أنتج", "طلع",
        "مكنة", "مكنه", "مكن", "شيكارة", "شيكاره", "شكارة", "كيلو",
        "جوني", "جواني", "واحد", "اتنين", "اثنين", "تلاتة", "أربعة"
    ).map { norm(it) }.toSet()

    fun parse(
        question: String,
        knownNames: List<String>,
        knownMachines: List<String> = emptyList()
    ): ParsedQuery {
        val normalizedQuestion = norm(question)
        val tokens = normalizedQuestion.split(" ").filter { it.isNotBlank() }

        val (period, periodExplicit) = detectPeriod(normalizedQuestion)
        val metric = detectMetric(normalizedQuestion)
        val matchedMachine = if (metric == QueryMetric.PRODUCTION) {
            matchMachine(normalizedQuestion, tokens, knownMachines)
        } else null

        // مين خد أكتر؟
        val isTop = normalizedQuestion.contains(norm("اكتر")) ||
            normalizedQuestion.contains(norm("أكتر"))
        if (isTop) {
            return ParsedQuery(
                QueryIntent.TOP_PERSON, period, periodExplicit,
                emptyList(), emptyList(), emptyList(), metric, matchedMachine
            )
        }

        if (metric == QueryMetric.PRODUCTION) {
            // الإنتاج بالمكن مش بالأشخاص: مكنة محددة أو كل المكن
            return ParsedQuery(
                QueryIntent.GRAND_TOTAL, period, periodExplicit,
                emptyList(), emptyList(), emptyList(), metric, matchedMachine
            )
        }

        // مطابقة الأشخاص المعروفين داخل السؤال
        val matched = matchKnownPersons(normalizedQuestion, tokens, knownNames)

        val isGrand = listOf(
            "اجمالي", "المجموع", "صرفنا", "كل المصاريف", "مجموع المصاريف",
            "اجمالي الانتاج", "مجموع الانتاج", "كل الانتاج"
        ).any { normalizedQuestion.contains(norm(it)) }

        if (matched.isNotEmpty()) {
            return ParsedQuery(
                QueryIntent.PERSON_TOTAL, period, periodExplicit,
                matched, emptyList(), emptyList(), metric
            )
        }

        if (isGrand) {
            return ParsedQuery(
                QueryIntent.GRAND_TOTAL, period, periodExplicit,
                emptyList(), emptyList(), emptyList(), metric
            )
        }

        // اسم غير معروف: استخرج المرشح من باقي الكلمات
        val candidateTokens = tokens.filter { it !in questionWords }
        if (candidateTokens.isEmpty()) {
            return ParsedQuery(
                QueryIntent.UNKNOWN, period, periodExplicit,
                emptyList(), emptyList(), emptyList(), metric
            )
        }
        // تقسيم على واو العطف لأكثر من شخص غير معروف
        val candidates = mutableListOf<String>()
        var current = mutableListOf<String>()
        for (token in candidateTokens) {
            if (token == "و" && current.isNotEmpty()) {
                candidates.add(current.joinToString(" "))
                current = mutableListOf()
            } else {
                current.add(token)
            }
        }
        if (current.isNotEmpty()) candidates.add(current.joinToString(" "))

        val suggestions = candidates.flatMap { candidate ->
            closestNames(candidate, knownNames)
        }.distinct().take(4)

        return ParsedQuery(
            QueryIntent.PERSON_TOTAL, period, periodExplicit,
            emptyList(), candidates, suggestions, metric
        )
    }

    private fun detectMetric(normalizedQuestion: String): QueryMetric {
        val productionWords = listOf(
            "انتاج", "إنتاج", "عملت", "عملنا", "انتج", "أنتج",
            "مكنة", "مكنه", "مكن", "شيكارة", "شيكاره", "شكارة",
            "كيلو", "جوني", "جواني"
        ).map { norm(it) }
        val tokens = normalizedQuestion.split(" ")
        return if (productionWords.any { it in tokens }) {
            QueryMetric.PRODUCTION
        } else {
            QueryMetric.EXPENSES
        }
    }

    private fun matchMachine(
        normalizedQuestion: String,
        tokens: List<String>,
        knownMachines: List<String>
    ): String? {
        // اسم مكنة مخصص كامل داخل السؤال
        for (machine in knownMachines.sortedByDescending { norm(it).length }) {
            val machineNorm = norm(machine)
            if (machineNorm.isNotBlank() && machineNorm in normalizedQuestion) {
                return machine
            }
        }
        // «مكنة واحد» / «مكنة اتنين» / «مكنة 1»
        val machineWords = listOf("مكنة", "مكنه", "مكن").map { norm(it) }
        val numberWords = mapOf(
            "واحد" to 1, "اتنين" to 2, "اثنين" to 2, "تلاتة" to 3,
            "ثلاثة" to 3, "أربعة" to 4, "اربعة" to 4, "خمسة" to 5
        ).mapKeys { norm(it.key) }
        for (i in tokens.indices) {
            if (tokens[i] in machineWords && i + 1 < tokens.size) {
                val next = tokens[i + 1]
                val number = numberWords[next] ?: next.toIntOrNull()
                if (number != null) {
                    return knownMachines.firstOrNull {
                        norm(it) == norm("مكنة $number")
                    } ?: "مكنة $number"
                }
            }
        }
        return null
    }

    private fun detectPeriod(normalizedQuestion: String): Pair<QueryPeriod, Boolean> {
        val q = " $normalizedQuestion "
        fun has(phrase: String) = q.contains(" ${norm(phrase)} ") ||
            normalizedQuestion.contains(norm(phrase))
        return when {
            has("الشهر اللي فات") || has("الشهر الماضي") || has("شهر فات") ->
                QueryPeriod.LAST_MONTH to true
            has("امبارح") || has("امس") || has("البارحة") ->
                QueryPeriod.YESTERDAY to true
            has("النهاردة") || has("اليوم") ->
                QueryPeriod.TODAY to true
            has("الأسبوع") || has("الاسبوع") ->
                QueryPeriod.WEEK to true
            has("الشهر") ->
                QueryPeriod.MONTH to true
            has("الكل") || has("كل الفترات") || has("من الأول") || has("من الاول") ->
                QueryPeriod.ALL to true
            else -> QueryPeriod.MONTH to false // الافتراضي: الشهر الحالي، ويُذكر في الإجابة
        }
    }

    private fun matchKnownPersons(
        normalizedQuestion: String,
        tokens: List<String>,
        knownNames: List<String>
    ): List<String> {
        val found = mutableListOf<Pair<Int, String>>() // الموضع في السؤال، الاسم
        val coveredRanges = mutableListOf<IntRange>()

        // أولاً: الاسم الكامل داخل السؤال (الأطول أولاً لتجنب التداخل)
        val sortedKnown = knownNames.sortedByDescending { norm(it).length }
        for (known in sortedKnown) {
            val knownNorm = norm(known)
            if (knownNorm.isEmpty()) continue
            // مطابقة بحدود كلمات حتى لا يطابق "أحمد عادل" داخل "أحمد عادلل"
            var index = normalizedQuestion.indexOf(knownNorm)
            while (index >= 0) {
                // قبل الاسم: بداية أو مسافة أو واو عطف ملزوقة "ومحمد مصطفى"
                val beforeOk = index == 0 || normalizedQuestion[index - 1] == ' ' ||
                    (normalizedQuestion[index - 1] == 'و' &&
                        (index - 1 == 0 || normalizedQuestion[index - 2] == ' '))
                val afterIndex = index + knownNorm.length
                val afterOk = afterIndex >= normalizedQuestion.length ||
                    normalizedQuestion[afterIndex] == ' '
                if (beforeOk && afterOk) break
                index = normalizedQuestion.indexOf(knownNorm, index + 1)
            }
            if (index >= 0) {
                val range = index until index + knownNorm.length
                if (coveredRanges.none { it.first <= range.last && range.first <= it.last }) {
                    found.add(index to known)
                    coveredRanges.add(range)
                }
            }
        }
        if (found.isNotEmpty()) {
            return found.sortedBy { it.first }.map { it.second }.distinct()
        }

        // ثانياً: الاسم الأول فقط إذا كان فريداً ولا توجد كلمات اسم أخرى
        // ("محمد خد كام؟" نعم — "أحمد عادلل خد كام؟" لا، ده اسم غير مؤكد)
        val candidateTokens = tokens
            .filter { it !in questionWords }
            .map { if (it.length > 2 && it.startsWith("و")) it.substring(1) else it }
        if (candidateTokens.isEmpty()) return emptyList()
        val firstNameCounts = knownNames.groupingBy { norm(it).split(" ").first() }.eachCount()
        val byFirstName = knownNames.associateBy { norm(it).split(" ").first() }
        val persons = mutableListOf<String>()
        for (token in candidateTokens) {
            val known = byFirstName[token]
            if (known == null || token.length < 3 || firstNameCounts[token] != 1) {
                return emptyList() // كلمة اسم غير مؤكدة — لا نخمّن
            }
            if (known !in persons) persons.add(known)
        }
        return persons
    }

    private fun closestNames(candidate: String, knownNames: List<String>): List<String> {
        val candidateNorm = norm(candidate)
        return knownNames
            .map { known ->
                val knownNorm = norm(known)
                val distance = minOf(
                    NameNormalizer.levenshtein(candidateNorm, knownNorm),
                    NameNormalizer.levenshtein(
                        candidateNorm.split(" ").first(),
                        knownNorm.split(" ").first()
                    ) + 1
                )
                known to distance
            }
            .filter { it.second <= maxOf(2, candidateNorm.length / 3) }
            .sortedBy { it.second }
            .map { it.first }
            .take(3)
    }
}

/**
 * مايك شريط البحث في الرئيسية: نفرّق بين سؤال حساب ("حساب أحمد
 * النهاردة كام" / "أحمد خد كام الأسبوع ده" / "إجمالي الشهر كام") يروح
 * لشاشة «اسأل» بإجابته، واسم صافي ("أحمد عادل") يتحط في البحث ويفلتر.
 */
object SearchVoice {

    enum class Kind { QUESTION, NAME }

    data class Result(val kind: Kind, val text: String)

    private fun norm(text: String): String = NameNormalizer.normalizeName(text)

    private val periodWords = listOf(
        "النهاردة", "اليوم", "امبارح", "الأسبوع", "الاسبوع", "الشهر", "الكل"
    ).map { norm(it) }

    fun classify(transcript: String): Result {
        val text = transcript.trim().trim('؟', '?', '.', '،')
        if (text.isEmpty()) return Result(Kind.NAME, text)
        val normalized = norm(text)
        val tokens = normalized.split(" ").filter { it.isNotBlank() }

        val hasKam = norm("كام") in tokens
        val hasGrand = listOf("اجمالي", "إجمالي", "المجموع", "مجموع")
            .any { norm(it) in tokens }
        val hasTop = norm("مين") in tokens
        val startsWithHisab = tokens.firstOrNull() == norm("حساب") ||
            tokens.firstOrNull() == norm("حسابات")
        val hasVerb = listOf(
            "خد", "اخد", "أخد", "استلم", "قبض", "صرف",
            "عمل", "عملت", "عملنا", "انتج", "أنتج", "انتاج", "إنتاج",
            "مكنة", "مكنه", "شيكارة", "شيكاره", "كيلو", "جوني", "جواني"
        ).any { norm(it) in tokens }
        val hasPeriod = periodWords.any { it in tokens }

        if (hasKam || hasGrand || hasTop || startsWithHisab ||
            (hasVerb && hasPeriod)
        ) {
            return Result(Kind.QUESTION, text)
        }

        // اسم صافي: شيل بادئات البحث الكلامية لو موجودة
        var name = text
        for (prefix in listOf("ابحث عن ", "دور على ", "دوّر على ", "بحث ")) {
            if (name.startsWith(prefix)) {
                name = name.removePrefix(prefix).trim()
                break
            }
        }
        return Result(Kind.NAME, name)
    }
}
