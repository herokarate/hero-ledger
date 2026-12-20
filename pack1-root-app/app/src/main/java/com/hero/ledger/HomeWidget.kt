package com.hero.ledger

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** ويدجت الشاشة الرئيسية: إجمالي + إنتاج النهاردة وتسجيل مباشر. */
class HomeWidgetProvider : AppWidgetProvider() {
    override fun onUpdate(
        context: Context, manager: AppWidgetManager, ids: IntArray
    ) {
        for (id in ids) manager.updateAppWidget(id, buildViews(context))
    }

    companion object {
        fun buildViews(context: Context): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_home)
            val db = LedgerDb(context)
            val now = System.currentTimeMillis()
            val today = db.entriesOnDay(now)
            val total = today.sumOf { it.amount }
            val production = ProductionMath.onDay(db.allProduction(), now)
            val hidden = PrivacySettings.hideAmounts(context)
            views.setTextViewText(
                R.id.widget_total,
                MoneyMask.moneyWithCurrency(total, hidden)
            )
            views.setTextViewText(
                R.id.widget_production,
                "🏭 إنتاج النهاردة: " + ProductionMath.summaryText(
                    ProductionMath.totalKg(production),
                    MachineSettings.divisor(context),
                    MachineSettings.joniWeight(context)
                )
            )
            fun pending(intent: Intent, code: Int): PendingIntent =
                PendingIntent.getActivity(
                    context, code,
                    intent.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                    ),
                    PendingIntent.FLAG_UPDATE_CURRENT or
                        PendingIntent.FLAG_IMMUTABLE
                )
            views.setOnClickPendingIntent(
                R.id.widget_expenses,
                pending(
                    Intent(context, VoiceActivity::class.java)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_HOME), 1
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_production_btn,
                pending(
                    Intent(context, VoiceActivity::class.java)
                        .putExtra(VoiceActivity.EXTRA_PRODUCTION, true)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_HOME), 2
                )
            )
            views.setOnClickPendingIntent(
                R.id.widget_total,
                pending(Intent(context, MainActivity::class.java), 3)
            )
            return views
        }

        /** تحديث فوري بعد أي حفظ/تعديل/حذف. */
        fun update(context: Context) {
            try {
                val manager = AppWidgetManager.getInstance(context)
                val ids = manager.getAppWidgetIds(
                    ComponentName(context, HomeWidgetProvider::class.java)
                )
                for (id in ids) {
                    manager.updateAppWidget(id, buildViews(context))
                }
            } catch (_: Exception) {
                // الويدجت لا يعطّل الحفظ أبداً
            }
        }
    }
}
