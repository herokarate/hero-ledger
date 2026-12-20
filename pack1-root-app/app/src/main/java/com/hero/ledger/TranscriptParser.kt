package com.hero.ledger

data class ParsedEntry(
    val name: String,
    val amount: Long,
    /** عدد الإنتاج فقط — صفر لو العملية مصاريف بس. */
    val production: Long = 0
)

data class ParseResult(
    val entries: List<ParsedEntry>,
    /** كلام لم يُفهم — يظهر في شاشة المراجعة كسطر قابل للتعديل، لا يُحذف أبداً بصمت. */
    val leftovers: List<String>
)

/**
 * تقسيم الإملاء الصوتي إلى عمليات: الاسم + فعل (خد/استلم/قبض...) + المبلغ.
 * مثال: "أحمد عادل خد خمسمية جنيه محمد مصطفى خد خمسمية فلان خد ألف"
 * ← ثلاث عمليات. يدعم أيضاً غياب الفعل: "أحمد عادل خمسمية".
 */
object TranscriptParser {

    private val verbs = setOf(
        "خد", "اخد", "أخد", "اخذ", "أخذ", "استلم", "قبض", "صرف",
        "خدت", "اخدت", "استلمت", "قبضت", "صرفت",
        "حصل", "حصلت", "اتصرف", "اتصرفله", "اتصرفت"
    ).map { ArabicText.normalize(it) }.toSet()

    /** كلمات بعد الفعل المركّب: «حصل على»، «اتصرف له» */
    private val verbParticles = setOf("على", "علي", "له", "لها", "ليه")
        .map { ArabicText.normalize(it) }.toSet()

    /** أفعال الإنتاج: "أحمد عمل خمسين قطعة" / "أنتج" / "طلّع". */
    private val productionVerbs = setOf(
        "عمل", "عملت", "أنتج", "انتج", "أنتجت", "انتجت",
        "طلع", "طلّع", "طلعت", "صنع", "صنعت", "خلص", "خلّص", "خلصت"
    ).map { ArabicText.normalize(it) }.toSet()

    /** كلمات وحدة اختيارية بعد عدد الإنتاج. */
    private val unitWords = setOf(
        "قطعة", "قطعه", "قطع", "كرتونة", "كرتونه", "كراتين", "متر", "أمتار",
        "امتار", "وحدة", "وحده", "وحدات", "حبة", "حبه", "علبة", "علبه", "علب",
        "كيلو", "طن", "شوال", "جوال", "صندوق", "صناديق"
    ).map { ArabicText.normalize(it) }.toSet()

    private val fillers = setOf(
        "النهاردة", "النهارده", "اليوم", "وبعدين", "بعدين", "كمان", "يعني",
        "بص", "طيب", "اه", "آه", "ايوه", "أيوه", "ماشي", "تمام", "دلوقتي",
        "حالا", "حالاً", "و", "ثم", "كده", "كدا", "يلا", "ها", "برضو", "بردو", "برضه", "حوالي", "تقريبا",
        "امبارح", "أمس", "امس", "الأمس", "الامس", "جنيه", "جنيها", "جنيهات"
    ).map { ArabicText.normalize(it) }.toSet()

    /** كلمات تُتخطى بين الفعل والمبلغ: "خد مبلغ خمسمية" */
    private val amountIntro = setOf(
        "مبلغ", "فلوس", "قيمه", "قيمة", "ماله", "فلوسه", "حقه", "مرتبه",
        "النهاردة", "النهارده", "اليوم", "امبارح", "أمس", "امس",
        "على", "علي", "له", "لها", "ليه"
    )
        .map { ArabicText.normalize(it) }.toSet()

    /** أسماء تبدأ بواو أصلية — لا نشيل الواو منها. */
    private val wawNames = setOf(
        "وليد", "وجيه", "وسام", "وائل", "وحيد", "وفاء", "ولاء", "وعد",
        "وسيم", "وجدي", "وافي", "وليم", "وداد", "وصفي", "وهبة", "وهبه"
    ).map { ArabicText.normalize(it) }.toSet()

    private data class Token(val original: String, val norm: String)

    fun parse(
        transcript: String,
        extraUnitWord: String = "",
        productionMode: Boolean = false,
        knownNames: List<String> = emptyList()
    ): ParseResult {
        val units = if (extraUnitWord.isBlank()) unitWords
        else unitWords + ArabicText.normalize(extraUnitWord)
        knownNamesCache = knownNames
        val tokens = tokenize(transcript)
        val norms = tokens.map { it.norm }
        val entries = mutableListOf<ParsedEntry>()
        val leftovers = mutableListOf<String>()
        val leftoverBuffer = mutableListOf<Token>()

        fun flushLeftover() {
            if (leftoverBuffer.isEmpty()) return
            val words = leftoverBuffer.filter { it.norm !in fillers }
            // اسم لوحده من غير مبلغ: عملية بصفر تظهر في المراجعة للتعديل
            val nameOnly = words.size in 1..8 &&
                words.none { it.norm in verbs } &&
                words.none { AmountParser.isAmountStart(listOf(it.norm), 0) }
            // كلمات نفي/إشارة مش أسماء ناس: «كلام مش مفهوم خالص هنا»
            // يفضل كلام غير مفهوم في المراجعة، ما يتحولش لشخص بصفر.
            val notNames = setOf("مش", "لا", "ما", "خالص", "هنا", "كلام", "مفهوم")
                .map { ArabicText.normalize(it) }.toSet()
            if (nameOnly && words.none { it.norm in notNames }) {
                val names = splitNames(words)
                // الاسم الواحد ١-٣ كلمات؛ أطول من كده جملة مش اسم
                if (names.isNotEmpty() &&
                    names.all { it.split(" ").size <= 3 }
                ) {
                    // كل اسم لوحده من غير رقم = صفر قدامه (حضر وما خدش)
                    for (name in names) {
                        entries.add(ParsedEntry(name = name, amount = 0, production = 0))
                    }
                    leftoverBuffer.clear()
                    return
                }
            }
            leftovers.add(leftoverBuffer.joinToString(" ") { it.original })
            leftoverBuffer.clear()
        }

        // عملية إنتاج بعد مصاريف نفس الشخص (أو العكس) تتدمج في سطر واحد
        fun addEntry(rawEntry: ParsedEntry) {
            val last = entries.lastOrNull()
            // "أحمد خد خمسمية وعمل خمسين": الفعل التاني بلا اسم = نفس الشخص
            val entry = if (rawEntry.name.isBlank() && last != null) {
                rawEntry.copy(name = last.name)
            } else {
                rawEntry
            }
            if (last != null &&
                NameNormalizer.normalizeName(last.name) ==
                NameNormalizer.normalizeName(entry.name) &&
                ((last.production == 0L && entry.amount == 0L && entry.production > 0) ||
                    (last.amount == 0L && entry.production == 0L && entry.amount > 0))
            ) {
                entries[entries.lastIndex] = last.copy(
                    amount = last.amount + entry.amount,
                    production = last.production + entry.production
                )
            } else {
                entries.add(entry)
            }
        }

        var i = 0
        while (i < tokens.size) {
            // حد جملة (فاصلة/نقطة/سطر): اللي قبله اسم لوحده يبقى صفر
            if (norms[i] == "|") { flushLeftover(); i++; continue }
            // تخطي الحشو في بداية كل عملية
            if (norms[i] in fillers) { i++; continue }

            // ابحث عن فعل خلال أول 5 كلمات (اسم 1-4 + فعل)
            var verbIndex = -1
            var amountIndex = -1
            var isProduction = false
            var j = i
            while (j < tokens.size && j - i <= 4 && norms[j] != "|") {
                // واو عطف ملزوقة في الفعل: "وعمل" / "وخد"
                val bare = if (norms[j].length > 2 && norms[j].startsWith("و")) {
                    norms[j].substring(1)
                } else {
                    norms[j]
                }
                if (norms[j] in productionVerbs || bare in productionVerbs) {
                    // الإنتاج بقى بالمكن في خانته — كلام إنتاج أشخاص يروح
                    // للمراجعة ككلام غير مفهوم بدل ما يتسجل قدام اسم
                    verbIndex = j; isProduction = true; break
                }
                if (norms[j] in verbs || bare in verbs) { verbIndex = j; break }
                if (AmountParser.isAmountStart(norms, j)) { amountIndex = j; break }
                j++
            }

            // مبلغ الأول وبعده «لـ + اسم»: «خمسمية جنيه لبطيخة»
            val amountFirst = if (amountIndex == i) {
                val parsedFirst = AmountParser.parseAmount(norms, i)
                if (parsedFirst != null) {
                    var k = parsedFirst.second
                    if (k < tokens.size && norms[k] in
                        setOf("جنيه", "جنيها").map { ArabicText.normalize(it) }
                    ) k++
                    val nameToken = tokens.getOrNull(k)
                    if (nameToken != null && nameToken.original.startsWith("ل") &&
                        nameToken.original.length > 2 &&
                        norms[k] !in verbs && norms[k] !in fillers
                    ) {
                        flushLeftover()
                        addEntry(
                            ParsedEntry(
                                name = cleanName(
                                    listOf(
                                        Token(
                                            nameToken.original.substring(1),
                                            ArabicText.normalize(
                                                nameToken.original.substring(1)
                                            )
                                        )
                                    )
                                ),
                                amount = parsedFirst.first
                            )
                        )
                        i = k + 1
                        true
                    } else false
                } else false
            } else false
            if (amountFirst) continue

            when {
                verbIndex >= 0 && isProduction -> {
                    leftoverBuffer.addAll(tokens.subList(i, verbIndex + 1))
                    i = verbIndex + 1
                }
                verbIndex >= 0 -> {
                    var amountStart = verbIndex + 1
                    while (amountStart < tokens.size && norms[amountStart] in amountIntro) amountStart++
                    val parsed = if (amountStart < tokens.size) {
                        AmountParser.parseAmount(norms, amountStart)
                    } else null
                    if (parsed != null) {
                        flushLeftover()
                        val next = parsed.second
                        val names = splitNames(tokens.subList(i, verbIndex))
                        // أسماء قبل صاحب المبلغ من غير رقم = صفر لكل واحد
                        for (zeroName in names.dropLast(1)) {
                            addEntry(ParsedEntry(zeroName, 0, 0))
                        }
                        addEntry(
                            ParsedEntry(
                                name = names.lastOrNull() ?: "",
                                amount = parsed.first,
                                production = 0
                            )
                        )
                        i = next
                    } else if (amountStart >= tokens.size || norms[amountStart] == "|") {
                        // اسم + فعل من غير مبلغ: صفر تلقائياً، قابل للتعديل في المراجعة
                        flushLeftover()
                        for (zeroName in splitNames(tokens.subList(i, verbIndex))) {
                            addEntry(ParsedEntry(zeroName, 0, 0))
                        }
                        i = amountStart
                    } else {
                        // فعل وبعده كلام غير مفهوم: يروح للمراجعة بدل ما يضيع
                        leftoverBuffer.addAll(tokens.subList(i, verbIndex + 1))
                        i = verbIndex + 1
                    }
                }
                amountIndex >= 0 -> {
                    val parsed = AmountParser.parseAmount(norms, amountIndex)!!
                    // وحدة إنتاج بعد الرقم: ده كلام إنتاج مكن، مش مصاريف شخص
                    val unitAfter = parsed.second < tokens.size &&
                        norms[parsed.second] in units
                    if (unitAfter) {
                        leftoverBuffer.addAll(tokens.subList(i, parsed.second + 1))
                        i = parsed.second + 1
                    } else {
                        flushLeftover()
                        // «أحمد خمسمية وبطيخة وزريف متين»: بطيخة من غير رقم = صفر،
                        // وزريف صاحب الرقم. كل اسم يتبعه رقم = صف لوحده.
                        val names = splitNames(tokens.subList(i, amountIndex))
                        for (zeroName in names.dropLast(1)) {
                            addEntry(ParsedEntry(zeroName, 0, 0))
                        }
                        addEntry(
                            ParsedEntry(
                                name = names.lastOrNull() ?: "",
                                amount = parsed.first,
                                production = 0
                            )
                        )
                        i = parsed.second
                    }
                }
                else -> {
                    leftoverBuffer.add(tokens[i])
                    i++
                }
            }
        }
        flushLeftover()
        return ParseResult(entries, leftovers)
    }

    private var knownNamesCache: List<String> = emptyList()

    /**
     * تقسيم سلسلة أسماء ورا بعض (0.1.12): «بطيخة وزريف» اسمين،
     * والأسماء المعروفة متعددة الكلمات تفضل متماسكة بالترسيخ عليها.
     * الواو الملزوقة في أول اسم جديد علامة بداية شخص جديد،
     * إلا أسماء الواو الأصلية (وليد/وجيه…).
     */
    private fun splitNames(nameTokens: List<Token>): List<String> {
        val words = nameTokens.filter { it.norm !in fillers }
        if (words.isEmpty()) return emptyList()
        // ترسيخ على أسماء معروفة: تقسيم كامل لأسماء محفوظة لو أمكن
        if (knownNamesCache.isNotEmpty()) {
            val knownNorms = knownNamesCache.map {
                NameNormalizer.normalizeName(it) to it
            }
            fun partition(from: Int): List<String>? {
                if (from >= words.size) return emptyList()
                for (end in words.size downTo from + 1) {
                    val candidate = words.subList(from, end)
                        .mapIndexed { idx, token ->
                            if (idx == 0) stripWaw(token) else token.original
                        }.joinToString(" ")
                    val match = knownNorms.firstOrNull {
                        it.first == NameNormalizer.normalizeName(candidate)
                    }
                    if (match != null) {
                        val rest = partition(end)
                        if (rest != null) return listOf(match.second) + rest
                    }
                }
                return null
            }
            partition(0)?.let { if (it.isNotEmpty()) return it }
        }
        val segments = mutableListOf<MutableList<Token>>()
        var current = mutableListOf<Token>()
        for ((index, token) in words.withIndex()) {
            val startsNew = index > 0 && token.original.startsWith("و") &&
                token.original.length > 2 && token.norm !in wawNames &&
                current.isNotEmpty()
            if (startsNew) {
                segments.add(current)
                current = mutableListOf(token)
            } else {
                current.add(token)
            }
        }
        if (current.isNotEmpty()) segments.add(current)
        return segments.map { cleanName(it) }.filter { it.isNotBlank() }
    }

    private fun stripWaw(token: Token): String =
        if (token.original.length > 2 && token.original.startsWith("و") &&
            token.norm !in wawNames
        ) token.original.substring(1) else token.original

    private fun cleanName(nameTokens: List<Token>): String {
        val cleaned = nameTokens
            .filter { it.norm !in fillers }
            .map { it.original }
            .toMutableList()
        // شيل واو العطف الملزوقة من أول الاسم: "ومحمد" ← "محمد"
        if (cleaned.isNotEmpty()) {
            val first = cleaned[0]
            val firstNorm = ArabicText.normalize(first)
            if (first.length > 2 && first.startsWith("و") && firstNorm !in wawNames) {
                cleaned[0] = first.substring(1)
            }
        }
        // الاسم 4 كلمات بحد أقصى — الزيادة من الأول غالباً حشو
        val trimmed = if (cleaned.size > 4) cleaned.takeLast(4) else cleaned
        val joined = trimmed.joinToString(" ").trim()
        // اسم معروف من التاريخ (لقب أو اسم كامل) يبقى بصيغته المحفوظة
        val known = knownNamesCache.firstOrNull {
            NameNormalizer.normalizeName(it) == NameNormalizer.normalizeName(joined)
        }
        return known ?: joined
    }

    private fun tokenize(text: String): List<Token> {
        var cleaned = text
        // فاصلة الآلاف بين أرقام ليست فاصل جمل: "1,000" تفضل رقماً واحداً
        cleaned = cleaned.replace(Regex("(?<=\\d),(?=\\d)"), "")
        // فواصل الجمل: علامة حد حتى لا يبتلع اسمٌ الاسمَ اللي بعده
        cleaned = cleaned.replace(Regex("[،,؛;:.؟?\\n]"), " | ")
        cleaned = cleaned.replace(Regex("[!\"'«»()\\[\\]{}/\\\\\\-–—_+=*]"), " ")
        // افصل الأرقام الملزوقة في الحروف: "500جنيه" ← "500 جنيه"
        cleaned = cleaned.replace(Regex("(?<=\\d)(?=[\\u0600-\\u06FF])"), " ")
        cleaned = cleaned.replace(Regex("(?<=[\\u0600-\\u06FF])(?=\\d)"), " ")
        return cleaned.split(Regex("\\s+"))
            .filter { it.isNotBlank() }
            .map { Token(it, ArabicText.normalize(it)) }
            .filter { it.norm.isNotEmpty() }
    }
}
