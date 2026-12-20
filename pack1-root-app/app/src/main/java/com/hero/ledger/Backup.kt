package com.hero.ledger

import org.json.JSONArray
import org.json.JSONObject

/** نسخة احتياطية JSON بسيطة: تصدير بالمشاركة واستيراد من ملف. */
object Backup {

    data class FullBackup(
        val entries: List<Entry>,
        val production: List<ProductionEntry> = emptyList(),
        val machines: List<String> = MachineSettings.DEFAULT_MACHINES,
        val divisor: Double = MachineSettings.DEFAULT_DIVISOR,
        val inactiveMachines: List<String> = emptyList()
    )

    fun export(entries: List<Entry>): ByteArray = exportFull(FullBackup(entries))

    fun exportFull(backup: FullBackup): ByteArray {
        val entries = backup.entries
        val array = JSONArray()
        for (e in entries) {
            array.put(
                JSONObject()
                    .put("name", e.name)
                    .put("amount", e.amount)
                    .put("ts", e.timestamp)
                    .put("note", e.note)
                    .put("production", e.production)
            )
        }
        val productionArray = JSONArray()
        for (e in backup.production) {
            productionArray.put(
                JSONObject()
                    .put("machine", e.machine)
                    .put("kg", e.kg)
                    .put("ts", e.timestamp)
                    .put("note", e.note)
                    .put("color", e.color)
            )
        }
        val machinesArray = JSONArray()
        backup.machines.forEach { machinesArray.put(it) }
        val inactiveArray = JSONArray()
        backup.inactiveMachines.forEach { inactiveArray.put(it) }
        val root = JSONObject()
            .put("app", "Hero دفتر")
            .put("version", 4)
            .put("entries", array)
            .put("production_entries", productionArray)
            .put("machines", machinesArray)
            .put("inactive_machines", inactiveArray)
            .put("divisor", backup.divisor)
        return root.toString(2).toByteArray(Charsets.UTF_8)
    }

    fun parse(bytes: ByteArray): List<Entry> = parseFull(bytes).entries

    fun parseFull(bytes: ByteArray): FullBackup {
        val root = JSONObject(String(bytes, Charsets.UTF_8))
        val array = root.getJSONArray("entries")
        val result = mutableListOf<Entry>()
        for (i in 0 until array.length()) {
            val obj = array.getJSONObject(i)
            val name = obj.optString("name").trim()
            val amount = obj.optLong("amount", -1)
            val ts = obj.optLong("ts", 0)
            // نسخ قديمة بلا حقل إنتاج: صفر. إنتاج سالب في ملف تالف: صفر بدل رفض العملية.
            val production = obj.optLong("production", 0).coerceAtLeast(0)
            if (name.isNotEmpty() && amount >= 0 && ts > 0) {
                result.add(
                    Entry(
                        name = name, amount = amount, timestamp = ts,
                        note = obj.optString("note"), production = production
                    )
                )
            }
        }
        val production = mutableListOf<ProductionEntry>()
        val productionArray = root.optJSONArray("production_entries")
        if (productionArray != null) {
            for (i in 0 until productionArray.length()) {
                val obj = productionArray.getJSONObject(i)
                val machine = obj.optString("machine").trim()
                val kg = obj.optDouble("kg", -1.0)
                val ts = obj.optLong("ts", 0)
                if (machine.isNotEmpty() && kg >= 0 && ts > 0) {
                    production.add(
                        ProductionEntry(
                            machine = machine, kg = kg, timestamp = ts,
                            note = obj.optString("note"),
                            color = obj.optString("color").trim()
                        )
                    )
                }
            }
        }
        val machines = mutableListOf<String>()
        val machinesArray = root.optJSONArray("machines")
        if (machinesArray != null) {
            for (i in 0 until machinesArray.length()) {
                val name = machinesArray.optString(i).trim()
                if (name.isNotEmpty() && name !in machines) machines.add(name)
            }
        }
        val inactive = mutableListOf<String>()
        val inactiveArray = root.optJSONArray("inactive_machines")
        if (inactiveArray != null) {
            for (i in 0 until inactiveArray.length()) {
                val name = inactiveArray.optString(i).trim()
                if (name.isNotEmpty() && name in machines && name !in inactive) {
                    inactive.add(name)
                }
            }
        }
        val divisor = root.optDouble("divisor", MachineSettings.DEFAULT_DIVISOR)
        return FullBackup(
            entries = result,
            production = production,
            machines = if (machines.isEmpty()) {
                MachineSettings.DEFAULT_MACHINES
            } else machines,
            divisor = if (divisor > 0) divisor else MachineSettings.DEFAULT_DIVISOR,
            inactiveMachines = inactive
        )
    }
}

/** تذكير النسخة الاحتياطية: كل ٣٠ يوم، وتأجيل ٧ أيام عند الإغلاق. */
object BackupReminder {
    const val REMIND_AFTER_MS = 30L * 24 * 60 * 60 * 1000
    const val SNOOZE_MS = 7L * 24 * 60 * 60 * 1000

    fun shouldShow(
        now: Long, lastBackupAt: Long, snoozeUntil: Long, hasEntries: Boolean
    ): Boolean {
        if (!hasEntries) return false
        if (now < snoozeUntil) return false
        return lastBackupAt <= 0L || now - lastBackupAt >= REMIND_AFTER_MS
    }
}
