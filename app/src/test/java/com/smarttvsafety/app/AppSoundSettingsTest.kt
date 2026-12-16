package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSoundSettingsTest {
    @Test fun everyEventGroupHasItsOwnSwitch() {
        val initial = AppSoundSettings()
        val updated = initial.withEnabled(AppAlertSound.CALM, false)
        assertFalse(updated.isEnabled(AppAlertSound.CALM))
        assertTrue(updated.isEnabled(AppAlertSound.PROXIMITY))
        assertTrue(updated.isEnabled(AppAlertSound.STRONG))
        assertTrue(initial.isEnabled(AppAlertSound.CALM))
    }

    @Test fun alertOutputModesRemainAvailable() {
        assertEquals(setOf(ProximityAlertMode.SCREEN_ONLY, ProximityAlertMode.VOICE_ONLY, ProximityAlertMode.BOTH), ProximityAlertMode.values().toSet())
    }

    @Test fun robotTriggerIsSeventyPercentOfScreenCutoff() {
        assertEquals(0.70f, MainActivity.PROXIMITY_WARNING_THRESHOLD, 0.0001f)
    }
}
