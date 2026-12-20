package com.hero.ledger

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** تخزين محلي فقط على الموبايل — بدون حساب وبدون سحابة. */
class LedgerDb(context: Context) : SQLiteOpenHelper(context, "hero_ledger.db", null, DB_VERSION) {

    private val appContext: Context = context.applicationContext

    /**
     * بعد أي حفظ/تعديل/حذف: حدّث ملفات مجلد التنزيلات تلقائياً، ولو التاريخ
     * كشفه اتبعت تيليجرام قبل كده، حط كشف معدّل في الطابور (0.1.11).
     */
    private fun afterMutation(timestamps: List<Long>) {
        try {
            DownloadsSync.scheduleRefresh(appContext, timestamps)
        } catch (_: Exception) {
            // الحفظ التلقائي لا يعطّل حفظ العملية نفسها أبداً
        }
        try {
            HomeWidgetProvider.update(appContext)
        } catch (_: Exception) {
        }
        try {
            AutoSender.onDataChanged(appContext, timestamps)
        } catch (_: Exception) {
            // إعادة الإرسال لا تعطّل حفظ العملية نفسها أبداً
        }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "name TEXT NOT NULL, " +
                "amount INTEGER NOT NULL, " +
                "ts INTEGER NOT NULL, " +
                "note TEXT NOT NULL DEFAULT '', " +
                "production INTEGER NOT NULL DEFAULT 0)"
        )
        db.execSQL("CREATE INDEX idx_entries_ts ON entries(ts)")
        db.execSQL(CREATE_PRODUCTION_TABLE)
        db.execSQL("CREATE INDEX idx_production_ts ON production_entries(ts)")
        // تعلّم الأسماء: صياغة سمعها التطبيق ← الصياغة الصحيحة التي أكّدها المستخدم
        db.execSQL(
            "CREATE TABLE name_aliases (" +
                "alias_norm TEXT PRIMARY KEY, " +
                "canonical TEXT NOT NULL)"
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 0.1.8: عمود إنتاج (عدد فقط) — كل البيانات القديمة تفضل زي ما هي بصفر
        if (oldVersion < 2) {
            db.execSQL(MIGRATION_1_2)
        }
        // 0.1.9: إنتاج المكن بالوزن في جدول لوحده — المصاريف ما تتلمسش
        if (oldVersion < 3) {
            db.execSQL(CREATE_PRODUCTION_TABLE)
            db.execSQL("CREATE INDEX IF NOT EXISTS idx_production_ts ON production_entries(ts)")
        }
        // 0.1.11: لون الشغل اختياري في سطر الإنتاج
        if (oldVersion < 4) {
            db.execSQL(MIGRATION_3_4)
        }
    }

    companion object {
        const val DB_VERSION = 4
        /** جملة ترحيل 1 ← 2 (مختبَرة). */
        const val MIGRATION_1_2 =
            "ALTER TABLE entries ADD COLUMN production INTEGER NOT NULL DEFAULT 0"
        const val CREATE_PRODUCTION_TABLE =
            "CREATE TABLE IF NOT EXISTS production_entries (" +
                "id INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "machine TEXT NOT NULL, " +
                "kg REAL NOT NULL DEFAULT 0, " +
                "ts INTEGER NOT NULL, " +
                "note TEXT NOT NULL DEFAULT '', " +
                "color TEXT NOT NULL DEFAULT '')"
        /** جملة ترحيل 3 ← 4: عمود اللون (مختبَرة). */
        const val MIGRATION_3_4 =
            "ALTER TABLE production_entries ADD COLUMN color TEXT NOT NULL DEFAULT ''"
    }

    fun insert(entry: Entry, keepId: Boolean = false): Long {
        val values = ContentValues().apply {
            if (keepId && entry.id > 0) put("id", entry.id)
            put("name", entry.name.trim())
            put("amount", entry.amount)
            put("ts", entry.timestamp)
            put("note", entry.note.trim())
            put("production", entry.production.coerceAtLeast(0))
        }
        val id = writableDatabase.insertWithOnConflict(
            "entries", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        afterMutation(listOf(entry.timestamp))
        return id
    }

    fun insertAll(entries: List<Entry>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (e in entries) {
                val values = ContentValues().apply {
                    put("name", e.name.trim()); put("amount", e.amount)
                    put("ts", e.timestamp); put("note", e.note.trim())
                    put("production", e.production.coerceAtLeast(0))
                }
                db.insert("entries", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        afterMutation(entries.map { it.timestamp })
    }

    fun update(entry: Entry) {
        val values = ContentValues().apply {
            put("name", entry.name.trim()); put("amount", entry.amount)
            put("ts", entry.timestamp); put("note", entry.note.trim())
            put("production", entry.production.coerceAtLeast(0))
        }
        val oldTs = getById(entry.id)?.timestamp
        writableDatabase.update("entries", values, "id=?", arrayOf(entry.id.toString()))
        afterMutation(listOfNotNull(oldTs, entry.timestamp))
    }

    fun delete(id: Long) {
        val oldTs = getById(id)?.timestamp
        writableDatabase.delete("entries", "id=?", arrayOf(id.toString()))
        afterMutation(listOfNotNull(oldTs))
    }

    fun getById(id: Long): Entry? {
        readableDatabase.query(
            "entries", arrayOf("id", "name", "amount", "ts", "note", "production"),
            "id=?", arrayOf(id.toString()), null, null, null
        ).use { c ->
            return if (c.moveToFirst()) rowToEntry(c) else null
        }
    }

    /** العمليات من الأحدث يوماً، وداخل اليوم بترتيب الإملاء (تصاعدي). */
    fun query(
        period: Period, search: String,
        weekStartDay: Int = java.util.Calendar.SATURDAY
    ): List<Entry> {
        val where = StringBuilder()
        val args = mutableListOf<String>()
        period.startMillis(weekStartDay = weekStartDay)?.let {
            where.append("ts>=?")
            args.add(it.toString())
        }
        val q = search.trim()
        if (q.isNotEmpty()) {
            if (where.isNotEmpty()) where.append(" AND ")
            where.append("name LIKE ?")
            args.add("%$q%")
        }
        val result = mutableListOf<Entry>()
        readableDatabase.query(
            "entries", arrayOf("id", "name", "amount", "ts", "note", "production"),
            if (where.isEmpty()) null else where.toString(),
            if (args.isEmpty()) null else args.toTypedArray(),
            null, null, "ts DESC, id DESC"
        ).use { c ->
            while (c.moveToNext()) result.add(rowToEntry(c))
        }
        // إعادة ترتيب: الأيام تنازلياً، وداخل كل يوم تصاعدياً بترتيب التسجيل
        return result
            .groupBy { Format.startOfDay(it.timestamp) }
            .entries.sortedByDescending { it.key }
            .flatMap { (_, dayEntries) -> dayEntries.sortedWith(compareBy({ it.timestamp }, { it.id })) }
    }

    fun all(): List<Entry> = query(Period.ALL, "").sortedWith(compareBy({ it.timestamp }, { it.id }))

    fun distinctNames(): List<String> {
        val names = mutableListOf<String>()
        readableDatabase.rawQuery(
            "SELECT name, COUNT(*) c FROM entries GROUP BY name ORDER BY c DESC, MAX(ts) DESC", null
        ).use { c -> while (c.moveToNext()) names.add(c.getString(0)) }
        return names
    }

    /** عمليات يوم معيّن — لكشف التكرار المحتمل في المراجعة. */
    fun entriesOnDay(dayTs: Long): List<Entry> {
        val start = Format.startOfDay(dayTs)
        val end = start + 24L * 60 * 60 * 1000
        val result = mutableListOf<Entry>()
        readableDatabase.query(
            "entries", arrayOf("id", "name", "amount", "ts", "note", "production"),
            "ts>=? AND ts<?", arrayOf(start.toString(), end.toString()),
            null, null, "ts ASC"
        ).use { c -> while (c.moveToNext()) result.add(rowToEntry(c)) }
        return result
    }

    /** حفظ تصحيح اسم: الصياغة المسموعة تشير للصياغة الصحيحة بعد كده. */
    fun rememberNameCorrection(heardName: String, canonicalName: String) {
        val aliasNorm = NameNormalizer.normalizeName(heardName)
        val canonical = canonicalName.trim()
        if (aliasNorm.isEmpty() || canonical.isEmpty()) return
        if (NameNormalizer.normalizeName(canonical) == aliasNorm && canonical == heardName.trim()) return
        val values = ContentValues().apply {
            put("alias_norm", aliasNorm)
            put("canonical", canonical)
        }
        writableDatabase.insertWithOnConflict(
            "name_aliases", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
    }

    /** الصياغة الصحيحة المتعلَّمة لاسم مسموع، إن وُجدت. */
    fun learnedCanonical(heardName: String): String? {
        val aliasNorm = NameNormalizer.normalizeName(heardName)
        if (aliasNorm.isEmpty()) return null
        readableDatabase.query(
            "name_aliases", arrayOf("canonical"), "alias_norm=?",
            arrayOf(aliasNorm), null, null, null
        ).use { c -> return if (c.moveToFirst()) c.getString(0) else null }
    }

    /** الأسماء المعروفة بصياغتها الصحيحة — للإكمال التلقائي والاقتراحات. */
    fun canonicalNames(): List<String> {
        val names = distinctNames().toMutableList()
        readableDatabase.query(
            "name_aliases", arrayOf("canonical"), null, null, null, null, null
        ).use { c ->
            while (c.moveToNext()) {
                val canonical = c.getString(0)
                if (names.none {
                        NameNormalizer.normalizeName(it) == NameNormalizer.normalizeName(canonical)
                    }
                ) names.add(canonical)
            }
        }
        return names
    }

    fun existsExact(entry: Entry): Boolean {
        readableDatabase.query(
            "entries", arrayOf("id"), "name=? AND amount=? AND ts=? AND production=?",
            arrayOf(
                entry.name.trim(), entry.amount.toString(),
                entry.timestamp.toString(), entry.production.toString()
            ),
            null, null, null
        ).use { return it.moveToFirst() }
    }


    // ---------- إنتاج المكن بالوزن (0.1.9) ----------

    fun insertProduction(entry: ProductionEntry, keepId: Boolean = false): Long {
        val values = ContentValues().apply {
            if (keepId && entry.id > 0) put("id", entry.id)
            put("machine", entry.machine.trim().ifBlank { "مكنة 1" })
            put("kg", entry.kg.coerceAtLeast(0.0))
            put("ts", entry.timestamp)
            put("note", entry.note.trim())
            put("color", entry.color.trim())
        }
        val id = writableDatabase.insertWithOnConflict(
            "production_entries", null, values, SQLiteDatabase.CONFLICT_REPLACE
        )
        afterMutation(listOf(entry.timestamp))
        return id
    }

    fun insertAllProduction(entries: List<ProductionEntry>) {
        if (entries.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (e in entries) {
                val values = ContentValues().apply {
                    put("machine", e.machine.trim().ifBlank { "مكنة 1" })
                    put("kg", e.kg.coerceAtLeast(0.0))
                    put("ts", e.timestamp)
                    put("note", e.note.trim())
                    put("color", e.color.trim())
                }
                db.insert("production_entries", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        afterMutation(entries.map { it.timestamp })
    }

    fun updateProduction(entry: ProductionEntry) {
        val oldTs = productionById(entry.id)?.timestamp
        val values = ContentValues().apply {
            put("machine", entry.machine.trim().ifBlank { "مكنة 1" })
            put("kg", entry.kg.coerceAtLeast(0.0))
            put("ts", entry.timestamp)
            put("note", entry.note.trim())
            put("color", entry.color.trim())
        }
        writableDatabase.update(
            "production_entries", values, "id=?", arrayOf(entry.id.toString())
        )
        afterMutation(listOfNotNull(oldTs, entry.timestamp))
    }

    fun deleteProduction(id: Long) {
        val oldTs = productionById(id)?.timestamp
        writableDatabase.delete("production_entries", "id=?", arrayOf(id.toString()))
        afterMutation(listOfNotNull(oldTs))
    }

    fun productionById(id: Long): ProductionEntry? {
        readableDatabase.query(
            "production_entries", arrayOf("id", "machine", "kg", "ts", "note", "color"),
            "id=?", arrayOf(id.toString()), null, null, null
        ).use { c -> return if (c.moveToFirst()) rowToProduction(c) else null }
    }

    fun allProduction(): List<ProductionEntry> {
        val result = mutableListOf<ProductionEntry>()
        readableDatabase.query(
            "production_entries", arrayOf("id", "machine", "kg", "ts", "note", "color"),
            null, null, null, null, "ts ASC, id ASC"
        ).use { c -> while (c.moveToNext()) result.add(rowToProduction(c)) }
        return result
    }

    fun productionInRange(start: Long?, endExclusive: Long?): List<ProductionEntry> =
        ProductionMath.inRange(allProduction(), start, endExclusive)

    private fun rowToProduction(c: android.database.Cursor): ProductionEntry =
        ProductionEntry(
            id = c.getLong(0),
            machine = c.getString(1) ?: "مكنة 1",
            kg = c.getDouble(2),
            timestamp = c.getLong(3),
            note = c.getString(4) ?: "",
            color = if (c.columnCount > 5 && !c.isNull(5)) c.getString(5) ?: "" else ""
        )

    private fun rowToEntry(c: android.database.Cursor): Entry = Entry(
        id = c.getLong(0),
        name = c.getString(1),
        amount = c.getLong(2),
        timestamp = c.getLong(3),
        note = c.getString(4) ?: "",
        production = if (c.columnCount > 5 && !c.isNull(5)) c.getLong(5) else 0
    )
}
