package com.hero.ledger

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout

/**
 * إملاء صوتي مستمر: يقول كل الأسماء ورا بعض، والتطبيق يفضل يسمع
 * ويجمع الكلام لحد ما يدوس «خلصت». كل حالة ليها رد فعل ظاهر على الشاشة —
 * مفيش فشل صامت أبداً.
 */
class VoiceActivity : Activity(), RecognitionListener {

    private lateinit var statusText: TextView
    private lateinit var transcriptText: TextView
    private lateinit var partialText: TextView
    private lateinit var levelBar: ProgressBar
    private lateinit var micIndicator: TextView
    private lateinit var stopButton: Button
    private lateinit var retryButton: Button
    private lateinit var alternativesRow: LinearLayout
    private var readyWatchdog: Runnable? = null
    private lateinit var engineNote: TextView
    private lateinit var pulseRings: PulseRingsView
    private lateinit var root: FrameLayout

    // نفس جلسة التعرف المشتركة مع «اسأل عن حساب» — إعداد واحد ورجوع واحد
    private val session = RecognizerSession(this, this, "تسجيل مصاريف")
    private val usingOnDevice: Boolean get() = session.usingOnDevice
    private val fellBackToDefault: Boolean get() = session.fellBackToDefault
    private var productionMode = false
    private var recordDateMillis: Long = System.currentTimeMillis()
    private lateinit var dateSelector: DateSelectorView
    private var sessionActive = false
    private var modelRecorder: ModelRecorder? = null
    private lateinit var modelButton: Button
    private lateinit var modelProgress: ProgressBar
    private lateinit var modelStatusText: TextView
    private lateinit var cancelDownloadButton: Button
    private var modelDownloadListener: ((VoiceModel.DownloadState) -> Unit)? = null
    private var listeningNow = false
    private var consecutiveHardErrors = 0
    private val segments = mutableListOf<String>()
    private var currentPartial: String = ""
    private val handler = Handler(Looper.getMainLooper())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        window.decorView.layoutDirection = Lang.direction(this)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        productionMode = intent.getBooleanExtra(EXTRA_PRODUCTION, false)
        intent.getStringExtra(RecordFlow.EXTRA_ORIGIN)?.let {
            RecordFlow.markOrigin(this, it)
        }
        recordDateMillis = intent.getLongExtra(
            EXTRA_DATE, System.currentTimeMillis()
        )
        setContentView(buildLayout())
        // مسودة صوت محفوظة من مرة فاتت؟ اعرض استرجاعها بوضوح
        val draft = getSharedPreferences(NoteActivity.PREFS, MODE_PRIVATE)
            .getString(KEY_VOICE_DRAFT, "") ?: ""
        if (draft.isNotBlank()) {
            statusText.text = "فيه كلام محفوظ من مرة فاتت (مسودة)"
            android.app.AlertDialog.Builder(this)
                .setTitle("مسودة صوت محفوظة")
                .setMessage("فيه كلام اتسجل قبل كده ولسه ما اتحفظش في الجدول:\n\n$draft\n\nتسترجعه وتكمل عليه؟")
                .setPositiveButton("استرجعه") { _, _ ->
                    segments.clear()
                    segments.add(draft)
                    updateTranscriptView()
                    statusText.text = "✅ استرجعنا المسودة — كمّل كلام أو دوس «خلصت»"
                    startSession()
                }
                .setNegativeButton("تجاهله وابدأ جديد") { _, _ ->
                    clearDraft(this)
                    startSession()
                }
                .setCancelable(false)
                .show()
        } else {
            startSession()
        }
    }

    private fun saveDraft() {
        val text = segments.joinToString(" ").trim()
        getSharedPreferences(NoteActivity.PREFS, MODE_PRIVATE).edit()
            .putString(KEY_VOICE_DRAFT, text)
            .apply()
    }

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L

    /**
     * دوسة في مكان فاضي تفتح النوتة والكيبورد طالع على طول، عشان
     * يملي بمايك الكيبورد فوراً لو صوت التطبيق/الموديل مش شغال.
     * الأزرار والعناصر القابلة للدوس بتاخد دوستها عادي من غير تعارض.
     */
    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX; downY = ev.rawY; downTime = ev.eventTime
            }
            MotionEvent.ACTION_UP -> {
                val moved = kotlin.math.hypot(ev.rawX - downX, ev.rawY - downY)
                val slop = android.view.ViewConfiguration.get(this).scaledTouchSlop
                if (moved < slop && ev.eventTime - downTime < 400 &&
                    ::root.isInitialized &&
                    !hasClickableAt(root, ev.rawX.toInt(), ev.rawY.toInt())
                ) {
                    openNote()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    private fun hasClickableAt(view: View, x: Int, y: Int): Boolean {
        if (view.visibility != View.VISIBLE) return false
        val rect = android.graphics.Rect()
        if (!view.getGlobalVisibleRect(rect) || !rect.contains(x, y)) return false
        if (view is android.view.ViewGroup) {
            for (i in view.childCount - 1 downTo 0) {
                if (hasClickableAt(view.getChildAt(i), x, y)) return true
            }
        }
        return view.isClickable || view.isLongClickable
    }

    private fun openNote() {
        sessionActive = false
        session.stop()
        modelRecorder?.stop()
        startActivity(
            Intent(this, NoteActivity::class.java)
                .putExtra(NoteActivity.EXTRA_PRODUCTION, productionMode)
                .putExtra(NoteActivity.EXTRA_DATE, recordDateMillis)
        )
        finish()
    }

    override fun onDestroy() {
        modelDownloadListener?.let { VoiceModel.removeDownloadListener(it) }
        sessionActive = false
        modelRecorder?.stop()
        pulseRings.stop()
        handler.removeCallbacksAndMessages(null)
        session.destroy()
        super.onDestroy()
    }

    private fun buildLayout(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 14))
        }

        column.addView(
            Ui.topAppBar(
                this,
                if (productionMode) "🏭 سجّل إنتاج" else "🎤 سجّل مصاريف"
            )
        )
        // تبديل مباشر مصاريف ⇄ إنتاج من غير ما يخرج ويلف
        val modeRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val expensesChip = Ui.chip(this, "💰 مصاريف", !productionMode).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "وضع تسجيل المصاريف"
            setOnClickListener { switchMode(false) }
        }
        val productionChip = Ui.chip(this, "🏭 إنتاج", productionMode).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "وضع تسجيل الإنتاج"
            setOnClickListener { switchMode(true) }
        }
        modeRow.addView(expensesChip, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@VoiceActivity, 8)
        })
        modeRow.addView(productionChip, Ui.weightWrap(1f))
        column.addView(modeRow, Ui.matchWrap(topMarginDp = 4, context = this))
        column.addView(Ui.spacer(this, 10))
        dateSelector = DateSelectorView(this, recordDateMillis) { millis ->
            recordDateMillis = millis
        }
        column.addView(dateSelector, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        column.addView(
            Ui.text(
                this,
                if (productionMode) {
                    "قول كل مكنة عملت كام كيلو ورا بعض، الوزن حر زي ما هو، مثلاً:\n" +
                        "مكنة واحد تمنمية كيلو، مكنة اتنين سبعمية وخمسين\n" +
                        "🎤 قول «حوّل لجدول» لما تخلص، أو «احفظ» للحفظ على طول"
                } else {
                    "قول كل واحد خد كام ورا بعض، مثلاً:\n" +
                        "أحمد عادل خد خمسمية جنيه، محمد مصطفى خد خمسمية، فلان خد ألف\n" +
                        "🎤 قول «حوّل لجدول» لما تخلص، أو «احفظ» للحفظ على طول"
                },
                18f, color = Ui.MUTED
            )
        )
        column.addView(Ui.spacer(this, 16))

        val micStage = FrameLayout(this)
        pulseRings = PulseRingsView(this).apply { ringColor = Ui.p.primary }
        micStage.addView(
            pulseRings,
            FrameLayout.LayoutParams(Ui.dp(this, 190), Ui.dp(this, 190), Gravity.CENTER)
        )
        micIndicator = Ui.text(this, "🎙️", 64f, gravity = Gravity.CENTER).apply {
            background = Ui.rounded(Ui.p.primaryContainer, 60, context)
            setPadding(Ui.dp(context, 26), Ui.dp(context, 22), Ui.dp(context, 26), Ui.dp(context, 22))
        }
        micStage.addView(
            micIndicator,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT,
                FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER
            )
        )
        column.addView(micStage, Ui.matchWrap(context = this))

        statusText = Ui.text(this, "بنجهّز الميكروفون…", 22f, bold = true, gravity = Gravity.CENTER)
        column.addView(statusText, Ui.matchWrap(topMarginDp = 8, context = this))

        levelBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            progress = 0
        }
        column.addView(levelBar, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(Ui.spacer(this, 14))

        val transcriptCard = Ui.card(this)
        transcriptCard.addView(
            Ui.text(
                this, "الكلام اللي سمعناه (دوس عليه لو عاوز تعدّله):",
                15f, bold = true, color = Ui.MUTED
            )
        )
        transcriptCard.isClickable = true
        transcriptCard.isFocusable = true
        transcriptCard.contentDescription = "تعديل الكلام اللي سمعناه"
        transcriptCard.setOnClickListener { editTranscript() }
        transcriptText = Ui.text(this, "لسه ما سمعناش حاجة… ابدأ اتكلم", 22f)
        transcriptCard.addView(transcriptText)
        partialText = Ui.text(this, "", 19f, color = Ui.MUTED)
        transcriptCard.addView(partialText)
        column.addView(transcriptCard, Ui.matchWrap(context = this))
        // تعديل لو غلط في الكلام: عدّل النص، امسح آخر جملة، أو كمّل إملاء
        val editRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val editButton = Ui.tonalButton(this, "✏️ عدّل الكلام", 17f).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "تعديل الكلام المسموع قبل الحفظ"
            setOnClickListener { editTranscript() }
        }
        editRow.addView(editButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@VoiceActivity, 8)
        })
        val undoPhraseButton = Ui.tonalButton(this, "↩️ امسح آخر جملة", 17f).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "مسح آخر جملة اتقالت"
            setOnClickListener { deleteLastPhrase() }
        }
        editRow.addView(undoPhraseButton, Ui.weightWrap(1f).apply {
            marginEnd = Ui.dp(this@VoiceActivity, 8)
        })
        val redictateButton = Ui.tonalButton(this, "🎤 كمّل إملاء", 17f).apply {
            minHeight = Ui.dp(context, 56)
            contentDescription = "إعادة الإملاء أو تكملته"
            setOnClickListener {
                consecutiveHardErrors = 0
                startSession()
            }
        }
        editRow.addView(redictateButton, Ui.weightWrap(1f))
        column.addView(editRow, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(Ui.spacer(this, 14))

        stopButton = Ui.primaryButton(this, "خلصت — حوّل لجدول", 25f).apply {
            minHeight = Ui.dp(context, 88)
            setOnClickListener { finishDictation() }
        }
        column.addView(stopButton, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        retryButton = Ui.secondaryButton(this, "حاول تاني", 19f).apply {
            visibility = View.GONE
            setOnClickListener {
                visibility = View.GONE
                consecutiveHardErrors = 0
                startSession()
            }
        }
        column.addView(retryButton, Ui.matchWrap(context = this))

        // بدائل شغالة على طول لو الموبايل ما فيهوش خدمة صوت (0.1.11)
        alternativesRow = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            visibility = View.GONE
        }
        val modelStatusCard = Ui.card(this, Ui.p.tertiaryContainer)
        modelStatusText = Ui.text(
            this, "", 18f, bold = true, color = Ui.p.onTertiaryContainer
        )
        modelStatusCard.addView(modelStatusText)
        alternativesRow.addView(modelStatusCard, Ui.matchWrap(context = this))
        modelButton = Ui.primaryButton(
            this, "⬇️ نزّل موديل الصوت المصري مرة واحدة واشتغل من غير جوجل", 19f
        ).apply {
            minHeight = Ui.dp(context, 72)
            contentDescription = "تنزيل موديل الصوت المصري مرة واحدة"
            setOnClickListener { downloadModelAndStart() }
        }
        alternativesRow.addView(modelButton, Ui.matchWrap(context = this))
        val importModelButton = Ui.filledButton(
            this, "📂 استيراد موديل من الجهاز", 19f
        ).apply {
            minHeight = Ui.dp(context, 72)
            contentDescription = "استيراد موديل صوت محمّل على الجهاز من غير نت"
            setOnClickListener { pickModelFile() }
        }
        alternativesRow.addView(
            importModelButton, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        modelProgress = ProgressBar(
            this, null, android.R.attr.progressBarStyleHorizontal
        ).apply { max = 100; progress = 0; visibility = View.GONE }
        alternativesRow.addView(
            modelProgress, Ui.matchWrap(topMarginDp = 8, context = this)
        )
        cancelDownloadButton = Ui.secondaryButton(this, "✕ إلغاء التنزيل", 17f).apply {
            minHeight = Ui.dp(context, 56)
            visibility = View.GONE
            setOnClickListener {
                VoiceModel.cancelDownload()
                statusText.text = "بنلغي التنزيل… اللي نزل محفوظ وهيكمّل من مكانه"
            }
        }
        alternativesRow.addView(
            cancelDownloadButton, Ui.matchWrap(topMarginDp = 8, context = this)
        )
        refreshModelUi()
        val downloadListener: (VoiceModel.DownloadState) -> Unit = { state ->
            runOnUiThread {
                refreshModelUi()
                when (state) {
                    is VoiceModel.DownloadState.Running ->
                        statusText.text =
                            "⬇️ بنزّل موديل الصوت… ${state.percent}٪ — " +
                                "تقدر تخرج والتنزيل هيكمّل"
                    is VoiceModel.DownloadState.Done ->
                        if (VoiceModel.activeModel(this) != null) {
                            statusText.text =
                                "✅ الموديل جاهز على الجهاز — دوس «جرّب الصوت دلوقتي»"
                        }
                    is VoiceModel.DownloadState.Failed ->
                        statusText.text = "⚠️ ${state.message}"
                    else -> Unit
                }
            }
        }
        modelDownloadListener = downloadListener
        VoiceModel.addDownloadListener(downloadListener)
        val altManualButton = Ui.tonalButton(this, "✍️ إضافة يدوية", 20f).apply {
            minHeight = Ui.dp(context, 64)
            contentDescription = "إضافة يدوية من غير صوت"
            setOnClickListener {
                sessionActive = false
                session.stop()
                if (productionMode) {
                    startActivity(
                        Intent(this@VoiceActivity, ProductionActivity::class.java)
                    )
                } else {
                    startActivity(
                        Intent(this@VoiceActivity, EditEntryActivity::class.java)
                            .putExtra(EditEntryActivity.EXTRA_DATE, recordDateMillis)
                    )
                }
                finish()
            }
        }
        alternativesRow.addView(
            altManualButton, Ui.matchWrap(topMarginDp = 10, context = this)
        )
        column.addView(alternativesRow, Ui.matchWrap(topMarginDp = 10, context = this))

        // مدخل نوتة واحد بس — الكتابة ومايك الكيبورد نفس الشاشة
        val noteButton = Ui.secondaryButton(this, "📝 نوتة (كتابة أو مايك الكيبورد)", 18f).apply {
            setOnClickListener {
                sessionActive = false
                session.stop()
                startActivity(
                    Intent(this@VoiceActivity, NoteActivity::class.java)
                        .putExtra(NoteActivity.EXTRA_PRODUCTION, productionMode)
                )
                finish()
            }
        }
        column.addView(noteButton, Ui.matchWrap(topMarginDp = 10, context = this))
        column.addView(
            Ui.text(
                this,
                "💡 دوس في مكان فاضي عشان الكيبورد يطلع وتملي بمايك الكيبورد على طول",
                15f, color = Ui.MUTED, gravity = Gravity.CENTER
            ),
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        column.addView(Ui.spacer(this, 10))

        val cancelButton = Ui.secondaryButton(this, "إلغاء والرجوع", 17f).apply {
            setOnClickListener { finish() }
        }
        column.addView(cancelButton, Ui.matchWrap(context = this))

        engineNote = Ui.text(this, "", 14f, color = Ui.MUTED, gravity = Gravity.CENTER)
        column.addView(engineNote, Ui.matchWrap(topMarginDp = 12, context = this))

        root = Ui.wrapRoot(this, Ui.scrollColumn(this, column))
        return root
    }

    /** تبديل الوضع في نفس الشاشة — الكلام غير المحفوظ ما يضيعش من غير تأكيد. */
    private fun switchMode(toProduction: Boolean) {
        if (toProduction == productionMode) return
        fun doSwitch() {
            sessionActive = false
            handler.removeCallbacksAndMessages(null)
            session.stop()
            clearDraft(this)
            startActivity(
                Intent(this, VoiceActivity::class.java)
                    .putExtra(EXTRA_PRODUCTION, toProduction)
                    .putExtra(EXTRA_DATE, recordDateMillis)
            )
            Ui.screenTransition(this)
            finish()
        }
        if (fullTranscript().isBlank()) {
            doSwitch()
        } else {
            android.app.AlertDialog.Builder(this)
                .setTitle("تبديل الوضع")
                .setMessage(
                    "فيه كلام لسه ما اتحفظش. التبديل هيبدأ تسجيل جديد " +
                        "والكلام ده هيتمسح. أكمل؟"
                )
                .setPositiveButton("بدّل وامسح") { _, _ -> doSwitch() }
                .setNegativeButton("خليك هنا", null)
                .show()
        }
    }

    // ---------- جلسة الاستماع ----------

    private fun startSession() {
        if (VoiceModel.engineChoice(this) == VoiceModel.ENGINE_KEYBOARD) {
            showHardError(
                "مصدر الصوت المختار: الكيبورد — افتح النوتة واملي بمايك الكيبورد أو اكتب"
            )
            return
        }
        val availability = session.availability()
        val googleOk = !VoiceAvailability.needsAlternatives(availability)
        if (VoiceModel.shouldUseModel(
                VoiceModel.engineChoice(this), googleOk, VoiceModel.isReady(this)
            )
        ) {
            startModelSession()
            return
        }
        if (!googleOk) {
            // مفيش خدمة صوت: رسالة واضحة وبدائل شغالة — مش دوسة ميتة
            showHardError(VoiceAvailability.message(availability))
            return
        }
        alternativesRow.visibility = View.GONE
        sessionActive = true
        pulseRings.start()
        retryButton.visibility = View.GONE
        createRecognizer()
        startListening()
    }

    private fun startModelSession() {
        alternativesRow.visibility = View.GONE
        retryButton.visibility = View.GONE
        sessionActive = true
        pulseRings.start()
        micIndicator.text = "🎙️"
        engineNote.text = "التسجيل بموديل الصوت على الموبايل نفسه — من غير جوجل ومن غير نت."
        modelRecorder?.stop()
        modelRecorder = ModelRecorder(
            this,
            onStatus = { statusText.text = it },
            onLevel = { level ->
                levelBar.progress = level
                pulseRings.setLevel(level / 100f)
            },
            onSegment = { text -> onHeardSegment(text) },
            onError = { message -> showHardError(message) }
        ).also { it.start() }
    }

    /** استيراد موديل محمّل على الجهاز أصلاً — مش لازم نت (0.1.12). */
    private fun pickModelFile() {
        val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE)
            type = "*/*"
        }
        try {
            startActivityForResult(intent, REQUEST_IMPORT_MODEL)
        } catch (e: Exception) {
            showHardError("مش قادر أفتح اختيار الملفات على الموبايل ده")
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_IMPORT_MODEL) return
        val uri = data?.data
        if (resultCode != RESULT_OK || uri == null) {
            if (resultCode == RESULT_OK) showHardError("ما اخترتش ملف موديل")
            return
        }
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
        modelButton.isEnabled = false
        modelProgress.visibility = View.VISIBLE
        statusText.text = "📂 بنستورد الموديل من الجهاز…"
        Thread {
            val result = try {
                val input = contentResolver.openInputStream(uri)
                    ?: throw IllegalStateException("الملف فاضي أو مش متاح")
                VoiceModel.importFromStream(this, input, displayName, sizeHint) { done, total ->
                    runOnUiThread {
                        if (total > 0) {
                            modelProgress.progress = (done * 100 / total).toInt()
                        }
                        statusText.text =
                            "📂 بنستورد الموديل… ${done / (1024 * 1024)} ميجا"
                    }
                }
            } catch (e: Exception) {
                VoiceModel.ImportResult.Failure(
                    "مش قادر أقرأ الملف: ${e.message ?: "غير متاح"}"
                )
            }
            runOnUiThread {
                modelButton.isEnabled = true
                modelProgress.visibility = View.GONE
                when (result) {
                    is VoiceModel.ImportResult.Success -> {
                        statusText.text =
                            "✅ اتستورد الموديل ${result.model.displayName} — هنبدأ نسمع بيه"
                        startModelSession()
                    }
                    is VoiceModel.ImportResult.Failure ->
                        showHardError(result.message)
                }
            }
        }.start()
    }

    /** حالة الموديل واضحة: جاهز بالاسم والحجم والتاريخ، أو مش موجود. */
    private fun refreshModelUi() {
        if (!::modelStatusText.isInitialized) return
        val model = VoiceModel.activeModel(this)
        val running: VoiceModel.DownloadState.Running? =
            VoiceModel.downloadState as? VoiceModel.DownloadState.Running
        modelStatusText.text = when {
            model != null ->
                "✅ الموديل جاهز على الجهاز\n${model.displayName} • " +
                    "${model.sizeMb} ميجا • " +
                    "${if (model.imported) "استيراد" else "تنزيل"}: " +
                    Format.dayLabel(model.file.lastModified())
            running != null ->
                "⬇️ بنزّل الموديل… ${running!!.percent}٪ " +
                    "(${running!!.doneBytes / (1024 * 1024)} من " +
                    "${running!!.totalBytes / (1024 * 1024)} ميجا)"
            else -> "⚠️ الموديل مش موجود على الجهاز"
        }
        modelButton.text = when {
            model != null -> "🎤 جرّب الصوت دلوقتي"
            running != null -> "⬇️ التنزيل شغال… ${running!!.percent}٪"
            else -> "⬇️ نزّل موديل الصوت المصري (252 ميجا) مرة واحدة"
        }
        modelButton.isEnabled = running == null
        modelProgress.visibility = if (running != null) View.VISIBLE else View.GONE
        if (running != null) modelProgress.progress = running!!.percent
        cancelDownloadButton.visibility =
            if (running != null) View.VISIBLE else View.GONE
    }

    private fun downloadModelAndStart() {
        if (VoiceModel.activeModel(this) != null) {
            // جاهز أصلاً — مفيش إعادة تنزيل، جرّب الصوت على طول
            refreshModelUi()
            startModelSession()
            return
        }
        if (VoiceModel.downloadState is VoiceModel.DownloadState.Running) {
            refreshModelUi()
            return
        }
        VoiceModel.startDownload(this, VoiceModel.RECOMMENDED)
        refreshModelUi()
    }

    private fun createRecognizer() {
        session.create()
        engineNote.text = if (usingOnDevice) {
            "التعرف على الصوت شغال على الموبايل نفسه — بدون إنترنت."
        } else {
            "خدمة التعرف على الصوت في الموبايل ممكن تحتاج إنترنت عشان تشتغل."
        }
    }

    private fun startListening() {
        if (!sessionActive || listeningNow) return
        try {
            statusText.text = VoiceAvailability.message(VoiceAvailability.State.READY)
            micIndicator.text = "🎙️"
            session.start()
            listeningNow = true
            armReadyWatchdog()
        } catch (e: Exception) {
            listeningNow = false
            showHardError("مش قادر أشغّل الميكروفون: ${e.message}\nجرب تاني أو استخدم النوتة.")
        }
    }

    /**
     * لو الخدمة ما ردتش بـ«جاهز» في ثواني، غالباً مفيش خدمة صوت شغالة
     * فعلياً على الموبايل — نعرض الرسالة والبدائل بدل سكوت ميت.
     */
    private fun armReadyWatchdog() {
        readyWatchdog?.let { handler.removeCallbacks(it) }
        val watchdog = Runnable {
            if (sessionActive && listeningNow &&
                segments.isEmpty() && currentPartial.isBlank()
            ) {
                showHardError(
                    VoiceAvailability.message(VoiceAvailability.State.NO_SERVICE)
                )
            }
        }
        readyWatchdog = watchdog
        handler.postDelayed(watchdog, 6000)
    }

    private fun disarmReadyWatchdog() {
        readyWatchdog?.let { handler.removeCallbacks(it) }
        readyWatchdog = null
    }

    private fun restartListening(delayMs: Long) {
        if (!sessionActive) return
        handler.postDelayed({ startListening() }, delayMs)
    }

    private fun fullTranscript(): String {
        val parts = segments.toMutableList()
        val partial = currentPartial.trim()
        if (partial.isNotEmpty() && (parts.isEmpty() || !parts.last().endsWith(partial))) {
            parts.add(partial)
        }
        return parts.joinToString(" ").trim()
    }

    private fun updateTranscriptView() {
        val text = segments.joinToString(" ").trim()
        transcriptText.text = if (text.isEmpty()) {
            "لسه ما سمعناش حاجة… ابدأ اتكلم"
        } else text
        partialText.text = if (currentPartial.isNotBlank()) "…$currentPartial" else ""
    }

    /** جملة مسموعة: أمر صوتي؟ يرجع true لو وقفنا وحوّلنا/حفظنا. */
    private fun onHeardSegment(text: String): Boolean {
        val detected = VoiceCommands.detect(text)
        if (detected.cleanText.isNotBlank()) {
            segments.add(detected.cleanText)
            saveDraft()
            updateTranscriptView()
        }
        return when (detected.command) {
            VoiceCommands.Command.CONVERT -> {
                statusText.text = "✅ حاضر — بنحوّل لجدول"
                finishDictation()
                true
            }
            VoiceCommands.Command.SAVE -> {
                statusText.text = "✅ حاضر — بنحفظ"
                saveDirectly()
                true
            }
            null -> false
        }
    }

    /** «احفظ» بالصوت: حفظ مباشر بتأكيد وتراجع؛ كلام مش مفهوم يروح مراجعة. */
    private fun saveDirectly() {
        val transcript = fullTranscript()
        if (transcript.isBlank()) { finishDictation(); return }
        val (phraseDate, cleanTranscript) =
            RecordDate.parseAnywhereYesterday(transcript)
        val batchDate = phraseDate ?: recordDateMillis
        val finalTranscript = cleanTranscript.ifBlank { transcript }
        val db = LedgerDb(this)
        if (productionMode) {
            val result = ProductionParser.parse(
                finalTranscript, MachineSettings.machines(this),
                MachineSettings.lastMachine(this),
                MachineSettings.divisor(this), MachineSettings.joniWeight(this)
            )
            if (result.entries.isEmpty() || result.leftovers.isNotEmpty()) {
                finishDictation(); return
            }
            sessionActive = false
            modelRecorder?.stop(); session.stop(); listeningNow = false
            val ids = result.entries.mapIndexed { idx, parsed ->
                db.insertProduction(
                    ProductionEntry(
                        machine = parsed.machine, kg = parsed.kg,
                        timestamp = batchDate + idx * 1000L, color = parsed.color
                    )
                )
            }
            VoiceActivity.clearDraft(this)
            Vibe.success(this)
            android.app.AlertDialog.Builder(this)
                .setTitle("اتحفظ ✅")
                .setMessage(
                    "اتحفظ الإنتاج: " + ProductionMath.summaryText(
                        result.entries.sumOf { it.kg },
                        MachineSettings.divisor(this),
                        MachineSettings.joniWeight(this)
                    )
                )
                .setPositiveButton("تمام") { _, _ -> finish() }
                .setNegativeButton("تراجع") { _, _ ->
                    ids.forEach { db.deleteProduction(it) }
                    Ui.snackbar(root, "اتلغى الحفظ")
                    finish()
                }
                .setCancelable(false)
                .show()
        } else {
            val result = TranscriptParser.parse(
                finalTranscript, knownNames = db.distinctNames()
            )
            if (result.entries.isEmpty() || result.leftovers.isNotEmpty() ||
                result.entries.any { it.name.isBlank() }
            ) {
                finishDictation(); return
            }
            sessionActive = false
            modelRecorder?.stop(); session.stop(); listeningNow = false
            val ids = result.entries.mapIndexed { idx, parsed ->
                db.insert(
                    Entry(
                        name = parsed.name, amount = parsed.amount,
                        timestamp = batchDate + idx * 1000L
                    )
                )
            }
            VoiceActivity.clearDraft(this)
            NoteActivity.clearDraft(this)
            Vibe.success(this)
            android.app.AlertDialog.Builder(this)
                .setTitle("اتحفظ ✅")
                .setMessage(
                    result.entries.joinToString("\n") {
                        "• ${it.name}: ${Format.moneyWithCurrency(it.amount)}"
                    }
                )
                .setPositiveButton("تمام") { _, _ -> finish() }
                .setNegativeButton("تراجع") { _, _ ->
                    ids.forEach { db.delete(it) }
                    Ui.snackbar(root, "اتلغى الحفظ")
                    finish()
                }
                .setCancelable(false)
                .show()
        }
    }

    /** إيقاف السماع مؤقتاً أثناء التعديل عشان الكلام ما يتلخبطش. */
    private fun pauseListening() {
        sessionActive = false
        session.stop()
        modelRecorder?.stop()
        listeningNow = false
    }

    /** تعديل النص المسموع قبل التحويل لجدول — الغلطة تتصلح في مكانها. */
    private fun editTranscript() {
        pauseListening()
        val current = fullTranscript()
        val input = Ui.input(this, "الكلام اللي سمعناه", 20f).apply {
            setText(current)
            setSelection(current.length)
            minLines = 4
            gravity = Gravity.TOP or Gravity.START
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setPadding(Ui.dp(context, 20), Ui.dp(context, 8), Ui.dp(context, 20), 0)
            addView(input)
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("✏️ عدّل الكلام")
            .setMessage(
                if (productionMode) {
                    "صلّح المكنة أو الوزن أو اللون، وبعدين كمّل إملاء أو حوّل لجدول"
                } else {
                    "صلّح الاسم أو المبلغ، وبعدين كمّل إملاء أو حوّل لجدول"
                }
            )
            .setView(wrap)
            .setPositiveButton("تمام، كده صح") { _, _ ->
                val edited = input.text.toString().trim()
                segments.clear()
                if (edited.isNotEmpty()) segments.add(edited)
                currentPartial = ""
                saveDraft()
                updateTranscriptView()
                statusText.text = "✏️ اتعدّل الكلام — دوس «🎤 كمّل إملاء» أو «خلصت»"
                Vibe.tick(this)
            }
            .setNegativeButton("إلغاء", null)
            .show()
        input.requestFocus()
    }

    /** مسح آخر جملة اتقالت بس، والباقي زي ما هو. */
    private fun deleteLastPhrase() {
        if (segments.isEmpty()) {
            Ui.snackbar(root, "مفيش جمل لسه عشان نمسح آخر واحدة")
            return
        }
        val removed = segments.removeAt(segments.lastIndex)
        saveDraft()
        updateTranscriptView()
        Vibe.delete(this)
        Ui.snackbar(
            root, "اتمسحت آخر جملة: «$removed»",
            actionLabel = "رجّعها",
            onAction = {
                segments.add(removed)
                saveDraft()
                updateTranscriptView()
            }
        )
    }

    private fun finishDictation() {
        val transcript = fullTranscript()
        if (transcript.isBlank()) {
            // رد فعل ظاهر — مش هنقفل على الفاضي
            statusText.text = "لسه ما سمعتش أي كلام"
            Vibe.error(this)
            Ui.snackbar(root, "لسه ما سمعتش حاجة. اتكلم الأول، أو دوس «املي من الكيبورد».")
            if (!sessionActive) {
                retryButton.visibility = View.VISIBLE
            }
            return
        }
        sessionActive = false
        handler.removeCallbacksAndMessages(null)
        modelRecorder?.stop()
        session.stop()
        listeningNow = false
        // «امبارح أحمد خد خمسمية» — التاريخ يبقى امبارح لوحده
        val (phraseDate, cleanTranscript) =
            RecordDate.parseAnywhereYesterday(transcript)
        val batchDate = phraseDate ?: recordDateMillis
        val finalTranscript = cleanTranscript.ifBlank { transcript }
        if (productionMode) {
            startActivity(
                Intent(this, ProductionReviewActivity::class.java)
                    .putExtra(ProductionReviewActivity.EXTRA_TRANSCRIPT, finalTranscript)
                    .putExtra(ProductionReviewActivity.EXTRA_DATE, batchDate)
            )
        } else {
            startActivity(
                Intent(this, ReviewActivity::class.java)
                    .putExtra(ReviewActivity.EXTRA_TRANSCRIPT, finalTranscript)
                    .putExtra(ReviewActivity.EXTRA_SOURCE, ReviewActivity.SOURCE_VOICE)
                    .putExtra(ReviewActivity.EXTRA_DATE, batchDate)
            )
        }
        finish()
    }

    private fun showHardError(message: String) {
        sessionActive = false
        modelRecorder?.stop()
        refreshModelUi()
        disarmReadyWatchdog()
        alternativesRow.visibility = View.VISIBLE
        pulseRings.stop()
        Vibe.error(this)
        listeningNow = false
        statusText.text = "⚠️ $message"
        micIndicator.text = "🔇"
        levelBar.progress = 0
        retryButton.visibility = View.VISIBLE
        if (segments.isNotEmpty()) {
            Ui.snackbar(root, "الكلام اللي سمعناه محفوظ — دوس «خلصت» عشان تحوّله لجدول")
        }
    }

    // ---------- RecognitionListener ----------

    override fun onReadyForSpeech(params: Bundle?) {
        disarmReadyWatchdog()
        statusText.text = VoiceAvailability.message(VoiceAvailability.State.READY)
        micIndicator.text = "🎙️"
    }

    override fun onBeginningOfSpeech() {
        disarmReadyWatchdog()
        statusText.text = "🎤 أنا بسمعك… كمّل"
    }

    override fun onRmsChanged(rmsdB: Float) {
        // مستوى الصوت من -2 إلى 10 تقريباً
        val level = ((rmsdB + 2f) / 12f * 100f).toInt().coerceIn(0, 100)
        levelBar.progress = level
        pulseRings.setLevel(level / 100f)
    }

    override fun onBufferReceived(buffer: ByteArray?) {}

    override fun onEndOfSpeech() {
        levelBar.progress = 0
        if (sessionActive) statusText.text = "…بعالج الكلام وهرجع أسمعك"
    }

    override fun onError(error: Int) {
        listeningNow = false
        levelBar.progress = 0
        if (!sessionActive) return
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH,
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                // سكوت أو كلام مش مفهوم: كمّل استماع بهدوء
                currentPartial = ""
                updateTranscriptView()
                statusText.text = "🎧 لسه بسمعك… اتكلم لما تجهز"
                restartListening(350)
            }
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                statusText.text = "…لحظة وبكمل سماع"
                restartListening(700)
            }
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                showHardError(
                    "إذن الميكروفون مش مفعّل. ارجع وفعّله، أو استخدم النوتة."
                )
            }
            SpeechRecognizer.ERROR_NETWORK,
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER,
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                if (session.applyFallback(error) ==
                    VoiceFallback.Action.FALLBACK_TO_DEFAULT
                ) {
                    statusText.text = "…بجرّب خدمة صوت تانية على الموبايل"
                    engineNote.text = "خدمة التعرف على الصوت في الموبايل ممكن تحتاج إنترنت."
                    restartListening(500)
                } else {
                    showHardError(
                        "خدمة التعرف على الصوت مش قادرة توصل (غالباً محتاجة إنترنت). " +
                            "شغّل النت وحاول تاني، أو املي من الكيبورد في النوتة."
                    )
                }
            }
            SpeechRecognizer.ERROR_CLIENT -> {
                consecutiveHardErrors++
                if (consecutiveHardErrors >= 3) {
                    if (usingOnDevice && !fellBackToDefault) {
                        session.applyFallback(
                            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED
                        )
                        consecutiveHardErrors = 0
                        statusText.text = "…بجرّب خدمة صوت تانية على الموبايل"
                        restartListening(500)
                    } else {
                        showHardError("حصلت مشكلة في خدمة الصوت. حاول تاني أو استخدم النوتة.")
                    }
                } else {
                    restartListening(600)
                }
            }
            SpeechRecognizer.ERROR_AUDIO -> {
                showHardError("فيه مشكلة في الميكروفون نفسه. حاول تاني أو استخدم النوتة.")
            }
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                when (session.applyFallback(error)) {
                    VoiceFallback.Action.FALLBACK_TO_DEFAULT -> {
                        statusText.text = "العربي مش متاح على الجهاز — بجرّب خدمة الموبايل"
                        engineNote.text =
                            "خدمة التعرف على الصوت في الموبايل ممكن تحتاج إنترنت."
                        restartListening(500)
                    }
                    VoiceFallback.Action.RETRY_GENERIC_ARABIC -> {
                        statusText.text = "…بجرّب العربي العام"
                        restartListening(500)
                    }
                    else -> {
                        showHardError(
                            VoiceAvailability.message(
                                VoiceAvailability.State.NO_ARABIC
                            )
                        )
                    }
                }
            }
            else -> {
                consecutiveHardErrors++
                if (consecutiveHardErrors >= 3) {
                    showHardError("خدمة الصوت وقفت (خطأ $error). حاول تاني أو استخدم النوتة.")
                } else {
                    statusText.text = "…بكمل سماع"
                    restartListening(600)
                }
            }
        }
    }

    override fun onResults(results: Bundle?) {
        listeningNow = false
        levelBar.progress = 0
        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        val best = matches?.firstOrNull()?.trim().orEmpty()
        if (best.isNotEmpty()) {
            consecutiveHardErrors = 0
            if (onHeardSegment(best)) return
        }
        currentPartial = ""
        updateTranscriptView()
        if (sessionActive) {
            statusText.text = "✅ سمعت. كمّل كلام أو دوس «خلصت»"
            restartListening(300)
        }
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
        currentPartial = matches?.firstOrNull()?.trim().orEmpty()
        updateTranscriptView()
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    companion object {
        const val KEY_VOICE_DRAFT = "voice_draft"
        const val EXTRA_PRODUCTION = "production_mode"
        const val EXTRA_DATE = "record_date"
        private const val REQUEST_IMPORT_MODEL = 9201

        fun clearDraft(context: android.content.Context) {
            context.getSharedPreferences(NoteActivity.PREFS, android.content.Context.MODE_PRIVATE)
                .edit().remove(KEY_VOICE_DRAFT).apply()
        }
    }
}
