package com.smarttvsafety.app

import android.view.View
import android.widget.FrameLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** The loading screen itself, not the system splash: the approved artwork at three moments. */
class StartupArtworkPreviewTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun shot(ms: Float): View {
        val ctx = paparazzi.context
        val art = StartupArtwork(ctx)
        val root = FrameLayout(ctx).apply {
            setBackgroundColor(0xFF070B14.toInt())
            addView(art, FrameLayout.LayoutParams(-1, -1))
        }
        art.setPreviewTime(ms)
        return root
    }

    @Test fun nameSettling() = paparazzi.snapshot(shot(400f))
    @Test fun shineSweep() = paparazzi.snapshot(shot(1500f))
    @Test fun starAtTheEnd() = paparazzi.snapshot(shot(2600f))
    @Test fun waitingAfterEightHundredMs() {
        val art = StartupArtwork(paparazzi.context)
        org.junit.Assert.assertFalse(art.waitingVisible())
        art.setPreviewTime(800f)
        org.junit.Assert.assertTrue(art.waitingVisible())
        paparazzi.snapshot(shot(1000f))
    }
}
