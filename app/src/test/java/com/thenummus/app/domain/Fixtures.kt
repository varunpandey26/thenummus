package com.thenummus.app.domain

import com.thenummus.app.domain.model.Entry
import com.thenummus.app.domain.model.EntryType
import com.thenummus.app.domain.model.FixedDeduction
import com.thenummus.app.domain.model.Money
import com.thenummus.app.domain.model.PaymentMethod
import java.time.LocalDate

fun d(year: Int, month: Int, day: Int): LocalDate = LocalDate.of(year, month, day)
fun rs(rupees: Long) = Money.rupees(rupees)

val UPI = PaymentMethod("upi", "UPI", isCreditCard = false)
val CASH = PaymentMethod("cash", "Cash", isCreditCard = false)
val CARD = PaymentMethod("card", "Credit card", isCreditCard = true)
val METHODS = listOf(UPI, CASH, CARD).associateBy { it.id }

private var counter = 0
fun nextId() = "id-${++counter}"

fun expense(amount: Long, date: LocalDate, method: PaymentMethod = UPI, category: String? = "food") =
    Entry(nextId(), EntryType.EXPENSE, rs(amount), date, category, method.id)

fun income(amount: Long, date: LocalDate) =
    Entry(nextId(), EntryType.INCOME, rs(amount), date)

fun refund(amount: Long, date: LocalDate, method: PaymentMethod = UPI, category: String? = "food") =
    Entry(nextId(), EntryType.REFUND, rs(amount), date, category, method.id)

fun cardBill(amount: Long, date: LocalDate, method: PaymentMethod = UPI) =
    Entry(nextId(), EntryType.CARD_BILL_PAYMENT, rs(amount), date, null, method.id)

fun deduction(
    id: String,
    amount: Long,
    day: Int,
    method: PaymentMethod = UPI,
    active: Boolean = true,
) = FixedDeduction(id, id, rs(amount), day, "home", method.id, active)
