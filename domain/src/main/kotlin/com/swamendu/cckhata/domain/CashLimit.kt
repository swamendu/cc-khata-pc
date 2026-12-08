package com.swamendu.cckhata.domain

const val CASH_LIMIT = 200000.0

data class CashGuard(val total: Double, val level: Int)

/**
 * Section 186: two lakh or more in cash is barred. It bites one person in a day, one transaction,
 * one event. Level 2 is a breach, level 1 is approaching. The guard warns and NEVER blocks a bill.
 */
fun cashGuard(todayCash: Double, thisBillCash: Double): CashGuard {
    val total = todayCash + thisBillCash
    val level = when {
        total >= CASH_LIMIT -> 2
        total >= CASH_LIMIT * 0.9 -> 1
        else -> 0
    }
    return CashGuard(total, level)
}
