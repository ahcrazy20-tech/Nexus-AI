package com.ahcrazy.nexusai.documents

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.ZipFile
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory

data class DocumentText(val name: String, val text: String, val truncated: Boolean = false)

internal class TextLimit(private val limit: Int = 100_000) {
    private val content = StringBuilder()
    var truncated = false
        private set
    fun add(value: String) {
        val remaining = limit - content.length
        if (value.length > remaining) truncated = true
        if (remaining > 0) content.append(value.take(remaining))
    }
    fun result(name: String) = DocumentText(name, content.toString().trim(), truncated)
}

internal fun InputStream.readBounded(max: Int): ByteArray {
    val out = ByteArrayOutputStream()
    val buffer = ByteArray(16_384)
    while (true) {
        val n = read(buffer)
        if (n < 0) break
        require(out.size() <= max - n) { "File or XML part exceeds safe size limit" }
        out.write(buffer, 0, n)
    }
    return out.toByteArray()
}

/** Reads only internal OOXML parts. Never extracts zip paths, follows external relationships or evaluates formulas. */
object OoxmlReader {
    private const val XML_LIMIT = 16 * 1024 * 1024

    fun read(file: File, name: String): DocumentText = ZipFile(file).use { zip ->
        require(zip.size() <= 4096) { "Office archive has too many entries" }
        when (name.substringAfterLast('.').lowercase()) {
            "docx", "docm" -> word(zip, name)
            "xlsx", "xlsm" -> excel(zip, name)
            else -> error("Unsupported Office format; save as DOCX or XLSX")
        }
    }

    private fun xml(zip: ZipFile, path: String, consume: (XmlPullParser, Int) -> Unit) {
        val part = zip.getEntry(path) ?: error("Missing Office part: $path")
        require(part.size in 0..XML_LIMIT.toLong()) { "Office XML part is too large" }
        val bytes = zip.getInputStream(part).use { it.readBounded(XML_LIMIT) }
        val parser = XmlPullParserFactory.newInstance().apply { isNamespaceAware = true }.newPullParser()
        // Some XMLPull implementations reject setting an already-disabled feature.\n        if (parser.getFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL)) parser.setFeature(XmlPullParser.FEATURE_PROCESS_DOCDECL, false)
        parser.setInput(ByteArrayInputStream(bytes), null)
        var event = parser.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            require(event != XmlPullParser.DOCDECL) { "Unsafe document type declaration" }
            if (event == XmlPullParser.ENTITY_REF) require(parser.text != null) { "Unknown XML entity" }
            consume(parser, event)
            event = parser.nextToken()
        }
    }

    private fun isText(e: Int) = e == XmlPullParser.TEXT || e == XmlPullParser.CDSECT || e == XmlPullParser.ENTITY_REF
    private fun word(zip: ZipFile, name: String): DocumentText {
        val out = TextLimit()
        var inText = false
        xml(zip, "word/document.xml") { p, e ->
            when {
                e == XmlPullParser.START_TAG && p.name == "t" -> inText = true
                e == XmlPullParser.END_TAG && p.name == "t" -> inText = false
                inText && isText(e) -> out.add(p.text ?: "")
                e == XmlPullParser.START_TAG && p.name == "tab" -> out.add("\t")
                e == XmlPullParser.START_TAG && p.name == "br" -> out.add("\n")
                e == XmlPullParser.END_TAG && p.name == "p" -> out.add("\n")
                e == XmlPullParser.END_TAG && p.name == "tc" -> out.add("\t")
                e == XmlPullParser.END_TAG && p.name == "tr" -> out.add("\n")
            }
        }
        return out.result(name)
    }

    private data class Sheet(val name: String, val id: String)
    private fun excel(zip: ZipFile, name: String): DocumentText {
        val out = TextLimit()
        val shared = ArrayList<String>()
        if (zip.getEntry("xl/sharedStrings.xml") != null) {
            var value = StringBuilder()
            var inText = false
            xml(zip, "xl/sharedStrings.xml") { p, e ->
                when {
                    e == XmlPullParser.START_TAG && p.name == "si" -> value = StringBuilder()
                    e == XmlPullParser.START_TAG && p.name == "t" -> inText = true
                    e == XmlPullParser.END_TAG && p.name == "t" -> inText = false
                    inText && isText(e) -> {
                        val text = p.text ?: ""
                        require(value.length <= 100_000 - text.length) { "Shared cell text exceeds limit" }
                        value.append(text)
                    }
                    e == XmlPullParser.END_TAG && p.name == "si" -> {
                        require(shared.size < 200_000) { "Too many shared strings" }
                        shared.add(value.toString())
                    }
                }
            }
        }
        val sheets = mutableListOf<Sheet>()
        xml(zip, "xl/workbook.xml") { p, e ->
            if (e == XmlPullParser.START_TAG && p.name == "sheet") {
                val id = (0 until p.attributeCount).firstOrNull { p.getAttributeName(it) == "id" }
                require(sheets.size < 256) { "Too many sheets" }
                if (id != null) sheets.add(Sheet(p.getAttributeValue(null, "name") ?: "Sheet", p.getAttributeValue(id)))
            }
        }
        val paths = mutableMapOf<String, String>()
        xml(zip, "xl/_rels/workbook.xml.rels") { p, e ->
            if (e == XmlPullParser.START_TAG && p.name == "Relationship" &&
                p.getAttributeValue(null, "Type").orEmpty().endsWith("/worksheet") &&
                p.getAttributeValue(null, "TargetMode") != "External") {
                val target = p.getAttributeValue(null, "Target").orEmpty()
                val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
                require(path.matches(Regex("xl/worksheets/[A-Za-z0-9_-]+\\.xml"))) { "Unsupported worksheet path" }
                p.getAttributeValue(null, "Id")?.let { paths[it] = path }
            }
        }
        for (sheet in sheets) {
            if (out.truncated) break
            val path = paths[sheet.id] ?: continue // chart sheets are not cell worksheets
            out.add("\n[Sheet: ${sheet.name}]\n")
            var ref = ""
            var kind = ""
            var hasFormula = false
            var inValue = false
            var cell = StringBuilder()
            xml(zip, path) { p, e ->
                when {
                    e == XmlPullParser.START_TAG && p.name == "c" -> {
                        ref = p.getAttributeValue(null, "r") ?: "?"
                        kind = p.getAttributeValue(null, "t").orEmpty()
                        cell = StringBuilder()
                        hasFormula = false
                    }
                    e == XmlPullParser.START_TAG && p.name == "f" -> hasFormula = true
                    e == XmlPullParser.START_TAG && (p.name == "v" || (p.name == "t" && kind == "inlineStr")) -> inValue = true
                    e == XmlPullParser.END_TAG && (p.name == "v" || p.name == "t") -> inValue = false
                    inValue && isText(e) -> {
                        val text = p.text.orEmpty()
                        require(cell.length <= 100_000 - text.length) { "Cell value exceeds limit" }
                        cell.append(text)
                    }
                    e == XmlPullParser.END_TAG && p.name == "c" -> {
                        val raw = cell.toString()
                        val value = if (kind == "s") shared.getOrNull(raw.toIntOrNull() ?: -1) ?: "[Invalid shared string]" else raw
                        if (value.isNotEmpty() || hasFormula) {
                            out.add("$ref=${value.ifEmpty { "[no cached value]" }}${if (hasFormula) " (cached formula)" else ""}\t")
                        }
                    }
                    e == XmlPullParser.END_TAG && p.name == "row" -> out.add("\n")
                }
            }
        }
        return out.result(name)
    }
}
