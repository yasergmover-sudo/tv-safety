package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The sentence is saved on every way out of the field: leaving the app (onPause / onStop), closing
 * the settings sheet, hiding the controls or tapping the background. The JVM unit tests have no
 * Android Activity runtime, so the lifecycle wiring is checked against the real source next to the
 * pure sanitising rules it calls; the sheet, controls and background paths are driven through ScreenUi
 * in [WarningSettingsTest]. The fallback recording is inspected byte for byte.
 */
class WarningPersistenceTest {

    private fun mainActivity(): File =
        listOf(
            File("src/main/java/com/smarttvsafety/app/MainActivity.kt"),
            File("app/src/main/java/com/smarttvsafety/app/MainActivity.kt"),
        ).first { it.isFile }

    private fun fallbackClip(): File =
        listOf(
            File("src/main/res/raw/w_proximity.ogg"),
            File("app/src/main/res/raw/w_proximity.ogg"),
        ).first { it.isFile }

    private fun block(source: String, signature: String): String {
        val start = source.indexOf(signature)
        assertTrue("missing $signature", start >= 0)
        val open = source.indexOf('{', start)
        var depth = 0
        for (i in open until source.length) {
            when (source[i]) {
                '{' -> depth++
                '}' -> { depth--; if (depth == 0) return source.substring(open, i + 1) }
            }
        }
        error("unterminated $signature")
    }

    @Test fun pauseAndStopBothSaveWhatIsInTheFieldWithoutRewritingIt() {
        val source = mainActivity().readText()
        for (signature in listOf("override fun onPause()", "override fun onStop()")) {
            val body = block(source, signature)
            assertTrue("$signature must save the pending warning sentence",
                body.contains("saveWarningText(ui.warningText(), syncField = false)"))
        }
        val save = block(source, "private fun saveWarningText(")
        assertTrue("saved text is always cleaned first", save.contains("WarningText.sanitize(raw)"))
        assertTrue("the cleaned line is written to the app preferences", save.contains(".putString(WARNING_TEXT_KEY, warningText)"))
        // On lifecycle pauses the field is left alone so an unfinished edit is not rewritten under his cursor.
        assertTrue("only a finished edit rewrites the field", save.contains("if (syncField) ui.setWarningText(warningText, force = true)"))
    }

    @Test fun theTryButtonSanitisesTheTypedLineAndFallsBackToTheRecording() {
        val source = mainActivity().readText()
        val tryBlock = block(source, "ui.onWarningTextTry {")
        assertTrue("the sentence he typed is the one spoken", tryBlock.contains("WarningText.sanitize(text)"))
        assertTrue("it goes through the same player as the real alert", tryBlock.contains("warningPlayer.playProximityAlert(preview = true)"))
        val say = block(source, "private fun say(")
        assertTrue("a device without an Arabic voice uses the bundled recording",
            say.contains("if (recorded != null && recorded())"))
        val proximity = block(source, "val line = proximityVoice.lineFor(")
        assertTrue("the live proximity path also falls back to the recording",
            proximity.contains("player?.playProximityAlert()"))
    }

    @Test fun theFallbackClipIsTheRecordedProximityLine() {
        val bytes = fallbackClip().readBytes()
        assertTrue("w_proximity.ogg must be a real Ogg file", bytes.size > 10_000)
        assertEquals("OggS", String(bytes, 0, 4, Charsets.US_ASCII))

        // Ogg identification header -> Vorbis sample rate (little-endian at packet offset 12).
        val segCount = bytes[26].toInt() and 0xFF
        val packet = 27 + segCount
        assertEquals(0x01, bytes[packet].toInt() and 0xFF)
        assertEquals("vorbis", String(bytes, packet + 1, 6, Charsets.US_ASCII))
        val rate = leInt(bytes, packet + 12)
        assertTrue("unexpected sample rate $rate", rate in 8_000..96_000)

        // The last Ogg page carries the granule position = total samples in the stream.
        var lastPage = -1
        for (i in bytes.size - 4 downTo 0) {
            if (bytes[i] == 'O'.code.toByte() && bytes[i + 1] == 'g'.code.toByte() &&
                bytes[i + 2] == 'g'.code.toByte() && bytes[i + 3] == 'S'.code.toByte()
            ) {
                lastPage = i; break
            }
        }
        assertTrue("no Ogg page found", lastPage >= 0)
        var granule = 0L
        for (i in 0 until 8) granule = granule or ((bytes[lastPage + 6 + i].toLong() and 0xFF) shl (8 * i))
        val durationMs = granule * 1000L / rate
        // The player waits FALLBACK_LEN_MS (+300 ms) before restoring focus, so it must match the audio.
        assertEquals(ProximityWarning.FALLBACK_LEN_MS.toDouble(), durationMs.toDouble(), 60.0)
        assertTrue("the recording must be the single fallback clip", ProximityWarning.FALLBACK_CLIPS == listOf("w_proximity"))
    }

    private fun leInt(b: ByteArray, at: Int): Int {
        var v = 0
        for (i in 0 until 4) v = v or ((b[at + i].toInt() and 0xFF) shl (8 * i))
        return v
    }
}
