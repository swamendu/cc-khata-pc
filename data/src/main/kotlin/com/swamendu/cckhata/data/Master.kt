package com.swamendu.cckhata.data

data class ModelRow(
    val id: Long,
    val brand: String,
    val category: String,
    val name: String,
    val hsn: String,
    val gstRate: Double,
    val warrantyMonths: Int,
    val serialised: Boolean
) {
    val label: String get() = (brand + " " + name).trim()
}

/**
 * The catalogue: brands, categories, and the models underneath them with their HSN, tax rate and
 * warranty.
 *
 * The Android app also keeps a separate `products` table; here the HSN and the tax rate live on
 * the model itself, so there is one answer to "what tax does this phone carry" rather than two
 * that can disagree.
 */
object Master {

    fun addBrand(db: Db, name: String): Long {
        require(name.isNotBlank()) { "a brand needs a name" }
        db.update("INSERT OR IGNORE INTO brands(name) VALUES(?)", name.trim().uppercase())
        return (db.query("SELECT id FROM brands WHERE name = ?", name.trim().uppercase())
            .firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun brands(db: Db): List<String> =
        db.query("SELECT name FROM brands ORDER BY name").map { it["name"] as? String ?: "" }

    fun addCategory(db: Db, name: String): Long {
        require(name.isNotBlank()) { "a category needs a name" }
        db.update("INSERT OR IGNORE INTO categories(name) VALUES(?)", name.trim().lowercase())
        return (db.query("SELECT id FROM categories WHERE name = ?", name.trim().lowercase())
            .firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun categories(db: Db): List<String> =
        db.query("SELECT name FROM categories ORDER BY name").map { it["name"] as? String ?: "" }

    fun addModel(
        db: Db,
        brand: String,
        category: String,
        name: String,
        hsn: String = "",
        gstRate: Double = 18.0,
        warrantyMonths: Int = 12,
        serialised: Boolean = true
    ): Long {
        require(brand.isNotBlank()) { "a model belongs to a brand" }
        require(name.isNotBlank()) { "a model needs a name" }
        val b = brand.trim().uppercase()
        val n = name.trim().uppercase()
        addBrand(db, b)
        db.update(
            """INSERT OR REPLACE INTO models(brand, category, name, hsn, gstRate, warrantyMonths, serialised)
               VALUES(?,?,?,?,?,?,?)""",
            b, category.trim().lowercase(), n, hsn.trim(),
            gstRate.coerceIn(0.0, 100.0), warrantyMonths, if (serialised) 1 else 0
        )
        return (db.query("SELECT id FROM models WHERE brand = ? AND name = ?", b, n)
            .firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun models(db: Db): List<ModelRow> =
        db.query("SELECT id, brand, category, name, hsn, gstRate, warrantyMonths, serialised FROM models ORDER BY brand, name")
            .map {
                ModelRow(
                    id = (it["id"] as? Number)?.toLong() ?: 0L,
                    brand = it["brand"] as? String ?: "",
                    category = it["category"] as? String ?: "",
                    name = it["name"] as? String ?: "",
                    hsn = it["hsn"] as? String ?: "",
                    gstRate = (it["gstRate"] as? Number)?.toDouble() ?: 18.0,
                    warrantyMonths = (it["warrantyMonths"] as? Number)?.toInt() ?: 12,
                    serialised = ((it["serialised"] as? Number)?.toInt() ?: 1) != 0
                )
            }

    fun model(db: Db, brand: String, name: String): ModelRow? =
        models(db).firstOrNull {
            it.brand.equals(brand.trim(), true) && it.name.equals(name.trim(), true)
        }

    /** The tax rate the catalogue says this model carries, or 18% when the catalogue is silent. */
    fun gstFor(db: Db, brand: String, name: String): Double = model(db, brand, name)?.gstRate ?: 18.0
}

data class Distributor(
    val id: Long,
    val name: String,
    val gstin: String,
    val phone: String,
    val address: String,
    val creditLimitPaise: Long,
    val creditDays: Int,
    val brands: String,
    val active: Boolean
)

data class Vendor(val id: Long, val name: String, val phone: String, val note: String, val active: Boolean)

/**
 * Who supplies new stock, and who takes the phones you trade in.
 *
 * They are different people doing different jobs, which is why the Android app keeps them in two
 * tables: a distributor sells you stock and extends credit, a vendor buys your trade-ins and owes
 * you money.
 */
object Parties {

    fun addDistributor(
        db: Db,
        name: String,
        gstin: String = "",
        phone: String = "",
        address: String = "",
        creditLimitRupees: Double = 0.0,
        creditDays: Int = 0,
        brands: String = ""
    ): Long {
        require(name.isNotBlank()) { "a distributor needs a name" }
        val existing = db.query("SELECT id FROM distributors WHERE name = ?", name.trim())
            .firstOrNull()?.get("id") as? Number
        if (existing != null) {
            db.update(
                """UPDATE distributors SET gstin=?, phone=?, address=?, creditLimit=?, creditDays=?, brands=?
                   WHERE id=?""",
                gstin.trim().uppercase(), phone.trim(), address.trim(),
                Math.round(creditLimitRupees * 100), creditDays, brands.trim(), existing.toLong()
            )
            return existing.toLong()
        }
        db.update(
            """INSERT INTO distributors(name, gstin, phone, address, creditLimit, creditDays, brands, active)
               VALUES(?,?,?,?,?,?,?,1)""",
            name.trim(), gstin.trim().uppercase(), phone.trim(), address.trim(),
            Math.round(creditLimitRupees * 100), creditDays, brands.trim()
        )
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun distributors(db: Db): List<Distributor> =
        db.query("""SELECT id, name, gstin, phone, address, creditLimit, creditDays, brands, active
                    FROM distributors ORDER BY name""").map {
            Distributor(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                name = it["name"] as? String ?: "",
                gstin = it["gstin"] as? String ?: "",
                phone = it["phone"] as? String ?: "",
                address = it["address"] as? String ?: "",
                creditLimitPaise = (it["creditLimit"] as? Number)?.toLong() ?: 0L,
                creditDays = (it["creditDays"] as? Number)?.toInt() ?: 0,
                brands = it["brands"] as? String ?: "",
                active = ((it["active"] as? Number)?.toInt() ?: 1) != 0
            )
        }

    /**
     * A new distributor inherits the credit days you already work on rather than a silent 30,
     * because the shop's terms are the shop's terms, not a default.
     */
    fun usualCreditDays(db: Db): Int {
        val rows = db.query("SELECT creditDays, COUNT(*) AS n FROM distributors WHERE creditDays > 0 GROUP BY creditDays ORDER BY n DESC")
        return (rows.firstOrNull()?.get("creditDays") as? Number)?.toInt() ?: 0
    }

    fun addVendor(db: Db, name: String, phone: String = "", note: String = ""): Long {
        require(name.isNotBlank()) { "a vendor needs a name" }
        val existing = db.query("SELECT id FROM vendors WHERE name = ?", name.trim())
            .firstOrNull()?.get("id") as? Number
        if (existing != null) {
            db.update("UPDATE vendors SET phone=?, note=? WHERE id=?", phone.trim(), note.trim(), existing.toLong())
            return existing.toLong()
        }
        db.update("INSERT INTO vendors(name, phone, note, active) VALUES(?,?,?,1)", name.trim(), phone.trim(), note.trim())
        return (db.query("SELECT last_insert_rowid() AS id").firstOrNull()?.get("id") as? Number)?.toLong() ?: 0L
    }

    fun vendors(db: Db): List<Vendor> =
        db.query("SELECT id, name, phone, note, active FROM vendors ORDER BY name").map {
            Vendor(
                id = (it["id"] as? Number)?.toLong() ?: 0L,
                name = it["name"] as? String ?: "",
                phone = it["phone"] as? String ?: "",
                note = it["note"] as? String ?: "",
                active = ((it["active"] as? Number)?.toInt() ?: 1) != 0
            )
        }

    /** Brands × categories: the shape of the catalogue on one grid. */
    fun matrix(db: Db): List<Pair<String, Map<String, Int>>> {
        val rows = Master.models(db)
        val byBrand = LinkedHashMap<String, MutableMap<String, Int>>()
        rows.forEach { m ->
            val b = m.brand.ifBlank { "UNBRANDED" }
            val c = m.category.ifBlank { "other" }
            byBrand.getOrPut(b) { mutableMapOf() }.merge(c, 1, Int::plus)
        }
        return byBrand.map { (b, cats) -> b to cats.toMap() }
    }
}
