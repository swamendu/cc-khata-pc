package com.swamendu.cckhata.domain

import kotlin.math.ceil

/**
 * Down payment = bill - disbursement, rounded UP to the rupee.
 * A short disbursement leaves the shop short, and that is a cost, not a customer debt.
 */
fun downPayment(billTotal: Double, disbursement: Double): Double =
    ceil((billTotal - disbursement) - 1e-9)
