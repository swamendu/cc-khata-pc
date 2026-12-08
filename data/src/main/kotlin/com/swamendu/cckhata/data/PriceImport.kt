package com.swamendu.cckhata.data

data class ImportReport(
    val imported: Int,
    val skipped: Int,
    val problems: List<String>
)

/**
 * A price list arrives as a spreadsheet. This reads the columns a distributor actually sends:
 *
 *   model,brand,hsn,gst,mrp,dp,mop,cash,card,finance
 *
 * A row without a model is skipped and named, never guessed at. A missing price column leaves
 * that mode empty so it falls back to the MOP rather than reading as free.
 */
object PriceImport {

    fun into(db: Db, text: String): ImportReport {
        var imported = 0
        var skipped = 0
        val problems = mutableListOf<String>()

        text.lines().forEachIndexed { i, raw ->
            val line = raw.trim()
            if (line.isEmpty()) return@forEachIndexed
            val cells = line.split(',', ';', '\t').map { it.trim() }
            val looksLikeHeader = i == 0 && cells.firstOrNull()?.lowercase()?.contains("model") == true
            if (looksLikeHeader) return@forEachIndexed

            if (cells.size < 2) {
                skipped++
                problems.add("line " + (i + 1) + ": not enough columns")
                return@forEachIndexed
            }
            val model = cells[0]
            if (model.isBlank()) {
                skipped++
                problems.add("line " + (i + 1) + ": no model")
                return@forEachIndexed
            }
            fun n(idx: Int) = cells.getOrNull(idx)?.toDoubleOrNull() ?: 0.0
            PriceList.upsert(
                db = db,
                model = model,
                brand = cells.getOrNull(1) ?: "",
                hsn = cells.getOrNull(2) ?: "",
                gstRate = n(3).takeIf { it > 0 } ?: 18.0,
                mrpRupees = n(4), dpRupees = n(5), mopRupees = n(6),
                cashRupees = n(7), cardRupees = n(8), financeRupees = n(9)
            )
            imported++
        }
        return ImportReport(imported, skipped, problems)
    }
}
