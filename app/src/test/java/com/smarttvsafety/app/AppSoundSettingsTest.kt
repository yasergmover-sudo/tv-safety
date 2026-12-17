package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** One calm voice, and a switch for each alert line that he can turn off on its own. */
class AppSoundSettingsTest {

    @Test fun everyAlertLineStartsWithItsSwitchOn() {
        val defaults = AppSoundSettings()
        for (sound in AppAlertSound.ALL) assertTrue("$sound started off", defaults.isEnabled(sound))
        assertEquals(AppAlertSound.ALL.toSet(), defaults.enabled)
    }

    @Test fun oneSwitchNeverSilencesAnother() {
        val muted = AppSoundSettings().withEnabled(AppAlertSound.OFF, false)
        assertFalse(muted.isEnabled(AppAlertSound.OFF))
        assertTrue(muted.isEnabled(AppAlertSound.PRAISE))
        assertTrue(muted.isEnabled(AppAlertSound.BLIND_COVERED))
        assertTrue(muted.isEnabled(AppAlertSound.BLIND_PERMISSION))
        assertEquals(AppSoundSettings(), muted.withEnabled(AppAlertSound.OFF, true))
    }

    @Test fun theSavedSwitchesAreRestored() {
        val restored = AppSoundSettings.fromPreference(null) { it != AppAlertSound.PRAISE }
        assertFalse(restored.isEnabled(AppAlertSound.PRAISE))
        assertTrue(restored.isEnabled(AppAlertSound.OFF))
        assertTrue(restored.isEnabled(AppAlertSound.BLIND_COVERED))
    }

    @Test fun theSoftVoiceIsTheDefaultAndTheFirmOneIsTheOtherChoice() {
        assertEquals(VoiceTone.SOFT, AppSoundSettings().choice)
        assertEquals(VoiceTone.SOFT, AppSoundSettings.fromPreference(null) { true }.choice)
        assertEquals(VoiceTone.FIRM, AppSoundSettings.fromPreference("firm") { true }.choice)
        assertEquals(VoiceTone.SOFT, AppSoundSettings.fromPreference("robot") { true }.choice)
        assertEquals(VoiceTone.FIRM, AppSoundSettings().withChoice(VoiceTone.FIRM).choice)
        assertEquals(setOf(VoiceTone.SOFT, VoiceTone.FIRM), VoiceTone.values().toSet())
        for (tone in VoiceTone.values()) assertTrue(tone.label.any { it in '\u0600'..'\u06FF' })
    }

    @Test fun theFirmVoiceIsTheSameWordsAsAnInstructionNotAShout() {
        assertTrue(GentleLines.STRONG_FIRM.any { it in '\u0600'..'\u06FF' })
        assertTrue(GentleLines.OFF_FIRM.any { it in '\u0600'..'\u06FF' })
        assertFalse(GentleLines.STRONG_FIRM.contains("!"))
        assertFalse(GentleLines.OFF_FIRM.contains("!"))
        assertEquals(GentleLines.STRONG_FIRM, GentleLines.forClip(VoiceWarnings.Clip.STRONG, VoiceTone.FIRM))
        assertEquals(GentleLines.STRONG, GentleLines.forClip(VoiceWarnings.Clip.STRONG, VoiceTone.SOFT))
        // His own sentence is his, in either voice.
        assertEquals(GentleLines.CALM, GentleLines.forClip(VoiceWarnings.Clip.CALM, VoiceTone.FIRM))
    }

    @Test fun theRoboticVoiceIsNoLongerOffered() {
        // The harsh proximity sound and the two recorded styles are gone from the choices.
        for (gone in listOf("proximity", "calm", "strong")) {
            assertTrue(gone, AppAlertSound.ALL.none { it.preferenceKey == gone })
        }
    }

    @Test fun theCountdownIsGoneCompletely() {
        // No switch, no line, no clip: the counting was removed, not defaulted off.
        assertTrue(AppAlertSound.ALL.none { it.preferenceKey == "countdown" })
        assertTrue(AppAlertSound.ALL.none { it.label.contains("العد") })
        assertEquals(setOf("off", "praise", "camera_covered", "camera_permission"),
            AppAlertSound.ALL.map { it.preferenceKey }.toSet())
    }

    @Test fun everyLineHasGentleArabicWords() {
        for (sound in AppAlertSound.ALL) {
            assertTrue(sound.label.any { it in '\u0600'..'\u06FF' })
        }
        for (clip in listOf(VoiceWarnings.Clip.CALM, VoiceWarnings.Clip.STRONG,
            VoiceWarnings.Clip.OFF, VoiceWarnings.Clip.PRAISE)) {
            val line = GentleLines.forClip(clip)
            assertTrue("$clip has no line", line != null && line.isNotBlank())
            assertTrue("$clip is not Arabic", line!!.any { it in '\u0600'..'\u06FF' })
            assertFalse("$clip shouts", line.contains("!"))
        }
        assertEquals(WarningText.DEFAULT, GentleLines.CALM)
    }

    @Test fun alertOutputModesRemainAvailable() {
        assertEquals(setOf(ProximityAlertMode.SCREEN_ONLY, ProximityAlertMode.VOICE_ONLY, ProximityAlertMode.BOTH), ProximityAlertMode.values().toSet())
    }

    /** The bundled recordings are the fallback when the device has no Arabic voice: they follow the tone. */
    @Test fun theRecordedFallbackSpeaksInTheToneHeChose() {
        assertEquals(VoiceStyle.FUNNY, VoiceStyle.SERIOUS.forTone(VoiceTone.SOFT))
        assertEquals(VoiceStyle.SERIOUS, VoiceStyle.FUNNY.forTone(VoiceTone.FIRM))
    }

    @Test fun theSpokenLineStartsAtSeventyPercentOfTheDistance() {
        assertEquals(0.70f, MainActivity.PROXIMITY_WARNING_THRESHOLD, 0.0001f)
        // 70% of the closeness means the line starts at about 1.43 times the distance he set.
        val c = ProximityController(15f)
        val startFraction = ProximityController.faceFractionForDistance(15f) * MainActivity.PROXIMITY_WARNING_THRESHOLD
        assertTrue(ProximityController.estimateCm(startFraction) > 20f)
        assertTrue(ProximityController.estimateCm(startFraction) < 23f)
        assertTrue(c.closeness(startFraction) >= MainActivity.PROXIMITY_WARNING_THRESHOLD)
    }
}
