package com.smarttvsafety.app

import org.junit.Assert.*
import org.junit.Test

class ProximityControllerTest {
    private fun run(c: ProximityController, f: Float?, times: Int, startMs: Long): Pair<DimState, Long> {
        var t = startMs; var s = DimState(0f, false, 0f)
        repeat(times) { s = c.update(f, t); t += 100 }
        return s to t
    }

    @Test fun farFaceKeepsScreenNormal() {
        val (s, _) = run(ProximityController(), 0.15f, 20, 1000)
        assertEquals(0f, s.dim, 0.001f); assertFalse(s.off)
    }
    @Test fun dimIncreasesAsFaceGetsCloser() {
        val c = ProximityController()
        val (a, t1) = run(c, 0.33f, 30, 1000)
        val (b, t2) = run(c, 0.42f, 30, t1)
        assertTrue(a.dim > 0f); assertTrue(b.dim > a.dim); assertFalse(b.off)
    }
    @Test fun veryCloseTurnsOffAndHysteresisKeepsItOff() {
        val c = ProximityController()
        val (a, t1) = run(c, 0.6f, 30, 1000)
        assertTrue(a.off); assertEquals(1f, a.dim, 0f)
        val (b, t2) = run(c, 0.47f, 30, t1) // between release and off threshold: stays off
        assertTrue(b.off)
        val (d, _) = run(c, 0.2f, 30, t2)
        assertFalse(d.off); assertEquals(0f, d.dim, 0.001f)
    }
    @Test fun faceLostWhileCloseHoldsThenReleases() {
        val c = ProximityController()
        val (a, t1) = run(c, 0.6f, 30, 1000)
        assertTrue(a.off)
        val (b, t2) = run(c, null, 15, t1) // 1.5 s lost: still off
        assertTrue(b.off)
        val (d, _) = run(c, null, 120, t2) // 12 s lost: returns
        assertFalse(d.off)
    }
    @Test fun noFaceEverStaysNormal() {
        val (s, _) = run(ProximityController(), null, 50, 1000)
        assertEquals(0f, s.dim, 0f); assertFalse(s.off)
    }
    @Test fun higherSensitivityTriggersEarlier() {
        val lo = run(ProximityController(0.7f), 0.40f, 30, 1000).first
        val hi = run(ProximityController(1.4f), 0.40f, 30, 1000).first
        assertTrue(hi.dim > lo.dim)
    }
    @Test fun singleNoisyFrameDoesNotFlip() {
        val c = ProximityController()
        val (_, t1) = run(c, 0.2f, 30, 1000)
        val s = c.update(0.7f, t1) // one spike
        assertFalse(s.off)
    }
    @Test fun distanceEstimateShrinksWithBiggerFace() {
        assertTrue(ProximityController.estimateCm(0.5f) < ProximityController.estimateCm(0.25f))
        assertEquals(23.3f, ProximityController.estimateCm(0.5f), 1f)
    }
}
