package com.hero.ledger

import android.content.Context
import android.content.Intent
import android.os.Build
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/**
 * منطق الرجوع الاحتياطي للصوت — نقي وقابل للاختبار.
 *
 * سبب عطل «العربي غير مدعوم» في «اسأل» (0.1.1): الشاشتان كانتا تفضّلان
 * متعرّف الصوت على الجهاز (on-device) لو موجود، لكن على موبايل أحمد
 * المتعرّف ده موجود من غير نموذج عربي، فيرجع ERROR_LANGUAGE_NOT_SUPPORTED.
 * شاشة التسجيل كانت بترجع تلقائياً لخدمة الموبايل العادية (اللي فيها عربي
 * وشغالة)، وشاشة «اسأل» ما كانش فيها الرجوع ده فكانت تقف عند الرسالة.
 * الحل: نفس إعداد التسجيل بالظبط في الشاشتين + سلسلة رجوع واحدة هنا.
 */
object VoiceFallback {

    enum class Action {
        /** أعد إنشاء المتعرّف بخدمة الموبايل العادية وكمّل سماع. */
        FALLBACK_TO_DEFAULT,

        /** جرّب لغة عربية عامة "ar" بدل "ar-EG". */
        RETRY_GENERIC_ARABIC,

        /** خطأ مؤقت — أعد الاستماع بنفس الإعداد. */
        RETRY_SAME,

        /** خطأ نهائي — اعرض رسالة واضحة وبديل مكتوب. */
        HARD_ERROR
    }

    /** سلسلة اللغات بالترتيب: مصري ثم عربي عام. */
    val LANGUAGE_CHAIN = listOf("ar-EG", "ar")

    fun nextLanguage(current: String): String? {
        val idx = LANGUAGE_CHAIN.indexOf(current)
        return if (idx in 0 until LANGUAGE_CHAIN.lastIndex) LANGUAGE_CHAIN[idx + 1] else null
    }

    /**
     * قرار الرجوع عند خطأ من خدمة التعرف.
     * [usingOnDevice] هل المتعرّف الحالي على الجهاز،
     * [alreadyFellBack] هل رجعنا لخدمة الموبايل قبل كده في الجلسة دي،
     * [language] اللغة الحالية المطلوبة.
     */
    fun decide(
        error: Int,
        usingOnDevice: Boolean,
        alreadyFellBack: Boolean,
        language: String
    ): Action = when (error) {
        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> when {
            usingOnDevice && !alreadyFellBack -> Action.FALLBACK_TO_DEFAULT
            nextLanguage(language) != null -> Action.RETRY_GENERIC_ARABIC
            else -> Action.HARD_ERROR
        }
        SpeechRecognizer.ERROR_NETWORK,
        SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
        SpeechRecognizer.ERROR_SERVER,
        SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
            if (usingOnDevice && !alreadyFellBack) Action.FALLBACK_TO_DEFAULT
            else Action.HARD_ERROR
        SpeechRecognizer.ERROR_NO_MATCH,
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT,
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> Action.RETRY_SAME
        else -> Action.HARD_ERROR
    }
}

/**
 * تصنيف توفر خدمة الصوت على الموبايل (0.1.11) — نقي وقابل للاختبار.
 * موبايل من غير خدمة تحويل كلام جوجل (أو أي خدمة) ما ينفعش يبقى
 * دوسة ميتة: الشاشة تعرض رسالة واضحة وبدائل شغالة على طول.
 */
object VoiceAvailability {

    enum class State {
        /** فيه خدمة تعرف — السماع يبدأ و«أنا بسمعك» تظهر. */
        READY,

        /** مفيش خدمة تحويل كلام على الموبايل أصلاً. */
        NO_SERVICE,

        /** الخدمة موجودة بس العربي مش متاح عليها. */
        NO_ARABIC
    }

    fun classify(
        recognitionAvailable: Boolean,
        intentResolves: Boolean,
        arabicSupported: Boolean = true
    ): State = when {
        !recognitionAvailable || !intentResolves -> State.NO_SERVICE
        !arabicSupported -> State.NO_ARABIC
        else -> State.READY
    }

    /** رسالة الشاشة لكل حالة — واضحة وفي نفس مكان التسجيل. */
    fun message(state: State): String = when (state) {
        State.READY -> "🎤 أنا بسمعك… اتكلم"
        State.NO_SERVICE ->
            "الموبايل ده ما فيهوش خدمة تحويل كلام جوجل، فالتسجيل بالصوت " +
                "مش هيشتغل عليه. تقدر تسجّل من النوتة بمايك الكيبورد، " +
                "أو تضيف يدوي — والاتنين شغالين عادي."
        State.NO_ARABIC ->
            "خدمة الصوت على الموبايل ده ما فيهاش عربي. تقدر تسجّل من " +
                "النوتة بمايك الكيبورد، أو تضيف يدوي."
    }

    /** هل الحالة دي محتاجة عرض بدائل النوتة/اليدوي على طول؟ */
    fun needsAlternatives(state: State): Boolean = state != State.READY
}

/** صوت نطق مرشّح — نسخة نقية من android.speech.tts.Voice للاختبار. */
data class TtsVoiceInfo(
    val name: String,
    val languageTag: String, // مثل ar-EG أو ar-SA أو en-US
    val quality: Int = 0
)

/**
 * اختيار صوت النطق العربي: مصري أولاً، ثم عربي عام، ثم أي صوت عربي
 * موجود على الموبايل (سعودي/إماراتي/…) بدل إعلان «غير مدعوم».
 */
object TtsVoicePicker {

    fun choose(voices: List<TtsVoiceInfo>): TtsVoiceInfo? {
        val arabic = voices.filter {
            it.languageTag.lowercase(Locale.US).startsWith("ar")
        }
        if (arabic.isEmpty()) return null
        fun rank(v: TtsVoiceInfo): Int {
            val tag = v.languageTag.lowercase(Locale.US)
            return when {
                tag == "ar-eg" -> 0
                tag == "ar" -> 1
                else -> 2
            }
        }
        return arabic.sortedWith(
            compareBy<TtsVoiceInfo> { rank(it) }.thenByDescending { it.quality }
        ).first()
    }

    /** محاولات اللغة بالترتيب قبل مسح الأصوات. */
    val LOCALE_ATTEMPTS: List<Locale> = listOf(Locale("ar", "EG"), Locale("ar"))
}

/** حفظ آخر حالة صوت للتشخيص في الإعدادات. */
object VoiceDiagnostics {
    private const val PREFS = "hero_ledger_voice"
    private const val KEY_LAST_RECOGNIZER = "last_recognizer"
    private const val KEY_LAST_TTS = "last_tts"
    private const val KEY_LAST_MODEL = "last_model"

    fun recordRecognizer(context: Context, description: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_RECOGNIZER, description).apply()
    }

    fun recordTts(context: Context, description: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(KEY_LAST_TTS, description).apply()
    }

    /** آخر تشغيل للموديل الأوفلاين: تحميل/تفريغ/خطأ — مفيش فشل صامت. */
    fun recordModel(context: Context, description: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putString(
                KEY_LAST_MODEL,
                description + " (" + Format.time(System.currentTimeMillis()) + ")"
            ).apply()
    }

    fun lastModel(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_MODEL, "") ?: ""

    fun lastRecognizer(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_RECOGNIZER, "") ?: ""

    fun lastTts(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_LAST_TTS, "") ?: ""

    /** سطر تشخيص جاهز للعرض/النسخ: إيه اللي الموبايل بيقدّمه فعلاً. */
    fun summary(context: Context, ttsDescription: String? = null): String {
        val recognition = SpeechRecognizer.isRecognitionAvailable(context)
        val onDevice = if (Build.VERSION.SDK_INT >= 31) {
            try {
                SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
            } catch (_: Throwable) {
                false
            }
        } else false
        val lines = mutableListOf<String>()
        lines.add(
            "التعرف على الصوت: " + when {
                !recognition ->
                    "غير متاح على الموبايل ده (ما فيهوش خدمة تحويل كلام جوجل) — " +
                        "الحل: استورد موديل الصوت من الجهاز أو نزّله من تحت مرة واحدة " +
                        "والتسجيل هيشتغل من غير جوجل، أو النوتة/اليدوي"
                onDevice -> "متاح — وفيه متعرّف على الجهاز (هنرجع لخدمة الموبايل لو العربي مش عليه)"
                else -> "متاح بخدمة الموبايل العادية"
            }
        )
        val model = VoiceModel.activeModel(context)
        lines.add(
            "موديل الصوت المصري: " + if (model != null) {
                "${if (model.imported) "مستورد من الجهاز" else "منزّل"} " +
                    "(${model.displayName}، ${model.sizeMb} ميجا) — " +
                    "التسجيل يشتغل من غير جوجل ومن غير نت"
            } else {
                "مش موجود — استورده من الجهاز أو نزّله من قسم الصوت تحت"
            }
        )
        val lastModel = lastModel(context)
        if (lastModel.isNotBlank()) lines.add("آخر تشغيل للموديل: $lastModel")
        lines.add(VoiceModel.deviceHint(context))
        val lastRec = lastRecognizer(context)
        if (lastRec.isNotBlank()) lines.add("آخر سماع ناجح/محاولة: $lastRec")
        val tts = ttsDescription ?: lastTts(context)
        lines.add(
            "النطق العربي: " + if (tts.isBlank()) "لسه ما اتفحصش — افتح «اسأل عن حساب» مرة" else tts
        )
        return lines.joinToString("\n")
    }
}

/**
 * جلسة تعرّف صوت واحدة بنفس إعداد شاشة التسجيل بالظبط:
 * تفضيل على-الجهاز، ورجوع تلقائي لخدمة الموبايل عند غياب العربي/الشبكة،
 * ثم لغة عربية عامة. الشاشة تستقبل الأحداث وتقرر العرض.
 */
class RecognizerSession(
    private val context: Context,
    private val listener: RecognitionListener,
    private val screenLabel: String
) {
    var recognizer: SpeechRecognizer? = null
        private set
    var usingOnDevice: Boolean = false
        private set
    var fellBackToDefault: Boolean = false
        private set
    var language: String = VoiceFallback.LANGUAGE_CHAIN.first()
        private set

    fun isAvailable(): Boolean = availability() == VoiceAvailability.State.READY

    /** فحص قبل أي دوسة ميتة: خدمة موجودة؟ ونية التعرف بتتحل لخدمة فعلية؟ */
    fun availability(): VoiceAvailability.State {
        val recognition = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }
        val intentResolves = try {
            context.packageManager.queryIntentActivities(
                Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH), 0
            ).isNotEmpty() || recognition
        } catch (_: Throwable) {
            recognition
        }
        return VoiceAvailability.classify(recognition, intentResolves)
    }

    fun create() {
        destroy()
        usingOnDevice = false
        if (!fellBackToDefault && Build.VERSION.SDK_INT >= 31) {
            try {
                if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                    recognizer = SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
                    usingOnDevice = true
                }
            } catch (_: Throwable) {
                recognizer = null
                usingOnDevice = false
            }
        }
        if (recognizer == null) {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context)
            usingOnDevice = false
        }
        recognizer?.setRecognitionListener(listener)
        VoiceDiagnostics.recordRecognizer(
            context,
            "$screenLabel: " + if (usingOnDevice) {
                "متعرّف على الجهاز (لغة $language)"
            } else {
                "خدمة الموبايل العادية (لغة $language)"
            }
        )
    }

    fun intent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(
            RecognizerIntent.EXTRA_LANGUAGE_MODEL,
            RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
        )
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, language)
        putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        if (usingOnDevice) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
    }

    fun start() {
        if (recognizer == null) create()
        recognizer?.startListening(intent())
    }

    /**
     * تطبيق قرار الرجوع. بيرجع true لو هنكمّل سماع بإعداد جديد
     * (والشاشة تعيد البدء)، وfalse لو الخطأ نهائي/مؤقت تتعامل معاه الشاشة.
     */
    fun applyFallback(error: Int): VoiceFallback.Action {
        val action = VoiceFallback.decide(error, usingOnDevice, fellBackToDefault, language)
        when (action) {
            VoiceFallback.Action.FALLBACK_TO_DEFAULT -> {
                fellBackToDefault = true
                create()
            }
            VoiceFallback.Action.RETRY_GENERIC_ARABIC -> {
                language = VoiceFallback.nextLanguage(language) ?: language
                create()
            }
            else -> Unit
        }
        return action
    }

    fun stop() {
        try {
            recognizer?.stopListening()
            recognizer?.cancel()
        } catch (_: Exception) {
        }
    }

    fun destroy() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }
}

/**
 * نطق عربي بسلسلة بدائل: ar-EG ثم ar ثم أي صوت عربي موجود.
 * الإجابة المكتوبة بتظهر دايماً؛ النطق إضافة لو الصوت متاح.
 */
class ArabicTts(
    private val context: Context,
    private val onReady: (available: Boolean, description: String) -> Unit
) {
    private var tts: TextToSpeech? = null
    var available: Boolean = false
        private set
    var ready: Boolean = false
        private set
    var description: String = ""
        private set

    init {
        try {
            tts = TextToSpeech(context) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    setupArabic()
                } else {
                    finish(false, "محرك النطق ما اشتغلش على الموبايل")
                }
            }
        } catch (_: Exception) {
            finish(false, "محرك النطق غير متاح على الموبايل")
        }
    }

    private fun isUsable(result: Int?): Boolean =
        result != null &&
            result != TextToSpeech.LANG_MISSING_DATA &&
            result != TextToSpeech.LANG_NOT_SUPPORTED

    private fun setupArabic() {
        val engine = tts ?: run {
            finish(false, "محرك النطق غير متاح")
            return
        }
        // ١) لغة مصرية ثم عربية عامة
        for (locale in TtsVoicePicker.LOCALE_ATTEMPTS) {
            try {
                if (isUsable(engine.setLanguage(locale))) {
                    val voiceName = try {
                        engine.voice?.name
                    } catch (_: Exception) {
                        null
                    }
                    finish(
                        true,
                        "متاح (${locale.toLanguageTag()}" +
                            (if (voiceName != null) " — صوت $voiceName" else "") + ")"
                    )
                    return
                }
            } catch (_: Exception) {
            }
        }
        // ٢) مسح كل الأصوات واختيار أي صوت عربي موجود
        try {
            val voices = engine.voices?.toList().orEmpty()
            val infos = voices.map { voice ->
                TtsVoiceInfo(
                    name = voice.name ?: "",
                    languageTag = voice.locale?.toLanguageTag() ?: "",
                    quality = voice.quality
                )
            }
            val chosen = TtsVoicePicker.choose(infos)
            if (chosen != null) {
                val voice = voices.firstOrNull { it.name == chosen.name }
                if (voice != null) {
                    val voiceResult = try {
                        engine.voice = voice
                        TextToSpeech.SUCCESS
                    } catch (_: Exception) {
                        TextToSpeech.ERROR
                    }
                    val langResult = try {
                        engine.setLanguage(voice.locale)
                    } catch (_: Exception) {
                        TextToSpeech.LANG_NOT_SUPPORTED
                    }
                    if (voiceResult == TextToSpeech.SUCCESS || isUsable(langResult)) {
                        finish(
                            true,
                            "متاح بصوت عربي بديل (${chosen.languageTag} — ${chosen.name})"
                        )
                        return
                    }
                }
            }
            val arabicCount = infos.count {
                it.languageTag.lowercase(Locale.US).startsWith("ar")
            }
            finish(
                false,
                if (arabicCount == 0) {
                    "مفيش صوت عربي مثبّت على الموبايل (الأصوات المتاحة: ${infos.size})"
                } else {
                    "فيه $arabicCount صوت عربي لكن المحرك رفض تشغيله"
                }
            )
        } catch (_: Exception) {
            finish(false, "تعذّر فحص أصوات النطق على الموبايل")
        }
    }

    private fun finish(ok: Boolean, desc: String) {
        available = ok
        description = desc
        ready = true
        VoiceDiagnostics.recordTts(context, desc)
        onReady(ok, desc)
    }

    fun speak(text: String) {
        if (!ready || !available) return
        try {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "hero-ledger-answer")
        } catch (_: Exception) {
        }
    }

    fun stop() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
    }

    fun shutdown() {
        try {
            tts?.stop()
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }
}
