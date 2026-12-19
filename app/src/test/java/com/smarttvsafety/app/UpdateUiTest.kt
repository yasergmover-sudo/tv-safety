package com.smarttvsafety.app

import android.view.View
import android.widget.ProgressBar
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

/** The update row's dot, the changelog screen and the download screen, without a device. */
class UpdateUiTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui() = ScreenUi(paparazzi.context.withRtlSupport(), View(paparazzi.context.withRtlSupport()))

    private fun release(code: Int = 23): ChangelogRelease {
        val file = listOf(File("src/main/assets/changelog.json"), File("app/src/main/assets/changelog.json"))
            .first { it.isFile }
        return Changelog.parse(file.readText()).getValue(code)
    }

    @Test fun theGreenDotIsTheOnlyThingThatChangesOnTheUpdateRow() {
        val s = ui()
        val label = s.root.findViewWithTag<TextView>("update-check-label")
        val badge = s.root.findViewWithTag<View>("update-check-badge")
        assertEquals("افحص التحديثات دلوقتي", label.text.toString())
        assertEquals(View.GONE, badge.visibility)

        s.setUpdateBadge(true)
        assertTrue(s.updateBadgeShown())
        assertEquals(View.VISIBLE, badge.visibility)
        assertEquals("افحص التحديثات دلوقتي", label.text.toString())

        s.setUpdateBadge(false)
        assertFalse(s.updateBadgeShown())
        assertEquals(View.GONE, badge.visibility)
    }

    @Test fun theNewControlsDoNotVibrate() {
        val s = ui()
        s.onSettingsToggle()
        assertFalse(s.root.findViewWithTag<View>("update-check-button").isHapticFeedbackEnabled)
        assertFalse(s.root.findViewWithTag<View>("whats-new-button").isHapticFeedbackEnabled)
        assertTrue(s.root.findViewWithTag<View>("whats-new-button").isFocusable)
        assertFalse(s.root.findViewWithTag<View>("update-progress-action").isHapticFeedbackEnabled)
    }

    @Test fun theWhatsNewButtonOpensTheInstalledVersionAndItsCloseButtonShutsIt() {
        val s = ui()
        var opened = 0
        s.onWhatsNew { opened++ }
        s.onWhatsNewClose { }
        s.onSettingsToggle()
        assertTrue(s.root.findViewWithTag<View>("whats-new-button").performClick())
        assertEquals(1, opened)

        s.showWhatsNew(release())
        assertTrue(s.whatsNewShown())
        val subtitle = s.root.findViewWithTag<TextView>("whats-new-subtitle")
        assertTrue(subtitle.text.toString().contains("0.4.17"))
        assertTrue(subtitle.text.toString().contains("16 ديسمبر 2026"))

        s.root.findViewWithTag<View>("whats-new-close").performClick()
        assertFalse(s.whatsNewShown())
        assertFalse(s.sheetShown())
    }

    @Test fun theChangelogListsEverySectionOfTheInstalledVersion() {
        val s = ui()
        val release = release()
        s.showWhatsNew(release)
        val list = s.root.findViewWithTag<android.view.ViewGroup>("whats-new-list")
        val texts = (0 until list.childCount).mapNotNull { (list.getChildAt(it) as? TextView)?.text?.toString() }
        for (group in release.groups) assertTrue("missing ${group.title}", texts.contains(group.title))
        for (group in release.groups) for (entry in group.entries) {
            assertTrue("missing entry", texts.any { it.endsWith(entry) })
        }
    }

    @Test fun theDownloadScreenMovesWithTheRealPercentageThenEndsInSuccessOrFailure() {
        val s = ui()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", 0L, 60L * 1024 * 1024, 0L))
        assertTrue(s.updateProgressShown())
        val bar = s.root.findViewWithTag<ProgressBar>("update-progress-bar")
        val percent = s.root.findViewWithTag<TextView>("update-progress-percent")
        val action = s.root.findViewWithTag<View>("update-progress-action")
        assertEquals(0, bar.progress)
        assertEquals("٠٪", percent.text.toString())

        // Every step the download reports is painted, including the last one.
        val total = 100L * 1024 * 1024
        for (p in listOf(1, 17, 64, 99, 100)) {
            val bytes = total * p / 100
            s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", bytes, total, 1_500_000L))
            assertEquals(p, bar.progress)
            assertEquals(fmtPercent(p), percent.text.toString())
        }
        // Real figures, so he can see the transfer moving.
        val figures = s.root.findViewWithTag<TextView>("update-progress-figures").text.toString()
        assertTrue(figures.contains("ميجا"))
        assertTrue(figures.contains("ميجا/ث"))
        assertEquals(View.GONE, action.visibility)

        s.showUpdateProgress(UpdateProgressUi.Ready("0.4.17"))
        assertEquals("التحديث تم بنجاح", s.root.findViewWithTag<TextView>("update-progress-title").text.toString())
        assertEquals(View.VISIBLE, action.visibility)
        assertEquals("ثبّت النسخة الجديدة", (action as TextView).text.toString())
        assertEquals(View.GONE, bar.visibility)

        s.showUpdateProgress(UpdateProgressUi.Failed("0.4.17", DownloadFailure.NETWORK))
        assertEquals("التحديث مكملش", s.root.findViewWithTag<TextView>("update-progress-title").text.toString())
        assertEquals(DownloadFailure.NETWORK.message, s.root.findViewWithTag<TextView>("update-progress-detail").text.toString())
        assertEquals("جرّب تاني", (action as TextView).text.toString())
    }

    @Test fun aPercentageFromTheDownloadLoopCanNeverPaintPastTheBar() {
        val s = ui()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", 200L, 100L, 0L))
        assertEquals(100, s.updateProgressPercent())
        assertEquals("١٠٠٪", s.root.findViewWithTag<TextView>("update-progress-percent").text.toString())
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", -5L, 100L, 0L))
        assertEquals(0, s.updateProgressPercent())
    }

    @Test fun everyFailureSaysSomethingInArabic() {
        for (failure in DownloadFailure.values()) {
            assertTrue(failure.message.isNotBlank())
            assertTrue(failure.message.any { it in '\u0600'..'\u06FF' })
        }
    }

    @Test fun everyAlertLineHasItsOwnSwitchAndNothingIsVibrating() {
        val s = ui()
        val changes = mutableListOf<Pair<AppAlertSound, Boolean>>()
        s.setAppSoundSettings(AppSoundSettings())
        s.onAppSoundToggled { sound, on -> changes.add(sound to on) }
        for (sound in AppAlertSound.ALL) {
            val toggle = s.root.findViewWithTag<View>("sound-switch-${sound.preferenceKey}")
            assertTrue("$sound has no switch", toggle is android.widget.Switch)
            assertTrue((toggle as android.widget.Switch).isChecked)
            assertFalse(toggle.isHapticFeedbackEnabled)
        }
        val screenOff = s.root.findViewWithTag<android.widget.Switch>("sound-switch-off")
        screenOff.isChecked = false
        assertEquals(listOf(AppAlertSound.OFF to false), changes)
        // The countdown's switch was removed with the countdown itself.
        assertNull(s.root.findViewWithTag<View>("sound-switch-countdown"))
        assertFalse(s.root.findViewWithTag<View>("update-check-button").isHapticFeedbackEnabled)
    }

    @Test fun theDownloadScreenCannotBeClosedWhileBytesAreMoving() {
        val s = ui()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", 10L, 100L, 1_000L))
        val later = s.root.findViewWithTag<View>("update-progress-later")
        assertEquals(View.GONE, later.visibility)
        // Tapping the dim layer behind the card does nothing while the transfer runs.
        s.root.findViewById<View>(android.R.id.content)?.performClick()
        s.root.performClick()
        assertTrue(s.updateProgressShown())

        // Once it ends, the way out is back.
        s.showUpdateProgress(UpdateProgressUi.Ready("0.4.17"))
        assertEquals(View.VISIBLE, s.root.findViewWithTag<View>("update-progress-later").visibility)
    }

    @Test fun aHeldDownloadSaysSoInArabic() {
        val s = ui()
        s.showUpdateProgress(UpdateProgressUi.Downloading("0.4.17", 5L, 100L, 0L, waitingForNetwork = true))
        val detail = s.root.findViewWithTag<TextView>("update-progress-detail").text.toString()
        assertTrue(detail.contains("الشبكة قطعت"))
        assertTrue(detail.contains("من نفس المكان"))
    }

    @Test fun theSafetyScreenTakesOverFromAnOpenSheet() {
        val s = ui()
        s.showWhatsNew(release())
        assertTrue(s.whatsNewShown())
        s.render(UiState(dim = 1f, off = true, hasFace = true, closeness = 1f, danger = true), animate = false)
        assertFalse(s.sheetShown())
        assertTrue(s.safetyScreenVisible())
    }
}
