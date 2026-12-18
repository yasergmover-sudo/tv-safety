package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

/** The safe-distance bar folds behind a small arrow: it hides, stays hidden, and detection keeps running. */
class DockCollapseTest {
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

    @Test fun dockStartsOpen() {
        val s = ui()
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        assertFalse(s.dockCollapsed())
        assertTrue(s.dockBarVisible())
    }

    @Test fun arrowFoldsTheBarAndBringsItBack() {
        val s = ui()
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        s.setDockCollapsed(true, animate = false)
        assertTrue(s.dockCollapsed())
        assertFalse(s.dockBarVisible())
        s.setDockCollapsed(false, animate = false)
        assertFalse(s.dockCollapsed())
        assertTrue(s.dockBarVisible())
    }

    @Test fun collapsedBarStaysHiddenWhileFramesKeepComing() {
        val s = ui()
        s.setDockCollapsed(true, animate = false)
        // The camera thread keeps rendering every frame; the bar must not reappear on its own.
        repeat(5) { i -> s.render(UiState(0f, false, 58 - i, true, null, 0.4f), animate = false) }
        assertFalse(s.dockBarVisible())
    }

    @Test fun dimmingRestoresTheDockEvenIfCollapsed() {
        val s = ui()
        s.setDockCollapsed(true, animate = false)
        s.render(UiState(0.46f, false, 29, true, "طفل ٨٧٪", 0.8f), animate = false)
        assertEquals(0.46f, s.dimAlpha(), 0.001f)
        assertTrue(s.dockBarVisible())
        assertFalse(s.dockHandleVisible())
    }

    @Test fun screenOffHidesTheArrowToo() {
        val s = ui()
        s.render(UiState(1f, true, 21, true, null, 1f), animate = false)
        assertFalse(s.dockBarVisible())
    }

    @Test fun hideRemovesHeaderScrimsAndIdleDock() {
        val s = ui()
        s.showControls(false, animate = false)
        assertFalse(s.controlsVisible())
        assertFalse(s.scrimsVisible())
        assertFalse(s.dockBarVisible())
        assertFalse(s.dockHandleVisible())
        s.render(UiState(lowLight = true), animate = false)
        assertTrue(s.dockBarVisible())
        assertTrue(s.lowLightShown())
        assertFalse(s.scrimsVisible())
        s.render(UiState(), animate = false)
        assertFalse(s.dockBarVisible())
        assertFalse(s.lowLightShown())
    }

    @Test fun alreadyUnsafeAtLaunchTakesOverImmediately() {
        val st = ProximityController().update(.80f, 1L)
        assertTrue(st.off)
        val s = ui()
        s.render(UiState(off = st.off, dim = st.dim), animate = true)
        assertTrue(s.safetyScreenVisible())
        assertFalse(s.controlsVisible())
        assertFalse(s.dockBarVisible())
        assertFalse(s.scrimsVisible())
    }

    @Test fun openSnapshot() {
        val s = ui()
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        paparazzi.snapshot(s.root)
    }

    @Test fun collapsedSnapshot() {
        val s = ui()
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        s.setDockCollapsed(true, animate = false)
        paparazzi.snapshot(s.root)
    }

    @Test fun collapsedWhileDimmingSnapshot() {
        val s = ui()
        s.setDockCollapsed(true, animate = false)
        s.render(UiState(0.46f, false, 29, true, null, 0.8f), animate = false)
        paparazzi.snapshot(s.root)
    }
}
