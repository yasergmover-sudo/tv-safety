package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The sentence he types: one clean line, never empty, so the warning can never go silent. */
class WarningTextTest {

    @Test fun theDefaultLineIsTheOneHeAskedFor() {
        assertEquals("من فضلك ابتعد عن الشاشة", WarningText.DEFAULT)
        assertEquals(WarningText.DEFAULT, WarningText.sanitize(null))
        assertEquals(WarningText.DEFAULT, WarningText.sanitize(""))
        assertEquals(WarningText.DEFAULT, WarningText.sanitize("   \n\t "))
    }

    @Test fun hisOwnSentenceIsKeptAsHeWroteIt() {
        assertEquals("ابعد يا بطل", WarningText.sanitize("  ابعد يا بطل  "))
        // Newlines and double spaces become one space: the voice reads them as odd pauses.
        assertEquals("ابعد عن الشاشة حالا", WarningText.sanitize("ابعد عن الشاشة\n\nحالا"))
        assertEquals("ابعد عن", WarningText.sanitize("ابعد \t عن"))
    }

    @Test fun aVeryLongLineIsCutSoItIsHeardBeforeTheChildReachesTheScreen() {
        val long = "ا".repeat(WarningText.MAX_LENGTH + 40)
        val cleaned = WarningText.sanitize(long)
        assertEquals(WarningText.MAX_LENGTH, cleaned.length)
        // Cut on a space when there is one, never leaving a trailing space behind.
        val words = "ابعد عن الشاشة ".repeat(20)
        val cut = WarningText.sanitize(words)
        assertTrue(cut.length <= WarningText.MAX_LENGTH)
        assertFalse(cut.endsWith(" "))
    }

    @Test fun theDefaultIsRecognisedEvenAfterCleaning() {
        assertTrue(WarningText.isDefault("  ${WarningText.DEFAULT}  "))
        assertFalse(WarningText.isDefault("ابعد يا بطل"))
    }

    @Test fun theMissingArabicVoiceIsSaidInArabic() {
        assertTrue(SpeechVoice.NO_ARABIC.label.contains("مفيش صوت عربي"))
        // And it names the fallback, so nobody thinks the protection stopped.
        assertTrue(SpeechVoice.NO_ARABIC.label.contains("المسجّل"))
        // Nothing is claimed while the engine is still starting, or when it works.
        assertEquals("", SpeechVoice.CHECKING.label)
        assertEquals("", SpeechVoice.ARABIC.label)
    }
}
