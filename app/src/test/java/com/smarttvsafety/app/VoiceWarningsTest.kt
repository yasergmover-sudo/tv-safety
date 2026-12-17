package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VoiceWarningsTest {
    private val one = mapOf(
        VoiceWarnings.Clip.CALM to 5, VoiceWarnings.Clip.STRONG to 5,
        VoiceWarnings.Clip.OFF to 5, VoiceWarnings.Clip.PRAISE to 1,
    )

    private fun w(gap: Long = 7000L, seed: Int = 1) = VoiceWarnings(enabled = true, minGapMs = gap, random = Random(seed))

    @Test fun silentWhenSwitchedOff() {
        val v = w(); v.enabled = false
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.49f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.5f, true, 1000L, one).clip)
    }

    @Test fun silentWhileFarAway() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.2f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.33f, false, 500L, one).clip)
    }

    @Test fun calmLineAtTheFirstThreshold() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.34f, false, 0L, one).clip)
    }

    @Test fun doesNotRepeatFasterThanTheGap() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.36f, false, 3000L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.36f, false, 6999L, one).clip)
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 7000L, one).clip)
    }

    @Test fun neverTheSameLineTwiceInARow() {
        val v = w(gap = 1L)
        val first = v.onUpdate(0.36f, false, 0L, one)
        val second = v.onUpdate(0.36f, false, 10L, one)
        assertEquals(VoiceWarnings.Clip.CALM, second.clip)
        assertNotEquals(first.slot, second.slot)
    }

    @Test fun escalationIsImmediate() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.STRONG, v.onUpdate(0.45f, false, 1200L, one).clip)
        // Nothing is said between the strong line and the screen closing: there is no countdown.
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.47f, false, 1500L, one).clip)
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.50f, true, 1800L, one).clip)
    }

    @Test fun nothingCountsDownBeforeTheScreenCloses() {
        val v = w()
        // The closest frame that is not yet off gets the strong line and then nothing.
        assertEquals(VoiceWarnings.Clip.STRONG, v.onUpdate(0.47f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.48f, false, 500L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.49f, false, 900L, one).clip)
        // Backs right off: a praise line, then the calm line again.
        assertEquals(VoiceWarnings.Clip.PRAISE, v.onUpdate(0.1f, false, 1000L, one).clip)
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.36f, false, 20000L, one).clip)
    }

    @Test fun thereIsNoCountdownClipAtAll() {
        assertTrue(VoiceWarnings.Clip.values().none { it.name.contains("COUNT") })
    }

    @Test fun backingOffPraisesOnce() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.CALM, v.onUpdate(0.40f, false, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.PRAISE, v.onUpdate(0.10f, false, 2000L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.10f, false, 2100L, one).clip)
    }

    @Test fun noPraiseWhenThereWasNothingToPraise() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.10f, false, 0L, one).clip)
    }

    @Test fun screenOffLinePlaysOncePerEpisode() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.5f, true, 0L, one).clip)
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.5f, true, 20000L, one).clip)
        assertEquals(VoiceWarnings.Clip.PRAISE, v.onUpdate(0.1f, false, 41000L, one).clip)
        assertEquals(VoiceWarnings.Clip.OFF, v.onUpdate(0.5f, true, 42000L, one).clip)
    }

    @Test fun emptyPoolPlaysNothing() {
        val v = w()
        assertEquals(VoiceWarnings.Clip.NONE, v.onUpdate(0.36f, false, 0L, emptyMap()).clip)
    }
}
