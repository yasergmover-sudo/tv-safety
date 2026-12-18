package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Two renders that claim different screens must not be the same picture. settingsCameraAndVideo and
 * settingsSoundsAndWarningLine were once byte-identical, which meant one of them was not showing the
 * section its own name promised. Later the seven screens named in the design review (the TV and
 * phone settings columns and the warning text page) were all identical because every test opened the
 * panel without turning to its page or scrolling. This fails if either happens again.
 */
class SnapshotUniquenessTest {
    private val dangerEscapeSections = listOf(
        "DangerEscapeScreenshotTest_settingsTop",
        "DangerEscapeScreenshotTest_settingsProximityAndDistance",
        "DangerEscapeScreenshotTest_settingsScreenAndPicture",
        "DangerEscapeScreenshotTest_settingsSpokenLineAndVoices",
        "DangerEscapeScreenshotTest_settingsSoundsAndWarningLine",
        "DangerEscapeScreenshotTest_settingsCameraAndVideo",
    )

    /** The snapshots the review found repeated, each now showing its own page or scroll position. */
    private val reviewedScreens = listOf(
        "DangerEscapeScreenshotTest_settingsTop",
        "ScreenshotTest_settings",
        "ScreenshotTest_proximityAlertSettings",
        "WarningSettingsTest_warningTextSettings",
        "WarningSettingsTest_warningTextSettingsWithoutAnArabicVoice",
        "PhoneScreenshotTest_settings",
        "PhoneScreenshotTest_proximityAlertSettings",
    )

    private fun imagesDir(): File =
        listOf(File("src/test/snapshots/images"), File("app/src/test/snapshots/images"))
            .first { it.isDirectory }

    private fun digest(name: String): String {
        val file = File(imagesDir(), "com.smarttvsafety.app_$name.png")
        assertTrue("missing snapshot ${file.name}", file.isFile)
        return MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
    }

    private fun assertAllDifferent(names: List<String>) {
        val seen = HashMap<String, String>()
        for (name in names) {
            val other = seen.put(digest(name), name)
            assertEquals("$name renders exactly the same picture as $other", null, other)
        }
    }

    @Test fun everySettingsSectionRenderShowsItsOwnSection() {
        assertAllDifferent(dangerEscapeSections)
    }

    @Test fun reviewedSettingsScreensAreNotCopiesOfEachOther() {
        assertAllDifferent(reviewedScreens)
    }
}
