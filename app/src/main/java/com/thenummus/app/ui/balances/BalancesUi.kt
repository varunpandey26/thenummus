package com.thenummus.app.ui.balances

import com.thenummus.app.data.FinanceData
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.TransferKind
import com.thenummus.app.ui.format.dayMonth
import com.thenummus.app.ui.format.formatRupees
import com.thenummus.app.ui.format.monthName
import java.time.LocalDate

/** One line in "How they built up". */
data class BalanceEvent(
    val date: LocalDate,
    val title: String,
    val subtitle: String,
    val badge: String,
    val kind: Kind,
) {
    enum class Kind { Savings, Debt, Transfer }
}

/** The Savings & Debt screen. [maxFromSavings] and [maxRepay] cap each move; zero means it isn't available. */
data class BalancesUi(
    val savings: Money,
    val debt: Money,
    val savingsNote: String,
    val debtNote: String,
    val maxFromSavings: Money,
    val maxRepay: Money,
    val events: List<BalanceEvent>,
) {
    companion object {
        fun from(data: FinanceData): BalancesUi {
            val b = data.balances
            val results = data.cycleResults.sortedByDescending { it.end }
            val savedCycles = results.count { it.balance.isPositive }
            val lastOverspent = results.firstOrNull { it.balance.isNegative }

            val cycleEvents = results.map { r ->
                val name = "${r.start.monthName()} cycle"
                when {
                    r.balance.isNegative -> BalanceEvent(r.end, name, "Overspent", "+${(-r.balance).formatRupees()} debt", BalanceEvent.Kind.Debt)
                    else -> BalanceEvent(r.end, name, "Ended with money left", "+${r.balance.formatRupees()} savings", BalanceEvent.Kind.Savings)
                }
            }
            val transferEvents = data.transfers.map { t ->
                when (t.kind) {
                    TransferKind.SAVINGS_TO_DEBT ->
                        BalanceEvent(t.date, "Savings → Debt", "Transfer · ${t.date.dayMonth()}", t.amount.formatRupees(), BalanceEvent.Kind.Transfer)
                    TransferKind.DEBT_REPAID ->
                        BalanceEvent(t.date, "Debt paid", "Paid another way · ${t.date.dayMonth()}", "−${t.amount.formatRupees()} debt", BalanceEvent.Kind.Transfer)
                }
            }

            return BalancesUi(
                savings = b.savings,
                debt = b.debt,
                savingsNote = when (savedCycles) {
                    0 -> "nothing saved yet"
                    1 -> "from 1 cycle"
                    else -> "from $savedCycles cycles"
                },
                debtNote = when {
                    !b.debt.isPositive -> "all clear"
                    lastOverspent != null -> "from ${lastOverspent.start.monthName().take(3)} cycle"
                    else -> "still to clear"
                },
                maxFromSavings = minOf(b.savings, b.debt),
                maxRepay = b.debt,
                // A transfer on the day a cycle closed happened after it, so it is listed first.
                events = (cycleEvents + transferEvents).sortedWith(
                    compareByDescending<BalanceEvent> { it.date }.thenBy { it.kind != BalanceEvent.Kind.Transfer },
                ),
            )
        }
    }
}
