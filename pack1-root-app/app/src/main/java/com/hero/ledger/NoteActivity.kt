package com.hero.ledger

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.FrameLayout

/**
 * مسار النوتة: صندوق نص كبير يملي فيه المستخدم بميكروفون الكيبورد
 * (Google/Gboard) أو يكتب/يلصق، وبعدين نفس المحلّل يحوّله لجدول.
 * النص محفوظ كمسودة: لو رجع من شاشة المراجعة أو قفل التطبيق، كلامه ما يضيعش.
 */
class NoteActivity : Activity() {

    private lateinit var noteInput: EditText
    private var productionMode = false
    private val draftKey: String
        get() = if (productionMode) KEY_DRAFT_PRODUCTION else KEY_DRAFT
    private var recordDateMillis: Long = System.currentTimeMillis()
    private lateinit var root: FrameLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        productionMode = intent.getBooleanExtra(EXTRA_PRODUCTION, false)
        intent.getStringExtra(RecordFlow.EXTRA_ORIGIN)?.let {
            RecordFlow.markOrigin(this, it)
        }
        recordDateMillis = intent.getLongExtra(
            EXTRA_DATE, System.currentTimeMillis()
        )
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        // استرجاع المسودة المحفوظة
        val draft = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(draftKey, "") ?: ""
        if (draft.isNotEmpty()) {
            noteInput.setText(draft)
            noteInput.setSelection(draft.length)
            Ui.snackbar(root, "📝 مسودة محفوظة — استرجعنا كلامك اللي فات، كمّل عليه أو امسحه من تحت")
        }
        noteInput.requestFocus()
        // الكيبورد يطلع على طول عشان مايك الكيبورد يبقى جاهز للإملاء
        window.setSoftInputMode(
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        )
        noteInput.post {
            val imm = getSystemService(INPUT_METHOD_SERVICE)
                as InputMethodManager
            imm.showSoftInput(noteInput, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    /** دوسة في مكان فاضي بره صندوق الكتابة تقفل الكيبورد وتكشف زرار الحفظ تحت. */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        if (ev.action == MotionEvent.ACTION_DOWN && ::noteInput.isInitialized &&
            noteInput.hasFocus()
        ) {
            val rect = android.graphics.Rect()
            noteInput.getGlobalVisibleRect(rect)
            if (!rect.contains(ev.rawX.toInt(), ev.rawY.toInt())) {
                noteInput.clearFocus()
                val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
                imm.hideSoftInputFromWindow(noteInput.windowToken, 0)
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun buildLayout(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 14))
        }

        // شريط فوق فيه زرار حفظ واضح — يحفظ والكيبورد مفتوح (0.1.11)
        val topRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        topRow.addView(
            Ui.topAppBar(
                this,
                if (productionMode) "📝 نوتة الإنتاج" else "📝 نوتة المصاريف"
            ),
            Ui.weightWrap(1f)
        )
        val topSaveButton = Ui.primaryButton(this, "✓ حفظ", 20f).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "حفظ النوتة وتحويلها لجدول"
            setOnClickListener { convertToTable() }
        }
        topRow.addView(topSaveButton, LinearLayout.LayoutParams(
            Ui.dp(this, 130), LinearLayout.LayoutParams.WRAP_CONTENT
        ))
        column.addView(topRow, Ui.matchWrap(context = this))
        column.addView(
            Ui.text(
                this,
                if (productionMode) {
                    "دوس على ميكروفون الكيبورد واملي إنتاج، أو اكتب بنفسك. مثال:\n" +
                        "مكنة واحد أخضر تمنمية كيلو، مكنة اتنين سبعمية وخمسين\n" +
                        "أو: مكنة تلاتة متين شكارة\n" +
                        "وقول «احفظ» أو «حوّل لجدول» في الآخر عشان يتحفظ على طول"
                } else {
                    "دوس على ميكروفون الكيبورد واملي مصاريف، أو اكتب بنفسك. مثال:\n" +
                        "أحمد خمسمية وبطيخة خمسمية وزريف\n" +
                        "(الاسم من غير رقم = صفر، يعني حضر وما خدش مصاريف)\n" +
                        "وقول «احفظ» أو «حوّل لجدول» في الآخر عشان يتحفظ على طول"
                },
                17f, color = Ui.MUTED
            )
        )
        column.addView(Ui.spacer(this, 12))
        val dateSelector = DateSelectorView(this, recordDateMillis) { millis ->
            recordDateMillis = millis
        }
        column.addView(dateSelector, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        noteInput = Ui.input(
            this,
            if (productionMode) "املي أو اكتب هنا… مكنة كام عملت كام كيلو ولونها إيه"
            else "املي أو اكتب هنا… مين خد كام",
            22f
        ).apply {
            inputType = InputType.TYPE_CLASS_TEXT or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE or
                InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            gravity = Gravity.TOP or Gravity.START
            minLines = 8
            setLineSpacing(0f, 1.25f)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    // حفظ المسودة أول بأول عشان الإملاء ما يضيعش أبداً
                    getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                        .putString(draftKey, s?.toString() ?: "")
                        .apply()
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        column.addView(
            noteInput,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        column.addView(Ui.spacer(this, 14))

        val convertButton = Ui.primaryButton(this, "تم — حوّل لجدول", 24f).apply {
            minHeight = Ui.dp(context, 80)
            setOnClickListener { convertToTable() }
        }
        column.addView(convertButton, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        val clearButton = Ui.secondaryButton(this, "امسح النوتة وابدأ من جديد", 17f).apply {
            setOnClickListener {
                if (noteInput.text.isBlank()) {
                    Ui.snackbar(root, "النوتة فاضية أصلاً")
                } else {
                    android.app.AlertDialog.Builder(this@NoteActivity)
                        .setTitle("مسح النوتة؟")
                        .setMessage("هيتمسح كل الكلام المكتوب في النوتة. متأكد؟")
                        .setPositiveButton("امسح") { _, _ ->
                            noteInput.setText("")
                            Vibe.delete(this@NoteActivity)
                            Ui.snackbar(root, "اتمسحت النوتة")
                        }
                        .setNegativeButton("لأ، خليها", null)
                        .show()
                }
            }
        }
        column.addView(clearButton, Ui.matchWrap(context = this))

        root = Ui.wrapRoot(this, Ui.scrollColumn(this, column))
        return root
    }

    private fun convertToTable() {
        val text = noteInput.text.toString().trim()
        if (text.isEmpty()) {
            Vibe.error(this)
            Ui.snackbar(root, "النوتة فاضية — املي بميكروفون الكيبورد أو اكتب الأول")
            noteInput.requestFocus()
            return
        }
        // «امبارح أحمد خد خمسمية» — التاريخ يبقى امبارح لوحده
        val (phraseDate, cleanText) = RecordDate.parseAnywhereYesterday(text)
        val batchDate = phraseDate ?: recordDateMillis
        val finalText = cleanText.ifBlank { text }
        // «احفظ»/«حوّل لجدول» في الآخر = حفظ سريع على طول من غير مراجعة،
        // ويشوف النتيجة في آخر عمليات (مع تراجع)
        val command = VoiceCommands.detect(finalText)
        if (command.command != null) {
            quickSave(command.cleanText, batchDate)
            return
        }
        // لا ننهي هذه الشاشة: الرجوع من المراجعة يرجّع النص زي ما هو
        if (productionMode || ProductionParser.looksLikeProduction(finalText)) {
            startActivity(
                Intent(this, ProductionReviewActivity::class.java)
                    .putExtra(ProductionReviewActivity.EXTRA_TRANSCRIPT, finalText)
                    .putExtra(ProductionReviewActivity.EXTRA_DATE, batchDate)
            )
        } else {
            startActivity(
                Intent(this, ReviewActivity::class.java)
                    .putExtra(ReviewActivity.EXTRA_TRANSCRIPT, finalText)
                    .putExtra(ReviewActivity.EXTRA_SOURCE, ReviewActivity.SOURCE_NOTE)
                    .putExtra(ReviewActivity.EXTRA_DATE, batchDate)
            )
        }
    }

    /**
     * حفظ سريع من النوتة: تحليل وحفظ فوراً بلا شاشة مراجعة.
     * اللي اتفهم يتحفظ، واللي ما اتفهمش يفضل في مسودة النوتة
     * مع تنبيه بعدده في الرسالة.
     */
    private fun quickSave(text: String, batchDate: Long) {
        if (text.isBlank()) {
            Ui.snackbar(root, "مفيش كلام يتحفظ — املي الأول وبعدين قول «احفظ»")
            return
        }
        val db = LedgerDb(this)
        val isProduction = productionMode ||
            ProductionParser.looksLikeProduction(text)
        if (isProduction) {
            val result = ProductionParser.parse(
                text, MachineSettings.machines(this),
                MachineSettings.lastMachine(this),
                MachineSettings.divisor(this), MachineSettings.joniWeight(this)
            )
            if (result.entries.isEmpty()) {
                Ui.snackbar(
                    root,
                    "ما فهمتش إنتاج من الكلام ده — راجعه أو دوس «تم — حوّل لجدول»"
                )
                return
            }
            val ids = result.entries.mapIndexed { index, parsed ->
                db.insertProduction(
                    ProductionEntry(
                        machine = parsed.machine, kg = parsed.kg,
                        timestamp = batchDate + index * 1000L,
                        color = parsed.color
                    )
                )
            }
            result.entries.forEach {
                MachineSettings.addMachine(this, it.machine)
            }
            result.entries.lastOrNull()?.let {
                MachineSettings.setLastMachine(this, it.machine)
            }
            finishQuickSave(
                message = "✅ اتحفظ الإنتاج على طول: " +
                    ProductionMath.summaryText(
                        result.entries.sumOf { it.kg },
                        MachineSettings.divisor(this)
                    ) + leftoverWarning(result.leftovers),
                leftovers = result.leftovers,
                undo = { ids.forEach { db.deleteProduction(it) } }
            )
        } else {
            val result = TranscriptParser.parse(
                text, knownNames = db.distinctNames()
            )
            val valid = result.entries.filter { it.name.isNotBlank() }
            if (valid.isEmpty()) {
                Ui.snackbar(
                    root,
                    "ما فهمتش أسماء ومبالغ من الكلام ده — راجعه أو دوس «تم — حوّل لجدول»"
                )
                return
            }
            val ids = valid.mapIndexed { index, parsed ->
                db.insert(
                    Entry(
                        name = parsed.name, amount = parsed.amount,
                        timestamp = batchDate + index * 1000L
                    )
                )
            }
            finishQuickSave(
                message = "✅ اتحفظت ${valid.size} عملية على طول — الإجمالي " +
                    Format.moneyWithCurrency(valid.sumOf { it.amount }) +
                    leftoverWarning(result.leftovers),
                leftovers = result.leftovers,
                undo = { ids.forEach { db.delete(it) } }
            )
        }
    }

    private fun leftoverWarning(leftovers: List<String>): String =
        if (leftovers.isEmpty()) ""
        else " — ⚠️ ${leftovers.size} جزء ما اتفهمش وفضل في النوتة"

    private fun finishQuickSave(
        message: String, leftovers: List<String>, undo: () -> Unit
    ) {
        // اللي ما اتفهمش يفضل في المسودة؛ الباقي يتمسح
        val remaining = leftovers.joinToString("، ")
        noteInput.setText(remaining)
        getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(draftKey, remaining).apply()
        Vibe.success(this)
        Ui.snackbar(root, message, actionLabel = "تراجع", onAction = {
            undo()
            Vibe.delete(this)
            Ui.snackbar(root, "اتلغى الحفظ — رجعنا زي ما كنا")
        }, durationMs = 8000)
    }

    companion object {
        const val PREFS = "hero_ledger"
        const val KEY_DRAFT = "note_draft"
        const val KEY_DRAFT_PRODUCTION = "note_draft_production"
        const val EXTRA_PRODUCTION = "note_production"
        const val EXTRA_DATE = "note_date"

        fun clearDraft(context: Context) {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .remove(KEY_DRAFT).remove(KEY_DRAFT_PRODUCTION).apply()
        }
    }
}
