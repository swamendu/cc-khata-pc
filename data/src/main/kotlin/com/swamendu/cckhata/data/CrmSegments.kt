package com.swamendu.cckhata.data

import java.util.Calendar

/** The Indian financial year starts on 1 April. */
fun fyStartMs(now: Long = System.currentTimeMillis()): Long {
    val c = Calendar.getInstance()
    c.timeInMillis = now
    val year = c.get(Calendar.YEAR)
    val month = c.get(Calendar.MONTH) + 1   // 1..12
    c.clear()
    c.set(if (month >= 4) year else year - 1, Calendar.APRIL, 1, 0, 0, 0)
    return c.timeInMillis
}

data class Segment(val key: String, val label: String, val count: Int, val note: String)

data class CellPerson(val name: String, val phone: String, val bills: Int, val spendPaise: Long)

/**
 * The customer segments and the matrix, ported from `CrmScreen` in the Android app.
 *
 * The matrix measures **spend this financial year**, not spend ever: a customer who bought a
 * phone three years ago belongs in the bottom row, and a shop chasing business wants to know who
 * is buying now.
 */
object CrmSegments {

    /** spend this financial year, and days since the last bill, for every customer. */
    private fun rows(db: Db, now: Long): List<Array<Any>> {
        val fy = fyStartMs(now)
        return db.query(
            """SELECT c.phone AS phone, IFNULL(c.name,'') AS name, COUNT(b.ms) AS nb,
                      IFNULL(SUM(CASE WHEN b.ms >= ? THEN b.total ELSE 0 END), 0) AS sf,
                      (? - IFNULL(MAX(b.ms), c.lastMs)) / 86400000.0 AS d
               FROM customers c
               LEFT JOIN bills b ON b.bphone = c.phone AND IFNULL(b.cancelled,0) = 0 AND IFNULL(b.quote,0) = 0
               GROUP BY c.phone""", fy, now
        ).map { r ->
            arrayOf(
                r["phone"] as? String ?: "",
                r["name"] as? String ?: "",
                ((r["nb"] as? Number)?.toInt() ?: 0),
                ((r["sf"] as? Number)?.toLong() ?: 0L),
                ((r["d"] as? Number)?.toDouble() ?: 0.0)
            )
        }
    }

    /** 5 spend rows x 5 recency columns, counting people. */
    fun matrix(db: Db, now: Long = System.currentTimeMillis()): List<Int> {
        val cells = IntArray(25)
        for (r in rows(db, now)) {
            val spendRupees = (r[3] as Long) / 100.0
            val days = r[4] as Double
            val b = com.swamendu.cckhata.domain.spendBand(spendRupees)
            val c = com.swamendu.cckhata.domain.recencyBand(days.toInt())
            cells[b * 5 + c]++
        }
        return cells.toList()
    }

    /** The same grid, holding the money spent instead of the people. */
    fun matrixMoney(db: Db, now: Long = System.currentTimeMillis()): List<Long> {
        val cells = LongArray(25)
        for (r in rows(db, now)) {
            val spend = r[3] as Long
            val days = (r[4] as Double).toInt()
            val b = com.swamendu.cckhata.domain.spendBand(spend / 100.0)
            val c = com.swamendu.cckhata.domain.recencyBand(days)
            cells[b * 5 + c] += spend
        }
        return cells.toList()
    }

    /** Everyone in one cell - asked for only when a cell is tapped. */
    fun inCell(db: Db, band: Int, rec: Int, now: Long = System.currentTimeMillis()): List<CellPerson> =
        rows(db, now).filter {
            com.swamendu.cckhata.domain.spendBand((it[3] as Long) / 100.0) == band &&
                com.swamendu.cckhata.domain.recencyBand((it[4] as Double).toInt()) == rec
        }.sortedByDescending { it[3] as Long }
            .map { CellPerson(it[1] as String, it[0] as String, it[2] as Int, it[3] as Long) }

    /** The nine segments, with the count beside each - the same words the Android screen uses. */
    fun segments(db: Db, now: Long = System.currentTimeMillis()): List<Segment> {
        val all = rows(db, now)
        val monthStart = run {
            val c = Calendar.getInstance(); c.timeInMillis = now
            c.set(Calendar.DAY_OF_MONTH, 1); c.set(Calendar.HOUR_OF_DAY, 0)
            c.set(Calendar.MINUTE, 0); c.set(Calendar.SECOND, 0); c.set(Calendar.MILLISECOND, 0)
            c.timeInMillis
        }
        val due = db.query(
            "SELECT COUNT(DISTINCT bphone) AS n FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0 AND IFNULL(balance,0) > 0"
        ).firstOrNull()?.get("n") as? Number
        val financeCount = db.query(
            "SELECT COUNT(DISTINCT buyer) AS n FROM finance WHERE status <> 'SETTLED'"
        ).firstOrNull()?.get("n") as? Number
        val gstCount = db.query(
            "SELECT COUNT(*) AS n FROM customers WHERE IFNULL(gst,'') <> ''"
        ).firstOrNull()?.get("n") as? Number
        val firstMs = db.query(
            "SELECT bphone AS p, MIN(ms) AS m FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0 GROUP BY bphone"
        ).associate { (it["p"] as? String ?: "") to ((it["m"] as? Number)?.toLong() ?: 0L) }

        val repeatCount = all.count { (it[2] as Int) > 1 }
        val newCount = firstMs.values.count { it >= monthStart }
        val dormant = all.count { (it[4] as Double) > 90 }
        val lost = all.count { (it[4] as Double) > 365 }

        return listOf(
            Segment("due", "Due", (due?.toInt() ?: 0), "money still owed"),
            Segment("top", "Top", all.count { (it[3] as Long) > 0 }, "spend this financial year"),
            Segment("repeat", "Repeat", repeatCount, "more than one bill"),
            Segment("new", "New", newCount, "first purchase this month"),
            Segment("dormant", "Dormant", dormant, "nothing in 90 days"),
            Segment("lost", "Lost", lost, "nothing in a year"),
            Segment("finance", "Finance", (financeCount?.toInt() ?: 0), "bought on EMI"),
            Segment("gst", "GSTIN", (gstCount?.toInt() ?: 0), "the B2B list for returns"),
            Segment("all", "All", all.size, "everyone")
        )
    }

    /**
     * The phone numbers in one segment, so tapping a chip can actually filter the list.
     *
     * A chip that highlights without changing what is below it is a lie on screen, so the count and
     * the list come from the same rule.
     */
    fun phonesIn(db: Db, key: String, now: Long = System.currentTimeMillis()): Set<String> {
        val all = rows(db, now)
        val monthStart = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.DAY_OF_MONTH, 1); set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val firstMs = db.query(
            "SELECT bphone AS p, MIN(ms) AS m FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0 GROUP BY bphone"
        ).associate { (it["p"] as? String ?: "") to ((it["m"] as? Number)?.toLong() ?: 0L) }
        val due = db.query(
            "SELECT DISTINCT bphone AS p FROM bills WHERE IFNULL(cancelled,0)=0 AND IFNULL(quote,0)=0 AND IFNULL(balance,0) > 0"
        ).map { it["p"] as? String ?: "" }.toSet()
        val finance = db.query("SELECT DISTINCT buyer AS p FROM finance WHERE status <> 'SETTLED'")
            .map { it["p"] as? String ?: "" }.toSet()
        val gst = db.query("SELECT phone AS p FROM customers WHERE IFNULL(gst,'') <> ''")
            .map { it["p"] as? String ?: "" }.toSet()

        return when (key) {
            "all" -> all.map { it[0] as String }.toSet()
            "due" -> due
            "finance" -> finance
            "gst" -> gst
            "top" -> all.filter { (it[3] as Long) > 0 }.map { it[0] as String }.toSet()
            "repeat" -> all.filter { (it[2] as Int) > 1 }.map { it[0] as String }.toSet()
            "new" -> firstMs.filterValues { it >= monthStart }.keys
            "dormant" -> all.filter { (it[4] as Double) > 90 }.map { it[0] as String }.toSet()
            "lost" -> all.filter { (it[4] as Double) > 365 }.map { it[0] as String }.toSet()
            else -> emptySet()
        }
    }
}