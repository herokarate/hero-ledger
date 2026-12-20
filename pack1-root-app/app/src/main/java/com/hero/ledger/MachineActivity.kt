package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/**
 * صفحة مكنة لوحدها (0.1.11): دوسة على كارت المكنة في خانة الإنتاج
 * تفتح جدولها الكامل — إجماليها بالكيلو والشيكارة، تفصيلة ألوانها،
 * وكل سطورها في الفترة المختارة (يوم/أسبوع/شهر)، مع مشاركة
 * المصاريف والإنتاج مع بعض زي باقي الكشوف.
 */
class MachineActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var chipsRow: LinearLayout
    private var machine: String = "مكنة 1"
    private var period = ProductionPeriod.TODAY
    private var anchor: Long = System.currentTimeMillis()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        machine = intent.getStringExtra(EXTRA_MACHINE)?.trim()
            ?.ifBlank { "مكنة 1" } ?: "مكنة 1"
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun buildLayout(): View {
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "🏭 $machine",
                "جدول المكنة كامل — الشيكارة = الكيلو ÷ " +
                    ProductionMath.number(MachineSettings.divisor(this)),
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
                val (nextStart, _) = period.range(next, WeekSettings.startDay(this@MachineActivity))
                val (nowStart, _) = period.range(
                    System.currentTimeMillis(), WeekSettings.startDay(this@MachineActivity)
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
            marginEnd = Ui.dp(this@MachineActivity, 8)
        })
        navRow.addView(todayButton, Ui.weightWrap(0.8f).apply {
            marginEnd = Ui.dp(this@MachineActivity, 8)
        })
        navRow.addView(nextButton, Ui.weightWrap(1f))
        column.addView(navRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))

        val backButton = Ui.outlinedButton(this, "رجوع لخانة الإنتاج", 18f).apply {
            minHeight = Ui.dp(context, 56)
            setOnClickListener { finish() }
        }
        column.addView(backButton, Ui.matchWrap(topMarginDp = 14, context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.PRODUCTION)
        return root
    }

    private fun machineEntries(): List<ProductionEntry> {
        val (start, end) = period.range(anchor, WeekSettings.startDay(this))
        return db.productionInRange(start, end)
            .filter { it.machine.trim() == machine }
    }

    private fun periodProduction(): List<ProductionEntry> {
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
                marginEnd = Ui.dp(this@MachineActivity, 8)
            })
        }

        val entries = machineEntries()
        val divisor = MachineSettings.divisor(this)
        val totalKg = ProductionMath.totalKg(entries)
        contentContainer.removeAllViews()

        val totalCard = Ui.periodTotalCard(this, "إجمالي $machine — ${period.label}")
        totalCard.totalText.text = ProductionMath.kgText(totalKg)
        totalCard.metaText.text =
            "= ${ProductionMath.sacksText(totalKg, divisor)} • ${ProductionMath.joniText(totalKg)} • " +
                period.rangeLabel(anchor, WeekSettings.startDay(this))
        contentContainer.addView(totalCard.view, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(totalCard.view)

        if (entries.any { it.color.isNotBlank() }) {
            contentContainer.addView(
                Ui.sectionTitle(this, "تفصيلة الألوان"),
                Ui.matchWrap(topMarginDp = 14, context = this)
            )
            val colorsCard = Ui.card(this)
            for (colorTotal in ProductionMath.perColor(entries)) {
                colorsCard.addView(
                    Ui.text(
                        this,
                        "● ${colorTotal.color}: " +
                            "${ProductionMath.summaryText(colorTotal.kg, divisor)}" +
                            "",
                        18f, bold = true,
                        color = ProductionColors.dotColor(colorTotal.color)
                    ),
                    Ui.matchWrap(topMarginDp = 4, context = this)
                )
            }
            contentContainer.addView(
                colorsCard, Ui.matchWrap(topMarginDp = 8, context = this)
            )
        }

        contentContainer.addView(
            Ui.sectionTitle(this, "جدول $machine"),
            Ui.matchWrap(topMarginDp = 14, context = this)
        )
        if (entries.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@MachineActivity,
                        "مفيش إنتاج متسجل للمكنة دي في الفترة دي.",
                        18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            contentContainer.addView(empty, Ui.matchWrap(topMarginDp = 8, context = this))
        } else {
            val table = ProductionUi.tableCard(
                this, entries, divisor,
                showDate = period != ProductionPeriod.TODAY
            )
            contentContainer.addView(table, Ui.matchWrap(topMarginDp = 8, context = this))
            Vibe.fadeSlideIn(table, 120)
        }

        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف ${period.label} — مصاريف وإنتاج",
                onText = { shareText() },
                onWord = { shareWord() },
                onPdf = { sharePdf() }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))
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
            productionEntries = periodProduction(),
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
                productionEntries = periodProduction(),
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
                productionEntries = periodProduction(),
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
        const val EXTRA_MACHINE = "machine_name"
    }
}
