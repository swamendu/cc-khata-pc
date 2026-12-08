package com.swamendu.cckhata.domain

/**
 * Place of supply decides the tax. The buyer's registration state never decides it alone -
 * a buyer registered in Odisha who takes delivery in Bengal is an inter-state supply.
 */
fun placeOfSupply(buyerState: String, sellerState: String): String {
    val b = buyerState.trim().filter { it.isDigit() }.take(2)
    if (b.length == 2) return b
    val s = sellerState.trim().filter { it.isDigit() }.take(2)
    return if (s.length == 2) s else HOME_STATE
}

fun isInterState(buyerState: String, sellerState: String): Boolean =
    placeOfSupply(buyerState, sellerState) != HOME_STATE

const val HOME_STATE = "21"
