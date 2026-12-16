package com.smarttvsafety.app

import android.content.Context
import org.json.JSONObject

/** The three sections a release is grouped into. The words are the screen's own headings. */
enum class ChangelogKind(val title: String) {
    ADDED("اللي اتضاف"),
    CHANGED("اللي اتغير"),
    FIXED("اللي اتصلح"),
}

/** One section with its entries. A section with no entries is never shown. */
data class ChangelogGroup(val kind: ChangelogKind, val entries: List<String>) {
    val title get() = kind.title
}

/** One shipped release, keyed by versionCode in assets/changelog.json. */
data class ChangelogRelease(
    val versionCode: Int,
    val versionName: String,
    val date: String,
    val added: List<String> = emptyList(),
    val changed: List<String> = emptyList(),
    val fixed: List<String> = emptyList(),
) {
    /** Only the sections that have entries, in the order the screen shows them. */
    val groups: List<ChangelogGroup>
        get() = listOf(
            ChangelogGroup(ChangelogKind.ADDED, added),
            ChangelogGroup(ChangelogKind.CHANGED, changed),
            ChangelogGroup(ChangelogKind.FIXED, fixed),
        ).filter { it.entries.isNotEmpty() }

    val isEmpty get() = groups.isEmpty()

    /** "النسخة 0.4.17 · 16 ديسمبر 2026" */
    val subtitle get() = "النسخة $versionName · ${Changelog.formatDate(date)}"
}

/**
 * The changelog that ships inside the app. It is read from the APK's own assets, so the screen
 * works offline and never waits on a rate-limited API. Pure parsing, so it is unit tested.
 */
object Changelog {
    const val ASSET = "changelog.json"

    private val MONTHS = listOf(
        "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
        "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر",
    )
    private val DATE = Regex("""(\d{4})-(\d{2})-(\d{2})""")

    @Volatile private var cached: Map<Int, ChangelogRelease>? = null

    /**
     * The releases in the shipped JSON, keyed by versionCode. Anything malformed is skipped
     * rather than crashing the launch path: a broken entry can only hide a screen, never break the app.
     */
    fun parse(json: String): Map<Int, ChangelogRelease> {
        val out = LinkedHashMap<Int, ChangelogRelease>()
        try {
            val releases = JSONObject(json).optJSONArray("releases") ?: return emptyMap()
            for (i in 0 until releases.length()) {
                val o = releases.optJSONObject(i) ?: continue
                val code = o.optInt("versionCode", -1)
                val name = o.optString("versionName").trim()
                val date = o.optString("date").trim()
                if (code <= 0 || name.isEmpty() || !DATE.matches(date)) continue
                val release = ChangelogRelease(
                    versionCode = code,
                    versionName = name,
                    date = date,
                    added = strings(o, "added"),
                    changed = strings(o, "changed"),
                    fixed = strings(o, "fixed"),
                )
                out[code] = release
            }
        } catch (_: Exception) {
            return emptyMap()
        }
        return out
    }

    private fun strings(o: JSONObject, key: String): List<String> {
        val a = o.optJSONArray(key) ?: return emptyList()
        val out = ArrayList<String>(a.length())
        for (i in 0 until a.length()) {
            val s = a.optString(i).trim()
            if (s.isNotEmpty()) out.add(s)
        }
        return out
    }

    /** "2026-12-16" -> "16 ديسمبر 2026". Anything else is shown unchanged. */
    fun formatDate(iso: String): String {
        val m = DATE.matchEntire(iso.trim()) ?: return iso
        val (y, mo, d) = m.destructured
        val month = mo.toIntOrNull()?.takeIf { it in 1..12 } ?: return iso
        val day = d.toIntOrNull() ?: return iso
        return "$day ${MONTHS[month - 1]} $y"
    }

    /**
     * Shown once per versionCode, on the first launch after the app updates.
     * No stored code means the app was installed before this screen existed, which is an update too.
     */
    fun shouldShowOnLaunch(seenVersionCode: Int?, installedVersionCode: Int, hasEntry: Boolean): Boolean {
        if (!hasEntry) return false
        return seenVersionCode != installedVersionCode
    }

    /** The shipped entries, read once from the APK's assets. */
    fun load(ctx: Context): Map<Int, ChangelogRelease> {
        cached?.let { return it }
        val read = try {
            ctx.assets.open(ASSET).bufferedReader().use { parse(it.readText()) }
        } catch (_: Exception) {
            emptyMap()
        }
        cached = read
        return read
    }
}
