package com.swamendu.cckhata.domain

/** The register gives a line total; the app needs a rate. */
fun rateFromLine(lineTotal: Double, qty: Double): Double =
    if (qty == 0.0) 0.0 else lineTotal / qty
