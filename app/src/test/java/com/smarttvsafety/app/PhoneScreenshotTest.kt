package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Rule
import org.junit.Test

/** The same screens at phone size, because that is where he opens the app. */
class PhoneScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_5.copy(softButtons = false),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(mode: Mode, state: UiState, panel: Boolean = false, menu: Boolean = false): View {
        val ctx = paparazzi.context
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())
            )
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(mode)
        s.render(state, animate = false)
        if (panel) s.onSettingsToggle()
        if (menu) s.onMenuToggle()
        return s.root
    }

    @Test fun home() = paparazzi.snapshot(ui(Mode.ALL, UiState(0f, false, 58, true, null, 0.4f)))

    @Test fun menuOpen() = paparazzi.snapshot(
        ui(Mode.CHILD_ONLY, UiState(0.46f, false, 29, true, "طفل (87%)", 0.8f), menu = true)
    )

    @Test fun settings() = paparazzi.snapshot(
        ui(Mode.ALL, UiState(0f, false, null, false, null, 0f), panel = true)
    )
}
