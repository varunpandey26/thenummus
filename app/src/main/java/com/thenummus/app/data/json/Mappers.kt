package com.thenummus.app.data.json

import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.ForeignAmount
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.AppMode
import com.thenummus.app.domain.model.Profile
import com.thenummus.app.domain.model.RecurringItem
import com.thenummus.app.domain.model.RecurringKind
import com.thenummus.app.domain.model.RecurringRecord
import com.thenummus.app.domain.model.TransferKind
import java.time.LocalDate

// Profile

fun Profile.toJson(updatedAt: Long) = ProfileFile(
    updatedAt = updatedAt,
    salaryDay = salaryDay,
    salaryPaise = salary.paise,
    categories = categories.map { CategoryJson(it.id, it.name, it.archived) },
    paymentMethods = paymentMethods.map { PaymentMethodJson(it.id, it.name, it.isCreditCard, it.archived) },
    fixedDeductions = fixedDeductions.map {
        FixedDeductionJson(it.id, it.name, it.amount.paise, it.dayOfMonth, it.categoryId, it.paymentMethodId, it.active, it.group)
    },
    imports = imports.map {
        ImportRecordJson(it.id, it.date.toString(), it.fileName, it.entryCount, it.categoryIds, it.paymentMethodIds)
    },
    mode = if (mode == AppMode.TRACKING) "tracking" else "salary",
    monthlyLimitPaise = monthlyLimit?.paise,
    recurring = recurring.map { it.toJson() },
    defaultsVersion = defaultsVersion,
    currency = currency,
    favoriteCurrencies = favoriteCurrencies,
)

fun RecurringItem.toJson() = RecurringItemJson(
    id = id,
    kind = kind.name.lowercase(),
    name = name,
    group = group,
    amountPaise = amount?.paise,
    everyMonths = everyMonths,
    nextDate = nextDate.toString(),
    remindDaysBefore = remindDaysBefore,
    categoryId = categoryId,
    paymentMethodId = paymentMethodId,
    insurer = insurer,
    policyNumber = policyNumber,
    coverStart = coverStart?.toString(),
    history = history.map {
        RecurringRecordJson(
            it.date.toString(), it.amount?.paise, it.skipped, it.note,
            it.coverStart?.toString(), it.coverEnd?.toString(), it.entryId,
        )
    },
)

fun RecurringItemJson.toDomain() = RecurringItem(
    id = id,
    kind = RecurringKind.entries.firstOrNull { it.name.equals(kind, ignoreCase = true) } ?: RecurringKind.PAYMENT,
    name = name,
    group = group?.takeIf { it.isNotBlank() },
    amount = amountPaise?.takeIf { it > 0 }?.let(::Money),
    everyMonths = everyMonths.coerceIn(1, RecurringItem.MAX_MONTHS),
    nextDate = LocalDate.parse(nextDate),
    remindDaysBefore = remindDaysBefore.coerceIn(0, 365),
    categoryId = categoryId,
    paymentMethodId = paymentMethodId,
    insurer = insurer,
    policyNumber = policyNumber,
    coverStart = coverStart?.let(LocalDate::parse),
    history = history.map {
        RecurringRecord(
            date = LocalDate.parse(it.date),
            amount = it.amountPaise?.takeIf { p -> p > 0 }?.let(::Money),
            skipped = it.skipped,
            note = it.note,
            coverStart = it.coverStart?.let(LocalDate::parse),
            coverEnd = it.coverEnd?.let(LocalDate::parse),
            entryId = it.entryId,
        )
    },
)

fun ProfileFile.toDomain() = Profile(
    salaryDay = salaryDay,
    salary = Money(salaryPaise),
    categories = categories.map { Category(it.id, it.name, it.archived) },
    paymentMethods = paymentMethods.map { PaymentMethod(it.id, it.name, it.isCreditCard, it.archived) },
    fixedDeductions = fixedDeductions.map {
        FixedDeduction(it.id, it.name, Money(it.amountPaise), it.dayOfMonth, it.categoryId, it.paymentMethodId, it.active, it.group)
    },
    imports = imports.map {
        ImportRecord(it.id, LocalDate.parse(it.date), it.fileName, it.entryCount, it.categoryIds, it.paymentMethodIds)
    },
    mode = if (mode == "tracking") AppMode.TRACKING else AppMode.SALARY,
    monthlyLimit = monthlyLimitPaise?.takeIf { it > 0 }?.let(::Money),
    recurring = recurring.map { it.toDomain() },
    defaultsVersion = defaultsVersion,
    currency = currency,
    favoriteCurrencies = favoriteCurrencies,
)

// Entries

fun Entry.toJson() = EntryJson(
    id = id,
    type = EntryTypeJson.valueOf(type.name),
    amountPaise = amount.paise,
    date = date.toString(),
    categoryId = categoryId,
    paymentMethodId = paymentMethodId,
    note = note,
    fixedDeductionId = fixedDeductionId,
    importId = importId,
    foreignPaise = foreign?.amount?.paise,
    foreignCurrency = foreign?.currency,
    foreignRate = foreign?.rate,
)

fun EntryJson.toDomain() = Entry(
    id = id,
    type = EntryType.valueOf(type.name),
    amount = Money(amountPaise),
    date = LocalDate.parse(date),
    categoryId = categoryId,
    paymentMethodId = paymentMethodId,
    note = note,
    fixedDeductionId = fixedDeductionId,
    importId = importId,
    foreign = if (foreignPaise != null && foreignCurrency != null && foreignRate != null) {
        ForeignAmount(Money(foreignPaise), foreignCurrency, foreignRate)
    } else null,
)

// Cycles, balances, transfers

fun Cycle.toJson() = CycleJson(start.toString(), end.toString(), salary.paise, appliedDeductionIds.sorted())

fun CycleJson.toDomain() = Cycle(
    start = LocalDate.parse(start),
    end = LocalDate.parse(end),
    salary = Money(salaryPaise),
    appliedDeductionIds = appliedDeductionIds.toSet(),
)

fun CycleResult.toJson() = CycleResultJson(
    start.toString(), end.toString(), pool.paise, salarySpent.paise, balance.paise,
)

fun CycleResultJson.toDomain() = CycleResult(
    start = LocalDate.parse(start),
    end = LocalDate.parse(end),
    pool = Money(poolPaise),
    salarySpent = Money(salarySpentPaise),
    balance = Money(balancePaise),
)

fun BalanceTransfer.toJson() = TransferJson(id, date.toString(), TransferKindJson.valueOf(kind.name), amount.paise)

fun TransferJson.toDomain() = BalanceTransfer(
    id = id,
    date = LocalDate.parse(date),
    kind = TransferKind.valueOf(kind.name),
    amount = Money(amountPaise),
)

fun BalancesFile.balances() = Balances(Money(savingsPaise), Money(debtPaise))
