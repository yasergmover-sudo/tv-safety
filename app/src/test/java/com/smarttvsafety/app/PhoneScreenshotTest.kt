package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The same screens at phone size, in landscape, because the app is locked to sensorLandscape. */
class PhoneScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        // A 1080p phone held sideways: 1920x1080 at 420dpi is 731x411dp. The app is locked to
        // sensorLandscape, so the render has to be landscape too.
        deviceConfig = DeviceConfig.NEXUS_5.copy(
            screenWidth = 1920,
            screenHeight = 1080,
            orientation = com.android.resources.ScreenOrientation.LANDSCAPE,
            softButtons = false,
            layoutDirection = com.android.resources.LayoutDirection.RTL,
            locale = "ar",
        ),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(mode: Mode, state: UiState, panel: Boolean = false, menu: Boolean = false): View {
        val ctx = paparazzi.context.withRtlSupport()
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
        ui(Mode.CHILD_ONLY, UiState(0.46f, false, 29, true, "طفل ٨٧٪", 0.8f), menu = true)
    )

    @Test fun settings() {
        val s = plainUi()
        s.onSettingsToggle()
        s.selectSettingsPage("protection")
        paparazzi.snapshot(s.root)
    }

    @Test fun updateCheckInSettings() {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())
            )
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(Mode.ALL); s.render(UiState(), animate = false)
        s.onSettingsToggle()
        s.setCheckStatus(CheckStatus.CHECKING)
        paparazzi.snapshot(s.root)
    }

    @Test fun distanceControlInSettings() {
        val s = plainUi()
        s.setMode(Mode.ALL); s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "distance-heading"))
    }

    @Test fun gentleVoiceInSettings() {
        val s = plainUi()
        s.setMode(Mode.ALL); s.render(UiState(0f, false, 15, true, null, 0.2f), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "voice-heading"))
    }

    @Test fun proximityAlertSettings() {
        val s = plainUi()
        s.setProximityAlertSettings(ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH))
        s.onSettingsToggle()
        // A short screen shows only the top of the protection page from the top, so scroll to the
        // distance control of the proximity alert to get the rest of that section in frame.
        paparazzi.snapshot(layoutScrolled(s, "distance-heading"))
        assertTrue(s.settingsPageShown() == "protection")
    }

    @Test fun dangerScreen() {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())
            )
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(Mode.ALL)
        s.setProximityAlertSettings(ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH))
        s.render(UiState(dim = 1f, off = true, hasFace = true, closeness = 1f, danger = true), animate = false)
        paparazzi.snapshot(s.root)
    }


    /** Paparazzi lays out during snapshot, so the list is laid out here first and then scrolled. */
    private fun layoutScrolled(s: ScreenUi, tag: String): View {
        val root = s.root
        val dm = paparazzi.context.resources.displayMetrics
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

    private fun changelogRelease(): ChangelogRelease {
        val file = listOf(File("src/main/assets/changelog.json"), File("app/src/main/assets/changelog.json"))
            .first { it.isFile }
        return Changelog.parse(file.readText()).getValue(23)
    }

    private fun plainUi(): ScreenUi {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())
            )
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(Mode.ALL)
        s.render(UiState(0f, false, 58, true, null, 0.4f), animate = false)
        return s
    }

    @Test fun whatsNew() {
        val s = plainUi()
        s.showWhatsNew(changelogRelease())
        paparazzi.snapshot(s.root)
    }

    @Test fun updateDownload() {
        val s = plainUi()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", 47L * 1024 * 1024, 100L * 1024 * 1024, 2_400_000L))
        paparazzi.snapshot(s.root)
    }

    @Test fun updateDownloadDone() {
        val s = plainUi()
        s.showUpdateProgress(UpdateProgressUi.Ready("0.4.17"))
        paparazzi.snapshot(s.root)
    }

    @Test fun settingsWithUpdateBadge() {
        val s = plainUi()
        s.onSettingsToggle()
        s.setUpdateBadge(true)
        paparazzi.snapshot(s.root)
    }

    @Test fun dangerContentDoesNotOverlapTheHoldPill() {
        val ctx = paparazzi.context.withRtlSupport()
        val s = ScreenUi(ctx, View(ctx))
        s.setMode(Mode.ALL)
        s.setProximityAlertSettings(ProximityAlertSettings(enabled = true, mode = ProximityAlertMode.BOTH))
        s.render(UiState(dim = 1f, off = true, hasFace = true, closeness = 1f, danger = true), animate = false)
        val root = s.root
        val dm = ctx.resources.displayMetrics
        root.measure(
            View.MeasureSpec.makeMeasureSpec(dm.widthPixels, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(dm.heightPixels, View.MeasureSpec.EXACTLY),
        )
        root.layout(0, 0, dm.widthPixels, dm.heightPixels)
        val content = root.findViewWithTag<View>("danger-sub").parent as View
        val pill = root.findViewWithTag<View>("danger-exit")
        assertTrue("danger line ends at ${content.bottom}, hold pill starts at ${pill.top}", content.bottom < pill.top)
    }
}
