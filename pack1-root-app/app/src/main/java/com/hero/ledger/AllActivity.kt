package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * كشف الكل: كل العمليات من أول يوم لحد النهاردة في صفحة واحدة —
 * المجموع الكلي الكبير، ملخص كل شخص على مدار الكل، وبعدين جدول
 * لكل شهر بمجموعه (الأحدث فوق)، مع مشاركة نص/Word/PDF.
 */
class AllActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var grandTotalText: TextView
    private lateinit var grandMetaText: TextView
    private lateinit var contentContainer: LinearLayout
    private var lastGrandTotal: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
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
                this, "📚 كشف الكل",
                "كل العمليات من أول يوم — مجمّعة بالشهور",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        val totalCard = Ui.periodTotalCard(this, "إجمالي الكل")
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
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف الكل",
                onText = { shareAllText() },
                onWord = { shareAllWord() },
                onPdf = { shareAllPdf() }
            )
        }
        column.addView(shareButton, Ui.matchWrap(context = this))

        root = Ui.scaffold(this, column, null)
        return root
    }

    private fun allRows(): List<Entry> = db.all()

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val rows = allRows()
        val total = AllTimeReport.grandTotal(rows)
        Vibe.countUp(grandTotalText, lastGrandTotal, total) {
            Format.moneyWithCurrency(it)
        }
        lastGrandTotal = total
        val people = PersonSummary.totals(rows).size
        val first = AllTimeReport.firstEntryTs(rows)
        val allProduction = db.allProduction()
        val productionSummary = ProductionMath.summaryText(
            ProductionMath.totalKg(allProduction), MachineSettings.divisor(this)
        )
        grandMetaText.text = when {
            rows.isEmpty() && allProduction.isEmpty() -> "مفيش عمليات مسجلة لسه"
            first != null ->
                "${rows.size} عملية • $people شخص • 🏭 إنتاج الكل " +
                    productionSummary + " • من ${Format.dayLabel(first)}"
            else -> "${rows.size} عملية • $people شخص • 🏭 إنتاج الكل " +
                productionSummary
        }

        contentContainer.removeAllViews()
        if (rows.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@AllActivity,
                        "مفيش عمليات لسه.\nأول ما تسجّل مصاريف هتظهر هنا كلها مجمّعة بالشهور.",
                        18f, color = Ui.p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            contentContainer.addView(empty, Ui.matchWrap(context = this))
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, "إنتاج كل الفترات", db.allProduction(),
                    MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            return
        }

        val summary = TableUi.personSummaryCard(
            this, rows, "ملخص كل شخص — الكل (دوس على الاسم لصفحته)",
            periodDays = if (rows.isEmpty()) 0 else (
                (Format.startOfDay(rows.maxOf { it.timestamp }) -
                    Format.startOfDay(rows.minOf { it.timestamp })) /
                    (24L * 60 * 60 * 1000) + 1
                ).toInt()
        ) { person ->
            startActivity(
                Intent(this, PersonActivity::class.java)
                    .putExtra(PersonActivity.EXTRA_NAME, person.name)
            )
            Ui.screenTransition(this)
        }
        contentContainer.addView(summary, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(summary, 60)

        val months = AllTimeReport.months(rows)
        months.forEachIndexed { index, group ->
            val label = Format.monthYearLabel(group.year, group.month)
            val table = TableUi.tableCard(
                this,
                title = "شهر $label",
                subtitle = "${group.entries.size} عملية • ${group.peopleCount} شخص — دوس هنا لكشف الشهر",
                entries = group.entries,
                totalLabel = "مجموع شهر $label",
                onShare = {
                    startActivity(
                        Intent(this, MonthActivity::class.java)
                            .putExtra(MonthActivity.EXTRA_YEAR, group.year)
                            .putExtra(MonthActivity.EXTRA_MONTH, group.month)
                    )
                    Ui.screenTransition(this)
                },
                onRowClick = { entry ->
                    startActivity(
                        Intent(this, EditEntryActivity::class.java)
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
                this, "all_${group.year}_${group.month}",
                "جدول شهر $label", group.entries.size, table
            )
            contentContainer.addView(
                folded, Ui.matchWrap(topMarginDp = 12, context = this)
            )
            Vibe.fadeSlideIn(folded, (120L + index * 40L).coerceAtMost(300L))
        }
        addProductionSection()
    }

    private fun addProductionSection() {
        contentContainer.addView(
            ProductionUi.sectionCard(
                this, "إنتاج كل الفترات", db.allProduction(),
                MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
    }

    private fun periodLabel(): String =
        Period.ALL.exportLabel(weekStartDay = WeekSettings.startDay(this))

    private fun shareAllText() {
        val rows = allRows()
        val now = System.currentTimeMillis()
        val text = TextShareFormatter.format(
            ReportSettings.load(this), periodLabel(), now, rows,
            totalLabel = "المجموع الكلي — الكل",
            productionEntries = db.allProduction(),
            divisor = MachineSettings.divisor(this),
            productionLabel = "إنتاج كل الفترات", daily = false
        )
        DownloadsSync.saveTextCopy(this, "كشف-الكل-${Format.fileDate(now)}.txt", text)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف الكل")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف الكل كنص (واتساب)"))
    }

    private fun shareAllWord() {
        val rows = allRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = DocxExporter.build(
                periodLabel(), now, rows, ReportSettings.load(this),
                totalLabel = "المجموع الكلي — الكل",
                productionEntries = db.allProduction(),
                divisor = MachineSettings.divisor(this),
                productionLabel = "إنتاج كل الفترات"
            )
            val fileName = "كشف-الكل-${Format.fileDate(now)}.docx"
            DownloadsSync.saveCopy(this, fileName, bytes)
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف الكل (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun shareAllPdf() {
        val rows = allRows()
        try {
            val now = System.currentTimeMillis()
            val bytes = PdfExporter.build(
                periodLabel(), now, rows, ReportSettings.load(this),
                totalLabel = "المجموع الكلي — الكل",
                productionEntries = db.allProduction(),
                divisor = MachineSettings.divisor(this),
                productionLabel = "إنتاج كل الفترات"
            )
            val fileName = "كشف-الكل-${Format.fileDate(now)}.pdf"
            DownloadsSync.saveCopy(this, fileName, bytes)
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(uri, "application/pdf", "مشاركة كشف الكل (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف الكل")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }
}
