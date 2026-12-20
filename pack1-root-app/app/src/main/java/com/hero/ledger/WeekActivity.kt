package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView

/**
 * كشف الأسبوع: الحساب الأسبوعي — كل شخص لوحده بمجموعه في الأسبوع
 * وتوزيعه اليومي، ودوس على أي شخص يفتح كشفه لوحده للمشاركة.
 * الأسبوع يبدأ باليوم المختار في الإعدادات (الافتراضي السبت).
 */
class WeekActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var weekChipsRow: LinearLayout
    private lateinit var grandTotalText: TextView
    private lateinit var grandMetaText: TextView
    private lateinit var contentContainer: LinearLayout

    private var selectedWeekStart: Long = 0
    private var lastGrandTotal: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        selectedWeekStart = intent.getLongExtra(
            EXTRA_WEEK_START,
            WeekReport.weekStart(System.currentTimeMillis(), WeekSettings.startDay(this))
        )
        setContentView(buildLayout())
        refresh()
    }

    override fun onResume() {
        super.onResume()
        refresh()
    }

    private fun buildLayout(): View {
        val p = Ui.p
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "🧾 كشف الأسبوع",
                "حساب كل شخص لوحده في الأسبوع — للحساب الأسبوعي",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        weekChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(weekChipsRow)
            },
            Ui.matchWrap(context = this)
        )
        column.addView(Ui.spacer(this, 12))

        val totalCard = Ui.periodTotalCard(this, "إجمالي الأسبوع")
        grandTotalText = totalCard.totalText
        grandMetaText = totalCard.metaText
        column.addView(totalCard.view, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(totalCard.view)
        column.addView(Ui.spacer(this, 12))

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 14))

        // مشاركة الكشف الموحّد (قسم لكل شخص) — أيقونة قياسية + كلمة مشاركة
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف الأسبوع الموحّد",
                onText = { shareWeekText() },
                onWord = { shareWeekWord() },
                onPdf = { shareWeekPdf() }
            )
        }
        column.addView(shareButton, Ui.matchWrap(context = this))
        column.addView(
            Ui.text(
                this,
                "المشاركة دي للكشف الموحّد (قسم لكل شخص). كشف شخص لوحده: دوس على كارته فوق.",
                14f, color = p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 8, context = this)
        )

        root = Ui.scaffold(this, column, Ui.NavTab.WEEK)
        return root
    }

    private fun weekRows(): List<Entry> =
        WeekReport.entriesInWeek(db.all(), selectedWeekStart)

    private fun weekProduction(): List<ProductionEntry> =
        ProductionMath.inWeek(db.allProduction(), selectedWeekStart)

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val startDay = WeekSettings.startDay(this)
        // لو اتغيّر يوم بداية الأسبوع، نرجع للأسبوع الحالي بالتعريف الجديد
        val expenseWeeks = WeekReport.availableWeeks(db.all(), startDay)
        val productionWeeks = db.allProduction()
            .map { WeekReport.weekStart(it.timestamp, startDay) }
        val weeks = (expenseWeeks + productionWeeks).distinct().sorted()
        if (selectedWeekStart !in weeks &&
            WeekReport.weekStart(selectedWeekStart, startDay) != selectedWeekStart
        ) {
            selectedWeekStart = WeekReport.weekStart(
                System.currentTimeMillis(), startDay
            )
        }

        weekChipsRow.removeAllViews()
        for (week in weeks) {
            val selected = week == selectedWeekStart
            val label = Format.dayMonthLabel(week) +
                if (WeekReport.isCurrentWeek(week, startDay)) " (الحالي)" else ""
            val chip = Ui.chip(this, label, selected).apply {
                setOnClickListener {
                    selectedWeekStart = week
                    lastGrandTotal = 0
                    refresh()
                }
            }
            weekChipsRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = Ui.dp(this@WeekActivity, 8) }
            )
        }

        val rows = weekRows()
        val persons = WeekReport.persons(rows, selectedWeekStart, onlyPositive = true)
        val total = WeekReport.grandTotal(rows)
        Vibe.countUp(grandTotalText, lastGrandTotal, total) {
            Format.moneyWithCurrency(it)
        }
        lastGrandTotal = total
        grandMetaText.text =
            "${WeekReport.rangeLabel(selectedWeekStart)} • ${rows.size} عملية • " +
                "${persons.size} شخص • 🏭 إنتاج الأسبوع " +
                ProductionMath.summaryText(
                    ProductionMath.totalKg(weekProduction()),
                    MachineSettings.divisor(this)
                ) +
                if (WeekReport.isCurrentWeek(selectedWeekStart, startDay)) {
                    " • الأسبوع الحالي"
                } else ""

        contentContainer.removeAllViews()
        if (persons.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@WeekActivity,
                        "مفيش عمليات في الأسبوع ده.\nأول ما تسجّل مصاريف، كل شخص هيظهر هنا " +
                            "بمجموعه الأسبوعي لوحده.",
                        18f, color = Ui.p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            val recordButton = Ui.filledButton(this@WeekActivity, "🎤 سجّل مصاريف", 18f).apply {
                minHeight = Ui.dp(context, 52)
                setOnClickListener {
                    startActivity(
                        Intent(this@WeekActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                    Ui.screenTransition(this@WeekActivity)
                }
            }
            empty.addView(recordButton, Ui.matchWrap(topMarginDp = 14, context = this))
            contentContainer.addView(empty, Ui.matchWrap(context = this))
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, "إنتاج الأسبوع", weekProduction(),
                    MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            return
        }
        contentContainer.addView(
            Ui.sectionTitle(this, "كل شخص لوحده — الأكبر مجموعاً الأول"),
            Ui.matchWrap(context = this)
        )
        persons.forEachIndexed { index, person ->
            val card = TableUi.personWeekCard(
                this, person, selectedWeekStart, rank = index + 1
            ) { clicked ->
                startActivity(
                    Intent(this, PersonWeekActivity::class.java)
                        .putExtra(PersonWeekActivity.EXTRA_NAME, clicked.name)
                        .putExtra(PersonWeekActivity.EXTRA_WEEK_START, selectedWeekStart)
                )
                Ui.screenTransition(this)
            }
            contentContainer.addView(
                card, Ui.matchWrap(topMarginDp = 12, context = this)
            )
            Vibe.fadeSlideIn(card, (index * 50L).coerceAtMost(250L))
        }
        // الجدول الصريح لعمليات الأسبوع كلها
        val table = TableUi.tableCard(
            this,
            title = "جدول الأسبوع",
            subtitle = WeekReport.rangeLabel(selectedWeekStart),
            entries = rows,
            totalLabel = "إجمالي الأسبوع",
            onRowClick = { entry ->
                startActivity(
                    Intent(this, EditEntryActivity::class.java)
                    .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_WEEK)
                        .putExtra(EditEntryActivity.EXTRA_ID, entry.id)
                )
                Ui.screenTransition(this)
            },
            onNameClick = { entry ->
                startActivity(
                    Intent(this, PersonActivity::class.java)
                        .putExtra(PersonActivity.EXTRA_NAME, entry.name)
                )
                Ui.screenTransition(this)
            }
        )
        val folded = Ui.foldedTableSection(
            this, "week",
            "جدول الأسبوع — ${WeekReport.rangeLabel(selectedWeekStart)}",
            rows.size, table
        )
        contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 14, context = this))
        Vibe.fadeSlideIn(folded, 160)
        contentContainer.addView(
            ProductionUi.sectionCard(
                this, "إنتاج الأسبوع", weekProduction(),
                MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
    }

    private fun shareWeekText() {
        val rows = weekRows()
        val now = System.currentTimeMillis()
        val text = WeeklyTextFormatter.consolidated(
            ReportSettings.load(this), selectedWeekStart, now, rows,
            productionEntries = weekProduction(),
            divisor = MachineSettings.divisor(this)
        )
        DownloadsSync.saveTextCopy(
            this, DownloadsFiles.weekConsolidatedTxt(selectedWeekStart), text,
            DownloadsFiles.WEEKLY_SUBFOLDER
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف الأسبوع — ${WeekReport.rangeLabel(selectedWeekStart)}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف الأسبوع كنص (واتساب)"))
    }

    private fun shareWeekWord() {
        val rows = weekRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = DocxExporter.buildWeeklyConsolidated(
                selectedWeekStart, now, rows, ReportSettings.load(this),
                productionEntries = weekProduction(),
                divisor = MachineSettings.divisor(this)
            )
            val fileName = DownloadsFiles.weekConsolidatedDocx(selectedWeekStart)
            DownloadsSync.saveCopy(
                this, fileName, bytes, DownloadsFiles.WEEKLY_SUBFOLDER
            )
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف الأسبوع (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun shareWeekPdf() {
        val rows = weekRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = PdfExporter.buildWeeklyConsolidated(
                selectedWeekStart, now, rows, ReportSettings.load(this),
                productionEntries = weekProduction(),
                divisor = MachineSettings.divisor(this)
            )
            val fileName = DownloadsFiles.weekConsolidatedPdf(selectedWeekStart)
            DownloadsSync.saveCopy(
                this, fileName, bytes, DownloadsFiles.WEEKLY_SUBFOLDER
            )
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(uri, "application/pdf", "مشاركة كشف الأسبوع (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف الأسبوع — ${WeekReport.rangeLabel(selectedWeekStart)}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    companion object {
        const val EXTRA_WEEK_START = "week_start"
    }
}
