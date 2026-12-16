package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProximityAlertTest {
    @Test fun proximityAlertDefaultsOnAndBothModeIsReady() {
        val settings = ProximityAlertSettings()
        assertTrue(settings.enabled)
        assertEquals(ProximityAlertMode.BOTH, settings.mode)
        assertTrue(settings.mode.playsVoice)
        assertTrue(settings.mode.showsDangerScreen)
    }

    @Test fun modesChooseOnlyTheirOwnOutputs() {
        assertFalse(ProximityAlertMode.SCREEN_ONLY.playsVoice)
        assertTrue(ProximityAlertMode.SCREEN_ONLY.showsDangerScreen)
        assertTrue(ProximityAlertMode.VOICE_ONLY.playsVoice)
        assertFalse(ProximityAlertMode.VOICE_ONLY.showsDangerScreen)
        assertTrue(ProximityAlertMode.BOTH.playsVoice)
        assertTrue(ProximityAlertMode.BOTH.showsDangerScreen)
    }

    @Test fun preferenceValuesRoundTripAndUnknownValuesUseBoth() {
        ProximityAlertMode.values().forEach {
            assertEquals(it, ProximityAlertMode.fromPreference(it.preferenceValue))
        }
        assertEquals(ProximityAlertMode.BOTH, ProximityAlertMode.fromPreference("unknown"))
        assertEquals(ProximityAlertMode.BOTH, ProximityAlertMode.fromPreference(null))
    }

    @Test fun firstAlertInterruptsBusyPlayerThenRepeatsOnlyAfterIntervalAndIdle() {
        val cadence = AlertCadence()
        assertTrue(cadence.shouldPlay(active = true, nowMs = 0L, playerBusy = true))
        assertFalse(cadence.shouldPlay(active = true, nowMs = 1_800L, playerBusy = true))
        assertFalse(cadence.shouldPlay(active = true, nowMs = 4_999L, playerBusy = false))
        assertTrue(cadence.shouldPlay(active = true, nowMs = 5_000L, playerBusy = false))
    }

    @Test fun leavingTheAlertResetsTheCadence() {
        val cadence = AlertCadence()
        assertTrue(cadence.shouldPlay(active = true, nowMs = 10L, playerBusy = false))
        assertFalse(cadence.shouldPlay(active = false, nowMs = 20L, playerBusy = false))
        assertTrue(cadence.shouldPlay(active = true, nowMs = 21L, playerBusy = false))
    }
}
