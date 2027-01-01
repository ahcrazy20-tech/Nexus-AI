package com.ahcrazy.nexusai.documents

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class DocumentReaderTest {
    private fun zip(parts: Map<String, String>, block: (File) -> Unit) {
        val f = File.createTempFile("ooxml", ".zip")
        try {
            ZipOutputStream(f.outputStream()).use { stream ->
                parts.forEach { (name, text) ->
                    stream.putNextEntry(ZipEntry(name)); stream.write(text.toByteArray()); stream.closeEntry()
                }
            }
            block(f)
        } finally { f.delete() }
    }
    @Test fun extractsWordArabicAndParagraphs() = zip(mapOf("word/document.xml" to
        """<w:document xmlns:w="urn:word"><w:body><w:p><w:r><w:t>خطة الإنتاج</w:t></w:r></w:p><w:p><w:r><w:t>A &amp; B</w:t></w:r></w:p></w:body></w:document>""")) {
        assertEquals("خطة الإنتاج\nA & B", OoxmlReader.read(it, "file.docx").text)
    }
    @Test fun extractsWorkbookSheetNamesSharedStringsAndCachedFormula() = zip(mapOf(
        "xl/workbook.xml" to """<workbook xmlns:r="urn:rels"><sheets><sheet name="EW" r:id="r1"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships><Relationship Id="r1" Type="urn/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst><si><t>9527-1-1</t></si></sst>""",
        "xl/worksheets/sheet1.xml" to """<worksheet><sheetData><row><c r="A1" t="s"><v>0</v></c><c r="B1"><f>2+3</f><v>5</v></c></row></sheetData></worksheet>"""
    )) {
        val result = OoxmlReader.read(it, "production.xlsx").text
        assertTrue(result.contains("[Sheet: EW]"))
        assertTrue(result.contains("A1=9527-1-1"))
        assertTrue(result.contains("B1=5 (cached formula)"))
    }
    @Test fun rejectsDoctype() = zip(mapOf("word/document.xml" to """<!DOCTYPE d [<!ENTITY x SYSTEM "file:///etc/passwd">]><d><t>&x;</t></d>""")) {
        assertThrows(Exception::class.java) { OoxmlReader.read(it, "bad.docx") }
    }
    @Test fun retrievesArabicTerms() {
        val doc = DocumentText("report", "unrelated ".repeat(190) + " الإنتاج الشهري 500 طن")
        assertTrue(DocumentContext.excerpts(doc, "الانتاج الشهري", 1).first().text.contains("500"))
    }
}
