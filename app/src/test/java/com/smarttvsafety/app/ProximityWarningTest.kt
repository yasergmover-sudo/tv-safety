package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The proximity warning says exactly one sentence - his default «من فضلك ابتعد عن شاشه» or what he
 * typed - only while the child is within the warning distance, and never the staged extra lines.
 */
class ProximityWarningTest {

    @Test fun theDefaultIsTheExactSentenceTheOwnerAskedFor() {
        assertEquals("من فضلك ابتعد عن شاشه", WarningText.DEFAULT)
        assertEquals(WarningText.DEFAULT, ProximityWarning.lineFor(WarningText.DEFAULT))
    }

    @Test fun theOldSavedDefaultMigratesAndCustomTextSurvives() {
        assertEquals(WarningText.DEFAULT, WarningText.sanitize("من فضلك ابتعد عن الشاشة"))
        assertEquals("ابعد يا بطل", WarningText.sanitize("ابعد يا بطل"))
        assertEquals("ابعد يا بطل", ProximityWarning.lineFor("ابعد يا بطل"))
    }

    @Test fun theProximityPathProducesOnlyThatOneSentence() {
        val voice = ProximityVoice()
        val said = mutableListOf<String>()
        var t = 0L
        // Close, very close with the screen off, backed off, close again, still dimmed: one sentence only.
        val frames = listOf(0.50f to false, 0.72f to false, 1.0f to true, 0.20f to false, 0.80f to false, 0.95f to true)
        for ((closeness, off) in frames) {
            val active = ProximityWarning.isActive(closeness, voiceEnabled = true)
            voice.lineFor(active, t, voiceBusy = false, warningText = WarningText.DEFAULT)?.let { said.add(it) }
            t += 6_000L
        }
        assertTrue("the warning must speak", said.isNotEmpty())
        assertTrue(said.all { it == "من فضلك ابتعد عن شاشه" })
        assertEquals(setOf("من فضلك ابتعد عن شاشه"), said.toSet())
        val extraLines = setOf(
            GentleLines.STRONG, GentleLines.STRONG_FIRM,
            GentleLines.OFF, GentleLines.OFF_FIRM,
            GentleLines.PRAISE, GentleLines.BLIND_COVERED, GentleLines.BLIND_PERMISSION,
        )
        assertTrue(said.none { it in extraLines })
    }

    @Test fun noStrongOffOrPraiseIsEverSpokenInProximity() {
        // Drive the whole range: far, just below/above threshold, very close, screen off, then far again.
        val voice = ProximityVoice()
        val said = mutableListOf<String>()
        var t = 0L
        val samples = listOf(
            0.0f, 0.30f, 0.44f, 0.46f, 0.69f, 0.70f, 0.75f, 0.90f, 1.0f, 0.50f, 0.49f, 0.30f, 0.10f, 0.85f,
        )
        for (c in samples) {
            val active = ProximityWarning.isActive(c, voiceEnabled = true)
            voice.lineFor(active, t, voiceBusy = false, warningText = WarningText.DEFAULT)?.let { said.add(it) }
            t += 8_000L
        }
        assertTrue(said.isNotEmpty())
        for (line in said) {
            assertEquals("only the single warning line may be said", "من فضلك ابتعد عن شاشه", line)
        }
    }

    @Test fun theWarningStartsAtSeventyPercentAndStopsWhenHeStepsBack() {
        assertFalse(ProximityWarning.isActive(0.69f, voiceEnabled = true))
        assertTrue(ProximityWarning.isActive(0.70f, voiceEnabled = true))
        assertFalse(ProximityWarning.isActive(0.95f, voiceEnabled = false))

        val voice = ProximityVoice()
        assertEquals(WarningText.DEFAULT, voice.lineFor(true, 0L, voiceBusy = false, warningText = WarningText.DEFAULT))
        // Too quickly: waits for the repeat interval.
        assertNull(voice.lineFor(true, 1_000L, voiceBusy = false, warningText = WarningText.DEFAULT))
        // Backed off: silent, and the episode resets.
        assertNull(voice.lineFor(false, 2_000L, voiceBusy = false, warningText = WarningText.DEFAULT))
        assertFalse(ProximityWarning.isActive(0.10f, voiceEnabled = true))
        // Close again: speaks immediately, not waiting for the old interval.
        assertEquals(WarningText.DEFAULT, voice.lineFor(true, 3_000L, voiceBusy = false, warningText = WarningText.DEFAULT))
    }

    @Test fun aCustomSentenceIsTheOnlyThingSaidToo() {
        val voice = ProximityVoice()
        assertEquals("اقعد بعيد يا بطل", voice.lineFor(true, 0L, false, "اقعد بعيد يا بطل"))
        assertEquals("اقعد بعيد يا بطل", voice.lineFor(true, 9_000L, false, "اقعد بعيد يا بطل"))
    }

    @Test fun theRecordedFallbackIsOneClipWithTheSameSentence() {
        assertEquals(1, ProximityWarning.FALLBACK_CLIPS.size)
        assertEquals("w_proximity", ProximityWarning.FALLBACK_CLIPS.single())
        assertEquals(ProximityWarning.FALLBACK_CLIP, ProximityWarning.FALLBACK_CLIPS.single())
        assertTrue("lenMs must match the recorded ogg", ProximityWarning.FALLBACK_LEN_MS in 2_000L..5_000L)
    }
}
