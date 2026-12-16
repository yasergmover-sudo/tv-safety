package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The changelog that ships inside the app: its shape, its dates, and when it opens by itself. */
class ChangelogTest {

    private fun asset(): File =
        listOf(File("src/main/assets/changelog.json"), File("app/src/main/assets/changelog.json")).first { it.isFile }

    private fun gradle(): File =
        listOf(File("build.gradle"), File("app/build.gradle")).first { it.isFile }

    @Test fun theShippedChangelogCoversTheVersionBeingBuilt() {
        val releases = Changelog.parse(asset().readText())
        val code = Regex("""versionCode\s+(\d+)""").find(gradle().readText())!!.groupValues[1].toInt()
        val name = Regex("""versionName\s+'([^']+)'""").find(gradle().readText())!!.groupValues[1]
        val release = releases[code]
        assertTrue("no changelog entry for versionCode $code", release != null)
        assertEquals(name, release!!.versionName)
        assertFalse("the current release has nothing to show", release.isEmpty)
    }

    @Test fun everyShippedReleaseHasAVersionADateAndAtLeastOneEntry() {
        val releases = Changelog.parse(asset().readText())
        assertTrue(releases.size >= 3)
        for ((code, release) in releases) {
            assertEquals(code, release.versionCode)
            assertTrue(release.versionName.isNotBlank())
            assertTrue("bad date on ${release.versionName}", Regex("""\d{4}-\d{2}-\d{2}""").matches(release.date))
            assertTrue("empty release ${release.versionName}", release.groups.isNotEmpty())
            for (group in release.groups) {
                assertTrue(group.entries.none { it.isBlank() })
                assertTrue(group.title.isNotBlank())
            }
        }
    }

    @Test fun sectionsKeepTheirOrderAndAnEmptyOneIsLeftOut() {
        val release = ChangelogRelease(
            versionCode = 5, versionName = "1.2.3", date = "2026-01-02",
            added = listOf("أ"), changed = emptyList(), fixed = listOf("ب"),
        )
        assertEquals(listOf(ChangelogKind.ADDED, ChangelogKind.FIXED), release.groups.map { it.kind })
        assertEquals(listOf("أ"), release.groups[0].entries)
    }

    @Test fun releaseWithNothingInItIsEmpty() {
        assertTrue(ChangelogRelease(5, "1.2.3", "2026-01-02").isEmpty)
    }

    @Test fun dateIsWrittenInArabicForReading() {
        assertEquals("16 ديسمبر 2026", Changelog.formatDate("2026-12-16"))
        assertEquals("1 يناير 2027", Changelog.formatDate("2027-01-01"))
        assertEquals("16 ديسمبر 2026", Changelog.formatDate("2026-12-16".trim()))
        assertEquals("مش تاريخ", Changelog.formatDate("مش تاريخ"))
    }

    @Test fun subtitleCarriesTheVersionAndTheDate() {
        assertEquals(
            "النسخة 0.4.17 · 16 ديسمبر 2026",
            ChangelogRelease(23, "0.4.17", "2026-12-16", added = listOf("أ")).subtitle,
        )
    }

    @Test fun theScreenOpensOnceAfterAnUpdateAndNeverAgainForTheSameVersion() {
        // First launch after updating from a build that had no key at all.
        assertTrue(Changelog.shouldShowOnLaunch(null, 23, hasEntry = true))
        // The version before it was already shown.
        assertTrue(Changelog.shouldShowOnLaunch(22, 23, hasEntry = true))
        // Same version: never twice.
        assertFalse(Changelog.shouldShowOnLaunch(23, 23, hasEntry = true))
        // Nothing to show for this version.
        assertFalse(Changelog.shouldShowOnLaunch(22, 23, hasEntry = false))
    }

    @Test fun aBrokenFileCannotCrashTheLaunchPath() {
        assertTrue(Changelog.parse("not json").isEmpty())
        assertTrue(Changelog.parse("""{"releases":[]}""").isEmpty())
        // Entries missing their code, name or date are dropped, the good one survives.
        val mixed = """
            {"releases":[
              {"versionCode":0,"versionName":"0.0.0","date":"2026-01-01","added":["x"]},
              {"versionCode":7,"versionName":"","date":"2026-01-01","added":["x"]},
              {"versionCode":8,"versionName":"0.0.8","date":"16-01-2026","added":["x"]},
              {"versionCode":9,"versionName":"0.0.9","date":"2026-01-01","added":["  ","ok"],"fixed":["f"]}
            ]}
        """.trimIndent()
        val releases = Changelog.parse(mixed)
        assertEquals(setOf(9), releases.keys)
        assertEquals(listOf("ok"), releases.getValue(9).added)
        assertNull(releases[8])
    }
}
