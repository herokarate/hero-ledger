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
 * كشف شخص واحد لوحده في أسبوع: مجموعه الكبير، توزيعه اليومي، وجدول
 * عملياته (اليوم | المصاريف | التاريخ | الوقت)، ومشاركة كشفه لوحده.
 */
class PersonWeekActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var contentContainer: LinearLayout

    private var personName: String = ""
    private var weekStart: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        personName = intent.getStringExtra(EXTRA_NAME) ?: ""
        weekStart = intent.getLongExtra(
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
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "🧾 كشف $personName",
                WeekReport.rangeLabel(weekStart),
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        // أسبوع قبل / بعد
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val prevButton = Ui.outlinedButton(this, "الأسبوع اللي قبله", 16f).apply {
            minHeight = Ui.dp(context, 56)
            setOnClickListener {
                weekStart = WeekReport.shiftWeek(weekStart, -1)
                refresh()
            }
        }
        val nextButton = Ui.outlinedButton(this, "الأسبوع اللي بعده", 16f).apply {
            minHeight = Ui.dp(context, 56)
            setOnClickListener {
                weekStart = WeekReport.shiftWeek(weekStart, 1)
                refresh()
            }
        }
        navRow.addView(prevButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@PersonWeekActivity, 8)
        })
        navRow.addView(nextButton, Ui.weightWrap(1f))
        column.addView(navRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))

        val backButton = Ui.outlinedButton(this, "رجوع لكشف الأسبوع", 18f).apply {
            setOnClickListener { finish() }
        }
        column.addView(backButton, Ui.matchWrap(topMarginDp = 14, context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.WEEK)
        return root
    }

    private fun weekProduction(): List<ProductionEntry> =
        ProductionMath.inWeek(db.allProduction(), weekStart)

    private fun personWeek(): PersonWeek? =
        WeekReport.personWeek(db.all(), personName, weekStart) { name ->
            db.learnedCanonical(name)
        }

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val p = Ui.p
        contentContainer.removeAllViews()
        val person = personWeek()

        // بطاقة المجموع
        val totalCard = Ui.card(this, p.tertiaryContainer).apply {
            setPadding(Ui.dp(context, 22), Ui.dp(context, 18), Ui.dp(context, 22), Ui.dp(context, 18))
        }
        val headRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        headRow.addView(TableUi.avatarView(this, personName))
        val titles = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(this@PersonWeekActivity, 12), 0, 0, 0)
        }
        titles.addView(
            Ui.text(this, personName, 24f, bold = true, color = p.onTertiaryContainer)
        )
        titles.addView(
            Ui.text(
                this, WeekReport.rangeLabel(weekStart), 16f,
                color = p.onTertiaryContainer
            )
        )
        headRow.addView(titles, Ui.weightWrap(1f))
        totalCard.addView(headRow)
        totalCard.addView(
            Ui.text(
                this,
                Format.moneyWithCurrency(person?.total ?: 0),
                42f, bold = true, color = p.onTertiaryContainer
            ),
            Ui.matchWrap(topMarginDp = 10, context = this)
        )
        totalCard.addView(
            Ui.text(
                this,
                if (person == null) "ما خدش حاجة في الأسبوع ده"
                else "مجموع الأسبوع كله — خد ${person.count} مرة",
                16f, color = p.onTertiaryContainer
            )
        )
        contentContainer.addView(totalCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(totalCard)

        if (person == null) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@PersonWeekActivity,
                        "مفيش عمليات لـ$personName في الأسبوع ده.\n" +
                            "جرّب الأسبوع اللي قبله أو اللي بعده من فوق.",
                        18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            contentContainer.addView(empty, Ui.matchWrap(topMarginDp = 12, context = this))
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, "إنتاج الأسبوع", weekProduction(),
                    MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            return
        }

        // التوزيع اليومي
        val dailyCard = Ui.card(this)
        dailyCard.addView(Ui.sectionTitle(this, "التوزيع اليومي"))
        val daysRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            setPadding(0, Ui.dp(this@PersonWeekActivity, 10), 0, 0)
        }
        WeekReport.dayStarts(weekStart).forEachIndexed { index, day ->
            val amount = person.dailyTotals[index]
            val dayBox = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.rounded(
                    if (amount > 0) p.primaryContainer else p.surfaceContainerHigh,
                    12, this@PersonWeekActivity
                )
                setPadding(0, Ui.dp(this@PersonWeekActivity, 6), 0, Ui.dp(this@PersonWeekActivity, 6))
            }
            dayBox.addView(
                Ui.text(
                    this, Format.weekdayName(day), 13f,
                    bold = amount > 0,
                    color = if (amount > 0) p.onPrimaryContainer else p.onSurfaceVariant,
                    gravity = Gravity.CENTER
                )
            )
            dayBox.addView(
                Ui.text(
                    this, Format.money(amount), 15f,
                    bold = amount > 0,
                    color = if (amount > 0) p.onPrimaryContainer else p.onSurfaceVariant,
                    gravity = Gravity.CENTER
                )
            )
            val params = Ui.weightWrap(1f)
            params.marginStart = Ui.dp(this, 3)
            params.marginEnd = Ui.dp(this, 3)
            daysRow.addView(dayBox, params)
        }
        dailyCard.addView(daysRow)
        contentContainer.addView(dailyCard, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(dailyCard, 60)

        val table = TableUi.personWeekTableCard(this, person)
        val folded = Ui.foldedTableSection(
            this, "person_week",
            "جدول الأسبوع — ${WeekReport.rangeLabel(weekStart)}",
            person.count, table
        )
        contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(folded, 120)
        contentContainer.addView(
            ProductionUi.sectionCard(
                this, "إنتاج الأسبوع", weekProduction(),
                MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف ${person.name}",
                onText = { sharePersonText(person) },
                onWord = { sharePersonWord(person) },
                onPdf = { sharePersonPdf(person) }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))
    }

    private fun sharePersonText(person: PersonWeek) {
        val now = System.currentTimeMillis()
        val text = WeeklyTextFormatter.person(
            ReportSettings.load(this), weekStart, now, person,
            productionEntries = weekProduction(),
            divisor = MachineSettings.divisor(this)
        )
        DownloadsSync.saveTextCopy(
            this, DownloadsFiles.personWeekTxt(person.name, weekStart), text,
            DownloadsFiles.WEEKLY_SUBFOLDER
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف ${person.name} — ${WeekReport.rangeLabel(weekStart)}")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف ${person.name} كنص (واتساب)"))
    }

    private fun sharePersonWord(person: PersonWeek) {
        try {
            val now = System.currentTimeMillis()
            val bytes = DocxExporter.buildPersonWeek(
                weekStart, now, person, ReportSettings.load(this),
                productionEntries = weekProduction(),
                divisor = MachineSettings.divisor(this)
            )
            val fileName = DownloadsFiles.personWeekDocx(person.name, weekStart)
            DownloadsSync.saveCopy(
                this, fileName, bytes, DownloadsFiles.WEEKLY_SUBFOLDER
            )
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف ${person.name} (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun sharePersonPdf(person: PersonWeek) {
        try {
            val now = System.currentTimeMillis()
            val bytes = PdfExporter.buildPersonWeek(
                weekStart, now, person, ReportSettings.load(this),
                productionEntries = weekProduction(),
                divisor = MachineSettings.divisor(this)
            )
            val fileName = DownloadsFiles.personWeekPdf(person.name, weekStart)
            DownloadsSync.saveCopy(
                this, fileName, bytes, DownloadsFiles.WEEKLY_SUBFOLDER
            )
            val uri = ExportProvider.writeExport(this, fileName, bytes)
            shareFile(uri, "application/pdf", "مشاركة كشف ${person.name} (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(
                Intent.EXTRA_SUBJECT,
                "كشف $personName — ${WeekReport.rangeLabel(weekStart)}"
            )
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    companion object {
        const val EXTRA_NAME = "person_week_name"
        const val EXTRA_WEEK_START = "person_week_start"
    }
}
