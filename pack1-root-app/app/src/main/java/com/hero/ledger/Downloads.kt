package com.hero.ledger

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import java.io.File
import java.util.Calendar
import java.util.concurrent.Executors

/**
 * أسماء ملفات مجلد التنزيلات — منطق نقي قابل للاختبار.
 * المجلد الافتراضي: Download/مصاريف المصنع/
 */
object DownloadsFiles {

    const val DEFAULT_FOLDER = "مصاريف المصنع"

    fun dayDocx(dayTs: Long): String = "كشف-يوم-${Format.fileDate(dayTs)}.docx"
    fun dayTxt(dayTs: Long): String = "كشف-يوم-${Format.fileDate(dayTs)}.txt"

    fun monthDocx(year: Int, month: Int): String =
        "كشف-مصاريف-${Format.monthName(month)}-$year.docx"

    fun monthTxt(year: Int, month: Int): String =
        "كشف-مصاريف-${Format.monthName(month)}-$year.txt"

    /** المجلد الفرعي لملفات كشوفات الأسبوع داخل مجلد التنزيلات. */
    const val WEEKLY_SUBFOLDER = "أسبوعي"

    fun weekConsolidatedDocx(weekStartTs: Long): String =
        "كشف-الأسبوع-${Format.fileDate(weekStartTs)}.docx"

    fun weekConsolidatedTxt(weekStartTs: Long): String =
        "كشف-الأسبوع-${Format.fileDate(weekStartTs)}.txt"

    fun personWeekDocx(name: String, weekStartTs: Long): String =
        "كشف-${sanitizeFileNamePart(name)}-أسبوع-${Format.fileDate(weekStartTs)}.docx"

    fun personWeekTxt(name: String, weekStartTs: Long): String =
        "كشف-${sanitizeFileNamePart(name)}-أسبوع-${Format.fileDate(weekStartTs)}.txt"

    fun personWeekPdf(name: String, weekStartTs: Long): String =
        "كشف-${sanitizeFileNamePart(name)}-أسبوع-${Format.fileDate(weekStartTs)}.pdf"

    fun weekConsolidatedPdf(weekStartTs: Long): String =
        "كشف-الأسبوع-${Format.fileDate(weekStartTs)}.pdf"

    /** تنظيف جزء من اسم ملف (اسم شخص) من رموز المسارات. */
    fun sanitizeFileNamePart(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[/\\\\:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), "-")
            .trim('-', ' ')
            .take(50)
        return cleaned.ifBlank { "شخص" }
    }

    /** تنظيف اسم المجلد من رموز المسارات، مع رجوع للافتراضي لو فاضي. */
    fun sanitizeFolder(raw: String): String {
        val cleaned = raw.trim()
            .replace(Regex("[/\\\\:*?\"<>|]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .take(60)
        return cleaned.ifBlank { DEFAULT_FOLDER }
    }

    fun mimeFor(fileName: String): String = when {
        fileName.endsWith(".docx", ignoreCase = true) ->
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
        fileName.endsWith(".pdf", ignoreCase = true) -> "application/pdf"
        fileName.endsWith(".json", ignoreCase = true) -> "application/json"
        else -> "text/plain"
    }

    enum class SaveDecision { UPDATE_IN_PLACE, CREATE_NEW }

    /** لو الملف موجود بنفس الاسم والمجلد نحدّثه في مكانه بدل نسخة (1). */
    fun decide(existingFound: Boolean): SaveDecision =
        if (existingFound) SaveDecision.UPDATE_IN_PLACE else SaveDecision.CREATE_NEW

    /** ملف الشهر الوحيد المحفوظ تلقائياً (0.1.4). مثال: كشف-ديسمبر-2026.docx */
    fun monthFile(year: Int, month: Int): String =
        "كشف-${Format.monthName(month)}-$year.docx"

    /** ملف النسخة الاحتياطية الواحد في المجلد، يتحدّث في مكانه. */
    const val BACKUP_FILE = "نسخة-احتياطية-hero-ledger.json"

    private val monthNamesPattern =
        "(يناير|فبراير|مارس|أبريل|مايو|يونيو|يوليو|أغسطس|سبتمبر|أكتوبر|نوفمبر|ديسمبر)"
    private val datePattern = """\d{4}-\d{2}-\d{2}"""

    /**
     * هل الملف ده من زحمة النسخ القديمة اللي التطبيق نفسه عملها؟
     * بيطابق أنماط أسمائنا المعروفة بس — أي ملف تاني (ملف المستخدم)
     * يفضل زي ما هو. ملف الشهر الحالي والنسخة الاحتياطية ما يتمسوش.
     */
    fun isClutterFile(fileName: String, inWeeklySubfolder: Boolean = false): Boolean {
        val name = fileName.trim()
        if (name == BACKUP_FILE) return false
        if (Regex("^كشف-$monthNamesPattern-\\d{4}\\.docx$").matches(name)) return false
        val patterns = listOf(
            Regex("^كشف-يوم-$datePattern\\.(docx|txt|pdf)$"),
            Regex("^كشف-مصاريف-$monthNamesPattern-\\d{4}\\.(docx|txt|pdf)$"),
            Regex("^كشف-الأسبوع-$datePattern\\.(docx|txt|pdf)$"),
            Regex("^كشف-.+-أسبوع-$datePattern\\.(docx|txt|pdf)$"),
            Regex("^كشف-مصاريف-$datePattern\\.(docx|txt|pdf)$"),
            Regex("^كشف-الكل-$datePattern\\.(docx|txt|pdf)$"),
            Regex("^كشف-.+-$datePattern\\.txt$"),
            Regex("^hero-ledger-backup-$datePattern\\.json$")
        )
        if (patterns.any { it.matches(name) }) return true
        // جوه مجلد «أسبوعي» الفرعي: أي كشف من بتوعنا زحمة قديمة
        if (inWeeklySubfolder &&
            Regex("^كشف-.+\\.(docx|txt|pdf)$").matches(name)
        ) return true
        return false
    }

    /** المسار النسبي داخل التنزيلات كما يحفظه MediaStore. */
    fun relativePath(folder: String, subfolder: String? = null): String {
        val base = "Download/${sanitizeFolder(folder)}"
        return if (subfolder.isNullOrBlank()) "$base/"
        else "$base/${sanitizeFolder(subfolder)}/"
    }
}

/** إعدادات مجلد التنزيلات: الاسم، التفعيل، وآخر حالة حفظ. */
object DownloadsSettings {
    private const val PREFS = "hero_ledger_downloads"
    private const val KEY_FOLDER = "folder_name"
    private const val KEY_ENABLED = "auto_save_enabled"
    private const val KEY_STATUS = "last_status"

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun folderName(context: Context): String =
        DownloadsFiles.sanitizeFolder(
            prefs(context).getString(KEY_FOLDER, DownloadsFiles.DEFAULT_FOLDER)
                ?: DownloadsFiles.DEFAULT_FOLDER
        )

    fun setFolderName(context: Context, name: String) {
        prefs(context).edit()
            .putString(KEY_FOLDER, DownloadsFiles.sanitizeFolder(name)).apply()
    }

    fun enabled(context: Context): Boolean = prefs(context).getBoolean(KEY_ENABLED, true)

    fun setEnabled(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(KEY_ENABLED, on).apply()
    }

    fun lastStatus(context: Context): String =
        prefs(context).getString(KEY_STATUS, "") ?: ""

    fun saveStatus(context: Context, status: String) {
        prefs(context).edit().putString(KEY_STATUS, status).apply()
    }
}

/**
 * الحفظ الفعلي في Download/<المجلد> عبر MediaStore (أندرويد 10+ من غير
 * إذن تخزين). التحديث في نفس الملف: بحث بالمسار النسبي + الاسم وإعادة
 * استخدام الـ Uri، فلا تتولد نسخ «ملف (1)».
 */
object DownloadsSaver {

    sealed class Result {
        data class Ok(val displayPath: String) : Result()
        data class Failed(val arabicReason: String) : Result()
    }

    fun save(
        context: Context, fileName: String, bytes: ByteArray,
        subfolder: String? = null
    ): Result {
        val folder = DownloadsSettings.folderName(context)
        return try {
            if (Build.VERSION.SDK_INT >= 29) {
                saveViaMediaStore(context, folder, fileName, bytes, subfolder)
            } else {
                saveLegacy(folder, fileName, bytes, subfolder)
            }
        } catch (e: Exception) {
            Result.Failed("مش قادر أحفظ في مجلد التنزيلات: ${e.message ?: "خطأ غير معروف"}")
        }
    }

    @android.annotation.TargetApi(29)
    private fun saveViaMediaStore(
        context: Context, folder: String, fileName: String, bytes: ByteArray,
        subfolder: String? = null
    ): Result {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val relativePath = DownloadsFiles.relativePath(folder, subfolder)
        val displayFolder = if (subfolder.isNullOrBlank()) folder
        else "$folder/${DownloadsFiles.sanitizeFolder(subfolder)}"

        // بحث عن نفس الملف لتحديثه في مكانه
        var existingUri: Uri? = null
        resolver.query(
            collection,
            arrayOf(MediaStore.MediaColumns._ID),
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?) AND " +
                "${MediaStore.MediaColumns.DISPLAY_NAME} = ?",
            arrayOf(relativePath, relativePath.trimEnd('/'), fileName),
            null
        )?.use { cursor ->
            if (cursor.moveToFirst()) {
                existingUri = ContentUris.withAppendedId(collection, cursor.getLong(0))
            }
        }

        val uri: Uri = when (DownloadsFiles.decide(existingUri != null)) {
            DownloadsFiles.SaveDecision.UPDATE_IN_PLACE -> existingUri!!
            DownloadsFiles.SaveDecision.CREATE_NEW -> {
                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                    put(MediaStore.MediaColumns.MIME_TYPE, DownloadsFiles.mimeFor(fileName))
                    put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                    put(MediaStore.MediaColumns.IS_PENDING, 1)
                }
                resolver.insert(collection, values)
                    ?: return Result.Failed(
                        "مش قادر أنشئ ملف «$fileName» في مجلد «$folder» بالتنزيلات"
                    )
            }
        }

        val stream = resolver.openOutputStream(uri, "wt")
            ?: return Result.Failed("مش قادر أكتب ملف «$fileName» في التنزيلات")
        stream.use { it.write(bytes) }

        // إنهاء حالة الانتظار للملف الجديد حتى يظهر في تطبيق الملفات
        try {
            val done = ContentValues().apply {
                put(MediaStore.MediaColumns.IS_PENDING, 0)
            }
            resolver.update(uri, done, null, null)
        } catch (_: Exception) {
        }
        return Result.Ok("التنزيلات/$displayFolder/$fileName")
    }

    @Suppress("DEPRECATION")
    private fun saveLegacy(
        folder: String, fileName: String, bytes: ByteArray,
        subfolder: String? = null
    ): Result {
        // أندرويد 8/9: الكتابة المباشرة قد تُرفض من غير إذن — نجرّب ونبلّغ بوضوح
        val base = File(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            folder
        )
        val dir = if (subfolder.isNullOrBlank()) base
        else File(base, DownloadsFiles.sanitizeFolder(subfolder))
        val displayFolder = if (subfolder.isNullOrBlank()) folder
        else "$folder/${DownloadsFiles.sanitizeFolder(subfolder)}"
        if (!dir.exists() && !dir.mkdirs()) {
            return Result.Failed(
                "مش قادر أنشئ مجلد «$folder» في التنزيلات على إصدار الأندرويد ده"
            )
        }
        File(dir, fileName).writeBytes(bytes)
        return Result.Ok("التنزيلات/$displayFolder/$fileName")
    }
}

/**
 * مزامنة ملفات المجلد تلقائياً بعد كل حفظ/تعديل/حذف، ونسخ من كل تصدير
 * يدوي وإرسال تيليجرام. الشغل في خيط خلفي واحد، والفشل يتسجل كحالة
 * عربية واضحة في الإعدادات من غير ما يعطّل حفظ العملية نفسها.
 */
object DownloadsSync {

    private val executor = Executors.newSingleThreadExecutor()
    @Volatile
    private var refreshQueued = false
    private val pendingDays = mutableSetOf<Long>()

    /** جدولة تحديث ملفات النهاردة والشهر الحالي + أيام/شهور العمليات المتأثرة. */
    fun scheduleRefresh(context: Context, affectedTimestamps: List<Long> = emptyList()) {
        if (!DownloadsSettings.enabled(context)) return
        val appContext = context.applicationContext
        synchronized(pendingDays) {
            affectedTimestamps.forEach { pendingDays.add(Format.startOfDay(it)) }
            if (refreshQueued) return
            refreshQueued = true
        }
        executor.execute {
            val days: Set<Long>
            synchronized(pendingDays) {
                days = pendingDays.toSet()
                pendingDays.clear()
                refreshQueued = false
            }
            try {
                refreshNow(appContext, days)
            } catch (e: Exception) {
                DownloadsSettings.saveStatus(
                    appContext,
                    "⚠️ فشل الحفظ التلقائي في التنزيلات: ${e.message ?: "خطأ غير معروف"}"
                )
            }
        }
    }

    /**
     * من 0.1.4: المشاركة اليدوية وإرسال تيليجرام ما بيسيبوش نسخ في
     * المجلد (كانت الزحمة). الدالتين دول بقوا بلا أثر عشان كل أماكن
     * النداء تفضل شغالة من غير نسخ.
     */
    @Suppress("UNUSED_PARAMETER")
    fun saveCopy(
        context: Context, fileName: String, bytes: ByteArray,
        subfolder: String? = null
    ) {
        // لا نسخ في المجلد من المشاركة/الإرسال — ملف الشهر الواحد بس
    }

    @Suppress("UNUSED_PARAMETER")
    fun saveTextCopy(
        context: Context, fileName: String, text: String,
        subfolder: String? = null
    ) {
        // لا نسخ في المجلد من المشاركة/الإرسال — ملف الشهر الواحد بس
    }

    /** النسخة الاحتياطية: ملف واحد في المجلد يتحدّث في مكانه عند التصدير. */
    fun saveBackup(context: Context, bytes: ByteArray) {
        val appContext = context.applicationContext
        val copy = bytes.copyOf()
        executor.execute {
            DownloadsSaver.save(appContext, DownloadsFiles.BACKUP_FILE, copy)
        }
    }

    /**
     * تنضيف مرة واحدة (أول تشغيل 0.1.4): حذف ملفات الزحمة اللي
     * النسخ القديمة عملتها في مجلد التنزيلات، بأنماط أسمائنا بس.
     * بيحط علامة إشعار مرة واحدة تعرضها الرئيسية.
     */
    fun runCleanupIfNeeded(context: Context) {
        val appContext = context.applicationContext
        val prefs = appContext.getSharedPreferences(
            "hero_ledger_downloads", Context.MODE_PRIVATE
        )
        if (prefs.getBoolean(KEY_CLEANUP_DONE, false)) return
        executor.execute {
            try {
                val deleted = DownloadsCleanup.clean(appContext)
                prefs.edit()
                    .putBoolean(KEY_CLEANUP_DONE, true)
                    .putBoolean(KEY_CLEANUP_NOTICE, deleted > 0)
                    .apply()
                if (DownloadsSettings.enabled(appContext)) {
                    scheduleRefresh(appContext)
                }
            } catch (_: Exception) {
                // هنحاول تاني التشغيل الجاي — من غير ما نعطّل التطبيق
            }
        }
    }

    /** هل فيه إشعار تنضيف لسه ما اتعرضش؟ بيستهلكه مرة واحدة. */
    fun consumeCleanupNotice(context: Context): Boolean {
        val prefs = context.getSharedPreferences(
            "hero_ledger_downloads", Context.MODE_PRIVATE
        )
        val pending = prefs.getBoolean(KEY_CLEANUP_NOTICE, false)
        if (pending) prefs.edit().putBoolean(KEY_CLEANUP_NOTICE, false).apply()
        return pending
    }

    private const val KEY_CLEANUP_DONE = "clutter_cleanup_014_done"
    private const val KEY_CLEANUP_NOTICE = "clutter_cleanup_notice"

    /** فتح مجلد التنزيلات في تطبيق الملفات. false لو ما نفعش على الجهاز ده. */
    fun openFolder(context: Context): Boolean {
        val folder = DownloadsSettings.folderName(context)
        val docId = "primary:Download/$folder"
        val uri = Uri.parse(
            "content://com.android.externalstorage.documents/document/" +
                Uri.encode(docId)
        )
        val intents = listOf(
            android.content.Intent(android.content.Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "vnd.android.document/directory")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            },
            android.content.Intent(android.app.DownloadManager.ACTION_VIEW_DOWNLOADS)
        )
        for (intent in intents) {
            try {
                context.startActivity(intent)
                return true
            } catch (_: Exception) {
            }
        }
        return false
    }

    private fun refreshNow(context: Context, affectedDays: Set<Long>) {
        if (!DownloadsSettings.enabled(context)) return
        val db = LedgerDb(context)
        val all = db.all()
        val now = System.currentTimeMillis()
        val settings = ReportSettings.load(context)
        val weekStartDay = WeekSettings.startDay(context)
        val failures = mutableListOf<String>()
        var savedCount = 0

        // ملف واحد لكل شهر: الحالي دايماً + شهر أي يوم متأثر،
        // بيتحدّث في مكانه بعد كل حفظ/تعديل/حذف
        val months = mutableSetOf<Pair<Int, Int>>()
        val cal = Calendar.getInstance()
        months.add(cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH))
        for (day in affectedDays) {
            cal.timeInMillis = day
            months.add(cal.get(Calendar.YEAR) to cal.get(Calendar.MONTH))
        }
        for ((year, month) in months) {
            val bytes = DocxExporter.buildMonthlyFile(
                year, month, now, all, settings, weekStartDay,
                allProduction = db.allProduction(),
                divisor = MachineSettings.divisor(context)
            )
            when (val result = DownloadsSaver.save(
                context, DownloadsFiles.monthFile(year, month), bytes
            )) {
                is DownloadsSaver.Result.Ok -> savedCount++
                is DownloadsSaver.Result.Failed -> failures.add(result.arabicReason)
            }
        }

        val folder = DownloadsSettings.folderName(context)
        DownloadsSettings.saveStatus(
            context,
            if (failures.isEmpty()) {
                "✅ آخر حفظ تلقائي: التنزيلات/$folder — ملف واحد لكل شهر، " +
                    "اتحدّث ${Format.dayLabel(now)} ${Format.time(now)}"
            } else {
                "⚠️ الحفظ التلقائي في التنزيلات فشل: ${failures.first()}"
            }
        )
    }
}

/**
 * حذف ملفات الزحمة القديمة من مجلد التنزيلات (ومجلد «أسبوعي» الفرعي)
 * بأنماط أسماء التطبيق المعروفة بس — ملفات المستخدم ما بتتمسش.
 */
object DownloadsCleanup {

    fun clean(context: Context): Int {
        val folder = DownloadsSettings.folderName(context)
        return if (Build.VERSION.SDK_INT >= 29) {
            cleanViaMediaStore(context, folder)
        } else {
            cleanLegacy(folder)
        }
    }

    @android.annotation.TargetApi(29)
    private fun cleanViaMediaStore(context: Context, folder: String): Int {
        val resolver = context.contentResolver
        val collection = MediaStore.Downloads.EXTERNAL_CONTENT_URI
        val paths = listOf(
            DownloadsFiles.relativePath(folder),
            DownloadsFiles.relativePath(folder).trimEnd('/'),
            DownloadsFiles.relativePath(folder, DownloadsFiles.WEEKLY_SUBFOLDER),
            DownloadsFiles.relativePath(folder, DownloadsFiles.WEEKLY_SUBFOLDER)
                .trimEnd('/')
        )
        var deleted = 0
        val toDelete = mutableListOf<Uri>()
        resolver.query(
            collection,
            arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.RELATIVE_PATH
            ),
            "${MediaStore.MediaColumns.RELATIVE_PATH} IN (?, ?, ?, ?)",
            paths.toTypedArray(),
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val nameIdx = cursor.getColumnIndexOrThrow(
                MediaStore.MediaColumns.DISPLAY_NAME
            )
            val pathIdx = cursor.getColumnIndexOrThrow(
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            while (cursor.moveToNext()) {
                val name = cursor.getString(nameIdx) ?: continue
                val path = cursor.getString(pathIdx) ?: ""
                val inWeekly = path.trimEnd('/').endsWith(
                    DownloadsFiles.WEEKLY_SUBFOLDER
                )
                if (DownloadsFiles.isClutterFile(name, inWeekly)) {
                    toDelete.add(
                        ContentUris.withAppendedId(collection, cursor.getLong(idIdx))
                    )
                }
            }
        }
        for (uri in toDelete) {
            try {
                if (resolver.delete(uri, null, null) > 0) deleted++
            } catch (_: Exception) {
                // ملف ما اتمسحش (ملكية/إذن) — نكمّل الباقي
            }
        }
        return deleted
    }

    @Suppress("DEPRECATION")
    private fun cleanLegacy(folder: String): Int {
        val base = File(
            Environment.getExternalStoragePublicDirectory(
                Environment.DIRECTORY_DOWNLOADS
            ),
            folder
        )
        var deleted = 0
        base.listFiles()?.forEach { file ->
            if (file.isFile && DownloadsFiles.isClutterFile(file.name, false)) {
                if (file.delete()) deleted++
            }
        }
        val weekly = File(base, DownloadsFiles.WEEKLY_SUBFOLDER)
        weekly.listFiles()?.forEach { file ->
            if (file.isFile && DownloadsFiles.isClutterFile(file.name, true)) {
                if (file.delete()) deleted++
            }
        }
        return deleted
    }
}
