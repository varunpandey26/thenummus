package com.thenummus.app.data.importer

import kotlinx.serialization.Serializable
import org.w3c.dom.Document
import org.w3c.dom.Element
import org.w3c.dom.Node
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.math.BigDecimal
import java.time.LocalDate
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/** One row of a sheet: its row number as Excel shows it, and its cells as text, left to right. */
@Serializable
data class SheetRow(val number: Int, val cells: List<String>)

@Serializable
data class Sheet(val name: String, val rows: List<SheetRow>)

/** A problem with the file itself, with a message fit to show the user. */
class SpreadsheetException(message: String) : IOException(message)

/**
 * Reads the cell values of every tab in an .xlsx file. Dates come out as yyyy-MM-dd and numbers
 * as plain decimals, so Gemini sees what the user sees rather than Excel's internal values.
 * Blank rows are dropped. Formatting, formulas and charts are ignored (a formula's last result is kept).
 */
object XlsxReader {
    const val MAX_ROWS = 5_000
    private const val MAX_COLUMNS = 40
    private const val MAX_UNZIPPED_BYTES = 60L * 1024 * 1024

    fun read(input: InputStream): List<Sheet> {
        val files = unzip(input)
        val workbook = files["xl/workbook.xml"]?.let(::parse)
            ?: throw SpreadsheetException("This isn't an Excel (.xlsx) file.")
        val rels = files["xl/_rels/workbook.xml.rels"]?.let(::parse)
        val targets = rels?.elements("Relationship")?.associate { it.getAttribute("Id") to it.getAttribute("Target") }.orEmpty()
        val strings = files["xl/sharedStrings.xml"]?.let(::parse)?.let(::sharedStrings).orEmpty()
        val dateStyles = files["xl/styles.xml"]?.let(::parse)?.let(::dateStyles).orEmpty()
        val date1904 = workbook.elements("workbookPr").firstOrNull()?.getAttribute("date1904")?.let { it == "1" || it == "true" } == true

        var total = 0
        val sheets = workbook.elements("sheet").mapNotNull { sheet ->
            val rid = sheet.attributes.let { attrs ->
                (0 until attrs.length).map { attrs.item(it) }.firstOrNull { it.localName == "id" || it.nodeName.endsWith(":id") }?.nodeValue
            }
            val target = rid?.let { targets[it] } ?: return@mapNotNull null
            val path = if (target.startsWith("/")) target.removePrefix("/") else "xl/$target"
            val doc = files[path]?.let(::parse) ?: return@mapNotNull null
            val rows = rows(doc, strings, dateStyles, date1904)
            total += rows.size
            if (total > MAX_ROWS) {
                throw SpreadsheetException("This file has more than ${"%,d".format(MAX_ROWS)} rows. Split it into smaller files and import them one by one.")
            }
            Sheet(sheet.getAttribute("name"), rows)
        }
        if (sheets.isEmpty()) throw SpreadsheetException("Couldn't find any sheets in this file.")
        return sheets
    }

    private fun unzip(input: InputStream): Map<String, ByteArray> {
        val out = HashMap<String, ByteArray>()
        var size = 0L
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    val name = entry.name
                    // Only the parts we read; images and the like are skipped.
                    if (!name.endsWith(".xml") && !name.endsWith(".rels")) continue
                    val bytes = zip.readBytes()
                    size += bytes.size
                    if (size > MAX_UNZIPPED_BYTES) throw SpreadsheetException("This file is too big to import.")
                    out[name] = bytes
                }
            }
        } catch (e: SpreadsheetException) {
            throw e
        } catch (e: Exception) {
            throw SpreadsheetException("This isn't an Excel (.xlsx) file, or it is damaged.")
        }
        if (out.isEmpty()) throw SpreadsheetException("This isn't an Excel (.xlsx) file, or it is damaged.")
        return out
    }

    private fun parse(bytes: ByteArray): Document {
        val factory = DocumentBuilderFactory.newInstance()
        factory.isNamespaceAware = true
        factory.isExpandEntityReferences = false
        runCatching { factory.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        return try {
            factory.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw SpreadsheetException("Part of this file couldn't be read. Try saving it again from Excel.")
        }
    }

    private fun Node.elements(localName: String): List<Element> {
        val list = (this as? Document)?.getElementsByTagNameNS("*", localName) ?: (this as Element).getElementsByTagNameNS("*", localName)
        return (0 until list.length).map { list.item(it) as Element }
    }

    private fun Element.child(localName: String): Element? {
        var n = firstChild
        while (n != null) {
            if (n is Element && (n.localName ?: n.nodeName.substringAfter(':')) == localName) return n
            n = n.nextSibling
        }
        return null
    }

    /** Each shared string is its plain text, or its rich-text runs joined (phonetic hints left out). */
    private fun sharedStrings(doc: Document): List<String> = doc.elements("si").map { si ->
        val direct = si.child("t")
        direct?.textContent ?: si.elements("r").joinToString("") { r -> r.child("t")?.textContent.orEmpty() }
    }

    /** Indexes into cellXfs whose number format shows a date. */
    private fun dateStyles(doc: Document): Set<Int> {
        val custom = doc.elements("numFmt").associate { it.getAttribute("numFmtId").toIntOrNull() to it.getAttribute("formatCode") }
        val xfs = doc.elements("cellXfs").firstOrNull()?.let { cellXfs ->
            var n = cellXfs.firstChild
            val list = mutableListOf<Element>()
            while (n != null) {
                if (n is Element && (n.localName ?: n.nodeName) == "xf") list += n
                n = n.nextSibling
            }
            list
        }.orEmpty()
        return xfs.withIndex().filter { (_, xf) ->
            val id = xf.getAttribute("numFmtId").toIntOrNull() ?: 0
            isDateFormat(id, custom[id])
        }.map { it.index }.toSet()
    }

    internal fun isDateFormat(id: Int, code: String?): Boolean {
        if (id in 14..22 || id in 27..36 || id in 45..47 || id in 50..58) return true
        if (code == null) return false
        // Drop quoted text, [colours]/[locales] and escaped characters before looking for date letters.
        val bare = code.replace(Regex("\"[^\"]*\""), "").replace(Regex("\\[[^]]*]"), "").replace(Regex("\\\\."), "").lowercase()
        return bare.contains('y') || bare.contains('d') || (bare.contains('m') && !bare.contains('h') && !bare.contains('s'))
    }

    private fun rows(doc: Document, strings: List<String>, dateStyles: Set<Int>, date1904: Boolean): List<SheetRow> {
        var lastNumber = 0
        return doc.elements("row").mapNotNull { row ->
            val number = row.getAttribute("r").toIntOrNull() ?: (lastNumber + 1)
            lastNumber = number
            val cells = ArrayList<String>()
            var nextColumn = 0
            var n = row.firstChild
            while (n != null) {
                if (n is Element && (n.localName ?: n.nodeName) == "c") {
                    val column = columnIndex(n.getAttribute("r")) ?: nextColumn
                    nextColumn = column + 1
                    if (column < MAX_COLUMNS) {
                        while (cells.size < column) cells += ""
                        cells += cellText(n, strings, dateStyles, date1904)
                    }
                }
                n = n.nextSibling
            }
            while (cells.isNotEmpty() && cells.last().isBlank()) cells.removeAt(cells.lastIndex)
            if (cells.isEmpty()) null else SheetRow(number, cells)
        }
    }

    /** "C7" → 2. */
    internal fun columnIndex(ref: String): Int? {
        val letters = ref.takeWhile { it.isLetter() }.uppercase()
        if (letters.isEmpty()) return null
        return letters.fold(0) { acc, ch -> acc * 26 + (ch - 'A' + 1) } - 1
    }

    private fun cellText(c: Element, strings: List<String>, dateStyles: Set<Int>, date1904: Boolean): String {
        val type = c.getAttribute("t")
        val value = c.child("v")?.textContent
        return when (type) {
            "s" -> value?.toIntOrNull()?.let { strings.getOrNull(it) }.orEmpty()
            "inlineStr" -> c.child("is")?.let { isEl -> isEl.child("t")?.textContent ?: isEl.elements("t").joinToString("") { it.textContent } }.orEmpty()
            "str" -> value.orEmpty()
            "b" -> if (value == "1") "TRUE" else "FALSE"
            "e" -> ""
            "d" -> value?.take(10).orEmpty()
            else -> {
                if (value.isNullOrBlank()) return ""
                val style = c.getAttribute("s").toIntOrNull() ?: 0
                if (style in dateStyles) serialToDate(value, date1904)?.toString() ?: plainNumber(value)
                else plainNumber(value)
            }
        }.trim()
    }

    internal fun serialToDate(value: String, date1904: Boolean): LocalDate? {
        val serial = value.toDoubleOrNull() ?: return null
        if (serial < 1 || serial > 2_958_465) return null
        val days = kotlin.math.floor(serial).toLong()
        // The 1900 system counts from 1899-12-30, which absorbs Excel's fake 29 Feb 1900.
        return if (date1904) LocalDate.of(1904, 1, 1).plusDays(days) else LocalDate.of(1899, 12, 30).plusDays(days)
    }

    /** "1.2E3" → "1200", "0.30000000000000004" → "0.3". */
    internal fun plainNumber(value: String): String = try {
        val d = BigDecimal(value.trim())
        val rounded = if (d.scale() > 6) d.setScale(6, java.math.RoundingMode.HALF_UP) else d
        rounded.stripTrailingZeros().toPlainString().let { if (it == "-0") "0" else it }
    } catch (e: NumberFormatException) {
        value
    }
}
