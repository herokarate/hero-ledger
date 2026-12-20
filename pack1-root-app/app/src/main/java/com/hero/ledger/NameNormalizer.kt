package com.hero.ledger

/**
 * توحيد الأسماء العربية: أحمد/احمد، فاطمة/فاطمه، على/علي — نفس الشخص.
 * الاقتراح يظهر للمستخدم دائماً ولا يُطبَّق بصمت أبداً.
 */
object NameNormalizer {

    /** صيغة موحدة للمطابقة فقط: همزات، ة/ه، ي/ى، تشكيل، مسافات زائدة. */
    fun normalizeName(name: String): String =
        ArabicText.normalize(name)
            .replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

    /**
     * يبحث عن اسم معروف يطابق [name] بعد التوحيد، أو قريب منه جداً
     * (اختلاف حرف واحد) — ويرجعه كاقتراح، أو null.
     */
    fun findSuggestion(name: String, knownNames: List<String>): String? {
        val normalized = normalizeName(name)
        if (normalized.isEmpty()) return null
        // مطابقة تامة بعد التوحيد لكن بصياغة مختلفة
        for (known in knownNames) {
            if (known != name && normalizeName(known) == normalized) return known
        }
        // قريب جداً: اختلاف حرف واحد في الاسم كله (لأسماء ليست قصيرة جداً)
        if (normalized.length >= 4) {
            var best: String? = null
            var bestDistance = Int.MAX_VALUE
            for (known in knownNames) {
                val knownNorm = normalizeName(known)
                if (knownNorm == normalized) continue
                val distance = levenshtein(normalized, knownNorm)
                if (distance == 1 && distance < bestDistance) {
                    best = known
                    bestDistance = distance
                }
            }
            if (best != null) return best
        }
        return null
    }

    fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        var previous = IntArray(b.length + 1) { it }
        var current = IntArray(b.length + 1)
        for (i in 1..a.length) {
            current[0] = i
            for (j in 1..b.length) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                current[j] = minOf(
                    current[j - 1] + 1,
                    previous[j] + 1,
                    previous[j - 1] + cost
                )
            }
            val tmp = previous; previous = current; current = tmp
        }
        return previous[b.length]
    }
}
