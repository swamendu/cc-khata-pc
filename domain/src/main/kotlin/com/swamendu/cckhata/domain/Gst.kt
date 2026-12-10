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

/**
 * Inter-state means the buyer's State is not the seller's. Ported from `computeBill`.
 *
 * An unstated buyer is treated as local: a walk-in at the counter is a sale in the shop's own
 * State. What matters is that the comparison is between the two States - comparing against a
 * fixed "21" would call every sale inter-state in a shop anywhere else.
 */
fun isInterState(buyerState: String, sellerState: String): Boolean =
    sellerState.isNotBlank() && buyerState.isNotBlank() && sellerState.trim() != buyerState.trim()

const val HOME_STATE = "21"
