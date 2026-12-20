package com.hero.ledger

import android.content.Context

/**
 * إعدادات الخصوصية (0.1.4): إخفاء المبالغ من الشاشة الرئيسية،
 * ومنع لقطات الشاشة اختيارياً. الاتنين محفوظين على الموبايل بس.
 */
object PrivacySettings {
    private const val PREFS = "hero_ledger"
    private const val KEY_HIDE_AMOUNTS = "hide_amounts"
    private const val KEY_BLOCK_SCREENSHOTS = "block_screenshots"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun hideAmounts(context: Context): Boolean =
        prefs(context).getBoolean(KEY_HIDE_AMOUNTS, false)

    fun setHideAmounts(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_HIDE_AMOUNTS, on).apply()
    }

    fun blockScreenshots(context: Context): Boolean =
        prefs(context).getBoolean(KEY_BLOCK_SCREENSHOTS, false)

    fun setBlockScreenshots(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_BLOCK_SCREENSHOTS, on).apply()
    }
}

/** إخفاء المبلغ كنقط لما وضع إخفاء المبالغ شغال (عين على الشاشة). */
object MoneyMask {
    const val MASK = "•••"

    fun money(amount: Long, hidden: Boolean): String =
        if (hidden) MASK else Format.money(amount)

    fun moneyWithCurrency(amount: Long, hidden: Boolean): String =
        if (hidden) MASK else Format.moneyWithCurrency(amount)
}
