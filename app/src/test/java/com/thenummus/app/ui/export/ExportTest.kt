package com.thenummus.app.ui.export

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.CARD
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.UPI
import com.thenummus.app.domain.d
import com.thenummus.app.domain.deduction
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.rs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportTest {

    private val today = d(2026, 12, 7)
    private val data = FinanceData(
        profile = Profile(
            1, rs(50_000),
            listOf(Category("food", "Food"), Category("home", "Home, rent")),
            listOf(UPI, CARD),
            listOf(deduction("rent", 8_000, 1)),
        ),
        entries = listOf(
            Entry("a", EntryType.EXPENSE, Money(64_050), d(2026, 12, 5), "food", UPI.id, "Dinner, \"Toit\""),
            Entry("b", EntryType.EXPENSE, rs(8_000), d(2026, 12, 1), "home", UPI.id, fixedDeductionId = "rent"),
            Entry("c", EntryType.EXPENSE, rs(1_200), d(2026, 11, 20), "food", CARD.id, "=SUM(A1)"),
            Entry("d", EntryType.INCOME, rs(2_000), d(2026, 12, 6), note = "Freelance"),
        ),
        currentCycle = Cycle(d(2026, 12, 1), d(2026, 12, 31), rs(50_000), setOf("rent")),
        balances = Balances(),
        cycleResults = listOf(CycleResult(d(2026, 11, 1), d(2026, 11, 30), rs(50_000), rs(47_000), rs(3_000))),
        transfers = emptyList(),
    )

    @Test
    fun `the CSV lists every entry oldest first, with spreadsheet-safe cells`() {
        val csv = EntriesCsv.build(data)
        assertTrue(csv.startsWith("﻿"))
        val lines = csv.removePrefix("﻿").trimEnd().split("\r\n")
        assertEquals("Date,Type,Amount,Category,Payment method,On credit card,Note,Fixed deduction", lines[0])
        assertEquals("2026-11-20,Expense,1200.00,Food,Credit card,yes,'=SUM(A1),", lines[1])
        assertEquals("2026-12-01,Expense,8000.00,\"Home, rent\",UPI,no,,rent", lines[2])
        assertEquals("2026-12-05,Expense,640.50,Food,UPI,no,\"Dinner, \"\"Toit\"\"\",", lines[3])
        assertEquals("2026-12-06,Income,2000.00,,,no,Freelance,", lines[4])
        assertEquals(5, lines.size)
        assertEquals("TheNummus-entries-2026-12-07.csv", EntriesCsv.fileName(today))
    }

    @Test
    fun `the current cycle report shows what's left and every entry`() {
        val r = CycleReport.build(data, today, 0)
        assertEquals("1–31 Dec 2026 (in progress)", r.range)
        val figures = r.figures.toMap()
        assertEquals("₹50,000", figures["Salary"])
        assertEquals("₹2,000", figures["Extra income"])
        assertEquals("₹8,640.50", figures["Spent from salary"])
        assertTrue(figures.getValue("Left").startsWith("₹43,359.50"))
        assertEquals(listOf("Home, rent", "Food"), r.categories.map { it.first })
        assertEquals(3, r.days.sumOf { it.rows.size })
        assertEquals("SUN 6 DEC", r.days.first().label)
    }

    @Test
    fun `a closed cycle report uses its stored outcome`() {
        val r = CycleReport.build(data, today, 1)
        assertEquals("1–30 Nov 2026", r.range)
        val figures = r.figures.toMap()
        assertEquals("₹3,000", figures["Went to Savings"])
        assertEquals("₹1,200", figures["Card spends"])
        assertEquals(1, r.days.single().rows.size)
        assertEquals("TheNummus-cycle-2026-11-01.pdf", CycleReport.fileName(d(2026, 11, 1)))
    }
}
