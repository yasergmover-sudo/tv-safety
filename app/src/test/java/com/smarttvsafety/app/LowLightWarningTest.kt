package com.smarttvsafety.app

import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/**
 * The low-light warning: shown when the room is dark and no face is seen, gone as soon as a face
 * appears, never on the screen-off view, and never in the way of the safe-distance bar.
 */
class LowLightWarningTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    /** A fake video layer standing in for the picture: dark for a dark room, bright for a lit one. */
    private fun ui(darkVideo: Boolean): ScreenUi {
        val ctx = paparazzi.context
        val fakeVideo = TestVideoBackground.view(ctx, darken = darkVideo)
        return ScreenUi(ctx, fakeVideo)
    }

    @Test fun darkRoomWithNoFaceShowsTheWarning() {
        val s = ui(darkVideo = true)
        s.render(UiState(0f, false, null, false, null, 0f, lowLight = true), animate = false)
        assertTrue(s.lowLightShown())
        paparazzi.snapshot(s.root)
    }

    @Test fun litRoomWithAFaceShowsNoWarning() {
        val s = ui(darkVideo = false)
        s.render(UiState(0f, false, 58, true, null, 0.4f, lowLight = false), animate = false)
        assertFalse(s.lowLightShown())
        paparazzi.snapshot(s.root)
    }

    @Test fun faceAppearingInTheSameDarkRoomClearsIt() {
        val s = ui(darkVideo = true)
        s.render(UiState(0f, false, null, false, null, 0f, lowLight = true), animate = false)
        assertTrue(s.lowLightShown())
        // Same dark room, a face is now detected: the warning goes away.
        s.render(UiState(0f, false, 34, true, null, 0.7f, lowLight = false), animate = false)
        assertFalse(s.lowLightShown())
        paparazzi.snapshot(s.root)
    }

    @Test fun warningStaysAwayOnTheScreenOffView() {
        val s = ui(darkVideo = true)
        s.render(UiState(1f, true, 21, true, null, 1f, lowLight = true), animate = false)
        assertFalse(s.lowLightShown())
    }

    @Test fun warningShowsWithTheBarCollapsedToo() {
        val s = ui(darkVideo = true)
        s.setDockCollapsed(true, animate = false)
        s.render(UiState(0f, false, null, false, null, 0f, lowLight = true), animate = false)
        assertTrue(s.lowLightShown())
    }

    @Test fun warningDoesNotComeBackOnItsOwn() {
        val s = ui(darkVideo = true)
        s.render(UiState(0f, false, null, false, null, 0f, lowLight = false), animate = false)
        repeat(5) { s.render(UiState(0f, false, null, false, null, 0f, lowLight = false), animate = false) }
        assertFalse(s.lowLightShown())
    }
}
