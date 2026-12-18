package com.smarttvsafety.app

import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.View
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class ScreenshotTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(mode: Mode, state: UiState, panel: Boolean = false, menu: Boolean = false): View {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt()))
        }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(mode); s.render(state, animate = false)
        if (panel) s.onSettingsToggle()
        if (menu) s.onMenuToggle()
        return s.root
    }
    @Test fun safe() = paparazzi.snapshot(ui(Mode.ALL, UiState(0f, false, 58, true, null, 0.4f)))
    @Test fun dim() = paparazzi.snapshot(ui(Mode.CHILD_ONLY, UiState(0.46f, false, 29, true, "طفل ٨٧٪", 0.8f)))
    @Test fun off() = paparazzi.snapshot(ui(Mode.CHILD_ONLY, UiState(1f, true, 21, true, "طفل ٩١٪", 1f)))
    @Test fun update() {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply { background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt())) }
        val s = ScreenUi(ctx, fakeVideo)
        s.setMode(Mode.ALL); s.render(UiState(0f, false, 85, true, null, 0.2f), animate = false)
        s.showUpdate("0.4.2", "اسم جديد Smart TV Safety وإصلاح الموديل البطيء", "هيطلب منك أندرويد تسمح بالتثبيت من التطبيق ده مرة واحدة")
        paparazzi.snapshot(s.root)
    }
    @Test fun dangerScreenShowsAWarningTriangle() = paparazzi.snapshot(
        ui(Mode.CHILD_ONLY, UiState(1f, true, 15, true, "طفل ٩١٪", 1f, danger = true))
    )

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

    @Test fun settings() {
        val s = plainUi()
        s.onSettingsToggle()
        s.selectSettingsPage("protection")
        paparazzi.snapshot(s.root)
    }
    @Test fun menu() = paparazzi.snapshot(ui(Mode.CHILD_ONLY, UiState(0f, false, 58, true, "طفل ٨٧٪", 0.4f), menu = true))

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

    @Test fun manualCheckRowInvokesCallbackAndRendersAllStatesWithoutVibration() {
        val ctx = paparazzi.context.withRtlSupport()
        val s = ScreenUi(ctx, View(ctx))
        s.onSettingsToggle()
        val row = s.root.findViewWithTag<View>("update-check-button")
        val status = s.root.findViewWithTag<TextView>("update-check-status")
        var clicks = 0
        s.onCheck { clicks++ }
        assertTrue(row.isFocusable)
        assertTrue(row.performClick())
        assertEquals(1, clicks)
        assertFalse(row.isHapticFeedbackEnabled)
        for (state in CheckStatus.values()) {
            s.setCheckStatus(state)
            assertEquals(state.label, status.text.toString())
            assertEquals(if (state == CheckStatus.IDLE) View.GONE else View.VISIBLE, status.visibility)
        }
    }

    @Test fun proximityAlertSettings() {
        val s = plainUi()
        s.setProximityAlertSettings(ProximityAlertSettings())
        s.setAppSoundSettings(AppSoundSettings())
        s.onSettingsToggle()
        // The alert block on its own; the distance section below has its own render.
        s.hideSettingsFrom("distance-heading")
        paparazzi.snapshot(layoutScrolled(s, "alert-heading"))
        assertEquals("protection", s.settingsPageShown())
    }

    @Test fun proximityAlertEnabledNotice() {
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
        s.render(UiState(), animate = false)
        s.showNotice(MainActivity.PROXIMITY_ENABLED_NOTICE)
        paparazzi.snapshot(s.root)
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
        // The first pass selects the page that owns the tag; a page that was hidden has no measured
        // positions yet, so lay out again before scrolling to the real offset inside it.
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

    /** The entry for the version being built, so the render follows the release instead of a fixed one. */
    private fun changelogRelease(): ChangelogRelease {
        val file = listOf(File("src/main/assets/changelog.json"), File("app/src/main/assets/changelog.json"))
            .first { it.isFile }
        val gradle = listOf(File("build.gradle"), File("app/build.gradle")).first { it.isFile }
        val code = Regex("""versionCode\s+(\d+)""").find(gradle.readText())!!.groupValues[1].toInt()
        return Changelog.parse(file.readText()).getValue(code)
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

    @Test fun whatsNewShowsTheCurrentReleaseAndItsRepairNotes() {
        val release = changelogRelease()
        assertEquals("0.4.26", release.versionName)
        assertEquals(32, release.versionCode)
        assertTrue(release.changed.any { it.contains("زر القائمة") })
        assertTrue(release.fixed.any { it.contains("HTTPS") })
        val s = plainUi()
        s.showWhatsNew(release)
        assertTrue(s.whatsNewShown())
    }

    @Test fun updateDownload() {
        val s = plainUi()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.22", 47L * 1024 * 1024, 100L * 1024 * 1024, 2_400_000L))
        paparazzi.snapshot(s.root)
    }

    @Test fun updateDownloadDone() {
        val s = plainUi()
        s.showUpdateProgress(UpdateProgressUi.Ready("0.4.22"))
        paparazzi.snapshot(s.root)
    }

    @Test fun updateDownloadFailed() {
        val s = plainUi()
        s.showUpdateProgress(UpdateProgressUi.Failed("0.4.22", DownloadFailure.NETWORK))
        paparazzi.snapshot(s.root)
    }

    @Test fun settingsWithUpdateBadge() {
        val s = plainUi()
        s.onSettingsToggle()
        s.setUpdateBadge(true)
        paparazzi.snapshot(s.root)
    }
}
