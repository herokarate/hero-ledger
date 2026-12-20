package com.hero.ledger

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout

/** مكوّنات واجهة إنتاج المكن: قسم في آخر الجداول وجدول الإنتاج نفسه. */
object ProductionUi {

    val UNITS = listOf("كيلو", "شيكارة", "جوني")

    /** شرائح وحدة الإدخال: كيلو | شيكارة | جوني — المختار واضح قوي. */
    fun unitChips(
        context: android.content.Context, selected: String,
        onPick: (String) -> Unit
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (unit in UNITS) {
            val chip = Ui.chip(context, unit, unit == selected).apply {
                minHeight = Ui.dp(context, 52)
                contentDescription = "وحدة الإدخال $unit"
                setOnClickListener { onPick(unit) }
            }
            row.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(context, 6)
            })
        }
        return row
    }


    /**
     * سطر/قسم الإنتاج في آخر جدول اليوم/الأسبوع/الشهر — كأنه فرد
     * في الجدول بس ده الإنتاج، ومش بيتلخبط مع مجاميع الأشخاص.
     * دايماً ظاهر حتى لو صفر.
     */
    fun sectionCard(
        context: Context,
        label: String,
        entries: List<ProductionEntry>,
        divisor: Double
    ): View {
        val p = Ui.p
        val card = Ui.card(context, p.tertiaryContainer)
        card.addView(
            Ui.text(
                context,
                "🏭 $label: ${ProductionMath.summaryText(
                    ProductionMath.totalKg(entries), divisor
                )}",
                20f, bold = true, color = p.onTertiaryContainer
            )
        )
        for (machine in ProductionMath.perMachine(entries)) {
            card.addView(
                Ui.text(
                    context,
                    "• ${machine.machine}: ${ProductionMath.summaryText(
                        machine.kg, divisor
                    )}",
                    17f, color = p.onTertiaryContainer
                ),
                Ui.matchWrap(topMarginDp = 4, context = context)
            )
            val machineEntries = entries.filter {
                it.machine.trim() == machine.machine
            }
            if (machineEntries.any { it.color.isNotBlank() }) {
                for (colorTotal in ProductionMath.perColor(machineEntries)) {
                    card.addView(
                        Ui.text(
                            context,
                            "● ${colorTotal.color}: " +
                                "${ProductionMath.summaryText(colorTotal.kg, divisor)}" +
                                "",
                            15f, color = ProductionColors.dotColor(colorTotal.color)
                        ),
                        Ui.matchWrap(topMarginDp = 2, context = context)
                    )
                }
            }
        }
        if (entries.any { it.color.isNotBlank() }) {
            card.addView(
                Ui.text(
                    context, "🎨 صافي كل لون (من كل المكن):",
                    18f, bold = true, color = p.onTertiaryContainer
                ),
                Ui.matchWrap(topMarginDp = 10, context = context)
            )
            for (colorTotal in ProductionMath.perColor(entries)) {
                card.addView(
                    Ui.text(
                        context,
                        "● ${colorTotal.color}: " +
                            ProductionMath.summaryText(colorTotal.kg, divisor),
                        17f, bold = true,
                        color = ProductionColors.dotColor(colorTotal.color)
                    ),
                    Ui.matchWrap(topMarginDp = 3, context = context)
                )
            }
            card.addView(
                Ui.text(
                    context,
                    "المجموع الكلي: ${ProductionMath.summaryText(
                        ProductionMath.totalKg(entries), divisor
                    )}",
                    18f, bold = true, color = p.onTertiaryContainer
                ),
                Ui.matchWrap(topMarginDp = 6, context = context)
            )
        }
        card.contentDescription =
            ProductionMath.sectionText(entries, divisor, label)
        return card
    }

    /**
     * صافي كل لون لوحده من كل المكن (0.1.12): الأخضر من كل المكن
     * كذا، الأسود كذا، الأزرق كذا… وفي الآخر المجموع الكلي.
     */
    fun colorNetCard(
        context: Context,
        entries: List<ProductionEntry>,
        divisor: Double
    ): View {
        val p = Ui.p
        val card = Ui.card(context)
        if (entries.isEmpty()) {
            card.addView(
                Ui.text(
                    context, "مفيش إنتاج في الفترة دي لسه.",
                    17f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                )
            )
            return card
        }
        for (colorTotal in ProductionMath.perColor(entries)) {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                Ui.text(
                    context, "● ${colorTotal.color}", 19f, bold = true,
                    color = ProductionColors.dotColor(colorTotal.color)
                ),
                Ui.weightWrap(1f)
            )
            row.addView(
                Ui.text(
                    context,
                    ProductionMath.summaryText(colorTotal.kg, divisor),
                    18f, bold = true, color = p.primary
                )
            )
            card.addView(row, Ui.matchWrap(topMarginDp = 6, context = context))
        }
        card.addView(Ui.divider(context), Ui.matchWrap(topMarginDp = 10, context = context))
        val totalRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        totalRow.addView(
            Ui.text(context, "المجموع الكلي", 20f, bold = true),
            Ui.weightWrap(1f)
        )
        totalRow.addView(
            Ui.text(
                context,
                ProductionMath.summaryText(ProductionMath.totalKg(entries), divisor),
                19f, bold = true, color = p.primary
            )
        )
        card.addView(totalRow, Ui.matchWrap(topMarginDp = 8, context = context))
        card.contentDescription =
            "صافي كل لون من كل المكن، والمجموع الكلي " +
                ProductionMath.summaryText(ProductionMath.totalKg(entries), divisor)
        return card
    }

    /** كروت كل مكنة لوحدها: الوزن والشيكارة. */
    fun machineCards(
        context: Context,
        entries: List<ProductionEntry>,
        divisor: Double,
        machines: List<String>,
        onMachineClick: ((String) -> Unit)? = null
    ): View {
        val p = Ui.p
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val totals = ProductionMath.perMachine(entries)
            .associateBy { it.machine }
        // النشط يظهر حتى لو صفر، والمخفي يظهر بس لو ليه إنتاج في الفترة
        val names = MachineSettings.visibleMachines(machines, totals.keys)
        names.forEachIndexed { index, name ->
            val total = totals[name]
            val kg = total?.kg ?: 0.0
            val card = Ui.card(context).apply {
                gravity = Gravity.CENTER_HORIZONTAL
                setPadding(
                    Ui.dp(context, 10), Ui.dp(context, 12),
                    Ui.dp(context, 10), Ui.dp(context, 12)
                )
            }
            card.addView(
                Ui.text(context, name, 18f, bold = true, gravity = Gravity.CENTER)
            )
            card.addView(
                Ui.text(
                    context, ProductionMath.kgText(kg), 20f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                )
            )
            card.addView(
                Ui.text(
                    context, ProductionMath.sacksText(kg, divisor), 17f,
                    bold = true, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                )
            )
            card.addView(
                Ui.text(
                    context, ProductionMath.joniText(kg), 14f,
                    color = p.onSurfaceVariant, gravity = Gravity.CENTER
                )
            )
            val machineEntries = entries.filter { it.machine.trim() == name }
            if (machineEntries.any { it.color.isNotBlank() }) {
                for (colorTotal in ProductionMath.perColor(machineEntries)) {
                    card.addView(
                        Ui.text(
                            context,
                            "● ${colorTotal.color}: " +
                                ProductionMath.summaryText(colorTotal.kg, divisor),
                            13f, bold = true,
                            color = ProductionColors.dotColor(colorTotal.color),
                            gravity = Gravity.CENTER
                        )
                    )
                }
            }
            if (onMachineClick != null) {
                card.addView(
                    Ui.text(
                        context, "دوس للتفاصيل ‹", 13f, bold = true,
                        color = p.primary, gravity = Gravity.CENTER
                    )
                )
                card.isClickable = true
                card.isFocusable = true
                card.contentDescription = "$name — دوس لفتح جدول المكنة كامل"
                card.setOnClickListener { onMachineClick(name) }
                Vibe.pressable(card)
            }
            val params = Ui.weightWrap(1f)
            if (index < names.lastIndex) params.marginEnd = Ui.dp(context, 8)
            row.addView(card, params)
        }
        return row
    }

    /** جدول الإنتاج الصريح: المكنة | الوزن | شيكارة | الوقت (+التاريخ). */
    fun tableCard(
        context: Context,
        entries: List<ProductionEntry>,
        divisor: Double,
        showDate: Boolean = false,
        onRowClick: ((ProductionEntry) -> Unit)? = null
    ): View {
        val p = Ui.p
        val weights = floatArrayOf(1.4f, 1.1f, 1.2f, 1.0f, 1.1f)
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            background = Ui.rounded(p.surfaceContainerLow, 24, context)
            elevation = Ui.dp(context, 1).toFloat()
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(
                        0, 0, view.width, view.height,
                        Ui.dp(context, 24).toFloat()
                    )
                }
            }
        }
        fun rowLayout(bg: Int) = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bg)
        }
        fun cell(text: String, weight: Float, bold: Boolean, color: Int): View =
            Ui.text(context, text, 17f, bold = bold, color = color,
                gravity = Gravity.CENTER).apply {
                setPadding(
                    Ui.dp(context, 8), Ui.dp(context, 10),
                    Ui.dp(context, 8), Ui.dp(context, 10)
                )
                layoutParams = Ui.weightWrap(weight)
            }

        val header = rowLayout(p.primary)
        listOf("المكنة", "اللون", "الوزن", "شيكارة", if (showDate) "التاريخ والوقت" else "الوقت")
            .forEachIndexed { i, h ->
                header.addView(
                    cell(h, weights[i], bold = true, color = android.graphics.Color.WHITE)
                )
            }
        card.addView(header)

        entries.sortedWith(compareBy({ it.timestamp }, { it.id }))
            .forEachIndexed { index, entry ->
                if (index > 0) card.addView(Ui.divider(context))
                val row = rowLayout(
                    if (index % 2 == 1) p.surfaceContainer
                    else android.graphics.Color.TRANSPARENT
                )
                row.addView(cell(entry.machine, weights[0], true, p.onSurface))
                row.addView(
                    cell(
                        if (entry.color.isBlank()) "—"
                        else "● ${entry.color}",
                        weights[1], entry.color.isNotBlank(),
                        if (entry.color.isBlank()) p.onSurfaceVariant
                        else ProductionColors.dotColor(entry.color)
                    )
                )
                row.addView(
                    cell(ProductionMath.kgText(entry.kg), weights[2], true, p.primary)
                )
                row.addView(
                    cell(
                        ProductionMath.number(
                            ProductionMath.sacks(entry.kg, divisor)
                        ),
                        weights[3], true, p.primary
                    )
                )
                row.addView(
                    cell(
                        if (showDate) {
                            "${Format.shortDate(entry.timestamp)}\n" +
                                Format.time(entry.timestamp)
                        } else Format.time(entry.timestamp),
                        weights[4], false, p.onSurfaceVariant
                    )
                )
                if (onRowClick != null) {
                    row.isClickable = true
                    row.isFocusable = true
                    row.contentDescription =
                        "${entry.machine} ${entry.color} ${ProductionMath.kgText(entry.kg)} — دوس للتعديل أو الحذف"
                    row.setOnClickListener { onRowClick(entry) }
                    Vibe.pressable(row)
                }
                card.addView(row)
            }

        card.addView(Ui.divider(context))
        val totalKg = ProductionMath.totalKg(entries)
        val total = rowLayout(p.secondaryContainer)
        total.addView(cell("إجمالي الإنتاج", weights[0], true, p.onSecondaryContainer))
        total.addView(cell("", weights[1], true, p.onSecondaryContainer))
        total.addView(
            cell(ProductionMath.kgText(totalKg), weights[2], true, p.onSecondaryContainer)
        )
        total.addView(
            cell(
                ProductionMath.number(ProductionMath.sacks(totalKg, divisor)),
                weights[3], true, p.onSecondaryContainer
            )
        )
        total.addView(cell(ProductionMath.joniText(ProductionMath.totalKg(entries)), weights[4], true, p.onSecondaryContainer))
        card.addView(total)
        return card
    }

    /** إضافة مكنة بسرعة: الاسم جاهز تلقائياً وقابل للتعديل. */
    fun showAddMachineDialog(
        activity: Activity, root: FrameLayout, onDone: (String) -> Unit
    ) {
        val input = Ui.input(activity, "اسم المكنة", 20f).apply {
            setText(MachineSettings.nextMachineName(MachineSettings.machines(activity)))
            setSelection(text.length)
            minHeight = Ui.dp(context, 60)
        }
        val container = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
            addView(
                Ui.text(
                    activity,
                    "الاسم جاهز — عدّله لو عاوز، وبعدين احفظ.",
                    16f, color = Ui.p.onSurfaceVariant
                )
            )
            addView(input, Ui.matchWrap(topMarginDp = 10, context = activity))
        }
        AlertDialog.Builder(activity)
            .setTitle("＋ ضيف مكنة")
            .setView(container)
            .setPositiveButton("احفظ المكنة") { _, _ ->
                val name = MachineSettings.addMachine(
                    activity, input.text.toString()
                )
                Vibe.success(activity)
                Ui.snackbar(root, "اتضافت $name ✅")
                onDone(name)
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** إخفاء مكنة واقفة وإرجاعها — التاريخ ما بيتمسش. */
    fun showManageMachinesDialog(
        activity: Activity, root: FrameLayout, onDone: () -> Unit
    ) {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
        }
        column.addView(
            Ui.text(
                activity,
                "المكنة الواقفة اخفيها: هتختفي من التسجيل والكروت، " +
                    "وإنتاجها القديم يفضل محفوظ. تقدر ترجّعها أي وقت.",
                16f, color = Ui.p.onSurfaceVariant
            )
        )
        lateinit var dialog: AlertDialog
        for (name in MachineSettings.machines(activity)) {
            val active = MachineSettings.isActive(activity, name)
            val row = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_VERTICAL
            }
            row.addView(
                Ui.text(
                    activity,
                    if (active) name else "$name (مخفية)",
                    19f, bold = true
                ),
                Ui.weightWrap(1f)
            )
            val toggle = Ui.outlinedButton(
                activity, if (active) "إخفاء" else "إظهار", 17f
            ).apply {
                minHeight = Ui.dp(context, 52)
                contentDescription =
                    if (active) "إخفاء $name" else "إظهار $name"
                setOnClickListener {
                    MachineSettings.setActive(activity, name, !active)
                    Vibe.tick(activity)
                    dialog.dismiss()
                    Ui.snackbar(
                        root,
                        if (active) "اتخفت $name — تاريخها محفوظ"
                        else "رجعت $name ✅"
                    )
                    onDone()
                }
            }
            row.addView(toggle)
            column.addView(row, Ui.matchWrap(topMarginDp = 10, context = activity))
        }
        dialog = AlertDialog.Builder(activity)
            .setTitle("المكن — إخفاء وإظهار")
            .setView(column)
            .setNegativeButton("خلاص", null)
            .create()
        dialog.show()
    }

    /**
     * شرائح لون الشغل (0.1.11): من غير لون + الألوان المعروفة بنقطتها،
     * والمختار بحالة واضحة. النص الحر يفضل في خانة اللون نفسها.
     */
    fun colorChips(
        context: Context,
        selected: String,
        onPick: (String) -> Unit
    ): View {
        val column = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        val options = listOf("") + ProductionColors.KNOWN
        options.chunked(3).forEach { chunk ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
            }
            chunk.forEachIndexed { index, color ->
                val label = if (color.isEmpty()) "من غير لون" else "● $color"
                val chip = Ui.chip(context, label, color == selected.trim()).apply {
                    minHeight = Ui.dp(context, 48)
                    contentDescription =
                        if (color.isEmpty()) "من غير لون" else "لون $color"
                    setOnClickListener {
                        Vibe.tick(context)
                        onPick(color)
                    }
                }
                row.addView(chip, Ui.weightWrap(1f).apply {
                    if (index < chunk.lastIndex) marginEnd = Ui.dp(context, 6)
                })
            }
            column.addView(row, Ui.matchWrap(topMarginDp = 6, context = context))
        }
        return column
    }
}
