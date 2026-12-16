package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The danger screen and the voice are two independent controls, and neither can silence the other. */
class ProximityAlertSettingsTest {

    @Test fun theDangerScreenCanBeTurnedOffWhileTheVoiceKeepsWarning() {
        val voiceOnly = ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH, dangerScreen = false)
        assertTrue("the voice must keep working", voiceOnly.playsVoice)
        assertFalse("the danger screen must stay off", voiceOnly.showsDangerScreen)
        assertFalse("the alert must not touch the screen at all", voiceOnly.touchesScreen)
    }

    @Test fun aDangerScreenSwitchedOffLeavesThePictureExactlyAsItIs() {
        val voiceOnly = ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH, dangerScreen = false)
        // Very close: the raw state wants full dim and a stopped video.
        val raw = DimState(dim = 0.85f, off = true, smoothed = 0.5f)
        val shown = voiceOnly.shownState(raw)
        assertEquals(0f, shown.dim, 0f)
        assertFalse(shown.off)

        // With the switch on, the same state is shown as it is.
        val withScreen = ProximityAlertSettings()
        val same = withScreen.shownState(raw)
        assertEquals(raw.dim, same.dim, 0f)
        assertTrue(same.off)
    }

    @Test fun turningTheVoiceOffLeavesTheScreenAlone() {
        val screenOnly = ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.SCREEN_ONLY, dangerScreen = true)
        assertFalse(screenOnly.playsVoice)
        assertTrue(screenOnly.showsDangerScreen)
    }

    @Test fun bothCanRunTogetherAndTheModeStillDecides() {
        val both = ProximityAlertSettings()
        assertTrue(both.dangerScreen)
        assertTrue(both.playsVoice)
        assertTrue(both.showsDangerScreen)

        val voiceMode = ProximityAlertSettings(mode = ProximityAlertMode.VOICE_ONLY)
        assertTrue(voiceMode.playsVoice)
        assertFalse(voiceMode.showsDangerScreen)

        val screenMode = ProximityAlertSettings(mode = ProximityAlertMode.SCREEN_ONLY)
        assertFalse(screenMode.playsVoice)
        assertTrue(screenMode.showsDangerScreen)
    }

    @Test fun theWholeAlertSwitchedOffSilencesBoth() {
        val off = ProximityAlertSettings(enabled = false, mode = ProximityAlertMode.BOTH, dangerScreen = true)
        assertFalse(off.playsVoice)
        assertFalse(off.showsDangerScreen)
    }
}
