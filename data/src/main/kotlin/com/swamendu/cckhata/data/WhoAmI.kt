package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.Role

/**
 * What a phone is told about itself when it pairs, and again whenever it asks.
 *
 * Without this a phone knows only that it holds a token. It cannot tell whether it should open the
 * quote builder or the owner's dashboard, and it cannot say which outlet it belongs to - so it
 * would have to guess, and a guess on a phone becomes a wrong bill at a counter.
 */
object WhoAmI {

    data class Answer(
        val name: String,
        val role: Role,
        val outlet: String,
        val outletName: String,
        val shop: String,
        val canWriteQuote: Boolean,
        val canDecideDiscount: Boolean,
        val canReadDevices: Boolean
    )

    fun of(db: Db, deviceName: String, role: Role): Answer {
        val outlet = Branches.active(db)
        return Answer(
            name = deviceName,
            role = role,
            outlet = outlet?.code ?: "S01",
            outletName = outlet?.name ?: "",
            shop = outlet?.name ?: "",
            canWriteQuote = HubAccess.allowed(role, HubAccess.Call.WRITE_QUOTE),
            canDecideDiscount = HubAccess.allowed(role, HubAccess.Call.DECIDE_DISCOUNT),
            canReadDevices = HubAccess.allowed(role, HubAccess.Call.READ_DEVICES)
        )
    }

    /** The three words the phone's own screens will use to decide which shell to open. */
    fun shellFor(role: Role): String = when {
        HubAccess.allowed(role, HubAccess.Call.DECIDE_DISCOUNT) -> "owner"
        HubAccess.allowed(role, HubAccess.Call.WRITE_QUOTE) -> "floor"
        else -> "viewer"
    }
}
