package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.security.MessageDigest

/**
 * Two renders that claim different screens must not be the same picture. settingsCameraAndVideo and
 * settingsSoundsAndWarningLine were once byte-identical, which meant one of them was not showing the
 * section its own name promised. This fails if that ever happens again.
 */
class SnapshotUniquenessTest {
    private val sections = listOf(
        "settingsTop",
        "settingsProximityAndDistance",
        "settingsScreenAndPicture",
        "settingsSpokenLineAndVoices",
        "settingsSoundsAndWarningLine",
        "settingsCameraAndVideo",
    )

    private fun imagesDir(): File =
        listOf(File("src/test/snapshots/images"), File("app/src/test/snapshots/images"))
            .first { it.isDirectory }

    private fun digest(name: String): String {
        val file = File(imagesDir(), "com.smarttvsafety.app_DangerEscapeScreenshotTest_$name.png")
        assertTrue("missing snapshot ${file.name}", file.isFile)
        return MessageDigest.getInstance("SHA-256").digest(file.readBytes())
            .joinToString("") { "%02x".format(it) }
    }

    @Test fun everySettingsSectionRenderShowsItsOwnSection() {
        val seen = HashMap<String, String>()
        for (name in sections) {
            val other = seen.put(digest(name), name)
            assertEquals("$name renders exactly the same picture as $other", null, other)
        }
    }
}
