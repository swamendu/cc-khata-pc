package com.swamendu.cckhata.domain

data class AgeBucket(val label: String, val lo: Int, val hi: Int)

val AGE_BUCKETS = listOf(
    AgeBucket("0-30", 0, 30),
    AgeBucket("31-60", 31, 60),
    AgeBucket("61-90", 61, 90),
    AgeBucket("over 90", 91, Int.MAX_VALUE)
)

/** The bucket a due of [days] falls in. The boundaries belong to the lower bucket. */
fun ageBucket(days: Int): String =
    AGE_BUCKETS.firstOrNull { days in it.lo..it.hi }?.label ?: "?"
