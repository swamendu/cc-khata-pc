package com.swamendu.cckhata.domain

enum class Role(val label: String) {
    OWNER("Owner"),
    CLUSTER_MANAGER("Cluster manager"),
    MANAGER("Manager"),
    CASHIER("Cashier"),
    AUDITOR("Auditor"),
    DATA_ENTRY("Data and scheme entry")
}

enum class Action(val label: String) {
    BILL("Bill a customer"),
    CANCEL_BILL("Cancel or credit a bill"),
    EDIT_PRICE("Change a price"),
    VIEW_MARGIN("See margin and scheme money"),
    VIEW_ALL_BILLS("See every bill, not only today's"),
    RECEIVE_STOCK("Receive stock"),
    AUDIT("Count stock"),
    MANAGE_SCHEMES("Create schemes"),
    BACKUP("Write or restore a backup"),
    MANAGE_USERS("Add or remove people")
}

/**
 * What each role may do.
 *
 * The cashier is deliberately narrow: a person who can bill is not a person who can change a
 * price, cancel a bill or read the day's margin. Most loss in a shop comes from someone with
 * legitimate access, not from a stranger.
 */
fun Role.can(action: Action): Boolean = when (this) {
    Role.OWNER -> true
    // a cluster manager runs several outlets but does not add or remove people
    Role.CLUSTER_MANAGER -> action != Action.MANAGE_USERS
    Role.MANAGER -> action != Action.MANAGE_USERS
    Role.CASHIER -> action == Action.BILL
    Role.AUDITOR -> action == Action.AUDIT || action == Action.VIEW_ALL_BILLS
    Role.DATA_ENTRY -> action == Action.MANAGE_SCHEMES || action == Action.RECEIVE_STOCK ||
        action == Action.EDIT_PRICE
}
