package com.hero.ledger

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.Locale

/**
 * حسابات مواعيد الإرسال التلقائي — منطق نقي قابل للاختبار.
 * القاعدة: كشف اليوم يتبعت مرة واحدة بعد وقت الإرسال، ولو الموبايل كان
 * مقفول أو مفيش نت، يتبعت أول ما يقدر (catch-up) من غير تكرار.
 */
object AutoSendSchedule {

    fun dayKey(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return String.format(
            Locale.US, "%04d-%02d-%02d",
            cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }

    fun monthKey(year: Int, month: Int): String =
        String.format(Locale.US, "%04d-%02d", year, month + 1)

    fun monthKey(ts: Long): String {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return monthKey(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH))
    }

    /** وقت الإرسال في يوم معيّن. */
    fun sendTimeOn(dayTs: Long, hour: Int, minute: Int): Long {
        val cal = Calendar.getInstance().apply {
            timeInMillis = Format.startOfDay(dayTs)
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
        }
        return cal.timeInMillis
    }

    /** أقرب موعد إرسال جاي (النهاردة لو لسه ما جاش، وإلا بكرة). */
    fun nextRun(now: Long, hour: Int, minute: Int): Long {
        val today = sendTimeOn(now, hour, minute)
        return if (now < today) today else today + 24L * 60 * 60 * 1000
    }

    /** هل كشف النهاردة مستحق الإرسال دلوقتي؟ */
    fun dailyDue(now: Long, hour: Int, minute: Int, lastSentDay: String): Boolean {
        if (now < sendTimeOn(now, hour, minute)) return false
        return lastSentDay != dayKey(now)
    }

    fun isLastDayOfMonth(ts: Long): Boolean {
        val cal = Calendar.getInstance().apply { timeInMillis = ts }
        return cal.get(Calendar.DAY_OF_MONTH) ==
            cal.getActualMaximum(Calendar.DAY_OF_MONTH)
    }

    /**
     * الشهر المستحق إرسال كشفه الشهري دلوقتي، أو null.
     * آخر يوم في الشهر بعد وقت الإرسال، أو تعويضاً في أول ٣ أيام من الشهر
     * اللي بعده لو الموبايل كان مقفول وقتها.
     */
    fun monthlyDue(
        now: Long, hour: Int, minute: Int, lastSentMonth: String
    ): Pair<Int, Int>? {
        val cal = Calendar.getInstance().apply { timeInMillis = now }
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH)
        if (isLastDayOfMonth(now) && now >= sendTimeOn(now, hour, minute) &&
            lastSentMonth != monthKey(year, month)
        ) {
            return year to month
        }
        // تعويض شهر فات: أول ٣ أيام من الشهر الحالي
        if (cal.get(Calendar.DAY_OF_MONTH) <= 3) {
            val prev = Calendar.getInstance().apply {
                timeInMillis = now
                add(Calendar.MONTH, -1)
            }
            val prevYear = prev.get(Calendar.YEAR)
            val prevMonth = prev.get(Calendar.MONTH)
            if (lastSentMonth != monthKey(prevYear, prevMonth) &&
                lastSentMonth.isNotEmpty()
            ) {
                // بس لو كان الإرسال الشهري مفعّلاً من قبل (فيه سجل سابق)
                // أو الشهر اللي فات فيه بيانات فعلاً — يتحقق المُرسل من البيانات
                return prevYear to prevMonth
            }
        }
        return null
    }

    /**
     * الأسبوع المستحق إرسال كشفه دلوقتي (بدايته بالميللي)، أو null.
     * آخر يوم في الأسبوع بعد وقت الإرسال اليومي، أو تعويضاً في أول ٣ أيام
     * من الأسبوع اللي بعده لو الموبايل كان مقفول وقتها (بشرط وجود سجل
     * إرسال أسبوعي سابق، عشان ما يتبعتش أسبوع قديم فجأة أول مرة).
     */
    fun weeklyDue(
        now: Long, hour: Int, minute: Int,
        lastSentWeek: String, weekStartDay: Int = Calendar.SATURDAY
    ): Long? {
        val currentWeek = WeekReport.weekStart(now, weekStartDay)
        if (WeekReport.isLastDay(now, weekStartDay) &&
            now >= sendTimeOn(now, hour, minute) &&
            lastSentWeek != WeekReport.weekKey(currentWeek)
        ) {
            return currentWeek
        }
        // تعويض أسبوع فات: أول ٣ أيام من الأسبوع الحالي
        val dayIndex = ((Format.startOfDay(now) - currentWeek) /
            (24L * 60 * 60 * 1000)).toInt()
        if (dayIndex in 0..2 && lastSentWeek.isNotEmpty()) {
            val previousWeek = WeekReport.shiftWeek(currentWeek, -1)
            if (lastSentWeek != WeekReport.weekKey(previousWeek)) {
                return previousWeek
            }
        }
        return null
    }

    /** تأخير إعادة المحاولة: ٣٠ ثم ٦٠ ثم ١٢٠ دقيقة كحد أقصى. */
    fun retryDelayMs(retryCount: Int): Long {
        val minutes = when {
            retryCount <= 0 -> 30L
            retryCount == 1 -> 60L
            else -> 120L
        }
        return minutes * 60 * 1000
    }
}

/**
 * منطق الكشف المعدّل (0.1.11) — نقي وقابل للاختبار.
 * لو عملية اتحفظت/اتعدلت/اتحذفت بتاريخ كشفه اتبعت تيليجرام قبل كده،
 * الفترة تدخل طابور إعادة إرسال «تعديل» بعد فترة تجميع قصيرة عشان
 * كذا تعديل ورا بعض يطلعوا كشف معدّل واحد لكل فترة، من غير سبام.
 */
object AmendedLogic {

    /** فترة التجميع قبل إرسال المعدّل. */
    const val DEBOUNCE_MS = 2L * 60 * 1000

    /** مفاتيح فترات تاريخ معيّن: يومه وأسبوعه وشهره. */
    fun periodKeys(ts: Long, weekStartDay: Int = Calendar.SATURDAY): List<String> = listOf(
        "D:" + AutoSendSchedule.dayKey(ts),
        "W:" + WeekReport.weekKey(WeekReport.weekStart(ts, weekStartDay)),
        "M:" + AutoSendSchedule.monthKey(ts)
    )

    /**
     * الفترات اللي تستحق كشف معدّل بسبب تواريخ متأثرة: بس اللي كشفها
     * اتبعت فعلاً قبل كده. الفترة اللي ما اتبعتش أصلاً ما لهاش معدّل —
     * كشفها الأصلي هيطلع بالأرقام الصح في معاده.
     */
    fun amendedKeys(
        timestamps: List<Long>,
        sentDays: Set<String>,
        sentWeeks: Set<String>,
        sentMonths: Set<String>,
        weekStartDay: Int = Calendar.SATURDAY
    ): Set<String> {
        val keys = linkedSetOf<String>()
        for (ts in timestamps) {
            val (day, week, month) = periodKeys(ts, weekStartDay)
            if (day.removePrefix("D:") in sentDays) keys.add(day)
            if (week.removePrefix("W:") in sentWeeks) keys.add(week)
            if (month.removePrefix("M:") in sentMonths) keys.add(month)
        }
        return keys
    }

    /**
     * دمج مفاتيح جديدة في الطابور: كل مفتاح استحقاقه يتأجل لفترة
     * التجميع من آخر تعديل، فالتعديلات المتتالية تطلع إرسال واحد.
     */
    fun mergePending(
        pending: Map<String, Long>, newKeys: Set<String>, now: Long
    ): Map<String, Long> {
        if (newKeys.isEmpty()) return pending
        val merged = pending.toMutableMap()
        for (key in newKeys) merged[key] = now + DEBOUNCE_MS
        return merged
    }

    /** المفاتيح المستحقة الإرسال دلوقتي (عدّى وقت تجميعها). */
    fun dueKeys(pending: Map<String, Long>, now: Long): List<String> =
        pending.entries.filter { it.value <= now }.map { it.key }.sorted()

    fun encodePending(pending: Map<String, Long>): String =
        pending.entries.sortedBy { it.key }
            .joinToString(";") { "${it.key}=${it.value}" }

    fun decodePending(raw: String): Map<String, Long> {
        if (raw.isBlank()) return emptyMap()
        val result = linkedMapOf<String, Long>()
        for (part in raw.split(";")) {
            val pieces = part.split("=", limit = 2)
            val due = pieces.getOrNull(1)?.toLongOrNull() ?: continue
            if (pieces[0].isNotBlank()) result[pieces[0]] = due
        }
        return result
    }

    /** تاريخ بداية فترة من مفتاحها (لليوم والأسبوع)، أو null للشهر/غير معروف. */
    fun periodStartTs(key: String): Long? {
        val value = key.substringAfter(":", "")
        val parts = value.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size != 3) return null
        val cal = Calendar.getInstance()
        cal.clear()
        cal.set(parts[0], parts[1] - 1, parts[2], 12, 0, 0)
        return cal.timeInMillis
    }

    /** سنة وشهر مفتاح شهر، أو null. */
    fun monthOfKey(key: String): Pair<Int, Int>? {
        val parts = key.substringAfter(":", "").split("-")
            .mapNotNull { it.toIntOrNull() }
        if (parts.size != 2) return null
        return parts[0] to (parts[1] - 1)
    }
}

/** إشعارات حالة الإرسال على الموبايل نفسه. */
object SendNotifier {
    private const val CHANNEL_ID = "hero_ledger_autosend"

    fun notify(context: Context, title: String, body: String, success: Boolean) {
        try {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE)
                as NotificationManager
            if (Build.VERSION.SDK_INT >= 26) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID, "الإرسال التلقائي للكشف",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply {
                        description = "نتيجة إرسال كشف المصاريف اليومي بتيليجرام"
                    }
                )
            }
            val openIntent = PendingIntent.getActivity(
                context, 0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            // منشئ القناة من أندرويد 8؛ قبله المنشئ العادي
            @Suppress("DEPRECATION")
            val builder = if (Build.VERSION.SDK_INT >= 26) {
                android.app.Notification.Builder(context, CHANNEL_ID)
            } else {
                android.app.Notification.Builder(context)
            }
            val notification = builder
                .setSmallIcon(android.R.drawable.ic_dialog_email)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(android.app.Notification.BigTextStyle().bigText(body))
                .setContentIntent(openIntent)
                .setAutoCancel(true)
                .build()
            manager.notify(if (success) 4101 else 4102, notification)
        } catch (_: Exception) {
            // الإشعار اختياري — الحالة محفوظة في الإعدادات في كل حال
        }
    }
}

/**
 * تنفيذ الإرسال: يبني كشف اليوم (نص + Word) ويبعته بتيليجرام،
 * مع سجل منع تكرار وإعادة محاولة وحالة محفوظة.
 */
object AutoSender {

    /** جدولة المنبّه اليومي القادم (دقيق لو مسموح، وإلا نافذة تقريبية). */
    fun scheduleNext(context: Context) {
        if (!TelegramSettings.enabled(context)) return
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val triggerAt = AutoSendSchedule.nextRun(
            System.currentTimeMillis(),
            TelegramSettings.sendHour(context),
            TelegramSettings.sendMinute(context)
        )
        scheduleAt(context, alarm, triggerAt, REQUEST_DAILY)
    }

    fun scheduleRetry(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val delay = AutoSendSchedule.retryDelayMs(TelegramSettings.retryCount(context))
        scheduleAt(context, alarm, System.currentTimeMillis() + delay, REQUEST_RETRY)
    }

    fun cancelAll(context: Context) {
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        alarm.cancel(pendingIntent(context, REQUEST_DAILY))
        alarm.cancel(pendingIntent(context, REQUEST_RETRY))
        alarm.cancel(pendingIntent(context, REQUEST_AMENDED))
    }

    private fun pendingIntent(context: Context, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AutoSendReceiver::class.java)
                .setAction(AutoSendReceiver.ACTION_SEND),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

    private fun scheduleAt(
        context: Context, alarm: AlarmManager, triggerAt: Long, requestCode: Int
    ) {
        val pending = pendingIntent(context, requestCode)
        val canExact = Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms()
        try {
            if (canExact) {
                alarm.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP, triggerAt, pending
                )
            } else {
                // من غير إذن المنبّه الدقيق: نافذة ١٥ دقيقة حوالين الوقت
                alarm.setWindow(
                    AlarmManager.RTC_WAKEUP, triggerAt, 15L * 60 * 1000, pending
                )
            }
        } catch (_: Exception) {
            try {
                alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
            } catch (_: Exception) {
            }
        }
    }

    /**
     * بعد أي حفظ/تعديل/حذف (من LedgerDb): لو تاريخ العملية كشفه اتبعت
     * تيليجرام قبل كده، الفترة تدخل طابور كشف معدّل يستحق بعد فترة
     * تجميع قصيرة، ومنبّه يصحّي الإرسال في معاده حتى لو التطبيق مقفول.
     */
    fun onDataChanged(context: Context, timestamps: List<Long>) {
        if (timestamps.isEmpty()) return
        if (!TelegramSettings.enabled(context)) return
        if (!TelegramSettings.isConfigured(context)) return
        if (!TelegramSettings.amendedEnabled(context)) return
        val keys = AmendedLogic.amendedKeys(
            timestamps,
            TelegramSettings.sentDays(context),
            TelegramSettings.sentWeeks(context),
            TelegramSettings.sentMonths(context),
            WeekSettings.startDay(context)
        )
        if (keys.isEmpty()) return
        val now = System.currentTimeMillis()
        val pending = AmendedLogic.mergePending(
            TelegramSettings.pendingAmended(context), keys, now
        )
        TelegramSettings.savePendingAmended(context, pending)
        val alarm = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        scheduleAt(context, alarm, now + AmendedLogic.DEBOUNCE_MS, REQUEST_AMENDED)
    }

    /**
     * إرسال الكشوف المعدّلة المستحقة من الطابور. الناجح يتشال من الطابور،
     * والفاشل (أوفلاين مثلاً) يفضل فيه ويتعاد مع إعادة المحاولة وفتح
     * التطبيق والتشغيل — تعويض من غير تكرار لنفس التعديل.
     */
    fun flushAmended(context: Context, now: Long = System.currentTimeMillis()): String {
        if (!TelegramSettings.enabled(context) || !TelegramSettings.isConfigured(context)) {
            return ""
        }
        if (!TelegramSettings.amendedEnabled(context)) return ""
        val pending = TelegramSettings.pendingAmended(context).toMutableMap()
        val due = AmendedLogic.dueKeys(pending, now)
        if (due.isEmpty()) return ""
        var status = ""
        for (key in due) {
            val sent = when {
                key.startsWith("D:") -> AmendedLogic.periodStartTs(key)?.let {
                    sendDailyReport(context, it, now, amended = true)
                }
                key.startsWith("W:") -> AmendedLogic.periodStartTs(key)?.let {
                    sendWeeklyReport(context, it, now, amended = true)
                }
                key.startsWith("M:") -> AmendedLogic.monthOfKey(key)?.let {
                    sendMonthlyReport(context, it.first, it.second, now, amended = true)
                }
                else -> null
            }
            if (sent != null && !sent.startsWith("فشل")) {
                pending.remove(key)
                status = sent
            } else if (sent != null) {
                status = sent
            } else {
                pending.remove(key) // مفتاح غير مفهوم: ما نعلّقش الطابور عليه
            }
        }
        TelegramSettings.savePendingAmended(context, pending)
        return status
    }

    /**
     * فحص الاستحقاق وتنفيذ الإرسال. يُستدعى من المنبّه، وبعد إعادة التشغيل،
     * وعند فتح التطبيق (تعويض). لازم يشتغل على Thread خلفي.
     * يرجّع رسالة حالة عربية.
     */
    fun checkAndSend(context: Context, now: Long = System.currentTimeMillis()): String {
        if (!TelegramSettings.enabled(context)) return "الإرسال التلقائي مقفول"
        if (!TelegramSettings.isConfigured(context)) {
            return "الإرسال التلقائي مش مكتمل الإعداد (توكن/محادثة)"
        }
        val hour = TelegramSettings.sendHour(context)
        val minute = TelegramSettings.sendMinute(context)
        var status = "مفيش كشف مستحق دلوقتي"

        // الكشوف المعدّلة المستحقة الأول (تعويض أوفلاين/تشغيل)
        val amendedStatus = flushAmended(context, now)
        if (amendedStatus.isNotBlank()) status = amendedStatus

        if (AutoSendSchedule.dailyDue(now, hour, minute, TelegramSettings.lastSentDay(context))) {
            status = sendDailyReport(context, now)
        }
        if (TelegramSettings.weeklyEnabled(context)) {
            val dueWeek = AutoSendSchedule.weeklyDue(
                now, hour, minute,
                TelegramSettings.lastSentWeek(context),
                WeekSettings.startDay(context)
            )
            if (dueWeek != null) {
                val weekStatus = sendWeeklyReport(context, dueWeek, now)
                if (weekStatus.isNotBlank()) status = weekStatus
            }
        }
        if (TelegramSettings.monthlyEnabled(context)) {
            val dueMonth = AutoSendSchedule.monthlyDue(
                now, hour, minute, TelegramSettings.lastSentMonth(context)
            )
            if (dueMonth != null) {
                val monthStatus = sendMonthlyReport(context, dueMonth.first, dueMonth.second, now)
                if (monthStatus.isNotBlank()) status = monthStatus
            }
        }
        scheduleNext(context)
        return status
    }

    /** إرسال كشف النهاردة دلوقتي يدوياً من الرئيسية. Blocking — خيط خلفي. */
    fun sendTodayNow(context: Context): String {
        val now = System.currentTimeMillis()
        return sendDailyReport(context, now, now, amended = false, force = true)
    }

    private fun sendDailyReport(
        context: Context, dayTs: Long, now: Long = dayTs,
        amended: Boolean = false, force: Boolean = false
    ): String {
        val db = LedgerDb(context)
        val rows = db.entriesOnDay(dayTs)
        val dayProduction = ProductionMath.onDay(db.allProduction(), dayTs)
        val divisor = MachineSettings.divisor(context)
        val dayKey = AutoSendSchedule.dayKey(dayTs)
        if (!amended && !force && rows.isEmpty() && dayProduction.isEmpty()) {
            // يوم فاضي: تخطي بصمت مع ملحوظة في الحالة، أو إرسال تنبيه
            TelegramSettings.markDaySent(context, dayKey, actuallySent = !TelegramSettings.skipEmptyDay(context))
            TelegramSettings.saveRetryCount(context, 0)
            return if (TelegramSettings.skipEmptyDay(context)) {
                val status = "يوم ${Format.date(now)}: مفيش مصاريف، اتخطى الإرسال"
                TelegramSettings.saveStatus(context, status)
                status
            } else {
                try {
                    TelegramApi.sendMessage(
                        TelegramSettings.token(context)!!,
                        TelegramSettings.chatId(context),
                        "كشف مصاريف وإنتاج ${Format.dayLabel(now)}\n" +
                            "لا مصاريف اليوم.\n" +
                            ProductionMath.sectionText(dayProduction, divisor, "إنتاج اليوم")
                    )
                    val status = "اتبعت «لا مصاريف اليوم» — ${Format.dayLabel(now)} ${Format.time(now)}"
                    TelegramSettings.saveStatus(context, status)
                    status
                } catch (e: TelegramException) {
                    // نرجّع علامة الإرسال عشان نحاول تاني
                    TelegramSettings.markDaySent(context, "")
                    handleFailure(context, "كشف النهاردة", e)
                }
            }
        }
        val settings = ReportSettings.load(context)
        val periodLabel = (if (amended) "✏️ تعديل — " else "") + "يوم ${Format.dayLabel(dayTs)}"
        val text = TextShareFormatter.format(
            settings, periodLabel, now, rows,
            productionEntries = dayProduction, divisor = divisor,
            productionLabel = "إنتاج اليوم", daily = true
        )
        val docx = DocxExporter.build(
            periodLabel, now, rows, settings,
            productionEntries = dayProduction, divisor = divisor,
            productionLabel = "إنتاج اليوم"
        )
        val fileName = (if (amended) "كشف-معدّل-" else "كشف-مصاريف-") + "${Format.fileDate(dayTs)}.docx"
        return try {
            val token = TelegramSettings.token(context)!!
            val chatId = TelegramSettings.chatId(context)
            TelegramApi.sendMessage(token, chatId, text)
            TelegramApi.sendDocument(
                token, chatId, fileName, docx,
                (if (amended) "✏️ تعديل — " else "") + "كشف مصاريف ${Format.dayLabel(dayTs)} — الإجمالي " +
                    Format.moneyWithCurrency(rows.sumOf { it.amount }) +
                    " — " + ProductionMath.lineText(dayProduction, divisor, "إنتاج اليوم")
            )
            DownloadsSync.saveTextCopy(context, DownloadsFiles.dayTxt(dayTs), text)
            DownloadsSync.saveCopy(context, DownloadsFiles.dayDocx(dayTs), docx)
            TelegramSettings.markDaySent(context, dayKey)
            TelegramSettings.saveRetryCount(context, 0)
            val status = (if (amended) "اتبعت كشف معدّل " else "اتبعت كشف ") + "${Format.dayLabel(dayTs)} الساعة ${Format.time(now)} " +
                "(${rows.size} عملية، ${Format.moneyWithCurrency(rows.sumOf { it.amount })})"
            TelegramSettings.saveStatus(context, status)
            SendNotifier.notify(context, if (amended) "اتبعت كشف معدّل ✏️" else "اتبعت كشف النهاردة ✅", status, success = true)
            status
        } catch (e: TelegramException) {
            handleFailure(context, if (amended) "الكشف المعدّل" else "كشف النهاردة", e)
        }
    }

    private fun sendMonthlyReport(
        context: Context, year: Int, month: Int, now: Long, amended: Boolean = false
    ): String {
        val db = LedgerDb(context)
        val rows = MonthReport.entriesInMonth(db.all(), year, month)
        val monthProduction = ProductionMath.inMonth(db.allProduction(), year, month)
        val divisor = MachineSettings.divisor(context)
        val monthKey = AutoSendSchedule.monthKey(year, month)
        if (!amended && rows.isEmpty() && monthProduction.isEmpty()) {
            // شهر فاضي (أو تعويض من قبل تفعيل الميزة): نعلّمه ونسكت
            TelegramSettings.markMonthSent(context, monthKey, actuallySent = false)
            return ""
        }
        val monthLabel = Format.monthYearLabel(year, month)
        val settings = ReportSettings.load(context)
            .copy(title = (if (amended) "✏️ تعديل — " else "") + "كشف مصاريف شهر $monthLabel")
        val text = TextShareFormatter.format(
            settings, "شهر $monthLabel", now, rows,
            totalLabel = "المجموع الكلي للشهر",
            productionEntries = monthProduction, divisor = divisor,
            productionLabel = "إنتاج الشهر", daily = false
        )
        val docx = DocxExporter.build(
            "شهر $monthLabel", now, rows, settings,
            totalLabel = "المجموع الكلي للشهر",
            productionEntries = monthProduction, divisor = divisor,
            productionLabel = "إنتاج الشهر"
        )
        val fileName = (if (amended) "كشف-معدّل-" else "كشف-مصاريف-") + "${Format.monthName(month)}-$year.docx"
        return try {
            val token = TelegramSettings.token(context)!!
            val chatId = TelegramSettings.chatId(context)
            TelegramApi.sendMessage(token, chatId, text)
            TelegramApi.sendDocument(
                token, chatId, fileName, docx,
                (if (amended) "✏️ تعديل — " else "") + "كشف مصاريف شهر $monthLabel — المجموع الكلي " +
                    Format.moneyWithCurrency(rows.sumOf { it.amount }) +
                    " — " + ProductionMath.lineText(monthProduction, divisor, "إنتاج الشهر")
            )
            DownloadsSync.saveTextCopy(context, DownloadsFiles.monthTxt(year, month), text)
            DownloadsSync.saveCopy(context, DownloadsFiles.monthDocx(year, month), docx)
            TelegramSettings.markMonthSent(context, monthKey)
            TelegramSettings.saveRetryCount(context, 0)
            val status = (if (amended) "اتبعت كشف معدّل شهر " else "اتبعت كشف شهر ") + "$monthLabel (${rows.size} عملية، " +
                "${Format.moneyWithCurrency(rows.sumOf { it.amount })})"
            TelegramSettings.saveStatus(context, status)
            SendNotifier.notify(context, if (amended) "اتبعت كشف معدّل ✏️" else "اتبعت كشف الشهر ✅", status, success = true)
            status
        } catch (e: TelegramException) {
            handleFailure(context, if (amended) "الكشف المعدّل لشهر $monthLabel" else "كشف شهر $monthLabel", e)
        }
    }

    private fun sendWeeklyReport(
        context: Context, weekStart: Long, now: Long, amended: Boolean = false
    ): String {
        val db = LedgerDb(context)
        val rows = WeekReport.entriesInWeek(db.all(), weekStart)
        val weekProduction = ProductionMath.inWeek(db.allProduction(), weekStart)
        val divisor = MachineSettings.divisor(context)
        val weekKey = WeekReport.weekKey(weekStart)
        if (!amended && rows.isEmpty() && weekProduction.isEmpty()) {
            // أسبوع فاضي: نعلّمه ونسكت
            TelegramSettings.markWeekSent(context, weekKey, actuallySent = false)
            return ""
        }
        val settings = ReportSettings.load(context).let {
            if (amended) it.copy(title = "✏️ تعديل — " + it.title.ifBlank { "كشف الأسبوع" }) else it
        }
        val text = (if (amended) "✏️ تعديل — كشف أسبوع معدّل\n" else "") +
            WeeklyTextFormatter.consolidated(
            settings, weekStart, now, rows,
            productionEntries = weekProduction, divisor = divisor
        )
        val docx = DocxExporter.buildWeeklyConsolidated(
            weekStart, now, rows, settings,
            productionEntries = weekProduction, divisor = divisor
        )
        val fileName = DownloadsFiles.weekConsolidatedDocx(weekStart)
        return try {
            val token = TelegramSettings.token(context)!!
            val chatId = TelegramSettings.chatId(context)
            TelegramApi.sendMessage(token, chatId, text)
            TelegramApi.sendDocument(
                token, chatId, fileName, docx,
                (if (amended) "✏️ تعديل — " else "") + "كشف الأسبوع (${WeekReport.rangeLabel(weekStart)}) — المجموع الكلي " +
                    Format.moneyWithCurrency(rows.sumOf { it.amount }) +
                    " — " + ProductionMath.lineText(weekProduction, divisor, "إنتاج الأسبوع")
            )
            DownloadsSync.saveTextCopy(
                context, DownloadsFiles.weekConsolidatedTxt(weekStart), text,
                DownloadsFiles.WEEKLY_SUBFOLDER
            )
            DownloadsSync.saveCopy(
                context, fileName, docx, DownloadsFiles.WEEKLY_SUBFOLDER
            )
            TelegramSettings.markWeekSent(context, weekKey)
            TelegramSettings.saveRetryCount(context, 0)
            val persons = WeekReport.persons(rows, weekStart).size
            val status = (if (amended) "اتبعت كشف أسبوع معدّل " else "اتبعت كشف الأسبوع ") + "(${WeekReport.rangeLabel(weekStart)}) " +
                "(${rows.size} عملية، $persons شخص، " +
                "${Format.moneyWithCurrency(rows.sumOf { it.amount })})"
            TelegramSettings.saveStatus(context, status)
            SendNotifier.notify(context, if (amended) "اتبعت كشف معدّل ✏️" else "اتبعت كشف الأسبوع ✅", status, success = true)
            status
        } catch (e: TelegramException) {
            handleFailure(context, if (amended) "كشف الأسبوع المعدّل" else "كشف الأسبوع", e)
        }
    }

    private fun handleFailure(context: Context, what: String, e: TelegramException): String {
        val retries = TelegramSettings.retryCount(context) + 1
        TelegramSettings.saveRetryCount(context, retries)
        val status = "فشل إرسال $what: ${e.message} (محاولة $retries — هنحاول تاني لوحدنا)"
        TelegramSettings.saveStatus(context, status)
        SendNotifier.notify(context, "فشل الإرسال التلقائي ⚠️", status, success = false)
        scheduleRetry(context)
        return status
    }

    private const val REQUEST_DAILY = 7001
    private const val REQUEST_RETRY = 7002
    private const val REQUEST_AMENDED = 7003
}

/** يستقبل المنبّه اليومي وإعادة تشغيل الموبايل. */
class AutoSendReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action
        if (action != ACTION_SEND &&
            action != Intent.ACTION_BOOT_COMPLETED &&
            action != Intent.ACTION_MY_PACKAGE_REPLACED
        ) return
        // إعادة جدولة بعد التشغيل/التحديث، وتعويض أي كشف فات
        AutoSender.scheduleNext(context)
        val pending = goAsync()
        Thread {
            try {
                AutoSender.checkAndSend(context)
            } catch (_: Exception) {
            } finally {
                pending.finish()
            }
        }.start()
    }

    companion object {
        const val ACTION_SEND = "com.hero.ledger.AUTO_SEND"
    }
}
