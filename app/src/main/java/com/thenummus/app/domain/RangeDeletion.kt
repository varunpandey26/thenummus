package com.thenummus.app.domain

import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.TransferKind
import java.time.LocalDate

data class RangeDeletionResult(
    val entries: List<Entry>,
    val cycleResults: List<CycleResult>,
    val balances: Balances,
    val transfers: List<BalanceTransfer>,
    val removed: Int,
)

/**
 * Removes every entry dated from [start] to [end], then works out closed cycles and Savings and
 * Debt again as if those entries had never existed.
 */
object RangeDeletion {

    fun apply(
        entries: List<Entry>,
        cycleResults: List<CycleResult>,
        transfers: List<BalanceTransfer>,
        balances: Balances,
        start: LocalDate,
        end: LocalDate,
        paymentMethods: Map<String, PaymentMethod>,
        fixedDeductions: List<FixedDeduction>,
    ): RangeDeletionResult {
        fun inRange(d: LocalDate) = !d.isBefore(start) && !d.isAfter(end)
        val kept = entries.filterNot { inRange(it.date) }
        val removed = entries.size - kept.size
        if (removed == 0) return RangeDeletionResult(entries, cycleResults, balances, transfers, 0)

        val results = cycleResults.map { r ->
            if (r.end.isBefore(start) || r.start.isAfter(end)) return@map r
            // The pool was salary plus that cycle's extra income; take the old income back out to get the salary.
            val oldIncome = entries.filter { it.type == EntryType.INCOME && !it.date.isBefore(r.start) && !it.date.isAfter(r.end) }
                .fold(Money.ZERO) { sum, e -> sum + e.amount }
            val salary = r.pool - oldIncome
            val s = CycleCalculator.summarize(Cycle(r.start, r.end, salary), kept, paymentMethods, fixedDeductions)
            CycleResult(r.start, r.end, s.pool, s.salarySpent, s.remaining)
        }

        val (newBalances, newTransfers) = if (replay(cycleResults, transfers).first == balances) {
            replay(results, transfers)
        } else {
            // The stored totals don't come from the history alone (an older version, say): adjust by the difference.
            adjust(balances, cycleResults, results) to transfers
        }
        return RangeDeletionResult(kept, results, newBalances, newTransfers, removed)
    }

    /**
     * Builds Savings and Debt from closed cycles and transfers in date order. A transfer that no
     * longer fits (not enough savings or debt left) is made smaller, or dropped.
     */
    internal fun replay(results: List<CycleResult>, transfers: List<BalanceTransfer>): Pair<Balances, List<BalanceTransfer>> {
        // A cycle's result lands the day after it ends; on the same day it comes before any transfer.
        val events = results.map { it.end.plusDays(1) to (it as Any) } + transfers.map { it.date to (it as Any) }
        var b = Balances()
        val kept = mutableListOf<BalanceTransfer>()
        for ((_, event) in events.sortedWith(compareBy({ it.first }, { if (it.second is CycleResult) 0 else 1 }))) {
            when (event) {
                is CycleResult -> b = b.withCycleResult(event)
                is BalanceTransfer -> {
                    val fits = when (event.kind) {
                        TransferKind.SAVINGS_TO_DEBT -> minOf(event.amount, b.savings, b.debt)
                        TransferKind.DEBT_REPAID -> minOf(event.amount, b.debt)
                    }
                    if (!fits.isPositive) continue
                    b = when (event.kind) {
                        TransferKind.SAVINGS_TO_DEBT -> b.useSavingsForDebt(fits)
                        TransferKind.DEBT_REPAID -> b.repayDebt(fits)
                    }
                    kept += event.copy(amount = fits)
                }
            }
        }
        return b to kept
    }

    private fun adjust(balances: Balances, old: List<CycleResult>, new: List<CycleResult>): Balances {
        fun saved(list: List<CycleResult>) = list.fold(Money.ZERO) { s, r -> if (r.balance.isNegative) s else s + r.balance }
        fun owed(list: List<CycleResult>) = list.fold(Money.ZERO) { s, r -> if (r.balance.isNegative) s - r.balance else s }
        val savings = balances.savings + saved(new) - saved(old)
        val debt = balances.debt + owed(new) - owed(old)
        return Balances(if (savings.isNegative) Money.ZERO else savings, if (debt.isNegative) Money.ZERO else debt)
    }
}
