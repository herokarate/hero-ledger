package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.util.Calendar

/**
 * صفحة الشخص الكاملة: خد كام النهاردة، كام الشهر ده، وكل عملياته،
 * مع مشاركة كشفه. تُفتح بدوسة على أي اسم في أي جدول.
 */
class PersonActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private var personName: String = ""
    private var showAll: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        personName = intent.getStringExtra(EXTRA_NAME) ?: ""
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
            Ui.topAppBar(this, "👤 $personName", "كل اللي خده، النهاردة والشهر ده", actions = listOf(Ui.settingsAction(this)))
        )
        column.addView(Ui.spacer(this, 12))
        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))
        val backButton = Ui.outlinedButton(this, "رجوع", 18f).apply {
            setOnClickListener { finish() }
        }
        column.addView(backButton, Ui.matchWrap(topMarginDp = 14, context = this))
        root = Ui.wrapRoot(this, Ui.scrollColumn(this, column))
        return root
    }

    private fun personEntries(all: List<Entry>): List<Entry> {
        val norm = NameNormalizer.normalizeName(personName)
        return all.filter {
            NameNormalizer.normalizeName(it.name) == norm ||
                db.learnedCanonical(it.name) == personName
        }.sortedWith(compareBy({ it.timestamp }, { it.id }))
    }

    private fun shownProduction(): Pair<List<ProductionEntry>, String> {
        val now = System.currentTimeMillis()
        return if (showAll) {
            db.allProduction() to "إنتاج كل الفترات"
        } else {
            val cal = Calendar.getInstance()
            ProductionMath.inMonth(
                db.allProduction(), cal.get(Calendar.YEAR),
                cal.get(Calendar.MONTH)
            ) to "إنتاج الشهر"
        }
    }

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val p = Ui.p
        val now = System.currentTimeMillis()
        val all = personEntries(db.all())
        val todayRows = all.filter { Format.sameDay(it.timestamp, now) }
        val cal = Calendar.getInstance()
        val monthRows = MonthReport.entriesInMonth(
            all, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH)
        )
        contentContainer.removeAllViews()

        // بطاقتا النهاردة والشهر
        val cardsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        fun statCard(label: String, rows: List<Entry>, container: Int, onContainer: Int): View {
            val card = Ui.card(this, container)
            card.addView(Ui.text(this, label, 16f, bold = true, color = onContainer))
            card.addView(
                Ui.text(
                    this, Format.moneyWithCurrency(rows.sumOf { it.amount }),
                    30f, bold = true, color = onContainer
                )
            )
            card.addView(
                Ui.text(this, "${rows.size} مرة", 15f, color = onContainer)
            )
            return card
        }
        cardsRow.addView(
            statCard("خد النهاردة", todayRows, p.primaryContainer, p.onPrimaryContainer),
            Ui.weightWrap(1f).apply { marginEnd = Ui.dp(this@PersonActivity, 10) }
        )
        cardsRow.addView(
            statCard(
                "خد شهر ${Format.monthYearLabel(now)}", monthRows,
                p.tertiaryContainer, p.onTertiaryContainer
            ),
            Ui.weightWrap(1f)
        )
        contentContainer.addView(cardsRow, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(cardsRow)

        contentContainer.addView(
            Ui.text(
                this,
                "المجموع الكلي من أول ما بدأ: " +
                    "${Format.moneyWithCurrency(all.sumOf { it.amount })} (${all.size} مرة)",
                17f, bold = true, color = p.onSurfaceVariant, gravity = Gravity.CENTER
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )

        // تبديل الشهر / الكل
        val toggleRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER
        }
        val monthChip = Ui.chip(this, "عمليات الشهر ده", !showAll).apply {
            setOnClickListener { showAll = false; refresh() }
        }
        val allChip = Ui.chip(this, "كل العمليات", showAll).apply {
            setOnClickListener { showAll = true; refresh() }
        }
        toggleRow.addView(monthChip, LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { marginEnd = Ui.dp(this@PersonActivity, 8) })
        toggleRow.addView(allChip)
        contentContainer.addView(toggleRow, Ui.matchWrap(topMarginDp = 12, context = this))

        val shownRows = if (showAll) all else monthRows
        val shownLabel = if (showAll) "كل عمليات $personName"
        else "كشف $personName — شهر ${Format.monthYearLabel(now)}"

        if (shownRows.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@PersonActivity,
                        if (showAll) "مفيش عمليات مسجلة لـ$personName لسه."
                        else "$personName ما خدش حاجة الشهر ده لسه.\n" +
                            "دوس «كل العمليات» عشان تشوف اللي فات.",
                        18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            contentContainer.addView(empty, Ui.matchWrap(topMarginDp = 12, context = this))
            val (emptyProd, emptyProdLabel) = shownProduction()
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, emptyProdLabel, emptyProd, MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            val emptyShare = Ui.shareButton(this) {
                Ui.shareFormatDialog(
                    this, "مشاركة كشف $personName — مصاريف وإنتاج",
                    onText = { sharePersonText(shownLabel, shownRows) },
                    onWord = { sharePersonWord(shownLabel, shownRows) }
                )
            }
            contentContainer.addView(emptyShare, Ui.matchWrap(topMarginDp = 14, context = this))
            return
        }

        val table = TableUi.tableCard(
            this,
            title = shownLabel,
            subtitle = "دوس على سطر للتعديل",
            entries = shownRows,
            totalLabel = "إجمالي $personName",
            onShare = { sharePersonText(shownLabel, shownRows) },
            onRowClick = { entry ->
                startActivity(
                    Intent(this, EditEntryActivity::class.java)
                        .putExtra(EditEntryActivity.EXTRA_ID, entry.id)
                )
                Ui.screenTransition(this)
            }
        )
        val folded = Ui.foldedTableSection(
            this, "person", "جدول عمليات $personName", shownRows.size, table
        )
        contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(folded, 80)
        val (prod, prodLabel) = shownProduction()
        contentContainer.addView(
            ProductionUi.sectionCard(
                this, prodLabel, prod, MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف $personName",
                onText = { sharePersonText(shownLabel, shownRows) },
                onWord = { sharePersonWord(shownLabel, shownRows) }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))
    }

    private fun sharePersonText(label: String, rows: List<Entry>) {
        val now = System.currentTimeMillis()
        val settings = ReportSettings.load(this).copy(title = label)
        val (prod, prodLabel) = shownProduction()
        val text = TextShareFormatter.format(
            settings, label, now, rows,
            productionEntries = prod, divisor = MachineSettings.divisor(this),
            productionLabel = prodLabel
        )
        DownloadsSync.saveTextCopy(this, "كشف-$personName-${Format.fileDate(now)}.txt", text)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, label)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف $personName كنص (واتساب)"))
    }

    private fun sharePersonWord(label: String, rows: List<Entry>) {
        try {
            val now = System.currentTimeMillis()
            val settings = ReportSettings.load(this).copy(title = label)
            val (prod, prodLabel) = shownProduction()
            val bytes = DocxExporter.build(
                label, now, rows, settings,
                productionEntries = prod, divisor = MachineSettings.divisor(this),
                productionLabel = prodLabel
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-$personName-${Format.fileDate(now)}.docx", bytes
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, label)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة كشف $personName (Word)"))
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    companion object {
        const val EXTRA_NAME = "person_name"
    }
}
