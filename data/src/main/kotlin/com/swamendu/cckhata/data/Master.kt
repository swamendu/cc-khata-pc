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
