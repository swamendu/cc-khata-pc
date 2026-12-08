package com.swamendu.cckhata.domain

data class SchemeSlab(val from: Double, val to: Double, val perUnit: Double)

/**
 * The SLAB branch: the achieved slab's rate applies to EVERY unit, not just the units above
 * the threshold. Four units at the 4-unit slab pays 400 each, so 1,600 - not 300 + 400.
 */
fun slabProgress(units: Double, slabs: List<SchemeSlab>): Double {
    var hit: SchemeSlab? = null
    for (s in slabs) {
        if (units >= s.from && (hit == null || s.from > hit.from)) hit = s
    }
    return if (hit == null) 0.0 else units * hit.perUnit
}
