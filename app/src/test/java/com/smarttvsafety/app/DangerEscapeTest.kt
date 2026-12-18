package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.KeyEvent
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The way out of the danger screen: it is never drawn over the app's own screens, a tap opens nothing,
 * a two second hold opens the settings once, and with the switch off the app behaves like 0.4.19.
 */
class DangerEscapeTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(): ScreenUi {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt()))
        }
        return ScreenUi(ctx, fakeVideo)
    }

    @Test fun theOverlayIsNotDrawnOverTheAppsOwnScreens() {
        val own = OwnUiState(controlsOnScreen = true, appForeground = true)
        assertFalse(DangerOverlayPolicy.showsOverlay(off = true, escapeOn = true, ownUi = own, graceActive = false))
        // Nothing of the app is on screen: the video is what it is there to cover.
        assertTrue(DangerOverlayPolicy.showsOverlay(true, true, OwnUiState(false, true), false))
    }

    @Test fun withTheEscapeSwitchedOffItCoversEverythingLikeBefore() {
        val own = OwnUiState(controlsOnScreen = true, appForeground = true)
        assertTrue("0.4.19 behaviour: covers everything, no way out",
            DangerOverlayPolicy.showsOverlay(true, escapeOn = false, ownUi = own, graceActive = true))
    }

    @Test fun aBackgroundedAppHasNothingToCover() {
        assertFalse(DangerOverlayPolicy.showsOverlay(true, true, OwnUiState(true, appForeground = false), false))
    }

    @Test fun noOverlayWhenNothingIsClose() {
        assertFalse(DangerOverlayPolicy.showsOverlay(false, true, OwnUiState(false, true), false))
    }

    @Test fun theGracePeriodKeepsTheOverlayAwayForHalfAMinute() {
        val grace = DangerGrace()
        assertFalse(grace.active(1_000L))
        grace.arm(1_000L)
        assertTrue(grace.active(1_001L))
        assertTrue(grace.active(30_999L))
        assertFalse("thirty seconds is enough", grace.active(31_000L))
        assertEquals(30_000L, grace.remainingMs(1_000L))
        grace.reset()
        assertFalse(grace.active(1_001L))
    }

    @Test fun whileTheGraceIsRunningTheOverlayIsNotDrawn() {
        val grace = DangerGrace()
        grace.arm(5_000L)
        assertFalse(DangerOverlayPolicy.showsOverlay(true, true, OwnUiState(false, true), grace.active(6_000L)))
        assertTrue(DangerOverlayPolicy.showsOverlay(true, true, OwnUiState(false, true), grace.active(40_000L)))
    }

    @Test fun aPlainTapDoesNotLeaveTheDangerScreen() {
        val s = ui()
        var left = 0
        s.onDangerExit { left++ }
        s.dangerExitDown(0L)
        s.dangerExitUp()
        assertFalse(s.dangerExitTick(5_000L))
        assertEquals(0, left)
    }

    @Test fun holdingForTwoSecondsLeavesExactlyOnce() {
        val s = ui()
        var left = 0
        s.onDangerExit { left++ }
        s.dangerExitDown(1_000L)
        assertFalse(s.dangerExitTick(2_999L))
        assertTrue(s.dangerExitTick(3_000L))
        assertFalse("a second tick cannot fire it again", s.dangerExitTick(3_500L))
        assertEquals(1, left)
    }

    @Test fun theHoldItselfNeverFiresEarlyOrTwice() {
        val hold = HoldToLeave()
        hold.press(0L)
        assertEquals(0.5f, hold.progress(1_000L), 0.001f)
        assertFalse(hold.tick(1_999L))
        assertTrue(hold.tick(2_000L))
        assertFalse(hold.tick(2_100L))
        hold.release()
        hold.press(10_000L)
        assertFalse(hold.tick(10_500L))
        assertEquals(0.25f, hold.progress(10_500L), 0.001f)
    }

    @Test fun theControlIsOnlyOnTheDangerScreenAndOnlyWhenTheSwitchIsOn() {
        val s = ui()
        s.setDangerEscapeEnabled(true)
        s.render(UiState(1f, true, 15, true, null, 1f, danger = true), animate = false)
        assertTrue(s.dangerExitShown())

        s.setDangerEscapeEnabled(false)
        assertFalse(s.dangerExitShown())

        s.setDangerEscapeEnabled(true)
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        assertFalse("no control when there is no danger screen", s.dangerExitShown())
    }

    @Test fun theAppsOwnScreensAreReadLiveAndOpenWithoutToggling() {
        val s = ui()
        assertFalse(s.ownControlsOnScreen())
        s.onSettingsToggle()
        assertTrue(s.ownControlsOnScreen())
        s.openSettings()
        assertTrue("opening an open panel must not close it", s.settingsShown())
        s.onSettingsToggle()
        assertFalse(s.ownControlsOnScreen())
    }

    @Test fun aBlockedFrameLeavesTheSettingsOpenAndTheVideoVisible() {
        val s = ui()
        s.onSettingsToggle()
        // What the activity passes when the policy blocks the overlay: no overlay and no dimming.
        s.render(UiState(0f, false, 15, true, null, 1f, danger = true), animate = false)
        assertTrue(s.settingsShown())
        assertFalse(s.safetyScreenVisible())
    }

    @Test fun thePillCanBeReachedWithARemote() {
        val s = ui()
        val pill = s.root.findViewWithTag<View>("danger-exit")!!
        assertTrue("the remote's arrows must be able to land on it", pill.isFocusable)
        assertTrue("it must be reachable without a touchscreen", pill.isFocusableInTouchMode)
    }

    @Test fun holdingTheCentreKeyOnARemoteOpensTheSettingsOnce() {
        val s = ui()
        var left = 0
        s.onDangerExit { left++ }
        val down = KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER)
        // A held remote key repeats: the repeat must not restart the two seconds.
        val repeat = KeyEvent(1_000L, 1_500L, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER, 1)
        val up = KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER)
        assertTrue(s.dangerExitKey(down, 1_000L))
        assertTrue(s.dangerExitKey(repeat, 1_500L))
        assertFalse(s.dangerExitTick(2_999L))
        assertTrue(s.dangerExitTick(3_000L))
        s.dangerExitKey(up, 3_050L)
        assertEquals(1, left)
    }

    @Test fun liftingTheCentreKeyEarlyDoesNothing() {
        val s = ui()
        var left = 0
        s.onDangerExit { left++ }
        s.dangerExitKey(KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_DPAD_CENTER), 0L)
        s.dangerExitKey(KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_DPAD_CENTER), 400L)
        assertFalse(s.dangerExitTick(3_000L))
        assertEquals(0, left)
    }
}
