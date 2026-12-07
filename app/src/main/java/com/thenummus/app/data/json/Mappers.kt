package com.thenummus.app.data.json

import com.thenummus.app.domain.Balances
import com.thenummus.app.domain.Cycle
import com.thenummus.app.domain.CycleResult
import com.thenummus.app.domain.model.BalanceTransfer
import com.thenummus.app.domain.model.Category
import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.ImportRecord
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import com.thenummus.app.domain.model.AppMode
import com.thenummus.app.domain.model.Profile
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
        FixedDeductionJson(it.id, it.name, it.amount.paise, it.dayOfMonth, it.categoryId, it.paymentMethodId, it.active)
    },
    imports = imports.map {
        ImportRecordJson(it.id, it.date.toString(), it.fileName, it.entryCount, it.categoryIds, it.paymentMethodIds)
    },
    mode = if (mode == AppMode.TRACKING) "tracking" else "salary",
    monthlyLimitPaise = monthlyLimit?.paise,
)

fun ProfileFile.toDomain() = Profile(
    salaryDay = salaryDay,
    salary = Money(salaryPaise),
    categories = categories.map { Category(it.id, it.name, it.archived) },
    paymentMethods = paymentMethods.map { PaymentMethod(it.id, it.name, it.isCreditCard, it.archived) },
    fixedDeductions = fixedDeductions.map {
        FixedDeduction(it.id, it.name, Money(it.amountPaise), it.dayOfMonth, it.categoryId, it.paymentMethodId, it.active)
    },
    imports = imports.map {
        ImportRecord(it.id, LocalDate.parse(it.date), it.fileName, it.entryCount, it.categoryIds, it.paymentMethodIds)
    },
    mode = if (mode == "tracking") AppMode.TRACKING else AppMode.SALARY,
    monthlyLimit = monthlyLimitPaise?.takeIf { it > 0 }?.let(::Money),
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
