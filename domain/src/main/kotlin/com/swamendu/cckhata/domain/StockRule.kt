package com.swamendu.cckhata.domain

enum class Ident { IMEI, SERIAL2, SERIAL, NONE }

/** What the category says identifies one unit. Accessories and service have no serial. */
fun identFor(category: String): Ident = when (category.trim().lowercase()) {
    "mobile", "watch" -> Ident.IMEI
    "ac", "air conditioner" -> Ident.SERIAL2
    "earbuds", "accessories", "spare part", "service" -> Ident.NONE
    else -> Ident.SERIAL
}

data class StockEntry(val model: String, val imei: String, val qty: Double, val variant: String = "")

enum class LineProblem(val message: String) {
    QTY("quantity must be more than zero"),
    SERIAL_NEEDED("this item needs its serial number"),
    ONE_PER_LINE("one serial per line"),
    WRONG_MODEL("the serial was received as a different model"),
    NOT_IN_STOCK("this serial is not in stock"),
    OVER_QTY("more than the quantity in stock")
}

/**
 * The one rule that BLOCKS. An invoice for goods the shop never received is a false document -
 * good for a loan, a warranty claim or an input credit - so the app must be unable to print one.
 * Mirrors billLineProblem() in the Android app.
 */
fun billLineProblem(
    stock: List<StockEntry>,
    category: String,
    serial: String,
    description: String,
    qty: Double
): LineProblem? {
    if (qty <= 0) return LineProblem.QTY

    fun descLabel(e: StockEntry) =
        e.model.trim() + (if (e.variant.isBlank()) "" else " " + e.variant.trim())

    fun imeis(e: StockEntry) =
        e.imei.replace(",", " ").split(" ", "\n", "\t").filter { it.isNotBlank() }

    if (identFor(category) == Ident.NONE) {
        val want = description.trim().lowercase()
        val have = stock.filter { it.qty > 0 && descLabel(it).lowercase() == want }.sumOf { it.qty }
        if (have <= 0) return LineProblem.NOT_IN_STOCK
        if (qty > have) return LineProblem.OVER_QTY
        return null
    }

    val ser = serial.trim()
    if (ser.isEmpty()) return LineProblem.SERIAL_NEEDED
    if (qty > 1) return LineProblem.ONE_PER_LINE

    for (e in stock) {
        if (e.qty > 0 && imeis(e).any { it.equals(ser, ignoreCase = true) }) {
            // billed under the model it was received as, or any handset could be dressed up
            return if (descLabel(e).trim().lowercase() != description.trim().lowercase())
                LineProblem.WRONG_MODEL else null
        }
    }
    return LineProblem.NOT_IN_STOCK
}
