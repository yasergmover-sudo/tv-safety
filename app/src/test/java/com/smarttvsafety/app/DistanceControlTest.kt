package com.smarttvsafety.app

import org.junit.Assert.*
import org.junit.Test

/** The centimetre field and the slider are the same setting, so they must never disagree. */
class DistanceControlTest {

    @Test fun everySliderStopSurvivesTheRoundTrip() {
        for (p in 0..45) {
            assertEquals(p, ProximityController.progressFromDistance(ProximityController.distanceFromProgress(p)))
        }
    }

    @Test fun theRangeIsFifteenToSixtyCentimetres() {
        assertEquals(15f, ProximityController.distanceFromProgress(0), 0f)
        assertEquals(60f, ProximityController.distanceFromProgress(45), 0f)
        assertEquals(15f, ProximityController.clampDistance(-4f), 0f)
        assertEquals(60f, ProximityController.clampDistance(400f), 0f)
        assertEquals(0, ProximityController.progressFromDistance(9f))
        assertEquals(45, ProximityController.progressFromDistance(99f))
    }

    @Test fun typedNumbersAreClampedToTheSameRange() {
        assertEquals(15f, ProximityController.parseDistance("9")!!, 0f)
        assertEquals(15f, ProximityController.parseDistance("0")!!, 0f)
        assertEquals(60f, ProximityController.parseDistance("99")!!, 0f)
        assertEquals(20f, ProximityController.parseDistance("20")!!, 0f)
        assertEquals(16f, ProximityController.parseDistance("15.6")!!, 0f)
    }

    @Test fun arabicDigitsAndSeparatorsAreAccepted() {
        assertEquals(15f, ProximityController.parseDistance("\u0661\u0665")!!, 0f)
        assertEquals(25f, ProximityController.parseDistance("\u06F2\u06F5")!!, 0f)
        assertEquals(18f, ProximityController.parseDistance(" 18 ")!!, 0f)
        assertEquals(17f, ProximityController.parseDistance("17,4")!!, 0f)
    }

    @Test fun notANumberGivesNull() {
        assertNull(ProximityController.parseDistance(""))
        assertNull(ProximityController.parseDistance("   "))
        assertNull(ProximityController.parseDistance("abc"))
        assertNull(ProximityController.parseDistance("1.2.3"))
        assertNull(ProximityController.parseDistance("1e3"))
        assertNull(ProximityController.parseDistance("-1"))
    }

    @Test fun theFieldShowsWholeCentimetres() {
        assertEquals("١٥", ProximityController.formatDistance(15f))
        assertEquals("١٥", ProximityController.formatDistance(15.4f))
        assertEquals("٦٠", ProximityController.formatDistance(90f))
        assertEquals("١٥", ProximityController.formatDistance(2f))
    }

    @Test fun theDefaultIsFifteenCentimetres() {
        assertEquals(15f, ProximityController.DEFAULT_DISTANCE_CM, 0f)
        assertEquals("١٥", ProximityController.formatDistance(ProximityController.DEFAULT_DISTANCE_CM))
        val c = ProximityController()
        assertEquals(15f, c.distanceCm, 0f)
        assertEquals(0, ProximityController.progressFromDistance(c.distanceCm))
    }

    @Test fun aTypedDistanceIsTheSameSettingTheSliderWas() {
        val typed = ProximityController.parseDistance("20")!!
        val slider = ProximityController.distanceFromProgress(ProximityController.progressFromDistance(20f))
        assertEquals(slider, typed, 0f)
        val close = ProximityController.parseDistance("15")!!
        // The same face reads closer to a 20 cm setting than to a 15 cm one, which is the whole point.
        assertTrue(ProximityController(typed).closeness(0.6f) > ProximityController(close).closeness(0.6f))
    }

    @Test fun theNumberIsAnEstimateAndSaysSo() {
        // The band is computed from the two assumptions, not invented: 15 cm lands between 10 and 20.
        val band = ProximityController.estimateError(ProximityController.DEFAULT_DISTANCE_CM)
        assertTrue(band.start < 11f)
        assertTrue(band.endInclusive > 19f)
        // And a farther setting has a proportionally wider band.
        val far = ProximityController.estimateError(45f)
        assertTrue(far.endInclusive - far.start > band.endInclusive - band.start)
    }
}
