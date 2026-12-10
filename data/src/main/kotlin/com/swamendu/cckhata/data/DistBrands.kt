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

    /** The categories a distributor may supply for one brand. */
    fun categoriesOf(db: Db, distributor: String, brand: String): List<String> =
        brandsOf(db, distributor).firstOrNull { it.first.equals(brand, true) }?.second
            ?.split(",")?.map { it.trim() }?.filter { it.isNotBlank() } ?: emptyList()

    fun setCategories(db: Db, distributor: String, brand: String, categories: List<String>) =
        set(db, distributor, brand, categories.joinToString(","))

    /** Every distributor in the books, with or without a brand. */
    fun distributors(db: Db): List<String> =
        db.query("SELECT distributor FROM dist_brands GROUP BY distributor ORDER BY distributor")
            .map { it["distributor"] as? String ?: "" }
            .filter { it.isNotBlank() }

    /**
     * Brands in the catalogue that no distributor has been recorded for.
     *
     * This is the number the coverage screen exists for: a brand with nobody supplying it is a
     * brand the shop cannot receive stock for, and nothing else in the app would say so.
     */
    fun uncovered(db: Db): List<String> {
        val covered = db.query("SELECT DISTINCT brand FROM dist_brands")
            .map { (it["brand"] as? String ?: "").uppercase() }.toSet()
        return db.query("SELECT name FROM brands ORDER BY name")
            .map { it["name"] as? String ?: "" }
            .filter { it.isNotBlank() && it.uppercase() !in covered }
    }

    fun all(db: Db): List<Triple<String, String, String>> =
        db.query("SELECT distributor, brand, IFNULL(categories,'') AS c FROM dist_brands ORDER BY distributor, brand")
            .map {
                Triple(it["distributor"] as? String ?: "", it["brand"] as? String ?: "", it["c"] as? String ?: "")
            }
}
