package com.hero.ledger

import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.view.View
import android.widget.LinearLayout

/**
 * بعد الحفظ: يفضل في مكانه بدل اللفة الكبيرة — يسجّل تاني بنفس الوضع،
 * أو يبدّل مصاريف ⇄ إنتاج على طول، أو خلاص يرجع الرئيسية.
 */
object RecordFlow {

    // شاشة البداية: بعد التسجيل يرجع لمكانه — إنتاج للإنتاج،
    // رئيسية للرئيسية، وهكذا (الودجت = الرئيسية)
    const val ORIGIN_HOME = "home"
    const val ORIGIN_PRODUCTION = "production"
    const val ORIGIN_DAY = "day"
    const val ORIGIN_WEEK = "week"
    const val ORIGIN_MONTH = "month"
    const val ORIGIN_SETTINGS = "settings"
    const val EXTRA_ORIGIN = "record_origin"
    private const val PREFS = "hero_ledger"
    private const val KEY_ORIGIN = "record_origin"

    fun markOrigin(context: android.content.Context, origin: String) {
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .edit().putString(KEY_ORIGIN, origin).apply()
    }

    fun origin(context: android.content.Context): String =
        context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
            .getString(KEY_ORIGIN, ORIGIN_HOME) ?: ORIGIN_HOME

    /** رجوع لشاشة البداية نفسها (CLEAR_TOP يرجع للنسخة المفتوحة بحالتها). */
    fun returnToOrigin(activity: Activity) {
        val target = when (origin(activity)) {
            ORIGIN_PRODUCTION -> ProductionActivity::class.java
            ORIGIN_DAY -> DayActivity::class.java
            ORIGIN_WEEK -> WeekActivity::class.java
            ORIGIN_MONTH -> MonthActivity::class.java
            ORIGIN_SETTINGS -> SettingsActivity::class.java
            else -> MainActivity::class.java
        }
        activity.startActivity(
            Intent(activity, target).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        )
        Ui.screenTransition(activity)
        activity.finish()
    }

    fun startVoice(
        activity: Activity, production: Boolean,
        dateMillis: Long = System.currentTimeMillis()
    ) {
        activity.startActivity(
            Intent(activity, VoiceActivity::class.java)
                .putExtra(VoiceActivity.EXTRA_PRODUCTION, production)
                .putExtra(VoiceActivity.EXTRA_DATE, dateMillis)
        )
        Ui.screenTransition(activity)
    }

    fun goHome(activity: Activity) {
        activity.startActivity(
            Intent(activity, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            }
        )
        Ui.screenTransition(activity)
        activity.finish()
    }

    /** لوحة «اتحفظ ✅» باختيارات التسجيل المتتابع. */
    fun showSavedActions(
        activity: Activity,
        message: String,
        productionMode: Boolean,
        dateMillis: Long = System.currentTimeMillis(),
        onDone: () -> Unit = { returnToOrigin(activity) }
    ) {
        val column = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(
                Ui.dp(context, 20), Ui.dp(context, 8),
                Ui.dp(context, 20), Ui.dp(context, 4)
            )
        }
        column.addView(
            Ui.text(activity, message, 18f, bold = true, color = Ui.p.primary)
        )
        lateinit var dialog: AlertDialog
        val again = Ui.filledButton(activity, "🎤 سجّل تاني", 21f).apply {
            minHeight = Ui.dp(context, 64)
            contentDescription = "سجّل تاني بنفس الوضع"
            setOnClickListener {
                dialog.dismiss()
                startVoice(activity, productionMode, dateMillis)
                activity.finish()
            }
        }
        column.addView(again, Ui.matchWrap(topMarginDp = 14, context = activity))
        val switch = Ui.tonalButton(
            activity,
            if (productionMode) "💰 سجّل مصاريف" else "🏭 سجّل إنتاج",
            20f
        ).apply {
            minHeight = Ui.dp(context, 60)
            contentDescription =
                if (productionMode) "سجّل مصاريف" else "سجّل إنتاج"
            setOnClickListener {
                dialog.dismiss()
                startVoice(activity, !productionMode, dateMillis)
                activity.finish()
            }
        }
        column.addView(switch, Ui.matchWrap(topMarginDp = 10, context = activity))
        val done = Ui.outlinedButton(activity, "خلاص", 19f).apply {
            minHeight = Ui.dp(context, 56)
            setOnClickListener {
                dialog.dismiss()
                onDone()
            }
        }
        column.addView(done, Ui.matchWrap(topMarginDp = 10, context = activity))

        dialog = AlertDialog.Builder(activity)
            .setTitle("اتحفظ ✅")
            .setView(column)
            .setCancelable(false)
            .create()
        dialog.show()
    }
}
