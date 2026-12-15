package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlindWatchTest {
    @Test fun clearWhenTheRoomIsBright() {
        val b = BlindWatch()
        val r = b.update(0.5f, false, true, 0L)
        assertEquals(BlindState.CLEAR, r.state); assertFalse(r.speak)
    }

    @Test fun coveredNeedsTheHoldBeforeWarning() {
        val b = BlindWatch()
        assertFalse(b.update(0.01f, false, true, 0L).speak)
        assertFalse(b.update(0.01f, false, true, 2000L).speak)
        val r = b.update(0.01f, false, true, 3000L)
        assertEquals(BlindState.COVERED, r.state); assertTrue(r.speak)
    }

    @Test fun aFaceProvesTheCameraCanSee() {
        val b = BlindWatch()
        b.update(0.01f, false, true, 0L)
        b.update(0.01f, false, true, 4000L)
        val r = b.update(0.01f, true, true, 4100L)
        assertEquals(BlindState.CLEAR, r.state); assertFalse(r.speak)
    }

    @Test fun speaksOnceThenWaitsBeforeRepeating() {
        val b = BlindWatch()
        b.update(0.01f, false, true, 0L)
        assertTrue(b.update(0.01f, false, true, 3000L).speak)
        assertFalse(b.update(0.01f, false, true, 60_000L).speak)
        assertFalse(b.update(0.01f, false, true, 179_000L).speak)
        assertTrue(b.update(0.01f, false, true, 183_000L).speak)
    }

    @Test fun missingPermissionSpeaksAtOnce() {
        val b = BlindWatch()
        val r = b.update(null, false, false, 0L)
        assertEquals(BlindState.NO_PERMISSION, r.state); assertTrue(r.speak)
    }

    @Test fun permissionBackMeansClear() {
        val b = BlindWatch()
        b.update(null, false, false, 0L)
        val r = b.update(0.6f, false, true, 1000L)
        assertEquals(BlindState.CLEAR, r.state); assertFalse(r.speak)
    }

    @Test fun recoveringThenCoveredAgainSpeaksAgain() {
        val b = BlindWatch()
        b.update(0.01f, false, true, 0L)
        assertTrue(b.update(0.01f, false, true, 3000L).speak)
        // Bright again (a few frames, the brightness is smoothed), then the lens is covered again.
        repeat(6) { b.update(0.6f, false, true, 5000L + it) }
        var t = 5100L
        repeat(10) { b.update(0.01f, false, true, t); t += 40L }
        assertTrue(b.update(0.01f, false, true, 9500L).speak)
    }

    @Test fun noFramesYetDoesNotWarn() {
        val b = BlindWatch()
        val r = b.update(null, false, true, 0L)
        assertEquals(BlindState.CLEAR, r.state); assertFalse(r.speak)
    }
}
