package com.hero.ledger

import android.app.Activity
import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.FrameLayout
import java.util.Calendar

/**
 * شاشة المراجعة: الصفوف اللي اتفهمت من الصوت أو النوتة، قابلة للتعديل،
 * مع إجمالي مباشر. لا شيء يُحفظ قبل ضغط «حفظ الكل».
 */
class ReviewActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var rowsContainer: LinearLayout
    private lateinit var totalText: android.widget.TextView
    private var batchDateMillis: Long = System.currentTimeMillis()
    private val rowViews = mutableListOf<RowViews>()
    private var source: String = SOURCE_VOICE
    private lateinit var root: FrameLayout

    private class RowViews(
        val container: View,
        val nameInput: EditText,
        val amountInput: EditText,
        val originalName: String,
        val suggestionButton: Button,
        val warningText: android.widget.TextView,
        val largeWarningText: android.widget.TextView
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        source = intent.getStringExtra(EXTRA_SOURCE) ?: SOURCE_VOICE
        batchDateMillis = intent.getLongExtra(
            EXTRA_DATE, System.currentTimeMillis()
        )
        val transcript = intent.getStringExtra(EXTRA_TRANSCRIPT) ?: ""
        setContentView(buildLayout(transcript))
    }

    private fun buildLayout(transcript: String): View {
        val result = TranscriptParser.parse(transcript, knownNames = db.distinctNames())

        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 14))
        }

        column.addView(Ui.topAppBar(this, "مراجعة قبل الحفظ"))
        column.addView(
            Ui.text(
                this,
                "راجع الأسماء والمبالغ وعدّل أي حاجة غلط، وبعدين دوس «حفظ الكل».",
                17f, color = Ui.MUTED
            )
        )
        column.addView(Ui.spacer(this, 10))

        // النص الأصلي كما سُمع/كُتب
        if (transcript.isNotBlank()) {
            val heardCard = Ui.card(this)
            heardCard.addView(Ui.text(this, "النص اللي اتقال:", 15f, bold = true, color = Ui.MUTED))
            heardCard.addView(Ui.text(this, transcript, 18f))
            column.addView(heardCard, Ui.matchWrap(context = this))
            column.addView(Ui.spacer(this, 10))
        }

        if (result.leftovers.isNotEmpty()) {
            val notice = Ui.card(this).apply {
                background = Ui.rounded(Ui.p.errorContainer, 24, context)
            }
            notice.addView(
                Ui.text(
                    this,
                    "⚠️ فيه كلام ما اتفهمش كويس، حطيناه في سطر تحت عشان تعدّله أو تحذفه — ما ضاعَش حاجة.",
                    17f, bold = true
                )
            )
            column.addView(notice, Ui.matchWrap(context = this))
            column.addView(Ui.spacer(this, 10))
        }

        // تاريخ التسجيل: النهاردة | امبارح | اختر تاريخ — لو نسي يوم يسجّله بتاريخه
        val dateSelector = DateSelectorView(this, batchDateMillis) { millis ->
            batchDateMillis = millis
            refreshDuplicateWarnings()
        }
        column.addView(dateSelector, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        rowsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(rowsContainer, Ui.matchWrap(context = this))

        for (entry in result.entries) {
            addRow(entry.name, entry.amount.toString())
        }
        for (leftover in result.leftovers) {
            addRow(leftover, "")
        }
        if (result.entries.isEmpty() && result.leftovers.isEmpty()) {
            addRow("", "")
        }

        val addRowButton = Ui.secondaryButton(this, "+ ضيف سطر", 18f).apply {
            setOnClickListener {
                addRow("", "0")
                updateTotal()
            }
        }
        column.addView(addRowButton, Ui.matchWrap(topMarginDp = 6, context = this))
        column.addView(Ui.spacer(this, 14))

        totalText = Ui.text(this, "", 24f, bold = true, gravity = Gravity.CENTER).apply {
            background = Ui.rounded(Ui.p.errorContainer, 24, context)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16), Ui.dp(context, 16))
        }
        column.addView(totalText, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        val saveButton = Ui.primaryButton(this, "حفظ الكل", 26f).apply {
            minHeight = Ui.dp(context, 84)
            setOnClickListener { saveAll() }
        }
        column.addView(saveButton, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        val backButton = Ui.secondaryButton(
            this,
            if (source == SOURCE_NOTE) "رجوع للنوتة (النص محفوظ)" else "رجوع من غير حفظ",
            17f
        ).apply { setOnClickListener { finish() } }
        column.addView(backButton, Ui.matchWrap(context = this))

        updateTotal()

        root = Ui.wrapRoot(this, Ui.scrollColumn(this, column))
        return root
    }

    private fun addRow(name: String, amount: String) {
        val card = Ui.card(this)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        val nameInput = Ui.input(this, "الاسم", 20f).apply {
            setText(name)
            setSingleLine(false)
        }
        val amountInput = Ui.input(this, "المبلغ", 20f).apply {
            setText(amount)
            inputType = InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
        }
        val deleteButton = Button(this).apply {
            text = "✕ حذف"
            textSize = 16f
            setTextColor(Ui.DANGER)
            setBackgroundColor(android.graphics.Color.TRANSPARENT)
            minWidth = Ui.dp(context, 52)
            minHeight = Ui.dp(context, 60)
            contentDescription = "حذف السطر"
        }
        // اقتراح الاسم الصحيح المتعلَّم/المعروف — يظهر ولا يُطبَّق إلا بضغطة
        val suggestionButton = Button(this).apply {
            textSize = 17f
            isAllCaps = false
            setTextColor(Ui.ACCENT_DARK)
            background = Ui.rippleBg(context, Ui.p.secondaryContainer, 20, Ui.p.onSecondaryContainer)
            minHeight = Ui.dp(context, 52)
            visibility = View.GONE
        }
        val warningText = Ui.text(
            this,
            "⚠️ ممكن يكون تكرار — نفس الاسم والمبلغ اتسجل في نفس اليوم. " +
                "لو دفعته مرتين فعلاً، احفظ عادي.",
            16f, bold = true, color = Ui.DANGER
        ).apply { visibility = View.GONE }
        val largeWarningText = Ui.text(
            this, "", 16f, bold = true, color = Ui.DANGER
        ).apply {
            visibility = View.GONE
            background = Ui.rounded(Ui.p.errorContainer, 14, context)
            setPadding(
                Ui.dp(context, 12), Ui.dp(context, 10),
                Ui.dp(context, 12), Ui.dp(context, 10)
            )
        }

        val rowViews = RowViews(
            card, nameInput, amountInput, name,
            suggestionButton, warningText, largeWarningText
        )

        val suggestion = if (name.isNotBlank()) {
            db.learnedCanonical(name)
                ?: NameNormalizer.findSuggestion(name, db.canonicalNames())
        } else null
        if (suggestion != null && suggestion != name) {
            suggestionButton.text = "تقصد «$suggestion»؟ دوس هنا لاستخدامه"
            suggestionButton.visibility = View.VISIBLE
            suggestionButton.setOnClickListener {
                nameInput.setText(suggestion)
                nameInput.setSelection(suggestion.length)
                suggestionButton.visibility = View.GONE
                refreshDuplicateWarnings()
                Ui.snackbar(root, "بقى الاسم: $suggestion")
            }
        }

        deleteButton.setOnClickListener {
            rowsContainer.removeView(card)
            this.rowViews.remove(rowViews)
            updateTotal()
            refreshDuplicateWarnings()
            Vibe.delete(this)
            Ui.snackbar(root, "اتحذف السطر")
        }
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) {
                updateTotal()
                refreshDuplicateWarnings()
            }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        amountInput.addTextChangedListener(watcher)
        nameInput.addTextChangedListener(watcher)

        row.addView(nameInput, Ui.weightWrap(1.5f).apply { marginEnd = Ui.dp(this@ReviewActivity, 8) })
        row.addView(amountInput, Ui.weightWrap(1f).apply { marginEnd = Ui.dp(this@ReviewActivity, 8) })
        row.addView(deleteButton)
        card.addView(row)
        card.addView(
            Ui.text(
                this,
                "المصاريف بالجنيه — صفر مسموح",
                14f, color = Ui.MUTED, gravity = Gravity.CENTER
            )
        )
        card.addView(suggestionButton, Ui.matchWrap(topMarginDp = 6, context = this))
        card.addView(warningText, Ui.matchWrap(topMarginDp = 6, context = this))
        card.addView(largeWarningText, Ui.matchWrap(topMarginDp = 6, context = this))
        rowsContainer.addView(card, Ui.matchWrap(topMarginDp = 8, context = this))
        this.rowViews.add(rowViews)
        refreshDuplicateWarnings()
    }

    /** تنبيه التكرار المحتمل — لا يمنع الحفظ أبداً. */
    private fun refreshDuplicateWarnings() {
        if (rowViews.isEmpty()) return
        val batch = rowViews.map {
            it.nameInput.text.toString().trim() to
                (it.amountInput.text.toString().trim().toLongOrNull() ?: 0L)
        }
        val flagged = DuplicateChecker.flaggedIndices(batch, db.entriesOnDay(batchDateMillis))
        // تاريخ كل شخص مرة واحدة لكل تحديث
        val all = db.all()
        val historyCache = mutableMapOf<String, List<Long>>()
        val largeWarnings = LargeAmountChecker.flaggedWarnings(batch) { name ->
            val norm = NameNormalizer.normalizeName(name)
            historyCache.getOrPut(norm) {
                all.filter { NameNormalizer.normalizeName(it.name) == norm }
                    .map { it.amount }
            }
        }
        rowViews.forEachIndexed { index, row ->
            row.warningText.visibility = if (index in flagged) View.VISIBLE else View.GONE
            val large = largeWarnings[index]
            row.largeWarningText.text = large ?: ""
            row.largeWarningText.visibility = if (large != null) View.VISIBLE else View.GONE
        }
    }

    private fun updateTotal() {
        if (!::totalText.isInitialized) return
        var total = 0L
        var count = 0
        for (row in rowViews) {
            val amount = row.amountInput.text.toString().trim().toLongOrNull()
            if (amount != null && amount >= 0) {
                total += amount
                count++
            }
        }
        totalText.text = "الإجمالي: ${Format.moneyWithCurrency(total)}  •  $count عملية"
    }

    private fun saveAll() {
        if (rowViews.isEmpty()) {
            Vibe.error(this)
            Ui.snackbar(root, "مفيش سطور تتحفظ — ضيف سطر الأول")
            return
        }
        val entries = mutableListOf<Entry>()
        for ((index, row) in rowViews.withIndex()) {
            val name = row.nameInput.text.toString().trim()
            val amount = row.amountInput.text.toString().trim().toLongOrNull()
            if (name.isEmpty()) {
                row.nameInput.error = "اكتب الاسم"
                row.nameInput.requestFocus()
                Vibe.error(this)
                Ui.snackbar(root, "فيه سطر من غير اسم — كمّله أو احذفه")
                return
            }
            if (!AmountValidation.isValid(amount)) {
                row.amountInput.error = "المبلغ صفر أو أكتر"
                row.amountInput.requestFocus()
                Vibe.error(this)
                Ui.snackbar(root, "المبلغ عند «$name» مش مكتوب صح — صفر مسموح والسالب لأ، عدّله أو احذف السطر")
                return
            }
            // نفس التاريخ والوقت تقريباً، مع ثانية زيادة لكل سطر لحفظ ترتيب الإملاء
            entries.add(
                Entry(
                    name = name,
                    amount = amount!!,
                    timestamp = batchDateMillis + index * 1000L,
                )
            )
        }
        db.insertAll(entries)
        // تعلّم تصحيحات الأسماء: أي اسم عدّله المستخدم عن المسموع يُحفظ لمرة جاية
        for (row in rowViews) {
            val savedName = row.nameInput.text.toString().trim()
            if (row.originalName.isNotBlank() && savedName != row.originalName) {
                db.rememberNameCorrection(row.originalName, savedName)
            }
        }
        if (source == SOURCE_NOTE) NoteActivity.clearDraft(this)
        VoiceActivity.clearDraft(this)
        Vibe.success(this)
        RecordFlow.showSavedActions(
            this,
            "اتحفظت ${entries.size} عملية بتاريخ " +
                "${RecordDate.label(batchDateMillis)} — الإجمالي " +
                Format.moneyWithCurrency(entries.sumOf { it.amount }),
            productionMode = false,
            dateMillis = batchDateMillis
        )
    }

    companion object {
        const val EXTRA_TRANSCRIPT = "transcript"
        const val EXTRA_SOURCE = "source"
        const val EXTRA_DATE = "record_date"
        const val SOURCE_VOICE = "voice"
        const val SOURCE_NOTE = "note"
    }
}
