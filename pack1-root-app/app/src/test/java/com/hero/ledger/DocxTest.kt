package com.hero.ledger

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class DocxTest {

    private fun unzip(bytes: ByteArray): Map<String, String> {
        val parts = mutableMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            var entry = zip.nextEntry
            while (entry != null) {
                parts[entry.name] = String(zip.readBytes(), Charsets.UTF_8)
                entry = zip.nextEntry
            }
        }
        return parts
    }

    @Test
    fun docx_containsTableTotalAndRtl() {
        val now = System.currentTimeMillis()
        val rows = listOf(
            Entry(1, "أحمد عادل", 500, now),
            Entry(2, "محمد مصطفى", 500, now + 60_000),
            Entry(3, "فلان", 1000, now + 120_000)
        )
        val bytes = DocxExporter.build("يوم الاختبار", now, rows)
        assertTrue(bytes.isNotEmpty())
        // ملف zip صالح (docx)
        assertEquals('P'.code.toByte(), bytes[0])
        assertEquals('K'.code.toByte(), bytes[1])

        val parts = unzip(bytes)
        assertTrue(parts.containsKey("[Content_Types].xml"))
        assertTrue(parts.containsKey("_rels/.rels"))
        assertTrue(parts.containsKey("word/document.xml"))

        val doc = parts["word/document.xml"]!!
        // العنوان والفترة
        assertTrue(doc.contains("كشف مصاريف"))
        assertTrue(doc.contains("يوم الاختبار"))
        // الأسماء والمبالغ
        assertTrue(doc.contains("أحمد عادل"))
        assertTrue(doc.contains("محمد مصطفى"))
        assertTrue(doc.contains("فلان"))
        assertTrue(doc.contains("500"))
        assertTrue(doc.contains("1,000"))
        // الإجمالي 2000
        assertTrue(doc.contains("الإجمالي"))
        assertTrue(doc.contains("2,000"))
        // أعمدة الجدول
        assertTrue(doc.contains("الاسم"))
        assertTrue(doc.contains("المصاريف (جنيه)"))
        assertTrue(!doc.contains("الإنتاج (قطعة)"))
        assertTrue(doc.contains("0 كيلو = 0 شيكارة"))
        // اليومي: الاسم | الحضور | المصاريف
        assertTrue(doc.contains("الحضور"))
        assertTrue(doc.contains("✓"))
        assertTrue(doc.contains("الوقت"))
        // RTL / bidi
        assertTrue(doc.contains("<w:bidi/>"))
        assertTrue(doc.contains("<w:bidiVisual/>"))
        assertTrue(doc.contains("<w:rtl/>"))
        // تظليل سطر الإجمالي
        assertTrue(doc.contains("FFF2CC"))
        // اليومي بلا ملخص مكرر
        assertTrue(!doc.contains("ملخص كل شخص"))
    }

    @Test
    fun docx_reportIdentityInHeader() {
        val now = System.currentTimeMillis()
        val rows = listOf(Entry(1, "أحمد عادل", 500, now))
        val settings = ReportSettings(
            title = "كشف مصاريف الموقع",
            supervisor = "أستاذ أحمد",
            site = "موقع التجمع"
        )
        val doc = unzip(
            DocxExporter.build("يوم الاختبار", now, rows, settings)
        )["word/document.xml"]!!
        assertTrue(doc.contains("كشف مصاريف الموقع"))
        assertTrue(doc.contains("المشرف: أستاذ أحمد"))
        assertTrue(doc.contains("الموقع: موقع التجمع"))
    }

    @Test
    fun docx_escapesXmlInNames() {
        val now = System.currentTimeMillis()
        val rows = listOf(Entry(1, "أحمد <script> & \"x\"", 100, now))
        val doc = unzip(DocxExporter.build("فترة", now, rows))["word/document.xml"]!!
        assertTrue(doc.contains("&lt;script&gt;"))
        assertTrue(doc.contains("&amp;"))
        assertTrue(!doc.contains("<script>"))
    }

    @Test
    fun docx_emptyRows_stillValid() {
        val now = System.currentTimeMillis()
        val parts = unzip(DocxExporter.build("فترة فاضية", now, emptyList()))
        val doc = parts["word/document.xml"]!!
        assertTrue(doc.contains("الإجمالي"))
        assertTrue(doc.contains(">0<"))
    }
}
