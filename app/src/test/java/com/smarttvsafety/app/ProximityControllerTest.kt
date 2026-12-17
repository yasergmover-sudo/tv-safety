package com.smarttvsafety.app

import org.junit.Assert.*
import org.junit.Test

/**
 * The alert is set in centimetres now. These tests pin the two things that must not drift: the
 * distance he sets is the distance that closes the screen, and the numbers around it stay honest.
 */
class ProximityControllerTest {
    private fun run(c: ProximityController, f: Float?, times: Int, startMs: Long): Pair<DimState, Long> {
        var t = startMs; var s = DimState(0f, false, 0f)
        repeat(times) { s = c.update(f, t); t += 100 }
        return s to t
    }

    /** The face fraction the app expects at [cm] with its assumed 14 cm face and 62 degree lens. */
    private fun at(cm: Float) = ProximityController.faceFractionForDistance(cm)

    @Test fun farFaceKeepsScreenNormal() {
        val (s, _) = run(ProximityController(), at(60f), 20, 1000)
        assertEquals(0f, s.dim, 0.001f); assertFalse(s.off)
    }

    @Test fun dimIncreasesAsFaceGetsCloser() {
        val c = ProximityController()
        val (a, t1) = run(c, at(26f), 30, 1000)
        val (b, t2) = run(c, at(17f), 30, t1)
        assertTrue(a.dim > 0f); assertTrue(b.dim > a.dim); assertFalse(b.off)
    }

    @Test fun theScreenClosesAtTheDistanceHeSet() {
        for (cm in listOf(15f, 20f, 30f, 45f, 60f)) {
            val near = run(ProximityController(cm), at(cm - 1.5f), 30, 1000).first
            val far = run(ProximityController(cm), at(cm + 1.5f), 30, 1000).first
            assertTrue("$cm cm: still open one and a half centimetres closer", near.off)
            assertFalse("$cm cm: already closed one and a half centimetres farther", far.off)
        }
    }

    @Test fun veryCloseTurnsOffAndHysteresisKeepsItOff() {
        val c = ProximityController()
        val (a, t1) = run(c, at(12f), 30, 1000)
        assertTrue(a.off); assertEquals(1f, a.dim, 0f)
        val (b, t2) = run(c, at(16f), 30, t1) // still inside the release band: stays off
        assertTrue(b.off)
        val (d, _) = run(c, at(40f), 30, t2)
        assertFalse(d.off); assertEquals(0f, d.dim, 0.001f)
    }

    @Test fun faceLostWhileVeryCloseHoldsMuchLonger() {
        val c = ProximityController()
        val (a, t1) = run(c, at(12f), 30, 1000)
        assertTrue(a.off)
        val (b, t2) = run(c, null, 70, t1) // 7 s lost: still off, because a close face is the one that gets cut off
        assertTrue(b.off)
        val (d, _) = run(c, null, 60, t2) // 13 s lost in total: back
        assertFalse(d.off)
    }

    @Test fun faceLostWhileFarReleasesQuickly() {
        val c = ProximityController()
        val (_, t1) = run(c, at(20f), 30, 1000) // dimming, not closed
        val (b, _) = run(c, null, 40, t1)       // 4 s lost: the dim is gone
        assertEquals(0f, b.dim, 0.001f)
    }

    @Test fun noFaceEverStaysNormal() {
        val (s, _) = run(ProximityController(), null, 50, 1000)
        assertEquals(0f, s.dim, 0f); assertFalse(s.off)
    }

    @Test fun aSmallerDistanceFiresCloser() {
        val face = at(20f)
        val atFifteen = ProximityController(15f).closeness(face)
        val atThirty = ProximityController(30f).closeness(face)
        // A face 20 cm away is inside a 30 cm setting and outside a 15 cm one.
        assertTrue(atThirty > atFifteen)
        assertEquals(1f, ProximityController(20f).closeness(face), 0.001f)
    }

    @Test fun singleNoisyFrameDoesNotFlip() {
        val c = ProximityController()
        val (_, t1) = run(c, at(60f), 30, 1000)
        val s = c.update(at(10f), t1) // one spike
        assertFalse(s.off)
    }

    @Test fun aFaceThatFillsTheFrameIsAsCloseAsItGets() {
        val (s, _) = run(ProximityController(), 1f, 30, 1000)
        assertTrue(s.off)
    }

    @Test fun distanceEstimateAgreesWithTheTrigger() {
        // The number the gauge shows is the number the alert was set with, on the same assumptions.
        assertEquals(15f, ProximityController.estimateCm(at(15f)), 0.1f)
        assertEquals(40f, ProximityController.estimateCm(at(40f)), 0.1f)
        assertTrue(ProximityController.estimateCm(0.5f) < ProximityController.estimateCm(0.25f))
    }

    @Test fun theErrorBandIsTheOneTheSettingsScreenShows() {
        val band = ProximityController.estimateError(15f)
        // A child's face is 11-16 cm and the lens 55-70 degrees: 15 cm can land between 10 and 20.
        assertEquals(10.1f, band.start, 0.3f)
        assertEquals(19.8f, band.endInclusive, 0.3f)
        val wide = ProximityController.estimateError(60f)
        assertEquals(40.5f, wide.start, 1.5f)
        assertEquals(79f, wide.endInclusive, 1.5f)
    }
}
