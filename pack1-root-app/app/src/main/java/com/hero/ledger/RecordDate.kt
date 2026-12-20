package com.hero.ledger

import android.app.Activity
import android.app.DatePickerDialog
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/**
 * تاريخ التسجيل: عشان لو نسي يوم، يسجّله بتاريخه بسهولة —
 * النهاردة | امبارح | اختر تاريخ، والتاريخ المختار باين كبير.
 * الوقت بيبقى وقت دلوقتي على اليوم المختار.
 */
object RecordDate {

    fun today(now: Long = System.currentTimeMillis()): Long = now

    fun yesterday(now: Long = System.currentTimeMillis()): Long =
        Calendar.getInstance().apply {
            timeInMillis = now
            add(Calendar.DAY_OF_MONTH, -1)
        }.timeInMillis

    fun isSameDay(a: Long, b: Long): Boolean =
        Format.startOfDay(a) == Format.startOfDay(b)

    fun label(dateMillis: Long, now: Long = System.currentTimeMillis()): String =
        when {
            isSameDay(dateMillis, now) -> "النهاردة — ${Format.dayLabel(dateMillis)}"
            isSameDay(dateMillis, yesterday(now)) ->
                "امبارح — ${Format.dayLabel(dateMillis)}"
            else -> Format.dayLabel(dateMillis)
        }

    /**
     * «امبارح أحمد خد خمسمية» / «أمس مكنة واحد تمنمية»:
     * لو الكلام بيبدأ بامبارح، التاريخ يبقى امبارح والكلمة تتشال.
     * يرجع (التاريخ أو null، النص الباقي).
     */
    /**
     * «بطيخة خد امبارح خمسمية» — امبارح في أي مكان في الجملة
     * (ومفيش النهاردة) يخلي تاريخ الدفعة امبارح ويتشال من النص.
     */
    fun parseAnywhereYesterday(
        transcript: String, now: Long = System.currentTimeMillis()
    ): Pair<Long?, String> {
        val (leading, rest) = parseLeadingYesterday(transcript, now)
        if (leading != null) return leading to rest
        val words = transcript.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        val norms = words.map {
            ArabicText.normalize(it.trim('،', ',', ':', '؛'))
        }
        val yesterdayWords = setOf("امبارح", "امس", "الامس")
        val todayWords = setOf("النهارده", "اليوم")
        if (norms.any { it in yesterdayWords } && norms.none { it in todayWords }) {
            val cleaned = words.filterIndexed { idx, _ -> norms[idx] !in yesterdayWords }
                .joinToString(" ")
            return yesterday(now) to cleaned
        }
        return null to transcript.trim()
    }

    fun parseLeadingYesterday(
        transcript: String, now: Long = System.currentTimeMillis()
    ): Pair<Long?, String> {
        val trimmed = transcript.trim()
        val firstWord = trimmed.split(Regex("\\s+")).firstOrNull() ?: return null to trimmed
        val normalized = ArabicText.normalize(firstWord.trim('،', ',', ':', '؛'))
        if (normalized in setOf("امبارح", "امس", "الأمس", "الامس")) {
            val rest = trimmed.removePrefix(firstWord).trim()
                .trimStart('،', ',', ':', '؛').trim()
            return yesterday(now) to rest
        }
        return null to trimmed
    }
}

/** شريط اختيار تاريخ التسجيل — يتحط فوق شاشات سجّل مصاريف/إنتاج. */
class DateSelectorView(
    private val activity: Activity,
    initialMillis: Long = System.currentTimeMillis(),
    private val onChange: (Long) -> Unit = {}
) : LinearLayout(activity) {

    var dateMillis: Long = initialMillis
        private set

    private val selectedText: TextView
    private val chipsRow: LinearLayout

    init {
        orientation = VERTICAL
        layoutDirection = Lang.direction(context)
        selectedText = Ui.text(
            activity, "", 20f, bold = true, color = Ui.p.primary,
            gravity = Gravity.CENTER
        )
        addView(selectedText, Ui.matchWrap(context = activity))
        chipsRow = LinearLayout(activity).apply {
            orientation = HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        addView(chipsRow, Ui.matchWrap(topMarginDp = 8, context = activity))
        refresh()
    }

    fun setDate(millis: Long) {
        dateMillis = millis
        refresh()
        onChange(millis)
    }

    private fun refresh() {
        selectedText.text = "📅 التسجيل بتاريخ: ${RecordDate.label(dateMillis)}"
        selectedText.contentDescription =
            "تاريخ التسجيل ${RecordDate.label(dateMillis)}"
        chipsRow.removeAllViews()
        val now = System.currentTimeMillis()
        val options = listOf(
            "النهاردة" to RecordDate.today(now),
            "امبارح" to RecordDate.yesterday(now)
        )
        for ((label, millis) in options) {
            val chip = Ui.chip(
                activity, label, RecordDate.isSameDay(dateMillis, millis)
            ).apply {
                minHeight = Ui.dp(context, 56)
                contentDescription = "التسجيل بتاريخ $label"
                setOnClickListener {
                    Vibe.tick(activity)
                    setDate(millis)
                }
            }
            chipsRow.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(activity, 8)
            })
        }
        val pick = Ui.chip(activity, "اختر تاريخ", false).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "اختر تاريخ التسجيل"
            setOnClickListener { pickDate() }
        }
        chipsRow.addView(pick, Ui.weightWrap(1f))
    }

    private fun pickDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = dateMillis }
        DatePickerDialog(
            activity,
            { _, year, month, day ->
                val picked = Calendar.getInstance().apply {
                    timeInMillis = System.currentTimeMillis()
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                }
                setDate(picked.timeInMillis)
            },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }
}
