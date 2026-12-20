package com.hero.ledger

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.FrameLayout

/**
 * وضع «اسأل عن حساب»: اسأل بالصوت أو الكتابة، والإجابة من بيانات الموبايل نفسه.
 * مثال: "أحمد عادل خد كام الشهر ده؟" — إجابة مكتوبة كبيرة، ومنطوقة لو فيه
 * صوت عربي على الموبايل، مع مشاركة كشف الشخص والفترة.
 */
class AskActivity : Activity(), RecognitionListener {

    private lateinit var db: LedgerDb
    private lateinit var questionInput: EditText
    private lateinit var statusText: TextView
    private lateinit var answerContainer: LinearLayout
    private lateinit var micButton: Button
    private lateinit var root: FrameLayout

    // نفس جلسة التعرف بتاعة شاشة التسجيل بالظبط، مع رجوع تلقائي لخدمة
    // الموبايل لو العربي مش متاح على الجهاز (سبب عطل 0.1.1 هنا).
    private val session = RecognizerSession(this, this, "اسأل عن حساب")
    private var modelRecorder: ModelRecorder? = null
    private var listening = false
    private var noMatchRetries = 0
    private val handler = Handler(Looper.getMainLooper())

    private var tts: ArabicTts? = null
    private var ttsArabicAvailable = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Ui.init(this)
        db = LedgerDb(this)
        window.decorView.layoutDirection = Lang.direction(this)
        setContentView(buildLayout())
        initTts()
        // سؤال جاي من مايك بحث الرئيسية: نجاوب عليه على طول
        val incoming = intent.getStringExtra(EXTRA_QUESTION)?.trim().orEmpty()
        if (incoming.isNotEmpty()) {
            questionInput.setText(incoming)
            statusText.text = "سؤالك من البحث: «$incoming»"
            answerQuestion(incoming)
        }
    }

    override fun onDestroy() {
        handler.removeCallbacksAndMessages(null)
        session.destroy()
        tts?.shutdown()
        super.onDestroy()
    }

    private fun buildLayout(): View {
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
            setBackgroundColor(Ui.BG)
            setPadding(Ui.dp(context, 16), Ui.dp(context, 18), Ui.dp(context, 16), Ui.dp(context, 14))
        }

        column.addView(Ui.topAppBar(this, "❓ اسأل عن حساب", actions = listOf(Ui.settingsAction(this))))
        column.addView(
            Ui.text(
                this,
                "اسأل بالصوت أو اكتب سؤالك، والإجابة من بياناتك على الموبايل.",
                17f, color = Ui.MUTED
            )
        )
        column.addView(Ui.spacer(this, 14))

        micButton = Ui.primaryButton(this, "🎤 اسأل بالصوت", 24f).apply {
            minHeight = Ui.dp(context, 84)
            setOnClickListener { onMicClicked() }
        }
        column.addView(micButton, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        statusText = Ui.text(this, "", 18f, bold = true, gravity = Gravity.CENTER)
        column.addView(statusText, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 6))

        questionInput = Ui.input(this, "أو اكتب سؤالك هنا…", 20f)
        column.addView(questionInput, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 10))

        val askButton = Ui.secondaryButton(this, "اسأل", 21f).apply {
            minHeight = Ui.dp(context, 68)
            setOnClickListener {
                val q = questionInput.text.toString().trim()
                if (q.isEmpty()) {
                    Vibe.error(this@AskActivity)
                    Ui.snackbar(root, "اكتب سؤالك الأول أو اسأل بالصوت")
                } else {
                    answerQuestion(q)
                }
            }
        }
        column.addView(askButton, Ui.matchWrap(context = this))
        column.addView(Ui.spacer(this, 12))

        // أمثلة جاهزة للتعلم — باسم حقيقي معروف لو موجود
        column.addView(Ui.text(this, "أمثلة — دوس على أي مثال:", 16f, bold = true, color = Ui.MUTED))
        val exampleName = db.canonicalNames().firstOrNull() ?: "أحمد عادل"
        val examples = listOf(
            "$exampleName خد كام الشهر ده؟",
            "$exampleName خد كام النهاردة؟",
            "إجمالي النهاردة كام؟",
            "مين خد أكتر الأسبوع ده؟",
            "مكنة واحد عملت كام شيكارة الأسبوع ده؟",
            "إنتاج النهاردة كام؟"
        )
        val chipsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        for (example in examples) {
            val chip = Button(this).apply {
                text = example
                textSize = 16f
                isAllCaps = false
                setTextColor(Ui.ACCENT_DARK)
                background = Ui.rippleBg(context, Ui.p.secondaryContainer, 12, Ui.p.onSecondaryContainer)
                minHeight = Ui.dp(context, 54)
                setPadding(Ui.dp(context, 16), Ui.dp(context, 8), Ui.dp(context, 16), Ui.dp(context, 8))
                setOnClickListener {
                    questionInput.setText(example)
                    answerQuestion(example)
                }
            }
            chipsRow.addView(
                chip,
                LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { marginEnd = Ui.dp(this@AskActivity, 8) }
            )
        }
        column.addView(
            HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                addView(chipsRow)
            },
            Ui.matchWrap(topMarginDp = 6, context = this)
        )
        column.addView(Ui.spacer(this, 14))

        answerContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            layoutDirection = Lang.direction(context)
        }
        column.addView(answerContainer, Ui.matchWrap(context = this))

        root = Ui.scaffold(this, column, null)
        return root
    }

    // ---------- الصوت: سؤال واحد ----------

    private fun onMicClicked() {
        if (listening) {
            stopListening()
            statusText.text = "وقّفنا السماع"
            return
        }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            AlertDialog.Builder(this)
                .setTitle("إذن الميكروفون")
                .setMessage("عشان تسأل بالصوت، التطبيق محتاج إذن الميكروفون.")
                .setPositiveButton("موافق، اطلب الإذن") { _, _ ->
                    requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQUEST_MIC)
                }
                .setNegativeButton("مش دلوقتي", null)
                .show()
            return
        }
        startListening()
    }

    override fun onRequestPermissionsResult(
        requestCode: Int, permissions: Array<out String>, grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_MIC) {
            if (grantResults.isNotEmpty() && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startListening()
            } else {
                statusText.text = "⚠️ الميكروفون مقفول — اكتب سؤالك بدل كده"
                Vibe.error(this)
                Ui.snackbar(root, "الميكروفون مقفول، اكتب سؤالك في الخانة")
            }
        }
    }

    private fun startListening() {
        val googleOk = session.isAvailable()
        if (VoiceModel.shouldUseModel(
                VoiceModel.engineChoice(this), googleOk, VoiceModel.isReady(this)
            )
        ) {
            listening = true
            micButton.text = "⏹ وقّف السماع"
            modelRecorder?.stop()
            modelRecorder = ModelRecorder(
                this,
                onStatus = { statusText.text = it },
                onLevel = {},
                onSegment = { text ->
                    stopListening()
                    questionInput.setText(text)
                    answerQuestion(text)
                },
                onError = { message ->
                    stopListening()
                    statusText.text = "⚠️ $message — اكتب سؤالك"
                }
            ).also { it.start() }
            return
        }
        if (!googleOk) {
            statusText.text =
                "⚠️ الموبايل مفيهوش خدمة تحويل كلام جوجل والموديل مش موجود — " +
                    "استورده من الجهاز أو نزّله من الإعدادات، أو اكتب سؤالك"
            return
        }
        try {
            session.create()
            session.start()
            listening = true
            micButton.text = "⏹ وقّف السماع"
            micButton.animate().scaleX(1.03f).scaleY(1.03f).setDuration(550)
                .withEndAction {
                    if (listening) micButton.animate().scaleX(1f).scaleY(1f)
                        .setDuration(550).start()
                }.start()
            statusText.text = "🎧 بسمعك… اسأل"
        } catch (e: Exception) {
            listening = false
            statusText.text = "⚠️ مش قادر أشغّل الميكروفون — اكتب سؤالك"
        }
    }

    /** إعادة سماع بعد رجوع لخدمة/لغة بديلة من غير ما المستخدم يعيد الدوس. */
    private fun restartAfterFallback(message: String) {
        statusText.text = message
        handler.postDelayed({
            try {
                session.start()
                listening = true
                micButton.text = "⏹ وقّف السماع"
                statusText.text = "🎧 بسمعك… اسأل"
            } catch (_: Exception) {
                listening = false
                micButton.text = "🎤 اسأل بالصوت"
                statusText.text = "⚠️ مش قادر أشغّل الميكروفون — اكتب سؤالك"
            }
        }, 450)
    }

    private fun stopListening() {
        listening = false
        micButton.animate().cancel()
        micButton.scaleX = 1f
        micButton.scaleY = 1f
        micButton.text = "🎤 اسأل بالصوت"
        modelRecorder?.stop()
        session.stop()
    }

    override fun onReadyForSpeech(params: Bundle?) {
        statusText.text = "🎧 بسمعك… اسأل"
    }

    override fun onBeginningOfSpeech() {
        statusText.text = "🎧 بسمعك… كمّل السؤال"
    }

    override fun onRmsChanged(rmsdB: Float) {}
    override fun onBufferReceived(buffer: ByteArray?) {}
    override fun onEndOfSpeech() {}

    override fun onError(error: Int) {
        val wasListening = listening
        listening = false
        micButton.text = "🎤 اسأل بالصوت"
        if (!wasListening) return
        // رجوع تلقائي زي شاشة التسجيل: على-الجهاز من غير عربي ← خدمة الموبايل
        when (session.applyFallback(error)) {
            VoiceFallback.Action.FALLBACK_TO_DEFAULT -> {
                restartAfterFallback("…بجرّب خدمة صوت الموبايل اللي فيها عربي")
                return
            }
            VoiceFallback.Action.RETRY_GENERIC_ARABIC -> {
                restartAfterFallback("…بجرّب العربي العام")
                return
            }
            else -> Unit
        }
        when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                if (noMatchRetries < 2) {
                    noMatchRetries++
                    statusText.text = "🎧 ما سمعتش السؤال كويس… قول تاني"
                    handler.postDelayed({ if (!listening) startListening() }, 400)
                } else {
                    noMatchRetries = 0
                    statusText.text = "⚠️ ما قدرتش أسمع السؤال — جرّب تاني أو اكتبه"
                }
            }
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
            SpeechRecognizer.ERROR_SERVER, SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                statusText.text = "⚠️ خدمة الصوت محتاجة إنترنت غالباً — اكتب سؤالك أو شغّل النت"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS ->
                statusText.text = "⚠️ إذن الميكروفون مش مفعّل — اكتب سؤالك"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                statusText.text = "⚠️ العربي مش متاح في أي خدمة صوت على الموبايل — اكتب سؤالك"
            else ->
                statusText.text = "⚠️ خدمة الصوت وقفت — جرّب تاني أو اكتب سؤالك"
        }
    }

    override fun onResults(results: Bundle?) {
        listening = false
        noMatchRetries = 0
        micButton.text = "🎤 اسأل بالصوت"
        val question = results
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (question.isEmpty()) {
            statusText.text = "⚠️ ما سمعتش سؤال — جرّب تاني أو اكتبه"
            return
        }
        questionInput.setText(question)
        statusText.text = "سمعتك: «$question»"
        answerQuestion(question)
    }

    override fun onPartialResults(partialResults: Bundle?) {
        val partial = partialResults
            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            ?.firstOrNull()?.trim().orEmpty()
        if (partial.isNotEmpty()) statusText.text = "🎧 …$partial"
    }

    override fun onEvent(eventType: Int, params: Bundle?) {}

    // ---------- الإجابة ----------

    private fun entriesInPeriod(period: QueryPeriod): List<Entry> {
        val (start, end) = period.range(weekStartDay = WeekSettings.startDay(this@AskActivity))
        return db.all().filter { entry ->
            (start == null || entry.timestamp >= start) &&
                (end == null || entry.timestamp < end)
        }
    }

    private fun productionInPeriod(period: QueryPeriod): List<ProductionEntry> {
        val (start, end) = period.range(
            weekStartDay = WeekSettings.startDay(this@AskActivity)
        )
        return db.allProduction().filter { entry ->
            (start == null || entry.timestamp >= start) &&
                (end == null || entry.timestamp < end)
        }
    }

    private fun productionLabel(period: QueryPeriod): String = when (period) {
        QueryPeriod.TODAY -> "إنتاج اليوم"
        QueryPeriod.YESTERDAY -> "إنتاج امبارح"
        QueryPeriod.WEEK -> "إنتاج الأسبوع"
        QueryPeriod.MONTH, QueryPeriod.LAST_MONTH -> "إنتاج الشهر"
        QueryPeriod.ALL -> "إنتاج كل الفترات"
    }

    private fun entriesForPerson(person: String, period: QueryPeriod): List<Entry> {
        val personNorm = NameNormalizer.normalizeName(person)
        return entriesInPeriod(period).filter { entry ->
            NameNormalizer.normalizeName(entry.name) == personNorm ||
                db.learnedCanonical(entry.name) == person
        }
    }

    private fun answerQuestion(question: String) {
        stopTts()
        answerContainer.removeAllViews()
        val parsed = QueryParser.parse(
            question, db.canonicalNames(), MachineSettings.machines(this)
        )
        val divisor = MachineSettings.divisor(this)
        val periodProduction = productionInPeriod(parsed.period)
        val production = parsed.metric == QueryMetric.PRODUCTION
        val periodNote = if (parsed.periodExplicit) "" else
            "\n(ما حددتش فترة، فحسبنا ${parsed.period.label})"
        val monthJump: Pair<Int, Int>? = when (parsed.period) {
            QueryPeriod.MONTH -> {
                val cal = java.util.Calendar.getInstance()
                cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.MONTH)
            }
            QueryPeriod.LAST_MONTH -> {
                val cal = java.util.Calendar.getInstance().apply {
                    add(java.util.Calendar.MONTH, -1)
                }
                cal.get(java.util.Calendar.YEAR) to cal.get(java.util.Calendar.MONTH)
            }
            else -> null
        }

        val weekJump: Long? = if (parsed.period == QueryPeriod.WEEK) {
            WeekReport.weekStart(System.currentTimeMillis(), WeekSettings.startDay(this@AskActivity))
        } else null

        when (parsed.intent) {
            QueryIntent.UNKNOWN -> {
                showAnswerCard(
                    "ما فهمتش السؤال",
                    "جرّب تقول مثلاً: «أحمد عادل خد كام الشهر ده؟» أو «إجمالي النهاردة كام؟» " +
                        "أو «مين خد أكتر الأسبوع ده؟» أو «مكنة واحد عملت كام شيكارة الأسبوع ده؟»"
                )
                speak("ما فهمتش السؤال. جرّب تسأل: فلان خد كام الشهر ده؟")
            }
            QueryIntent.GRAND_TOTAL -> {
                val rows = entriesInPeriod(parsed.period)
                val total = rows.sumOf { it.amount }
                if (production) {
                    val machine = parsed.matchedMachine
                    val shown = if (machine == null) periodProduction
                    else periodProduction.filter {
                        NameNormalizer.normalizeName(it.machine) ==
                            NameNormalizer.normalizeName(machine)
                    }
                    val kg = ProductionMath.totalKg(shown)
                    val title = if (machine == null) {
                        "إنتاج ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}: " +
                            ProductionMath.summaryText(kg, divisor)
                    } else {
                        "$machine عملت ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}: " +
                            ProductionMath.summaryText(kg, divisor)
                    }
                    val body = buildString {
                        appendLine("${ProductionMath.joniText(ProductionMath.totalKg(shown))}$periodNote")
                        if (machine == null) {
                            for (machineTotal in
                                ProductionMath.perMachine(periodProduction)) {
                                appendLine(
                                    "• ${machineTotal.machine}: " +
                                        ProductionMath.summaryText(
                                            machineTotal.kg, divisor
                                        )
                                )
                            }
                        }
                        append(
                            "مصاريف ${parsed.period.label}: " +
                                Format.moneyWithCurrency(total)
                        )
                    }
                    showAnswerCard(
                        title, body,
                        shareRows = rows,
                        shareTitle = "كشف ${parsed.period.label}",
                        shareProduction = periodProduction,
                        shareProductionLabel = productionLabel(parsed.period),
                        monthJump = monthJump,
                        weekJump = weekJump
                    )
                    speak(
                        (if (machine == null) "إنتاج ${parsed.period.label} "
                        else "$machine عملت ${parsed.period.label} ") +
                            "${ProductionMath.number(kg)} كيلو، " +
                            "${ProductionMath.number(ProductionMath.sacks(kg, divisor))} شيكارة، " +
                            "في ${ProductionMath.joniText(ProductionMath.totalKg(shown))}"
                    )
                } else {
                    showAnswerCard(
                        "إجمالي ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}: " +
                            "${Format.moneyWithCurrency(total)} • " +
                            ProductionMath.lineText(periodProduction, divisor, productionLabel(parsed.period)),
                        "${rows.size} عملية$periodNote",
                        rows,
                        shareRows = rows,
                        shareTitle = "كشف ${parsed.period.label}",
                        shareProduction = periodProduction,
                        shareProductionLabel = productionLabel(parsed.period),
                        monthJump = monthJump,
                        weekJump = weekJump
                    )
                    speak(
                        "إجمالي ${parsed.period.label} ${Format.money(total)} جنيه، " +
                            "وإنتاج ${ProductionMath.number(ProductionMath.totalKg(periodProduction))} كيلو " +
                            "يعني ${ProductionMath.number(ProductionMath.sacks(ProductionMath.totalKg(periodProduction), divisor))} شيكارة، " +
                            "في ${rows.size} عملية"
                    )
                }
            }
            QueryIntent.TOP_PERSON -> {
                val rows = entriesInPeriod(parsed.period)
                if (production) {
                    val perMachine = ProductionMath.perMachine(periodProduction)
                    if (perMachine.isEmpty()) {
                        showAnswerCard(
                            "مفيش إنتاج ${parsed.period.label}",
                            "لسه ما اتسجلش إنتاج مكن في الفترة دي.$periodNote",
                            shareRows = rows,
                            shareTitle = "كشف ${parsed.period.label}",
                            shareProduction = periodProduction,
                            shareProductionLabel = productionLabel(parsed.period),
                            monthJump = monthJump,
                            weekJump = weekJump
                        )
                        speak("مفيش إنتاج ${parsed.period.label}")
                    } else {
                        val top = perMachine.maxByOrNull { it.kg }!!
                        val body = buildString {
                            appendLine(
                                "الأكتر: ${top.machine} — " +
                                    ProductionMath.summaryText(top.kg, divisor)
                            )
                            appendLine()
                            appendLine("ترتيب المكن ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}:")
                            perMachine.sortedByDescending { it.kg }
                                .forEachIndexed { index, machineTotal ->
                                    appendLine(
                                        "${index + 1}. ${machineTotal.machine}: " +
                                            ProductionMath.summaryText(
                                                machineTotal.kg, divisor
                                            )
                                    )
                                }
                            append(
                                ProductionMath.lineText(periodProduction, divisor, productionLabel(parsed.period)) + periodNote
                            )
                        }
                        showAnswerCard(
                            "مين عمل أكتر إنتاج ${parsed.period.label}؟ ${top.machine}",
                            body,
                            shareRows = rows,
                            shareTitle = "كشف ${parsed.period.label}",
                            shareProduction = periodProduction,
                            shareProductionLabel = productionLabel(parsed.period),
                            monthJump = monthJump,
                            weekJump = weekJump
                        )
                        speak(
                            "${top.machine} عملت أكتر إنتاج ${parsed.period.label}، " +
                                "${ProductionMath.number(top.kg)} كيلو يعني " +
                                "${ProductionMath.number(ProductionMath.sacks(top.kg, divisor))} شيكارة"
                        )
                    }
                } else {
                    val summary = PersonSummary.totals(rows)
                    if (summary.isEmpty()) {
                        showAnswerCard(
                            "مفيش عمليات ${parsed.period.label}",
                            "لسه ما اتسجلش حاجة في الفترة دي.$periodNote",
                            shareRows = rows,
                            shareTitle = "كشف ${parsed.period.label}",
                            shareProduction = periodProduction,
                            shareProductionLabel = productionLabel(parsed.period),
                            monthJump = monthJump,
                            weekJump = weekJump
                        )
                        speak("مفيش عمليات ${parsed.period.label}")
                    } else {
                        val top = summary.first()
                        val body = buildString {
                            appendLine(
                                "الأكتر: ${top.name} — مصاريف " +
                                    "${Format.moneyWithCurrency(top.total)} (${top.count} مرة)"
                            )
                            appendLine()
                            appendLine("ترتيب الكل ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}:")
                            summary.forEachIndexed { index, person ->
                                appendLine(
                                    "${index + 1}. ${person.name}: مصاريف " +
                                        "${Format.moneyWithCurrency(person.total)} " +
                                        "(${person.count} مرة)"
                                )
                            }
                            append(
                                "الإجمالي الكلي: ${Format.moneyWithCurrency(rows.sumOf { it.amount })}" +
                                    " • " + ProductionMath.lineText(periodProduction, divisor, productionLabel(parsed.period)) + periodNote
                            )
                        }
                        showAnswerCard(
                            "مين خد أكتر ${parsed.period.label}؟ ${top.name}",
                            body,
                            shareRows = rows,
                            shareTitle = "كشف ${parsed.period.label}",
                            shareProduction = periodProduction,
                            shareProductionLabel = productionLabel(parsed.period),
                            monthJump = monthJump,
                            weekJump = weekJump
                        )
                        speak(
                            "${top.name} خد أكتر ${parsed.period.label}، " +
                                "${Format.money(top.total)} جنيه في ${top.count} مرة"
                        )
                    }
                }
            }
            QueryIntent.PERSON_TOTAL -> {
                if (parsed.matchedPersons.isEmpty()) {
                    // اسم غير معروف — اقتراحات قابلة للضغط بدل التخمين
                    val unknown = parsed.unknownCandidates.joinToString(" و")
                    val card = Ui.card(this)
                    card.addView(
                        Ui.text(
                            this,
                            "مش لاقي «$unknown» في البيانات",
                            23f, bold = true, color = Ui.ACCENT_DARK
                        )
                    )
                    if (parsed.closestSuggestions.isNotEmpty()) {
                        card.addView(
                            Ui.text(this, "تقصد حد من دول؟ دوس على الاسم:", 18f, color = Ui.MUTED),
                            Ui.matchWrap(topMarginDp = 8, context = this)
                        )
                        for (suggestion in parsed.closestSuggestions) {
                            val chip = Ui.secondaryButton(this, suggestion, 19f).apply {
                                setOnClickListener {
                                    val retry =
                                        "$suggestion خد كام ${parsed.period.label}؟"
                                    questionInput.setText(retry)
                                    answerQuestion(retry)
                                }
                            }
                            card.addView(chip, Ui.matchWrap(topMarginDp = 8, context = this))
                        }
                    } else {
                        card.addView(
                            Ui.text(
                                this,
                                "اتأكد من الاسم، أو سجّل له عملية الأول وبعدين اسأل عنه.",
                                18f, color = Ui.MUTED
                            ),
                            Ui.matchWrap(topMarginDp = 8, context = this)
                        )
                    }
                    answerContainer.addView(card, Ui.matchWrap(context = this))
                    speak("مش لاقي الاسم ده في البيانات")
                    return
                }
                // شخص أو أكثر
                val spokenParts = mutableListOf<String>()
                for (person in parsed.matchedPersons) {
                    val rows = entriesForPerson(person, parsed.period)
                    val total = rows.sumOf { it.amount }
                    showAnswerCard(
                        "$person خد ${parsed.period.detailedLabel(weekStartDay = WeekSettings.startDay(this@AskActivity))}: " +
                            Format.moneyWithCurrency(total),
                        "${rows.size} مرة$periodNote\n" +
                            ProductionMath.lineText(periodProduction, divisor, productionLabel(parsed.period)),
                        rows,
                        shareRows = rows,
                        shareTitle = "كشف $person — ${parsed.period.label}",
                        shareProduction = periodProduction,
                        shareProductionLabel = productionLabel(parsed.period),
                        monthJump = monthJump,
                        weekJump = weekJump,
                        weekPerson = person
                    )
                    spokenParts.add(
                        "$person خد ${parsed.period.label} ${Format.money(total)} جنيه " +
                            "في ${rows.size} مرة"
                    )
                }
                speak(spokenParts.joinToString(". "))
            }
        }
    }

    private fun showAnswerCard(
        title: String,
        body: String,
        entries: List<Entry> = emptyList(),
        shareRows: List<Entry>? = null,
        shareTitle: String = "كشف مصاريف",
        shareProduction: List<ProductionEntry> = emptyList(),
        shareProductionLabel: String = "الإنتاج",
        monthJump: Pair<Int, Int>? = null,
        weekJump: Long? = null,
        weekPerson: String? = null
    ) {
        val card = Ui.card(this)
        card.addView(Ui.text(this, title, 25f, bold = true, color = Ui.ACCENT_DARK))
        if (body.isNotBlank()) {
            card.addView(Ui.text(this, body, 19f), Ui.matchWrap(topMarginDp = 8, context = this))
        }
        if (entries.isNotEmpty()) {
            card.addView(
                Ui.text(this, "العمليات:", 17f, bold = true, color = Ui.MUTED),
                Ui.matchWrap(topMarginDp = 12, context = this)
            )
            for (entry in entries.sortedByDescending { it.timestamp }) {
                val note = if (entry.note.isBlank()) "" else " (${entry.note})"
                card.addView(
                    Ui.text(
                        this,
                        "• ${Format.moneyWithCurrency(entry.amount)}" +
                            "$note — " +
                            "${Format.dayLabel(entry.timestamp)} ${Format.time(entry.timestamp)}",
                        18f
                    ),
                    Ui.matchWrap(topMarginDp = 4, context = this)
                )
            }
        } else if (shareRows != null) {
            card.addView(
                Ui.text(this, "مفيش عمليات في الفترة دي.", 18f, color = Ui.MUTED),
                Ui.matchWrap(topMarginDp = 8, context = this)
            )
        }

        // أزرار الصوت والمشاركة
        val buttonsRow = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutDirection = Lang.direction(context)
        }
        val stopVoiceButton = Ui.secondaryButton(this, "🔇 وقّف الصوت", 16f).apply {
            setOnClickListener { stopTts() }
        }
        buttonsRow.addView(stopVoiceButton, Ui.weightWrap(1f))
        card.addView(buttonsRow, Ui.matchWrap(topMarginDp = 14, context = this))

        if (shareRows != null) {
            val shareRow = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutDirection = Lang.direction(context)
            }
            val textShare = Ui.secondaryButton(this, "مشاركة نص واتساب", 16f).apply {
                setOnClickListener {
                    shareAsText(shareTitle, shareRows, shareProduction, shareProductionLabel)
                }
            }
            val wordShare = Ui.secondaryButton(this, "مشاركة Word", 16f).apply {
                setOnClickListener {
                    shareAsWord(shareTitle, shareRows, shareProduction, shareProductionLabel)
                }
            }
            shareRow.addView(textShare, Ui.weightWrap(1f).apply {
                marginEnd = Ui.dp(this@AskActivity, 8)
            })
            shareRow.addView(wordShare, Ui.weightWrap(1f))
            card.addView(shareRow, Ui.matchWrap(topMarginDp = 8, context = this))
        }

        if (monthJump != null) {
            val monthButton = Ui.tonalButton(this, "📅 افتح كشف الشهر الموحّد", 17f).apply {
                background = Ui.rippleBg(
                    context, Ui.p.tertiaryContainer, 28, Ui.p.onTertiaryContainer
                )
                setTextColor(Ui.p.onTertiaryContainer)
                setOnClickListener {
                    startActivity(
                        Intent(this@AskActivity, MonthActivity::class.java)
                            .putExtra(MonthActivity.EXTRA_YEAR, monthJump.first)
                            .putExtra(MonthActivity.EXTRA_MONTH, monthJump.second)
                    )
                    Ui.screenTransition(this@AskActivity)
                }
            }
            card.addView(monthButton, Ui.matchWrap(topMarginDp = 10, context = this))
        }

        if (weekJump != null) {
            val weekButton = Ui.tonalButton(
                this,
                if (weekPerson != null) "🧾 افتح كشف $weekPerson الأسبوعي"
                else "🧾 افتح كشف الأسبوع",
                17f
            ).apply {
                background = Ui.rippleBg(
                    context, Ui.p.tertiaryContainer, 28, Ui.p.onTertiaryContainer
                )
                setTextColor(Ui.p.onTertiaryContainer)
                setOnClickListener {
                    if (weekPerson != null) {
                        startActivity(
                            Intent(this@AskActivity, PersonWeekActivity::class.java)
                                .putExtra(PersonWeekActivity.EXTRA_NAME, weekPerson)
                                .putExtra(PersonWeekActivity.EXTRA_WEEK_START, weekJump)
                        )
                    } else {
                        startActivity(
                            Intent(this@AskActivity, WeekActivity::class.java)
                                .putExtra(WeekActivity.EXTRA_WEEK_START, weekJump)
                        )
                    }
                    Ui.screenTransition(this@AskActivity)
                }
            }
            card.addView(weekButton, Ui.matchWrap(topMarginDp = 10, context = this))
        }

        if (!ttsArabicAvailable) {
            card.addView(
                Ui.text(
                    this,
                    "الإجابة مكتوبة قدامك — النطق العربي مش متاح على الموبايل ده.",
                    15f, color = Ui.MUTED
                ),
                Ui.matchWrap(topMarginDp = 10, context = this)
            )
        }
        answerContainer.addView(card, Ui.matchWrap(topMarginDp = 10, context = this))
        Vibe.fadeSlideIn(card)
    }

    private fun shareAsText(
        shareTitle: String, rows: List<Entry>,
        prod: List<ProductionEntry>, prodLabel: String
    ) {
        val now = System.currentTimeMillis()
        val settings = ReportSettings.load(this).copy(title = shareTitle)
        val text = TextShareFormatter.format(
            settings, shareTitle, now, rows,
            productionEntries = prod, divisor = MachineSettings.divisor(this),
            productionLabel = prodLabel
        )
        DownloadsSync.saveTextCopy(this, "كشف-مصاريف-${Format.fileDate(now)}.txt", text)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, shareTitle)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(intent, "مشاركة الكشف كنص"))
    }

    private fun shareAsWord(
        shareTitle: String, rows: List<Entry>,
        prod: List<ProductionEntry>, prodLabel: String
    ) {
        try {
            val now = System.currentTimeMillis()
            val settings = ReportSettings.load(this).copy(title = shareTitle)
            val bytes = DocxExporter.build(
                shareTitle, now, rows, settings,
                productionEntries = prod, divisor = MachineSettings.divisor(this),
                productionLabel = prodLabel
            )
            val uri = ExportProvider.writeExport(
                this, "كشف-مصاريف-${Format.fileDate(now)}.docx", bytes
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, shareTitle)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(Intent.createChooser(intent, "مشاركة الكشف (Word)"))
        } catch (e: Exception) {
            Vibe.error(this)
            Ui.snackbar(root, "حصلت مشكلة في إنشاء ملف Word: ${e.message}")
        }
    }

    // ---------- النطق ----------

    private fun initTts() {
        tts = ArabicTts(this) { available, _ ->
            ttsArabicAvailable = available
        }
    }

    private fun speak(text: String) {
        // الإجابة المكتوبة ظاهرة دايماً؛ النطق إضافة لو فيه صوت عربي
        tts?.speak(text)
    }

    private fun stopTts() {
        tts?.stop()
    }

    companion object {
        private const val REQUEST_MIC = 201
        const val EXTRA_QUESTION = "extra_question"
    }
}
