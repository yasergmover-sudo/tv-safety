package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppSoundSettingsTest {
    @Test fun theThreeSelectableSoundsExcludeEachOther() {
        val first = AppSoundSettings(AppAlertSound.PROXIMITY)
        val third = first.withEnabled(AppAlertSound.STRONG, true)
        assertTrue(third.isEnabled(AppAlertSound.STRONG))
        assertFalse(third.isEnabled(AppAlertSound.PROXIMITY))
        assertFalse(third.isEnabled(AppAlertSound.CALM))
        assertEquals(1, AppAlertSound.SELECTABLE.count { third.isEnabled(it) })
    }

    @Test fun turningTheChosenSoundOffLeavesTheSelectableGroupSilent() {
        val chosen = AppSoundSettings(AppAlertSound.CALM)
        val off = chosen.withEnabled(AppAlertSound.CALM, false)
        assertEquals(null, off.choice)
        assertEquals(0, AppAlertSound.SELECTABLE.count { off.isEnabled(it) })
        assertEquals(chosen, chosen.withEnabled(AppAlertSound.STRONG, false))
    }

    @Test fun theCountdownAndScreenOffLinesAreNeverSilencedByThatChoice() {
        val silent = AppSoundSettings(choice = null)
        for (sound in AppAlertSound.ALWAYS_ON_GROUPS) assertTrue("$sound went silent", silent.isEnabled(sound))
        // And they still have their own switches.
        val muted = silent.withEnabled(AppAlertSound.COUNTDOWN, false)
        assertFalse(muted.isEnabled(AppAlertSound.COUNTDOWN))
        assertTrue(muted.isEnabled(AppAlertSound.OFF))
        assertTrue(muted.isEnabled(AppAlertSound.PRAISE))
        assertTrue(muted.isEnabled(AppAlertSound.BLIND_COVERED))
    }

    @Test fun theSavedChoiceAndSwitchesAreRestored() {
        val restored = AppSoundSettings.fromPreference("calm") { it != AppAlertSound.PRAISE }
        assertEquals(AppAlertSound.CALM, restored.choice)
        assertFalse(restored.isEnabled(AppAlertSound.PRAISE))
        assertTrue(restored.isEnabled(AppAlertSound.COUNTDOWN))
        assertEquals(AppAlertSound.PROXIMITY, AppSoundSettings.fromPreference(null) { true }.choice)
    }

    @Test fun alertOutputModesRemainAvailable() {
        assertEquals(setOf(ProximityAlertMode.SCREEN_ONLY, ProximityAlertMode.VOICE_ONLY, ProximityAlertMode.BOTH), ProximityAlertMode.values().toSet())
    }

    @Test fun robotTriggerIsSeventyPercentOfScreenCutoff() {
        assertEquals(0.70f, MainActivity.PROXIMITY_WARNING_THRESHOLD, 0.0001f)
    }
}
