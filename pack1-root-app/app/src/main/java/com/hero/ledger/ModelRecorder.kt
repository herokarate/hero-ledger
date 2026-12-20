package com.hero.ledger

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.hero.ledger.whisper.WhisperEngine
import kotlin.math.sqrt

/**
 * تسجيل بالموديل المنزّل: مايك 16kHz، تقطيع عند السكوت، تفريغ كل
 * جملة بـ Whisper على الموبايل نفسه. كل حالة ليها رد فعل ظاهر.
 */
class ModelRecorder(
    private val context: Context,
    private val onStatus: (String) -> Unit,
    private val onLevel: (Int) -> Unit,
    private val onSegment: (String) -> Unit,
    private val onError: (String) -> Unit
) {
    @Volatile private var running = false
    private var thread: Thread? = null
    private var engine: WhisperEngine? = null
    private val main = Handler(Looper.getMainLooper())

    val isRunning: Boolean get() = running

    fun start() {
        if (running) return
        val model = VoiceModel.activeModel(context)
        if (model == null) {
            onError("موديل الصوت مش موجود لسه — استورده من الجهاز أو نزّله")
            return
        }
        running = true
        onStatus("⏳ بنجهّز موديل الصوت… ثواني")
        thread = Thread({ runLoop(model.file) }, "hero-model-voice")
            .apply { isDaemon = true; start() }
    }

    fun stop() {
        // المحرك يفضل محمّل في الكاش (زي Hero Keyboard) عشان المرة
        // الجاية تبدأ فوراً من غير تحميل الموديل من الأول
        running = false
        thread?.interrupt()
        thread = null
        engine = null
    }

    @SuppressLint("MissingPermission")
    private fun runLoop(modelFile: java.io.File) {
        val loadStart = System.currentTimeMillis()
        val eng = try {
            cachedEngine(modelFile)
        } catch (e: Throwable) {
            // ذاكرة قليلة أو محرك وقع: رسالة واضحة وبدائل، مش كراش
            VoiceDiagnostics.recordModel(
                context, "فشل تحميل الموديل: ${e.javaClass.simpleName} ${e.message ?: ""}"
            )
            null
        }
        if (eng == null) {
            running = false
            VoiceDiagnostics.recordModel(
                context, "الموديل ما اتحمّلش (${modelFile.name})"
            )
            main.post {
                onError(
                    "مش قادر أشغّل موديل الصوت على الموبايل ده — جرّب " +
                        "الموديل الأخف والأسرع من الإعدادات، أو جوجل، " +
                        "أو النوتة (كتابة أو مايك الكيبورد)، أو اليدوي"
                )
            }
            return
        }
        engine = eng
        VoiceDiagnostics.recordModel(
            context,
            "الموديل اتحمّل (${modelFile.name}، " +
                "${modelFile.length() / (1024 * 1024)} ميجا) في " +
                "${(System.currentTimeMillis() - loadStart) / 1000.0} ثانية"
        )
        val sampleRate = 16000
        val minBuf = AudioRecord.getMinBufferSize(
            sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT
        )
        // نفس ترتيب Hero Keyboard: VOICE_RECOGNITION وبعده MIC وبعده DEFAULT
        var recorder: AudioRecord? = null
        for (source in intArrayOf(
            MediaRecorder.AudioSource.VOICE_RECOGNITION,
            MediaRecorder.AudioSource.MIC,
            MediaRecorder.AudioSource.DEFAULT
        )) {
            val candidate = try {
                AudioRecord(
                    source, sampleRate,
                    AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                    maxOf(minBuf, sampleRate * 2)
                )
            } catch (e: Exception) { null }
            if (candidate != null &&
                candidate.state == AudioRecord.STATE_INITIALIZED
            ) {
                recorder = candidate
                break
            }
            candidate?.release()
        }
        if (recorder == null || recorder.state != AudioRecord.STATE_INITIALIZED) {
            running = false
            main.post { onError("مش قادر أفتح الميكروفون") }
            return
        }
        main.post { onStatus("🎤 أنا بسمعك… اتكلم (بالموديل، من غير جوجل)") }
        recorder.startRecording()
        val chunk = ShortArray(sampleRate / 10) // 100ms
        var segment = ArrayList<Float>(sampleRate * 30)
        var silenceMs = 0
        var heardSpeech = false
        try {
            while (running) {
                val read = recorder.read(chunk, 0, chunk.size)
                if (read <= 0) continue
                var sumSq = 0.0
                for (i in 0 until read) {
                    val v = chunk[i] / 32768f
                    segment.add(v)
                    sumSq += (v * v).toDouble()
                }
                val rms = sqrt(sumSq / read)
                main.post { onLevel((rms * 400).toInt().coerceIn(0, 100)) }
                if (rms > SPEECH_RMS) { heardSpeech = true; silenceMs = 0 }
                else if (heardSpeech) silenceMs += 100
                val seconds = segment.size / sampleRate
                val cut = heardSpeech && (silenceMs >= SILENCE_CUT_MS || seconds >= MAX_SEGMENT_SEC)
                if (cut) {
                    val samples = segment.toFloatArray()
                    segment = ArrayList(sampleRate * 30)
                    heardSpeech = false; silenceMs = 0
                    main.post { onStatus("⏳ بفرّغ الكلام…") }
                    val t0 = System.currentTimeMillis()
                    // audioCtx متناسب مع طول المقطع زي Hero Keyboard بالظبط —
                    // السياق الكامل (1500) بطيء جداً على الموبايل
                    val raw = try {
                        eng.transcribe(
                            samples, threads = 4, beamSize = 5,
                            audioCtx = audioCtxFor(samples.size)
                        )
                    } catch (e: Throwable) {
                        VoiceDiagnostics.recordModel(
                            context,
                            "فشل التفريغ: ${e.javaClass.simpleName} ${e.message ?: ""}"
                        )
                        null
                    }
                    val secs = samples.size / 16000.0
                    VoiceDiagnostics.recordModel(
                        context,
                        "تفريغ ${"%.1f".format(secs)} ثانية صوت في " +
                            "${(System.currentTimeMillis() - t0) / 1000.0} ثانية" +
                            if (raw == null) " — وفشل" else ""
                    )
                    val text = raw?.trim()
                    if (raw == null) {
                        // مفيش فشل صامت
                        main.post {
                            onError(
                                "حصلت مشكلة أثناء تحويل الصوت لنص — جرّب تاني، " +
                                    "أو الموديل الأخف، أو النوتة، أو اليدوي"
                            )
                        }
                    } else if (!text.isNullOrBlank()) {
                        main.post { onSegment(text) }
                    }
                    if (running) main.post {
                        onStatus("🎤 أنا بسمعك… كمّل (بالموديل، من غير جوجل)")
                    }
                } else if (!heardSpeech && seconds > 3) {
                    // سكوت طويل من غير كلام: ما نكبّرش الذاكرة
                    segment = ArrayList(sampleRate * 30)
                }
            }
        } catch (e: Throwable) {
            VoiceDiagnostics.recordModel(
                context, "التسجيل وقف: ${e.javaClass.simpleName} ${e.message ?: ""}"
            )
            if (running) main.post { onError("التسجيل وقف: ${e.message}") }
        } finally {
            try { recorder.stop() } catch (e: Exception) { }
            recorder.release()
            main.post { onLevel(0) }
        }
    }

    private fun ArrayList<Float>.toFloatArray(): FloatArray {
        val out = FloatArray(size)
        for (i in indices) out[i] = this[i]
        return out
    }

    companion object {
        private const val SPEECH_RMS = 0.012
        private const val SILENCE_CUT_MS = 1800
        // نافذة Whisper ٣٠ ثانية — نفس حد Hero Keyboard
        private const val MAX_SEGMENT_SEC = 28

        /** نفس معادلة Hero Keyboard لسياق الصوت المختصر. */
        fun audioCtxFor(sampleCount: Int): Int {
            val seconds = sampleCount.toDouble() / 16000
            return (seconds * 50 + 64).toInt().coerceIn(256, 1500)
        }

        // كاش محرك واحد بمفتاح المسار+الحجم+وقت التعديل، زي الكيبورد
        @Volatile private var cached: WhisperEngine? = null
        @Volatile private var cachedKey: String = ""

        @Synchronized
        fun cachedEngine(modelFile: java.io.File): WhisperEngine? {
            val key = modelFile.absolutePath + "|" + modelFile.length() +
                "|" + modelFile.lastModified()
            if (cached != null && cachedKey == key) return cached
            cached?.close()
            cached = WhisperEngine.create(modelFile)
            cachedKey = if (cached != null) key else ""
            return cached
        }

        @Synchronized
        fun releaseCachedEngine() {
            cached?.close()
            cached = null
            cachedKey = ""
        }
    }
}
