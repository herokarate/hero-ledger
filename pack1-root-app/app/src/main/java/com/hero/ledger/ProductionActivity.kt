package com.hero.ledger

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * خانة الإنتاج: إنتاج المكن بالوزن — الجوني كيلو، والشيكارة
 * = الكيلو ÷ المقسوم (30 افتراضياً). نفس نظام اليوم/الأسبوع/الشهر:
 * كارت إجمالي، كروت كل مكنة لوحدها، جدول مطوي، مشاركة.
 * المشاركة دايماً مصاريف + إنتاج الفترة مع بعض.
 */
class ProductionActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var chipsRow: LinearLayout
    private var period = ProductionPeriod.TODAY
    private var anchor: Long = System.currentTimeMillis()
    private var recordLaunched = false
    private var deletedEntry: ProductionEntry? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        refresh()
        if (intent.getBooleanExtra(EXTRA_RECORD, false) && !recordLaunched) {
            recordLaunched = true
            startProductionVoice()
        }
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun buildLayout(): View {
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "🏭 الإنتاج",
                "إنتاج المكن بالوزن — الشيكارة = الكيلو ÷ ${ProductionMath.number(MachineSettings.divisor(this))}",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(chipsRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        // تنقل الفترة
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        val prevButton = Ui.tonalButton(this, "اللي قبله", 16f).apply {
            minHeight = Ui.dp(context, 52)
            setOnClickListener {
                anchor = period.shift(anchor, -1)
                refresh()
            }
        }
        val todayButton = Ui.outlinedButton(this, "الحالي", 16f).apply {
            minHeight = Ui.dp(context, 52)
            setOnClickListener {
                anchor = System.currentTimeMillis()
                refresh()
            }
        }
        val nextButton = Ui.tonalButton(this, "اللي بعده", 16f).apply {
            minHeight = Ui.dp(context, 52)
            setOnClickListener {
                val next = period.shift(anchor, 1)
                val (nextStart, _) = period.range(next, WeekSettings.startDay(this@ProductionActivity))
                val (nowStart, _) = period.range(
                    System.currentTimeMillis(), WeekSettings.startDay(this@ProductionActivity)
                )
                if (nextStart > nowStart) {
                    Ui.snackbar(root, "دي آخر فترة — الحالية")
                } else {
                    anchor = next
                    refresh()
                }
            }
        }
        navRow.addView(prevButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@ProductionActivity, 8)
        })
        navRow.addView(todayButton, Ui.weightWrap(0.8f).apply {
            marginEnd = Ui.dp(this@ProductionActivity, 8)
        })
        navRow.addView(nextButton, Ui.weightWrap(1f))
        column.addView(navRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.PRODUCTION)
        return root
    }

    private fun periodEntries(): List<ProductionEntry> {
        val (start, end) = period.range(anchor, WeekSettings.startDay(this))
        return db.productionInRange(start, end)
    }

    private fun expenseRows(): List<Entry> {
        val (start, end) = period.range(anchor, WeekSettings.startDay(this))
        return db.all().filter { it.timestamp in start until end }
    }

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val p = Ui.p
        chipsRow.removeAllViews()
        for (item in ProductionPeriod.values()) {
            val chip = Ui.chip(this, item.label, item == period).apply {
                setOnClickListener {
                    period = item
                    anchor = System.currentTimeMillis()
                    refresh()
                }
            }
            chipsRow.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@ProductionActivity, 8)
            })
        }

        val entries = periodEntries()
        val divisor = MachineSettings.divisor(this)
        val totalKg = ProductionMath.totalKg(entries)
        contentContainer.removeAllViews()

        // كارت الإجمالي بنفس نظام باقي الخانات
        val totalCard = Ui.periodTotalCard(this, period.totalLabel())
        totalCard.totalText.text = ProductionMath.kgText(totalKg)
        totalCard.metaText.text =
            "= ${ProductionMath.sacksText(totalKg, divisor)} • ${ProductionMath.joniText(totalKg)} • " +
                period.rangeLabel(anchor, WeekSettings.startDay(this))
        contentContainer.addView(totalCard.view, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(totalCard.view)

        // كل مكنة لوحدها
        contentContainer.addView(
            Ui.sectionTitle(this, "كل مكنة لوحدها"),
            Ui.matchWrap(topMarginDp = 14, context = this)
        )
        contentContainer.addView(
            ProductionUi.machineCards(
                this, entries, divisor, MachineSettings.activeMachines(this)
            ) { machineName ->
                startActivity(
                    Intent(this, MachineActivity::class.java)
                        .putExtra(MachineActivity.EXTRA_MACHINE, machineName)
                )
                Ui.screenTransition(this)
            },
            Ui.matchWrap(topMarginDp = 8, context = this)
        )

        // صافي كل لون لوحده من كل المكن + المجموع الكلي (0.1.12)
        contentContainer.addView(
            Ui.sectionTitle(this, "🎨 صافي كل لون (من كل المكن)"),
            Ui.matchWrap(topMarginDp = 14, context = this)
        )
        contentContainer.addView(
            ProductionUi.colorNetCard(this, entries, divisor),
            Ui.matchWrap(topMarginDp = 8, context = this)
        )

        // إضافة مكنة / إخفاء مكنة واقفة
        val machinesRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val addMachineButton = Ui.outlinedButton(this, "＋ ضيف مكنة", 17f).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "ضيف مكنة"
            setOnClickListener {
                ProductionUi.showAddMachineDialog(
                    this@ProductionActivity, root
                ) { refresh() }
            }
        }
        val manageMachinesButton = Ui.outlinedButton(
            this, "المكن — إخفاء وإظهار", 17f
        ).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "إخفاء وإظهار المكن"
            setOnClickListener {
                ProductionUi.showManageMachinesDialog(
                    this@ProductionActivity, root
                ) { refresh() }
            }
        }
        machinesRow.addView(addMachineButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@ProductionActivity, 8)
        })
        machinesRow.addView(manageMachinesButton, Ui.weightWrap(1.4f))
        contentContainer.addView(
            machinesRow, Ui.matchWrap(topMarginDp = 10, context = this)
        )

        // تسجيل إنتاج: صوت / يدوي / نوتة
        val recordButton = Ui.filledButton(this, "🎤 سجّل إنتاج", 19f).apply {
            minHeight = Ui.dp(context, 60)
            contentDescription = "سجّل إنتاج بالصوت"
            setOnClickListener { startProductionVoice() }
        }
        contentContainer.addView(recordButton, Ui.matchWrap(topMarginDp = 14, context = this))
        val manualRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val manualButton = Ui.outlinedButton(this, "+ إضافة يدوية", 17f).apply {
            minHeight = Ui.dp(context, 52)
            setOnClickListener { showManualDialog() }
        }
        val noteButton = Ui.outlinedButton(this, "📝 نوتة (كتابة أو مايك الكيبورد)", 17f).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "نوتة الإنتاج: املي بمايك الكيبورد أو اكتب"
            setOnClickListener {
                startActivity(
                    Intent(this@ProductionActivity, NoteActivity::class.java)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_PRODUCTION)
                        .putExtra(NoteActivity.EXTRA_PRODUCTION, true)
                )
                Ui.screenTransition(this@ProductionActivity)
            }
        }
        manualRow.addView(manualButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@ProductionActivity, 8)
        })
        manualRow.addView(noteButton, Ui.weightWrap(1f))
        contentContainer.addView(manualRow, Ui.matchWrap(topMarginDp = 8, context = this))

        if (entries.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@ProductionActivity,
                        "مفيش إنتاج متسجل في الفترة دي.\n" +
                            "دوس «سجّل إنتاج» وقول اسم المكنة والوزن بالكيلو",
                        18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            contentContainer.addView(empty, Ui.matchWrap(topMarginDp = 12, context = this))
        } else {
            val table = ProductionUi.tableCard(
                this, entries, divisor,
                showDate = period != ProductionPeriod.TODAY
            ) { entry -> showEditDialog(entry) }
            val folded = Ui.foldedTableSection(
                this, "production_${period.name}",
                "جدول الإنتاج — ${period.rangeLabel(anchor, WeekSettings.startDay(this))}",
                entries.size, table
            )
            contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 14, context = this))
            Vibe.fadeSlideIn(folded, 120)
        }

        // مشاركة: مصاريف + إنتاج الفترة دايماً مع بعض، حتى لو الإنتاج صفر
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف ${period.label} — مصاريف وإنتاج",
                onText = { shareText() },
                onWord = { shareWord() },
                onPdf = { sharePdf() }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))
        contentContainer.addView(
            Ui.text(
                this,
                "المشاركة بتطلع المصاريف والإنتاج مع بعض في نفس الرسالة أو الملف.",
                14f, color = p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 8, context = this)
        )
    }

    private fun startProductionVoice() {
        RecordFlow.markOrigin(this, RecordFlow.ORIGIN_PRODUCTION)
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startActivity(
                Intent(this, VoiceActivity::class.java)
                    .putExtra(VoiceActivity.EXTRA_PRODUCTION, true)
            )
            Ui.screenTransition(this)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("إذن الميكروفون")
            .setMessage(
                "عشان تسجّل الإنتاج بالصوت، التطبيق محتاج إذن الميكروفون.\n\n" +
                    "هتقول اسم المكنة والوزن بالكيلو، والتطبيق يحوّلها لجدول إنتاج."
            )
            .setPositiveButton("موافق، اطلب الإذن") { _, _ ->
                requestPermissions(
                    arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC
                )
            }
            .setNegativeButton("مش دلوقتي", null)
            .show()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC &&
            grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED
        ) {
            startProductionVoice()
        } else if (requestCode == REQUEST_MIC) {
            Vibe.error(this)
            Ui.snackbar(root, "الميكروفون مقفول — تقدر تضيف يدوي أو من النوتة")
        }
    }

    private fun machineKgDialog(
        title: String,
        initialMachine: String,
        initialKg: String,
        initialColor: String = "",
        onSave: (String, Double, String, Long) -> Unit,
        onDelete: (() -> Unit)? = null
    ) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 12), Ui.dp(context, 20), 0)
        }
        val machineInput = Ui.input(this, "المكنة", 19f).apply {
            setText(initialMachine)
            minHeight = Ui.dp(context, 56)
        }
        val chips = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val chipNames = MachineSettings.visibleMachines(
            MachineSettings.activeMachines(this), listOf(initialMachine)
        )
        for (name in chipNames) {
            val chip = Ui.chip(this, name, name == initialMachine).apply {
                setOnClickListener { machineInput.setText(name) }
            }
            chips.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@ProductionActivity, 6)
            })
        }
        container.addView(chips, Ui.matchWrap(context = this))
        var dialogDateMillis = System.currentTimeMillis()
        val dateSelector = DateSelectorView(this, dialogDateMillis) { millis ->
            dialogDateMillis = millis
        }
        container.addView(
            dateSelector, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        container.addView(machineInput, Ui.matchWrap(topMarginDp = 8, context = this))
        val kgInput = Ui.input(this, "الوزن بالكيلو", 22f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(initialKg)
            minHeight = Ui.dp(context, 60)
            gravity = Gravity.CENTER
        }
        container.addView(kgInput, Ui.matchWrap(topMarginDp = 8, context = this))
        // وحدة الإدخال كيلو|شيكارة|جوني + عدد الجواني للضرب
        var selectedUnit = "كيلو"
        val unitHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        container.addView(unitHolder, Ui.matchWrap(topMarginDp = 8, context = this))
        val countInput = Ui.input(this, "× عدد الجواني (اختياري)", 19f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or
                InputType.TYPE_NUMBER_FLAG_DECIMAL
            minHeight = Ui.dp(context, 56)
            gravity = Gravity.CENTER
        }
        container.addView(countInput, Ui.matchWrap(topMarginDp = 8, context = this))
        fun currentKg(): Double? {
            val value = kgInput.text.toString().trim().toDoubleOrNull() ?: return null
            val count = countInput.text.toString().trim().toDoubleOrNull() ?: 1.0
            if (value < 0 || count < 0) return null
            return ProductionMath.toKg(
                value, selectedUnit,
                MachineSettings.divisor(this), MachineSettings.joniWeight(this)
            ) * count
        }
        var updatePreviewRef: () -> Unit = {}
        fun refreshUnitChips() {
            unitHolder.removeAllViews()
            unitHolder.addView(
                ProductionUi.unitChips(this@ProductionActivity, selectedUnit) { picked ->
                    selectedUnit = picked
                    refreshUnitChips()
                    updatePreviewRef()
                },
                Ui.matchWrap(context = this@ProductionActivity)
            )
        }
        val colorInput = Ui.input(this, "لون الشغل (اختياري)", 19f).apply {
            setText(initialColor)
            minHeight = Ui.dp(context, 56)
        }
        container.addView(colorInput, Ui.matchWrap(topMarginDp = 8, context = this))
        val colorChipsHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        fun refreshColorChips() {
            colorChipsHolder.removeAllViews()
            colorChipsHolder.addView(
                ProductionUi.colorChips(
                    this@ProductionActivity, colorInput.text.toString()
                ) { picked ->
                    colorInput.setText(picked)
                    refreshColorChips()
                },
                Ui.matchWrap(context = this@ProductionActivity)
            )
        }
        refreshColorChips()
        container.addView(colorChipsHolder, Ui.matchWrap(context = this))
        val quick = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (weight in listOf(750, 700, 800, 500, 1000)) {
            val chip = Ui.chip(this, weight.toString(), false).apply {
                setOnClickListener {
                    kgInput.setText(weight.toString())
                    kgInput.setSelection(kgInput.text.length)
                }
            }
            quick.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@ProductionActivity, 6)
            })
        }
        container.addView(quick, Ui.matchWrap(topMarginDp = 8, context = this))
        val preview = Ui.text(this, "", 17f, bold = true, color = Ui.p.primary,
            gravity = Gravity.CENTER)
        container.addView(preview, Ui.matchWrap(topMarginDp = 8, context = this))
        fun updatePreview() {
            val kg = currentKg()
            preview.text = if (kg == null) {
                "الشيكارة = الكيلو ÷ ${ProductionMath.number(MachineSettings.divisor(this))}" +
                    " — والجوني ${ProductionMath.number(MachineSettings.joniWeight(this))} كيلو"
            } else {
                "= " + ProductionMath.summaryText(
                    kg, MachineSettings.divisor(this), MachineSettings.joniWeight(this)
                )
            }
        }
        updatePreviewRef = { updatePreview() }
        refreshUnitChips()
        val previewWatcher = object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) = updatePreview()
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        }
        kgInput.addTextChangedListener(previewWatcher)
        countInput.addTextChangedListener(previewWatcher)
        updatePreview()

        val builder = AlertDialog.Builder(this)
            .setTitle(title)
            .setView(container)
            .setPositiveButton("احفظ") { _, _ ->
                val machine = machineInput.text.toString().trim()
                val kg = currentKg()
                if (machine.isEmpty() || kg == null) {
                    Vibe.error(this)
                    Ui.snackbar(root, "اكتب المكنة والقيمة واختار الوحدة — صفر مسموح والسالب لأ")
                } else {
                    onSave(machine, kg, colorInput.text.toString().trim(), dialogDateMillis)
                }
            }
            .setNegativeButton("إلغاء", null)
        if (onDelete != null) {
            builder.setNeutralButton("✕ حذف") { _, _ -> onDelete() }
        }
        builder.show()
    }

    private fun showManualDialog() {
        RecordFlow.markOrigin(this, RecordFlow.ORIGIN_PRODUCTION)
        machineKgDialog(
            "🏭 سجّل إنتاج يدوي",
            MachineSettings.lastMachine(this), "",
            onSave = { machine, kg, color, dateMillis ->
                db.insertProduction(
                    ProductionEntry(
                        machine = machine, kg = kg,
                        timestamp = dateMillis, color = color
                    )
                )
                MachineSettings.addMachine(this, machine)
                MachineSettings.setLastMachine(this, machine)
                Vibe.success(this)
                refresh()
                RecordFlow.showSavedActions(
                    this,
                    "اتحفظ: $machine ${ProductionMath.summaryText(
                        kg, MachineSettings.divisor(this)
                    )} بتاريخ ${RecordDate.label(dateMillis)}",
                    productionMode = true,
                    dateMillis = dateMillis,
                    onDone = { refresh() }
                )
            }
        )
    }

    private fun showEditDialog(entry: ProductionEntry) {
        machineKgDialog(
            "تعديل إنتاج — ${Format.dayLabel(entry.timestamp)} ${Format.time(entry.timestamp)}",
            entry.machine, ProductionMath.number(entry.kg), entry.color,
            onSave = { machine, kg, color, _ ->
                db.updateProduction(entry.copy(machine = machine, kg = kg, color = color))
                MachineSettings.setLastMachine(this, machine)
                Vibe.success(this)
                refresh()
                Ui.snackbar(root, "اتعدّل الإنتاج ✅")
            },
            onDelete = {
                db.deleteProduction(entry.id)
                deletedEntry = entry
                Vibe.delete(this)
                refresh()
                Ui.snackbar(
                    root,
                    "اتحذف: ${entry.machine} ${ProductionMath.kgText(entry.kg)}",
                    actionLabel = "تراجع",
                    onAction = {
                        deletedEntry?.let {
                            db.insertProduction(it, keepId = true)
                            deletedEntry = null
                            refresh()
                        }
                    }
                )
            }
        )
    }

    private fun shareLabel(): String = when (period) {
        ProductionPeriod.TODAY -> "يوم ${Format.dayLabel(anchor)}"
        ProductionPeriod.WEEK -> WeekReport.titleLabel(
            WeekReport.weekStart(anchor, WeekSettings.startDay(this))
        )
        ProductionPeriod.MONTH -> "شهر ${Format.monthYearLabel(anchor)}"
    }

    private fun shareText() {
        val now = System.currentTimeMillis()
        val text = TextShareFormatter.format(
            ReportSettings.load(this), shareLabel(), now, expenseRows(),
            productionEntries = periodEntries(),
            divisor = MachineSettings.divisor(this),
            productionLabel = period.sectionLabel()
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف وإنتاج ${shareLabel()}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال الكشف كنص (واتساب)"))
    }

    private fun shareWord() {
        try {
            val now = System.currentTimeMillis()
            val bytes = DocxExporter.build(
                shareLabel(), now, expenseRows(), ReportSettings.load(this),
                productionEntries = periodEntries(),
                divisor = MachineSettings.divisor(this),
                productionLabel = period.sectionLabel()
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-مصاريف-وإنتاج-${Format.fileDate(now)}.docx", bytes
            )
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة الكشف (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun sharePdf() {
        try {
            val now = System.currentTimeMillis()
            val bytes = PdfExporter.build(
                shareLabel(), now, expenseRows(), ReportSettings.load(this),
                productionEntries = periodEntries(),
                divisor = MachineSettings.divisor(this),
                productionLabel = period.sectionLabel()
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-مصاريف-وإنتاج-${Format.fileDate(now)}.pdf", bytes
            )
            shareFile(uri, "application/pdf", "مشاركة الكشف (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف وإنتاج ${shareLabel()}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    companion object {
        const val EXTRA_RECORD = "production_record"
        private const val REQUEST_MIC = 9101
    }
}
