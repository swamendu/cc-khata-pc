package com.swamendu.cckhata.data

import com.swamendu.cckhata.domain.UpdateDecision
import com.swamendu.cckhata.domain.updateDecision
import org.json.JSONObject

data class UpdateManifest(
    val version: String,
    val url: String,
    val notes: String,
    val mandatory: Boolean
)

data class UpdateCheck(val decision: UpdateDecision, val manifest: UpdateManifest?)

/**
 * The manifest a shop's app reads to learn whether a newer build exists.
 * It is a small JSON file on any web server or GitHub Release:
 *
 *   {"version":"1.0.1-PP5.3","url":"https://.../cc-khata-pc-v1.0.1-PP5.3-release.exe","notes":"..."}
 */
object Updates {

    fun parse(json: String): UpdateManifest? = try {
        val o = JSONObject(json)
        val version = o.optString("version", "")
        val url = o.optString("url", "")
        if (version.isBlank() || url.isBlank()) null
        else UpdateManifest(version, url, o.optString("notes", ""), o.optBoolean("mandatory", false))
    } catch (e: Exception) {
        null
    }

    fun check(current: String, json: String): UpdateCheck {
        val m = parse(json) ?: return UpdateCheck(UpdateDecision.UNREADABLE, null)
        return UpdateCheck(updateDecision(current, m.version), m)
    }

    /** Where the app looks. Empty means "not configured", and the screen says so. */
    fun url(db: Db): String =
        db.query("SELECT v FROM meta WHERE k = 'update.url'").firstOrNull()?.get("v") as? String ?: ""

    fun setUrl(db: Db, url: String) {
        db.update("INSERT OR REPLACE INTO meta(k, v) VALUES('update.url', ?)", url.trim())
    }
}
