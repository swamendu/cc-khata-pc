package com.swamendu.cckhata.domain

enum class MergeDecision { ADD, SKIP }

/** A natural key decides, and a blank key is never merged. A merge only ever adds. */
fun mergeDecision(keyPresent: Boolean, keyBlank: Boolean): MergeDecision =
    if (keyBlank || keyPresent) MergeDecision.SKIP else MergeDecision.ADD
