package com.hero.ledger

/**
 * تحويل المبالغ المنطوقة بالمصري إلى أرقام.
 * أمثلة مدعومة: خمسمية، ألف وخمسمية، خمسمية وخمسين، ألفين وتلتمية،
 * خمسة آلاف وخمسمية، مية وخمسين، تلاتة آلاف وميتين وخمسة وعشرين،
 * خمسة وعشرين ألف، مية ألف، 500، ٥٠٠.
 * كل الكلمات هنا بصيغتها المُطبَّعة (انظر [ArabicText.normalize]).
 */
object AmountParser {

    private val small = mapOf(
        "صفر" to 0L,
        // آحاد
        "واحد" to 1L, "وحده" to 1L, "واحده" to 1L,
        "اتنين" to 2L, "اثنين" to 2L, "اتنان" to 2L, "اثنان" to 2L,
        "تلاته" to 3L, "ثلاثه" to 3L, "تلات" to 3L, "ثلاث" to 3L,
        "اربعه" to 4L, "اربع" to 4L,
        "خمسه" to 5L, "خمس" to 5L,
        "سته" to 6L, "ست" to 6L,
        "سبعه" to 7L, "سبع" to 7L,
        "تمانيه" to 8L, "ثمانيه" to 8L, "تمن" to 8L, "ثمان" to 8L,
        "تسعه" to 9L, "تسع" to 9L,
        "عشره" to 10L, "عشر" to 10L,
        // مراهقين
        "حداشر" to 11L, "احداشر" to 11L, "احدعشر" to 11L,
        "اتناشر" to 12L, "اثناشر" to 12L, "اتنعشر" to 12L,
        "تلتاشر" to 13L, "ثلاثتاشر" to 13L,
        "اربعتاشر" to 14L,
        "خمستاشر" to 15L,
        "ستاشر" to 16L,
        "سبعتاشر" to 17L,
        "تمنتاشر" to 18L, "ثمانتاشر" to 18L,
        "تسعتاشر" to 19L,
        // عشرات
        "عشرين" to 20L,
        "تلاتين" to 30L, "ثلاثين" to 30L,
        "اربعين" to 40L,
        "خمسين" to 50L,
        "ستين" to 60L,
        "سبعين" to 70L,
        "تمانين" to 80L, "ثمانين" to 80L,
        "تسعين" to 90L,
        // مئات
        "ميه" to 100L, "مايه" to 100L, "مائه" to 100L, "مئه" to 100L,
        "ميتين" to 200L, "متين" to 200L, "مايتين" to 200L, "مائتين" to 200L, "مئتين" to 200L,
        "تلتميه" to 300L, "تلاتميه" to 300L, "ثلاثميه" to 300L, "ثلاثمائه" to 300L,
        "ربعمية" to 400L, "ربعمية" to 400L, "اربعمية" to 400L, "اربعمية" to 400L,
        "خمسمية" to 500L, "خمسمية" to 500L,
        "ستمية" to 600L, "ستمية" to 600L,
        "سبعمية" to 700L, "سبعمية" to 700L,
        "تمنمية" to 800L, "تمنمية" to 800L, "ثمنمية" to 800L, "ثمانمية" to 800L,
        "تسعمية" to 900L, "تسعمية" to 900L
    ).mapKeys { ArabicText.normalize(it.key) }

    private val thousandWords = setOf("الف", "الاف", "تلاف", "تلافات", "الوف").map { ArabicText.normalize(it) }.toSet()
    private val millionWords = setOf("مليون").map { ArabicText.normalize(it) }.toSet()
    private val currencyWords =
        setOf("جنيه", "جنيها", "جنيهات", "جنية").map { ArabicText.normalize(it) }.toSet()
    private val hundredWords =
        setOf("ميه", "مايه", "مائه", "مئه").map { ArabicText.normalize(it) }.toSet()

    /** هل تبدأ كلمة عند هذا الموضع مبلغاً؟ */
    fun isAmountStart(tokens: List<String>, index: Int): Boolean =
        parseAmount(tokens, index) != null

    /**
     * يحاول قراءة مبلغ يبدأ عند [start] في كلمات مُطبَّعة.
     * يرجع (القيمة، أول موضع بعد المبلغ) أو null.
     */
    fun parseAmount(tokens: List<String>, start: Int): Pair<Long, Int>? {
        var total = 0L
        var current = 0L
        var consumed = false
        var i = start

        while (i < tokens.size) {
            val raw = tokens[i]

            // واو عطف لوحدها: تكمل المبلغ فقط لو اللي بعدها رقم
            if (raw == "و") {
                if (consumed && i + 1 < tokens.size && componentAt(tokens, i + 1) != null) {
                    i++
                    continue
                }
                break
            }

            val word = stripWaw(raw)

            // ألف / آلاف كمضاعف للمجموعة الحالية: "خمسة وعشرين ألف" = 25000، "مية ألف" = 100000
            if (word in thousandWords) {
                if (!consumed && current == 0L && total == 0L) {
                    total += 1000L // "ألف" لوحدها
                } else if (current > 0) {
                    total += current * 1000L
                    current = 0
                } else {
                    break // ألف ثانية بلا معنى
                }
                consumed = true
                i++
                if (consumeCurrency(tokens, i)) { i++; break }
                continue
            }
            if (word in millionWords) {
                if (!consumed && current == 0L && total == 0L) {
                    total += 1_000_000L
                } else if (current > 0) {
                    total += current * 1_000_000L
                    current = 0
                } else break
                consumed = true
                i++
                if (consumeCurrency(tokens, i)) { i++; break }
                continue
            }
            if (word == ArabicText.normalize("ألفين") || word == ArabicText.normalize("الفين")) {
                total += 2000L; consumed = true; i++
                if (consumeCurrency(tokens, i)) { i++; break }
                continue
            }
            if (word == ArabicText.normalize("مليونين")) {
                total += 2_000_000L; consumed = true; i++
                if (consumeCurrency(tokens, i)) { i++; break }
                continue
            }

            val component = componentAt(tokens, i) ?: break
            val (value, next) = component
            if (value >= 1000) total += value else current += value
            consumed = true
            i = next

            // "خمسمية جنيه" — العملة تنهي المبلغ
            if (consumeCurrency(tokens, i)) { i++; break }
        }

        val result = total + current
        return if (consumed && result >= 0) Pair(result, i) else null
    }

    private fun consumeCurrency(tokens: List<String>, i: Int): Boolean =
        i < tokens.size && stripWaw(tokens[i]) in currencyWords

    /**
     * مكوّن رقمي واحد عند [i]: أرقام، أو كلمة صغيرة، أو تركيب مثل
     * "تلات مية" (300) و"خمسة آلاف" (5000) و"تلاتة ملايين".
     */
    private fun componentAt(tokens: List<String>, i: Int): Pair<Long, Int>? {
        if (i >= tokens.size) return null
        val word = stripWaw(tokens[i])

        // أرقام مكتوبة: 500 أو 1,500
        val digits = word.replace(",", "").replace("٬", "")
        if (digits.isNotEmpty() && digits.all { it.isDigit() }) {
            val value = digits.toLongOrNull() ?: return null
            if (value < 0) return null
            // "5 آلاف" / "500 ألف" / "2 مليون"
            if (i + 1 < tokens.size) {
                val nextWord = stripWaw(tokens[i + 1])
                if (nextWord in thousandWords && value < 1000) return Pair(value * 1000, i + 2)
                if (nextWord in millionWords && value < 1000) return Pair(value * 1_000_000, i + 2)
            }
            return Pair(value, i + 1)
        }

        val value = small[word] ?: return null

        if (i + 1 < tokens.size) {
            val nextWord = stripWaw(tokens[i + 1])
            // "تلات مية" = 300
            if (nextWord in hundredWords && value in 2..9) return Pair(value * 100, i + 2)
            // "خمسة آلاف" / "عشرة آلاف" / "تلاتة ألف"
            if (nextWord in thousandWords && value <= 10) return Pair(value * 1000, i + 2)
            // "تلاتة ملايين"
            if (nextWord == ArabicText.normalize("ملايين") && value <= 10) {
                return Pair(value * 1_000_000, i + 2)
            }
        }
        return Pair(value, i + 1)
    }

    /** يشيل واو العطف الملزوقة: "وخمسمية" ← "خمسمية"، مع حماية "واحد". */
    private fun stripWaw(word: String): String {
        if (word.length > 1 && word.startsWith("و")) {
            val rest = word.substring(1)
            if (rest in small || rest in thousandWords || rest in millionWords ||
                rest in currencyWords || rest.all { it.isDigit() } ||
                rest == ArabicText.normalize("الفين") || rest == ArabicText.normalize("مليونين")
            ) return rest
        }
        return word
    }
}

/** المبلغ الصالح: صفر أو أكتر — السالب مرفوض. */
object AmountValidation {
    fun isValid(amount: Long?): Boolean = amount != null && amount >= 0
}

/** تطبيع النص العربي للمطابقة فقط — الأسماء تفضل بصيغتها الأصلية في الجدول. */
object ArabicText {
    fun normalize(text: String): String {
        val sb = StringBuilder()
        for (ch in text) {
            when (ch) {
                in '\u064B'..'\u0652', '\u0640', '\u0670' -> Unit // تشكيل وتطويل
                'أ', 'إ', 'آ', 'ٱ' -> sb.append('ا')
                'ة' -> sb.append('ه')
                'ى' -> sb.append('ي')
                'ؤ' -> sb.append('و')
                'ئ' -> sb.append('ي')
                in '٠'..'٩' -> sb.append('0' + (ch - '٠'))
                in '۰'..'۹' -> sb.append('0' + (ch - '۰'))
                else -> sb.append(ch)
            }
        }
        return sb.toString().trim()
    }
}
