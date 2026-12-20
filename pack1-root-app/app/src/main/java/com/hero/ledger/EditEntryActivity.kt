package com.hero.ledger

import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.view.View
import android.widget.ArrayAdapter
import android.widget.AutoCompleteTextView
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Toast
import java.util.Calendar

/** إضافة يدوية أو تعديل عملية: الاسم (بإكمال تلقائي) والمبلغ والتاريخ والوقت. */
class EditEntryActivity : Activity() {

    private lateinit var db: LedgerDb
    private var existing: Entry? = null
    private var timestamp: Long = System.currentTimeMillis()

    private lateinit var nameInput: AutoCompleteTextView
    private lateinit var amountInput: EditText
    private lateinit var noteInput: EditText
    private lateinit var dateButton: Button
    private lateinit var timeButton: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        intent.getStringExtra(RecordFlow.EXTRA_ORIGIN)?.let {
            RecordFlow.markOrigin(this, it)
        }
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        timestamp = intent.getLongExtra(EXTRA_DATE, System.currentTimeMillis())
        val id = intent.getLongExtra(EXTRA_ID, 0)
        if (id > 0) {
            existing = db.getById(id)
            existing?.let { timestamp = it.timestamp }
        }
        setContentView(buildLayout())
    }

    private fun buildLayout(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 14))
        }

        column.addView(
            Ui.topAppBar(
                this,
                if (existing == null) "إضافة عملية يدوياً" else "تعديل العملية"
            )
        )
        column.addView(Ui.spacer(this, 16))

        column.addView(Ui.text(this, "الاسم", 18f, bold = true))
        nameInput = AutoCompleteTextView(this).apply {
            hint = "مين اللي خد؟"
            textSize = 22f
            setTextColor(Ui.TEXT)
            setHintTextColor(Ui.MUTED)
            background = Ui.rounded(Ui.p.surfaceContainerHighest, 16, context, Ui.p.outlineVariant)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 14), Ui.dp(context, 16), Ui.dp(context, 14))
            minHeight = Ui.dp(context, 64)
            layoutDirection = Lang.direction(context)
            textDirection = View.TEXT_DIRECTION_RTL
            threshold = 1
            setAdapter(
                ArrayAdapter(
                    this@EditEntryActivity,
                    android.R.layout.simple_dropdown_item_1line,
                    db.canonicalNames()
                )
            )
            existing?.let { setText(it.name) }
        }
        column.addView(nameInput, Ui.matchWrap(topMarginDp = 6, context = this))

        // أشخاص متكررين: دوسة واحدة تملأ الاسم
        val frequent = FrequentPeople.topNames(db.all(), limit = 6)
        if (existing == null && frequent.isNotEmpty()) {
            column.addView(
                Ui.text(this, "الأكثر تكراراً — دوس على الاسم:", 15f, color = Ui.MUTED),
                Ui.matchWrap(topMarginDp = 10, context = this)
            )
            val peopleRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
            }
            for (person in frequent) {
                val chip = Ui.chip(this, person, false).apply {
                    setOnClickListener {
                        nameInput.setText(person)
                        nameInput.setSelection(person.length)
                        amountInput.requestFocus()
                    }
                }
                peopleRow.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = Ui.dp(this@EditEntryActivity, 8) }
                )
            }
            column.addView(
                android.widget.HorizontalScrollView(this).apply {
                    isHorizontalScrollBarEnabled = false
                    addView(peopleRow)
                },
                Ui.matchWrap(topMarginDp = 8, context = this)
            )
        }
        column.addView(Ui.spacer(this, 14))

        column.addView(Ui.text(this, "المبلغ (جنيه)", 18f, bold = true))
        amountInput = Ui.input(this, "كام؟", 24f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            existing?.let { setText(it.amount.toString()) }
        }
        column.addView(amountInput, Ui.matchWrap(topMarginDp = 6, context = this))

        // مبالغ سريعة
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (quick in listOf(0, 100, 200, 500, 1000)) {
            val chip = Button(this).apply {
                text = Format.money(quick.toLong())
                textSize = 18f
                isAllCaps = false
                setTextColor(Ui.ACCENT_DARK)
                background = Ui.rippleBg(context, Ui.p.secondaryContainer, 12, Ui.p.onSecondaryContainer)
                minHeight = Ui.dp(context, 52)
                setOnClickListener {
                    amountInput.setText(quick.toString())
                    amountInput.setSelection(amountInput.text.length)
                }
            }
            chips.addView(
                chip,
                Ui.weightWrap(1f).apply { marginEnd = Ui.dp(this@EditEntryActivity, 8) }
            )
        }
        column.addView(chips, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(Ui.spacer(this, 14))

        column.addView(Ui.text(this, "ملاحظة (اختياري)", 18f, bold = true))
        noteInput = Ui.input(this, "سبب المبلغ مثلاً", 19f).apply {
            existing?.let { setText(it.note) }
        }
        column.addView(noteInput, Ui.matchWrap(topMarginDp = 6, context = this))
        column.addView(Ui.spacer(this, 14))

        val dateSelector = DateSelectorView(this, timestamp) { millis ->
            // نفس الوقت، اليوم المختار بس
            val picked = Calendar.getInstance().apply { timeInMillis = millis }
            val current = Calendar.getInstance().apply { timeInMillis = timestamp }
            current.set(Calendar.YEAR, picked.get(Calendar.YEAR))
            current.set(Calendar.MONTH, picked.get(Calendar.MONTH))
            current.set(Calendar.DAY_OF_MONTH, picked.get(Calendar.DAY_OF_MONTH))
            timestamp = current.timeInMillis
            updateDateTimeLabels()
        }
        column.addView(dateSelector, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        val dateTimeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        dateButton = Ui.secondaryButton(this, "", 17f).apply {
            setOnClickListener { pickDate() }
        }
        timeButton = Ui.secondaryButton(this, "", 17f).apply {
            setOnClickListener { pickTime() }
        }
        dateTimeRow.addView(dateButton, Ui.weightWrap(1.3f).apply {
            marginEnd = Ui.dp(this@EditEntryActivity, 8)
        })
        dateTimeRow.addView(timeButton, Ui.weightWrap(1f))
        column.addView(dateTimeRow, Ui.matchWrap(context = this))
        updateDateTimeLabels()
        column.addView(Ui.spacer(this, 20))

        val saveButton = Ui.primaryButton(
            this, if (existing == null) "حفظ العملية" else "حفظ التعديل", 24f
        ).apply {
            minHeight = Ui.dp(context, 80)
            setOnClickListener { save() }
        }
        column.addView(saveButton, Ui.matchWrap(context = this))

        if (existing != null) {
            column.addView(Ui.spacer(this, 10))
            val deleteButton = Ui.dangerButton(this, "حذف العملية").apply {
                setOnClickListener { confirmDelete() }
            }
            column.addView(deleteButton, Ui.matchWrap(context = this))
        }

        column.addView(Ui.spacer(this, 10))
        val cancelButton = Ui.secondaryButton(this, "رجوع من غير حفظ", 17f).apply {
            setOnClickListener { finish() }
        }
        column.addView(cancelButton, Ui.matchWrap(context = this))

        return Ui.wrapRoot(this, Ui.scrollColumn(this, column))
    }

    private fun updateDateTimeLabels() {
        dateButton.text = "📅 ${Format.dayLabel(timestamp)}"
        timeButton.text = "🕐 ${Format.time(timestamp)}"
    }

    private fun pickDate() {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        DatePickerDialog(
            this,
            { _, year, month, day ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = timestamp
                    set(Calendar.YEAR, year)
                    set(Calendar.MONTH, month)
                    set(Calendar.DAY_OF_MONTH, day)
                }
                timestamp = updated.timeInMillis
                updateDateTimeLabels()
            },
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }

    private fun pickTime() {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        TimePickerDialog(
            this,
            { _, hour, minute ->
                val updated = Calendar.getInstance().apply {
                    timeInMillis = timestamp
                    set(Calendar.HOUR_OF_DAY, hour)
                    set(Calendar.MINUTE, minute)
                    set(Calendar.SECOND, 0)
                }
                timestamp = updated.timeInMillis
                updateDateTimeLabels()
            },
            cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), false
        ).show()
    }

    private fun save() {
        val name = nameInput.text.toString().trim()
        val amount = amountInput.text.toString().trim().toLongOrNull()
        val production = existing?.production ?: 0L // قيمة قديمة محفوظة
        if (name.isEmpty()) {
            nameInput.error = "اكتب الاسم"
            nameInput.requestFocus()
            Vibe.error(this)
            Toast.makeText(this, "اكتب اسم اللي خد الأول", Toast.LENGTH_LONG).show()
            return
        }
        if (!AmountValidation.isValid(amount)) {
            amountInput.error = "المبلغ صفر أو أكتر"
            amountInput.requestFocus()
            Vibe.error(this)
            Toast.makeText(
                this, "اكتب مبلغ صحيح بالجنيه — صفر مسموح، السالب لأ", Toast.LENGTH_LONG
            ).show()
            return
        }
        val note = noteInput.text.toString().trim()
        if (existing == null) {
            db.insert(
                Entry(
                    name = name, amount = amount!!, timestamp = timestamp,
                    note = note, production = production
                )
            )
            Vibe.success(this)
            setResult(RESULT_OK)
            RecordFlow.showSavedActions(
                this,
                "اتحفظ: $name — ${Format.moneyWithCurrency(amount!!)} " +
                    "بتاريخ ${RecordDate.label(timestamp)}",
                productionMode = false,
                dateMillis = timestamp
            )
            return
        } else {
            db.update(
                existing!!.copy(
                    name = name, amount = amount!!, timestamp = timestamp,
                    note = note, production = production
                )
            )
            Vibe.success(this)
            Toast.makeText(this, "اتحفظ التعديل", Toast.LENGTH_LONG).show()
        }
        setResult(RESULT_OK)
        finish()
    }

    private fun confirmDelete() {
        val entry = existing ?: return
        AlertDialog.Builder(this)
            .setTitle("حذف العملية؟")
            .setMessage(
                "${entry.name} — ${Format.moneyWithCurrency(entry.amount)}" +
                    "\nتقدر تتراجع بعد الحذف من الشاشة الرئيسية."
            )
            .setPositiveButton("احذف") { _, _ ->
                db.delete(entry.id)
                setResult(
                    RESULT_OK,
                    Intent()
                        .putExtra(EXTRA_DELETED_ID, entry.id)
                        .putExtra(EXTRA_DELETED_NAME, entry.name)
                        .putExtra(EXTRA_DELETED_AMOUNT, entry.amount)
                        .putExtra(EXTRA_DELETED_TS, entry.timestamp)
                        .putExtra(EXTRA_DELETED_NOTE, entry.note)
                        .putExtra(EXTRA_DELETED_PRODUCTION, entry.production)
                )
                finish()
            }
            .setNegativeButton("لأ، خليها", null)
            .show()
    }

    companion object {
        const val EXTRA_ID = "entry_id"
        const val EXTRA_DATE = "record_date"
        const val EXTRA_DELETED_ID = "deleted_id"
        const val EXTRA_DELETED_NAME = "deleted_name"
        const val EXTRA_DELETED_AMOUNT = "deleted_amount"
        const val EXTRA_DELETED_TS = "deleted_ts"
        const val EXTRA_DELETED_NOTE = "deleted_note"
        const val EXTRA_DELETED_PRODUCTION = "deleted_production"
    }
}
