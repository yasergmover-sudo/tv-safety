package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceWarningsTest {
    private fun w(calm: Float = 0.34f, strong: Float = 0.44f, clear: Float = 0.30f, gap: Long = 7000L) =
        VoiceWarnings(enabled = true, calmAt = calm, strongAt = strong, clearBelow = clear, minGapMs = gap)

    @Test fun silentWhenSwitchedOff() {
        val v = w(); v.enabled = false
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.49f, false, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.5f, true, 1000L))
    }

    @Test fun silentWhileFarAway() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.2f, false, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.33f, false, 500L))
    }

    @Test fun calmWarningAtTheFirstThreshold() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.34f, false, 0L))
    }

    @Test fun doesNotRepeatFasterThanTheGap() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.36f, false, 3000L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.36f, false, 6999L))
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 7000L))
    }

    @Test fun escalationIsImmediate() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 0L))
        // Still inside the gap, but the child moved closer: the stronger warning must not wait.
        assertEquals(VoiceWarnings.Clip.STRONG, v.onUpdate(0.45f, false, 1200L))
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.50f, true, 1500L))
    }

    @Test fun backingOffRearmsTheNextApproach() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.40f, false, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.10f, false, 1000L))   // walked away
        // Comes back at once: warns immediately, no waiting out the old gap.
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.40f, false, 1100L))
    }

    @Test fun partialRetreatDoesNotNag() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.40f, false, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.32f, false, 1000L))   // drifted back a little
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.33f, false, 2000L))
    }

    @Test fun screenOffWarningPlaysOncePerEpisode() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.5f, true, 0L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.5f, true, 20000L))
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.5f, true, 40000L))
        // Screen came back and the child backs off, then it happens again: a fresh episode warns again.
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.1f, false, 41000L))
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.5f, true, 42000L))
    }

    @Test fun offAfterCalmIsImmediate() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.35f, false, 0L))
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.5f, true, 200L))
    }
}
