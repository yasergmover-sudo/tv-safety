package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackAudioPolicyTest {
    @Test fun bundledDemoRemainsMutedEvenWhileAnAlertStartsAndEnds() {
        assertEquals(0f, PlaybackAudioPolicy.videoVolume(isBundledDemo = true, isDucked = false), 0f)
        assertEquals(0f, PlaybackAudioPolicy.videoVolume(isBundledDemo = true, isDucked = true), 0f)
    }

    @Test fun userSelectedVideoKeepsItsSoundAndOnlyDucksDuringWarnings() {
        assertEquals(1f, PlaybackAudioPolicy.videoVolume(isBundledDemo = false, isDucked = false), 0f)
        assertEquals(0.18f, PlaybackAudioPolicy.videoVolume(isBundledDemo = false, isDucked = true), 0f)
    }
}
