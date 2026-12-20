package com.hero.ledger

import android.app.Activity
import android.os.Bundle
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * مراجعة إنتاج المكن قبل الحفظ: كل سطر مكنة ووزن بالكيلو،
 * والشيكارة محسوبة قدامه. الكلام غير المفهوم يظهر سطر قابل للتعديل.
 */
class ProductionReviewActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var rowsContainer: LinearLayout
    private lateinit var totalText: TextView

    private class Row(
        val card: View,
        val machineInput: EditText,
        val kgInput: EditText,
        val colorInput: EditText,
        val sacksText: TextView,
        val countInput: EditText,
        var unit: String = "كيلو"
    ) {
        fun kg(context: android.content.Context): Double? {
            val value = kgInput.text.toString().trim().toDoubleOrNull() ?: return null
            val count = countInput.text.toString().trim().toDoubleOrNull() ?: 1.0
            if (value < 0 || count < 0) return null
            return ProductionMath.toKg(
                value, unit,
                MachineSettings.divisor(context), MachineSettings.joniWeight(context)
            ) * count
        }
    }

    private val rows = mutableListOf<Row>()
    private var batchDateMillis: Long = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        val transcript = intent.getStringExtra(EXTRA_TRANSCRIPT) ?: ""
        batchDateMillis = intent.getLongExtra(
            EXTRA_DATE, System.currentTimeMillis()
        )
        setContentView(buildLayout(transcript))
    }

    private fun buildLayout(transcript: String): View {
        val p = Ui.p
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "🏭 مراجعة الإنتاج",
                "راجع المكنة والوزن قبل الحفظ — الشيكارة بتتحسب لوحدها",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 8))
        val dateSelector = DateSelectorView(this, batchDateMillis) { millis ->
            batchDateMillis = millis
        }
        column.addView(dateSelector, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))
        if (transcript.isNotBlank()) {
            column.addView(
                Ui.text(this, "الكلام: «$transcript»", 16f, color = p.onSurfaceVariant)
            )
            column.addView(Ui.spacer(this, 10))
        }

        rowsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(rowsContainer, Ui.matchWrap(context = this))

        val machines = MachineSettings.machines(this)
        val result = ProductionParser.parse(
            transcript, machines, MachineSettings.lastMachine(this),
            MachineSettings.divisor(this), MachineSettings.joniWeight(this)
        )
        result.entries.forEach {
            addRow(it.machine, ProductionMath.number(it.kg), it.color, calcNote = it.calcNote)
        }
        result.leftovers.forEach {
            addRow(MachineSettings.lastMachine(this), "", leftover = it)
        }
        if (rows.isEmpty()) {
            addRow(MachineSettings.lastMachine(this), "")
        }

        val addButton = Ui.outlinedButton(this, "+ سطر إنتاج تاني", 18f).apply {
            minHeight = Ui.dp(context, 54)
            setOnClickListener {
                addRow(MachineSettings.lastMachine(this@ProductionReviewActivity), "")
                updateTotal()
            }
        }
        column.addView(addButton, Ui.matchWrap(topMarginDp = 10, context = this))

        totalText = Ui.text(this, "", 20f, bold = true, color = p.primary)
        column.addView(totalText, Ui.matchWrap(topMarginDp = 14, context = this))
        updateTotal()

        val saveButton = Ui.filledButton(this, "احفظ الإنتاج ✅", 22f).apply {
            minHeight = Ui.dp(context, 68)
            setOnClickListener { saveAll() }
        }
        column.addView(saveButton, Ui.matchWrap(topMarginDp = 12, context = this))
        val cancelButton = Ui.textButton(this, "إلغاء والرجوع", 17f).apply {
            minHeight = Ui.dp(context, 52)
            setOnClickListener { finish() }
        }
        column.addView(cancelButton, Ui.matchWrap(topMarginDp = 6, context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.PRODUCTION)
        return root
    }

    private fun addRow(machine: String, kg: String, color: String = "", leftover: String? = null, calcNote: String = "") {
        val p = Ui.p
        val card = Ui.card(this)
        if (leftover != null) {
            card.addView(
                Ui.text(
                    this, "⚠️ كلام ما اتفهمش: «$leftover» — اكتب المكنة والوزن بنفسك",
                    16f, bold = true, color = p.error
                )
            )
        }
        // شرائح المكن المعروفة
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val machineInput = Ui.input(this, "المكنة", 19f).apply {
            setText(machine)
            minHeight = Ui.dp(context, 56)
        }
        val chipNames = MachineSettings.visibleMachines(
            MachineSettings.activeMachines(this), listOf(machine)
        )
        for (name in chipNames) {
            val chip = Ui.chip(this, name, name == machine).apply {
                setOnClickListener {
                    machineInput.setText(name)
                    Vibe.tick(this@ProductionReviewActivity)
                }
            }
            chips.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@ProductionReviewActivity, 6)
            })
        }
        card.addView(chips, Ui.matchWrap(context = this))

        val kgInput = Ui.input(this, "الوزن بالكيلو", 22f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(kg)
            minHeight = Ui.dp(context, 60)
            gravity = Gravity.CENTER
        }
        val sacksText = Ui.text(this, "", 18f, bold = true, color = p.primary,
            gravity = Gravity.CENTER)
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        row.addView(machineInput, Ui.weightWrap(1.2f).apply {
            marginEnd = Ui.dp(this@ProductionReviewActivity, 8)
        })
        row.addView(kgInput, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@ProductionReviewActivity, 8)
        })
        row.addView(sacksText, Ui.weightWrap(1f))
        card.addView(row, Ui.matchWrap(topMarginDp = 8, context = this))
        if (calcNote.isNotBlank()) {
            card.addView(
                Ui.text(this, "🧮 $calcNote", 18f, bold = true, color = p.primary,
                    gravity = Gravity.CENTER),
                Ui.matchWrap(topMarginDp = 8, context = this)
            )
        }
        // وحدة الإدخال + عدد الجواني (وزن الجوني × العدد)
        val unitHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        val countInput = Ui.input(this, "× عدد الجواني (اختياري)", 19f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            minHeight = Ui.dp(context, 56)
            gravity = Gravity.CENTER
        }
        card.addView(unitHolder, Ui.matchWrap(topMarginDp = 8, context = this))
        card.addView(countInput, Ui.matchWrap(topMarginDp = 8, context = this))

        // أوزان سريعة
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (weight in listOf(750, 700, 800, 500, 1000)) {
            val chip = Ui.chip(this, weight.toString(), false).apply {
                setOnClickListener {
                    kgInput.setText(weight.toString())
                    kgInput.setSelection(kgInput.text.length)
                    Vibe.tick(this@ProductionReviewActivity)
                }
            }
            quick.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@ProductionReviewActivity, 6)
            })
        }
        card.addView(quick, Ui.matchWrap(topMarginDp = 8, context = this))

        val colorInput = Ui.input(this, "لون الشغل (اختياري)", 18f).apply {
            setText(color)
            minHeight = Ui.dp(context, 52)
        }
        card.addView(colorInput, Ui.matchWrap(topMarginDp = 8, context = this))
        val colorChipsHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        fun refreshColorChips() {
            colorChipsHolder.removeAllViews()
            colorChipsHolder.addView(
                ProductionUi.colorChips(
                    this@ProductionReviewActivity, colorInput.text.toString()
                ) { picked ->
                    colorInput.setText(picked)
                    refreshColorChips()
                },
                Ui.matchWrap(context = this@ProductionReviewActivity)
            )
        }
        refreshColorChips()
        card.addView(colorChipsHolder, Ui.matchWrap(context = this))

        val deleteButton = Ui.textButton(this, "✕ حذف السطر", 16f).apply {
            minHeight = Ui.dp(context, 48)
            setTextColor(p.error)
            setOnClickListener {
                rows.removeAll { it.card == card }
                rowsContainer.removeView(card)
                updateTotal()
                Vibe.delete(this@ProductionReviewActivity)
            }
        }
        card.addView(deleteButton, Ui.matchWrap(topMarginDp = 4, context = this))

        val rowData = Row(card, machineInput, kgInput, colorInput, sacksText, countInput)
        fun refreshUnitChips() {
            unitHolder.removeAllViews()
            unitHolder.addView(
                ProductionUi.unitChips(this@ProductionReviewActivity, rowData.unit) { picked ->
                    rowData.unit = picked
                    refreshUnitChips()
                    updateTotal()
                },
                Ui.matchWrap(context = this@ProductionReviewActivity)
            )
        }
        refreshUnitChips()
        rows.add(rowData)
        val watcher = object : TextWatcher {
            override fun afterTextChanged(s: Editable?) = updateTotal()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        kgInput.addTextChangedListener(watcher)
        countInput.addTextChangedListener(watcher)
        rowsContainer.addView(card, Ui.matchWrap(topMarginDp = 10, context = this))
        updateRowSacks(rowData)
    }

    private fun updateRowSacks(row: Row) {
        val kg = row.kg(this)
        row.sacksText.text = if (kg == null) {
            "= ؟"
        } else {
            "= " + ProductionMath.summaryText(
                kg, MachineSettings.divisor(this), MachineSettings.joniWeight(this)
            )
        }
    }

    private fun updateTotal() {
        if (!::totalText.isInitialized) return
        rows.forEach { updateRowSacks(it) }
        val totalKg = rows.sumOf { it.kg(this) ?: 0.0 }
        totalText.text = "الإجمالي: " + ProductionMath.summaryText(
            totalKg, MachineSettings.divisor(this), MachineSettings.joniWeight(this)
        )
    }

    private fun saveAll() {
        if (rows.isEmpty()) {
            Ui.snackbar(root, "مفيش سطور إنتاج عشان تتحفظ")
            Vibe.error(this)
            return
        }
        val now = batchDateMillis
        val entries = mutableListOf<ProductionEntry>()
        for (row in rows) {
            val machine = row.machineInput.text.toString().trim()
            val kg = row.kg(this)
            if (machine.isEmpty()) {
                row.machineInput.error = "اكتب اسم المكنة"
                row.machineInput.requestFocus()
                Vibe.error(this)
                return
            }
            if (kg == null) {
                row.kgInput.error = "اكتب القيمة صفر أو أكتر واختار الوحدة"
                row.kgInput.requestFocus()
                Vibe.error(this)
                return
            }
            entries.add(
                ProductionEntry(
                    machine = machine, kg = kg,
                    timestamp = now + entries.size * 1000L,
                    color = row.colorInput.text.toString().trim()
                )
            )
        }
        db.insertAllProduction(entries)
        entries.forEach { MachineSettings.addMachine(this, it.machine) }
        entries.lastOrNull()?.let { MachineSettings.setLastMachine(this, it.machine) }
        NoteActivity.clearDraft(this)
        VoiceActivity.clearDraft(this)
        Vibe.success(this)
        RecordFlow.showSavedActions(
            this,
            "اتحفظ الإنتاج بتاريخ ${RecordDate.label(batchDateMillis)}: " +
                ProductionMath.summaryText(
                ProductionMath.totalKg(entries), MachineSettings.divisor(this)
            ),
            productionMode = true,
            dateMillis = batchDateMillis
        )
    }

    companion object {
        const val EXTRA_TRANSCRIPT = "production_transcript"
        const val EXTRA_DATE = "record_date"
    }
}
