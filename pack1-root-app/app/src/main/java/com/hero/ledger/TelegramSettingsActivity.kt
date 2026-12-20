package com.hero.ledger

import android.Manifest
import android.app.Activity
import android.app.AlarmManager
import android.app.AlertDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Switch
import android.widget.TextView

/**
 * معالج إعداد الإرسال التلقائي بتيليجرام، خطوة خطوة بالعربي:
 * ١) إنشاء بوت من BotFather ولصق التوكن هنا فقط (مشفّر على الموبايل)
 * ٢) المدير يفتح البوت ويدوس Start
 * ٣) اكتشاف المحادثة واختيارها
 * ٤) رسالة تجربة
 * ٥) وقت الإرسال اليومي وتفعيله
 */
class TelegramSettingsActivity : Activity() {

    private lateinit var root: FrameLayout
    private lateinit var tokenInput: EditText
    private lateinit var tokenStatus: TextView
    private lateinit var botLinkText: TextView
    private lateinit var botLinkRow: LinearLayout
    private lateinit var chatsContainer: LinearLayout
    private lateinit var chatStatus: TextView
    private lateinit var manualChatInput: EditText
    private lateinit var timeButton: Button
    private lateinit var enableSwitch: Switch
    private lateinit var monthlySwitch: Switch
    private lateinit var weeklySwitch: Switch
    private lateinit var skipEmptySwitch: Switch
    private lateinit var amendedSwitch: Switch
    private lateinit var lastStatusText: TextView
    private lateinit var exactAlarmRow: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        refreshStates()
    }

    override fun onResume() {
        super.onResume()
        if (::lastStatusText.isInitialized) refreshStates()
    }

    private fun stepCard(number: String, title: String): LinearLayout {
        val card = Ui.card(this)
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        val badge = Ui.text(
            this, number, 18f, bold = true,
            color = Ui.p.onPrimary, gravity = Gravity.CENTER
        ).apply {
            background = Ui.rounded(Ui.p.primary, 20, context)
            minWidth = Ui.dp(context, 40)
            minHeight = Ui.dp(context, 40)
            setPadding(Ui.dp(context, 8), Ui.dp(context, 6), Ui.dp(context, 8), Ui.dp(context, 6))
        }
        header.addView(badge)
        header.addView(
            Ui.text(this, title, 20f, bold = true),
            Ui.weightWrap(1f).apply { marginStart = Ui.dp(this@TelegramSettingsActivity, 10) }
        )
        card.addView(header)
        return card
    }

    private fun bodyText(card: LinearLayout, text: String) {
        card.addView(
            Ui.text(this, text, 16f, color = Ui.p.onSurfaceVariant),
            Ui.matchWrap(topMarginDp = 10, context = this)
        )
    }

    private fun buildLayout(): View {
        val column = Ui.column(this)
        column.addView(
            Ui.topAppBar(
                this, "📨 الإرسال التلقائي",
                "كشف اليوم يوصل للمدير بتيليجرام لوحده، من غير ما حد يدوس حاجة"
            )
        )
        column.addView(Ui.spacer(this, 14))

        // خطوة ١: البوت والتوكن
        val step1 = stepCard("١", "اعمل بوت وحط التوكن هنا")
        bodyText(
            step1,
            "١) دوس الزرار اللي تحت هيفتح BotFather في تيليجرام.\n" +
                "٢) ابعت له /newbot واختار اسم للبوت واسم مستخدم ينتهي بـ bot.\n" +
                "٣) هيديك توكن طويل (شكله أرقام وحروف). انسخه والصقه هنا بس.\n\n" +
                "⚠️ التوكن سر: ما تبعتهوش لأي حد، ولا حتى لينا. " +
                "بيتحفظ مشفّر على موبايلك بس."
        )
        val botFatherButton = Ui.tonalButton(this, "افتح BotFather في تيليجرام", 18f).apply {
            setOnClickListener {
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/BotFather")))
                } catch (_: Exception) {
                    Ui.snackbar(root, "مش قادر أفتح تيليجرام — اتأكد إنه متثبت")
                }
            }
        }
        step1.addView(botFatherButton, Ui.matchWrap(topMarginDp = 12, context = this))
        tokenStatus = Ui.text(this, "", 16f, bold = true, color = Ui.p.primary)
        step1.addView(tokenStatus, Ui.matchWrap(topMarginDp = 12, context = this))
        tokenInput = Ui.input(this, "الصق التوكن هنا", 17f).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
        }
        step1.addView(tokenInput, Ui.matchWrap(topMarginDp = 8, context = this))
        val saveTokenButton = Ui.filledButton(this, "حفظ التوكن والتأكد منه", 19f).apply {
            setOnClickListener { saveAndVerifyToken() }
        }
        step1.addView(saveTokenButton, Ui.matchWrap(topMarginDp = 10, context = this))
        val deleteTokenButton = Ui.textButton(this, "مسح التوكن المحفوظ", 16f).apply {
            setTextColor(Ui.p.error)
            setOnClickListener {
                AlertDialog.Builder(this@TelegramSettingsActivity)
                    .setTitle("مسح التوكن؟")
                    .setMessage("هيتوقف الإرسال التلقائي لحد ما تحط توكن تاني.")
                    .setPositiveButton("امسح") { _, _ ->
                        TelegramSettings.clearToken(this@TelegramSettingsActivity)
                        TelegramSettings.setEnabled(this@TelegramSettingsActivity, false)
                        AutoSender.cancelAll(this@TelegramSettingsActivity)
                        refreshStates()
                        Ui.snackbar(root, "اتمسح التوكن واتقفل الإرسال التلقائي")
                    }
                    .setNegativeButton("لأ، خليه", null)
                    .show()
            }
        }
        step1.addView(deleteTokenButton, Ui.matchWrap(topMarginDp = 4, context = this))
        column.addView(step1, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(step1)
        column.addView(Ui.spacer(this, 14))

        // خطوة ٢: المدير يدوس Start
        val step2 = stepCard("٢", "المدير يفتح البوت ويدوس Start")
        bodyText(
            step2,
            "البوت ما يقدرش يبعت لحد ما كلّموش قبل كده. " +
                "ابعت للمدير رابط البوت، وهو يفتحه ويدوس Start (أو يبعت أي رسالة) مرة واحدة بس."
        )
        botLinkText = Ui.text(this, "", 17f, bold = true, color = Ui.p.primary)
        step2.addView(botLinkText, Ui.matchWrap(topMarginDp = 10, context = this))
        botLinkRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val shareLinkButton = Ui.tonalButton(this, "ابعت الرابط للمدير", 17f).apply {
            setOnClickListener { shareBotLink() }
        }
        val openBotButton = Ui.outlinedButton(this, "افتح البوت", 17f).apply {
            setOnClickListener { openBot() }
        }
        botLinkRow.addView(shareLinkButton, Ui.weightWrap(1.2f).apply {
            marginEnd = Ui.dp(this@TelegramSettingsActivity, 8)
        })
        botLinkRow.addView(openBotButton, Ui.weightWrap(1f))
        step2.addView(botLinkRow, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(step2, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(step2, 60)
        column.addView(Ui.spacer(this, 14))

        // خطوة ٣: اكتشاف المحادثة
        val step3 = stepCard("٣", "اختار محادثة المدير")
        bodyText(
            step3,
            "بعد ما المدير يدوس Start، دوس «اكتشف المحادثة» واختار اسمه من اللي هيظهروا."
        )
        chatStatus = Ui.text(this, "", 16f, bold = true, color = Ui.p.primary)
        step3.addView(chatStatus, Ui.matchWrap(topMarginDp = 10, context = this))
        val discoverButton = Ui.filledButton(this, "اكتشف المحادثة", 19f).apply {
            setOnClickListener { discoverChats() }
        }
        step3.addView(discoverButton, Ui.matchWrap(topMarginDp = 10, context = this))
        chatsContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        step3.addView(chatsContainer, Ui.matchWrap(context = this))
        bodyText(step3, "أو لو عارف رقم المحادثة (chat_id) اكتبه هنا:")
        manualChatInput = Ui.input(this, "رقم المحادثة", 17f).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_SIGNED
        }
        step3.addView(manualChatInput, Ui.matchWrap(topMarginDp = 8, context = this))
        val saveManualButton = Ui.outlinedButton(this, "حفظ رقم المحادثة", 17f).apply {
            setOnClickListener {
                val id = manualChatInput.text.toString().trim().toLongOrNull()
                if (id == null || id == 0L) {
                    Vibe.error(this@TelegramSettingsActivity)
                    Ui.snackbar(root, "اكتب رقم محادثة صح")
                } else {
                    TelegramSettings.saveChat(this@TelegramSettingsActivity, id, "محادثة $id")
                    Vibe.success(this@TelegramSettingsActivity)
                    refreshStates()
                    Ui.snackbar(root, "اتحفظت المحادثة ✅")
                }
            }
        }
        step3.addView(saveManualButton, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(step3, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(step3, 120)
        column.addView(Ui.spacer(this, 14))

        // خطوة ٤: رسالة تجربة
        val step4 = stepCard("٤", "جرّب الإرسال")
        bodyText(step4, "هنبعت رسالة تجربة للمدير دلوقتي عشان نتأكد إن كل حاجة شغالة.")
        val testButton = Ui.filledButton(this, "ابعت رسالة تجربة", 19f).apply {
            setOnClickListener { sendTestMessage() }
        }
        step4.addView(testButton, Ui.matchWrap(topMarginDp = 12, context = this))
        column.addView(step4, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(step4, 180)
        column.addView(Ui.spacer(this, 14))

        // خطوة ٥: الوقت والتفعيل
        val step5 = stepCard("٥", "وقت الإرسال اليومي")
        bodyText(
            step5,
            "كل يوم في الوقت ده هيتبعت كشف اليوم نص + ملف Word للمدير لوحده. " +
                "لو الموبايل كان مقفول أو مفيش نت، هيتبعت أول ما يقدر، من غير تكرار."
        )
        timeButton = Ui.tonalButton(this, "", 20f).apply {
            minHeight = Ui.dp(context, 68)
            setOnClickListener { pickTime() }
        }
        step5.addView(timeButton, Ui.matchWrap(topMarginDp = 12, context = this))

        exactAlarmRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        step5.addView(exactAlarmRow, Ui.matchWrap(context = this))

        enableSwitch = addSwitch(
            step5, "تفعيل الإرسال التلقائي اليومي",
            "يبعت كشف كل يوم في الوقت المختار من غير تدخل",
            TelegramSettings.enabled(this)
        ) { on -> onEnableChanged(on) }
        monthlySwitch = addSwitch(
            step5, "إرسال كشف الشهر آخر يوم في الشهر",
            "كشف الشهر الموحّد يتبعت لوحده في نفس الوقت آخر يوم",
            TelegramSettings.monthlyEnabled(this)
        ) { on ->
            TelegramSettings.setMonthlyEnabled(this, on)
            if (on) AutoSender.scheduleNext(this)
        }
        weeklySwitch = addSwitch(
            step5, "إرسال كشف الأسبوع تلقائياً",
            "آخر يوم في الأسبوع (حسب بداية الأسبوع في الإعدادات، الافتراضي الجمعة) " +
                "في نفس وقت الإرسال اليومي، هيتبعت كشف الأسبوع الموحّد نص + Word " +
                "بقسم لكل شخص لوحده. مفعّل افتراضياً لو تيليجرام متظبط.",
            TelegramSettings.weeklyEnabled(this)
        ) { on ->
            TelegramSettings.setWeeklyEnabled(this, on)
            if (on) AutoSender.scheduleNext(this)
        }
        amendedSwitch = addSwitch(
            step5, "إعادة إرسال الكشف المعدّل",
            "لو سجلت أو عدّلت يوم فات كشفه اتبعت خلاص، يتبعت كشف معدّل مكتوب عليه «تعديل» " +
                "بالمصاريف والإنتاج مع بعض، بعد تجميع التعديلات المتتالية في إرسال واحد. " +
                "مفعّل افتراضياً.",
            TelegramSettings.amendedEnabled(this)
        ) { on -> TelegramSettings.setAmendedEnabled(this, on) }
        skipEmptySwitch = addSwitch(
            step5, "تخطي اليوم اللي مفيهوش مصاريف",
            "لو مقفول، هيتبعت «لا مصاريف اليوم» بدل السكوت",
            TelegramSettings.skipEmptyDay(this)
        ) { on -> TelegramSettings.setSkipEmptyDay(this, on) }

        lastStatusText = Ui.text(this, "", 16f, color = Ui.p.onSurfaceVariant)
        step5.addView(lastStatusText, Ui.matchWrap(topMarginDp = 12, context = this))
        column.addView(step5, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(step5, 240)
        column.addView(Ui.spacer(this, 14))

        val backButton = Ui.outlinedButton(this, "رجوع للإعدادات", 18f).apply {
            setOnClickListener { finish() }
        }
        column.addView(backButton, Ui.matchWrap(context = this))

        root = Ui.wrapRoot(this, Ui.scrollColumn(this, column))
        return root
    }

    private fun addSwitch(
        card: LinearLayout, label: String, description: String,
        checked: Boolean, onChange: (Boolean) -> Unit
    ): Switch {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(context, 10), 0, Ui.dp(context, 6))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        texts.addView(Ui.text(this, label, 18f, bold = true))
        texts.addView(Ui.text(this, description, 15f, color = Ui.p.onSurfaceVariant))
        row.addView(texts, Ui.weightWrap(1f))
        val switch = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                Vibe.tick(this@TelegramSettingsActivity)
                onChange(isChecked)
            }
        }
        row.addView(switch)
        card.addView(row)
        return switch
    }

    private fun refreshStates() {
        tokenStatus.text = if (TelegramSettings.hasToken(this)) {
            "التوكن: ${TelegramSettings.maskedToken(this)}"
        } else {
            "لسه ما فيش توكن محفوظ"
        }
        val username = TelegramSettings.botUsername(this)
        if (username.isNullOrBlank()) {
            botLinkText.text = "رابط البوت هيظهر هنا بعد حفظ التوكن والتأكد منه."
            botLinkRow.visibility = View.GONE
        } else {
            botLinkText.text = "رابط البوت: https://t.me/$username"
            botLinkRow.visibility = View.VISIBLE
        }
        val chatId = TelegramSettings.chatId(this)
        chatStatus.text = if (chatId != 0L) {
            "المحادثة المختارة: ${TelegramSettings.chatName(this)} ✅"
        } else {
            "لسه ما اخترتش محادثة"
        }
        updateTimeLabel()
        val status = TelegramSettings.lastStatus(this)
        lastStatusText.text = if (status.isBlank()) {
            "لسه ما اتبعتش حاجة تلقائياً."
        } else {
            "آخر حالة إرسال: $status"
        }
        buildExactAlarmRow()
    }

    private fun updateTimeLabel() {
        val ts = AutoSendSchedule.sendTimeOn(
            System.currentTimeMillis(),
            TelegramSettings.sendHour(this),
            TelegramSettings.sendMinute(this)
        )
        timeButton.text = "🕘 وقت الإرسال: ${Format.time(ts)} (دوس للتغيير)"
    }

    /** تنبيه إذن المنبّه الدقيق لو مش ممنوح. */
    private fun buildExactAlarmRow() {
        exactAlarmRow.removeAllViews()
        if (Build.VERSION.SDK_INT < 31) return
        val alarm = getSystemService(ALARM_SERVICE) as AlarmManager
        if (alarm.canScheduleExactAlarms()) return
        exactAlarmRow.addView(
            Ui.text(
                this,
                "⚠️ الموبايل محتاج إذن «المنبّهات والتذكيرات» عشان الإرسال يبقى في وقته بالظبط. " +
                    "من غيره الإرسال ممكن يتأخر شوية.",
                15f, bold = true, color = Ui.p.error
            ),
            Ui.matchWrap(topMarginDp = 10, context = this)
        )
        val grantButton = Ui.outlinedButton(this, "افتح إذن المنبّه الدقيق", 16f).apply {
            setOnClickListener {
                try {
                    startActivity(
                        Intent(
                            Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                            Uri.parse("package:$packageName")
                        )
                    )
                } catch (_: Exception) {
                    Ui.snackbar(root, "افتح الإعدادات يدوياً: التطبيقات ← Hero دفتر ← المنبّهات")
                }
            }
        }
        exactAlarmRow.addView(grantButton, Ui.matchWrap(topMarginDp = 8, context = this))
    }

    // ---------- الأفعال ----------

    private fun saveAndVerifyToken() {
        val token = tokenInput.text.toString().trim()
        if (token.isBlank()) {
            Vibe.error(this)
            Ui.snackbar(root, "الصق التوكن الأول")
            tokenInput.requestFocus()
            return
        }
        Ui.snackbar(root, "بنحفظ التوكن ونتأكد منه…")
        Thread {
            try {
                val username = TelegramApi.getMe(token)
                runOnUiThread {
                    TelegramSettings.saveToken(this, token)
                    if (username.isNotBlank()) {
                        TelegramSettings.saveBotUsername(this, username)
                    }
                    tokenInput.setText("")
                    Vibe.success(this)
                    refreshStates()
                    Ui.snackbar(
                        root,
                        if (username.isNotBlank()) {
                            "تمام ✅ البوت @$username جاهز. ابعت رابطه للمدير يدوس Start."
                        } else {
                            "تمام ✅ التوكن شغال."
                        }
                    )
                }
            } catch (e: TelegramException) {
                runOnUiThread {
                    Vibe.error(this)
                    Ui.snackbar(root, e.message ?: "التوكن ما اشتغلش", durationMs = 8000)
                }
            }
        }.start()
    }

    private fun shareBotLink() {
        val username = TelegramSettings.botUsername(this) ?: return
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(
                Intent.EXTRA_TEXT,
                "ده بوت كشف المصاريف اليومي. افتح الرابط ودوس Start عشان يوصلك الكشف كل يوم:\n" +
                    "https://t.me/$username"
            )
        }
        startActivity(Intent.createChooser(intent, "إرسال رابط البوت للمدير"))
    }

    private fun openBot() {
        val username = TelegramSettings.botUsername(this) ?: return
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://t.me/$username")))
        } catch (_: Exception) {
            Ui.snackbar(root, "مش قادر أفتح تيليجرام — اتأكد إنه متثبت")
        }
    }

    private fun discoverChats() {
        val token = TelegramSettings.token(this)
        if (token.isNullOrBlank()) {
            Vibe.error(this)
            Ui.snackbar(root, "حط التوكن واحفظه الأول (خطوة ١)")
            return
        }
        Ui.snackbar(root, "بندوّر على المحادثات اللي كلمت البوت…")
        Thread {
            try {
                val chats = TelegramApi.discoverChats(token)
                runOnUiThread {
                    chatsContainer.removeAllViews()
                    if (chats.isEmpty()) {
                        Vibe.error(this)
                        Ui.snackbar(
                            root,
                            "لسه مفيش حد كلم البوت. خلي المدير يفتح رابط البوت ويدوس Start، " +
                                "وبعدين دوس اكتشف تاني.",
                            durationMs = 9000
                        )
                    } else {
                        Vibe.success(this)
                        chatsContainer.addView(
                            Ui.text(
                                this, "اختار محادثة المدير:", 17f,
                                bold = true, color = Ui.p.onSurfaceVariant
                            ),
                            Ui.matchWrap(topMarginDp = 12, context = this)
                        )
                        for (chat in chats) {
                            val selected = chat.id == TelegramSettings.chatId(this)
                            val button = Ui.tonalButton(
                                this,
                                (if (selected) "✅ " else "") + chat.displayName,
                                18f
                            ).apply {
                                setOnClickListener {
                                    TelegramSettings.saveChat(
                                        this@TelegramSettingsActivity, chat.id, chat.displayName
                                    )
                                    Vibe.success(this@TelegramSettingsActivity)
                                    refreshStates()
                                    Ui.snackbar(
                                        root,
                                        "اتختارت محادثة ${chat.displayName} ✅ " +
                                            "جرّب رسالة التجربة في خطوة ٤."
                                    )
                                }
                            }
                            chatsContainer.addView(
                                button, Ui.matchWrap(topMarginDp = 8, context = this)
                            )
                        }
                    }
                }
            } catch (e: TelegramException) {
                runOnUiThread {
                    Vibe.error(this)
                    Ui.snackbar(root, e.message ?: "الاكتشاف فشل", durationMs = 8000)
                }
            }
        }.start()
    }

    private fun sendTestMessage() {
        val token = TelegramSettings.token(this)
        val chatId = TelegramSettings.chatId(this)
        if (token.isNullOrBlank()) {
            Vibe.error(this)
            Ui.snackbar(root, "حط التوكن واحفظه الأول (خطوة ١)")
            return
        }
        if (chatId == 0L) {
            Vibe.error(this)
            Ui.snackbar(root, "اختار محادثة المدير الأول (خطوة ٣)")
            return
        }
        Ui.snackbar(root, "بنبعت رسالة التجربة…")
        Thread {
            try {
                TelegramApi.sendMessage(
                    token, chatId,
                    "✅ رسالة تجربة من تطبيق Hero دفتر.\n" +
                        "لو وصلتك الرسالة دي، كشف المصاريف اليومي هيوصلك هنا تلقائياً كل يوم."
                )
                runOnUiThread {
                    Vibe.success(this)
                    Ui.snackbar(
                        root,
                        "اتبعتت ✅ اتأكد إنها وصلت للمدير، وبعدين فعّل الإرسال في خطوة ٥."
                    )
                }
            } catch (e: TelegramException) {
                runOnUiThread {
                    Vibe.error(this)
                    Ui.snackbar(root, "رسالة التجربة فشلت: ${e.message}", durationMs = 9000)
                }
            }
        }.start()
    }

    private fun pickTime() {
        TimePickerDialog(
            this,
            { _, hour, minute ->
                TelegramSettings.saveSendTime(this, hour, minute)
                updateTimeLabel()
                if (TelegramSettings.enabled(this)) AutoSender.scheduleNext(this)
                Vibe.tick(this)
                Ui.snackbar(root, "وقت الإرسال بقى ${Format.time(AutoSendSchedule.sendTimeOn(System.currentTimeMillis(), hour, minute))}")
            },
            TelegramSettings.sendHour(this),
            TelegramSettings.sendMinute(this),
            false
        ).show()
    }

    private fun onEnableChanged(on: Boolean) {
        if (on && !TelegramSettings.isConfigured(this)) {
            Vibe.error(this)
            enableSwitch.isChecked = false
            Ui.snackbar(
                root,
                "كمّل الخطوات اللي فوق الأول: توكن محفوظ ومحادثة مختارة.",
                durationMs = 8000
            )
            return
        }
        TelegramSettings.setEnabled(this, on)
        if (on) {
            requestNotificationPermission()
            AutoSender.scheduleNext(this)
            Vibe.success(this)
            val next = AutoSendSchedule.nextRun(
                System.currentTimeMillis(),
                TelegramSettings.sendHour(this),
                TelegramSettings.sendMinute(this)
            )
            Ui.snackbar(
                root,
                "اتفعّل ✅ أول إرسال: ${Format.dayLabel(next)} الساعة ${Format.time(next)}"
            )
            // لو وقت النهاردة فات أصلاً، التعويض يبعت دلوقتي
            Thread {
                try {
                    AutoSender.checkAndSend(this)
                } catch (_: Exception) {
                }
            }.start()
        } else {
            AutoSender.cancelAll(this)
            Ui.snackbar(root, "اتقفل الإرسال التلقائي")
        }
        refreshStates()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 401)
        }
    }
}
