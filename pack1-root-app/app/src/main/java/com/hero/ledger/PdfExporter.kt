package com.hero.ledger

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.pdf.PdfDocument
import java.io.ByteArrayOutputStream

/** تصدير PDF بسيط بنفس جدول Word — أنضف للإرسال للمدير. */
object PdfExporter {

    private const val PAGE_W = 595 // A4 بالنقاط
    private const val PAGE_H = 842
    private const val MARGIN = 36f
    private const val ROW_H = 32f

    fun build(
        periodLabel: String,
        generatedAt: Long,
        rows: List<Entry>,
        settings: ReportSettings = ReportSettings(),
        totalLabel: String = "الإجمالي",
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        productionLabel: String = "الإنتاج"
    ): ByteArray {
        val sorted = rows.sortedWith(compareBy({ it.timestamp }, { it.id }))
        val total = sorted.sumOf { it.amount }
        val document = PdfDocument()

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.ACCENT; textSize = 26f; typeface = Typeface.DEFAULT_BOLD
        }
        val subPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.TEXT; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.MUTED; textSize = 12f
        }
        val cellPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.TEXT; textSize = 14f
        }
        val headerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.TEXT; textSize = 14f; typeface = Typeface.DEFAULT_BOLD
        }
        val totalPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Ui.TEXT; textSize = 16f; typeface = Typeface.DEFAULT_BOLD
        }
        val linePaint = Paint().apply { color = Ui.BORDER; strokeWidth = 1f }
        val headerBg = Paint().apply { color = Color.parseColor("#D9EAD3") }
        val altBg = Paint().apply { color = Color.parseColor("#F2F7F4") }
        val totalBg = Paint().apply { color = Ui.TOTAL_BG }

        // حدود الأعمدة من اليمين: م | الاسم | المصاريف | التاريخ | الوقت
        val right = PAGE_W - MARGIN
        val colRights = floatArrayOf(
            right, right - 35f, right - 250f, right - 360f, right - 450f
        )
        val left = MARGIN

        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
        )
        var canvas = page.canvas
        var y = MARGIN + 30f

        fun drawRightAligned(text: String, rightX: Float, baseline: Float, paint: Paint) {
            canvas.drawText(text, rightX - paint.measureText(text), baseline, paint)
        }
        fun drawCentered(text: String, centerX: Float, baseline: Float, paint: Paint) {
            canvas.drawText(text, centerX - paint.measureText(text) / 2f, baseline, paint)
        }

        // العنوان
        drawCentered(settings.title.ifBlank { "كشف مصاريف" }, PAGE_W / 2f, y, titlePaint); y += 30f
        drawCentered(periodLabel, PAGE_W / 2f, y, subPaint); y += 22f
        if (settings.supervisor.isNotBlank()) {
            drawCentered("المشرف: ${settings.supervisor}", PAGE_W / 2f, y, subPaint); y += 22f
        }
        if (settings.site.isNotBlank()) {
            drawCentered("الموقع: ${settings.site}", PAGE_W / 2f, y, subPaint); y += 22f
        }
        drawCentered(
            "تاريخ الإنشاء: ${Format.dayLabel(generatedAt)} — ${Format.time(generatedAt)}",
            PAGE_W / 2f, y, mutedPaint
        )
        y += 28f

        val isDaily = sorted.map { Format.startOfDay(it.timestamp) }
            .distinct().size <= 1
        fun drawHeader() {
            canvas.drawRect(left, y, right, y + ROW_H, headerBg)
            // اليومي: الاسم | الحضور | المصاريف
            val headers = if (isDaily) {
                listOf("م", "الاسم", "الحضور", "المصاريف", "الوقت")
            } else {
                listOf("م", "الاسم", "المصاريف", "التاريخ", "الوقت")
            }
            val centers = floatArrayOf(
                (colRights[0] + colRights[1]) / 2f,
                (colRights[1] + colRights[2]) / 2f,
                (colRights[2] + colRights[3]) / 2f,
                (colRights[3] + colRights[4]) / 2f,
                (colRights[4] + left) / 2f
            )
            headers.forEachIndexed { idx, h -> drawCentered(h, centers[idx], y + 21f, headerPaint) }
            y += ROW_H
        }

        fun drawRowBackground(paint: Paint?) {
            if (paint != null) canvas.drawRect(left, y, right, y + ROW_H, paint)
            canvas.drawLine(left, y + ROW_H, right, y + ROW_H, linePaint)
            for (x in colRights) canvas.drawLine(x, y, x, y + ROW_H, linePaint)
            canvas.drawLine(left, y, left, y + ROW_H, linePaint)
        }

        val displayRows = if (isDaily) {
            PersonDayGrouping.group(sorted).map { group ->
                group.entries.first().copy(amount = group.total, note = "")
            }
        } else sorted
        drawHeader()
        displayRows.forEachIndexed { idx, entry ->
            if (y + ROW_H > PAGE_H - MARGIN - ROW_H) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
                )
                canvas = page.canvas
                y = MARGIN
                drawHeader()
            }
            drawRowBackground(if (idx % 2 == 1) altBg else null)
            val baseline = y + 21f
            drawCentered((idx + 1).toString(), (colRights[0] + colRights[1]) / 2f, baseline, cellPaint)
            val nameText = if (entry.note.isBlank()) entry.name else "${entry.name} (${entry.note})"
            drawRightAligned(truncate(nameText, cellPaint, colRights[1] - colRights[2] - 12f), colRights[1] - 6f, baseline, cellPaint)
            if (isDaily) {
                drawCentered("✓", (colRights[2] + colRights[3]) / 2f, baseline, cellPaint)
                drawCentered(Format.money(entry.amount), (colRights[3] + colRights[4]) / 2f, baseline, cellPaint)
            } else {
                drawCentered(Format.money(entry.amount), (colRights[2] + colRights[3]) / 2f, baseline, cellPaint)
                drawCentered(Format.date(entry.timestamp), (colRights[3] + colRights[4]) / 2f, baseline, cellPaint)
            }
            drawCentered(Format.time(entry.timestamp), (colRights[4] + left) / 2f, baseline, cellPaint)
            y += ROW_H
        }

        // سطر الإجمالي
        drawRowBackground(totalBg)
        drawRightAligned(totalLabel, colRights[1] - 6f, y + 22f, totalPaint)
        drawCentered(
            Format.money(total),
            if (isDaily) (colRights[3] + colRights[4]) / 2f
            else (colRights[2] + colRights[3]) / 2f,
            y + 22f, totalPaint
        )
        y += ROW_H + 26f
        if (y > PAGE_H - MARGIN - 60f) {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
            )
            canvas = page.canvas
            y = MARGIN + 24f
        }
        drawRightAligned(
            if (isDaily) {
                "الحضور: ${displayRows.size} — إجمالي المصاريف: " +
                    Format.moneyWithCurrency(total)
            } else {
                "عدد العمليات: ${sorted.size} — $totalLabel: " +
                    Format.moneyWithCurrency(total)
            },
            right, y, totalPaint
        )
        y += 30f
        // ملخص كل شخص — الأسبوع/الشهر بس، اليومي قائمة واحدة
        val summary = PersonSummary.summaryTotals(sorted)
        if (!isDaily && summary.isNotEmpty()) {
            if (y > PAGE_H - MARGIN - 80f) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
                )
                canvas = page.canvas
                y = MARGIN + 24f
            }
            drawRightAligned("ملخص كل شخص", right, y, subPaint); y += 26f
            for (person in summary) {
                if (y > PAGE_H - MARGIN - 30f) {
                    document.finishPage(page)
                    pageNumber++
                    page = document.startPage(
                        PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
                    )
                    canvas = page.canvas
                    y = MARGIN + 24f
                }
                drawRightAligned(person.name, right, y, cellPaint)
                drawRightAligned(
                    "مصاريف ${Format.moneyWithCurrency(person.total)} (${person.count} مرة)",
                    right - 200f, y, cellPaint
                )
                y += 24f
            }
            drawRightAligned("الإجمالي الكلي", right, y, totalPaint)
            drawRightAligned(
                "مصاريف ${Format.moneyWithCurrency(total)}",
                right - 200f, y, totalPaint
            )
            y += 30f
        }
        // قسم إنتاج المكن — دايماً مع المصاريف حتى لو صفر
        for (line in ProductionMath.sectionText(
            productionEntries, divisor, productionLabel
        ).lines()) {
            if (y > PAGE_H - MARGIN - 30f) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
                )
                canvas = page.canvas
                y = MARGIN + 24f
            }
            drawRightAligned(line, right, y, totalPaint)
            y += 26f
        }
        y += 6f
        if (y > PAGE_H - MARGIN - 20f) {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
            )
            canvas = page.canvas
            y = MARGIN + 24f
        }
        drawRightAligned("تم الإنشاء بواسطة تطبيق Hero دفتر", right, y, mutedPaint)

        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    private fun android.graphics.Canvas.drawRightAligned(
        text: String, rightX: Float, baseline: Float, paint: Paint
    ) {
        drawText(text, rightX - paint.measureText(text), baseline, paint)
    }

    /** كشف الأسبوع الموحّد PDF: قسم لكل شخص + المجموع الكلي. */
    fun buildWeeklyConsolidated(
        weekStartTs: Long,
        generatedAt: Long,
        rows: List<Entry>,
        settings: ReportSettings = ReportSettings(),
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): ByteArray {
        val text = WeeklyTextFormatter.consolidated(
            settings, weekStartTs, generatedAt, rows, unit,
            productionEntries, divisor
        )
        return buildFromLines("كشف الأسبوع", text.lines())
    }

    /** كشف شخص واحد في الأسبوع PDF. */
    fun buildPersonWeek(
        weekStartTs: Long,
        generatedAt: Long,
        person: PersonWeek,
        settings: ReportSettings = ReportSettings(),
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): ByteArray {
        val text = WeeklyTextFormatter.person(
            settings, weekStartTs, generatedAt, person, unit,
            productionEntries, divisor
        )
        return buildFromLines("كشف ${person.name} — الأسبوع", text.lines())
    }

    /** PDF نصي بسيط مرتّب يميناً مع ترقيم صفحات — لكشوفات الأسبوع. */
    private fun buildFromLines(title: String, lines: List<String>): ByteArray {
        val document = PdfDocument()
        var pageNumber = 1
        var page = document.startPage(
            PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
        )
        var canvas = page.canvas
        val right = (PAGE_W - MARGIN).toFloat()
        val maxWidth = (PAGE_W - 2 * MARGIN).toFloat()
        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 24f; isFakeBoldText = true; color = Color.rgb(11, 79, 58)
        }
        val bodyPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 14f; color = Color.rgb(18, 51, 43)
        }
        val boldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 15f; isFakeBoldText = true; color = Color.rgb(11, 79, 58)
        }
        var y = MARGIN + 30f
        canvas.drawRightAligned(truncate(title, titlePaint, maxWidth), right, y, titlePaint)
        y += 34f
        for (line in lines.drop(1)) {
            if (y > PAGE_H - MARGIN - 24f) {
                document.finishPage(page)
                pageNumber++
                page = document.startPage(
                    PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
                )
                canvas = page.canvas
                y = MARGIN + 24f
            }
            if (line.isBlank()) { y += 12f; continue }
            val paint = if (line.contains("مجموع") || line.startsWith("المجموع")) {
                boldPaint
            } else bodyPaint
            canvas.drawRightAligned(truncate(line, paint, maxWidth), right, y, paint)
            y += 24f
        }
        if (y > PAGE_H - MARGIN - 24f) {
            document.finishPage(page)
            pageNumber++
            page = document.startPage(
                PdfDocument.PageInfo.Builder(PAGE_W, PAGE_H, pageNumber).create()
            )
            canvas = page.canvas
            y = MARGIN + 24f
        }
        val mutedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textSize = 12f; color = Color.rgb(90, 107, 98)
        }
        canvas.drawRightAligned("تم الإنشاء بواسطة تطبيق Hero دفتر", right, y + 8f, mutedPaint)
        document.finishPage(page)
        val out = ByteArrayOutputStream()
        document.writeTo(out)
        document.close()
        return out.toByteArray()
    }

    private fun truncate(text: String, paint: Paint, maxWidth: Float): String {
        if (paint.measureText(text) <= maxWidth) return text
        var result = text
        while (result.isNotEmpty() && paint.measureText(result + "…") > maxWidth) {
            result = result.dropLast(1)
        }
        return result + "…"
    }
}
