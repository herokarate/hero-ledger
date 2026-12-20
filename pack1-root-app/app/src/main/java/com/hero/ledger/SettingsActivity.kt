package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.HorizontalScrollView
import android.widget.Switch

/**
 * الإعدادات: بيانات الكشف، الاهتزاز والصوت، الإرسال التلقائي بتيليجرام،
 * والنسخة الاحتياطية.
 */
class SettingsActivity : Activity() {

    private lateinit var db: LedgerDb
    private lateinit var root: FrameLayout
    private lateinit var telegramStatusText: android.widget.TextView
    private lateinit var downloadsStatusText: android.widget.TextView
    private lateinit var voiceDiagText: android.widget.TextView
    private var diagTts: ArabicTts? = null
    private var backupReminderCard: View? = null
    private var refreshModelStatusRef: (() -> Unit)? = null
    private var modelProgressRef: android.widget.ProgressBar? = null
    private var modelStatusRef: android.widget.TextView? = null
    private var modelDownloadListener: ((VoiceModel.DownloadState) -> Unit)? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
    }

    override fun onResume() {
        super.onResume()
        if (::telegramStatusText.isInitialized) telegramStatusText.text = telegramStatus()
        if (::downloadsStatusText.isInitialized) {
            downloadsStatusText.text = downloadsStatus()
        }
        if (::voiceDiagText.isInitialized) refreshVoiceDiagnostics()
    }

    override fun onDestroy() {
        modelDownloadListener?.let { VoiceModel.removeDownloadListener(it) }
        diagTts?.shutdown()
        super.onDestroy()
    }

    private fun telegramStatus(): String {
        val status = TelegramSettings.lastStatus(this)
        return when {
            TelegramSettings.enabled(this) && TelegramSettings.isConfigured(this) ->
                "شغال ✅ — بيتبعت كل يوم الساعة " +
                    Format.time(
                        AutoSendSchedule.sendTimeOn(
                            System.currentTimeMillis(),
                            TelegramSettings.sendHour(this),
                            TelegramSettings.sendMinute(this)
                        )
                    ) +
                    if (status.isNotBlank()) "\nآخر حالة: $status" else ""
            TelegramSettings.isConfigured(this) ->
                "متظبط لكن مقفول — افتحه من جوه" +
                    if (status.isNotBlank()) "\nآخر حالة: $status" else ""
            else -> "لسه ما اتظبطش — دوس هنا وهنمشي خطوة خطوة"
        }
    }

    private fun downloadsStatus(): String {
        val folder = DownloadsSettings.folderName(this)
        val status = DownloadsSettings.lastStatus(this)
        return "المجلد: التنزيلات/$folder" +
            if (status.isNotBlank()) "\n$status"
            else "\nلسه ما اتحفظش حاجة — أول عملية تسجلها هتظهر ملفاتها هناك لوحدها."
    }

    /** فحص صوت حي: المتعرّف المتاح وصوت النطق العربي المختار فعلاً. */
    private fun refreshVoiceDiagnostics() {
        voiceDiagText.text = VoiceDiagnostics.summary(this) + "\nجارٍ فحص النطق…"
        diagTts?.shutdown()
        diagTts = ArabicTts(this) { _, description ->
            runOnUiThread {
                if (::voiceDiagText.isInitialized) {
                    voiceDiagText.text = VoiceDiagnostics.summary(this, description)
                }
            }
        }
    }

    private fun openDownloadsFolder() {
        if (!DownloadsSync.openFolder(this)) {
            Ui.snackbar(
                root,
                "افتح تطبيق «الملفات» ثم «التنزيلات» وهتلاقي مجلد " +
                    "«${DownloadsSettings.folderName(this)}»"
            )
        }
    }

    private fun switchRow(
        label: String, description: String, checked: Boolean,
        onChange: (Boolean) -> Unit
    ): View {
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, Ui.dp(context, 8), 0, Ui.dp(context, 8))
        }
        val texts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        texts.addView(Ui.text(this, label, 19f, bold = true))
        texts.addView(Ui.text(this, description, 15f, color = Ui.p.onSurfaceVariant))
        row.addView(texts, Ui.weightWrap(1f))
        val switch = Switch(this).apply {
            isChecked = checked
            setOnCheckedChangeListener { _, isChecked ->
                Vibe.tick(this@SettingsActivity)
                onChange(isChecked)
            }
        }
        row.addView(switch)
        return row
    }

    private fun buildLayout(): View {
        val column = Ui.column(this)
        column.addView(Ui.topAppBar(this, "⚙️ الإعدادات"))
        column.addView(Ui.spacer(this, 14))

        // تذكير لطيف بالنسخة الاحتياطية (في الإعدادات بس، مش في الرئيسية)
        val prefs = getSharedPreferences("hero_ledger", MODE_PRIVATE)
        val nowMs = System.currentTimeMillis()
        if (BackupReminder.shouldShow(
                nowMs,
                prefs.getLong("last_backup_at", 0L),
                prefs.getLong("backup_reminder_snooze_until", 0L),
                db.all().isNotEmpty()
            )
        ) {
            val reminder = Ui.card(this, Ui.p.tertiaryContainer)
            reminder.addView(
                Ui.text(
                    this, "💾 اعمل نسخة احتياطية",
                    19f, bold = true, color = Ui.p.onTertiaryContainer
                )
            )
            reminder.addView(
                Ui.text(
                    this,
                    "عدّى وقت من غير نسخة احتياطية. اعمل واحدة واحفظها بره الموبايل، " +
                        "عشان لو الموبايل ضاع أو اتغيّر، الحسابات ما تضيعش.",
                    15f, color = Ui.p.onTertiaryContainer
                ),
                Ui.matchWrap(topMarginDp = 4, context = this)
            )
            val reminderRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
            }
            val doBackup = Ui.filledButton(this, "اعمل نسخة احتياطية", 17f).apply {
                minHeight = Ui.dp(context, 52)
                setOnClickListener { exportBackup() }
            }
            val snooze = Ui.outlinedButton(this, "بعدين", 17f).apply {
                minHeight = Ui.dp(context, 52)
                setOnClickListener {
                    prefs.edit().putLong(
                        "backup_reminder_snooze_until",
                        System.currentTimeMillis() + BackupReminder.SNOOZE_MS
                    ).apply()
                    backupReminderCard?.visibility = View.GONE
                }
            }
            reminderRow.addView(doBackup, Ui.weightWrap(1.4f).apply {
                marginEnd = Ui.dp(this@SettingsActivity, 8)
            })
            reminderRow.addView(snooze, Ui.weightWrap(0.8f))
            reminder.addView(reminderRow, Ui.matchWrap(topMarginDp = 12, context = this))
            backupReminderCard = reminder
            column.addView(reminder, Ui.matchWrap(context = this))
            column.addView(Ui.spacer(this, 14))
        }

        // الإرسال التلقائي
        val telegramCard = Ui.card(this, Ui.p.primaryContainer)
        telegramCard.addView(
            Ui.text(
                this, "📨 الإرسال التلقائي — تيليجرام", 21f,
                bold = true, color = Ui.p.onPrimaryContainer
            )
        )
        telegramCard.addView(
            Ui.text(
                this,
                "كشف اليوم يوصل للمدير لوحده آخر اليوم، من غير ما حد يدوس حاجة.",
                16f, color = Ui.p.onPrimaryContainer
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        telegramStatusText = Ui.text(
            this, telegramStatus(), 16f, bold = true, color = Ui.p.onPrimaryContainer
        )
        telegramCard.addView(telegramStatusText, Ui.matchWrap(topMarginDp = 10, context = this))
        val telegramButton = Ui.filledButton(this, "إعداد الإرسال التلقائي", 19f).apply {
            setOnClickListener {
                startActivity(Intent(this@SettingsActivity, TelegramSettingsActivity::class.java))
                Ui.screenTransition(this@SettingsActivity)
            }
        }
        telegramCard.addView(telegramButton, Ui.matchWrap(topMarginDp = 14, context = this))
        column.addView(telegramCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(telegramCard)
        column.addView(Ui.spacer(this, 14))

        // بيانات الكشف
        val report = ReportSettings.load(this)
        val reportCard = Ui.card(this)
        reportCard.addView(Ui.sectionTitle(this, "بيانات الكشف"))
        reportCard.addView(
            Ui.text(
                this,
                "بتظهر في أول الكشف (Word ونص الواتساب وتيليجرام) وبتتكتب مرة واحدة بس.",
                15f, color = Ui.p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 4, context = this)
        )
        val titleInput = Ui.input(this, "عنوان الكشف", 19f).apply { setText(report.title) }
        val supervisorInput = Ui.input(this, "اسم المشرف (اختياري)", 19f).apply {
            setText(report.supervisor)
        }
        val siteInput = Ui.input(this, "الموقع / الشغلانة (اختياري)", 19f).apply {
            setText(report.site)
        }
        reportCard.addView(titleInput, Ui.matchWrap(topMarginDp = 12, context = this))
        reportCard.addView(supervisorInput, Ui.matchWrap(topMarginDp = 10, context = this))
        reportCard.addView(siteInput, Ui.matchWrap(topMarginDp = 10, context = this))
        val saveReport = Ui.tonalButton(this, "حفظ بيانات الكشف", 18f).apply {
            setOnClickListener {
                ReportSettings.save(
                    this@SettingsActivity,
                    ReportSettings(
                        title = titleInput.text.toString().trim().ifBlank { "كشف مصاريف" },
                        supervisor = supervisorInput.text.toString(),
                        site = siteInput.text.toString()
                    )
                )
                Vibe.success(this@SettingsActivity)
                Ui.snackbar(root, "اتحفظت بيانات الكشف ✅")
            }
        }
        reportCard.addView(saveReport, Ui.matchWrap(topMarginDp = 12, context = this))
        column.addView(reportCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(reportCard, 60)
        column.addView(Ui.spacer(this, 14))

        // بداية الأسبوع للحساب الأسبوعي
        val weekCard = Ui.card(this)
        weekCard.addView(Ui.sectionTitle(this, "🧾 بداية الأسبوع"))
        val weekDesc = Ui.text(
            this, "", 16f, color = Ui.p.onSurfaceVariant
        )
        weekCard.addView(weekDesc, Ui.matchWrap(topMarginDp = 4, context = this))
        val weekChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        fun refreshWeekCard() {
            val startDay = WeekSettings.startDay(this@SettingsActivity)
            val currentWeek = WeekReport.weekStart(
                System.currentTimeMillis(), startDay
            )
            weekDesc.text =
                "الأسبوع عندك يبدأ ${Format.weekdayNameOf(startDay)} وينتهي " +
                    "${Format.weekdayName(WeekReport.lastDayStart(currentWeek))}. " +
                    "كشف الأسبوع وفلتر «الأسبوع» و«اسأل» وإرسال تيليجرام الأسبوعي " +
                    "كلهم بيتحسبوا كده. الأسبوع الحالي: " +
                    WeekReport.rangeLabel(currentWeek) + "."
            weekChipsRow.removeAllViews()
            for (day in WeekSettings.DISPLAY_ORDER) {
                val chip = Ui.chip(
                    this@SettingsActivity,
                    Format.weekdayNameOf(day),
                    day == startDay
                ).apply {
                    setOnClickListener {
                        WeekSettings.setStartDay(this@SettingsActivity, day)
                        Vibe.success(this@SettingsActivity)
                        DownloadsSync.scheduleRefresh(this@SettingsActivity)
                        AutoSender.scheduleNext(this@SettingsActivity)
                        refreshWeekCard()
                        Ui.snackbar(
                            root,
                            "الأسبوع هيبدأ ${Format.weekdayNameOf(day)} من دلوقتي ✅"
                        )
                    }
                }
                weekChipsRow.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = Ui.dp(this@SettingsActivity, 8) }
                )
            }
        }
        weekCard.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(weekChipsRow)
            },
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        refreshWeekCard()
        column.addView(weekCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(weekCard, 90)
        column.addView(Ui.spacer(this, 14))

        // الإنتاج: مطوي — أسماء المكن والمقسوم
        val productionCard = Ui.card(this)
        val productionBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = View.GONE
        }
        val productionHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "الإنتاج — دوس للفتح أو القفل"
        }
        productionHeader.addView(
            Ui.sectionTitle(this, "🏭 الإنتاج"), Ui.weightWrap(1f)
        )
        val productionChevron = Ui.text(
            this, "‹", 24f, bold = true, color = Ui.p.primary
        )
        productionHeader.addView(productionChevron)
        productionHeader.setOnClickListener {
            val opening = productionBody.visibility != View.VISIBLE
            productionBody.visibility = if (opening) View.VISIBLE else View.GONE
            productionChevron.text = if (opening) "⌄" else "‹"
            Vibe.tick(this@SettingsActivity)
        }
        Vibe.pressable(productionHeader)
        productionCard.addView(productionHeader)
        productionCard.addView(productionBody)
        productionBody.addView(
            Ui.text(
                this,
                "الإنتاج بالمكن والوزن الحر بالكيلو، " +
                    "والشيكارة = الكيلو ÷ المقسوم.",
                15f, color = Ui.p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 8, context = this)
        )
        productionBody.addView(
            Ui.text(this, "أسماء المكن — كل اسم في سطر", 17f, bold = true),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        val machinesInput = Ui.input(this, "مكنة 1\nمكنة 2", 19f).apply {
            setText(MachineSettings.machines(this@SettingsActivity).joinToString("\n"))
            setSingleLine(false)
            minHeight = Ui.dp(context, 96)
            gravity = android.view.Gravity.TOP
        }
        productionBody.addView(
            machinesInput, Ui.matchWrap(topMarginDp = 8, context = this)
        )
        val machinesButtonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val addMachineButton = Ui.outlinedButton(this, "＋ ضيف مكنة", 17f).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "ضيف مكنة"
            setOnClickListener {
                ProductionUi.showAddMachineDialog(
                    this@SettingsActivity, root
                ) {
                    machinesInput.setText(
                        MachineSettings.machines(this@SettingsActivity)
                            .joinToString("\n")
                    )
                }
            }
        }
        val manageMachinesButton = Ui.outlinedButton(
            this, "المكن — إخفاء وإظهار", 17f
        ).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "إخفاء وإظهار المكن"
            setOnClickListener {
                ProductionUi.showManageMachinesDialog(
                    this@SettingsActivity, root
                ) {}
            }
        }
        machinesButtonsRow.addView(addMachineButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@SettingsActivity, 8)
        })
        machinesButtonsRow.addView(manageMachinesButton, Ui.weightWrap(1.4f))
        productionBody.addView(
            machinesButtonsRow, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        productionBody.addView(
            Ui.text(this, "المقسوم — كام كيلو في الشيكارة؟", 17f, bold = true),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        val divisorInput = Ui.input(this, "30", 22f).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(ProductionMath.number(MachineSettings.divisor(this@SettingsActivity)))
            gravity = android.view.Gravity.CENTER
        }
        productionBody.addView(
            divisorInput, Ui.matchWrap(topMarginDp = 8, context = this)
        )
        val divisorChipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (divisor in listOf(25, 30, 50)) {
            val chip = Ui.chip(this, divisor.toString(), false).apply {
                setOnClickListener {
                    divisorInput.setText(divisor.toString())
                    divisorInput.setSelection(divisorInput.text.length)
                }
            }
            divisorChipsRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = Ui.dp(this@SettingsActivity, 8) }
            )
        }
        productionBody.addView(
            divisorChipsRow, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        productionBody.addView(
            Ui.text(this, "وزن الجوني بالكيلو (الافتراضي 750)", 17f, bold = true),
            Ui.matchWrap(topMarginDp = 12, context = this)
        )
        val joniWeightInput = Ui.input(this, "750", 22f).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
            setText(
                ProductionMath.number(MachineSettings.joniWeight(this@SettingsActivity))
            )
            gravity = android.view.Gravity.CENTER
        }
        productionBody.addView(
            joniWeightInput, Ui.matchWrap(topMarginDp = 8, context = this)
        )
        val saveProductionButton = Ui.filledButton(
            this, "حفظ إعدادات الإنتاج", 18f
        ).apply {
            setOnClickListener {
                val machines = machinesInput.text.toString()
                    .split("\n", "،", ",")
                    .map { it.trim() }.filter { it.isNotEmpty() }
                val divisor = divisorInput.text.toString().trim().toDoubleOrNull()
                val joniWeight = joniWeightInput.text.toString().trim().toDoubleOrNull()
                if (machines.isEmpty() || divisor == null || divisor <= 0 ||
                    joniWeight == null || joniWeight <= 0
                ) {
                    Vibe.error(this@SettingsActivity)
                    Ui.snackbar(
                        root,
                        "اكتب اسم مكنة واحدة على الأقل ومقسوم ووزن جوني أكبر من صفر"
                    )
                } else {
                    MachineSettings.setMachines(this@SettingsActivity, machines)
                    MachineSettings.setDivisor(this@SettingsActivity, divisor)
                    MachineSettings.setJoniWeight(this@SettingsActivity, joniWeight)
                    machinesInput.setText(
                        MachineSettings.machines(this@SettingsActivity)
                            .joinToString("\n")
                    )
                    divisorInput.setText(
                        ProductionMath.number(
                            MachineSettings.divisor(this@SettingsActivity)
                        )
                    )
                    Vibe.success(this@SettingsActivity)
                    Ui.snackbar(
                        root,
                        "اتحفظت إعدادات الإنتاج ✅ الشيكارة = الكيلو ÷ " +
                            ProductionMath.number(divisor)
                    )
                    DownloadsSync.scheduleRefresh(this@SettingsActivity)
                }
            }
        }
        productionBody.addView(
            saveProductionButton, Ui.matchWrap(topMarginDp = 12, context = this)
        )
        column.addView(productionCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(productionCard, 95)
        column.addView(Ui.spacer(this, 14))

        // الاهتزاز والصوت
        val vibeCard = Ui.card(this)
        vibeCard.addView(Ui.sectionTitle(this, "الاهتزاز والصوت"))
        vibeCard.addView(
            switchRow(
                "اهتزاز الأزرار والحفظ",
                "نبضة خفيفة مع كل دوسة، واهتزاز نجاح عند الحفظ",
                UiPrefs.vibrationOn(this)
            ) { UiPrefs.setVibration(this, it) }
        )
        vibeCard.addView(Ui.divider(this))
        vibeCard.addView(
            switchRow(
                "ألوان خلفية الموبايل",
                "مقفولة افتراضياً لصالح هوية Hero دفتر الزمردي والذهبي. " +
                    "شغّلها لو عاوز ألوان Material You من خلفيتك (يظهر بعد إعادة فتح التطبيق)",
                UiPrefs.dynamicColorsOn(this)
            ) { UiPrefs.setDynamicColors(this, it) }
        )
        vibeCard.addView(Ui.divider(this))
        vibeCard.addView(
            switchRow(
                "أصوات التأكيد",
                "صوت خفيف عند الحفظ والخطأ والحذف",
                UiPrefs.soundOn(this)
            ) { UiPrefs.setSound(this, it) }
        )
        column.addView(vibeCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(vibeCard, 120)
        column.addView(Ui.spacer(this, 14))

        // مجلد التنزيلات التلقائي
        val downloadsCard = Ui.card(this, Ui.p.tertiaryContainer)
        downloadsCard.addView(
            Ui.text(
                this, "📁 مجلد التنزيلات التلقائي", 21f,
                bold = true, color = Ui.p.onTertiaryContainer
            )
        )
        downloadsCard.addView(
            Ui.text(
                this,
                "ملف Word واحد بس لكل شهر (كشف-الشهر-السنة) بيتحفظ ويتحدّث " +
                    "لوحده في مجلد داخل «التنزيلات» بعد كل تسجيل، جواه كشوفات " +
                    "الأيام وكشف الأسبوع. المشاركة وإرسال تيليجرام ما بيسيبوش " +
                    "نسخ هناك. تلاقيه في تطبيق «الملفات» ← «التنزيلات».",
                16f, color = Ui.p.onTertiaryContainer
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        downloadsStatusText = Ui.text(
            this, downloadsStatus(), 16f, bold = true, color = Ui.p.onTertiaryContainer
        )
        downloadsCard.addView(
            downloadsStatusText, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        val folderInput = Ui.input(this, "اسم المجلد", 19f).apply {
            setText(DownloadsSettings.folderName(this@SettingsActivity))
        }
        downloadsCard.addView(folderInput, Ui.matchWrap(topMarginDp = 12, context = this))
        val saveFolder = Ui.tonalButton(this, "حفظ اسم المجلد وتحديث الملفات", 18f).apply {
            setOnClickListener {
                DownloadsSettings.setFolderName(
                    this@SettingsActivity, folderInput.text.toString()
                )
                folderInput.setText(DownloadsSettings.folderName(this@SettingsActivity))
                DownloadsSync.scheduleRefresh(this@SettingsActivity)
                Vibe.success(this@SettingsActivity)
                Ui.snackbar(root, "هيتحدّث المجلد: التنزيلات/${DownloadsSettings.folderName(this@SettingsActivity)}")
                downloadsStatusText.text = downloadsStatus()
            }
        }
        downloadsCard.addView(saveFolder, Ui.matchWrap(topMarginDp = 10, context = this))
        downloadsCard.addView(
            switchRow(
                "حفظ تلقائي في التنزيلات",
                "تحديث ملف الشهر الواحد بعد كل تسجيل أو تعديل أو حذف",
                DownloadsSettings.enabled(this)
            ) { on ->
                DownloadsSettings.setEnabled(this, on)
                if (on) DownloadsSync.scheduleRefresh(this)
                downloadsStatusText.text = downloadsStatus()
            }
        )
        val openFolder = Ui.filledButton(
            this, "افتح مجلد ${DownloadsSettings.folderName(this)}", 19f
        ).apply {
            setOnClickListener { openDownloadsFolder() }
        }
        downloadsCard.addView(openFolder, Ui.matchWrap(topMarginDp = 12, context = this))
        column.addView(downloadsCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(downloadsCard, 150)
        column.addView(Ui.spacer(this, 14))

        // قفل التطبيق
        val lockCard = Ui.card(this)
        lockCard.addView(Ui.sectionTitle(this, "🔒 قفل التطبيق"))
        val lockStatus = Ui.text(
            this, lockStatusText(), 16f, color = Ui.p.onSurfaceVariant
        )
        lockCard.addView(lockStatus, Ui.matchWrap(topMarginDp = 6, context = this))
        lockCard.addView(
            Ui.text(
                this,
                "القفل بيحمي التطبيق نفسه. ملفات الكشوفات في مجلد التنزيلات " +
                    "«${DownloadsSettings.folderName(this)}» بتفضل مقروءة من تطبيق " +
                    "الملفات — لو ده مضايقك، اقفل الحفظ التلقائي في التنزيلات من فوق.",
                15f, color = Ui.p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        val lockMainButton = Ui.filledButton(
            this,
            if (AppLockSettings.enabled(this)) "تغيير الرقم السري" else "تفعيل القفل برقم سري",
            19f
        ).apply {
            setOnClickListener {
                if (AppLockSettings.enabled(this@SettingsActivity)) {
                    verifyCurrentPin("تغيير الرقم السري") { promptNewPin { refreshLockCard(lockStatus, this) } }
                } else {
                    promptNewPin { refreshLockCard(lockStatus, this) }
                }
            }
        }
        lockCard.addView(lockMainButton, Ui.matchWrap(topMarginDp = 12, context = this))
        if (AppLockSettings.enabled(this)) {
            val disableButton = Ui.outlinedButton(this, "إلغاء القفل", 18f).apply {
                setOnClickListener {
                    verifyCurrentPin("إلغاء القفل") {
                        AppLockSettings.disable(this@SettingsActivity)
                        LockSession.markUnlocked()
                        Vibe.success(this@SettingsActivity)
                        Ui.snackbar(root, "اتلغى قفل التطبيق")
                        recreate()
                    }
                }
            }
            lockCard.addView(disableButton, Ui.matchWrap(topMarginDp = 10, context = this))
            lockCard.addView(
                switchRow(
                    "الفتح بالبصمة",
                    "لو بصمتك متسجلة على الموبايل، تفتح من غير ما تكتب الرقم. " +
                        "الرقم السري يفضل موجود دايماً كبديل",
                    AppLockSettings.fingerprintEnabled(this)
                ) { AppLockSettings.setFingerprintEnabled(this, it) }
            )
            lockCard.addView(
                Ui.text(this, "يقفل إمتى بعد ما تسيب التطبيق؟", 17f, bold = true),
                Ui.matchWrap(topMarginDp = 10, context = this)
            )
            val timeoutRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
            }
            val timeoutChips = mutableMapOf<LockPolicy.Timeout, android.widget.Button>()
            fun styleTimeoutChips() {
                for ((timeout, chip) in timeoutChips) {
                    val selected = timeout == AppLockSettings.timeout(this@SettingsActivity)
                    chip.background = Ui.rippleBg(
                        this@SettingsActivity,
                        if (selected) Ui.p.secondaryContainer
                        else android.graphics.Color.TRANSPARENT,
                        12,
                        if (selected) Ui.p.onSecondaryContainer else Ui.p.onSurfaceVariant,
                        if (selected) null else Ui.p.outline
                    )
                    chip.setTextColor(
                        if (selected) Ui.p.onSecondaryContainer else Ui.p.onSurfaceVariant
                    )
                }
            }
            for (timeout in LockPolicy.Timeout.values()) {
                val chip = Ui.chip(
                    this, timeout.label, timeout == AppLockSettings.timeout(this)
                ).apply {
                    setOnClickListener {
                        AppLockSettings.setTimeout(this@SettingsActivity, timeout)
                        styleTimeoutChips()
                        Vibe.tick(this@SettingsActivity)
                    }
                }
                timeoutChips[timeout] = chip
                timeoutRow.addView(
                    chip,
                    LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { marginEnd = Ui.dp(this@SettingsActivity, 8) }
                )
            }
            lockCard.addView(timeoutRow, Ui.matchWrap(topMarginDp = 8, context = this))
        }
        column.addView(lockCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(lockCard, 160)
        column.addView(Ui.spacer(this, 14))

        // اللغة — مطوية، العربية افتراضية (0.1.11)
        val langCard = Ui.card(this)
        val langBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = View.GONE
        }
        val langHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "اللغة — دوس للفتح أو القفل"
        }
        langHeader.addView(Ui.sectionTitle(this, "🌐 اللغة"), Ui.weightWrap(1f))
        val langChevron = Ui.text(this, "‹", 24f, bold = true, color = Ui.p.primary)
        langHeader.addView(langChevron)
        langHeader.setOnClickListener {
            val opening = langBody.visibility != View.VISIBLE
            langBody.visibility = if (opening) View.VISIBLE else View.GONE
            langChevron.text = if (opening) "⌄" else "‹"
            Vibe.tick(this@SettingsActivity)
        }
        langCard.addView(langHeader)
        val langRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for ((code, label) in listOf(Lang.AR to "العربية", Lang.EN to "English")) {
            val chip = Ui.chip(this, label, Lang.current(this) == code).apply {
                minHeight = Ui.dp(context, 56)
                setOnClickListener {
                    if (Lang.current(this@SettingsActivity) != code) {
                        Lang.set(this@SettingsActivity, code)
                        Vibe.tick(this@SettingsActivity)
                        recreate()
                    }
                }
            }
            langRow.addView(chip, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@SettingsActivity, 8)
            })
        }
        langBody.addView(langRow, Ui.matchWrap(topMarginDp = 10, context = this))
        langBody.addView(
            Ui.text(
                this,
                "العربية هي الافتراضية. الإنجليزية للواجهة الرئيسية، " +
                    "والكشوف المرسلة تفضل عربية.",
                14f, color = Ui.MUTED
            ),
            Ui.matchWrap(topMarginDp = 8, context = this)
        )
        langCard.addView(langBody)
        column.addView(langCard, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 14))

        // تشخيص الصوت
        val voiceCard = Ui.card(this)
        voiceCard.addView(Ui.sectionTitle(this, "🎧 تشخيص الصوت"))
        voiceDiagText = Ui.text(
            this, VoiceDiagnostics.summary(this), 16f, color = Ui.p.onSurfaceVariant
        )
        voiceCard.addView(voiceDiagText, Ui.matchWrap(topMarginDp = 8, context = this))

        // موديل الصوت المصري — حالة واضحة جداً (0.1.12)
        var downloadQ8Ref: android.widget.Button? = null
        var downloadQ5Ref: android.widget.Button? = null
        var importModelRef: android.widget.Button? = null
        var deleteModelRef: android.widget.Button? = null
        var testVoiceRef: android.widget.Button? = null
        var cancelDownloadRef: android.widget.Button? = null
        val modelStatusCard = Ui.card(this, Ui.p.tertiaryContainer)
        val modelStatus = Ui.text(
            this, "", 19f, bold = true, color = Ui.p.onTertiaryContainer
        )
        modelStatusCard.addView(modelStatus)
        fun refreshModelStatus() {
            val model = VoiceModel.activeModel(this)
            val running = VoiceModel.downloadState as? VoiceModel.DownloadState.Running
            modelStatus.text = when {
                model != null ->
                    "✅ الموديل جاهز على الجهاز\n" +
                        "${model.displayName} • ${model.sizeMb} ميجا • " +
                        "${if (model.imported) "استيراد" else "تنزيل"}: " +
                        Format.dayLabel(model.file.lastModified()) +
                        "\nالتسجيل بالصوت يشتغل من غير جوجل ومن غير نت."
                running != null ->
                    "⬇️ بنزّل الموديل… ${running!!.percent}٪ " +
                        "(${running.doneBytes / (1024 * 1024)} من " +
                        "${running.totalBytes / (1024 * 1024)} ميجا)\n" +
                        "تقدر تخرج من الشاشة والتنزيل هيكمّل."
                else ->
                    "⚠️ الموديل مش موجود على الجهاز\n" +
                        "استورده من الجهاز لو محمّله أصلاً، أو نزّله مرة واحدة بالنت."
            }
            val ready = model != null
            downloadQ8Ref?.apply {
                isEnabled = !ready && running == null
                text = if (ready) "✅ الموديل جاهز — مش هنزّله تاني"
                    else "⬇️ نزّل الموديل الأدق (252 ميجا)"
                visibility = if (ready) View.GONE else View.VISIBLE
            }
            downloadQ5Ref?.apply {
                isEnabled = !ready && running == null
                visibility = if (ready) View.GONE else View.VISIBLE
            }
            importModelRef?.text =
                if (ready) "📂 استبدال الموديل من الجهاز" else "📂 استيراد موديل من الجهاز"
            deleteModelRef?.visibility = if (ready) View.VISIBLE else View.GONE
            testVoiceRef?.visibility = if (ready) View.VISIBLE else View.GONE
            cancelDownloadRef?.visibility =
                if (running != null) View.VISIBLE else View.GONE
            modelProgressRef?.apply {
                visibility = if (running != null) View.VISIBLE else View.GONE
                if (running != null) progress = running.percent
            }
        }
        refreshModelStatus()
        refreshModelStatusRef = { refreshModelStatus() }
        modelStatusRef = modelStatus
        voiceCard.addView(modelStatusCard, Ui.matchWrap(topMarginDp = 12, context = this))
        val engineRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val engineOptions = listOf(
            VoiceModel.ENGINE_AUTO to "تلقائي",
            VoiceModel.ENGINE_GOOGLE to "خدمات جوجل",
            VoiceModel.ENGINE_MODEL to "أوفلاين (الموديل)",
            VoiceModel.ENGINE_KEYBOARD to "الكيبورد"
        )
        fun rebuildEngineRow() {
            engineRow.removeAllViews()
            val current = VoiceModel.engineChoice(this)
            engineRow.orientation = LinearLayout.VERTICAL
            var chipRow: LinearLayout? = null
            for ((index, option) in engineOptions.withIndex()) {
                val (value, label) = option
                if (index % 2 == 0) {
                    chipRow = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutDirection = Lang.direction(context)
                    }
                    engineRow.addView(
                        chipRow, Ui.matchWrap(topMarginDp = 8, context = this)
                    )
                }
                val chip = Ui.chip(this, label, current == value).apply {
                    minHeight = Ui.dp(context, 52)
                    setOnClickListener {
                        VoiceModel.setEngineChoice(this@SettingsActivity, value)
                        Vibe.tick(this@SettingsActivity)
                        rebuildEngineRow()
                    }
                }
                chipRow?.addView(chip, Ui.weightWrap(1f).apply {
                    marginEnd = Ui.dp(this@SettingsActivity, 6)
                })
            }
        }
        rebuildEngineRow()
        voiceCard.addView(engineRow, Ui.matchWrap(topMarginDp = 10, context = this))
        voiceCard.addView(
            Ui.text(
                this,
                "تلقائي = جوجل لو شغال، والموديل الأوفلاين لو جوجل مش موجود. " +
                    "الكيبورد = النوتة بمايك الكيبورد أو الكتابة، ومتاح دايماً.",
                14f, color = Ui.MUTED
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        val modelProgress = android.widget.ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply { max = 100; progress = 0; visibility = View.GONE }
        voiceCard.addView(modelProgress, Ui.matchWrap(topMarginDp = 10, context = this))
        modelProgressRef = modelProgress
        fun startModelDownload(spec: VoiceModel.Spec, button: android.widget.Button) {
            if (VoiceModel.activeModel(this) != null) {
                refreshModelStatus()
                Ui.snackbar(root, "✅ الموديل جاهز على الجهاز — مش هنزّله تاني")
                return
            }
            VoiceModel.startDownload(this, spec)
            refreshModelStatus()
        }
        val downloadListener: (VoiceModel.DownloadState) -> Unit = { state ->
            runOnUiThread {
                when (state) {
                    is VoiceModel.DownloadState.Done -> {
                        refreshModelStatus()
                        if (VoiceModel.activeModel(this) != null) {
                            Ui.snackbar(root, "✅ الموديل جاهز — دوس «جرّب الصوت دلوقتي»")
                        }
                    }
                    is VoiceModel.DownloadState.Failed -> {
                        refreshModelStatus()
                        modelStatus.text = "⚠️ ${state.message}"
                    }
                    else -> refreshModelStatus()
                }
            }
        }
        modelDownloadListener = downloadListener
        VoiceModel.addDownloadListener(downloadListener)
        val downloadQ8 = Ui.primaryButton(
            this, "⬇️ الأدق — نزّل الموديل الكامل (252 ميجا)", 18f
        ).apply {
            minHeight = Ui.dp(context, 60)
            setOnClickListener { startModelDownload(VoiceModel.RECOMMENDED, this) }
        }
        downloadQ8Ref = downloadQ8
        voiceCard.addView(downloadQ8, Ui.matchWrap(topMarginDp = 12, context = this))
        val downloadQ5 = Ui.tonalButton(
            this, "⬇️ الأخف والأسرع — الموديل الخفيف (167 ميجا)", 17f
        ).apply {
            minHeight = Ui.dp(context, 56)
            setOnClickListener { startModelDownload(VoiceModel.LIGHT, this) }
        }
        downloadQ5Ref = downloadQ5
        voiceCard.addView(downloadQ5, Ui.matchWrap(topMarginDp = 10, context = this))
        val cancelDownload = Ui.secondaryButton(this, "✕ إلغاء التنزيل", 17f).apply {
            minHeight = Ui.dp(context, 56)
            visibility = View.GONE
            setOnClickListener {
                VoiceModel.cancelDownload()
                Ui.snackbar(root, "بنلغي التنزيل… اللي نزل محفوظ وهيكمّل من مكانه")
            }
        }
        cancelDownloadRef = cancelDownload
        voiceCard.addView(cancelDownload, Ui.matchWrap(topMarginDp = 10, context = this))
        val testVoice = Ui.primaryButton(this, "🎤 جرّب الصوت دلوقتي", 19f).apply {
            minHeight = Ui.dp(context, 64)
            visibility = View.GONE
            contentDescription = "تجربة التسجيل الصوتي بالموديل الجاهز"
            setOnClickListener {
                VoiceModel.setEngineChoice(
                    this@SettingsActivity, VoiceModel.ENGINE_MODEL
                )
                startActivity(
                    Intent(this@SettingsActivity, VoiceActivity::class.java)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_SETTINGS)
                )
                Ui.screenTransition(this@SettingsActivity)
            }
        }
        testVoiceRef = testVoice
        voiceCard.addView(testVoice, Ui.matchWrap(topMarginDp = 10, context = this))
        val importModel = Ui.filledButton(
            this, "📂 استيراد موديل من الجهاز", 18f
        ).apply {
            minHeight = Ui.dp(context, 60)
            contentDescription = "استيراد موديل صوت من الجهاز من غير نت"
            setOnClickListener { pickModelFile() }
        }
        importModelRef = importModel
        voiceCard.addView(importModel, Ui.matchWrap(topMarginDp = 10, context = this))
        voiceCard.addView(
            Ui.text(
                this,
                "لو الموديل محمّل على موبايلك أصلاً، استورده من هنا — " +
                    "مش لازم تنزّله من النت. الاستيراد بيبدّل الموديل الحالي.",
                14f, color = Ui.MUTED
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        val deleteModel = Ui.secondaryButton(this, "🗑️ امسح موديل الصوت", 16f).apply {
            setOnClickListener {
                android.app.AlertDialog.Builder(this@SettingsActivity)
                    .setTitle("مسح موديل الصوت")
                    .setMessage("هنمسح الموديل الحالي ونفضّي مساحته. تقدر تستورده من الجهاز أو تنزّله تاني أي وقت.")
                    .setPositiveButton("امسح") { _, _ ->
                        VoiceModel.deleteAll(this@SettingsActivity)
                        refreshModelStatus()
                        Ui.snackbar(root, "اتمسح موديل الصوت — تقدر تستورد أو تنزّل تاني")
                    }
                    .setNegativeButton("لأ", null)
                    .show()
            }
        }
        deleteModelRef = deleteModel
        voiceCard.addView(deleteModel, Ui.matchWrap(topMarginDp = 10, context = this))
        refreshModelStatus()
        val copyDiag = Ui.tonalButton(this, "نسخ التشخيص", 17f).apply {
            setOnClickListener {
                val clipboard = getSystemService(
                    android.content.Context.CLIPBOARD_SERVICE
                ) as android.content.ClipboardManager
                clipboard.setPrimaryClip(
                    android.content.ClipData.newPlainText(
                        "تشخيص صوت Hero دفتر", voiceDiagText.text.toString()
                    )
                )
                Ui.snackbar(root, "اتنسخ التشخيص — الصقه في أي مكان")
            }
        }
        voiceCard.addView(copyDiag, Ui.matchWrap(topMarginDp = 12, context = this))
        column.addView(voiceCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(voiceCard, 170)
        column.addView(Ui.spacer(this, 14))


        // الخصوصية
        val privacyCard = Ui.card(this)
        // مطوية افتراضياً: ما تغيّرش شكل التطبيق على اللي بيشتغل بيه
        val privacyBody = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = View.GONE
        }
        val privacyHeader = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            contentDescription = "الخصوصية — دوس للفتح أو القفل"
        }
        privacyHeader.addView(
            Ui.sectionTitle(this, "🛡️ الخصوصية"), Ui.weightWrap(1f)
        )
        val privacyChevron = Ui.text(
            this, "‹", 24f, bold = true, color = Ui.p.primary
        )
        privacyHeader.addView(privacyChevron)
        privacyHeader.setOnClickListener {
            val opening = privacyBody.visibility != View.VISIBLE
            privacyBody.visibility = if (opening) View.VISIBLE else View.GONE
            privacyChevron.text = if (opening) "⌄" else "‹"
            Vibe.tick(this@SettingsActivity)
        }
        Vibe.pressable(privacyHeader)
        privacyCard.addView(privacyHeader)
        privacyCard.addView(privacyBody)
        privacyBody.addView(
            switchRow(
                "إخفاء المبالغ",
                "يخفي كل المبالغ من الشاشة الرئيسية (•••) لحد ما تقفله من هنا — " +
                    "مفيد لو حد واقف جنبك وانت فاتح التطبيق",
                PrivacySettings.hideAmounts(this)
            ) { PrivacySettings.setHideAmounts(this, it) }
        )
        privacyBody.addView(Ui.divider(this))
        privacyBody.addView(
            switchRow(
                "منع لقطات الشاشة",
                "يمنع تصوير الشاشة وتسجيلها، وبيخفي معاينة التطبيق في " +
                    "الشاشات الأخيرة. بيشتغل على كل شاشات التطبيق",
                PrivacySettings.blockScreenshots(this)
            ) { on ->
                PrivacySettings.setBlockScreenshots(this, on)
                if (on) {
                    window.addFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE
                    )
                } else if (!AppLockSettings.enabled(this)) {
                    window.clearFlags(
                        android.view.WindowManager.LayoutParams.FLAG_SECURE
                    )
                }
            }
        )
        privacyBody.addView(
            Ui.text(
                this,
                "بياناتك على موبايلك بس: مفيش حساب ولا تتبّع ولا إعلانات. " +
                    "خد بالك من ٣ حاجات: (١) التعرف على الصوت ممكن يستخدم " +
                    "خدمة جوجل على الموبايل، وساعتها الصوت بيطلع بره الجهاز " +
                    "لتحويله لنص — إلا لو فيه نموذج عربي على الجهاز نفسه. " +
                    "(٢) إرسال تيليجرام بيبعت الكشف للمحادثة اللي اخترتها بس. " +
                    "(٣) ملفات مجلد التنزيلات «${DownloadsSettings.folderName(this)}» " +
                    "مقروءة من تطبيق الملفات حتى لو قفل التطبيق شغال.",
                15f, color = Ui.p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 10, context = this)
        )
        column.addView(privacyCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(privacyCard, 175)
        column.addView(Ui.spacer(this, 14))

        // النسخة الاحتياطية
        val backupCard = Ui.card(this)
        backupCard.addView(Ui.sectionTitle(this, "النسخة الاحتياطية"))
        backupCard.addView(
            Ui.text(
                this,
                "ملف فيه كل العمليات، عشان لو غيّرت الموبايل. " +
                    "توكن تيليجرام مش بيخرج في النسخة الاحتياطية أبداً.",
                15f, color = Ui.p.onSurfaceVariant
            ),
            Ui.matchWrap(topMarginDp = 4, context = this)
        )
        val exportBackup = Ui.tonalButton(this, "تصدير نسخة احتياطية", 18f).apply {
            setOnClickListener { exportBackup() }
        }
        backupCard.addView(exportBackup, Ui.matchWrap(topMarginDp = 12, context = this))
        val importBackup = Ui.outlinedButton(this, "استيراد نسخة احتياطية", 18f).apply {
            setOnClickListener { importBackup() }
        }
        backupCard.addView(importBackup, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(backupCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(backupCard, 180)
        column.addView(Ui.spacer(this, 14))

        val backButton = Ui.outlinedButton(this, "رجوع", 18f).apply {
            setOnClickListener { finish() }
        }
        column.addView(backButton, Ui.matchWrap(context = this))
        column.addView(
            Ui.text(
                this, "Hero دفتر 0.1.5 — البيانات على موبايلك، " +
                    "والإنترنت بيُستخدم بس لإرسال الكشف بتيليجرام لو فعّلته.",
                14f, color = Ui.p.onSurfaceVariant, gravity = Gravity.CENTER
            ),
            Ui.matchWrap(topMarginDp = 16, context = this)
        )

        root = Ui.scaffold(this, column, null)
        return root
    }


    private fun lockStatusText(): String = when {
        AppLockSettings.enabled(this) ->
            "القفل شغال ✅ — بيطلب الرقم السري" +
                (if (AppLockSettings.fingerprintEnabled(this)) " أو البصمة" else "") +
                " عند فتح التطبيق، ويقفل ${AppLockSettings.timeout(this).label} " +
                "بعد ما تسيبه."
        else -> "القفل مقفول — فعّله برقم سري من ٤ لـ ٦ أرقام، والبصمة اختيارية."
    }

    private fun refreshLockCard(
        status: android.widget.TextView, button: android.widget.Button
    ) {
        status.text = lockStatusText()
        button.text = if (AppLockSettings.enabled(this)) {
            "تغيير الرقم السري"
        } else {
            "تفعيل القفل برقم سري"
        }
        recreate()
    }

    private fun pinInput(hint: String): android.widget.EditText =
        Ui.input(this, hint, 24f).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER or
                android.text.InputType.TYPE_NUMBER_VARIATION_PASSWORD
            gravity = Gravity.CENTER
            filters = arrayOf(android.text.InputFilter.LengthFilter(6))
        }

    /** تعيين رقم جديد مرتين للتأكيد، مع تحذير النسيان الصريح. */
    private fun promptNewPin(onDone: () -> Unit) {
        val first = pinInput("رقم سري جديد (٤-٦ أرقام)")
        android.app.AlertDialog.Builder(this)
            .setTitle("رقم سري جديد")
            .setMessage(
                "⚠️ مهم: لو نسيت الرقم السري مفيش استرجاع ولا باب خلفي — " +
                    "الحل الوحيد مسح بيانات التطبيق وده بيمسح العمليات. " +
                    "اعمل نسخة احتياطية الأول من تحت، واحفظ الرقم في مكان أمين."
            )
            .setView(first)
            .setPositiveButton("التالي") { _, _ ->
                val pin = first.text.toString().trim()
                if (!PinHasher.isValidPinFormat(pin)) {
                    Vibe.error(this)
                    Ui.snackbar(root, "الرقم السري لازم يكون من ٤ لـ ٦ أرقام")
                    return@setPositiveButton
                }
                val second = pinInput("اكتبه تاني للتأكيد")
                android.app.AlertDialog.Builder(this)
                    .setTitle("تأكيد الرقم السري")
                    .setView(second)
                    .setPositiveButton("تفعيل القفل") { _, _ ->
                        if (second.text.toString().trim() != pin) {
                            Vibe.error(this)
                            Ui.snackbar(root, "الرقمين مش زي بعض — جرّب تاني")
                            return@setPositiveButton
                        }
                        AppLockSettings.setPin(this, pin)
                        LockSession.markUnlocked()
                        Vibe.success(this)
                        Ui.snackbar(root, "اتفعّل قفل التطبيق ✅")
                        onDone()
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    /** التحقق من الرقم الحالي قبل التغيير/الإلغاء. */
    private fun verifyCurrentPin(title: String, onVerified: () -> Unit) {
        val input = pinInput("الرقم السري الحالي")
        android.app.AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage("اكتب الرقم السري الحالي للتأكيد.")
            .setView(input)
            .setPositiveButton("تأكيد") { _, _ ->
                if (AppLockSettings.verifyPin(this, input.text.toString().trim())) {
                    onVerified()
                } else {
                    Vibe.error(this)
                    Ui.snackbar(root, "الرقم السري الحالي غلط")
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun exportBackup() {
        val all = db.all()
        if (all.isEmpty() && db.allProduction().isEmpty()) {
            Ui.snackbar(root, "مفيش بيانات لسه عشان تعمل نسخة احتياطية")
            return
        }
        try {
            val backupBytes = Backup.exportFull(
                Backup.FullBackup(
                    all, db.allProduction(), MachineSettings.machines(this),
                    MachineSettings.divisor(this),
                    MachineSettings.inactiveMachines(this)
                )
            )
            // ملف نسخة احتياطية واحد في مجلد التنزيلات، يتحدّث في مكانه
            DownloadsSync.saveBackup(this, backupBytes)
            val uri = ExportProvider.writeExport(
                this, DownloadsFiles.BACKUP_FILE, backupBytes
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "نسخة احتياطية Hero دفتر")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            getSharedPreferences("hero_ledger", MODE_PRIVATE).edit()
                .putLong("last_backup_at", System.currentTimeMillis()).apply()
            backupReminderCard?.visibility = View.GONE
            startActivity(Intent.createChooser(intent, "مشاركة النسخة الاحتياطية"))
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في النسخة الاحتياطية: ${e.message}")
        }
    }

    /** اختيار ملف موديل من الجهاز (SAF) — من غير نت ومن غير إذن تخزين. */
    private fun pickModelFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, REQUEST_IMPORT_MODEL)
        } catch (e: Exception) {
            Ui.snackbar(root, "مش قادر أفتح اختيار الملفات على الموبايل ده")
        }
    }

    private fun importModelFrom(uri: Uri) {
        var displayName = ""
        var sizeHint = -1L
        try {
            contentResolver.query(
                uri,
                arrayOf(
                    android.provider.OpenableColumns.DISPLAY_NAME,
                    android.provider.OpenableColumns.SIZE
                ), null, null, null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    displayName = cursor.getString(0) ?: ""
                    if (!cursor.isNull(1)) sizeHint = cursor.getLong(1)
                }
            }
        } catch (_: Exception) { }
        modelProgressRef?.visibility = View.VISIBLE
        modelProgressRef?.progress = 0
        modelStatusRef?.text = "📂 بنستورد الموديل من الجهاز…"
        Thread {
            val result = try {
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("الملف فاضي أو مش متاح")
                VoiceModel.importFromStream(this, input, displayName, sizeHint) { done, total ->
                    runOnUiThread {
                        if (total > 0) {
                            modelProgressRef?.progress = (done * 100 / total).toInt()
                        }
                        modelStatusRef?.text =
                            "📂 بنستورد الموديل… ${done / (1024 * 1024)} ميجا"
                    }
                }
            } catch (e: Exception) {
                VoiceModel.ImportResult.Failure(
                    "مش قادر أقرأ الملف: ${e.message ?: "غير متاح"}"
                )
            }
            runOnUiThread {
                modelProgressRef?.visibility = View.GONE
                when (result) {
                    is VoiceModel.ImportResult.Success -> {
                        refreshModelStatusRef?.invoke()
                        Vibe.success(this)
                        Ui.snackbar(
                            root,
                            "✅ اتستورد الموديل: ${result.model.displayName} " +
                                "(${result.model.sizeMb} ميجا) — جرب «سجّل مصاريف»"
                        )
                    }
                    is VoiceModel.ImportResult.Failure -> {
                        refreshModelStatusRef?.invoke()
                        Vibe.error(this)
                        Ui.snackbar(root, "⚠️ ${result.message}")
                    }
                }
            }
        }.start()
    }

    private fun importBackup() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
            putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/json", "text/plain"))
        }
        startActivityForResult(intent, REQUEST_IMPORT)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT_MODEL) {
            val uri = data?.data
            if (resultCode == RESULT_OK && uri != null) {
                importModelFrom(uri)
            } else if (resultCode == RESULT_OK) {
                Ui.snackbar(root, "ما اخترتش ملف موديل")
            }
            return
        }
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK) {
            val uri = data?.data
            if (uri == null) {
                Ui.snackbar(root, "ما اخترتش ملف")
                return
            }
            try {
                val bytes = contentResolver.openInputStream(uri)?.readBytes()
                    ?: throw IllegalStateException("الملف فاضي")
                val imported = Backup.parseFull(bytes)
                var added = 0
                for (entry in imported.entries) {
                    if (!db.existsExact(entry)) {
                        db.insert(entry)
                        added++
                    }
                }
                var addedProduction = 0
                val existingProduction = db.allProduction()
                for (entry in imported.production) {
                    val exists = existingProduction.any {
                        it.machine == entry.machine && it.kg == entry.kg &&
                            it.timestamp == entry.timestamp && it.note == entry.note
                    }
                    if (!exists) {
                        db.insertProduction(entry)
                        addedProduction++
                    }
                }
                if (imported.machines.isNotEmpty()) {
                    MachineSettings.setMachines(this, imported.machines)
                    MachineSettings.setInactiveMachines(
                        this, imported.inactiveMachines
                    )
                }
                if (imported.divisor > 0) {
                    MachineSettings.setDivisor(this, imported.divisor)
                }
                DownloadsSync.scheduleRefresh(this)
                Vibe.success(this)
                Ui.snackbar(
                    root,
                    "تم استيراد $added عملية مصاريف و$addedProduction عملية إنتاج" +
                        if (added < imported.entries.size ||
                            addedProduction < imported.production.size
                        ) " (والباقي كان موجود أصلاً)" else ""
                )
            } catch (_: Exception) {
                Vibe.error(this)
                Ui.snackbar(root, "الملف ده مش نسخة احتياطية سليمة من Hero دفتر")
            }
        }
    }

    companion object {
        private const val REQUEST_IMPORT = 301
        private const val REQUEST_IMPORT_MODEL = 302
    }
}
