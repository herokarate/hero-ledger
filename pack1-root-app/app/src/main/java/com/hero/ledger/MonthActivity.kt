package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Calendar

/**
 * كشف الشهر الموحّد: كل مصاريف الشهر في جدول واحد بمجموع كلي،
 * منفصل عن جداول الأيام، ويتحدّث لوحده أول بأول من البيانات.
 */
class MonthActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var monthChipsRow: LinearLayout
    private lateinit var grandTotalText: TextView
    private lateinit var grandMetaText: TextView
    private lateinit var contentContainer: LinearLayout

    private var selectedYear: Int = 0
    private var selectedMonth: Int = 0
    private var lastGrandTotal: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        val now = Calendar.getInstance()
        selectedYear = intent.getIntExtra(EXTRA_YEAR, now.get(Calendar.YEAR))
        selectedMonth = intent.getIntExtra(EXTRA_MONTH, now.get(Calendar.MONTH))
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
                this, "📅 كشف الشهر",
                "كل مصاريف الشهر في جدول واحد بالمجموع الكلي",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        monthChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(monthChipsRow)
            },
            Ui.matchWrap(context = this)
        )
        column.addView(Ui.spacer(this, 12))

        val totalCard = Ui.periodTotalCard(this, "إجمالي الشهر")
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

        root = Ui.scaffold(this, column, Ui.NavTab.MONTH)
        return root
    }

    private fun monthRows(): List<Entry> =
        MonthReport.entriesInMonth(db.all(), selectedYear, selectedMonth)

    private fun monthProduction(): List<ProductionEntry> =
        ProductionMath.inMonth(db.allProduction(), selectedYear, selectedMonth)

    private fun monthLabel(): String = Format.monthYearLabel(selectedYear, selectedMonth)

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        // شرائح الشهور
        monthChipsRow.removeAllViews()
        val expenseMonths = MonthReport.availableMonths(db.all())
        val productionMonths = db.allProduction().map {
            val cal = java.util.Calendar.getInstance().apply {
                timeInMillis = it.timestamp
            }
            cal.get(java.util.Calendar.YEAR) to
                cal.get(java.util.Calendar.MONTH)
        }
        val availableMonths = (expenseMonths + productionMonths)
            .distinct().sortedWith(compareByDescending { it.first * 12 + it.second })
        for ((year, month) in availableMonths) {
            val selected = year == selectedYear && month == selectedMonth
            val label = Format.monthYearLabel(year, month) +
                if (MonthReport.isCurrentMonth(year, month)) " (الحالي)" else ""
            val chip = Ui.chip(this, label, selected).apply {
                setOnClickListener {
                    selectedYear = year
                    selectedMonth = month
                    lastGrandTotal = 0
                    refresh()
                }
            }
            monthChipsRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = Ui.dp(this@MonthActivity, 8) }
            )
        }

        val rows = monthRows()
        val total = MonthReport.grandTotal(rows)
        Vibe.countUp(grandTotalText, lastGrandTotal, total) {
            Format.moneyWithCurrency(it)
        }
        lastGrandTotal = total
        val people = PersonSummary.totals(rows).size
        grandMetaText.text =
            "${monthLabel()} • ${rows.size} عملية • $people شخص • 🏭 إنتاج الشهر " +
                ProductionMath.summaryText(
                    ProductionMath.totalKg(monthProduction()),
                    MachineSettings.divisor(this)
                ) +
                if (MonthReport.isCurrentMonth(selectedYear, selectedMonth)) {
                    " • الشهر الحالي"
                } else ""

        contentContainer.removeAllViews()
        if (rows.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@MonthActivity,
                        "مفيش عمليات في ${monthLabel()}.\nأول ما تسجّل مصاريف في الشهر ده، " +
                            "هتظهر هنا في الجدول الموحّد لوحدها.",
                        18f, color = Ui.p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            val recordButton = Ui.filledButton(this@MonthActivity, "🎤 سجّل مصاريف", 18f).apply {
                minHeight = Ui.dp(context, 52)
                setOnClickListener {
                    startActivity(
                        Intent(this@MonthActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                    Ui.screenTransition(this@MonthActivity)
                }
            }
            empty.addView(recordButton, Ui.matchWrap(topMarginDp = 14, context = this))
            contentContainer.addView(empty, Ui.matchWrap(context = this))
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, "إنتاج الشهر", monthProduction(),
                    MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            val emptyShare = Ui.shareButton(this) {
                Ui.shareFormatDialog(
                    this, "مشاركة كشف الشهر — مصاريف وإنتاج",
                    onText = { shareMonthText() },
                    onWord = { shareMonthWord() },
                    onPdf = { shareMonthPdf() }
                )
            }
            contentContainer.addView(emptyShare, Ui.matchWrap(topMarginDp = 14, context = this))
            return
        }
        val summary = TableUi.personSummaryCard(
            this, rows, "ملخص كل شخص في ${monthLabel()} (دوس على الاسم لصفحته)",
            periodDays = MonthChart.daysInMonth(selectedYear, selectedMonth)
        ) { person ->
            startActivity(
                Intent(this, PersonActivity::class.java)
                    .putExtra(PersonActivity.EXTRA_NAME, person.name)
            )
            Ui.screenTransition(this)
        }
        contentContainer.addView(summary, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(summary, 140)

        val table = TableUi.tableCard(
            this,
            title = "كشف مصاريف شهر ${monthLabel()}",
            subtitle = "كل عمليات الشهر بترتيبها من أول يوم لآخر يوم",
            entries = rows,
            totalLabel = "المجموع الكلي للشهر",
            onShare = { shareMonthText() },
            onRowClick = { entry ->
                startActivity(
                    Intent(this, EditEntryActivity::class.java)
                    .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_MONTH)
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
            this, "month", "جدول شهر ${monthLabel()}", rows.size, table
        )
        contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(folded, 60)
        contentContainer.addView(
            ProductionUi.sectionCard(
                this, "إنتاج الشهر", monthProduction(),
                MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        // مشاركة — أيقونة قياسية + كلمة مشاركة
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف الشهر",
                onText = { shareMonthText() },
                onWord = { shareMonthWord() },
                onPdf = { shareMonthPdf() }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))

        // الرسم البياني آخر حاجة تحت خالص ومطوي (الأولوية للجدول)
        val chartToggle = Ui.outlinedButton(
            this, "📊 رسم أيام الشهر والمقارنة  ▾", 17f
        ).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "افتح رسم أيام الشهر والمقارنة بالشهر اللي فات"
        }
        contentContainer.addView(chartToggle, Ui.matchWrap(topMarginDp = 14, context = this))
        val chartHolder = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = View.GONE
        }
        // رسم أعمدة أيام الشهر + مقارنة بالشهر اللي قبله
        val chartCard = Ui.card(this)
        chartCard.addView(
            Ui.sectionTitle(this, "مصاريف كل يوم في ${monthLabel()}")
        )
        val chart = MonthChartView(this)
        chartCard.addView(
            chart,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, Ui.dp(this, 190)
            ).apply { topMargin = Ui.dp(this@MonthActivity, 10) }
        )
        chart.setData(MonthChart.dailyTotals(db.all(), selectedYear, selectedMonth))
        val (currentTotal, previousTotal, diff) =
            MonthChart.comparison(db.all(), selectedYear, selectedMonth)
        val (py, pm) = MonthChart.previousMonth(selectedYear, selectedMonth)
        val comparisonText = when {
            previousTotal == 0L ->
                "الشهر اللي فات (${Format.monthYearLabel(py, pm)}) مفيهوش مصاريف مسجلة للمقارنة."
            diff > 0 ->
                "📈 أكتر من ${Format.monthYearLabel(py, pm)} بـ" +
                    "${Format.moneyWithCurrency(diff)} " +
                    "(كان ${Format.moneyWithCurrency(previousTotal)})."
            diff < 0 ->
                "📉 أقل من ${Format.monthYearLabel(py, pm)} بـ" +
                    "${Format.moneyWithCurrency(-diff)} " +
                    "(كان ${Format.moneyWithCurrency(previousTotal)})."
            else ->
                "نفس مجموع ${Format.monthYearLabel(py, pm)} بالظبط " +
                    "(${Format.moneyWithCurrency(previousTotal)})."
        }
        chartCard.addView(
            Ui.text(this, comparisonText, 16f, bold = true, color = Ui.p.onSurfaceVariant),
            Ui.matchWrap(topMarginDp = 10, context = this)
        )

        chartHolder.addView(chartCard, Ui.matchWrap(context = this))
        contentContainer.addView(chartHolder, Ui.matchWrap(topMarginDp = 10, context = this))
        chartToggle.setOnClickListener {
            val open = chartHolder.visibility != View.VISIBLE
            chartHolder.visibility = if (open) View.VISIBLE else View.GONE
            chartToggle.text =
                if (open) "📊 رسم أيام الشهر والمقارنة  ▴"
                else "📊 رسم أيام الشهر والمقارنة  ▾"
            chartToggle.contentDescription =
                if (open) "اقفل رسم أيام الشهر والمقارنة"
                else "افتح رسم أيام الشهر والمقارنة بالشهر اللي فات"
            Vibe.tick(this)
        }
    }

    private fun monthSettings(): ReportSettings =
        ReportSettings.load(this).copy(title = "كشف مصاريف شهر ${monthLabel()}")

    private fun shareMonthText() {
        val rows = monthRows()
        val now = System.currentTimeMillis()
        val text = TextShareFormatter.format(
            monthSettings(), "شهر ${monthLabel()}", now, rows,
            totalLabel = "المجموع الكلي للشهر",
            productionEntries = monthProduction(),
            divisor = MachineSettings.divisor(this),
            productionLabel = "إنتاج الشهر", daily = false
        )
        DownloadsSync.saveTextCopy(
            this, DownloadsFiles.monthTxt(selectedYear, selectedMonth), text
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف شهر ${monthLabel()}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف الشهر كنص (واتساب)"))
    }

    private fun shareMonthWord() {
        val rows = monthRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = DocxExporter.build(
                "شهر ${monthLabel()}", now, rows, monthSettings(),
                totalLabel = "المجموع الكلي للشهر",
                productionEntries = monthProduction(),
                divisor = MachineSettings.divisor(this),
                productionLabel = "إنتاج الشهر"
            )
            val fileName = DownloadsFiles.monthDocx(selectedYear, selectedMonth)
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف الشهر (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun shareMonthPdf() {
        val rows = monthRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = PdfExporter.build(
                "شهر ${monthLabel()}", now, rows, monthSettings(),
                totalLabel = "المجموع الكلي للشهر",
                productionEntries = monthProduction(),
                divisor = MachineSettings.divisor(this),
                productionLabel = "إنتاج الشهر"
            )
            val fileName = "كشف-مصاريف-${Format.monthName(selectedMonth)}-$selectedYear.pdf"
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(uri, "application/pdf", "مشاركة كشف الشهر (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف شهر ${monthLabel()}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    companion object {
        const val EXTRA_YEAR = "month_year"
        const val EXTRA_MONTH = "month_month"
    }
}
