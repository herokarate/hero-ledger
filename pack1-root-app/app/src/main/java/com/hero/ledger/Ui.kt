package com.hero.ledger

import android.app.Activity
import android.content.Context
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.content.Intent

/**
 * هوية Hero دفتر الثابتة (اختارها أحمد 2026-12-19 بدل ألوان الخلفية):
 * زمردي عميق #0B4F3A، ذهبي #F2C66D للإجماليات والتمييز، خلفية رملية
 * دافئة #F7F3EA وبطاقات بيضاء بحدود دافئة. نظام M3 مرسوم يدوياً،
 * ووضع ليلي أخضر فحمي بنفس الهوية يتبع النظام. ألوان الخلفية الديناميكية
 * اختيارية من الإعدادات (مقفولة افتراضياً).
 */
object Ui {

    data class Palette(
        val primary: Int, val onPrimary: Int,
        val primaryContainer: Int, val onPrimaryContainer: Int,
        val secondaryContainer: Int, val onSecondaryContainer: Int,
        val tertiaryContainer: Int, val onTertiaryContainer: Int,
        val surface: Int, val onSurface: Int, val onSurfaceVariant: Int,
        val surfaceContainerLow: Int, val surfaceContainer: Int,
        val surfaceContainerHigh: Int, val surfaceContainerHighest: Int,
        val outline: Int, val outlineVariant: Int,
        val error: Int, val onError: Int,
        val errorContainer: Int, val onErrorContainer: Int,
        val inverseSurface: Int, val inverseOnSurface: Int, val inversePrimary: Int,
        val dark: Boolean,
        // هوية العلامة: ذهبي للإجماليات، ونهاية تدرّج البطاقة الرئيسية
        val gold: Int = Color.parseColor("#F2C66D"),
        val goldTint: Int = Color.parseColor("#FBF0D3"),
        val emeraldEnd: Int = Color.parseColor("#0E6B4F"),
        val cardBorder: Int = Color.parseColor("#EDE4D0")
    )

    private var palette: Palette = brandPalette(dark = false)
    val p: Palette get() = palette

    // أسماء قديمة ما زالت مستخدمة في شاشات كثيرة — تُقرأ من اللوحة الحالية
    val BG: Int get() = palette.surface
    val SURFACE: Int get() = palette.surfaceContainerLow
    val ACCENT: Int get() = palette.primary
    val ACCENT_DARK: Int get() = palette.onPrimaryContainer
    val ACCENT_LIGHT: Int get() = palette.primaryContainer
    val TEXT: Int get() = palette.onSurface
    val MUTED: Int get() = palette.onSurfaceVariant
    val DANGER: Int get() = palette.error
    val BORDER: Int get() = palette.outlineVariant
    val TOTAL_BG: Int get() = palette.tertiaryContainer

    /** تُستدعى أول كل Activity قبل بناء الواجهة. */
    fun init(context: Context) {
        val dark = (context.resources.configuration.uiMode and
            Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
        val useDynamic = context.getSharedPreferences("hero_ledger", Context.MODE_PRIVATE)
            .getBoolean("dynamic_colors", false)
        palette = if (useDynamic && Build.VERSION.SDK_INT >= 31) {
            dynamicPalette(context, dark) ?: brandPalette(dark)
        } else {
            brandPalette(dark)
        }
        if (context is Activity) {
            context.window.decorView.layoutDirection = Lang.direction(context)
            applyWindow(context)
            // قفل التطبيق مفعّل؟ اخفِ المحتوى من لقطة الشاشات الأخيرة
            try {
                if (AppLockSettings.enabled(context) ||
                    PrivacySettings.blockScreenshots(context)
                ) {
                    context.window.addFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE
                    )
                }
            } catch (_: Exception) {
            }
        }
    }

    private fun applyWindow(activity: Activity) {
        activity.window.statusBarColor = palette.surface
        activity.window.navigationBarColor = palette.surface
        var flags = activity.window.decorView.systemUiVisibility
        flags = if (palette.dark) {
            flags and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv() and
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR.inv()
        } else {
            flags or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or
                View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        }
        @Suppress("DEPRECATION")
        activity.window.decorView.systemUiVisibility = flags
    }

    private fun blend(base: Int, overlay: Int, fraction: Float): Int {
        val r = (Color.red(base) + (Color.red(overlay) - Color.red(base)) * fraction).toInt()
        val g = (Color.green(base) + (Color.green(overlay) - Color.green(base)) * fraction).toInt()
        val b = (Color.blue(base) + (Color.blue(overlay) - Color.blue(base)) * fraction).toInt()
        return Color.rgb(r, g, b)
    }

    private fun dynamicPalette(context: Context, dark: Boolean): Palette? {
        return try {
            fun c(id: Int) = context.getColor(id)
            if (!dark) {
                val surface = c(android.R.color.system_neutral1_50)
                val primary = c(android.R.color.system_accent1_600)
                Palette(
                    primary = primary, onPrimary = Color.WHITE,
                    primaryContainer = c(android.R.color.system_accent1_100),
                    onPrimaryContainer = c(android.R.color.system_accent1_900),
                    secondaryContainer = c(android.R.color.system_accent2_100),
                    onSecondaryContainer = c(android.R.color.system_accent2_900),
                    tertiaryContainer = c(android.R.color.system_accent3_100),
                    onTertiaryContainer = c(android.R.color.system_accent3_900),
                    surface = surface,
                    onSurface = c(android.R.color.system_neutral1_900),
                    onSurfaceVariant = c(android.R.color.system_neutral2_700),
                    surfaceContainerLow = blend(surface, primary, 0.03f),
                    surfaceContainer = blend(surface, primary, 0.05f),
                    surfaceContainerHigh = blend(surface, primary, 0.08f),
                    surfaceContainerHighest = blend(surface, primary, 0.11f),
                    outline = c(android.R.color.system_neutral2_500),
                    outlineVariant = c(android.R.color.system_neutral2_200),
                    error = Color.parseColor("#BA1A1A"), onError = Color.WHITE,
                    errorContainer = Color.parseColor("#FFDAD6"),
                    onErrorContainer = Color.parseColor("#410002"),
                    inverseSurface = c(android.R.color.system_neutral1_800),
                    inverseOnSurface = c(android.R.color.system_neutral1_50),
                    inversePrimary = c(android.R.color.system_accent1_200),
                    dark = false
                )
            } else {
                val surface = c(android.R.color.system_neutral1_900)
                val primary = c(android.R.color.system_accent1_200)
                Palette(
                    primary = primary,
                    onPrimary = c(android.R.color.system_accent1_800),
                    primaryContainer = c(android.R.color.system_accent1_700),
                    onPrimaryContainer = c(android.R.color.system_accent1_100),
                    secondaryContainer = c(android.R.color.system_accent2_700),
                    onSecondaryContainer = c(android.R.color.system_accent2_100),
                    tertiaryContainer = c(android.R.color.system_accent3_700),
                    onTertiaryContainer = c(android.R.color.system_accent3_100),
                    surface = surface,
                    onSurface = c(android.R.color.system_neutral1_100),
                    onSurfaceVariant = c(android.R.color.system_neutral2_200),
                    surfaceContainerLow = blend(surface, primary, 0.04f),
                    surfaceContainer = blend(surface, primary, 0.06f),
                    surfaceContainerHigh = blend(surface, primary, 0.09f),
                    surfaceContainerHighest = blend(surface, primary, 0.12f),
                    outline = c(android.R.color.system_neutral2_400),
                    outlineVariant = c(android.R.color.system_neutral2_700),
                    error = Color.parseColor("#FFB4AB"),
                    onError = Color.parseColor("#690005"),
                    errorContainer = Color.parseColor("#93000A"),
                    onErrorContainer = Color.parseColor("#FFDAD6"),
                    inverseSurface = c(android.R.color.system_neutral1_100),
                    inverseOnSurface = c(android.R.color.system_neutral1_800),
                    inversePrimary = c(android.R.color.system_accent1_600),
                    dark = true
                )
            }
        } catch (_: Exception) {
            null
        }
    }

    /** لوحة الهوية الثابتة: زمردي/ذهبي/رملي نهاراً، أخضر فحمي ليلاً. */
    fun brandPalette(dark: Boolean): Palette {
        fun hex(s: String) = Color.parseColor(s)
        return if (!dark) {
            Palette(
                primary = hex("#0B4F3A"), onPrimary = Color.WHITE,
                primaryContainer = hex("#DCEDE4"), onPrimaryContainer = hex("#0B4F3A"),
                secondaryContainer = hex("#DCEDE4"), onSecondaryContainer = hex("#0B4F3A"),
                tertiaryContainer = hex("#FBF0D3"), onTertiaryContainer = hex("#6B4E12"),
                surface = hex("#F7F3EA"), onSurface = hex("#12332B"),
                onSurfaceVariant = hex("#6B7A72"),
                surfaceContainerLow = Color.WHITE,
                surfaceContainer = hex("#FFFDF8"),
                surfaceContainerHigh = hex("#F3EDE0"),
                surfaceContainerHighest = hex("#EDE4D0"),
                outline = hex("#B9A888"), outlineVariant = hex("#EDE4D0"),
                error = hex("#BA1A1A"), onError = Color.WHITE,
                errorContainer = hex("#FFDAD6"), onErrorContainer = hex("#410002"),
                inverseSurface = hex("#12332B"), inverseOnSurface = hex("#F7F3EA"),
                inversePrimary = hex("#F2C66D"), dark = false,
                gold = hex("#F2C66D"), goldTint = hex("#FBF0D3"),
                emeraldEnd = hex("#0E6B4F"), cardBorder = hex("#EDE4D0")
            )
        } else {
            Palette(
                primary = hex("#35B586"), onPrimary = hex("#06231A"),
                primaryContainer = hex("#0E6B4F"), onPrimaryContainer = hex("#DCEDE4"),
                secondaryContainer = hex("#1E3A2F"), onSecondaryContainer = hex("#DCEDE4"),
                tertiaryContainer = hex("#4A3A16"), onTertiaryContainer = hex("#FBF0D3"),
                surface = hex("#0E1B16"), onSurface = hex("#EAF2EC"),
                onSurfaceVariant = hex("#A9BDB2"),
                surfaceContainerLow = hex("#16261F"),
                surfaceContainer = hex("#1B2E26"),
                surfaceContainerHigh = hex("#22382E"),
                surfaceContainerHighest = hex("#2A4438"),
                outline = hex("#5F7A6C"), outlineVariant = hex("#2E463A"),
                error = hex("#FFB4AB"), onError = hex("#690005"),
                errorContainer = hex("#93000A"), onErrorContainer = hex("#FFDAD6"),
                inverseSurface = hex("#EAF2EC"), inverseOnSurface = hex("#12332B"),
                inversePrimary = hex("#0B4F3A"), dark = true,
                gold = hex("#F2C66D"), goldTint = hex("#4A3A16"),
                emeraldEnd = hex("#0E6B4F"), cardBorder = hex("#2E463A")
            )
        }
    }

    private fun fallbackPalette(dark: Boolean): Palette = brandPalette(dark)


    /** تدرّج زمردي للبطاقة الرئيسية (إجمالي النهاردة). */
    fun heroGradient(context: Context, radiusDp: Int = 28): GradientDrawable =
        GradientDrawable(
            GradientDrawable.Orientation.TL_BR,
            intArrayOf(palette.primary, palette.emeraldEnd)
        ).apply { cornerRadius = dp(context, radiusDp).toFloat() }

    /** بطاقة إجمالي موحّدة لصفحات النهاردة/الأسبوع/الشهر (نفس نظام الرئيسية). */
    class TotalCard(val view: LinearLayout, val totalText: TextView, val metaText: TextView)

    fun periodTotalCard(context: Context, label: String): TotalCard {
        val card = card(context, palette.primary).apply {
            background = heroGradient(context, 28)
            elevation = dp(context, 4).toFloat()
            setPadding(dp(context, 18), dp(context, 12), dp(context, 18), dp(context, 12))
        }
        card.addView(text(context, label, 16f, bold = true, color = palette.gold))
        val total = text(context, "0 جنيه", 34f, bold = true, color = Color.WHITE)
        card.addView(total)
        val meta = text(context, "", 16f, color = Color.parseColor("#DCEDE4"))
        card.addView(meta)
        return TotalCard(card, total, meta)
    }

    /**
     * زرار مشاركة موحّد: أيقونة مشاركة أندرويد القياسية (ثلاث نقط متصلة)
     * جنب كلمة «مشاركة» — شكل مألوف في كل الصفحات.
     */
    fun shareButton(context: Context, onClick: () -> Unit): Button =
        filledButton(context, "مشاركة", 18f).apply {
            minHeight = dp(context, 56)
            contentDescription = "مشاركة"
            val icon = context.getDrawable(android.R.drawable.ic_menu_share)?.mutate()
            icon?.setTint(palette.onPrimary)
            val size = dp(context, 24)
            icon?.setBounds(0, 0, size, size)
            setCompoundDrawablesRelative(icon, null, null, null)
            compoundDrawablePadding = dp(context, 8)
            setOnClickListener { onClick() }
        }

    /**
     * ورقة مشاركة سفلية بهوية زمردي/ذهبي (فاتح وغامق): عنوان
     * «مشاركة الكشف» وثلاث كروت كبيرة بأيقونات مرسومة معروفة —
     * واتساب أخضر، Word أزرق بحرف W، PDF أحمر — بدل قائمة
     * النظام السودا. الصيغ والمشاركة نفسها ما اتغيرتش.
     */
    fun shareFormatDialog(
        context: Context, title: String,
        onText: () -> Unit, onWord: () -> Unit, onPdf: (() -> Unit)? = null
    ) {
        val dialog = android.app.Dialog(context)
        val sheet = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            background = GradientDrawable().apply {
                setColor(palette.surface)
                cornerRadii = floatArrayOf(
                    dp(context, 28).toFloat(), dp(context, 28).toFloat(),
                    dp(context, 28).toFloat(), dp(context, 28).toFloat(),
                    0f, 0f, 0f, 0f
                )
                setStroke(dp(context, 1), palette.cardBorder)
            }
            setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 20))
        }
        // مقبض السحب
        sheet.addView(View(context).apply {
            background = rounded(palette.outlineVariant, 3, context)
            layoutParams = LinearLayout.LayoutParams(dp(context, 44), dp(context, 5))
                .apply { gravity = Gravity.CENTER_HORIZONTAL }
        })
        sheet.addView(
            text(context, "مشاركة الكشف", 22f, bold = true, color = palette.primary),
            matchWrap(topMarginDp = 14, context = context)
        )
        sheet.addView(
            text(context, title, 15f, color = palette.onSurfaceVariant),
            matchWrap(topMarginDp = 2, context = context)
        )

        fun optionCard(
            glyph: String, glyphSize: Float, tileColor: Int, circle: Boolean,
            label: String, subtitle: String, action: () -> Unit
        ): View {
            val row = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
                gravity = Gravity.CENTER_VERTICAL
                background = rippleBg(
                    context, palette.surfaceContainerLow, 20, palette.primary,
                    palette.cardBorder
                )
                setPadding(dp(context, 16), dp(context, 14), dp(context, 16), dp(context, 14))
                minimumHeight = dp(context, 76)
                isClickable = true
                isFocusable = true
                contentDescription = "$label — $subtitle"
                setOnClickListener {
                    Vibe.tick(context)
                    dialog.dismiss()
                    action()
                }
                Vibe.pressable(this)
            }
            val tile = TextView(context).apply {
                text = glyph
                textSize = glyphSize
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                setTextColor(Color.WHITE)
                background = GradientDrawable().apply {
                    shape = if (circle) GradientDrawable.OVAL
                    else GradientDrawable.RECTANGLE
                    setColor(tileColor)
                    if (!circle) cornerRadius = dp(context, 10).toFloat()
                }
                layoutParams = LinearLayout.LayoutParams(
                    dp(context, 54), dp(context, 54)
                )
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }
            row.addView(tile)
            val texts = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutDirection = Lang.direction(context)
                setPadding(dp(context, 14), 0, 0, 0)
            }
            texts.addView(text(context, label, 19f, bold = true))
            texts.addView(
                text(context, subtitle, 14f, color = palette.onSurfaceVariant)
            )
            row.addView(texts, weightWrap(1f))
            row.addView(
                text(context, "‹", 26f, bold = true, color = palette.gold)
            )
            return row
        }

        sheet.addView(
            optionCard(
                "✆", 28f, Color.parseColor("#25D366"), circle = true,
                "WhatsApp", "نص جاهز للواتساب", onText
            ),
            matchWrap(topMarginDp = 16, context = context)
        )
        sheet.addView(
            optionCard(
                "W", 28f, Color.parseColor("#2B579A"), circle = false,
                "Word", "ملف Word .docx", onWord
            ),
            matchWrap(topMarginDp = 10, context = context)
        )
        if (onPdf != null) {
            sheet.addView(
                optionCard(
                    "PDF", 17f, Color.parseColor("#D32F2F"), circle = false,
                    "PDF", "ملف PDF", onPdf
                ),
                matchWrap(topMarginDp = 10, context = context)
            )
        }
        val cancel = textButton(context, "إلغاء", 18f).apply {
            minHeight = dp(context, 54)
            contentDescription = "إلغاء المشاركة"
            setOnClickListener {
                Vibe.tick(context)
                dialog.dismiss()
            }
        }
        sheet.addView(cancel, matchWrap(topMarginDp = 12, context = context))

        dialog.setContentView(sheet)
        dialog.window?.apply {
            setBackgroundDrawable(
                android.graphics.drawable.ColorDrawable(Color.TRANSPARENT)
            )
            setLayout(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
            setGravity(Gravity.BOTTOM)
            setDimAmount(0.45f)
        }
        dialog.setCanceledOnTouchOutside(true)
        dialog.show()
        Vibe.tick(context)
        // دخول منزلق من تحت
        sheet.translationY = dp(context, 60).toFloat()
        sheet.alpha = 0f
        sheet.animate().translationY(0f).alpha(1f).setDuration(220).start()
    }

    /** بلاطة شعار H: مربع زمردي مدوّر بحرف ذهبي. */
    fun logoTile(context: Context, sizeDp: Int = 56): TextView =
        TextView(context).apply {
            text = "H"
            textSize = sizeDp * 0.52f
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            setTextColor(palette.gold)
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(palette.primary, palette.emeraldEnd)
            ).apply { cornerRadius = dp(context, 18).toFloat() }
            layoutParams = LinearLayout.LayoutParams(dp(context, sizeDp), dp(context, sizeDp))
            contentDescription = "شعار Hero دفتر"
        }

    enum class NavTab(val label: String, val icon: String) {
        HOME("الرئيسية", "⌂"),
        TODAY("النهاردة", "📒"),
        WEEK("الأسبوع", "🧾"),
        MONTH("الشهر", "📅"),
        PRODUCTION("الإنتاج", "🏭")
    }

    /** إجراء الترس الموحّد لشريط العنوان في الشاشات الرئيسية. */
    fun settingsAction(context: Context): Triple<String, String, () -> Unit> =
        Triple("⚙️ " + Lang.t(context, "الإعدادات"), Lang.t(context, "الإعدادات")) {
            val activity = context as? Activity ?: return@Triple
            activity.startActivity(Intent(activity, SettingsActivity::class.java))
            screenTransition(activity)
        }

    /**
     * شريط تنقل سفلي M3 بهوية زمردي/ذهبي: المختار داخل كبسولة زمردية.
     * التنقل للشاشات الموجودة من غير كسر زر الرجوع.
     */
    fun bottomNav(context: Context, selected: NavTab?): View {
        val bar = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            background = rounded(palette.surfaceContainerLow, 24, context, palette.cardBorder)
            elevation = dp(context, 3).toFloat()
            setPadding(dp(context, 6), dp(context, 6), dp(context, 6), dp(context, 6))
        }
        for (tab in NavTab.values()) {
            val isSelected = tab == selected
            val item = Button(context).apply {
                text = "${tab.icon}\n${Lang.t(context, tab.label)}"
                textSize = 13.5f
                isAllCaps = false
                gravity = Gravity.CENTER
                maxLines = 2
                setPadding(0, dp(context, 4), 0, dp(context, 4))
                stateListAnimator = null
                minHeight = dp(context, 56)
                setTextColor(if (isSelected) Color.WHITE else palette.onSurfaceVariant)
                if (isSelected) typeface = Typeface.DEFAULT_BOLD
                background = rippleBg(
                    context,
                    if (isSelected) palette.primary else Color.TRANSPARENT,
                    20,
                    if (isSelected) palette.gold else palette.primary,
                    if (isSelected) palette.gold else null
                )
                contentDescription = if (isSelected) "${tab.label}، مختار" else tab.label
                this.isSelected = isSelected
                setOnClickListener {
                    if (isSelected) return@setOnClickListener
                    val activity = context as? Activity ?: return@setOnClickListener
                    val intent = when (tab) {
                        NavTab.HOME -> Intent(activity, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                                Intent.FLAG_ACTIVITY_SINGLE_TOP
                        }
                        NavTab.TODAY -> Intent(activity, DayActivity::class.java)
                            .putExtra(DayActivity.EXTRA_DAY, System.currentTimeMillis())
                        NavTab.WEEK -> Intent(activity, WeekActivity::class.java)
                        NavTab.MONTH -> Intent(activity, MonthActivity::class.java)
                        NavTab.PRODUCTION -> Intent(activity, ProductionActivity::class.java)
                    }
                    activity.startActivity(intent)
                    screenTransition(activity)
                }
                Vibe.pressable(this)
            }
            bar.addView(item, weightWrap(1f).apply {
                if (tab != NavTab.PRODUCTION) marginEnd = dp(context, 4)
            })
        }
        return bar
    }

    // ---------- أدوات أساسية ----------

    fun dp(context: Context, value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    fun rounded(color: Int, radiusDp: Int, context: Context, strokeColor: Int? = null): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(context, radiusDp).toFloat()
            if (strokeColor != null) setStroke(dp(context, 1), strokeColor)
        }

    /** خلفية M3 مع ripple داخل نفس الزوايا. */
    fun rippleBg(
        context: Context, color: Int, radiusDp: Int,
        rippleColor: Int, strokeColor: Int? = null
    ): RippleDrawable {
        val content = rounded(color, radiusDp, context, strokeColor)
        val mask = rounded(Color.WHITE, radiusDp, context)
        return RippleDrawable(
            android.content.res.ColorStateList.valueOf(
                Color.argb(70, Color.red(rippleColor), Color.green(rippleColor), Color.blue(rippleColor))
            ),
            content, mask
        )
    }

    fun text(
        context: Context,
        value: String,
        sizeSp: Float = 18f,
        bold: Boolean = false,
        color: Int = palette.onSurface,
        gravity: Int = Gravity.START
    ): TextView = TextView(context).apply {
        text = Lang.t(context, value)
        textSize = sizeSp
        setTextColor(color)
        this.gravity = gravity
        if (bold) typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        layoutDirection = Lang.direction(context)
        includeFontPadding = true
    }

    /** عنوان شاشة M3 (headline). */
    fun headline(context: Context, value: String): TextView =
        text(context, value, 30f, bold = true, color = palette.onSurface)

    fun supporting(context: Context, value: String): TextView =
        text(context, value, 16f, color = palette.onSurfaceVariant)

    fun sectionTitle(context: Context, value: String): TextView =
        text(context, value, 18f, bold = true, color = palette.primary)

    // ---------- أزرار M3 ----------

    private fun baseButton(
        context: Context, label: String, sizeSp: Float,
        bg: Int, fg: Int, stroke: Int? = null
    ): Button = Button(context).apply {
        text = Lang.t(context, label)
        textSize = sizeSp
        setTextColor(fg)
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        background = rippleBg(context, bg, 28, fg, stroke)
        isAllCaps = false
        stateListAnimator = null
        elevation = 0f
        minHeight = dp(context, 60)
        setPadding(dp(context, 20), dp(context, 12), dp(context, 20), dp(context, 12))
        layoutDirection = Lang.direction(context)
        Vibe.pressable(this)
    }

    /** زر M3 ممتلئ (filled). */
    fun filledButton(context: Context, label: String, sizeSp: Float = 20f): Button =
        baseButton(context, label, sizeSp, palette.primary, palette.onPrimary)

    /** زر M3 لوني (filled tonal). */
    fun tonalButton(context: Context, label: String, sizeSp: Float = 19f): Button =
        baseButton(context, label, sizeSp, palette.secondaryContainer, palette.onSecondaryContainer)

    /** زر M3 بإطار (outlined). */
    fun outlinedButton(context: Context, label: String, sizeSp: Float = 19f): Button =
        baseButton(context, label, sizeSp, Color.TRANSPARENT, palette.primary, palette.outline)

    /** زر نصي M3. */
    fun textButton(context: Context, label: String, sizeSp: Float = 17f): Button =
        baseButton(context, label, sizeSp, Color.TRANSPARENT, palette.primary).apply {
            minHeight = dp(context, 52)
        }

    fun primaryButton(context: Context, label: String, sizeSp: Float = 20f): Button =
        filledButton(context, label, sizeSp)

    fun secondaryButton(context: Context, label: String, sizeSp: Float = 18f): Button =
        tonalButton(context, label, sizeSp)

    fun dangerButton(context: Context, label: String): Button =
        baseButton(context, label, 18f, palette.error, palette.onError)

    /** شريحة M3 (filter chip) بحالة اختيار. */
    /**
     * شريحة اختيار بحالة واضحة جداً (0.1.11): المختار زمردي ممتلئ
     * بنص أبيض عريض وإطار ذهبي، وغير المختار باهت بإطار خفيف —
     * المستخدم دايماً عارف هو واقف فين.
     */
    fun chip(context: Context, label: String, selected: Boolean): Button {
        val bg = if (selected) palette.primary else palette.surfaceContainerLow
        val fg = if (selected) Color.WHITE else palette.onSurfaceVariant
        val stroke = if (selected) palette.gold else palette.outlineVariant
        return baseButton(context, label, 17f, bg, fg, stroke).apply {
            minHeight = dp(context, 48)
            setPadding(dp(context, 18), dp(context, 8), dp(context, 18), dp(context, 8))
            background = rippleBg(context, bg, 12, palette.gold, stroke)
            if (selected) typeface = Typeface.DEFAULT_BOLD
            this.isSelected = selected
            contentDescription = if (selected) "${Lang.t(context, label)}, ${Lang.t(context, "مختار")}" else Lang.t(context, label)
        }
    }

    /**
     * قسم جدول مطوي: سطر عنوان واضح قابل للدوس
     * («📋 جدول الأسبوع (10 عملية) ▾ افتح») والجدول تحته مطوي
     * افتراضياً عشان ما ياخدش مساحة تمرير كبيرة مع كبر الأسابيع
     * والشهور. الملخصات فوقه تفضل مفروضة زي ما هي. الحالة
     * بتتحفظ لكل نوع صفحة، والدوسة ليها حركة واهتزاز، وقارئ
     * الشاشة بيسمع الحالة (مطوي/مفتوح).
     */
    fun foldedTableSection(
        context: Context,
        pageKey: String,
        title: String,
        count: Int,
        table: View
    ): View {
        val prefs = context.getSharedPreferences("hero_ledger", Context.MODE_PRIVATE)
        val prefKey = "table_expanded_$pageKey"
        var expanded = prefs.getBoolean(prefKey, false)

        val holder = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = if (expanded) View.VISIBLE else View.GONE
        }
        holder.addView(table, matchWrap(topMarginDp = 10, context = context))

        val header = outlinedButton(
            context, FoldedTable.headerText(title, count, expanded), 17f
        ).apply {
            minHeight = dp(context, 56)
            gravity = Gravity.CENTER
            contentDescription = FoldedTable.description(title, count, expanded)
            if (Build.VERSION.SDK_INT >= 30) {
                stateDescription = if (expanded) "مفتوح" else "مطوي"
            }
        }
        header.setOnClickListener {
            expanded = !expanded
            prefs.edit().putBoolean(prefKey, expanded).apply()
            holder.visibility = if (expanded) View.VISIBLE else View.GONE
            header.text = FoldedTable.headerText(title, count, expanded)
            header.contentDescription =
                FoldedTable.description(title, count, expanded)
            if (Build.VERSION.SDK_INT >= 30) {
                header.stateDescription = if (expanded) "مفتوح" else "مطوي"
            }
            if (expanded) Vibe.fadeSlideIn(table)
            Vibe.tick(context)
        }

        return LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            addView(header, matchWrap(context = context))
            addView(holder, matchWrap(context = context))
        }
    }

    /** حقل إدخال M3 ممتلئ: سطح لوني وزوايا علوية وخط تركيز. */
    fun input(context: Context, hint: String, sizeSp: Float = 20f): EditText =
        EditText(context).apply {
            this.hint = Lang.t(context, hint)
            textSize = sizeSp
            setTextColor(palette.onSurface)
            setHintTextColor(palette.onSurfaceVariant)
            background = rounded(palette.surfaceContainerHighest, 16, context, palette.outlineVariant)
            setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16))
            minHeight = dp(context, 64)
            layoutDirection = Lang.direction(context)
            textDirection = Lang.textDirection(context)
            setOnFocusChangeListener { v, hasFocus ->
                v.background = rounded(
                    palette.surfaceContainerHighest, 16, context,
                    if (hasFocus) palette.primary else palette.outlineVariant
                )
            }
        }

    /** بطاقة M3 بسطح لوني وزوايا كبيرة وظل خفيف. */
    fun card(context: Context, container: Int = palette.surfaceContainerLow): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(container, 24, context, palette.cardBorder)
            elevation = dp(context, 1).toFloat()
            setPadding(dp(context, 18), dp(context, 16), dp(context, 18), dp(context, 16))
            layoutDirection = Lang.direction(context)
        }

    fun spacer(context: Context, heightDp: Int): View = View(context).apply {
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(context, heightDp)
        )
    }

    fun matchWrap(topMarginDp: Int = 0, context: Context): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            LinearLayout.LayoutParams.WRAP_CONTENT
        ).apply { if (topMarginDp > 0) topMargin = dp(context, topMarginDp) }

    fun weightWrap(weight: Float = 1f): LinearLayout.LayoutParams =
        LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, weight)

    /**
     * شريط علوي M3: عنوان كبير + إجراءات أيقونية دائرية على الطرف.
     * actions: أزواج (رمز، وصف) مع مستمعات تُربط من الشاشة عبر الوسم.
     */
    fun topAppBar(
        context: Context,
        title: String,
        subtitle: String? = null,
        actions: List<Triple<String, String, () -> Unit>> = emptyList()
    ): View {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        val titles = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        titles.addView(headline(context, title))
        if (subtitle != null) titles.addView(supporting(context, subtitle))
        row.addView(titles, weightWrap(1f))
        for ((icon, description, onClick) in actions) {
            val button = Button(context).apply {
                text = icon
                textSize = if (icon.length > 2) 15f else 21f
                setTextColor(palette.onSurfaceVariant)
                background = rippleBg(context, Color.TRANSPARENT, 28, palette.primary)
                isAllCaps = false
                stateListAnimator = null
                minWidth = dp(context, 56)
                minHeight = dp(context, 56)
                contentDescription = description
                setPadding(0, 0, 0, 0)
                setOnClickListener { onClick() }
                Vibe.pressable(this)
            }
            row.addView(button)
        }
        return row
    }

    /**
     * Snackbar على طراز M3: شريط سطح معكوس ينزلق من تحت، مع زر إجراء اختياري.
     * يُضاف إلى جذر FrameLayout ويختفي لوحده.
     */
    fun snackbar(
        root: FrameLayout,
        message: String,
        actionLabel: String? = null,
        onAction: (() -> Unit)? = null,
        durationMs: Long = 6000
    ) {
        val context = root.context
        // إزالة أي Snackbar سابق
        for (i in root.childCount - 1 downTo 0) {
            val child = root.getChildAt(i)
            if (child.tag == SNACKBAR_TAG) root.removeViewAt(i)
        }
        val bar = LinearLayout(context).apply {
            tag = SNACKBAR_TAG
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(palette.inverseSurface, 16, context)
            elevation = dp(context, 6).toFloat()
            setPadding(dp(context, 18), dp(context, 10), dp(context, 10), dp(context, 10))
        }
        bar.addView(
            text(context, message, 17f, color = palette.inverseOnSurface),
            weightWrap(1f)
        )
        if (actionLabel != null && onAction != null) {
            val action = Button(context).apply {
                text = actionLabel
                textSize = 17f
                setTextColor(palette.inversePrimary)
                background = rippleBg(context, Color.TRANSPARENT, 20, palette.inversePrimary)
                isAllCaps = false
                stateListAnimator = null
                minHeight = dp(context, 52)
                setPadding(dp(context, 16), dp(context, 8), dp(context, 16), dp(context, 8))
                setOnClickListener {
                    onAction()
                    dismissSnackbar(root, bar)
                }
                Vibe.pressable(this)
            }
            bar.addView(action)
        }
        val params = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM
            leftMargin = dp(context, 16)
            rightMargin = dp(context, 16)
            bottomMargin = dp(context, 104)
        }
        root.addView(bar, params)
        bar.translationY = dp(context, 90).toFloat()
        bar.alpha = 0f
        bar.animate().translationY(0f).alpha(1f).setDuration(300)
            .setInterpolator(android.view.animation.DecelerateInterpolator()).start()
        bar.postDelayed({ dismissSnackbar(root, bar) }, durationMs)
    }

    private fun dismissSnackbar(root: FrameLayout, bar: View) {
        if (bar.parent == null) return
        bar.animate().translationY(dp(root.context, 90).toFloat()).alpha(0f)
            .setDuration(240)
            .withEndAction { root.removeView(bar) }
            .start()
    }

    const val SNACKBAR_TAG = "hero_snackbar"

    /** انتقال ناعم بين الشاشات (fade + slide خفيف). */
    fun screenTransition(activity: Activity) {
        @Suppress("DEPRECATION")
        activity.overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    fun wrapRoot(context: Context, content: View): FrameLayout =
        FrameLayout(context).apply {
            setBackgroundColor(palette.surface)
            layoutDirection = Lang.direction(context)
            addView(
                content,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT
                )
            )
        }

    fun column(context: Context, paddingDp: Int = 16): LinearLayout =
        LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(
                dp(context, paddingDp), dp(context, 14),
                dp(context, paddingDp), dp(context, 16)
            )
        }

    /** فاصل M3 رفيع. */
    fun divider(context: Context): View = View(context).apply {
        setBackgroundColor(palette.outlineVariant)
        layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, dp(context, 1)
        )
    }


    const val SCROLL_TAG = "hero_scroll"

    /**
     * هيكل الشاشات الرئيسية (إصلاح 0.1.4): المحتوى بيتمرّر في مساحة
     * بوزن، وشريط التنقل مثبّت تحت الشاشة دايماً بره التمرير — كان
     * قبل كده جوه العمود فبيتزنق بره الشاشة في الرئيسية. بيحترم
     * حواف النظام (شريط الحالة فوق وشريط التنقل/الإيماءات تحت).
     * [bottomBar] اختياري: شريط ثابت فوق التنقل (إجمالي الرئيسية).
     */
    fun scaffold(
        context: Context,
        column: LinearLayout,
        selected: NavTab?,
        bottomBar: View? = null
    ): FrameLayout {
        val outer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(palette.surface)
        }
        val scroll = android.widget.ScrollView(context).apply {
            tag = SCROLL_TAG
            setBackgroundColor(palette.surface)
            isFillViewport = true
            layoutDirection = Lang.direction(context)
            addView(
                column,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
        outer.addView(
            scroll,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            )
        )
        if (bottomBar != null) {
            outer.addView(
                bottomBar,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        val navWrap = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(palette.surface)
            setPadding(dp(context, 12), dp(context, 6), dp(context, 12), dp(context, 10))
            addView(
                bottomNav(context, selected),
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                )
            )
        }
        outer.addView(
            navWrap,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        )
        val root = wrapRoot(context, outer)
        // حواف النظام: العنوان ما يدخلش تحت شريط الحالة، والتنقل ما
        // يدخلش تحت شريط إيماءات الموبايل
        root.setOnApplyWindowInsetsListener { _, insets ->
            @Suppress("DEPRECATION")
            outer.setPadding(
                insets.systemWindowInsetLeft, insets.systemWindowInsetTop,
                insets.systemWindowInsetRight, 0
            )
            @Suppress("DEPRECATION")
            navWrap.setPadding(
                dp(context, 12), dp(context, 6), dp(context, 12),
                dp(context, 10) + insets.systemWindowInsetBottom
            )
            insets
        }
        root.post { root.requestApplyInsets() }
        return root
    }

    fun scrollColumn(context: Context, column: LinearLayout): View =
        android.widget.ScrollView(context).apply {
            setBackgroundColor(palette.surface)
            isFillViewport = true
            layoutDirection = Lang.direction(context)
            addView(
                column,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            )
        }
}

/** نصوص سطر الجدول المطوي — منطق صافي قابل للاختبار. */
object FoldedTable {
    fun headerText(title: String, count: Int, expanded: Boolean): String =
        if (expanded) "📋 $title ($count عملية)  ▴ اقفل"
        else "📋 $title ($count عملية)  ▾ افتح"

    fun description(title: String, count: Int, expanded: Boolean): String =
        if (expanded) "$title، $count عملية، مفتوح، دوس للقفل"
        else "$title، $count عملية، مطوي، دوس للفتح"
}
