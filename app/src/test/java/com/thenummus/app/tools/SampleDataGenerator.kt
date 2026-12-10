package com.thenummus.app.tools

import com.thenummus.app.data.FinanceRepository
import com.thenummus.app.data.FinanceState
import com.thenummus.app.data.json.BalancesFile
import com.thenummus.app.data.json.FileNames
import com.thenummus.app.data.json.JsonFileStore
import com.thenummus.app.data.json.LedgerFile
import com.thenummus.app.data.json.ProfileFile
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.time.Clock
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import kotlin.random.Random

/**
 * Not a test: writes a year of made-up data (salary ₹1,00,000 on the 1st, Jan 2026 to [END]) for
 * trying the app by hand. It drives the real repository day by day with a pretend clock, so cycles,
 * savings, debt, fixed deductions and recurring items come out exactly as the app would make them.
 *
 * Runs only when NUMMUS_SAMPLE_OUT names an output folder:
 *   NUMMUS_SAMPLE_OUT=<folder> gradlew testDebugUnitTest --tests '*SampleDataGenerator*'
 * The folder then holds profile.json, balances.json and ledger-2026.json, stamped with the real
 * time so they are newer than any copy on Drive.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SampleDataGenerator {

    private class PretendClock(var now: Instant, private val zone: ZoneId) : Clock() {
        override fun getZone() = zone
        override fun withZone(zone: ZoneId) = PretendClock(now, zone)
        override fun instant() = now
    }

    /**
     * Retries a change when Windows briefly locks a data file (virus scanning a file just written).
     * A failed change leaves the repository as it was, so running it again is safe.
     */
    private class Retrying(val r: FinanceRepository) {
        val state get() = r.state
        private suspend fun <T> retry(block: suspend () -> T): T {
            repeat(50) {
                try { return block() } catch (_: java.nio.file.AccessDeniedException) { Thread.sleep(40) }
            }
            return block()
        }
        suspend fun load() = retry { r.load() }
        suspend fun refresh() = retry { r.refresh() }
        suspend fun setUp(day: Int, salary: Money) = retry { r.setUp(day, salary) }
        suspend fun updateProfile(t: (Profile) -> Profile) = retry { r.updateProfile(t) }
        suspend fun saveFixedDeduction(d: FixedDeduction) = retry { r.saveFixedDeduction(d) }
        suspend fun saveRecurring(i: RecurringItem) = retry { r.saveRecurring(i) }
        suspend fun addEntry(type: EntryType, amount: Money, date: LocalDate, cat: String?, method: String?, note: String, foreign: ForeignAmount? = null) =
            retry { r.addEntry(type, amount, date, cat, method, note, foreign) }
        suspend fun markRecurringDone(id: String, on: LocalDate, amount: Money?, next: LocalDate, coverStart: LocalDate?) =
            retry { r.markRecurringDone(id, on, amount, next, coverStart = coverStart) }
        suspend fun skipRecurring(id: String) = retry { r.skipRecurring(id) }
        suspend fun useSavingsForDebt(m: Money) = retry { r.useSavingsForDebt(m) }
        suspend fun repayDebt(m: Money) = retry { r.repayDebt(m) }
    }

    private val zone = ZoneId.of("Asia/Kolkata")
    private val rnd = Random(2026)

    @Test
    fun generate() = runTest {
        val out = System.getenv("NUMMUS_SAMPLE_OUT")
        assumeTrue("Set NUMMUS_SAMPLE_OUT to make sample data", !out.isNullOrBlank())
        val dir = File(out!!).apply { deleteRecursively(); mkdirs() }

        val clock = PretendClock(Instant.EPOCH, zone)
        fun at(day: LocalDate) { clock.now = day.atTime(21, 0).atZone(zone).toInstant() }
        val store = JsonFileStore(dir)
        val repo = Retrying(FinanceRepository(store, clock, UnconfinedTestDispatcher(testScheduler)) { UUID.randomUUID().toString() })
        fun data() = (repo.state.value as FinanceState.Ready).data

        val start = LocalDate.of(2026, 1, 1)
        at(start)
        repo.load()
        repo.setUp(1, Money.rupees(100_000))

        // Lists: two named cards, a wallet that gets removed in May, a pet category removed in July.
        repo.updateProfile { p ->
            p.copy(
                categories = p.categories + Category(UUID.randomUUID().toString(), "Pet care"),
                paymentMethods = p.paymentMethods.map { if (it.isCreditCard) it.copy(name = "HDFC Millennia") else it } +
                    PaymentMethod(UUID.randomUUID().toString(), "SBI SimplyCLICK", isCreditCard = true) +
                    PaymentMethod(UUID.randomUUID().toString(), "Paytm wallet", isCreditCard = false),
                favoriteCurrencies = listOf("AED", "USD", "EUR"),
            )
        }
        val cat = data().profile.categories.associate { it.name to it.id }
        val pay = data().profile.paymentMethods.associate { it.name to it.id }
        val food = cat.getValue("Online food orders"); val essential = cat.getValue("Essential needs")
        val personal = cat.getValue("Personal needs"); val home = cat.getValue("Home needs")
        val bills = cat.getValue("Bills & utilities"); val travel = cat.getValue("Travel")
        val health = cat.getValue("Health"); val fun_ = cat.getValue("Entertainment")
        val invest = cat.getValue("Investments"); val other = cat.getValue("Other"); val pet = cat.getValue("Pet care")
        val upi = pay.getValue("UPI"); val cash = pay.getValue("Cash"); val debit = pay.getValue("Debit card")
        val bank = pay.getValue("Bank transfer"); val hdfc = pay.getValue("HDFC Millennia")
        val sbi = pay.getValue("SBI SimplyCLICK"); val paytm = pay.getValue("Paytm wallet")
        val cards = listOf(hdfc to "HDFC Millennia", sbi to "SBI SimplyCLICK")

        // Taken automatically each month.
        val deductions = listOf(
            FixedDeduction("fd-rent", "Rent", Money.rupees(25_000), 2, home, bank, group = "Home"),
            FixedDeduction("fd-sip", "SIP – Nifty 50 index fund", Money.rupees(10_000), 5, invest, bank),
            FixedDeduction("fd-maid", "Maid", Money.rupees(3_000), 7, home, cash, group = "Home"),
            FixedDeduction("fd-emi", "Bike EMI", Money.rupees(4_200), 10, bills, bank, group = "Bike"),
            FixedDeduction("fd-net", "Airtel fibre", Money.rupees(799), 12, bills, upi, group = "Home"),
            FixedDeduction("fd-netflix", "Netflix", Money.rupees(649), 15, fun_, hdfc),
        )
        deductions.forEach { repo.saveFixedDeduction(it) }

        // Reminded before they're due, marked done by hand.
        fun d(m: Int, day: Int, y: Int = 2026) = LocalDate.of(y, m, day)
        val recurring = listOf(
            RecurringItem("rc-gym", RecurringKind.PAYMENT, "Gym – quarterly", amount = Money.rupees(4_500), everyMonths = 3,
                nextDate = d(1, 6), categoryId = health, paymentMethodId = upi),
            RecurringItem("rc-prime", RecurringKind.PAYMENT, "Amazon Prime", amount = Money.rupees(1_499), everyMonths = 12,
                nextDate = d(2, 14), categoryId = fun_, paymentMethodId = hdfc),
            RecurringItem("rc-bike-ins", RecurringKind.INSURANCE, "Bike insurance", group = "Bike", amount = Money.rupees(1_850),
                everyMonths = 12, nextDate = d(3, 22), categoryId = bills, paymentMethodId = upi, insurer = "Acko",
                policyNumber = "ACK-2W-448190", coverStart = d(3, 23, 2025)),
            RecurringItem("rc-health-ins", RecurringKind.INSURANCE, "Health insurance – family", amount = Money.rupees(18_500),
                everyMonths = 12, nextDate = d(8, 9), categoryId = health, paymentMethodId = bank, insurer = "Star Health",
                policyNumber = "SH-FF-2210937", coverStart = d(8, 10, 2025)),
            RecurringItem("rc-lic", RecurringKind.INSURANCE, "LIC term plan", amount = Money.rupees(12_000), everyMonths = 12,
                nextDate = d(12, 28), categoryId = invest, paymentMethodId = bank, insurer = "LIC", policyNumber = "LIC-91827364",
                coverStart = d(12, 29, 2025)),
            RecurringItem("rc-puc", RecurringKind.RENEWAL, "PUC certificate", group = "Bike", amount = Money.rupees(100),
                everyMonths = 6, nextDate = d(6, 18), categoryId = bills, paymentMethodId = cash),
            RecurringItem("rc-passport", RecurringKind.RENEWAL, "Passport", everyMonths = 120, nextDate = d(3, 14, 2029)),
            RecurringItem("rc-bike-service", RecurringKind.SERVICE, "Bike service", group = "Bike", amount = Money.rupees(1_200),
                everyMonths = 4, nextDate = d(2, 20), categoryId = travel, paymentMethodId = upi),
            RecurringItem("rc-ac", RecurringKind.SERVICE, "AC service", group = "Home", amount = Money.rupees(900),
                everyMonths = 6, nextDate = d(4, 10), categoryId = home, paymentMethodId = upi),
            RecurringItem("rc-purifier", RecurringKind.SERVICE, "Water purifier service", group = "Home", amount = Money.rupees(1_500),
                everyMonths = 6, nextDate = d(6, 5), categoryId = home, paymentMethodId = upi),
        )
        recurring.forEach { repo.saveRecurring(it) }

        // Done on a given day (amount, cover start for insurance), or skipped.
        val done = mapOf(
            d(1, 6) to listOf(Triple("rc-gym", 4_500L, null as LocalDate?)),
            d(2, 14) to listOf(Triple("rc-prime", 1_499L, null)),
            d(2, 22) to listOf(Triple("rc-bike-service", 1_150L, null)),
            d(3, 20) to listOf(Triple("rc-bike-ins", 1_920L, d(3, 23))),
            d(4, 6) to listOf(Triple("rc-gym", 4_500L, null)),
            d(4, 12) to listOf(Triple("rc-ac", 900L, null)),
            d(6, 15) to listOf(Triple("rc-puc", 100L, null)),
            d(6, 21) to listOf(Triple("rc-bike-service", 1_480L, null)),
            d(7, 6) to listOf(Triple("rc-gym", 4_800L, null)),
            d(8, 5) to listOf(Triple("rc-health-ins", 19_200L, d(8, 10))),
            d(10, 6) to listOf(Triple("rc-gym", 4_800L, null)),
            d(10, 11) to listOf(Triple("rc-ac", 950L, null)),
            d(10, 19) to listOf(Triple("rc-bike-service", 1_250L, null)),
        )
        val skipped = mapOf(d(6, 5) to "rc-purifier")

        // One-off days: (type, rupees, category, method, note, foreign AED).
        data class Once(val type: EntryType, val rupees: Long, val cat: String?, val method: String, val note: String, val aed: Long? = null)
        val aedRate = 22.75
        fun aed(amount: Long, cat: String, note: String) = Once(EntryType.EXPENSE, Math.round(amount * aedRate), cat, sbi, note, amount)
        val events = mapOf(
            d(1, 14) to listOf(Once(EntryType.EXPENSE, 1_250, other, upi, "Makar Sankranti – kites & sweets")),
            d(1, 26) to listOf(Once(EntryType.EXPENSE, 2_800, personal, hdfc, "Republic Day sale – jacket")),
            d(2, 14) to listOf(Once(EntryType.EXPENSE, 3_400, fun_, hdfc, "Valentine's dinner")),
            d(2, 18) to listOf(Once(EntryType.INCOME, 12_000, null, bank, "Freelance – logo design")),
            d(3, 4) to listOf(Once(EntryType.EXPENSE, 1_600, other, upi, "Holi – colours & sweets")),
            d(3, 9) to listOf(Once(EntryType.REFUND, 1_299, personal, hdfc, "Amazon refund – headphones")),
            d(3, 28) to listOf(Once(EntryType.EXPENSE, 6_999, home, hdfc, "Mixer grinder")),
            d(4, 22) to listOf(Once(EntryType.INCOME, 8_500, null, bank, "Freelance – website fixes")),
            d(5, 2) to listOf(Once(EntryType.EXPENSE, 11_800, travel, hdfc, "Flights to Goa")),
            d(5, 15) to listOf(Once(EntryType.EXPENSE, 14_500, travel, hdfc, "Hotel – Goa, 4 nights"),
                Once(EntryType.EXPENSE, 2_400, travel, cash, "Scooter rent – Goa")),
            d(5, 16) to listOf(Once(EntryType.EXPENSE, 2_150, food, hdfc, "Beach shack dinner")),
            d(5, 17) to listOf(Once(EntryType.EXPENSE, 3_200, personal, hdfc, "Goa – shopping"),
                Once(EntryType.EXPENSE, 1_800, fun_, cash, "Water sports")),
            d(5, 18) to listOf(Once(EntryType.EXPENSE, 1_650, food, upi, "Seafood lunch")),
            d(6, 3) to listOf(Once(EntryType.REFUND, 150, other, upi, "UPI cashback")),
            d(6, 24) to listOf(Once(EntryType.EXPENSE, 8_900, personal, sbi, "New phone case & earbuds")),
            d(7, 15) to listOf(Once(EntryType.INCOME, 15_000, null, bank, "Freelance – app screens")),
            d(7, 30) to listOf(Once(EntryType.EXPENSE, 4_500, other, upi, "Friend's wedding gift")),
            d(8, 10) to listOf(Once(EntryType.EXPENSE, 28_000, travel, sbi, "Flights to Dubai")),
            d(8, 14) to listOf(Once(EntryType.EXPENSE, 9_800, health, debit, "Hospital – viral fever")),
            d(8, 21) to listOf(Once(EntryType.REFUND, 2_199, personal, sbi, "Myntra return")),
            d(9, 9) to listOf(Once(EntryType.INCOME, 10_000, null, bank, "Freelance – brochure")),
            d(9, 18) to listOf(aed(1_800, travel, "Hotel – Dubai Marina"), aed(140, food, "Dinner – Al Mallah")),
            d(9, 19) to listOf(aed(350, fun_, "Desert safari"), aed(95, food, "Lunch – Dubai Mall")),
            d(9, 20) to listOf(aed(900, personal, "Dubai Mall – shopping"), aed(175, fun_, "Burj Khalifa tickets")),
            d(9, 21) to listOf(aed(260, food, "Brunch & coffee"), aed(80, travel, "Metro & taxi")),
            d(9, 22) to listOf(aed(420, personal, "Duty free – perfume")),
            d(10, 25) to listOf(Once(EntryType.EXPENSE, 7_400, personal, hdfc, "Diwali clothes")),
            d(10, 31) to listOf(Once(EntryType.EXPENSE, 3_600, home, sbi, "Diwali lights & decor")),
            d(11, 2) to listOf(Once(EntryType.EXPENSE, 5_200, other, hdfc, "Diwali gifts – family")),
            d(11, 6) to listOf(Once(EntryType.INCOME, 30_000, null, bank, "Diwali bonus")),
            d(11, 7) to listOf(Once(EntryType.EXPENSE, 2_900, food, upi, "Sweets & dry fruits"),
                Once(EntryType.EXPENSE, 1_500, fun_, cash, "Crackers")),
            d(11, 20) to listOf(Once(EntryType.INCOME, 9_000, null, bank, "Freelance – banner set")),
            d(12, 6) to listOf(Once(EntryType.EXPENSE, 2_499, personal, sbi, "Winter jacket")),
        )
        val away = (d(5, 15)..d(5, 19)) + (d(9, 18)..d(9, 22))

        fun pick(vararg options: Pair<String, Int>): String {
            var n = rnd.nextInt(options.sumOf { it.second })
            for ((v, w) in options) { if (n < w) return v; n -= w }
            return options.last().first
        }
        fun amount(lo: Int, hi: Int) = rnd.nextInt(lo, hi + 1).toLong().let { if (rnd.nextInt(4) == 0) it / 10 * 10 else it }
        suspend fun spend(day: LocalDate, rupees: Long, category: String?, method: String, note: String) {
            repo.addEntry(EntryType.EXPENSE, Money.rupees(rupees), day, category, method, note)
        }

        val end = END
        var day = start
        while (!day.isAfter(end)) {
            at(day)
            repo.refresh()
            val weekend = day.dayOfWeek == DayOfWeek.SATURDAY || day.dayOfWeek == DayOfWeek.SUNDAY
            val wallet = if (day.monthValue <= 4) paytm else upi

            // Things removed part-way through the year.
            if (day == d(5, 1)) repo.updateProfile { p -> p.copy(paymentMethods = p.paymentMethods.map { if (it.id == paytm) it.copy(archived = true) else it }) }
            if (day == d(7, 1)) repo.updateProfile { p -> p.copy(categories = p.categories.map { if (it.id == pet) it.copy(archived = true) else it }) }
            if (day == d(9, 1)) repo.saveFixedDeduction(deductions.first { it.id == "fd-emi" }.copy(active = false))

            // Card bills: last cycle's card spends, paid on the 12th from the bank.
            if (day.dayOfMonth == 12 && day.monthValue > 1) {
                val last = day.minusMonths(1).withDayOfMonth(1)..day.withDayOfMonth(1).minusDays(1)
                for ((id, name) in cards) {
                    val owed = data().entries.filter { it.paymentMethodId == id && it.date in last }
                        .sumOf { if (it.type == EntryType.REFUND) -it.amount.paise else it.amount.paise }
                    if (owed > 0) repo.addEntry(EntryType.CARD_BILL_PAYMENT, Money(owed), day, null, bank, "$name bill")
                }
            }

            // Monthly bills.
            if (day.dayOfMonth == 8) {
                val summer = day.monthValue in 4..6
                spend(day, if (summer) amount(2_900, 3_800) else amount(1_200, 1_900), bills, upi, "Electricity – BESCOM")
            }
            if (day.dayOfMonth == 20) spend(day, 299, bills, wallet, "Jio recharge")
            if (day.dayOfMonth == 3) spend(day, amount(180, 260), bills, upi, "Gas cylinder")

            // Everyday spending (not while away on a trip, which has its own entries).
            if (day !in away) {
                if (rnd.nextDouble() < 0.38) {
                    val note = listOf("BigBasket", "Blinkit", "DMart", "Vegetables & fruits", "Milk & bread", "Zepto", "Kirana store").random(rnd)
                    spend(day, amount(220, 2_300), essential, pick(upi to 7, debit to 2, cash to 1), note)
                }
                if (rnd.nextDouble() < if (weekend) 0.6 else 0.32) {
                    val note = listOf("Swiggy", "Zomato", "Swiggy – biryani", "Zomato – pizza", "EatSure", "Swiggy – breakfast").random(rnd)
                    spend(day, amount(180, 950), food, pick(upi to 6, hdfc to 3, wallet to 1), note)
                }
                if (rnd.nextDouble() < 0.3) spend(day, amount(110, 480), travel, pick(upi to 8, cash to 2), listOf("Uber", "Ola", "Rapido", "Auto").random(rnd))
                if (day.dayOfWeek == DayOfWeek.SUNDAY) spend(day, amount(450, 900), travel, upi, "Petrol")
                if (rnd.nextDouble() < 0.08) {
                    val note = listOf("Haircut", "Myntra – shirt", "Shoes", "Skincare", "Ajio – t-shirts", "Watch strap").random(rnd)
                    spend(day, amount(300, 3_500), personal, pick(hdfc to 4, sbi to 3, upi to 3), note)
                }
                if (rnd.nextDouble() < 0.07) {
                    val note = listOf("Amazon – kitchen", "Cleaning supplies", "Bulbs & batteries", "Bedsheets", "Plants").random(rnd)
                    spend(day, amount(200, 2_500), home, pick(sbi to 5, upi to 5), note)
                }
                if (rnd.nextDouble() < 0.05) {
                    spend(day, amount(150, 1_200), health, pick(upi to 7, cash to 3), listOf("Pharmacy", "Doctor visit", "Lab test", "Vitamins").random(rnd))
                }
                if (day.dayOfWeek == DayOfWeek.SATURDAY && rnd.nextDouble() < 0.45) {
                    val note = listOf("Movie – PVR", "Bowling", "Stand-up show", "Cafe with friends", "Concert").random(rnd)
                    spend(day, amount(350, 1_800), fun_, pick(sbi to 6, upi to 4), note)
                }
                if (day.monthValue <= 6 && rnd.nextDouble() < 0.06) {
                    spend(day, amount(400, 2_000), pet, pick(upi to 6, wallet to 4), listOf("Dog food", "Vet", "Pet grooming", "Chew toys").random(rnd))
                }
            }

            for (e in events[day].orEmpty()) {
                val foreign = e.aed?.let { ForeignAmount(Money(it * 100), "AED", aedRate) }
                repo.addEntry(e.type, Money.rupees(e.rupees), day, e.cat, e.method, e.note, foreign)
            }
            for ((id, rupees, coverStart) in done[day].orEmpty()) {
                val item = data().profile.recurring.first { it.id == id }
                repo.markRecurringDone(id, day, Money.rupees(rupees), item.nextDate.plusMonths(item.everyMonths.toLong()), coverStart = coverStart)
            }
            skipped[day]?.let { repo.skipRecurring(it) }

            // Savings & Debt: clear debt from savings when there's some, and pay part of it back later.
            if (day == d(7, 3) || day == d(11, 3)) {
                val b = data().balances
                val use = minOf(b.savings, b.debt)
                if (use.isPositive) repo.useSavingsForDebt(halfInRupees(use))
            }
            if (day == d(12, 2)) {
                val debt = data().balances.debt
                if (debt.isPositive) repo.repayDebt(halfInRupees(debt))
            }
            day = day.plusDays(1)
        }

        // Stamp the real time, so these files are newer than any copy on Drive.
        val now = System.currentTimeMillis()
        fun settle(block: () -> Unit) {
            repeat(50) { try { return block() } catch (_: java.nio.file.AccessDeniedException) { Thread.sleep(40) } }
            block()
        }
        settle { store.read(FileNames.PROFILE, ProfileFile.serializer())!!.let { store.write(FileNames.PROFILE, ProfileFile.serializer(), it.copy(updatedAt = now)) } }
        settle { store.read(FileNames.BALANCES, BalancesFile.serializer())!!.let { store.write(FileNames.BALANCES, BalancesFile.serializer(), it.copy(updatedAt = now)) } }
        val ledger = FileNames.ledger(2026)
        settle { store.read(ledger, LedgerFile.serializer())!!.let { store.write(ledger, LedgerFile.serializer(), it.copy(updatedAt = now)) } }

        val final = data()
        println("Entries: ${final.entries.size}")
        final.cycleResults.forEach { println("${it.start}..${it.end}  pool ${it.pool}  spent ${it.salarySpent}  left ${it.balance}") }
        println("Savings ${final.balances.savings}  Debt ${final.balances.debt}  Transfers ${final.transfers.size}")
        println("Files: ${store.list()}")
    }

    private fun halfInRupees(m: Money) = Money(m.paise / 200 * 100)

    private operator fun ClosedRange<LocalDate>.plus(other: ClosedRange<LocalDate>): Set<LocalDate> =
        (generateSequence(start) { it.plusDays(1) }.takeWhile { !it.isAfter(endInclusive) } +
            generateSequence(other.start) { it.plusDays(1) }.takeWhile { !it.isAfter(other.endInclusive) }).toSet()

    companion object {
        /** The last day with entries: "today" when the sample was made. */
        val END: LocalDate = LocalDate.of(2026, 12, 11)
    }
}
