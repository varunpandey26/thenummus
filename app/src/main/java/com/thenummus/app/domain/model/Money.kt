package com.thenummus.app.domain.model

/**
 * An amount of money in whole paise. Never use floating point for money.
 */
@JvmInline
value class Money(val paise: Long) : Comparable<Money> {

    operator fun plus(other: Money) = Money(paise + other.paise)
    operator fun minus(other: Money) = Money(paise - other.paise)
    operator fun unaryMinus() = Money(-paise)
    override fun compareTo(other: Money) = paise.compareTo(other.paise)

    val isNegative get() = paise < 0
    val isPositive get() = paise > 0

    override fun toString() = "₹%d.%02d".format(paise / 100, kotlin.math.abs(paise % 100))

    companion object {
        val ZERO = Money(0)
        fun rupees(rupees: Long) = Money(rupees * 100)
    }
}

fun Iterable<Money>.sum(): Money = fold(Money.ZERO) { acc, m -> acc + m }
