package com.hero.ledger

import android.content.Context
import com.hero.ledger.whisper.WhisperEngine
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * صوت مستقل عن جوجل (0.1.11): موديل Whisper مصري يتنزّل مرة واحدة
 * بالإنترنت (مش جوه الـ APK) وبعدها التسجيل يشتغل على الموبايل نفسه
 * حتى لو مفيش خدمة تحويل كلام جوجل. مفيش أي مفتاح API ولا حساب.
 * المحرك whisper.cpp (MIT) والموديل small مصري مضغوط q8/q5.
 */
object VoiceModel {

    data class Spec(
        val id: String, val fileName: String, val url: String,
        val sizeBytes: Long, val label: String, val sha256: String = ""
    ) {
        val sizeMb: Int get() = (sizeBytes / (1024 * 1024)).toInt()
    }

    val RECOMMENDED = Spec(
        "q8", "small_egy_acft_q8_0.bin",
        "https://huggingface.co/AshrafMMahdy/futo-egyptian-arabic-models/resolve/main/small_egy_acft_q8_0.bin",
        264_464_624L, "الأدق — الموديل المصري الكامل (حوالي 252 ميجا)",
        "fe6a363bd52bb07c968c515d29461ad28c233a283bf51527e2070e931d6470fc"
    )
    val LIGHT = Spec(
        "q5", "small_egy_acft_q5_0.bin",
        "https://huggingface.co/AshrafMMahdy/futo-egyptian-arabic-models/resolve/main/small_egy_acft_q5_0.bin",
        175_209_680L, "الأخف والأسرع — الموديل المصري الخفيف (حوالي 167 ميجا)",
        "1b43329c3a6059da9bfd4643bb64d96688f71589c9a9eca199c695e5611928db"
    )
    val SPECS = listOf(RECOMMENDED, LIGHT)

    /**
     * ترشيح حسب قوة الموبايل: رام قليلة أو جهاز low-RAM = الأخف والأسرع.
     * (مفيش موديل مصري tiny/base منشور في نفس المستودع — اتحققنا؛
     * الأخف المتاح هو q5، والاستيراد يقبل أي GGML أصغر لو عندك.)
     */
    fun recommendedFor(context: Context): Spec {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as? android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024 * 1024)
        val lowRam = am?.isLowRamDevice == true || totalGb < 4.0 ||
            Runtime.getRuntime().availableProcessors() <= 4
        return if (lowRam) LIGHT else RECOMMENDED
    }

    fun deviceHint(context: Context): String {
        val am = context.getSystemService(Context.ACTIVITY_SERVICE)
            as? android.app.ActivityManager
        val info = android.app.ActivityManager.MemoryInfo()
        am?.getMemoryInfo(info)
        val totalGb = info.totalMem / (1024.0 * 1024 * 1024)
        return "رام الموبايل حوالي ${"%.1f".format(totalGb)} جيجا — " +
            if (recommendedFor(context) == LIGHT) {
                "بنرشّح «الأخف والأسرع» (167 ميجا) عشان يشتغل بسلاسة"
            } else {
                "يقدر على «الأدق» (252 ميجا) براحته"
            }
    }

    private const val PREFS = "voice_model"
    const val ENGINE_AUTO = "auto"       // جوجل لو موجود، وإلا الموديل
    const val ENGINE_MODEL = "model"     // الموديل دايماً
    const val ENGINE_GOOGLE = "google"   // جوجل بس
    const val ENGINE_KEYBOARD = "keyboard" // الكيبورد: نوتة بمايك الكيبورد/كتابة

    fun engineChoice(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString("engine", ENGINE_AUTO) ?: ENGINE_AUTO

    fun setEngineChoice(context: Context, choice: String) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit().putString("engine", choice).apply()
    }

    fun dir(context: Context): File =
        File(context.filesDir, "voice-models").apply { mkdirs() }

    fun fileFor(context: Context, spec: Spec): File = File(dir(context), spec.fileName)

    fun downloaded(context: Context): Spec? =
        SPECS.firstOrNull { isValid(fileFor(context, it)) }

    /** الموديل المستورد من الجهاز (0.1.12) — أحمد محمّله أصلاً، مش لازم نت. */
    const val IMPORTED_FILE = "imported_model.bin"
    private const val KEY_IMPORTED_NAME = "imported_name"

    data class ActiveModel(
        val displayName: String, val file: File,
        val sizeBytes: Long, val imported: Boolean
    ) {
        val sizeMb: Int get() = (sizeBytes / (1024 * 1024)).toInt()
    }

    fun importedFile(context: Context): File = File(dir(context), IMPORTED_FILE)

    fun importedName(context: Context): String =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getString(KEY_IMPORTED_NAME, "") ?: ""

    /** الموديل الفعّال: المستورد من الجهاز أولاً، وإلا المنزّل. */
    fun activeModel(context: Context): ActiveModel? {
        val imported = importedFile(context)
        if (isValid(imported)) {
            val name = importedName(context).ifBlank { IMPORTED_FILE }
            return ActiveModel(name, imported, imported.length(), imported = true)
        }
        val spec = downloaded(context) ?: return null
        val file = fileFor(context, spec)
        return ActiveModel(spec.fileName, file, file.length(), imported = false)
    }

    fun isReady(context: Context): Boolean =
        activeModel(context) != null && WhisperEngine.isAvailable()

    fun storageBytes(context: Context): Long =
        dir(context).listFiles()?.sumOf { it.length() } ?: 0L

    fun deleteAll(context: Context): Boolean {
        ModelRecorder.releaseCachedEngine()
        var ok = true
        dir(context).listFiles()?.forEach { if (!it.delete()) ok = false }
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(KEY_IMPORTED_NAME).apply()
        return ok
    }

    sealed class ImportResult {
        data class Success(val model: ActiveModel) : ImportResult()
        data class Failure(val message: String) : ImportResult()
    }

    /**
     * استيراد موديل GGML من الجهاز: نسخ لملف مؤقت، فحص رأس وحجم،
     * وبعدين يبقى هو الموديل الفعّال. ملف غلط = رسالة عربية واضحة
     * والموديل القديم ما يتلمسش. Blocking — من خيط خلفي.
     */
    fun importFromStream(
        context: Context,
        input: java.io.InputStream,
        displayName: String,
        sizeHint: Long = -1L,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit = { _, _ -> }
    ): ImportResult {
        val part = File(dir(context), IMPORTED_FILE + ".part")
        return try {
            var done = 0L
            input.use { stream ->
                java.io.FileOutputStream(part).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        val n = stream.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        onProgress(done, sizeHint)
                    }
                }
            }
            val header = ByteArray(48)
            part.inputStream().use { it.read(header) }
            val problem = validateHeader(header, part.length())
            if (problem != null) {
                part.delete()
                return ImportResult.Failure(
                    "الملف ده مش موديل صوت سليم: $problem. " +
                        "اختار ملف موديل Whisper بصيغة .bin (GGML)."
                )
            }
            val target = importedFile(context)
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true); part.delete()
            }
            val cleanName = displayName.trim().ifBlank { IMPORTED_FILE }
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putString(KEY_IMPORTED_NAME, cleanName).apply()
            ImportResult.Success(
                ActiveModel(cleanName, target, target.length(), imported = true)
            )
        } catch (e: Exception) {
            part.delete()
            ImportResult.Failure(
                "استيراد الموديل وقف: ${e.message ?: "مش قادر أقرأ الملف"} — " +
                    "جرب تختار الملف تاني"
            )
        }
    }

    /** فحص رأس GGML — نفس فحص Hero Keyboard. */
    fun validateHeader(header: ByteArray, fileSize: Long): String? {
        if (fileSize < 10L * 1024 * 1024) return "الملف صغير جداً، ده مش موديل صوت كامل"
        if (header.size < 48) return "الملف ناقص أو تالف"
        val buf = ByteBuffer.wrap(header).order(ByteOrder.LITTLE_ENDIAN)
        if (buf.int != 0x67676d6c) return "الملف مش موديل Whisper بصيغة GGML"
        val nVocab = buf.int; val nAudioCtx = buf.int; val nAudioState = buf.int
        buf.int; val nAudioLayer = buf.int; buf.int; val nTextState = buf.int
        buf.int; val nTextLayer = buf.int; val nMels = buf.int
        if (nVocab !in 51000..53000) return "الموديل غير متوافق (vocab)"
        if (nAudioCtx != 1500) return "الموديل غير متوافق (audio context)"
        if (nMels != 80 && nMels != 128) return "الموديل غير متوافق (mels)"
        if (nAudioState !in 256..2048 || nTextState !in 256..2048) return "الموديل غير متوافق (state)"
        if (nAudioLayer !in 1..64 || nTextLayer !in 1..64) return "الموديل غير متوافق (layers)"
        return null
    }

    fun isValid(file: File): Boolean {
        if (!file.isFile || file.length() < 10L * 1024 * 1024) return false
        return try {
            val header = ByteArray(48)
            file.inputStream().use { it.read(header) }
            validateHeader(header, file.length()) == null
        } catch (e: Exception) { false }
    }

    sealed class DownloadResult {
        data class Success(val spec: Spec) : DownloadResult()
        data class Failure(val message: String) : DownloadResult()
    }

    /**
     * تنزيل مع استئناف (.part + Range) وتقدم. Blocking — من خيط خلفي.
     * لو النت قطع، الجزء اللي نزل يفضل ويكمّل من مكانه المرة الجاية.
     */
    fun download(
        context: Context, spec: Spec,
        onProgress: (doneBytes: Long, totalBytes: Long) -> Unit,
        shouldCancel: () -> Boolean = { false }
    ): DownloadResult {
        val target = fileFor(context, spec)
        if (isValid(target)) return DownloadResult.Success(spec)
        val part = File(dir(context), spec.fileName + ".part")
        var existing = if (part.isFile) part.length() else 0L
        if (existing >= spec.sizeBytes) { part.delete(); existing = 0 }
        return try {
            val conn = (URL(spec.url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 20_000; readTimeout = 60_000
                instanceFollowRedirects = true
                if (existing > 0) setRequestProperty("Range", "bytes=$existing-")
            }
            val code = conn.responseCode
            val append = existing > 0 && code == 206
            if (code !in 200..299) {
                return DownloadResult.Failure("التنزيل فشل (كود $code) — جرب تاني لما النت يبقى كويس")
            }
            if (!append) existing = 0
            var done = existing
            conn.inputStream.use { input ->
                java.io.FileOutputStream(part, append).use { out ->
                    val buf = ByteArray(64 * 1024)
                    while (true) {
                        if (shouldCancel()) {
                            return DownloadResult.Failure(
                                "اتلغى التنزيل — اللي نزل محفوظ وهيكمّل من مكانه لو دوست تنزيل تاني"
                            )
                        }
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n); done += n
                        onProgress(done, spec.sizeBytes)
                    }
                }
            }
            if (done < spec.sizeBytes * 9 / 10) {
                return DownloadResult.Failure(
                    "التنزيل وقف في النص (${done / (1024 * 1024)} من ${spec.sizeMb} ميجا) — " +
                        "دوس تنزيل تاني وهيكمّل من مكانه"
                )
            }
            if (!isValid(part)) {
                part.delete()
                return DownloadResult.Failure("الملف اللي نزل تالف — امسح وحاول تاني")
            }
            if (spec.sha256.isNotBlank() && sha256Of(part) != spec.sha256) {
                part.delete()
                return DownloadResult.Failure(
                    "بصمة الموديل مش مطابقة — التنزيل اتلغى، حاول تاني"
                )
            }
            target.delete()
            if (!part.renameTo(target)) {
                part.copyTo(target, overwrite = true); part.delete()
            }
            DownloadResult.Success(spec)
        } catch (e: Exception) {
            DownloadResult.Failure(
                "التنزيل وقف: ${e.message ?: "مفيش نت"} — اللي نزل محفوظ وهيكمّل من مكانه"
            )
        }
    }

    fun sha256Of(file: File): String {
        val digest = java.security.MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                digest.update(buf, 0, n)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * حالة تنزيل ثابتة تعيش بره الشاشات (0.1.12): الخروج من الشاشة
     * ما بيوقفش التنزيل، والرجوع يلاقي التقدم زي ما هو. ومفيش
     * إعادة تنزيل صامتة لو فيه موديل جاهز أصلاً.
     */
    sealed class DownloadState {
        object Idle : DownloadState()
        data class Running(
            val spec: Spec, val doneBytes: Long, val totalBytes: Long
        ) : DownloadState() {
            val percent: Int
                get() = if (totalBytes > 0) (doneBytes * 100 / totalBytes).toInt() else 0
        }
        data class Done(val spec: Spec) : DownloadState()
        data class Failed(val message: String) : DownloadState()
    }

    @Volatile var downloadState: DownloadState = DownloadState.Idle
        private set
    @Volatile private var cancelRequested = false
    private val stateListeners = mutableListOf<(DownloadState) -> Unit>()

    fun addDownloadListener(listener: (DownloadState) -> Unit) {
        synchronized(stateListeners) { stateListeners.add(listener) }
        listener(downloadState)
    }

    fun removeDownloadListener(listener: (DownloadState) -> Unit) {
        synchronized(stateListeners) { stateListeners.remove(listener) }
    }

    private fun publishState(state: DownloadState) {
        downloadState = state
        val listeners = synchronized(stateListeners) { stateListeners.toList() }
        listeners.forEach { it(state) }
    }

    fun cancelDownload() {
        cancelRequested = true
    }

    /** يبدأ التنزيل في الخلفية — أو يرجع فوراً لو الموديل جاهز/بيتنزّل. */
    fun startDownload(context: Context, spec: Spec): Boolean {
        if (activeModel(context) != null) {
            publishState(DownloadState.Done(spec))
            return false
        }
        if (downloadState is DownloadState.Running) return false
        cancelRequested = false
        publishState(DownloadState.Running(spec, 0, spec.sizeBytes))
        val appContext = context.applicationContext
        Thread {
            val result = download(appContext, spec, { done, total ->
                publishState(DownloadState.Running(spec, done, total))
            }, shouldCancel = { cancelRequested })
            publishState(
                when (result) {
                    is DownloadResult.Success -> DownloadState.Done(result.spec)
                    is DownloadResult.Failure -> DownloadState.Failed(result.message)
                }
            )
        }.apply { isDaemon = true; name = "hero-model-download"; start() }
        return true
    }

    /** قرار المحرك: يرجع true لو هنستخدم الموديل المنزّل. */
    fun shouldUseModel(choice: String, googleAvailable: Boolean, modelReady: Boolean): Boolean =
        when (choice) {
            ENGINE_MODEL -> modelReady
            ENGINE_GOOGLE -> false
            else -> !googleAvailable && modelReady
        }
}
