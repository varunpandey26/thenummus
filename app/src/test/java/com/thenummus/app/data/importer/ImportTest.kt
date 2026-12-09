package com.thenummus.app.data.importer

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.rs
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.ui.export.CycleReport
import com.thenummus.app.ui.history.CycleOutcome
import com.thenummus.app.ui.history.HistoryUi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxReaderTest {

    private fun xlsx(files: Map<String, String>): ByteArrayInputStream {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            files.forEach { (name, text) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
        return ByteArrayInputStream(out.toByteArray())
    }

    private val ns = """xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships""""

    private val book = mapOf(
        "xl/workbook.xml" to """<workbook $ns><sheets><sheet name="Jan 2025" sheetId="1" r:id="rId1"/><sheet name="Notes" sheetId="2" r:id="rId2"/></sheets></workbook>""",
        "xl/_rels/workbook.xml.rels" to """<Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Target="worksheets/sheet1.xml"/><Relationship Id="rId2" Target="/xl/worksheets/sheet2.xml"/></Relationships>""",
        "xl/sharedStrings.xml" to """<sst $ns><si><t>Date</t></si><si><t>Item</t></si><si><r><t>Swig</t></r><r><t>gy</t></r></si></sst>""",
        "xl/styles.xml" to """<styleSheet $ns><numFmts><numFmt numFmtId="164" formatCode="dd/mm/yyyy"/><numFmt numFmtId="165" formatCode="&quot;₹&quot;#,##0.00"/></numFmts><cellXfs><xf numFmtId="0"/><xf numFmtId="14"/><xf numFmtId="164"/><xf numFmtId="165"/></cellXfs></styleSheet>""",
        "xl/worksheets/sheet1.xml" to """<worksheet $ns><sheetData>
            <row r="1"><c r="A1" t="s"><v>0</v></c><c r="B1" t="s"><v>1</v></c><c r="D1" t="inlineStr"><is><t>Amount</t></is></c></row>
            <row r="2"/>
            <row r="3"><c r="A3" s="1"><v>45660</v></c><c r="B3" t="s"><v>2</v></c><c r="D3" s="3"><v>450.5</v></c></row>
            <row r="4"><c r="A4" s="2"><v>45661.75</v></c><c r="D4"><v>1.2E3</v></c><c r="E4" t="b"><v>1</v></c></row>
        </sheetData></worksheet>""",
        "xl/worksheets/sheet2.xml" to """<worksheet $ns><sheetData><row r="7"><c r="B7" t="str"><v>formula text</v></c></row></sheetData></worksheet>""",
    )

    @Test
    fun `reads every tab with dates, numbers and text as the user sees them`() {
        val sheets = XlsxReader.read(xlsx(book))
        assertEquals(listOf("Jan 2025", "Notes"), sheets.map { it.name })
        val rows = sheets[0].rows
        // The blank row 2 is dropped; gaps between cells are kept so columns line up.
        assertEquals(listOf(1, 3, 4), rows.map { it.number })
        assertEquals(listOf("Date", "Item", "", "Amount"), rows[0].cells)
        assertEquals(listOf("2025-01-03", "Swiggy", "", "450.5"), rows[1].cells)
        assertEquals(listOf("2025-01-04", "", "", "1200", "TRUE"), rows[2].cells)
        assertEquals(listOf(SheetRowFor(7, listOf("", "formula text"))), sheets[1].rows.map { SheetRowFor(it.number, it.cells) })
    }

    private data class SheetRowFor(val n: Int, val cells: List<String>)

    @Test
    fun `date formats are told apart from money and time formats`() {
        assertTrue(XlsxReader.isDateFormat(14, null))
        assertTrue(XlsxReader.isDateFormat(164, "dd/mm/yyyy"))
        assertTrue(XlsxReader.isDateFormat(170, "mmm-yy"))
        assertFalse(XlsxReader.isDateFormat(165, "\"₹\"#,##0.00"))
        assertFalse(XlsxReader.isDateFormat(166, "[Red]#,##0;\"dr\"0"))
        assertFalse(XlsxReader.isDateFormat(167, "h:mm"))
        assertEquals(d(1900, 1, 1), XlsxReader.serialToDate("2", false))
        assertEquals(d(1904, 1, 2), XlsxReader.serialToDate("1", true))
        assertEquals("0.3", XlsxReader.plainNumber("0.30000000000000004"))
        assertEquals(27, XlsxReader.columnIndex("AB12"))
    }

    @Test
    fun `a file that isn't a spreadsheet gives a plain message`() {
        val e = runCatching { XlsxReader.read(ByteArrayInputStream("hello".toByteArray())) }.exceptionOrNull()
        assertTrue(e is SpreadsheetException)
        assertTrue(e!!.message!!.contains(".xlsx"))
    }
}

class ImportPromptTest {

    private fun rows(n: Int, from: Int = 1) = (from until from + n).map { SheetRow(it, listOf("r$it", "10")) }

    @Test
    fun `a small file goes in one request, tabs go one each, and a big tab is split with its header rows`() {
        val small = listOf(Sheet("A", rows(10)), Sheet("Empty", emptyList()), Sheet("B", rows(20)))
        val one = ImportPrompt.parts(small).single()
        assertEquals(listOf(Slice(0, 0, 10), Slice(2, 0, 20)), one.slices)

        val sheets = listOf(Sheet("Jan", rows(300)), Sheet("Feb", rows(50)), Sheet("Mar", rows(80)), Sheet("Year", rows(1000)))
        val parts = ImportPrompt.parts(sheets)
        // Jan and Feb share one, Mar wouldn't fit with them, Year goes in three equal pieces.
        assertEquals(listOf(listOf(0, 1), listOf(2), listOf(3), listOf(3), listOf(3)), parts.map { p -> p.slices.map { it.tab } })
        assertEquals(listOf(350, 80, 334, 334, 332), parts.map { it.rowCount })

        val prompt = ImportPrompt.build(parts[3], sheets, KnownNames(listOf("Food"), listOf("UPI" to false, "Amex" to true)), d(2026, 12, 7))
        assertTrue(prompt.contains("Tab 3: \"Year\""))
        assertTrue(prompt.contains("Header rows (context only, don't convert):\n1: r1 | 10\n2: r2 | 10\n3: r3 | 10\nRows:\n335: r335 | 10"))
        assertTrue(prompt.contains("App payment methods: UPI, Amex\nOf those, these are credit cards: Amex"))
        assertTrue(prompt.contains("minified JSON"))
        // Seen on a phone: Gemini copied a label into the name, which then didn't match the app's own method.
        assertEquals("Credit card", ImportPrompt.cleanName("Credit card (credit card)"))
        assertEquals("Gym (Fitness)", ImportPrompt.cleanName("Gym (Fitness)"))
    }

    @Test
    fun `an answer that was cut off splits its part in two, down to a small size`() {
        val halves = ImportPrompt.split(Part(listOf(Slice(0, 0, 30), Slice(1, 0, 50))))!!
        assertEquals(listOf(Slice(0, 0, 30), Slice(1, 0, 10)), halves[0].slices)
        assertEquals(listOf(Slice(1, 10, 50)), halves[1].slices)
        assertNull(ImportPrompt.split(Part(listOf(Slice(0, 0, 12)))))
    }

    @Test
    fun `Gemini's compact answer is read, and items that make no sense are dropped`() {
        val items = ImportPrompt.parse(
            """```json
            {"e":[["0","3","E","2025-01-03","1,450.5","Food","Online food orders (existing)","","UPI","","Swiggy"],
            ["0","4","X","2025-01-03","10"],["","5","E"],["1","6","S","2025-01-31","50000"],["0","7","B","2025-01-20","900","","","Bank","HDFC Bank","1",""]]}
            ```""",
        )
        assertEquals(3, items.size)
        assertEquals(ReadItem(0, 3, RowKind.EXPENSE, "2025-01-03", 1450.5, "Food", "Online food orders", "", "UPI", false, "Swiggy"), items[0])
        assertEquals(ReadItem(1, 6, RowKind.SALARY, "2025-01-31", 50000.0), items[1])
        assertTrue(items[2].paymentIsCard)
        assertEquals(RowKind.CARD_BILL, items[2].kind)
        assertThrows(IllegalStateException::class.java) { ImportPrompt.parse("""{"e":[["0","3","E","2025-""") }
    }
}

class ImportPlannerTest {

    private val today = d(2026, 12, 7)
    private val data = FinanceData(
        profile = Profile(5, rs(45_000), listOf(Category("food", "Online food orders"), Category("home", "Home needs")), listOf(UPI, CARD), emptyList()),
        entries = listOf(Entry("x", EntryType.EXPENSE, rs(200), d(2026, 12, 6), "food", UPI.id)),
        currentCycle = Cycle(d(2026, 12, 5), d(2027, 1, 4), rs(45_000)),
        balances = Balances(),
        cycleResults = listOf(CycleResult(d(2026, 11, 5), d(2026, 12, 4), rs(45_000), rs(40_000), rs(5_000))),
        transfers = emptyList(),
    )

    private val sheet = Sheet(
        "2026",
        listOf(
            SheetRow(1, listOf("Date", "What", "Category", "Paid by", "Amount")),
            SheetRow(2, listOf("2026-01-10", "Swiggy", "Food", "GPay", "450")),
            SheetRow(3, listOf("2026-01-11", "Zomato", "food", "GPay", "1,250.50")),
            SheetRow(4, listOf("2026-01-12", "Gym", "Fitness", "Amex", "2000")),
            SheetRow(5, listOf("2026-01-31", "Salary", "", "", "45000")),
            SheetRow(6, listOf("2026-11-20", "Groceries", "Home", "UPI", "900")),
            SheetRow(7, listOf("2026-12-06", "Tea", "Food", "UPI", "200")),
            SheetRow(8, listOf("2026-12-06", "Coffee", "Food", "UPI", "200")),
            SheetRow(9, listOf("2027-01-01", "Future", "Food", "UPI", "50")),
            SheetRow(10, listOf("", "Total", "", "", "4900")),
            SheetRow(11, listOf("2026-01-15", "Mystery", "", "", "99")),
            SheetRow(12, listOf("2026-02-01", "Movie", "", "", "300")),
        ),
    )

    private val items = listOf(
        ReadItem(0, 1, RowKind.NOT_ENTRY),
        ReadItem(0, 2, RowKind.EXPENSE, "2026-01-10", 450.0, "Food", "Online food orders", "GPay", "UPI", note = "Swiggy"),
        ReadItem(0, 3, RowKind.EXPENSE, "2026-01-11", 1250.5, "food", "Online food orders", "GPay", "UPI", note = "Zomato"),
        ReadItem(0, 4, RowKind.EXPENSE, "2026-01-12", 2000.0, "Fitness", "fitness", "Amex", "Amex", paymentIsCard = true, note = "Gym"),
        ReadItem(0, 5, RowKind.SALARY, "2026-01-31", 45000.0),
        ReadItem(0, 6, RowKind.EXPENSE, "2026-11-20", 900.0, "Home", "Home needs", "UPI", "UPI"),
        ReadItem(0, 7, RowKind.EXPENSE, "2026-12-06", 200.0, "Food", "Online food orders", "UPI", "UPI", note = "Tea"),
        ReadItem(0, 8, RowKind.EXPENSE, "2026-12-06", 200.0, "Food", "Online food orders", "UPI", "UPI", note = "Coffee"),
        ReadItem(0, 9, RowKind.EXPENSE, "2027-01-01", 50.0, "Food", "Online food orders"),
        ReadItem(0, 10, RowKind.NOT_ENTRY),
        // Gemini made up an amount that isn't in the row.
        ReadItem(0, 11, RowKind.EXPENSE, "2026-01-15", 100.0, "", "Other"),
        // Row 12 was left out of Gemini's answer.
    )

    private val plan = ImportPlanner.plan("money.xlsx", listOf(sheet), items, data, today)

    @Test
    fun `rows Gemini can't back up, salary and closed-cycle rows are skipped with a reason`() {
        val reasons = plan.skipped.associate { it.row to it.reason }
        assertEquals(SkipReason.SALARY, reasons[5])
        assertEquals(SkipReason.CLOSED_CYCLE, reasons[6])
        assertEquals(SkipReason.FUTURE, reasons[9])
        assertEquals(SkipReason.NO_AMOUNT, reasons[11])
        // Left out of Gemini's answer: not an entry.
        assertEquals(SkipReason.NOT_ENTRY, reasons[12])
        assertEquals(SkipReason.NOT_ENTRY, reasons[10])
        assertEquals("Movie · 300".let { "2026-02-01 · $it" }, plan.skipped.first { it.row == 12 }.text)
    }

    @Test
    fun `an entry already in the app is only left out once`() {
        assertEquals(1, plan.duplicates)
        assertEquals(listOf(rs(450), Money(125_050), rs(2_000), rs(200)), plan.entries.map { it.amount })
        assertEquals(1, plan.currentCount)
        assertEquals(3, plan.earlierCount)
    }

    @Test
    fun `sheet names are grouped and matched to the app's own, or offered as new`() {
        val food = plan.categories.first { it.key == "s:food" }
        assertEquals(2 + 1, food.count)
        assertEquals(Target.Existing("food"), food.target)
        assertEquals(Target.New("Fitness"), plan.categories.first { it.key == "s:fitness" }.target)
        assertEquals(Target.Existing(UPI.id), plan.methods.first { it.key == "s:gpay" }.target)
        assertEquals(Target.New("Amex", isCard = true), plan.methods.first { it.key == "s:amex" }.target)
        assertEquals(1, plan.newCategoryCount)
        assertEquals(1, plan.newMethodCount)
    }

    @Test
    fun `resolving shares one new item per name and reuses existing names`() {
        val reviewed = plan.copy(
            categories = plan.categories.map {
                // The user renames "Fitness" to the existing "home needs", and maps Food to a new "Eating out" twice over.
                when (it.key) {
                    "s:fitness" -> it.copy(target = Target.New("home needs"))
                    else -> it.copy(target = Target.New("Eating out"))
                }
            },
        )
        var n = 0
        val r = ImportPlanner.resolve(reviewed, data, "imp", { "new-${++n}" })
        assertEquals(listOf("Eating out"), r.categories.map { it.name })
        assertEquals(listOf("Amex"), r.methods.map { it.name })
        assertTrue(r.methods.single().isCreditCard)
        val gym = r.entries.first { it.note == "Gym" }
        assertEquals("home", gym.categoryId)
        assertEquals(r.methods.single().id, gym.paymentMethodId)
        assertTrue(r.entries.all { it.importId == "imp" })
        assertEquals(r.categories.single().id, r.entries.first { it.note == "Swiggy" }.categoryId)
    }

    @Test
    fun `imported months show in History after the app's own cycles, without an outcome`() {
        val withImport = data.copy(
            entries = data.entries + listOf(
                Entry("i1", EntryType.EXPENSE, rs(450), d(2026, 1, 10), "food", UPI.id, importId = "imp"),
                Entry("i2", EntryType.INCOME, rs(900), d(2026, 1, 3), importId = "imp"),
                Entry("i3", EntryType.EXPENSE, rs(80), d(2026, 11, 2), importId = "imp"),
            ),
        )
        val h = HistoryUi.from(withImport, today, 2)
        assertEquals(listOf("Dec · now", "Nov", "Oct '26", "Jan '26", "Dec '25"), h.tabs.map { it.label })
        // The cycle just before the app's first one stops the day before it.
        assertEquals(d(2026, 10, 5) to d(2026, 11, 4), h.tabs[2].start to h.tabs[2].end)
        assertTrue(h.isImported && h.isLocked)
        assertEquals(CycleOutcome.Imported(rs(80)), h.outcome)
        val jan = HistoryUi.from(withImport, today, 3)
        assertEquals(CycleOutcome.Imported(rs(450)), jan.outcome)
        assertEquals(" (imported)", CycleReport.build(withImport, today, 3).range.substringAfter("2026"))
    }

    @Test
    fun `amounts must be written in the row`() {
        val row = SheetRow(1, listOf("₹1,250.50 (UPI)", "3 Jan"))
        assertTrue(ImportPlanner.amountInRow(Money(125_050), row))
        assertTrue(ImportPlanner.amountInRow(rs(3), row))
        assertFalse(ImportPlanner.amountInRow(rs(1_250), row))
        assertNull(ImportPlanner.toMoney(Double.NaN))
    }
}
