package com.hero.ledger

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.SpeechRecognizer
import android.text.Editable
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast

/**
 * الشاشة الرئيسية Material 3: بطاقة إجمالي النهاردة، زرارا التسجيل والسؤال،
 * النوتة وكشف الشهر، وجدول صريح لكل يوم (الاسم | المصاريف | التاريخ | الوقت)
 * يتجمع فيه تسجيل الصبح والمغرب تلقائياً.
 */
class MainActivity : Activity(), RecognitionListener {

    private lateinit var db: LedgerDb
    private var searchQuery: String = ""
    private var dayTables: List<DayTable> = emptyList()
    private var newEntryIds: Set<Long> = emptySet()
    private var lastTodayTotal: Long = 0
    private var lastPeriodTotal: Long = 0
    private var firstRefresh = true

    private lateinit var root: FrameLayout
    private lateinit var tablesContainer: LinearLayout
    private lateinit var homeSections: LinearLayout
    private val tableViews = mutableListOf<View>()
    private lateinit var todayTotalText: TextView
    private lateinit var todayMetaText: TextView
    private lateinit var totalText: TextView
    private lateinit var emptyCard: View
    private lateinit var searchInput: android.widget.EditText
    private lateinit var searchResultsLabel: TextView
    private lateinit var emptyText: TextView
    private var deletedEntry: Entry? = null
    private lateinit var searchMicButton: Button
    private lateinit var searchStatusText: TextView
    // مايك البحث: نفس جلسة التعرف والرجوع بتاعة «اسأل» بالظبط
    private val searchSession = RecognizerSession(this, this, "بحث الرئيسية")
    private var searchListening = false
    private var searchNoMatchRetries = 0
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        // تنضيف زحمة ملفات التنزيلات القديمة مرة واحدة (0.1.4)
        DownloadsSync.runCleanupIfNeeded(this)
        // تعويض الإرسال التلقائي لو وقته فات والموبايل كان مقفول
        Thread {
            try {
                AutoSender.checkAndSend(this)
            } catch (_: Exception) {
            }
        }.start()
    }

    override fun onResume() {
        super.onResume()
        Ui.init(this)
        refresh()
        if (::root.isInitialized && DownloadsSync.consumeCleanupNotice(this)) {
            Ui.snackbar(
                root,
                "نضّفنا ملفات قديمة من مجلد التنزيلات وبقى ملف واحد لكل شهر 🧹"
            )
        }
    }

    override fun onPause() {
        if (searchListening) stopSearchListening()
        super.onPause()
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        searchSession.destroy()
        super.onDestroy()
    }

    private fun buildLayout(): View {
        val p = Ui.p
        val column = Ui.column(this)

        val headerRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        headerRow.addView(Ui.logoTile(this, 40))
        val headerTexts = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 14), 0, Ui.dp(context, 8), 0)
        }
        headerTexts.addView(Ui.text(this, "Hero دفتر", 23f, bold = true, color = p.primary))
        headerTexts.addView(
            Ui.text(
                this,
                "${Format.dayLabel(System.currentTimeMillis())} • " +
                    DownloadsSettings.folderName(this),
                15f, color = p.onSurfaceVariant
            ).apply {
                maxLines = 1
                ellipsize = android.text.TextUtils.TruncateAt.END
            }
        )
        headerRow.addView(headerTexts, Ui.weightWrap(1f))
        val settingsButton = Button(this).apply {
            text = "⚙️ الإعدادات"
            textSize = 15f
            setTextColor(p.primary)
            background = Ui.rippleBg(context, p.surfaceContainerLow, 28, p.primary, p.cardBorder)
            isAllCaps = false
            stateListAnimator = null
            minWidth = Ui.dp(context, 48)
            minHeight = Ui.dp(context, 48)
            contentDescription = "الإعدادات"
            setPadding(0, 0, 0, 0)
            setOnClickListener {
                startActivity(Intent(this@MainActivity, SettingsActivity::class.java))
                Ui.screenTransition(this@MainActivity)
            }
            Vibe.pressable(this)
        }
        headerRow.addView(settingsButton)
        column.addView(headerRow, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 6))

        // بطاقة إجمالي النهاردة
        val todayCard = Ui.card(this, p.primary).apply {
            background = Ui.heroGradient(context, 28)
            elevation = Ui.dp(context, 4).toFloat()
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
        }
        todayCard.addView(
            Ui.text(this, "إجمالي النهاردة", 16f, bold = true, color = p.gold)
        )
        todayTotalText = Ui.text(
            this, "0 جنيه", 30f, bold = true, color = android.graphics.Color.WHITE
        )
        todayCard.addView(todayTotalText)
        todayMetaText = Ui.text(
            this, "", 16f, color = android.graphics.Color.parseColor("#DCEDE4")
        )
        todayCard.addView(todayMetaText)
        todayCard.isClickable = true
        todayCard.isFocusable = true
        todayCard.contentDescription = "افتح كشف النهاردة كامل"
        todayCard.setOnClickListener {
            startActivity(
                Intent(this, DayActivity::class.java)
                    .putExtra(DayActivity.EXTRA_DAY, System.currentTimeMillis())
            )
            Ui.screenTransition(this)
        }
        Vibe.pressable(todayCard)
        column.addView(todayCard, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(todayCard)
        column.addView(Ui.spacer(this, 8))

        // سجّل مصاريف / سجّل إنتاج
        val mainRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val micButton = Ui.filledButton(this, "🎤 سجّل مصاريف", 19f).apply {
            minHeight = Ui.dp(context, 56)
            gravity = Gravity.CENTER
            setOnClickListener { onMicClicked() }
        }
        val productionButton = Ui.tonalButton(this, "🏭 سجّل إنتاج", 19f).apply {
            minHeight = Ui.dp(context, 56)
            gravity = Gravity.CENTER
            contentDescription = "سجّل إنتاج بالصوت"
            setOnClickListener {
                startActivity(
                    Intent(this@MainActivity, ProductionActivity::class.java)
                        .putExtra(ProductionActivity.EXTRA_RECORD, true)
                )
                Ui.screenTransition(this@MainActivity)
            }
        }
        mainRow.addView(micButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@MainActivity, 10)
        })
        mainRow.addView(productionButton, Ui.weightWrap(1f))
        column.addView(mainRow, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(mainRow, 60)
        column.addView(Ui.spacer(this, 8))

        // اسأل + النوتة + المجلد (الأسبوع والشهر في شريط التنقل تحت)
        val secondRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val askButton = Ui.outlinedButton(this, "❓ اسأل عن حساب", 16f).apply {
            minHeight = Ui.dp(context, 48)
            contentDescription = "اسأل عن حساب"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, AskActivity::class.java))
                Ui.screenTransition(this@MainActivity)
            }
        }
        val noteButton = Ui.outlinedButton(this, "📝 نوتة (كتابة أو مايك الكيبورد)", 16f).apply {
            minHeight = Ui.dp(context, 48)
            contentDescription = "النوتة"
            setOnClickListener {
                startActivity(Intent(this@MainActivity, NoteActivity::class.java)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_HOME))
                Ui.screenTransition(this@MainActivity)
            }
        }
        val folderButton = Ui.outlinedButton(this, "📁 المجلد", 16f).apply {
            minHeight = Ui.dp(context, 48)
            contentDescription = "مجلد مصاريف المصنع في التنزيلات"
            setOnClickListener {
                if (!DownloadsSync.openFolder(this@MainActivity)) {
                    Ui.snackbar(
                        root,
                        "افتح «الملفات» ← «التنزيلات» ← «${DownloadsSettings.folderName(this@MainActivity)}»"
                    )
                }
            }
        }
        secondRow.addView(askButton, Ui.weightWrap(1.3f).apply {
            marginEnd = Ui.dp(this@MainActivity, 8)
        })
        secondRow.addView(noteButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@MainActivity, 8)
        })
        secondRow.addView(folderButton, Ui.weightWrap(1f))
        column.addView(secondRow, Ui.matchWrap(context = this))
        Vibe.fadeSlideIn(secondRow, 120)
        column.addView(Ui.spacer(this, 8))

        // بحث بالاسم في كل العمليات (الجدول الافتراضي: النهاردة)
        searchInput = Ui.input(this, "🔍 ابحث بالاسم في كل العمليات…", 16f).apply {
            minHeight = Ui.dp(context, 48)
            addTextChangedListener(object : TextWatcher {
                override fun afterTextChanged(s: Editable?) {
                    val value = s?.toString() ?: ""
                    if (value != searchQuery) {
                        searchQuery = value
                        refresh()
                    }
                }
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            })
        }
        val searchRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            gravity = Gravity.CENTER_VERTICAL
        }
        searchRow.addView(searchInput, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@MainActivity, 8)
        })
        searchMicButton = Button(this).apply {
            text = "🎤 اسأل"
            textSize = 16f
            setTextColor(p.onPrimary)
            background = Ui.rippleBg(context, p.primary, 26, p.gold)
            isAllCaps = false
            stateListAnimator = null
            minWidth = Ui.dp(context, 88)
            minHeight = Ui.dp(context, 48)
            contentDescription = "ابحث أو اسأل بالصوت"
            setPadding(0, 0, 0, 0)
            setOnClickListener { onSearchMicClicked() }
            Vibe.pressable(this)
        }
        searchRow.addView(searchMicButton)
        column.addView(searchRow, Ui.matchWrap(context = this))
        searchStatusText = Ui.text(
            this, "", 16f, bold = true, color = p.primary, gravity = Gravity.CENTER
        ).apply { visibility = View.GONE }
        column.addView(searchStatusText, Ui.matchWrap(topMarginDp = 4, context = this))
        column.addView(Ui.spacer(this, 8))

        // عنوان نتائج البحث (البحث في كل العمليات، والجدول الافتراضي النهاردة)
        searchResultsLabel = Ui.text(
            this, "", 16f, bold = true, color = p.primary
        ).apply { visibility = View.GONE }
        column.addView(searchResultsLabel, Ui.matchWrap(topMarginDp = 2, context = this))
        column.addView(Ui.spacer(this, 4))

        // حالة فاضية
        emptyCard = Ui.card(this).apply {
            addView(
                Ui.text(this@MainActivity, "📒", 40f, gravity = Gravity.CENTER),
                Ui.matchWrap(context = this@MainActivity)
            )
            emptyText = Ui.text(
                this@MainActivity,
                "مفيش مصاريف النهاردة لسه.\nدوس «سجّل مصاريف» وقول مثلاً:\nأحمد عادل خد خمسمية جنيه",
                18f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
            )
            addView(emptyText, Ui.matchWrap(topMarginDp = 8, context = this@MainActivity))
            val startButton = Ui.filledButton(this@MainActivity, "🎤 ابدأ بالصوت", 20f).apply {
                setOnClickListener { onMicClicked() }
            }
            addView(startButton, Ui.matchWrap(topMarginDp = 16, context = this@MainActivity))
        }
        column.addView(emptyCard, Ui.matchWrap(context = this))

        homeSections = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(homeSections, Ui.matchWrap(context = this))

        tablesContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(tablesContainer, Ui.matchWrap(context = this))

        // شريط إجمالي الفترة + الإجراءات: ثابت فوق شريط التنقل (بره التمرير)
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(p.surface)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 6), Ui.dp(context, 16), 0)
        }
        val totalBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
            background = Ui.rounded(p.goldTint, 24, context, p.cardBorder)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 8), Ui.dp(context, 8))
            gravity = Gravity.CENTER_VERTICAL
        }
        totalText = Ui.text(this, "", 18f, bold = true, color = p.onTertiaryContainer)
        totalBar.addView(totalText, Ui.weightWrap(1f))
        val summaryButton = Ui.textButton(this, "ملخص الأشخاص", 15f).apply {
            minHeight = Ui.dp(context, 48)
            setTextColor(p.onTertiaryContainer)
            setOnClickListener { showPersonSummary() }
        }
        totalBar.addView(summaryButton)
        // دوسة على شريط الإجمالي تفتح كشف الكل
        totalBar.isClickable = true
        totalBar.isFocusable = true
        totalBar.contentDescription = "افتح كشف الكل"
        totalBar.setOnClickListener {
            startActivity(Intent(this@MainActivity, AllActivity::class.java))
            Ui.screenTransition(this@MainActivity)
        }
        Vibe.pressable(totalBar)
        bottomBar.addView(totalBar, Ui.matchWrap(context = this))

        val actions = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val addButton = Ui.outlinedButton(this, "+ إضافة يدوية", 18f).apply {
            setOnClickListener {
                startActivity(Intent(this@MainActivity, EditEntryActivity::class.java)
                        .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_HOME))
                Ui.screenTransition(this@MainActivity)
            }
        }
        val exportButton = Ui.shareButton(this) { showExportDialog() }
        actions.addView(addButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@MainActivity, 10)
        })
        actions.addView(exportButton, Ui.weightWrap(1f))
        bottomBar.addView(actions, Ui.matchWrap(topMarginDp = 8, context = this))

        root = Ui.scaffold(this, column, Ui.NavTab.HOME, bottomBar)
        return root
    }

    private fun refresh() {
        if (!::tablesContainer.isInitialized) return
        val entries = currentRows()
        dayTables = DayGrouping.groupByDay(entries)

        // تنوير السطور الجديدة منذ آخر مرة شفناها
        val prefs = getSharedPreferences("hero_ledger", MODE_PRIVATE)
        val lastSeenId = prefs.getLong("last_seen_entry_id", 0L)
        val maxId = db.all().maxOfOrNull { it.id } ?: 0L
        newEntryIds = if (firstRefresh) emptySet()
        else entries.filter { it.id > lastSeenId }.map { it.id }.toSet()
        if (newEntryIds.isNotEmpty()) Vibe.success(this)
        prefs.edit().putLong("last_seen_entry_id", maxId).apply()
        firstRefresh = false

        rebuildTables()
        rebuildHomeSections()
        val searching = searchQuery.isNotBlank()
        emptyCard.visibility =
            if (dayTables.isEmpty() && searching) View.VISIBLE else View.GONE
        // جدول النهاردة الكامل في تبويب «النهاردة» — الرئيسية مختصرة
        tablesContainer.visibility =
            if (searching && dayTables.isNotEmpty()) View.VISIBLE else View.GONE
        homeSections.visibility = if (searching) View.GONE else View.VISIBLE

        // بطاقة النهاردة (مستقلة عن الفلتر والبحث)
        val todayEntries = db.entriesOnDay(System.currentTimeMillis())
        val todayTotal = todayEntries.sumOf { it.amount }
        val people = PersonSummary.totals(todayEntries).size
        if (PrivacySettings.hideAmounts(this)) {
            todayTotalText.text = MoneyMask.MASK
        } else {
            Vibe.countUp(todayTotalText, lastTodayTotal, todayTotal) {
                Format.moneyWithCurrency(it)
            }
        }
        lastTodayTotal = todayTotal
        val todayProduction = ProductionMath.onDay(
            db.allProduction(), System.currentTimeMillis()
        )
        todayMetaText.text =
            "${todayEntries.size} عملية • $people شخص • 🏭 إنتاج النهاردة " +
                ProductionMath.summaryText(
                    ProductionMath.totalKg(todayProduction),
                    MachineSettings.divisor(this)
                )

        val periodTotal = entries.sumOf { it.amount }
        val label = if (searchQuery.isBlank()) "النهاردة" else "نتائج البحث"
        if (PrivacySettings.hideAmounts(this)) {
            totalText.text = "الإجمالي ($label): ${MoneyMask.MASK}"
        } else {
            Vibe.countUp(totalText, lastPeriodTotal, periodTotal) {
                "الإجمالي ($label): ${Format.moneyWithCurrency(it)}"
            }
        }
        lastPeriodTotal = periodTotal

        // عنوان نتائج البحث ونص الحالة الفاضية حسب السياق
        if (::searchResultsLabel.isInitialized) {
            if (searchQuery.isBlank()) {
                searchResultsLabel.visibility = View.GONE
            } else {
                searchResultsLabel.visibility = View.VISIBLE
                searchResultsLabel.text =
                    "نتائج البحث عن «${searchQuery.trim()}» في كل العمليات — ${entries.size} عملية"
            }
        }
        if (::emptyText.isInitialized) {
            emptyText.text = if (searchQuery.isBlank()) {
                "مفيش مصاريف النهاردة لسه.\nدوس «سجّل مصاريف» وقول مثلاً:\nأحمد عادل خد خمسمية جنيه"
            } else {
                "مفيش عمليات باسم «${searchQuery.trim()}» في كل العمليات.\nجرّب اسم تاني أو امسح البحث."
            }
        }
    }

    /** صفوف الجدول الحالي: النهاردة افتراضياً، والبحث في كل العمليات. */
    private fun currentRows(): List<Entry> =
        if (searchQuery.isBlank()) db.query(Period.TODAY, "")
        else db.query(Period.ALL, searchQuery)

    private fun currentLabel(): String =
        if (searchQuery.isBlank()) "يوم ${Format.dayLabel(System.currentTimeMillis())}"
        else "نتائج بحث «${searchQuery.trim()}» في كل العمليات"

    private fun deleteWithUndo(entry: Entry) {
        db.delete(entry.id)
        deletedEntry = entry
        refresh()
        Ui.snackbar(
            root,
            "اتحذف: ${entry.name} — ${MoneyMask.moneyWithCurrency(entry.amount, PrivacySettings.hideAmounts(this))}",
            actionLabel = "تراجع",
            onAction = {
                deletedEntry?.let {
                    db.insert(it, keepId = true)
                    deletedEntry = null
                    refresh()
                }
            }
        )
    }

    private fun editEntry(entry: Entry) {
        startActivityForResult(
            Intent(this, EditEntryActivity::class.java)
                    .putExtra(RecordFlow.EXTRA_ORIGIN, RecordFlow.ORIGIN_HOME)
                .putExtra(EditEntryActivity.EXTRA_ID, entry.id),
            REQUEST_EDIT
        )
        Ui.screenTransition(this)
    }

    // ---------- الميكروفون ----------

    private var pendingProductionMic = false

    private fun onMicClicked(production: Boolean = false) {
        pendingProductionMic = production
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        ) {
            startVoice(production)
            return
        }
        AlertDialog.Builder(this)
            .setTitle("إذن الميكروفون")
            .setMessage(
                "عشان تسجّل بالصوت، التطبيق محتاج إذن الميكروفون.\n\n" +
                    "هتقول مين خد كام، والتطبيق يحوّل كلامك لجدول. " +
                    "الصوت نفسه مش بيتحفظ ولا بيتبعت لأي مكان من التطبيق."
            )
            .setPositiveButton("موافق، اطلب الإذن") { _, _ ->
                requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
            }
            .setNegativeButton("مش دلوقتي", null)
            .show()
    }

    private fun startVoice(production: Boolean) {
        RecordFlow.markOrigin(this, RecordFlow.ORIGIN_HOME)
        startActivity(
            Intent(this, VoiceActivity::class.java)
                .putExtra(VoiceActivity.EXTRA_PRODUCTION, production)
        )
        Ui.screenTransition(this)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_SEARCH_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startSearchListening()
            } else {
                showSearchStatus("⚠️ الميكروفون مقفول — اكتب الاسم في البحث")
                Vibe.error(this)
            }
            return
        }
        if (requestCode == REQUEST_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                Ui.snackbar(root, "تمام، الميكروفون جاهز 🎤")
                startVoice(pendingProductionMic)
            } else {
                Vibe.error(this)
                AlertDialog.Builder(this)
                    .setTitle("الميكروفون مقفول")
                    .setMessage(
                        "من غير إذن الميكروفون مش هنقدر نسجّل بالصوت من جوه التطبيق.\n\n" +
                            "تقدر تفتح الإذن من إعدادات الموبايل، أو تستخدم النوتة وتملي " +
                            "من ميكروفون الكيبورد، أو تضيف يدوي."
                    )
                    .setPositiveButton("افتح الإعدادات") { _, _ ->
                        startActivity(
                            Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.parse("package:$packageName")
                            )
                        )
                    }
                    .setNeutralButton("استخدم النوتة") { _, _ ->
                        startActivity(Intent(this, NoteActivity::class.java))
                    }
                    .setNegativeButton("إلغاء", null)
                    .show()
            }
        }
    }

    // ---------- ملخص وتصدير ----------

    private fun showPersonSummary() {
        val rows = currentRows()
        if (rows.isEmpty()) {
            Ui.snackbar(root, "مفيش عمليات هنا")
            return
        }
        val summary = PersonSummary.summaryTotals(rows)
        val hidden = PrivacySettings.hideAmounts(this)
        val message = buildString {
            for (person in summary) {
                appendLine(
                    "${person.name}: مصاريف ${MoneyMask.moneyWithCurrency(person.total, hidden)}" +
                        " (${person.count} مرة)"
                )
            }
            appendLine("——————————")
            appendLine("الإجمالي الكلي: ${MoneyMask.moneyWithCurrency(rows.sumOf { it.amount }, hidden)}")
            val prod = if (searchQuery.isBlank()) {
                ProductionMath.onDay(db.allProduction(), System.currentTimeMillis())
            } else db.allProduction()
            append(
                ProductionMath.lineText(
                    prod, MachineSettings.divisor(this@MainActivity), "إنتاج الفترة"
                )
            )
        }
        AlertDialog.Builder(this)
            .setTitle("ملخص كل شخص — ${currentLabel()}")
            .setMessage(message)
            .setPositiveButton("تمام", null)
            .show()
    }

    private fun showExportDialog() {
        Ui.shareFormatDialog(
            this, "تصدير — ${currentLabel()}",
            onText = { exportText() },
            onWord = { exportWord() },
            onPdf = { exportPdf() }
        )
    }

    /** مشاركة جدول يوم واحد من أيقونة المشاركة في بطاقته. */
    private fun shareDay(table: DayTable) {
        val label = "يوم ${Format.dayLabel(table.dayStart)}"
        val options = arrayOf("نص واتساب", "ملف Word", "ملف PDF")
        AlertDialog.Builder(this)
            .setTitle("مشاركة كشف $label")
            .setItems(options) { _, which ->
                val now = System.currentTimeMillis()
                val prod = ProductionMath.onDay(db.allProduction(), table.dayStart)
                when (which) {
                    0 -> shareText(label, table.entries, now, prod, "إنتاج اليوم")
                    1 -> shareWord(label, table.entries, now, prod, "إنتاج اليوم")
                    2 -> sharePdf(label, table.entries, now, prod, "إنتاج اليوم")
                }
            }
            .setNegativeButton("إلغاء", null)
            .show()
    }

    private fun currentExportRows(): List<Entry>? = currentRows()

    private fun currentProduction(): Pair<List<ProductionEntry>, String> =
        if (searchQuery.isBlank()) {
            ProductionMath.onDay(db.allProduction(), System.currentTimeMillis()) to "إنتاج اليوم"
        } else {
            db.allProduction() to "إنتاج كل الفترات"
        }

    private fun exportText() {
        val rows = currentExportRows() ?: return
        val (prod, prodLabel) = currentProduction()
        shareText(currentLabel(), rows, System.currentTimeMillis(), prod, prodLabel)
    }

    private fun shareText(
        label: String, rows: List<Entry>, now: Long,
        prod: List<ProductionEntry>, prodLabel: String
    ) {
        val text = TextShareFormatter.format(
            ReportSettings.load(this), label, now, rows,
            productionEntries = prod, divisor = MachineSettings.divisor(this),
            productionLabel = prodLabel
        )
        DownloadsSync.saveTextCopy(this, "كشف-مصاريف-${Format.fileDate(now)}.txt", text)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف")
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "إرسال الكشف كنص (واتساب)"))
    }

    private fun exportWord() {
        val rows = currentExportRows() ?: return
        val (prod, prodLabel) = currentProduction()
        shareWord(currentLabel(), rows, System.currentTimeMillis(), prod, prodLabel)
    }

    private fun shareWord(
        label: String, rows: List<Entry>, now: Long,
        prod: List<ProductionEntry>, prodLabel: String
    ) {
        try {
            val bytes = DocxExporter.build(
                label, now, rows, ReportSettings.load(this),
                productionEntries = prod, divisor = MachineSettings.divisor(this),
                productionLabel = prodLabel
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-مصاريف-${Format.fileDate(now)}.docx", bytes
            )
            shareFile(
                uri,
                "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
                "مشاركة كشف المصاريف (Word)"
            )
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    private fun exportPdf() {
        val rows = currentExportRows() ?: return
        val (prod, prodLabel) = currentProduction()
        sharePdf(currentLabel(), rows, System.currentTimeMillis(), prod, prodLabel)
    }

    private fun sharePdf(
        label: String, rows: List<Entry>, now: Long,
        prod: List<ProductionEntry>, prodLabel: String
    ) {
        try {
            val bytes = PdfExporter.build(
                label, now, rows, ReportSettings.load(this),
                productionEntries = prod, divisor = MachineSettings.divisor(this),
                productionLabel = prodLabel
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-مصاريف-${Format.fileDate(now)}.pdf", bytes
            )
            shareFile(uri, "application/pdf", "مشاركة كشف المصاريف (PDF)")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف PDF: ${e.message}")
        }
    }

    private fun shareFile(uri: Uri, mime: String, title: String) {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, "كشف مصاريف")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        startActivity(Intent.createChooser(intent, title))
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_EDIT) {
            refresh()
            if (resultCode == RESULT_OK && data != null &&
                data.hasExtra(EditEntryActivity.EXTRA_DELETED_ID)
            ) {
                val deleted = Entry(
                    id = data.getLongExtra(EditEntryActivity.EXTRA_DELETED_ID, 0),
                    name = data.getStringExtra(EditEntryActivity.EXTRA_DELETED_NAME) ?: "",
                    amount = data.getLongExtra(EditEntryActivity.EXTRA_DELETED_AMOUNT, 0),
                    timestamp = data.getLongExtra(EditEntryActivity.EXTRA_DELETED_TS, 0),
                    note = data.getStringExtra(EditEntryActivity.EXTRA_DELETED_NOTE) ?: "",
                    production = data.getLongExtra(
                        EditEntryActivity.EXTRA_DELETED_PRODUCTION, 0
                    )
                )
                deletedEntry = deleted
                Ui.snackbar(
                    root,
                    "اتحذف: ${deleted.name} — ${MoneyMask.moneyWithCurrency(deleted.amount, PrivacySettings.hideAmounts(this))}",
                    actionLabel = "تراجع",
                    onAction = {
                        deletedEntry?.let {
                            db.insert(it, keepId = true)
                            deletedEntry = null
                            refresh()
                        }
                    }
                )
            }
        }
    }

    // ---------- جداول الأيام (جوه تمرير الصفحة، والتنقل ثابت تحت) ----------

    /** رئيسية مختصرة: ناس متكررة، آخر عمليات، حالة الإرسال والنسخة. */
    private fun rebuildHomeSections() {
        if (!::homeSections.isInitialized) return
        homeSections.removeAllViews()
        val p = Ui.p
        val hidden = PrivacySettings.hideAmounts(this)

        // ناس متكررة — دوسة الاسم تسجيل سريع
        val frequent = db.distinctNames().take(6)
        if (frequent.isNotEmpty()) {
            homeSections.addView(
                Ui.text(this, "⚡ تسجيل سريع — دوس الاسم", 17f, bold = true, color = p.primary),
                Ui.matchWrap(topMarginDp = 6, context = this)
            )
            var row: LinearLayout? = null
            frequent.forEachIndexed { index, name ->
                if (index % 3 == 0) {
                    row = LinearLayout(this).apply {
                        orientation = LinearLayout.HORIZONTAL
                        layoutDirection = Lang.direction(context)
                    }
                    homeSections.addView(row, Ui.matchWrap(topMarginDp = 8, context = this))
                }
                val chip = Ui.chip(this, name, false).apply {
                    minHeight = Ui.dp(context, 56)
                    contentDescription = "تسجيل سريع لـ $name"
                    setOnClickListener { quickRecord(name) }
                }
                row?.addView(chip, Ui.weightWrap(1f).apply {
                    marginEnd = Ui.dp(this@MainActivity, 8)
                })
            }
        }

        // آخر عمليات مختلطة مصاريف + إنتاج
        data class Latest(val ts: Long, val text: String)
        val latest = (
            db.all().map {
                Latest(
                    it.timestamp,
                    "💰 ${it.name} — " +
                        MoneyMask.moneyWithCurrency(it.amount, hidden)
                )
            } + db.allProduction().map {
                Latest(
                    it.timestamp,
                    "🏭 ${it.machine}" +
                        (if (it.color.isBlank()) "" else " ${it.color}") +
                        " — " + ProductionMath.summaryText(
                            it.kg, MachineSettings.divisor(this)
                        )
                )
            }
            ).sortedByDescending { it.ts }.take(5)
        if (latest.isNotEmpty()) {
            val card = Ui.card(this)
            card.addView(Ui.sectionTitle(this, "🕐 آخر عمليات"))
            for (item in latest) {
                val line = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    layoutDirection = Lang.direction(context)
                    gravity = Gravity.CENTER_VERTICAL
                }
                line.addView(
                    Ui.text(this, item.text, 17f), Ui.weightWrap(1f)
                )
                line.addView(
                    Ui.text(
                        this,
                        "${Format.date(item.ts)} ${Format.time(item.ts)}",
                        14f, color = p.onSurfaceVariant
                    )
                )
                card.addView(line, Ui.matchWrap(topMarginDp = 8, context = this))
            }
            val openDay = Ui.textButton(this, "جدول النهاردة كامل ‹", 16f).apply {
                setOnClickListener {
                    startActivity(
                        Intent(this@MainActivity, DayActivity::class.java)
                            .putExtra(DayActivity.EXTRA_DAY, System.currentTimeMillis())
                    )
                    Ui.screenTransition(this@MainActivity)
                }
            }
            card.addView(openDay, Ui.matchWrap(topMarginDp = 8, context = this))
            homeSections.addView(card, Ui.matchWrap(topMarginDp = 14, context = this))
        } else {
            homeSections.addView(
                Ui.text(
                    this,
                    "مفيش عمليات لسه — دوس «سجّل مصاريف» وقول مثلاً: أحمد عادل خد خمسمية جنيه",
                    17f, color = p.onSurfaceVariant, gravity = Gravity.CENTER
                ),
                Ui.matchWrap(topMarginDp = 14, context = this)
            )
        }

        // سطر حالة صغير: Telegram + آخر نسخة احتياطية
        val tgText = if (TelegramSettings.enabled(this) &&
            TelegramSettings.hasToken(this)
        ) {
            val hour = TelegramSettings.sendHour(this)
            val minute = TelegramSettings.sendMinute(this)
            "📨 Telegram: الكشف الجاي ${String.format("%02d:%02d", hour, minute)}"
        } else {
            "📨 Telegram: مش مفعّل"
        }
        val lastBackup = getSharedPreferences("hero_ledger", MODE_PRIVATE)
            .getLong("last_backup_at", 0L)
        val backupText = if (lastBackup > 0) {
            "💾 آخر نسخة: ${Format.date(lastBackup)}"
        } else {
            "💾 لسه مفيش نسخة احتياطية"
        }
        val statusRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val tgButton = Ui.outlinedButton(this, tgText, 14f).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "تيليجرام — دوس للإرسال أو الإعداد"
            setOnClickListener { onTelegramStatusClicked() }
        }
        val backupButton = Ui.outlinedButton(this, backupText, 14f).apply {
            minHeight = Ui.dp(context, 52)
            contentDescription = "آخر نسخة احتياطية — دوس لعمل نسخة دلوقتي"
            setOnClickListener { createBackupNow() }
        }
        statusRow.addView(tgButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@MainActivity, 8)
        })
        statusRow.addView(backupButton, Ui.weightWrap(1f))
        homeSections.addView(statusRow, Ui.matchWrap(topMarginDp = 12, context = this))
    }

    /** دوسة تيليجرام: إرسال كشف النهاردة دلوقتي أو فتح الإعداد. */
    private fun onTelegramStatusClicked() {
        val configured = TelegramSettings.hasToken(this) &&
            TelegramSettings.chatId(this) != 0L
        if (!configured) {
            startActivity(Intent(this, TelegramSettingsActivity::class.java))
            Ui.screenTransition(this)
            Ui.snackbar(root, "ظبط تيليجرام من هنا الأول")
            return
        }
        AlertDialog.Builder(this)
            .setTitle("📨 إرسال كشف النهاردة دلوقتي؟")
            .setMessage("هنبعت مصاريف وإنتاج النهاردة مع بعض على تيليجرام (نص + Word).")
            .setPositiveButton("ابعت دلوقتي") { _, _ ->
                Ui.snackbar(root, "⏳ بنبعت كشف النهاردة…")
                Thread {
                    val status = try {
                        AutoSender.sendTodayNow(this)
                    } catch (e: Exception) {
                        "الإرسال فشل: ${e.message}"
                    }
                    runOnUiThread {
                        Ui.snackbar(root, status)
                        refresh()
                    }
                }.start()
            }
            .setNegativeButton("لأ", null)
            .show()
    }

    /** دوسة النسخة الاحتياطية: نسخة دلوقتي في المجلد + مشاركة. */
    private fun createBackupNow() {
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
            DownloadsSync.saveBackup(this, backupBytes)
            val uri = ExportProvider.writeExport(
                this, DownloadsFiles.BACKUP_FILE, backupBytes
            )
            getSharedPreferences("hero_ledger", MODE_PRIVATE).edit()
                .putLong("last_backup_at", System.currentTimeMillis()).apply()
            Vibe.success(this)
            refresh()
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/json"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "نسخة احتياطية Hero دفتر")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة النسخة الاحتياطية"))
            Ui.snackbar(root, "✅ اتعملت نسخة احتياطية دلوقتي")
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في النسخة الاحتياطية: ${e.message}")
        }
    }

    /** تسجيل سريع لشخص متكرر: مبلغ على طول أو صوت. */
    private fun quickRecord(name: String) {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
        }
        val amountInput = Ui.input(this, "المبلغ بالجنيه", 24f).apply {
            inputType = android.text.InputType.TYPE_CLASS_NUMBER
            gravity = Gravity.CENTER
            minHeight = Ui.dp(context, 64)
        }
        container.addView(amountInput, Ui.matchWrap(context = this))
        val dialog = AlertDialog.Builder(this)
            .setTitle("⚡ $name خد كام؟")
            .setView(container)
            .setPositiveButton("احفظ") { _, _ ->
                val amount = amountInput.text.toString().trim().toLongOrNull()
                if (amount == null || amount < 0) {
                    Vibe.error(this)
                    Ui.snackbar(root, "اكتب مبلغ صفر أو أكتر")
                } else {
                    db.insert(
                        Entry(
                            name = name, amount = amount,
                            timestamp = System.currentTimeMillis()
                        )
                    )
                    Vibe.success(this)
                    refresh()
                    Ui.snackbar(
                        root,
                        "اتحفظ: $name — ${Format.moneyWithCurrency(amount)} ✅"
                    )
                }
            }
            .setNeutralButton("🎤 بالصوت") { _, _ -> onMicClicked() }
            .setNegativeButton("إلغاء", null)
            .create()
        dialog.show()
        amountInput.requestFocus()
    }

    private fun rebuildTables() {
        tablesContainer.removeAllViews()
        tableViews.clear()
        val hidden = PrivacySettings.hideAmounts(this)
        dayTables.forEachIndexed { index, table ->
            val now = System.currentTimeMillis()
            val title = when {
                Format.sameDay(table.dayStart, now) ->
                    "النهاردة — ${Format.dayLabel(table.dayStart)}"
                Format.sameDay(table.dayStart, now - 24L * 60 * 60 * 1000) ->
                    "امبارح — ${Format.dayLabel(table.dayStart)}"
                else -> Format.dayLabel(table.dayStart)
            }
            val card = TableUi.tableCard(
                this,
                title = title,
                subtitle = "${table.entries.size} عملية • دوس الاسم لصفحته، واسحب سطر للتعديل أو الحذف",
                entries = table.entries,
                totalLabel = "إجمالي اليوم",
                searchQuery = searchQuery,
                newEntryIds = newEntryIds,
                hideAmounts = hidden,
                onShare = { shareDay(table) },
                onRowClick = { editEntry(it) },
                onSwipeEdit = { editEntry(it) },
                onSwipeDelete = { deleteWithUndo(it) },
                onNameClick = { entry ->
                    startActivity(
                        Intent(this, PersonActivity::class.java)
                            .putExtra(PersonActivity.EXTRA_NAME, entry.name)
                    )
                    Ui.screenTransition(this)
                }
            )
            val wrapper = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, Ui.dp(context, 6), 0, Ui.dp(context, 6))
            }
            wrapper.addView(card, Ui.matchWrap(context = this))
            tablesContainer.addView(wrapper, Ui.matchWrap(context = this))
            tableViews.add(wrapper)
            Vibe.fadeSlideIn(wrapper, (index * 50L).coerceAtMost(250L))
        }
    }


    // ---------- مايك البحث: سؤال حساب أو اسم للفلترة ----------

    private fun showSearchStatus(message: String?) {
        if (!::searchStatusText.isInitialized) return
        if (message.isNullOrBlank()) {
            searchStatusText.visibility = View.GONE
            searchStatusText.text = ""
        } else {
            searchStatusText.visibility = View.VISIBLE
            searchStatusText.text = message
        }
    }

    private fun onSearchMicClicked() {
        if (searchListening) {
            stopSearchListening()
            showSearchStatus("وقّفنا السماع")
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            AlertDialog.Builder(this)
                .setTitle("إذن الميكروفون")
                .setMessage(
                    "عشان تبحث أو تسأل بالصوت من شريط البحث، التطبيق محتاج إذن الميكروفون."
                )
                .setPositiveButton("موافق، اطلب الإذن") { _, _ ->
                    requestPermissions(
                        arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_SEARCH_MIC
                    )
                }
                .setNegativeButton("مش دلوقتي", null)
                .show()
            return
        }
        startSearchListening()
    }

    private fun startSearchListening() {
        if (!searchSession.isAvailable()) {
            showSearchStatus("⚠️ الموبايل مفيهوش خدمة تحويل صوت — اكتب الاسم")
            return
        }
        try {
            searchSession.create()
            searchSession.start()
            searchListening = true
            searchMicButton.text = "⏹ وقّف"
            searchMicButton.contentDescription = "وقّف السماع"
            showSearchStatus("🎧 بسمعك… قول اسم أو اسأل: حساب فلان النهاردة كام؟")
        } catch (_: Exception) {
            searchListening = false
            searchMicButton.text = "🎤 اسأل"
            showSearchStatus("⚠️ مش قادر أشغّل الميكروفون — اكتب الاسم")
        }
    }

    private fun restartSearchAfterFallback(message: String) {
        showSearchStatus(message)
        handler.postDelayed({
            try {
                searchSession.start()
                searchListening = true
                searchMicButton.text = "⏹ وقّف"
                showSearchStatus("🎧 بسمعك… قول اسم أو اسأل")
            } catch (_: Exception) {
                searchListening = false
                searchMicButton.text = "🎤 اسأل"
                showSearchStatus("⚠️ مش قادر أشغّل الميكروفون — اكتب الاسم")
            }
        }, 450)
    }

    private fun stopSearchListening() {
        searchListening = false
        if (::searchMicButton.isInitialized) {
            searchMicButton.text = "🎤 اسأل"
            searchMicButton.contentDescription = "ابحث أو اسأل بالصوت"
        }
        searchSession.stop()
    }

    override fun onReadyForSpeech(params: Bundle?) {
        showSearchStatus("🎧 بسمعك… قول اسم أو اسأل")
    }

    override fun onBeginningOfSpeech() {
        showSearchStatus("🎧 بسمعك… كمّل")
    }

    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}

    override fun onError(error: Int) {
        val wasListening = searchListening
        searchListening = false
        if (::searchMicButton.isInitialized) searchMicButton.text = "🎤 اسأل"
        if (!wasListening) return
        when (searchSession.applyFallback(error)) {
            VoiceFallback.Action.FALLBACK_TO_DEFAULT -> {
                restartSearchAfterFallback("…بجرّب خدمة صوت الموبايل اللي فيها عربي")
                return
            }
            VoiceFallback.Action.RETRY_GENERIC_ARABIC -> {
                restartSearchAfterFallback("…بجرّب العربي العام")
                return
            }
            else -> Unit
        }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (searchNoMatchRetries < 2) {
                    searchNoMatchRetries++
                    showSearchStatus("🎧 ما سمعتش كويس… قول تاني")
                    handler.postDelayed({ if (!searchListening) startSearchListening() }, 400)
                } else {
                    searchNoMatchRetries = 0
                    showSearchStatus("⚠️ ما قدرتش أسمع — جرّب تاني أو اكتب الاسم")
                }
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                showSearchStatus("⚠️ خدمة الصوت محتاجة إنترنت غالباً — اكتب الاسم أو شغّل النت")
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                showSearchStatus("⚠️ إذن الميكروفون مش مفعّل — اكتب الاسم")
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                showSearchStatus("⚠️ العربي مش متاح في أي خدمة صوت على الموبايل — اكتب الاسم")
            else ->
                showSearchStatus("⚠️ خدمة الصوت وقفت — جرّب تاني أو اكتب الاسم")
        }
    }

    override fun onResults(results: Bundle?) {
        searchListening = false
        searchNoMatchRetries = 0
        if (::searchMicButton.isInitialized) searchMicButton.text = "🎤 اسأل"
        val transcript = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (transcript.isEmpty()) {
            showSearchStatus("⚠️ ما سمعتش حاجة — جرّب تاني أو اكتب الاسم")
            return
        }
        val result = SearchVoice.classify(transcript)
        when (result.kind) {
            SearchVoice.Kind.QUESTION -> {
                showSearchStatus("سمعتك: «$transcript» — بفتح الإجابة")
                startActivity(
                    Intent(this, AskActivity::class.java)
                        .putExtra(AskActivity.EXTRA_QUESTION, result.text)
                )
                Ui.screenTransition(this)
            }
            SearchVoice.Kind.NAME -> {
                showSearchStatus("بحث عن: «${result.text}»")
                searchInput.setText(result.text)
                searchInput.setSelection(searchInput.text.length)
            }
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (partial.isNotEmpty()) showSearchStatus("🎧 …$partial")
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        private const val REQUEST_MIC = 101
        private const val REQUEST_EDIT = 102
        private const val REQUEST_SEARCH_MIC = 103
    }
}
