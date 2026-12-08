package com.swamendu.cckhata.domain

data class PinHit(val state: String, val district: String)

/** Where a pincode lookup comes from, so the rule can be tested without the 19,000-row file. */
interface PincodeSource {
    fun exact(pin: String): PinHit?
    fun candidates(pin: String): Set<String>
}

data class PlaceOfSupply(val state: String, val source: String, val district: String = "")

val STATE_NAMES: Map<String, String> = mapOf(
    "01" to "Jammu & Kashmir", "02" to "Himachal Pradesh", "03" to "Punjab", "04" to "Chandigarh",
    "05" to "Uttarakhand", "06" to "Haryana", "07" to "Delhi", "08" to "Rajasthan",
    "09" to "Uttar Pradesh", "10" to "Bihar", "11" to "Sikkim", "12" to "Arunachal Pradesh",
    "13" to "Nagaland", "14" to "Manipur", "15" to "Mizoram", "16" to "Tripura",
    "17" to "Meghalaya", "18" to "Assam", "19" to "West Bengal", "20" to "Jharkhand",
    "21" to "Odisha", "22" to "Chhattisgarh", "23" to "Madhya Pradesh", "24" to "Gujarat",
    "26" to "Dadra & Nagar Haveli and Daman & Diu", "27" to "Maharashtra", "29" to "Karnataka",
    "30" to "Goa", "31" to "Lakshadweep", "32" to "Kerala", "33" to "Tamil Nadu",
    "34" to "Puducherry", "35" to "Andaman & Nicobar Islands", "36" to "Telangana",
    "37" to "Andhra Pradesh", "38" to "Ladakh"
)

fun stateName(code: String): String = STATE_NAMES[code.trim()] ?: "State " + code

/** The first two digits of a GSTIN are the State. */
fun stateFromGstin(gstin: String): String? {
    val g = gstin.trim().take(2)
    return if (g.length == 2 && g.all { it.isDigit() } && STATE_NAMES.containsKey(g)) g else null
}

/** The State box takes a name ("Odisha", "odis") or a code ("21") and answers with the code. */
fun stateCodeFromName(text: String): String? {
    val t = text.trim()
    if (t.length == 2 && t.all { it.isDigit() }) return if (STATE_NAMES.containsKey(t)) t else null
    val lower = t.lowercase()
    if (lower.isBlank()) return null
    STATE_NAMES.entries.firstOrNull { it.value.lowercase() == lower }?.let { return it.key }
    return STATE_NAMES.entries.firstOrNull { it.value.lowercase().startsWith(lower) }?.key
}

/**
 * The State decides the tax: the same State is CGST+SGST, a different one is IGST. The law asks
 * for the State, not the pincode - so a pincode only ever PROPOSES a State, and a pincode that
 * covers two States proposes nothing at all rather than guessing one.
 */
fun resolvePlaceOfSupply(
    pincode: String,
    gstin: String,
    typed: String,
    sellerState: String,
    pins: PincodeSource
): PlaceOfSupply {
    stateFromGstin(gstin)?.let { return PlaceOfSupply(it, "gstin") }

    val pin = pincode.trim()
    if (pin.length == 6 && pin.all { it.isDigit() }) {
        val hit = pins.exact(pin)
        if (hit != null && hit.state.isNotBlank()) return PlaceOfSupply(hit.state, "pincode", hit.district)
        val cands = pins.candidates(pin)
        if (cands.size == 1) return PlaceOfSupply(cands.first(), "prefix")
        if (cands.size > 1) return PlaceOfSupply("", "ambiguous")
    }

    val t = typed.trim().filter { it.isDigit() }.take(2)
    if (t.length == 2) return PlaceOfSupply(t, "typed")

    val s = sellerState.trim().filter { it.isDigit() }.take(2)
    return PlaceOfSupply(if (s.length == 2) s else "21", "assumed")
}
