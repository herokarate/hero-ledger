package com.hero.ledger

/**
 * أوامر صوتية أثناء الإملاء (0.1.11):
 * «حوّل لجدول» / «خلصت كلام» / «خلاص كده» ← وقّف وحوّل لمراجعة.
 * «احفظ» ← وقّف واحفظ على طول (بتأكيد وتراجع).
 * الأمر يتشال من النص قبل التحليل، وباقي الكلام يفضل.
 */
object VoiceCommands {

    enum class Command { CONVERT, SAVE }

    data class Result(val command: Command?, val cleanText: String)

    private val convertPhrases = listOf(
        "حول لجدول", "حوّل لجدول", "حولها لجدول", "اعمل جدول",
        "خلصت كلام", "خلصت الكلام", "خلاص كده", "خلاص كدا",
        "كده خلاص", "كدا خلاص", "انتهيت", "خلصنا"
    )
    private val savePhrases = listOf(
        "احفظ", "احفظ كده", "احفظ كدا", "سجل واحفظ", "احفظهم", "احفظها"
    )

    fun detect(segment: String): Result {
        val normalized = ArabicText.normalize(segment.trim().trim('،', ',', '.', '؛'))
        for (phrase in convertPhrases) {
            val p = ArabicText.normalize(phrase)
            if (normalized == p || normalized.endsWith(" $p")) {
                return Result(Command.CONVERT, stripPhrase(segment, phrase))
            }
        }
        for (phrase in savePhrases) {
            val p = ArabicText.normalize(phrase)
            if (normalized == p || normalized.endsWith(" $p")) {
                return Result(Command.SAVE, stripPhrase(segment, phrase))
            }
        }
        return Result(null, segment)
    }

    private fun stripPhrase(segment: String, phrase: String): String {
        val words = segment.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val phraseWords = phrase.split(Regex("\\s+")).size
        if (words.size <= phraseWords) return ""
        return words.dropLast(phraseWords).joinToString(" ")
            .trim().trimEnd('،', ',', '؛')
    }
}
