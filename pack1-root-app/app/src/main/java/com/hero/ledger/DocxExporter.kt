package com.hero.ledger

import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * إنشاء ملف Word (.docx) حقيقي ببناء OOXML يدوياً — بدون مكتبات ثقيلة.
 * جدول عربي RTL: م / الاسم / المبلغ / التاريخ / الوقت + سطر إجمالي.
 */
object DocxExporter {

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
        val documentXml = documentXml(
            periodLabel, generatedAt, sorted, total, settings, totalLabel,
            productionEntries, divisor, productionLabel
        )
        return pack(documentXml, generatedAt)
    }

    /** كشف الأسبوع الموحّد: قسم جدول لكل شخص لوحده + المجموع الكلي. */
    fun buildWeeklyConsolidated(
        weekStartTs: Long,
        generatedAt: Long,
        rows: List<Entry>,
        settings: ReportSettings = ReportSettings(),
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): ByteArray {
        val persons = WeekReport.persons(rows, weekStartTs, onlyPositive = true)
        val sb = StringBuilder()
        sb.append(documentStart())
        weeklyHeader(
            sb, "كشف الأسبوع — حساب كل شخص لوحده",
            weekStartTs, generatedAt, settings
        )
        if (persons.isEmpty()) {
            sb.append(paragraph("مفيش عمليات في الأسبوع ده.", 28, align = "center"))
        }
        persons.forEachIndexed { index, person ->
            sb.append(paragraph("", 14))
            sb.append(
                paragraph(
                    "${index + 1}. ${person.name} — مجموع الأسبوع: " +
                        "${Format.moneyWithCurrency(person.total)} (${person.count} مرة)",
                    32, bold = true, color = "0B4F3A"
                )
            )
            sb.append(
                paragraph(
                    "التوزيع اليومي: ${WeeklyTextFormatter.dailyBreakdown(person, weekStartTs)}",
                    24, color = "5A6B62"
                )
            )
            sb.append(personWeekTableXml(person))
        }
        sb.append(paragraph("", 16))
        sb.append(
            paragraph(
                "المجموع الكلي للأسبوع: ${Format.moneyWithCurrency(rows.sumOf { it.amount })} " +
                    "(${rows.size} عملية، ${persons.size} شخص)",
                32, bold = true, color = "0B4F3A"
            )
        )
        sb.append(productionSectionXml(productionEntries, divisor, "إنتاج الأسبوع"))
        sb.append(documentEnd())
        return pack(sb.toString(), generatedAt)
    }

    /** كشف شخص واحد لوحده في الأسبوع. */
    fun buildPersonWeek(
        weekStartTs: Long,
        generatedAt: Long,
        person: PersonWeek,
        settings: ReportSettings = ReportSettings(),
        unit: String = ProductionSettings.DEFAULT_UNIT,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): ByteArray {
        val sb = StringBuilder()
        sb.append(documentStart())
        weeklyHeader(
            sb, "كشف ${person.name} — الأسبوع",
            weekStartTs, generatedAt, settings
        )
        sb.append(paragraph("", 14))
        sb.append(
            paragraph(
                "${person.name} — مجموع الأسبوع: " +
                    "${Format.moneyWithCurrency(person.total)} (${person.count} مرة)",
                34, bold = true, color = "0B4F3A"
            )
        )
        sb.append(
            paragraph(
                "التوزيع اليومي: ${WeeklyTextFormatter.dailyBreakdown(person, weekStartTs)}",
                24, color = "5A6B62"
            )
        )
        sb.append(personWeekTableXml(person))
        sb.append(productionSectionXml(productionEntries, divisor, "إنتاج الأسبوع"))
        sb.append(documentEnd())
        return pack(sb.toString(), generatedAt)
    }


    /**
     * ملف الشهر الواحد اللي بيتحفظ تلقائياً في التنزيلات (0.1.4):
     * عنوان وبيانات الكشف، المجموع الكلي وملخص كل شخص في الشهر،
     * قسم لكل يوم بجدوله وإجمالي اليوم، وأقسام كشف الأسبوع
     * (حساب كل شخص لوحده لكل أسبوع بيتداخل مع الشهر، بأسبوعه الكامل).
     */
    fun buildMonthlyFile(
        year: Int,
        month: Int,
        generatedAt: Long,
        allEntries: List<Entry>,
        settings: ReportSettings = ReportSettings(),
        weekStartDay: Int = java.util.Calendar.SATURDAY,
        unit: String = ProductionSettings.DEFAULT_UNIT,
        allProduction: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR
    ): ByteArray {
        val rows = MonthReport.entriesInMonth(allEntries, year, month)
        val total = rows.sumOf { it.amount }
        val monthLabel = Format.monthYearLabel(year, month)
        val sb = StringBuilder()
        sb.append(documentStart())
        sb.append(
            paragraph(
                settings.title.ifBlank { "كشف مصاريف" }, 44,
                bold = true, align = "center", color = "0B4F3A"
            )
        )
        sb.append(
            paragraph(
                "كشف شهر $monthLabel", 36, bold = true,
                align = "center", color = "0B4F3A"
            )
        )
        if (settings.supervisor.isNotBlank()) {
            sb.append(paragraph("المشرف: ${settings.supervisor}", 26, align = "center"))
        }
        if (settings.site.isNotBlank()) {
            sb.append(paragraph("الموقع: ${settings.site}", 26, align = "center"))
        }
        sb.append(
            paragraph(
                "آخر تحديث: ${Format.dayLabel(generatedAt)} — ${Format.time(generatedAt)}",
                24, align = "center", color = "5A6B62"
            )
        )
        sb.append(paragraph("", 14))
        sb.append(
            paragraph(
                "المجموع الكلي للشهر: ${Format.moneyWithCurrency(total)} " +
                    "(${rows.size} عملية)",
                36, bold = true, color = "0B4F3A"
            )
        )
        val monthProduction = ProductionMath.inMonth(allProduction, year, month)
        sb.append(
            paragraph(
                ProductionMath.lineText(monthProduction, divisor, "إنتاج الشهر"),
                36, bold = true, color = "0B4F3A"
            )
        )

        // ملخص كل شخص في الشهر
        val summary = PersonSummary.summaryTotals(rows)
        if (summary.isNotEmpty()) {
            sb.append(paragraph("", 12))
            sb.append(paragraph("ملخص كل شخص في الشهر", 34, bold = true, color = "0B4F3A"))
            sb.append(
                personSummaryTableXml(summary, total, rows.size)
            )
        }

        // قسم لكل يوم
        sb.append(paragraph("", 14))
        sb.append(paragraph("كشوفات الأيام", 36, bold = true, color = "0B4F3A"))
        if (rows.isEmpty()) {
            sb.append(paragraph("مفيش عمليات متسجلة في الشهر ده لسه.", 28, align = "center"))
        }
        val byDay = rows.groupBy { Format.startOfDay(it.timestamp) }
            .toSortedMap()
        val productionDays = monthProduction
            .groupBy { Format.startOfDay(it.timestamp) }
        val allDays = (byDay.keys + productionDays.keys).toSortedSet()
        for (day in allDays) {
            val dayRows = byDay[day] ?: emptyList()
            sb.append(paragraph("", 12))
            sb.append(
                paragraph(
                    Format.dayLabel(day), 32, bold = true, color = "0B4F3A"
                )
            )
            if (dayRows.isNotEmpty()) sb.append(dayTableXml(dayRows))
            sb.append(
                paragraph(
                    ProductionMath.sectionText(
                        productionDays[day] ?: emptyList(), divisor, "إنتاج اليوم"
                    ),
                    28, bold = true, color = "0B4F3A"
                )
            )
        }

        // أقسام كشف الأسبوع: كل أسبوع بيتداخل مع الشهر، بحساب كل
        // شخص لوحده عن الأسبوع الكامل (لأنه بيتحاسب أسبوعياً)
        val (monthStart, monthEnd) = MonthReport.monthRange(year, month)
        var week = WeekReport.weekStart(monthStart, weekStartDay)
        val weekSections = mutableListOf<Long>()
        while (week < monthEnd) {
            weekSections.add(week)
            week = WeekReport.shiftWeek(week, 1)
        }
        val nonEmptyWeeks = weekSections.filter {
            WeekReport.entriesInWeek(allEntries, it).isNotEmpty() ||
                ProductionMath.inWeek(allProduction, it).isNotEmpty()
        }
        if (nonEmptyWeeks.isNotEmpty()) {
            sb.append(paragraph("", 16))
            sb.append(
                paragraph(
                    "كشف الأسبوع — حساب كل شخص لوحده", 36,
                    bold = true, color = "0B4F3A"
                )
            )
            for (weekStart in nonEmptyWeeks) {
                val weekRows = WeekReport.entriesInWeek(allEntries, weekStart)
                val persons = WeekReport.persons(weekRows, weekStart, onlyPositive = true)
                sb.append(paragraph("", 12))
                sb.append(
                    paragraph(
                        "أسبوع ${WeekReport.rangeLabel(weekStart)} — " +
                            "المجموع: ${Format.moneyWithCurrency(weekRows.sumOf { it.amount })}" +
                            " — " + ProductionMath.lineText(
                                ProductionMath.inWeek(allProduction, weekStart),
                                divisor, "إنتاج الأسبوع"
                            ),
                        32, bold = true, color = "0B4F3A"
                    )
                )
                sb.append(
                    personSummaryTableXml(
                        persons.map {
                            PersonSummary.PersonTotal(it.name, it.total, it.count)
                        },
                        weekRows.sumOf { it.amount },
                        weekRows.size
                    )
                )
            }
        }
        sb.append(productionSectionXml(monthProduction, divisor, "إنتاج الشهر"))
        sb.append(documentEnd())
        return pack(sb.toString(), generatedAt)
    }

    /** جدول يوم واحد: الاسم | المصاريف | الوقت + إجمالي اليوم. */
    private fun dayTableXml(dayRows: List<Entry>): String {
        val widths = listOf(4200, 2600, 2200)
        val sb = StringBuilder()
        sb.append(tableStart(widths))
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        listOf("الاسم", "المصاريف (جنيه)", "الوقت").forEachIndexed { idx, h ->
            sb.append(cell(h, widths[idx], bold = true, shading = "0B4F3A", align = "center"))
        }
        sb.append("</w:tr>")
        // سطر واحد لكل شخص في اليوم بمجموعه، والأوقات في خلية الوقت
        PersonDayGrouping.group(dayRows).forEachIndexed { idx, group ->
            val shade = if (idx % 2 == 1) "F2F7F4" else null
            sb.append("<w:tr>")
            val notes = group.entries.map { it.note }.filter { it.isNotBlank() }
                .distinct().joinToString("، ")
            val nameText = if (notes.isBlank()) group.name
            else "${group.name} ($notes)"
            sb.append(cell(nameText, widths[0], shading = shade))
            sb.append(
                cell(
                    Format.money(group.total), widths[1],
                    shading = shade, align = "center"
                )
            )
            val times = if (group.entries.size == 1) {
                Format.time(group.entries.first().timestamp)
            } else {
                group.entries.joinToString(" + ") {
                    "${Format.money(it.amount)} ${Format.time(it.timestamp)}"
                }
            }
            sb.append(cell(times, widths[2], shading = shade, align = "center"))
            sb.append("</w:tr>")
        }
        sb.append("<w:tr>")
        sb.append(cell("إجمالي اليوم", widths[0], bold = true, shading = "FFF2CC", sizeHalfPoints = 32))
        sb.append(
            cell(
                Format.money(dayRows.sumOf { it.amount }), widths[1],
                bold = true, shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append(cell("", widths[2], shading = "FFF2CC"))
        sb.append("</w:tr></w:tbl>")
        return sb.toString()
    }

    /** جدول ملخص أشخاص: الاسم | المصاريف | عدد المرات + إجمالي كلي. */
    private fun personSummaryTableXml(
        summary: List<PersonSummary.PersonTotal>,
        total: Long,
        count: Int
    ): String {
        val widths = listOf(4200, 2800, 2000)
        val sb = StringBuilder()
        sb.append(tableStart(widths))
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        val headers = listOf("الاسم", "المصاريف (جنيه)", "عدد المرات")
        headers.forEachIndexed { idx, h ->
            sb.append(cell(h, widths[idx], bold = true, shading = "0B4F3A", align = "center"))
        }
        sb.append("</w:tr>")
        summary.forEachIndexed { idx, person ->
            val shade = if (idx % 2 == 1) "F2F7F4" else null
            sb.append("<w:tr>")
            sb.append(cell(person.name, widths[0], shading = shade))
            sb.append(
                cell(
                    Format.money(person.total), widths[1],
                    shading = shade, align = "center"
                )
            )
            sb.append(
                cell(
                    person.count.toString(), widths[2],
                    shading = shade, align = "center"
                )
            )
            sb.append("</w:tr>")
        }
        sb.append("<w:tr>")
        sb.append(cell("الإجمالي الكلي", widths[0], bold = true, shading = "FFF2CC", sizeHalfPoints = 32))
        sb.append(
            cell(
                Format.money(total), widths[1], bold = true,
                shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append(
            cell(
                count.toString(), widths[2], bold = true,
                shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append("</w:tr></w:tbl>")
        return sb.toString()
    }


    /** قسم إنتاج المكن — دايماً موجود حتى لو صفر. */
    private fun productionSectionXml(
        entries: List<ProductionEntry>,
        divisor: Double,
        label: String
    ): String {
        val sb = StringBuilder()
        sb.append(paragraph("", 14))
        sb.append(
            paragraph(
                ProductionMath.lineText(entries, divisor, label) +
                    "",
                34, bold = true, color = "0B4F3A"
            )
        )
        val hasColors = entries.any { it.color.isNotBlank() }
        val widths = if (hasColors) {
            listOf(2400, 1800, 2000, 1600, 1200)
        } else {
            listOf(3000, 2200, 2200, 1600)
        }
        sb.append(tableStart(widths))
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        val headers = if (hasColors) {
            listOf("المكنة", "اللون", "الوزن (كيلو)", "شيكارة", "جواني")
        } else {
            listOf("المكنة", "الوزن (كيلو)", "شيكارة", "جواني")
        }
        headers.forEachIndexed { idx, h ->
            sb.append(cell(h, widths[idx], bold = true, shading = "0B4F3A", align = "center"))
        }
        sb.append("</w:tr>")
        // صف لكل مكنة، ولو فيه ألوان صف لكل مكنة+لون
        data class ProdRow(val machine: String, val color: String, val kg: Double, val count: Int)
        val prodRows = if (hasColors) {
            entries.groupBy { it.machine.trim() to it.color.trim() }
                .map { (key, group) ->
                    ProdRow(key.first, key.second, group.sumOf { it.kg }, group.size)
                }
                .sortedWith(
                    compareBy<ProdRow> { it.machine }
                        .thenByDescending { it.kg }
                )
        } else {
            ProductionMath.perMachine(entries).map {
                ProdRow(it.machine, "", it.kg, it.count)
            }
        }
        prodRows.forEachIndexed { idx, row ->
            val shade = if (idx % 2 == 1) "F2F7F4" else null
            var col = 0
            sb.append("<w:tr>")
            sb.append(cell(row.machine, widths[col++], shading = shade))
            if (hasColors) {
                sb.append(
                    cell(
                        row.color.ifBlank { "من غير لون" }, widths[col++],
                        shading = shade, align = "center"
                    )
                )
            }
            sb.append(
                cell(
                    ProductionMath.number(row.kg), widths[col++],
                    shading = shade, align = "center"
                )
            )
            sb.append(
                cell(
                    ProductionMath.number(ProductionMath.sacks(row.kg, divisor)),
                    widths[col++], shading = shade, align = "center"
                )
            )
            sb.append(
                cell(
                    ProductionMath.number(ProductionMath.joniCount(row.kg)),
                    widths[col], shading = shade, align = "center"
                )
            )
            sb.append("</w:tr>")
        }
        if (hasColors) {
            // إجمالي كل مكنة لوحدها ثم إجمالي كل لون في الفترة
            for (machine in ProductionMath.perMachine(entries)) {
                sb.append("<w:tr>")
                sb.append(cell("إجمالي ${machine.machine}", widths[0], bold = true, shading = "E8F3EC"))
                sb.append(cell("", widths[1], bold = true, shading = "E8F3EC", align = "center"))
                sb.append(cell(ProductionMath.number(machine.kg), widths[2], bold = true, shading = "E8F3EC", align = "center"))
                sb.append(cell(ProductionMath.number(ProductionMath.sacks(machine.kg, divisor)), widths[3], bold = true, shading = "E8F3EC", align = "center"))
                sb.append(cell(ProductionMath.number(ProductionMath.joniCount(machine.kg)), widths[4], bold = true, shading = "E8F3EC", align = "center"))
                sb.append("</w:tr>")
            }
            for (colorTotal in ProductionMath.perColor(entries)) {
                sb.append("<w:tr>")
                sb.append(cell("صافي لون ${colorTotal.color} (من كل المكن)", widths[0], bold = true, shading = "FFF8E1"))
                sb.append(cell(colorTotal.color, widths[1], bold = true, shading = "FFF8E1", align = "center"))
                sb.append(cell(ProductionMath.number(colorTotal.kg), widths[2], bold = true, shading = "FFF8E1", align = "center"))
                sb.append(cell(ProductionMath.number(ProductionMath.sacks(colorTotal.kg, divisor)), widths[3], bold = true, shading = "FFF8E1", align = "center"))
                sb.append(cell(ProductionMath.number(ProductionMath.joniCount(colorTotal.kg)), widths[4], bold = true, shading = "FFF8E1", align = "center"))
                sb.append("</w:tr>")
            }
        }
        sb.append("<w:tr>")
        var totalCol = 0
        sb.append(
            cell(
                "المجموع الكلي", widths[totalCol++], bold = true,
                shading = "FFF2CC", sizeHalfPoints = 32
            )
        )
        if (hasColors) {
            sb.append(
                cell(
                    "", widths[totalCol++], bold = true,
                    shading = "FFF2CC", align = "center", sizeHalfPoints = 32
                )
            )
        }
        sb.append(
            cell(
                ProductionMath.number(ProductionMath.totalKg(entries)),
                widths[totalCol++],
                bold = true, shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append(
            cell(
                ProductionMath.number(
                    ProductionMath.sacks(ProductionMath.totalKg(entries), divisor)
                ), widths[totalCol++], bold = true, shading = "FFF2CC",
                align = "center", sizeHalfPoints = 32
            )
        )
        sb.append(
            cell(
                ProductionMath.number(
                    ProductionMath.joniCount(ProductionMath.totalKg(entries))
                ), widths[totalCol], bold = true,
                shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append("</w:tr></w:tbl>")
        return sb.toString()
    }

    private fun tableStart(widths: List<Int>): String {
        val sb = StringBuilder()
        sb.append("<w:tbl><w:tblPr>")
        sb.append("""<w:tblW w:w="9000" w:type="dxa"/><w:bidiVisual/>""")
        sb.append("""<w:tblLayout w:type="fixed"/>""")
        sb.append(
            "<w:tblBorders>" +
                listOf("top", "left", "bottom", "right", "insideH", "insideV")
                    .joinToString("") { """<w:$it w:val="single" w:sz="6" w:space="0" w:color="9DB8AB"/>""" } +
                "</w:tblBorders>"
        )
        sb.append("""<w:tblCellMar><w:top w:w="60" w:type="dxa"/><w:bottom w:w="60" w:type="dxa"/><w:left w:w="100" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar>""")
        sb.append("</w:tblPr><w:tblGrid>")
        widths.forEach { sb.append("""<w:gridCol w:w="$it"/>""") }
        sb.append("</w:tblGrid>")
        return sb.toString()
    }

    private fun pack(documentXml: String, generatedAt: Long): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putEntry("[Content_Types].xml", contentTypes())
            zip.putEntry("_rels/.rels", rels())
            zip.putEntry("word/document.xml", documentXml)
            zip.putEntry("docProps/core.xml", coreProps(generatedAt))
        }
        return out.toByteArray()
    }

    private fun documentStart(): String =
        """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""" +
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main"><w:body>"""

    private fun documentEnd(): String =
        paragraph("", 16) +
            paragraph("تم الإنشاء بواسطة تطبيق Hero دفتر", 22, color = "5A6B62") +
            """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""" +
            """<w:pgMar w:top="720" w:right="720" w:bottom="720" w:left="720" w:header="360" w:footer="360" w:gutter="0"/>""" +
            """<w:bidi/></w:sectPr></w:body></w:document>"""

    private fun weeklyHeader(
        sb: StringBuilder, title: String,
        weekStartTs: Long, generatedAt: Long, settings: ReportSettings
    ) {
        sb.append(paragraph(title, 42, bold = true, align = "center", color = "0B4F3A"))
        sb.append(
            paragraph(
                WeekReport.rangeLabel(weekStartTs), 30,
                bold = true, align = "center"
            )
        )
        if (settings.supervisor.isNotBlank()) {
            sb.append(paragraph("المشرف: ${settings.supervisor}", 26, align = "center"))
        }
        if (settings.site.isNotBlank()) {
            sb.append(paragraph("الموقع: ${settings.site}", 26, align = "center"))
        }
        sb.append(
            paragraph(
                "تاريخ الإنشاء: ${Format.dayLabel(generatedAt)} — ${Format.time(generatedAt)}",
                24, align = "center", color = "5A6B62"
            )
        )
    }

    /** جدول عمليات شخص في الأسبوع: اليوم | المصاريف | التاريخ | الوقت. */
    private fun personWeekTableXml(person: PersonWeek): String {
        val widths = listOf(1800, 2600, 2400, 2200)
        val sb = StringBuilder()
        sb.append("<w:tbl><w:tblPr>")
        sb.append("""<w:tblW w:w="9000" w:type="dxa"/><w:bidiVisual/>""")
        sb.append("""<w:tblLayout w:type="fixed"/>""")
        sb.append(
            "<w:tblBorders>" +
                listOf("top", "left", "bottom", "right", "insideH", "insideV")
                    .joinToString("") { """<w:$it w:val="single" w:sz="6" w:space="0" w:color="9DB8AB"/>""" } +
                "</w:tblBorders>"
        )
        sb.append("""<w:tblCellMar><w:top w:w="60" w:type="dxa"/><w:bottom w:w="60" w:type="dxa"/><w:left w:w="100" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar>""")
        sb.append("</w:tblPr><w:tblGrid>")
        widths.forEach { sb.append("""<w:gridCol w:w="$it"/>""") }
        sb.append("</w:tblGrid>")
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        listOf("اليوم", "المصاريف (جنيه)", "التاريخ", "الوقت").forEachIndexed { idx, h ->
            sb.append(cell(h, widths[idx], bold = true, shading = "0B4F3A", align = "center"))
        }
        sb.append("</w:tr>")
        person.entries.forEachIndexed { idx, entry ->
            val shade = if (idx % 2 == 1) "F2F7F4" else null
            sb.append("<w:tr>")
            sb.append(
                cell(
                    Format.weekdayName(entry.timestamp), widths[0],
                    bold = true, shading = shade, align = "center"
                )
            )
            val amountText = Format.money(entry.amount) +
                if (entry.note.isBlank()) "" else " (${entry.note})"
            sb.append(cell(amountText, widths[1], shading = shade, align = "center"))
            sb.append(cell(Format.date(entry.timestamp), widths[2], shading = shade, align = "center"))
            sb.append(cell(Format.time(entry.timestamp), widths[3], shading = shade, align = "center"))
            sb.append("</w:tr>")
        }
        sb.append("<w:tr>")
        sb.append(cell("مجموع الأسبوع", widths[0], bold = true, shading = "FFF2CC", sizeHalfPoints = 32))
        sb.append(
            cell(
                Format.money(person.total), widths[1], bold = true,
                shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        sb.append(cell("", widths[2], shading = "FFF2CC"))
        sb.append(cell("", widths[3], shading = "FFF2CC"))
        sb.append("</w:tr></w:tbl>")
        return sb.toString()
    }

    private fun ZipOutputStream.putEntry(name: String, content: String) {
        putNextEntry(ZipEntry(name))
        write(content.toByteArray(Charsets.UTF_8))
        closeEntry()
    }

    private fun contentTypes(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/word/document.xml" ContentType="application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"/><Override PartName="/docProps/core.xml" ContentType="application/vnd.openxmlformats-package.core-properties+xml"/></Types>"""

    private fun rels(): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="word/document.xml"/><Relationship Id="rId2" Type="http://schemas.openxmlformats.org/package/2006/relationships/metadata/core-properties" Target="docProps/core.xml"/></Relationships>"""

    private fun coreProps(generatedAt: Long): String = """<?xml version="1.0" encoding="UTF-8" standalone="yes"?>
<cp:coreProperties xmlns:cp="http://schemas.openxmlformats.org/package/2006/metadata/core-properties" xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:title>كشف مصاريف</dc:title><dc:creator>Hero دفتر</dc:creator></cp:coreProperties>"""

    private fun esc(text: String): String = text
        .replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        .replace("\"", "&quot;").replace("'", "&apos;")

    /** فقرة عربية RTL. الحجم بنصف النقطة (28 = 14pt). */
    private fun paragraph(
        text: String,
        sizeHalfPoints: Int = 28,
        bold: Boolean = false,
        align: String = "right",
        color: String? = null
    ): String {
        val boldTag = if (bold) "<w:b/><w:bCs/>" else ""
        val colorTag = if (color != null) """<w:color w:val="$color"/>""" else ""
        return """<w:p><w:pPr><w:bidi/><w:jc w:val="$align"/><w:spacing w:after="40"/></w:pPr>""" +
            """<w:r><w:rPr><w:rFonts w:ascii="Calibri" w:hAnsi="Calibri" w:cs="Calibri"/>""" +
            """$boldTag$colorTag<w:sz w:val="$sizeHalfPoints"/><w:szCs w:val="$sizeHalfPoints"/><w:rtl/></w:rPr>""" +
            """<w:t xml:space="preserve">${esc(text)}</w:t></w:r></w:p>"""
    }

    private fun cell(
        text: String,
        widthTwips: Int,
        bold: Boolean = false,
        shading: String? = null,
        align: String = "right",
        sizeHalfPoints: Int = 28
    ): String {
        val shadeTag = if (shading != null) {
            """<w:shd w:val="clear" w:color="auto" w:fill="$shading"/>"""
        } else ""
        return """<w:tc><w:tcPr><w:tcW w:w="$widthTwips" w:type="dxa"/>$shadeTag""" +
            """<w:vAlign w:val="center"/></w:tcPr>""" +
            paragraph(text, sizeHalfPoints, bold, align) + "</w:tc>"
    }

    private fun documentXml(
        periodLabel: String,
        generatedAt: Long,
        rows: List<Entry>,
        total: Long,
        settings: ReportSettings,
        totalLabel: String,
        productionEntries: List<ProductionEntry> = emptyList(),
        divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        productionLabel: String = "الإنتاج"
    ): String {
        // عرض الأعمدة بالتوِيب — المجموع يناسب A4 بهوامش عادية
        val widths = listOf(550, 3400, 2000, 1700, 1350)
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8" standalone="yes"?>""")
        sb.append(
            """<w:document xmlns:w="http://schemas.openxmlformats.org/wordprocessingml/2006/main">""" +
                "<w:body>"
        )
        sb.append(
            paragraph(
                settings.title.ifBlank { "كشف مصاريف" }, 44,
                bold = true, align = "center", color = "0B7A55"
            )
        )
        sb.append(paragraph(periodLabel, 30, bold = true, align = "center"))
        if (settings.supervisor.isNotBlank()) {
            sb.append(paragraph("المشرف: ${settings.supervisor}", 26, align = "center"))
        }
        if (settings.site.isNotBlank()) {
            sb.append(paragraph("الموقع: ${settings.site}", 26, align = "center"))
        }
        sb.append(
            paragraph(
                "تاريخ الإنشاء: ${Format.dayLabel(generatedAt)} — ${Format.time(generatedAt)}",
                24, align = "center", color = "5A6B62"
            )
        )
        sb.append(paragraph("", 16))

        // الجدول — bidiVisual يجعل أول خلية على اليمين
        sb.append("<w:tbl><w:tblPr>")
        sb.append("""<w:tblW w:w="9000" w:type="dxa"/><w:bidiVisual/>""")
        sb.append("""<w:tblLayout w:type="fixed"/>""")
        sb.append(
            "<w:tblBorders>" +
                listOf("top", "left", "bottom", "right", "insideH", "insideV")
                    .joinToString("") { """<w:$it w:val="single" w:sz="6" w:space="0" w:color="9DB8AB"/>""" } +
                "</w:tblBorders>"
        )
        sb.append("""<w:tblCellMar><w:top w:w="60" w:type="dxa"/><w:bottom w:w="60" w:type="dxa"/><w:left w:w="100" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar>""")
        sb.append("</w:tblPr><w:tblGrid>")
        widths.forEach { sb.append("""<w:gridCol w:w="$it"/>""") }
        sb.append("</w:tblGrid>")

        val isDaily = rows.map { Format.startOfDay(it.timestamp) }
            .distinct().size <= 1
        // رأس الجدول — اليومي: الاسم | الحضور | المصاريف
        sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
        val headers = if (isDaily) {
            listOf("م", "الاسم", "الحضور", "المصاريف (جنيه)", "الوقت")
        } else {
            listOf("م", "الاسم", "المصاريف (جنيه)", "التاريخ", "الوقت")
        }
        headers.forEachIndexed { idx, h ->
            sb.append(cell(h, widths[idx], bold = true, shading = "D9EAD3", align = "center"))
        }
        sb.append("</w:tr>")
        val displayRows = if (isDaily) {
            // كشف يومي: كل اسم مرة واحدة بمجموعه (الصفر حضور)
            PersonDayGrouping.group(rows).map { group ->
                group.entries.first().copy(amount = group.total, note = "")
            }
        } else rows
        displayRows.forEachIndexed { idx, entry ->
            val shade = if (idx % 2 == 1) "F2F7F4" else null
            sb.append("<w:tr>")
            sb.append(cell((idx + 1).toString(), widths[0], shading = shade, align = "center"))
            val nameText = if (entry.note.isBlank()) entry.name else "${entry.name} (${entry.note})"
            sb.append(cell(nameText, widths[1], shading = shade))
            if (isDaily) {
                sb.append(cell("✓", widths[2], shading = shade, align = "center"))
                sb.append(cell(Format.money(entry.amount), widths[3], shading = shade, align = "center"))
            } else {
                sb.append(cell(Format.money(entry.amount), widths[2], shading = shade, align = "center"))
                sb.append(cell(Format.date(entry.timestamp), widths[3], shading = shade, align = "center"))
            }
            sb.append(cell(Format.time(entry.timestamp), widths[4], shading = shade, align = "center"))
            sb.append("</w:tr>")
        }

        // سطر الإجمالي
        sb.append("<w:tr>")
        sb.append(cell("", widths[0], shading = "FFF2CC"))
        sb.append(cell(totalLabel, widths[1], bold = true, shading = "FFF2CC", sizeHalfPoints = 32))
        if (isDaily) sb.append(cell("", widths[2], shading = "FFF2CC"))
        sb.append(
            cell(
                Format.money(total), widths[if (isDaily) 3 else 2], bold = true,
                shading = "FFF2CC", align = "center", sizeHalfPoints = 32
            )
        )
        if (!isDaily) sb.append(cell("", widths[3], shading = "FFF2CC"))
        sb.append(cell("", widths[4], shading = "FFF2CC"))
        sb.append("</w:tr>")

        sb.append("</w:tbl>")
        sb.append(paragraph("", 16))
        sb.append(
            paragraph(
                if (isDaily) {
                    "الحضور: ${displayRows.size} — إجمالي المصاريف: " +
                        Format.moneyWithCurrency(total)
                } else {
                    "عدد العمليات: ${rows.size} — $totalLabel: " +
                        Format.moneyWithCurrency(total)
                },
                28, bold = true
            )
        )
        // ملخص كل شخص في الفترة — الأسبوع/الشهر بس، اليومي قائمة واحدة
        val summary = PersonSummary.summaryTotals(rows)
        if (!isDaily && summary.isNotEmpty()) {
            sb.append(paragraph("", 16))
            sb.append(paragraph("ملخص كل شخص", 34, bold = true, color = "0B7A55"))
            val summaryWidths = listOf(4200, 2800, 2000)
            sb.append("<w:tbl><w:tblPr>")
            sb.append("""<w:tblW w:w="9000" w:type="dxa"/><w:bidiVisual/>""")
            sb.append("""<w:tblLayout w:type="fixed"/>""")
            sb.append(
                "<w:tblBorders>" +
                    listOf("top", "left", "bottom", "right", "insideH", "insideV")
                        .joinToString("") { """<w:$it w:val="single" w:sz="6" w:space="0" w:color="9DB8AB"/>""" } +
                    "</w:tblBorders>"
            )
            sb.append("""<w:tblCellMar><w:top w:w="60" w:type="dxa"/><w:bottom w:w="60" w:type="dxa"/><w:left w:w="100" w:type="dxa"/><w:right w:w="100" w:type="dxa"/></w:tblCellMar>""")
            sb.append("</w:tblPr><w:tblGrid>")
            summaryWidths.forEach { sb.append("""<w:gridCol w:w="$it"/>""") }
            sb.append("</w:tblGrid>")
            sb.append("<w:tr><w:trPr><w:tblHeader/></w:trPr>")
            sb.append(cell("الاسم", summaryWidths[0], bold = true, shading = "D9EAD3", align = "center"))
            sb.append(cell("المصاريف (جنيه)", summaryWidths[1], bold = true, shading = "D9EAD3", align = "center"))
            sb.append(cell("عدد المرات", summaryWidths[2], bold = true, shading = "D9EAD3", align = "center"))
            sb.append("</w:tr>")
            summary.forEachIndexed { idx, person ->
                val shade = if (idx % 2 == 1) "F2F7F4" else null
                sb.append("<w:tr>")
                sb.append(cell(person.name, summaryWidths[0], shading = shade))
                sb.append(cell(Format.money(person.total), summaryWidths[1], shading = shade, align = "center"))
                sb.append(cell(person.count.toString(), summaryWidths[2], shading = shade, align = "center"))
                sb.append("</w:tr>")
            }
            sb.append("<w:tr>")
            sb.append(cell("الإجمالي الكلي", summaryWidths[0], bold = true, shading = "FFF2CC", sizeHalfPoints = 32))
            sb.append(cell(Format.money(total), summaryWidths[1], bold = true, shading = "FFF2CC", align = "center", sizeHalfPoints = 32))
            sb.append(cell(rows.size.toString(), summaryWidths[2], bold = true, shading = "FFF2CC", align = "center", sizeHalfPoints = 32))
            sb.append("</w:tr>")
            sb.append("</w:tbl>")
        }
        sb.append(productionSectionXml(productionEntries, divisor, productionLabel))
        sb.append(paragraph("", 16))
        sb.append(paragraph("تم الإنشاء بواسطة تطبيق Hero دفتر", 22, color = "5A6B62"))

        // إعداد الصفحة A4
        sb.append(
            """<w:sectPr><w:pgSz w:w="11906" w:h="16838"/>""" +
                """<w:pgMar w:top="720" w:right="720" w:bottom="720" w:left="720" w:header="360" w:footer="360" w:gutter="0"/>""" +
                """<w:bidi/></w:sectPr>"""
        )
        sb.append("</w:body></w:document>")
        return sb.toString()
    }
}
