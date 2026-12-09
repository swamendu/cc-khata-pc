package com.swamendu.cckhata.data

/** Which distributor supplies which brand, ported from the `dist_brands` table. */
object DistBrands {

    fun set(db: Db, distributor: String, brand: String, categories: String = "") {
        require(distributor.isNotBlank()) { "say which distributor" }
        require(brand.isNotBlank()) { "say which brand they supply" }
        db.update(
            "INSERT OR REPLACE INTO dist_brands(distributor, brand, categories) VALUES(?,?,?)",
            distributor.trim(), brand.trim().uppercase(), categories.trim()
        )
    }

    fun remove(db: Db, distributor: String, brand: String) {
        db.update("DELETE FROM dist_brands WHERE distributor = ? AND brand = ?",
            distributor.trim(), brand.trim().uppercase())
    }

    fun brandsOf(db: Db, distributor: String): List<Pair<String, String>> =
        db.query("SELECT brand, IFNULL(categories,'') AS c FROM dist_brands WHERE distributor = ? ORDER BY brand",
            distributor.trim())
            .map { (it["brand"] as? String ?: "") to (it["c"] as? String ?: "") }

    fun distributorsFor(db: Db, brand: String): List<String> =
        db.query("SELECT distributor FROM dist_brands WHERE brand = ? ORDER BY distributor", brand.trim().uppercase())
            .map { it["distributor"] as? String ?: "" }

    fun all(db: Db): List<Triple<String, String, String>> =
        db.query("SELECT distributor, brand, IFNULL(categories,'') AS c FROM dist_brands ORDER BY distributor, brand")
            .map {
                Triple(it["distributor"] as? String ?: "", it["brand"] as? String ?: "", it["c"] as? String ?: "")
            }
}
