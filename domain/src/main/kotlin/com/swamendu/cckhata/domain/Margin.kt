package com.swamendu.cckhata.domain

/**
 * The scheme is income; the dealer share and the interest subsidy are cost.
 * Same formula as loadMargin() in the Android app and true_margin() in money_test.py.
 */
fun trueMargin(
    sales: Double,
    cogs: Double,
    schemeEarned: Double,
    dealerShare: Double,
    interestSubsidy: Double
): Double = sales - cogs + schemeEarned - dealerShare - interestSubsidy
