package com.smarttvsafety.app

import android.view.View
import android.view.ViewGroup
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The interface is Arabic and reads right to left. Paparazzi does not put FLAG_SUPPORTS_RTL on its
 * synthetic context, so every render test sets it through [withRtlSupport]; this test proves the flag
 * is on, the root really resolves to RTL, and the header and page tabs sit in RTL order. Without the
 * flag the same tree came out mirrored: the tabs read left to right and the text sat on the wrong
 * side, which is exactly what the review saw in the snapshots.
 */
class RtlLayoutTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun layOut(s: ScreenUi): View {
        val root = s.root
        val dm = paparazzi.context.resources.displayMetrics
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        return root
    }

    @Test fun theTreeResolvesRightToLeftAndTheHeaderAndTabsFollowIt() {
        val ctx = paparazzi.context.withRtlSupport()
        val s = ScreenUi(ctx, View(ctx))
        s.render(UiState(), animate = false)
        s.onSettingsToggle()
        val root = layOut(s)
        val width = paparazzi.context.resources.displayMetrics.widthPixels

        assertEquals("the whole tree has to resolve to RTL, not only the configuration", View.LAYOUT_DIRECTION_RTL, root.layoutDirection)
        assertTrue("the layout direction has to be resolved, not just requested", root.isLayoutDirectionResolved)

        val menu = root.findViewWithTag<View>("menu-button")!!
        val brand = root.findViewWithTag<View>("brand")!!
        assertTrue("the menu button opens the screen from the right side in RTL", menu.left >= width / 2)
        assertTrue("the brand sits on the left side in RTL", brand.right <= width / 2)

        val tabs = root.findViewWithTag<ViewGroup>("settings-tabs")!!
        val updates = tabs.getChildAt(0)
        val protection = tabs.getChildAt(1)
        val media = tabs.getChildAt(2)
        assertTrue(
            "the first page must be the rightmost tab, then the middle, then the last: " +
                "${updates.left}/${protection.left}/${media.left}",
            updates.left > protection.left && protection.left > media.left,
        )
    }
}
