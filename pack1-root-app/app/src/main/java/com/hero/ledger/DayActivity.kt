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
 * صفحة كشف يوم كاملة بطول الشاشة: إجمالي اليوم، كل شخص خد كام،
 * والجدول الصريح — مع التنقل بين الأيام بالأسهم.
 * تُفتح بدوسة على بطاقة «إجمالي النهاردة» في الرئيسية.
 */
class DayActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var contentContainer: LinearLayout
    private lateinit var dayTitleText: TextView
    private var dayStart: Long = Format.startOfDay(System.currentTimeMillis())
    private var lastTotal: Long = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        dayStart = Format.startOfDay(
            intent.getLongExtra(EXTRA_DAY, System.currentTimeMillis())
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
                this, "📒 كشف اليوم",
                "كل أسماء اليوم ومبالغهم في صفحة واحدة",
                actions = listOf(Ui.settingsAction(this))
            )
        )
        column.addView(Ui.spacer(this, 12))

        // أسهم التنقل بين الأيام
        val navRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        val prevButton = Ui.tonalButton(this, "اليوم اللي قبله", 17f).apply {
            minHeight = Ui.dp(context, 60)
            setOnClickListener {
                dayStart = DayPage.shiftDay(dayStart, -1)
                lastTotal = 0
                refresh()
            }
        }
        dayTitleText = Ui.text(this, "", 19f, bold = true, gravity = Gravity.CENTER)
        val nextButton = Ui.tonalButton(this, "اليوم اللي بعده", 17f).apply {
            minHeight = Ui.dp(context, 60)
            setOnClickListener {
                if (DayPage.isFutureDay(DayPage.shiftDay(dayStart, 1))) {
                    Ui.snackbar(root, "ده آخر يوم — النهاردة")
                } else {
                    dayStart = DayPage.shiftDay(dayStart, 1)
                    lastTotal = 0
                    refresh()
                }
            }
        }
        navRow.addView(prevButton, Ui.weightWrap(1f))
        navRow.addView(dayTitleText, Ui.weightWrap(1.2f))
        navRow.addView(nextButton, Ui.weightWrap(1f))
        column.addView(navRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        contentContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(contentContainer, Ui.matchWrap(context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.TODAY)
        return root
    }

    private fun dayTitle(): String {
        val now = System.currentTimeMillis()
        return when {
            Format.sameDay(dayStart, now) -> "النهاردة\n${Format.dayLabel(dayStart)}"
            Format.sameDay(dayStart, now - 24L * 60 * 60 * 1000) ->
                "امبارح\n${Format.dayLabel(dayStart)}"
            else -> Format.dayLabel(dayStart)
        }
    }

    private fun refresh() {
        if (!::contentContainer.isInitialized) return
        val p = Ui.p
        dayTitleText.text = dayTitle()
        val data = DayPage.build(db.all(), dayStart)
        contentContainer.removeAllViews()

        // بطاقة إجمالي موحّدة (نفس نظام الرئيسية والأسبوع والشهر)
        val isToday = Format.sameDay(dayStart, System.currentTimeMillis())
        val totalCard = Ui.periodTotalCard(
            this, if (isToday) "إجمالي النهاردة" else "إجمالي اليوم"
        )
        Vibe.countUp(totalCard.totalText, lastTotal, data.total) {
            Format.moneyWithCurrency(it)
        }
        lastTotal = data.total
        val dayProduction = ProductionMath.onDay(db.allProduction(), dayStart)
        totalCard.metaText.text =
            "${Format.dayLabel(dayStart)} • ${data.entries.size} عملية • " +
                "${data.persons.size} شخص • 🏭 إنتاج اليوم " +
                ProductionMath.summaryText(
                    ProductionMath.totalKg(dayProduction),
                    MachineSettings.divisor(this)
                )
        contentContainer.addView(totalCard.view, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(totalCard.view)

        if (data.entries.isEmpty()) {
            val empty = Ui.card(this).apply {
                addView(
                    Ui.text(
                        this@DayActivity,
                        "مفيش مصاريف في اليوم ده.\nسجّل بالصوت أو النوتة، " +
                            "أو اتنقل ليوم تاني بالأسهم فوق.",
                        18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                    )
                )
            }
            val recordButton = Ui.filledButton(this@DayActivity, "🎤 سجّل مصاريف", 18f).apply {
                minHeight = Ui.dp(context, 52)
                setOnClickListener {
                    startActivity(
                        Intent(this@DayActivity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                    )
                    Ui.screenTransition(this@DayActivity)
                }
            }
            empty.addView(recordButton, Ui.matchWrap(topMarginDp = 14, context = this))
            contentContainer.addView(empty, Ui.matchWrap(topMarginDp = 12, context = this))
            contentContainer.addView(
                ProductionUi.sectionCard(
                    this, "إنتاج اليوم", dayProduction, MachineSettings.divisor(this)
                ),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            val emptyShare = Ui.shareButton(this) {
                Ui.shareFormatDialog(
                    this, "مشاركة كشف اليوم — مصاريف وإنتاج",
                    onText = { shareDayText(data) },
                    onWord = { shareDayWord(data) },
                    onPdf = { shareDayPdf(data) }
                )
            }
            contentContainer.addView(emptyShare, Ui.matchWrap(topMarginDp = 14, context = this))
            return
        }

        // قائمة يومية واحدة نضيفة — بلا ملخص مكرر (0.1.12)
        val attendance = PersonDayGrouping.group(data.entries).size
        contentContainer.addView(
            Ui.text(
                this,
                "الحضور: $attendance — إجمالي المصاريف: " +
                    Format.moneyWithCurrency(data.total),
                19f, bold = true, color = Ui.p.primary
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )

        // الجدول الصريح لليوم
        val table = TableUi.tableCard(
            this,
            title = "جدول ${Format.dayLabel(dayStart)}",
            subtitle = "دوس على الاسم لصفحة الشخص، وعلى السطر للتعديل",
            entries = data.entries,
            totalLabel = "إجمالي اليوم",
            onShare = { shareDayText(data) },
            onRowClick = { entry -> editEntry(entry) },
            onNameClick = { entry -> openPerson(entry.name) },
            attendance = true
        )
        val folded = Ui.foldedTableSection(
            this, "day", "جدول اليوم — ${Format.dayLabel(dayStart)}", data.entries.size, table
        )
        contentContainer.addView(folded, Ui.matchWrap(topMarginDp = 12, context = this))
        Vibe.fadeSlideIn(folded, 140)

        contentContainer.addView(
            ProductionUi.sectionCard(
                this, "إنتاج اليوم", dayProduction, MachineSettings.divisor(this)
            ),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )

        // مشاركة (أيقونة أندرويد القياسية + كلمة مشاركة)
        val shareButton = Ui.shareButton(this) {
            Ui.shareFormatDialog(
                this, "مشاركة كشف اليوم",
                onText = { shareDayText(data) },
                onWord = { shareDayWord(data) },
                onPdf = { shareDayPdf(data) }
            )
        }
        contentContainer.addView(shareButton, Ui.matchWrap(topMarginDp = 14, context = this))
    }

    private fun openPerson(name: String) {
        startActivity(
            Intent(this, PersonActivity::class.java)
                .putExtra(PersonActivity.EXTRA_NAME, name)
        )
        Ui.screenTransition(this)
    }

    private fun editEntry(entry: Entry) {
        startActivity(
            Intent(this, EditEntryActivity::class.java)
                    .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_DAY)
                .putExtra(EditEntryActivity.EXTRA_ID, entry.id)
        )
        Ui.screenTransition(this)
    }

    private fun shareDayText(data: DayPageData) {
        val now = System.currentTimeMillis()
        val label = "يوم ${Format.dayLabel(dayStart)}"
        val text = TextShareFormatter.format(
            ReportSettings.load(this), label, now, data.entries,
            productionEntries = ProductionMath.onDay(db.allProduction(), dayStart),
            divisor = MachineSettings.divisor(this), productionLabel = "إنتاج اليوم",
            daily = true
        )
        DownloadsSync.saveTextCopy(this, DownloadsFiles.dayTxt(dayStart), text)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف $label")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال كشف اليوم كنص (واتساب)"))
    }

    private fun shareDayWord(data: DayPageData) {
        try {
            val now = System.currentTimeMillis()
            val label = "يوم ${Format.dayLabel(dayStart)}"
            val bytes = DocxExporter.build(
                label, now, data.entries, ReportSettings.load(this),
                productionEntries = ProductionMath.onDay(db.allProduction(), dayStart),
                divisor = MachineSettings.divisor(this), productionLabel = "إنتاج اليوم"
            )
            val uri = ExportProvider.writeExport(this, DownloadsFiles.dayDocx(dayStart), bytes)
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف اليوم (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun shareDayPdf(data: DayPageData) {
        try {
            val now = System.currentTimeMillis()
            val label = "يوم ${Format.dayLabel(dayStart)}"
            val bytes = PdfExporter.build(
                label, now, data.entries, ReportSettings.load(this),
                productionEntries = ProductionMath.onDay(db.allProduction(), dayStart),
                divisor = MachineSettings.divisor(this), productionLabel = "إنتاج اليوم"
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-يوم-${Format.fileDate(dayStart)}.pdf", bytes
            )
            shareFile(uri, "application/pdf", "مشاركة كشف اليوم (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف ${Format.dayLabel(dayStart)}")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    companion object {
        const val EXTRA_DAY = "day_start"
    }
}
