package com.smarttvsafety.app

import org.junit.Assert.*
import org.junit.Test

/** The number field and the slider are the same setting, so they must never disagree. */
class SensitivityInputTest {

    private fun dimAfter(face: Float, sens: Float): DimState {
        val c = ProximityController(sens)
        var t = 1000L
        var s = DimState(0f, false, 0f)
        repeat(30) { s = c.update(face, t); t += 100 }
        return s
    }

    @Test fun everySliderStopSurvivesTheRoundTrip() {
        for (p in 0..100) {
            assertEquals(p, ProximityController.progressFromSensitivity(ProximityController.sensitivityFromProgress(p)))
        }
    }

    @Test fun theRangeIsTheSameAsTheOldSlider() {
        assertEquals(0.6f, ProximityController.sensitivityFromProgress(0), 0f)
        assertEquals(1.0f, ProximityController.sensitivityFromProgress(40), 0.0001f)
        assertEquals(1.6f, ProximityController.sensitivityFromProgress(100), 0.0001f)
        assertEquals(0.6f, ProximityController.clampSensitivity(-4f), 0f)
        assertEquals(1.6f, ProximityController.clampSensitivity(40f), 0.0001f)
    }

    @Test fun typedNumbersAreClampedToTheSameRange() {
        assertEquals(1.6f, ProximityController.parseSensitivity("9")!!, 0.0001f)
        assertEquals(0.6f, ProximityController.parseSensitivity("0")!!, 0f)
        assertEquals(1.6f, ProximityController.parseSensitivity("1.99")!!, 0.0001f)
        assertEquals(0.6f, ProximityController.parseSensitivity("0.10")!!, 0f)
    }

    @Test fun typedNumberIsSnappedToTheSliderStep() {
        assertEquals(1.23f, ProximityController.parseSensitivity("1.234")!!, 0.0001f)
        assertEquals(1.24f, ProximityController.parseSensitivity("1.237")!!, 0.0001f)
    }

    @Test fun arabicDigitsAndSeparatorsAreAccepted() {
        assertEquals(1.35f, ProximityController.parseSensitivity("\u0661\u066B\u0663\u0665")!!, 0.0001f)
        assertEquals(1.35f, ProximityController.parseSensitivity("\u0661.\u0663\u0665")!!, 0.0001f)
        assertEquals(1.35f, ProximityController.parseSensitivity("\u06F1\u066B\u06F3\u06F5")!!, 0.0001f)
        assertEquals(1.35f, ProximityController.parseSensitivity("1,35")!!, 0.0001f)
        assertEquals(1.35f, ProximityController.parseSensitivity(" 1.35 ")!!, 0.0001f)
    }

    @Test fun notANumberGivesNull() {
        assertNull(ProximityController.parseSensitivity(""))
        assertNull(ProximityController.parseSensitivity("   "))
        assertNull(ProximityController.parseSensitivity("abc"))
        assertNull(ProximityController.parseSensitivity("1.2.3"))
        assertNull(ProximityController.parseSensitivity("1e3"))
        assertNull(ProximityController.parseSensitivity("-1"))
    }

    @Test fun theFieldAlwaysShowsTwoDecimals() {
        assertEquals("1.00", ProximityController.formatSensitivity(1f))
        assertEquals("0.60", ProximityController.formatSensitivity(0.6f))
        assertEquals("1.60", ProximityController.formatSensitivity(1.6f))
        assertEquals("1.23", ProximityController.formatSensitivity(1.234f))
    }

    @Test fun aTypedNumberIsTheSameSettingTheSliderWas() {
        // 1.40 typed has to behave exactly like 1.40 reached with the slider.
        val typed = ProximityController.parseSensitivity("1.40")!!
        val slider = ProximityController.sensitivityFromProgress(ProximityController.progressFromSensitivity(1.4f))
        assertEquals(slider, typed, 0f)
        val low = ProximityController.parseSensitivity("0.70")!!
        assertTrue(dimAfter(0.40f, typed).dim > dimAfter(0.40f, low).dim)
    }

    @Test fun theDefaultIsStillOne() {
        assertEquals(1f, ProximityController.parseSensitivity("1")!!, 0.0001f)
        assertEquals(40, ProximityController.progressFromSensitivity(1f))
    }
}
