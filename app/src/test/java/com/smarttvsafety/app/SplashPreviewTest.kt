package com.smarttvsafety.app

import android.widget.FrameLayout
import android.widget.ImageView
import android.view.Gravity
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** Approximation of the system splash: icon centred on the splash background colour. The real splash is drawn by Android. */
class SplashPreviewTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )
    @Test fun splash() {
        val ctx = paparazzi.context
        val root = FrameLayout(ctx).apply { setBackgroundColor(0xFF0B1020.toInt()) }
        root.addView(ImageView(ctx).apply { setImageResource(R.drawable.ic_splash) }, FrameLayout.LayoutParams(480, 480, Gravity.CENTER))
        paparazzi.snapshot(root)
    }
}
