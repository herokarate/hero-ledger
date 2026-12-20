package com.hero.ledger

import android.content.Context
import android.graphics.Typeface
import android.text.Spannable
import android.text.SpannableString
import android.text.style.BackgroundColorSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

/**
 * الجدول الصريح: بطاقة لكل يوم فيها جدول حقيقي برأس أعمدة
 * الاسم | المصاريف | الوقت وسطر إجمالي في الآخر.
 * الإنتاج بالمكن في خانته لوحده، مش قدام أسماء الأشخاص.
 * نفس المكوّن يُستخدم لجدول اليوم ولكشف الشهر الموحّد.
 */
object TableUi {

    // أوزان الأعمدة من اليمين: الاسم، المصاريف، الوقت
    private val WEIGHTS = floatArrayOf(2.4f, 1.5f, 1.0f)
    // وضع اليوم: الاسم | الحضور | المصاريف
    private val ATT_WEIGHTS = floatArrayOf(2.4f, 1.0f, 1.5f)

    private fun cell(
        context: Context, value: CharSequence, sizeSp: Float,
        bold: Boolean, color: Int, gravity: Int = Gravity.START
    ): TextView = Ui.text(context, "", sizeSp, bold, color, gravity).apply {
        text = value
        setPadding(
            Ui.dp(context, 10), Ui.dp(context, 10),
            Ui.dp(context, 10), Ui.dp(context, 10)
        )
    }

    private fun rowLayout(context: Context, bg: Int): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(bg)
        }

    /** رأس الجدول المظلّل. */
    fun headerRow(context: Context, attendance: Boolean = false): View {
        val p = Ui.p
        val row = rowLayout(context, p.primary)
        val headers = if (attendance) {
            listOf("الاسم", "الحضور", "المصاريف")
        } else {
            listOf("الاسم", "المصاريف", "الوقت")
        }
        val weights = if (attendance) ATT_WEIGHTS else WEIGHTS
        headers.forEachIndexed { i, h ->
            row.addView(
                cell(
                    context, h, 17f, bold = true, color = android.graphics.Color.WHITE,
                    gravity = if (i == 0) Gravity.START else Gravity.CENTER
                ),
                Ui.weightWrap(weights[i])
            )
        }
        return row
    }

    /** تمييز جزء البحث داخل الاسم. */
    fun highlightedName(context: Context, name: String, query: String): CharSequence {
        val q = query.trim()
        if (q.isEmpty()) return name
        val idx = name.indexOf(q)
        if (idx < 0) return name
        val span = SpannableString(name)
        span.setSpan(
            BackgroundColorSpan(Ui.p.tertiaryContainer),
            idx, idx + q.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        span.setSpan(
            StyleSpan(Typeface.BOLD), idx, idx + q.length,
            Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return span
    }

    /**
     * سطر عملية واحد داخل الجدول. السحب يميناً/يساراً: تعديل/حذف.
     * isNew: سطر لسه محفوظ — يتنوّر لحظة عشان العين تلقطه.
     */
    fun entryRow(
        context: Context,
        entry: Entry,
        zebra: Boolean,
        searchQuery: String = "",
        isNew: Boolean = false,
        hideAmounts: Boolean = false,
        onClick: ((Entry) -> Unit)? = null,
        onSwipeEdit: ((Entry) -> Unit)? = null,
        onSwipeDelete: ((Entry) -> Unit)? = null,
        onNameClick: ((Entry) -> Unit)? = null,
        attendance: Boolean = false
    ): View {
        val p = Ui.p
        val bg = when {
            isNew -> p.primaryContainer
            zebra -> p.surfaceContainer
            else -> android.graphics.Color.TRANSPARENT
        }
        val row = rowLayout(context, bg)

        val nameCell = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(
                Ui.dp(context, 10), Ui.dp(context, 8),
                Ui.dp(context, 10), Ui.dp(context, 8)
            )
        }
        val nameRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        nameRow.addView(avatarView(context, entry.name))
        nameRow.addView(
            Ui.text(context, "", 19f, bold = true, color = p.onSurface).apply {
                text = highlightedName(context, entry.name, searchQuery)
                setPadding(Ui.dp(context, 8), 0, 0, 0)
            }
        )
        nameCell.addView(nameRow)
        nameCell.addView(
            Ui.text(
                context, Format.date(entry.timestamp), 13f,
                color = p.onSurfaceVariant
            )
        )
        if (entry.note.isNotBlank()) {
            nameCell.addView(Ui.text(context, entry.note, 14f, color = p.onSurfaceVariant))
        }
        if (onNameClick != null) {
            // دوسة الاسم تفتح صفحة الشخص، وباقي السطر للتعديل
            nameCell.isClickable = true
            nameCell.isFocusable = true
            nameCell.background = Ui.rippleBg(
                context, android.graphics.Color.TRANSPARENT, 12, p.primary
            )
            nameCell.contentDescription = "افتح صفحة ${entry.name}"
            nameCell.setOnClickListener { onNameClick(entry) }
        }
        val weights = if (attendance) ATT_WEIGHTS else WEIGHTS
        row.addView(nameCell, Ui.weightWrap(weights[0]))
        if (attendance) {
            // عمود الحضور: ✓ لكل مسجل في اليوم، حتى صاحب الصفر
            row.addView(
                cell(
                    context, "✓", 20f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[1])
            )
            row.addView(
                cell(
                    context, MoneyMask.moneyWithCurrency(entry.amount, hideAmounts), 18f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[2])
            )
        } else {
            row.addView(
                cell(
                    context, MoneyMask.moneyWithCurrency(entry.amount, hideAmounts), 18f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[1])
            )
            row.addView(
                cell(
                    context, Format.time(entry.timestamp), 16f,
                    bold = false, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[2])
            )
        }

        if (onClick != null) {
            row.isClickable = true
            row.isFocusable = true
            row.setOnClickListener { onClick(entry) }
        }
        if (onSwipeEdit != null || onSwipeDelete != null) {
            attachSwipe(row, entry, onSwipeEdit, onSwipeDelete)
        }
        if (isNew) {
            row.alpha = 0f
            row.animate().alpha(1f).setDuration(450).start()
            row.postDelayed({
                // رجوع تدريجي للون الطبيعي بعد التنوير
                val normal = if (zebra) p.surfaceContainer else android.graphics.Color.TRANSPARENT
                animateBackground(row, bg, normal)
            }, 1600)
        }
        return row
    }

    private fun animateBackground(view: View, from: Int, to: Int) {
        android.animation.ValueAnimator.ofArgb(from, to).apply {
            duration = 700
            addUpdateListener { view.setBackgroundColor(it.animatedValue as Int) }
            start()
        }
    }

    /** سحب أفقي: اتجاه للتعديل واتجاه للحذف، مع تلوين أثناء السحب. */
    private fun attachSwipe(
        row: View,
        entry: Entry,
        onSwipeEdit: ((Entry) -> Unit)?,
        onSwipeDelete: ((Entry) -> Unit)?
    ) {
        val context = row.context
        val slop = ViewConfiguration.get(context).scaledTouchSlop
        val threshold = Ui.dp(context, 96).toFloat()
        var downX = 0f
        var downY = 0f
        var dragging = false
        row.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY; dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    val dy = event.rawY - downY
                    if (!dragging && abs(dx) > slop && abs(dx) > abs(dy) * 1.6f) {
                        dragging = true
                        v.parent?.requestDisallowInterceptTouchEvent(true)
                    }
                    if (dragging) {
                        v.translationX = dx
                        v.alpha = 1f - (abs(dx) / (threshold * 2.4f)).coerceIn(0f, 0.45f)
                        true
                    } else false
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (!dragging) {
                        false
                    } else {
                        val dx = event.rawX - downX
                        dragging = false
                        when {
                            dx > threshold && onSwipeDelete != null -> {
                                Vibe.delete(context)
                                v.animate().translationX(v.width.toFloat()).alpha(0f)
                                    .setDuration(200)
                                    .withEndAction { onSwipeDelete(entry) }
                                    .start()
                            }
                            dx < -threshold && onSwipeEdit != null -> {
                                Vibe.tick(context)
                                v.animate().translationX(0f).alpha(1f).setDuration(180).start()
                                onSwipeEdit(entry)
                            }
                            else -> {
                                v.animate().translationX(0f).alpha(1f)
                                    .setDuration(220)
                                    .setInterpolator(android.view.animation.OvershootInterpolator(1.6f))
                                    .start()
                            }
                        }
                        true
                    }
                }
                else -> false
            }
        }
    }

    fun avatarColor(name: String): Int =
        android.graphics.Color.parseColor(PersonAvatar.colorHex(name))

    fun avatarView(context: Context, name: String): TextView =
        Ui.text(
            context,
            name.trim().firstOrNull()?.toString() ?: "؟",
            17f, bold = true,
            color = android.graphics.Color.WHITE,
            gravity = Gravity.CENTER
        ).apply {
            background = Ui.rounded(avatarColor(name), 20, context)
            layoutParams = LinearLayout.LayoutParams(
                Ui.dp(context, 40), Ui.dp(context, 40)
            )
            contentDescription = name
        }

    /** سطر الإجمالي في آخر الجدول. */
    fun totalRow(
        context: Context, label: String, total: Long, count: Int? = null,
        hideAmounts: Boolean = false
    ): View {
        val p = Ui.p
        val row = rowLayout(context, p.secondaryContainer)
        val labelText = if (count != null) "$label  ($count عملية)" else label
        row.addView(
            cell(context, labelText, 19f, bold = true, color = p.onSecondaryContainer),
            Ui.weightWrap(WEIGHTS[0])
        )
        row.addView(
            cell(
                context, MoneyMask.moneyWithCurrency(total, hideAmounts), 20f,
                bold = true, color = p.onSecondaryContainer, gravity = Gravity.CENTER
            ),
            Ui.weightWrap(WEIGHTS[1])
        )
        row.addView(
            cell(context, "", 16f, bold = false, color = p.onSecondaryContainer),
            Ui.weightWrap(WEIGHTS[2])
        )
        return row
    }

    /**
     * بطاقة جدول كاملة: عنوان + رأس أعمدة + سطور + سطر إجمالي،
     * داخل بطاقة M3 بزوايا مقصوصة.
     */
    fun tableCard(
        context: Context,
        title: String,
        subtitle: String? = null,
        entries: List<Entry>,
        totalLabel: String = "الإجمالي",
        searchQuery: String = "",
        newEntryIds: Set<Long> = emptySet(),
        hideAmounts: Boolean = false,
        onShare: (() -> Unit)? = null,
        onRowClick: ((Entry) -> Unit)? = null,
        onSwipeEdit: ((Entry) -> Unit)? = null,
        onSwipeDelete: ((Entry) -> Unit)? = null,
        onNameClick: ((Entry) -> Unit)? = null,
        attendance: Boolean = false
    ): View {
        val p = Ui.p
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

        // عنوان الجدول + شريحة الإجمالي + مشاركة
        val titleRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(
                Ui.dp(context, 18), Ui.dp(context, 14),
                Ui.dp(context, 10), Ui.dp(context, 12)
            )
        }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        titles.addView(Ui.text(context, title, 21f, bold = true, color = p.onSurface))
        if (subtitle != null) {
            titles.addView(Ui.text(context, subtitle, 15f, color = p.onSurfaceVariant))
        }
        titleRow.addView(titles, Ui.weightWrap(1f))

        val total = entries.sumOf { it.amount }
        val totalChip = Ui.text(
            context,
            MoneyMask.moneyWithCurrency(total, hideAmounts),
            15f,
            bold = true, color = p.onSecondaryContainer, gravity = Gravity.CENTER
        ).apply {
            background = Ui.rounded(p.secondaryContainer, 14, context)
            setPadding(
                Ui.dp(context, 14), Ui.dp(context, 8),
                Ui.dp(context, 14), Ui.dp(context, 8)
            )
        }
        titleRow.addView(totalChip)
        if (onShare != null) {
            val shareButton = Button(context).apply {
                text = ""
                val icon = context.getDrawable(android.R.drawable.ic_menu_share)?.mutate()
                icon?.setTint(p.primary)
                val size = Ui.dp(context, 24)
                icon?.setBounds(0, 0, size, size)
                setCompoundDrawablesRelative(icon, null, null, null)
                setTextColor(p.primary)
                background = Ui.rippleBg(
                    context, android.graphics.Color.TRANSPARENT, 28, p.primary
                )
                isAllCaps = false
                stateListAnimator = null
                minWidth = Ui.dp(context, 52)
                minHeight = Ui.dp(context, 52)
                contentDescription = "مشاركة"
                setPadding(0, 0, 0, 0)
                setOnClickListener { onShare() }
                Vibe.pressable(this)
            }
            titleRow.addView(shareButton)
        }
        card.addView(titleRow)

        card.addView(headerRow(context, attendance))
        // نفس الشخص كذا مرة في نفس اليوم = سطر واحد بمجموعه،
        // والدوس عليه يفتح التفاصيل (كل مرة بوقتها، تعديل/حذف لكل عملية)
        PersonDayGrouping.group(entries).forEachIndexed { index, group ->
            if (index > 0) card.addView(Ui.divider(context))
            if (group.entries.size == 1) {
                val entry = group.entries.first()
                card.addView(
                    entryRow(
                        context, entry,
                        zebra = index % 2 == 1,
                        searchQuery = searchQuery,
                        isNew = entry.id in newEntryIds,
                        hideAmounts = hideAmounts,
                        onClick = onRowClick,
                        onSwipeEdit = onSwipeEdit,
                        onSwipeDelete = onSwipeDelete,
                        onNameClick = onNameClick,
                        attendance = attendance
                    )
                )
            } else {
                val details = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutDirection = Lang.direction(context)
                    visibility = View.GONE
                    setPadding(Ui.dp(context, 14), 0, 0, 0)
                }
                group.entries.forEach { entry ->
                    details.addView(
                        entryRow(
                            context, entry,
                            zebra = false,
                            searchQuery = searchQuery,
                            isNew = entry.id in newEntryIds,
                            hideAmounts = hideAmounts,
                            onClick = onRowClick,
                            onSwipeEdit = onSwipeEdit,
                            onSwipeDelete = onSwipeDelete,
                            onNameClick = onNameClick
                        )
                    )
                }
                val summaryEntry = group.entries.first().copy(
                    name = if (attendance) {
                        "${group.name} (${group.entries.size} مرات ▾)"
                    } else group.name,
                    amount = group.total, note = ""
                )
                val summaryRow = entryRow(
                    context, summaryEntry,
                    zebra = index % 2 == 1,
                    searchQuery = searchQuery,
                    hideAmounts = hideAmounts,
                    onNameClick = onNameClick,
                    attendance = attendance
                )
                // خلية الوقت تبقى «N مرات ▾» عشان يعرف إن فيه تفاصيل
                (summaryRow as? LinearLayout)?.let { row ->
                    val timeCell = row.getChildAt(row.childCount - 1)
                    if (!attendance) {
                        (timeCell as? android.widget.TextView)?.text =
                            "${group.entries.size} مرات ▾"
                    }
                    row.isClickable = true
                    row.isFocusable = true
                    row.contentDescription =
                        "${group.name} ${group.total} في ${group.entries.size} مرات — دوس للتفاصيل"
                    row.setOnClickListener {
                        val opening = details.visibility != View.VISIBLE
                        details.visibility =
                            if (opening) View.VISIBLE else View.GONE
                        if (!attendance) {
                            (timeCell as? android.widget.TextView)?.text =
                                "${group.entries.size} مرات ${if (opening) "▴" else "▾"}"
                        }
                        Vibe.tick(context)
                    }
                }
                card.addView(summaryRow)
                card.addView(details)
            }
        }
        card.addView(Ui.divider(context))
        card.addView(
            totalRow(context, totalLabel, total, entries.size, hideAmounts)
        )
        return card
    }

    /** بطاقة ملخص كل شخص (الاسم | الإجمالي | عدد المرات) — السطر قابل للدوس اختيارياً. */
    fun personSummaryCard(
        context: Context,
        rows: List<Entry>,
        title: String,
        periodDays: Int = 0,
        onPersonClick: ((PersonSummary.PersonTotal) -> Unit)? = null
    ): View {
        val p = Ui.p
        val summary = PersonSummary.summaryTotals(rows)
        val card = Ui.card(context)
        card.addView(Ui.sectionTitle(context, title))
        summary.forEachIndexed { index, person ->
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 8))
            }
            row.addView(avatarView(context, person.name))
            val nameBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = Lang.direction(context)
            }
            nameBox.addView(
                Ui.text(context, " ${index + 1}. ${person.name}", 19f, bold = true)
            )
            row.addView(nameBox, Ui.weightWrap(2.2f))
            row.addView(
                Ui.text(
                    context, Format.moneyWithCurrency(person.total), 19f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(1.5f)
            )
            row.addView(
                Ui.text(
                    context, "${person.count} مرة", 16f,
                    color = p.onSurfaceVariant, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(0.9f)
            )
            if (onPersonClick != null) {
                row.isClickable = true
                row.isFocusable = true
                row.background = Ui.rippleBg(
                    context, android.graphics.Color.TRANSPARENT, 14, p.primary
                )
                row.setOnClickListener { onPersonClick(person) }
                Vibe.pressable(row)
            }
            card.addView(row)
            if (index < summary.lastIndex) card.addView(Ui.divider(context))
        }
        return card
    }

    /** بطاقة شخص في كشف الأسبوع: الاسم والمجموع الكبير والتوزيع اليومي. */
    fun personWeekCard(
        context: Context,
        person: PersonWeek,
        weekStartTs: Long,
        rank: Int,
        onClick: (PersonWeek) -> Unit
    ): View {
        val p = Ui.p
        val card = Ui.card(context)
        val top = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        top.addView(avatarView(context, person.name))
        val names = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 12), 0, Ui.dp(context, 8), 0)
        }
        names.addView(
            Ui.text(context, "$rank. ${person.name}", 21f, bold = true)
        )
        names.addView(
            Ui.text(
                context, "خد ${person.count} مرة الأسبوع ده",
                15f, color = p.onSurfaceVariant
            )
        )
        top.addView(names, Ui.weightWrap(1f))
        val totalBox = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_HORIZONTAL
            background = Ui.rounded(p.secondaryContainer, 16, context)
            setPadding(
                Ui.dp(context, 16), Ui.dp(context, 8),
                Ui.dp(context, 16), Ui.dp(context, 8)
            )
        }
        totalBox.addView(
            Ui.text(
                context, Format.money(person.total), 26f,
                bold = true, color = p.onSecondaryContainer, gravity = Gravity.CENTER
            )
        )
        totalBox.addView(
            Ui.text(
                context, "جنيه الأسبوع", 13f,
                color = p.onSecondaryContainer, gravity = Gravity.CENTER
            )
        )
        top.addView(totalBox)
        card.addView(top)

        // التوزيع اليومي: شريحة لكل يوم بمبلغه (الصفر باهت)
        val daysRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            setPadding(0, Ui.dp(context, 12), 0, 0)
        }
        WeekReport.dayStarts(weekStartTs).forEachIndexed { index, day ->
            val amount = person.dailyTotals[index]
            val dayBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_HORIZONTAL
                background = Ui.rounded(
                    if (amount > 0) p.primaryContainer else p.surfaceContainerHigh,
                    12, context
                )
                setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 6))
            }
            dayBox.addView(
                Ui.text(
                    context, Format.weekdayName(day), 13f,
                    bold = amount > 0,
                    color = if (amount > 0) p.onPrimaryContainer else p.onSurfaceVariant,
                    gravity = Gravity.CENTER
                )
            )
            dayBox.addView(
                Ui.text(
                    context, Format.money(amount), 15f,
                    bold = amount > 0,
                    color = if (amount > 0) p.onPrimaryContainer else p.onSurfaceVariant,
                    gravity = Gravity.CENTER
                )
            )
            val params = Ui.weightWrap(1f)
            params.marginStart = Ui.dp(context, 3)
            params.marginEnd = Ui.dp(context, 3)
            daysRow.addView(dayBox, params)
        }
        card.addView(daysRow)
        card.addView(
            Ui.text(
                context, "دوس على الكارت عشان تشوف كشف ${person.name} لوحده وتشاركه ›",
                14f, color = p.primary
            ).apply { setPadding(0, Ui.dp(context, 10), 0, 0) }
        )
        card.isClickable = true
        card.isFocusable = true
        card.setOnClickListener { onClick(person) }
        Vibe.pressable(card)
        return card
    }

    /** جدول كشف شخص واحد في الأسبوع: اليوم | المصاريف | الوقت. */
    fun personWeekTableCard(context: Context, person: PersonWeek): View {
        val p = Ui.p
        val weights = floatArrayOf(1.3f, 1.6f, 1.0f)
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
        val header = rowLayout(context, p.primary)
        listOf("اليوم", "المصاريف", "الوقت").forEachIndexed { i, h ->
            header.addView(
                cell(
                    context, h, 17f, bold = true,
                    color = android.graphics.Color.WHITE, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[i])
            )
        }
        card.addView(header)
        person.entries.forEachIndexed { index, entry ->
            if (index > 0) card.addView(Ui.divider(context))
            val row = rowLayout(
                context,
                if (index % 2 == 1) p.surfaceContainer else android.graphics.Color.TRANSPARENT
            )
            row.addView(
                cell(
                    context,
                    Format.weekdayName(entry.timestamp) + "\n" +
                        Format.shortDate(entry.timestamp),
                    15f, bold = true, color = p.onSurface, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[0])
            )
            val amountText = Format.moneyWithCurrency(entry.amount) +
                if (entry.note.isBlank()) "" else "\n(${entry.note})"
            row.addView(
                cell(
                    context, amountText, 18f,
                    bold = true, color = p.primary, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[1])
            )
            row.addView(
                cell(
                    context, Format.time(entry.timestamp), 16f,
                    bold = false, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                ),
                Ui.weightWrap(weights[2])
            )
            card.addView(row)
        }
        card.addView(Ui.divider(context))
        val total = rowLayout(context, p.secondaryContainer)
        total.addView(
            cell(
                context, "مجموع الأسبوع", 18f,
                bold = true, color = p.onSecondaryContainer, gravity = Gravity.CENTER
            ),
            Ui.weightWrap(weights[0])
        )
        total.addView(
            cell(
                context, Format.moneyWithCurrency(person.total), 20f,
                bold = true, color = p.onSecondaryContainer, gravity = Gravity.CENTER
            ),
            Ui.weightWrap(weights[1])
        )
        total.addView(
            cell(context, "", 16f, bold = false, color = p.onSecondaryContainer),
            Ui.weightWrap(weights[2])
        )
        card.addView(total)
        return card
    }
}
