package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Calendar
import java.util.zip.ZipInputStream

class MonthlyFileTest {

    private fun ts(year: Int, month: Int, day: Int, hour: Int = 10): Long =
        Calendar.getInstance().apply {
            clear()
            set(year, month, day, hour, 0, 0)
        }.timeInMillis

    private fun documentXml(bytes: ByteArray): String {
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                if (entry.name == "word/document.xml") {
                    return String(zip.readBytes(), Charsets.UTF_8)
                }
                entry = zip.nextEntry
            }
        }
        throw AssertionError("no document.xml")
    }

    @Test
    fun monthFileName_singlePerMonth() {
        assertEquals("كشف-ديسمبر-2026.docx", DownloadsFiles.monthFile(2026, 11))
        assertEquals("كشف-يناير-2027.docx", DownloadsFiles.monthFile(2027, 0))
    }

    @Test
    fun monthlyDoc_daySectionsTotalsAndWeekly() {
        // ديسمبر 2026: السبت 19 والاثنين 21 — نفس أسبوع الحساب (سبت-جمعة)
        val entries = listOf(
            Entry(1, "أحمد عادل", 500, ts(2026, 11, 19, 7)),
            Entry(2, "محمد مصطفى", 500, ts(2026, 11, 19, 17)),
            Entry(3, "أحمد عادل", 1000, ts(2026, 11, 21, 9)),
            // شهر تاني — ما يدخلش في مجموع الشهر
            Entry(4, "فلان", 9999, ts(2026, 10, 30, 9))
        )
        val doc = documentXml(
            DocxExporter.buildMonthlyFile(
                2026, 11, ts(2026, 11, 21, 20), entries,
                ReportSettings(title = "كشف مصاريف", supervisor = "مشرف", site = "المصنع"),
                Calendar.SATURDAY
            )
        )
        // عنوان وبيانات ومجموع الشهر (2000 من غير عملية نوفمبر)
        assertTrue(doc.contains("كشف شهر ديسمبر 2026"))
        assertTrue(doc.contains("المشرف: مشرف"))
        assertTrue(doc.contains("المجموع الكلي للشهر: 2,000 جنيه"))
        // ملخص كل شخص في الشهر: أحمد 1500
        assertTrue(doc.contains("ملخص كل شخص في الشهر"))
        assertTrue(doc.contains("1,500"))
        // قسم لكل يوم بجدوله وإجمالي اليوم
        assertTrue(doc.contains(Format.dayLabel(ts(2026, 11, 19))))
        assertTrue(doc.contains(Format.dayLabel(ts(2026, 11, 21))))
        assertTrue(doc.contains("إجمالي اليوم"))
        assertTrue(doc.contains("الاسم"))
        assertTrue(doc.contains("المصاريف (جنيه)"))
        assertTrue(doc.contains("الوقت"))
        // قسم كشف الأسبوع بحساب كل شخص
        assertTrue(doc.contains("كشف الأسبوع — حساب كل شخص لوحده"))
        assertTrue(doc.contains("أحمد عادل"))
        assertTrue(doc.contains("محمد مصطفى"))
    }

    @Test
    fun clutter_ourOldPatternsDeleted() {
        assertTrue(DownloadsFiles.isClutterFile("كشف-يوم-2026-12-19.docx"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-يوم-2026-12-19.txt"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-مصاريف-ديسمبر-2026.docx"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-مصاريف-ديسمبر-2026.txt"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-الأسبوع-2026-12-19.docx"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-أحمد-عادل-أسبوع-2026-12-19.docx"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-مصاريف-2026-12-19.txt"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-الكل-2026-12-19.txt"))
        assertTrue(DownloadsFiles.isClutterFile("كشف-أحمد-عادل-2026-12-19.txt"))
        assertTrue(DownloadsFiles.isClutterFile("hero-ledger-backup-2026-12-19.json"))
        assertTrue(
            DownloadsFiles.isClutterFile(
                "كشف-أي-حاجة.docx", inWeeklySubfolder = true
            )
        )
    }

    @Test
    fun clutter_monthFileBackupAndUserFilesPreserved() {
        assertFalse(DownloadsFiles.isClutterFile("كشف-ديسمبر-2026.docx"))
        assertFalse(DownloadsFiles.isClutterFile(DownloadsFiles.BACKUP_FILE))
        assertFalse(DownloadsFiles.isClutterFile("تقرير-المصنع.docx"))
        assertFalse(DownloadsFiles.isClutterFile("كشف-حسابات-المدير.docx"))
        assertFalse(DownloadsFiles.isClutterFile("صورة.jpg"))
        assertFalse(DownloadsFiles.isClutterFile("ملاحظاتي.txt"))
        assertFalse(
            DownloadsFiles.isClutterFile("ملف-شخصي.docx", inWeeklySubfolder = true)
        )
    }
}
