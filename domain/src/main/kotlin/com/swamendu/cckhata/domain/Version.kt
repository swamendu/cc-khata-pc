package com.swamendu.cckhata.domain

/**
 * A version the app can compare: "1.0.0-PP5.3".
 *
 * The numbers decide; the stage label is only a tie-breaker, so 1.0.1-PP5.1 beats 1.0.0-PP5.3.
 * A build that cannot be parsed is never treated as newer, because a typo in a manifest must not
 * push an update to a thousand shops.
 */
data class Version(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val stage: String = ""
) : Comparable<Version> {

    override fun compareTo(other: Version): Int {
        if (major != other.major) return major.compareTo(other.major)
        if (minor != other.minor) return minor.compareTo(other.minor)
        if (patch != other.patch) return patch.compareTo(other.patch)
        return stage.compareTo(other.stage)
    }

    override fun toString(): String =
        "$major.$minor.$patch" + (if (stage.isBlank()) "" else "-$stage")

    companion object {
        private val PATTERN = Regex("^(\\d+)\\.(\\d+)\\.(\\d+)(?:-([A-Za-z0-9.]+))?$")

        fun parse(s: String): Version? {
            val m = PATTERN.find(s.trim()) ?: return null
            val (a, b, c, stage) = m.destructured
            return Version(a.toIntOrNull() ?: return null,
                b.toIntOrNull() ?: return null,
                c.toIntOrNull() ?: return null, stage)
        }
    }
}

enum class UpdateDecision { UP_TO_DATE, AVAILABLE, UNREADABLE }

/** Only a version that parses, and is strictly newer, is offered. */
fun updateDecision(current: String, offered: String): UpdateDecision {
    val c = Version.parse(current) ?: return UpdateDecision.UNREADABLE
    val o = Version.parse(offered) ?: return UpdateDecision.UNREADABLE
    return if (o > c) UpdateDecision.AVAILABLE else UpdateDecision.UP_TO_DATE
}
