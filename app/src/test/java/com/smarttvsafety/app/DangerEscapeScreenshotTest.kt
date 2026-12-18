package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/**
 * The two new screens of 0.4.20: the danger screen with its way out, and the settings column read from
 * the top all the way down, one row and one plain-Arabic line at a time.
 */
class DangerEscapeScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(): ScreenUi {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())
            )
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(Mode.ALL)
        s.setProximityAlertSettings(ProximityAlertSettings())
        s.setAppSoundSettings(AppSoundSettings())
        return s
    }

    private fun dangerState() = UiState(dim = 1f, off = true, cm = 15, hasFace = true, closeness = 1f, danger = true)

    @Test fun dangerScreenWithTheWayOut() {
        val s = ui()
        s.render(dangerState(), animate = false)
        paparazzi.snapshot(s.root)
    }

    @Test fun dangerScreenWhileTheWayOutIsBeingHeld() {
        val s = ui()
        s.render(dangerState(), animate = false)
        s.dangerExitDown(0L)
        s.setDangerExitProgressForRender(0.65f)
        paparazzi.snapshot(s.root)
    }

    @Test fun dangerScreenWithFocusOnTheWayOut() {
        val s = ui()
        s.render(dangerState(), animate = false)
        s.setDangerExitFocusedForRender(true)
        paparazzi.snapshot(s.root)
    }

    @Test fun dangerScreenWithTheWayOutSwitchedOff() {
        val s = ui()
        s.setDangerEscapeEnabled(false)
        s.render(dangerState(), animate = false)
        paparazzi.snapshot(s.root)
    }

    // ---- the settings column, scrolled from the top to the bottom
    @Test fun settingsTop() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(s.root)
    }

    @Test fun settingsProximityAndDistance() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "alert-heading"))
    }

    @Test fun settingsScreenAndPicture() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        // Show the screen and picture section on its own; the camera rows below belong to their own render.
        s.hideSettingsFrom("camera-heading")
        paparazzi.snapshot(layoutScrolled(s, "screen-heading"))
    }

    @Test fun settingsSpokenLineAndVoices() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "voice-distance-heading"))
    }

    @Test fun settingsSoundsAndWarningLine() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        // Show the warning-sentence section without the video rows below crowding it out.
        s.hideSettingsFrom("video-heading")
        paparazzi.snapshot(layoutScrolled(s, "warning-heading"))
    }

    @Test fun settingsCameraAndVideo() {
        val s = ui()
        s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "camera-heading"))
    }

    /** Paparazzi lays out during the snapshot, so the list is laid out here first and then scrolled. */
    private fun layoutScrolled(s: ScreenUi, tag: String): View {
        val root = s.root
        val dm = paparazzi.context.resources.displayMetrics
        // The first pass selects the page that owns the tag. A page that was hidden has no measured
        // positions yet, so lay out again before scrolling to the real offset inside that page.
        repeat(2) {
            root.measure(
                View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY),
            )
            root.layout(0, 0, dm.widthPixels, dm.heightPixels)
            s.scrollSettingsTo(tag)
        }
        return root
    }
}
