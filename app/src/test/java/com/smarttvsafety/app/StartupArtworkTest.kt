package com.smarttvsafety.app

import android.widget.FrameLayout
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import com.android.resources.ScreenOrientation
import org.junit.Rule
import org.junit.Test

class StartupArtworkTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_5.copy(screenWidth = 1920, screenHeight = 1080,
            orientation = ScreenOrientation.LANDSCAPE, softButtons = false,
            layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun renderAt(ms: Float) {
        val view = StartupArtwork(paparazzi.context).apply { setPreviewTime(ms) }
        paparazzi.snapshot(FrameLayout(paparazzi.context).apply {
            addView(view, FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT))
        })
    }

    @Test fun sweep() = renderAt(1400f)
    @Test fun glint() = renderAt(2520f)
}
