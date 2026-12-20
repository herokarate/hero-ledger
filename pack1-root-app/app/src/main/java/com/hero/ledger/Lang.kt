package com.hero.ledger

import android.content.Context
import android.view.View

/**
 * لغة الواجهة (0.1.11): العربية افتراضية كما هي للعامل، والإنجليزية
 * اختيارية من الإعدادات المطوية. الترجمة تمر من طبقة Ui المركزية
 * (نصوص/أزرار/شرائح/حقول/عناوين/تنقل/مشاركة) — التدفقات الرئيسية
 * مترجمة، والنصوص الطويلة النادرة والتقارير المرسلة تفضل عربية
 * (الكشف للمهندس عربي أصلاً). الاتجاه RTL/LTR حسب اللغة.
 */
object Lang {
    const val AR = "ar"
    const val EN = "en"
    private const val PREFS = "hero_ledger"
    private const val KEY = "ui_language"

    fun current(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY, AR) ?: AR

    fun set(context: Context, language: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString(KEY, language).apply()
    }

    fun isEnglish(context: Context): Boolean = current(context) == EN

    fun direction(context: Context): Int =
        if (isEnglish(context)) View.LAYOUT_DIRECTION_LTR
        else View.LAYOUT_DIRECTION_RTL

    fun textDirection(context: Context): Int =
        if (isEnglish(context)) View.TEXT_DIRECTION_LTR
        else View.TEXT_DIRECTION_RTL

    /** ترجمة نص واجهة؛ العربية ترجع كما هي. */
    fun t(context: Context, value: String): String =
        if (isEnglish(context)) translate(value) else value

    fun translate(value: String): String {
        DICT[value]?.let { return it }
        // إيموجي/رمز في الأول + نص معروف
        val split = value.indexOfFirst { it in '\u0600'..'\u06FF' }
        if (split > 0) {
            val rest = value.substring(split)
            DICT[rest]?.let { return value.substring(0, split) + it }
        }
        var out = value
        for ((ar, en) in FRAGMENTS) {
            if (out.contains(ar)) out = out.replace(ar, en)
        }
        return out
    }

    private val DICT = mapOf(
        "الرئيسية" to "Home", "النهاردة" to "Today", "الأسبوع" to "Week",
        "الشهر" to "Month", "الإنتاج" to "Production", "الإعدادات" to "Settings",
        "سجّل مصاريف" to "Record expenses", "سجّل إنتاج" to "Record production",
        "مصاريف" to "Expenses", "إنتاج" to "Production",
        "اسأل" to "Ask", "اسأل عن حساب" to "Ask about an account",
        "النوتة" to "Note", "حفظ" to "Save", "✓ حفظ" to "✓ Save",
        "إلغاء" to "Cancel", "إلغاء والرجوع" to "Cancel and back",
        "رجوع" to "Back", "مشاركة" to "Share", "احفظ" to "Save",
        "امسح" to "Delete", "حذف" to "Delete", "تعديل" to "Edit",
        "الكل" to "All", "امبارح" to "Yesterday", "اختر تاريخ" to "Pick a date",
        "خلصت — حوّل لجدول" to "Done — make the table",
        "تم — حوّل لجدول" to "Done — make the table",
        "حاول تاني" to "Try again",
        "افتح النوتة" to "Open the note",
        "إضافة يدوية" to "Add manually",
        "أو املي من الكيبورد (نوتة)" to "Or dictate from the keyboard (note)",
        "أنا بسمعك… اتكلم" to "I'm listening… speak",
        "أنا بسمعك… كمّل" to "I'm listening… go on",
        "بنجهّز الميكروفون…" to "Preparing the microphone…",
        "الكلام اللي سمعناه:" to "What we heard:",
        "لسه ما سمعناش حاجة… ابدأ اتكلم" to "Nothing heard yet… start speaking",
        "مراجعة الإنتاج" to "Review production",
        "مراجعة المصاريف" to "Review expenses",
        "احفظ الإنتاج ✅" to "Save production ✅",
        "احفظ المصاريف ✅" to "Save expenses ✅",
        "+ سطر إنتاج تاني" to "+ Another production line",
        "المكنة" to "Machine", "الوزن بالكيلو" to "Weight in kg",
        "كيلو" to "kg", "شيكارة" to "sacks", "جوني" to "joni",
        "لون الشغل (اختياري)" to "Work color (optional)",
        "من غير لون" to "No color",
        "أخضر" to "Green", "أحمر" to "Red", "أزرق" to "Blue",
        "أصفر" to "Yellow", "أبيض" to "White", "أسود" to "Black",
        "برتقالي" to "Orange", "بنفسجي" to "Purple",
        "× عدد الجواني (اختياري)" to "× number of joni (optional)",
        "الاسم" to "Name", "المصاريف" to "Expenses", "التاريخ" to "Date",
        "الوقت" to "Time", "اللون" to "Color", "الوزن" to "Weight",
        "الإجمالي" to "Total", "بحث بالاسم" to "Search by name",
        "ابحث بالاسم…" to "Search by name…",
        "بيانات الكشف" to "Report details",
        "بداية الأسبوع" to "Week start",
        "الاهتزاز والصوت" to "Vibration and sound",
        "قفل التطبيق" to "App lock",
        "تشخيص الصوت" to "Voice diagnostics",
        "الخصوصية" to "Privacy",
        "النسخة الاحتياطية" to "Backup",
        "اللغة" to "Language",
        "العربية" to "Arabic", "English" to "English",
        "تلقائي" to "Automatic", "الموديل دايماً" to "Model always",
        "جوجل بس" to "Google only",
        "نسخ التشخيص" to "Copy diagnostics",
        "كشف اليوم" to "Daily report", "كشف الأسبوع" to "Weekly report",
        "كشف الشهر" to "Monthly report", "كشف الكل" to "All-time report",
        "إرسال تلقائي" to "Automatic sending",
        "إعادة إرسال الكشف المعدّل" to "Resend amended report",
        "المقسوم — كام كيلو في الشيكارة؟" to "Divisor — kg per sack?",
        "وزن الجوني بالكيلو (الافتراضي 750)" to "Joni weight in kg (default 750)",
        "حفظ إعدادات الإنتاج" to "Save production settings",
        "ضيف مكنة" to "Add machine",
        "دوس للتفاصيل ‹" to "Tap for details ›",
        "جدول" to "Table", "ملخص" to "Summary",
        "واتساب" to "WhatsApp", "وورد" to "Word",
        "إرسال" to "Send", "تم" to "Done", "لأ" to "No",
        "سجّل تاني" to "Record again", "خلاص" to "Finish",
        "املي أو اكتب هنا… مين خد كام، أو مكنة كام عملت كام كيلو" to
            "Dictate or type here… who took how much, or which machine made how many kg",
        "راجع المكنة والوزن قبل الحفظ — الشيكارة بتتحسب لوحدها" to
            "Check machine and weight before saving — sacks are calculated automatically"
    )

    private val FRAGMENTS = listOf(
        "إنتاج اليوم" to "Today's production",
        "إنتاج الأسبوع" to "This week's production",
        "إنتاج الشهر" to "This month's production",
        "مكنة" to "Machine",
        "شيكارة" to "sacks",
        "جوني" to "joni",
        "كيلو" to "kg",
        "عملية" to "entries",
        "افتم" to "open",
        "افتح" to "open",
        "اقفل" to "close",
        "جدول" to "table",
        "الإجمالي" to "Total",
        "مختار" to "selected"
    ).sortedByDescending { it.first.length }
}
