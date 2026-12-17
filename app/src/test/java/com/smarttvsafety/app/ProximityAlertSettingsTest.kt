package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * One switch per behaviour: the spoken line, the dimming and the black danger screen are independent,
 * and turning one off never changes another.
 */
class ProximityAlertSettingsTest {

    @Test fun theDangerScreenCanBeTurnedOffWhileTheVoiceKeepsWarning() {
        val voiceOnly = ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH, dangerScreen = false)
        assertTrue("the voice must keep working", voiceOnly.playsVoice)
        assertFalse("the danger screen must stay off", voiceOnly.showsDangerScreen)
    }

    @Test fun theScreenAndTheDimmingAreTwoSwitches() {
        // Very close: the raw state wants full dim and a stopped video.
        val raw = DimState(dim = 0.85f, off = true, smoothed = 0.5f)

        // The black screen off, the dimming still on: the picture darkens but never goes black.
        val noScreen = ProximityAlertSettings(dangerScreen = false, dimming = true).shownState(raw)
        assertEquals(raw.dim, noScreen.dim, 0f)
        assertFalse(noScreen.off)

        // The dimming off, the black screen still on: full brightness until the screen closes.
        val noDim = ProximityAlertSettings(dangerScreen = true, dimming = false).shownState(raw)
        assertEquals(0f, noDim.dim, 0f)
        assertTrue(noDim.off)

        // Both off leaves the picture exactly as it is.
        val neither = ProximityAlertSettings(dangerScreen = false, dimming = false).shownState(raw)
        assertEquals(0f, neither.dim, 0f)
        assertFalse(neither.off)

        // Both on shows the state as it is.
        val same = ProximityAlertSettings().shownState(raw)
        assertEquals(raw.dim, same.dim, 0f)
        assertTrue(same.off)
    }

    @Test fun theSpokenLineHasItsOwnSwitch() {
        val quiet = ProximityAlertSettings(distanceVoice = false)
        assertFalse(quiet.playsVoice)
        assertTrue("the screen behaviours are untouched", quiet.showsDangerScreen)
        assertTrue(quiet.dimsPicture)

        val talking = ProximityAlertSettings(distanceVoice = true)
        assertTrue(talking.playsVoice)
    }

    @Test fun theWayOutHasItsOwnSwitchAndStartsOn() {
        assertTrue(ProximityAlertSettings().adjustFromDangerScreen)
        assertFalse(ProximityAlertSettings(adjustFromDangerScreen = false).adjustFromDangerScreen)
        // Turning it off changes nothing else.
        val noEscape = ProximityAlertSettings(adjustFromDangerScreen = false)
        assertTrue(noEscape.showsDangerScreen)
        assertTrue(noEscape.playsVoice)
        assertTrue(noEscape.dimsPicture)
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
