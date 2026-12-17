package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Action
import com.swamendu.cckhata.domain.Role
import com.swamendu.cckhata.domain.can

/**
 * What a phone may ask the hub to do.
 *
 * The phone draws a button or it does not, but the decision is made here, on the PC. A client that
 * is hidden from a screen is not a client that is forbidden - so every route asks this object first.
 */
object HubAccess {

    /** Every request the phone can make of the hub. */
    enum class Call { READ_SUMMARY, READ_BILLS, READ_DEVICES, WRITE_QUOTE, DECIDE_DISCOUNT, READ_QUOTES }

    fun allowed(role: Role, call: Call): Boolean = when (call) {
        // anyone paired may look at the shop's own figures
        Call.READ_SUMMARY, Call.READ_BILLS, Call.READ_QUOTES -> true
        // the device list is a management view
        Call.READ_DEVICES -> role.can(Action.MANAGE_USERS)
        // the floor prepares a sale; it does not need to be a manager to do that
        Call.WRITE_QUOTE -> role.can(Action.BILL) || role.can(Action.EDIT_PRICE) || role == Role.DATA_ENTRY
        // money off is decided by the owner or a cluster manager, never by the person asking
        Call.DECIDE_DISCOUNT -> role == Role.OWNER || role == Role.CLUSTER_MANAGER
    }

    /** The sentence a refused phone is shown. Plain words, no jargon, and it says who can. */
    fun refusal(role: Role, call: Call): String = when (call) {
        Call.DECIDE_DISCOUNT -> "Only the owner or a cluster manager can decide a discount."
        Call.READ_DEVICES -> "Only the owner can see the list of paired phones."
        Call.WRITE_QUOTE -> "This phone is set up for viewing only. Ask the owner to change it."
        else -> role.label + " may not do this."
    }

    fun roleOf(s: String?): Role = Role.entries.firstOrNull { it.name == (s ?: "") } ?: Role.CASHIER
}
