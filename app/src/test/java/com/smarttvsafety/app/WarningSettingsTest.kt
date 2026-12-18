package com.smarttvsafety.app

import android.provider.Settings
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The settings controls he asked for: his own sentence with a «جرّب» button, the plain notice when
 * the device has no Arabic voice, the danger screen's own switch, and the way a blocked install
 * goes straight to this app's own permission page.
 */
class WarningSettingsTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    /** The same placeholder video the other render tests use, so the artwork behind the panel is there. */
    private fun ui(): ScreenUi {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt()),
            )
        }
        return ScreenUi(ctx, fakeVideo)
    }

    @Test fun theFieldStartsWithHisDefaultSentence() {
        val s = ui()
        s.onSettingsToggle()
        val field = s.root.findViewWithTag<TextView>("warning-text-field")
        assertEquals("من فضلك ابتعد عن شاشه", field.text.toString())
        assertEquals(WarningText.DEFAULT, s.warningText())
    }

    @Test fun theTryButtonSaysWhatIsInTheFieldRightNow() {
        val s = ui()
        s.onSettingsToggle()
        val said = mutableListOf<String>()
        s.onWarningTextTry { said.add(it) }
        val field = s.root.findViewWithTag<TextView>("warning-text-field")
        field.text = "ابعد يا بطل"
        assertTrue(s.root.findViewWithTag<View>("warning-text-try").performClick())
        assertEquals(listOf("ابعد يا بطل"), said)
        // The button never vibrates and can take focus with a remote.
        assertFalse(s.root.findViewWithTag<View>("warning-text-try").isHapticFeedbackEnabled)
        assertTrue(s.root.findViewWithTag<View>("warning-text-try").isFocusable)
    }

    @Test fun finishingTheLineCommitsItOnce() {
        val s = ui()
        s.onSettingsToggle()
        val committed = mutableListOf<String>()
        s.onWarningTextCommitted { committed.add(it) }
        val field = s.warningField
        field.setText("اقعد بعيد")
        field.onEditorAction(EditorInfo.IME_ACTION_DONE)
        assertEquals(listOf("اقعد بعيد"), committed)
    }

    @Test fun closingTheSettingsSheetCommitsTheTypedSentence() {
        val s = ui()
        s.onSettingsToggle()
        val committed = mutableListOf<String>()
        s.onWarningTextCommitted { committed.add(it) }
        s.warningField.setText("اقعد بعيد عن الشاشة")
        // The sheet is still open, nothing saved yet.
        assertTrue(committed.isEmpty())
        s.onSettingsToggle()
        assertFalse(s.settingsShown())
        assertEquals(listOf("اقعد بعيد عن الشاشة"), committed)
    }

    @Test fun hidingTheControlsCommitsTheSentence() {
        val s = ui()
        s.onSettingsToggle()
        val committed = mutableListOf<String>()
        s.onWarningTextCommitted { committed.add(it) }
        s.warningField.requestFocus()
        s.warningField.setText("ابعد يا بطل")
        s.showControls(false)
        assertFalse(s.settingsShown())
        assertEquals("hiding the controls saves the line exactly once", listOf("ابعد يا بطل"), committed)
    }

    @Test fun tappingTheBackgroundCommitsTheSentence() {
        val s = ui()
        s.onSettingsToggle()
        val committed = mutableListOf<String>()
        s.onWarningTextCommitted { committed.add(it) }
        s.warningField.requestFocus()
        s.warningField.setText("اقعد بعيد")
        var tapped = false
        s.onTapBackground { tapped = true }
        assertTrue(s.root.performClick())
        assertTrue(tapped)
        assertEquals(listOf("اقعد بعيد"), committed)
    }

    @Test fun theSettingsSheetHasThreePagesWithWorkingTabsAndHelpButtons() {
        val s = ui()
        s.onSettingsToggle()
        assertEquals("updates", s.settingsPageShown())
        val tabs = listOf("updates", "protection", "media")
        val titles = listOf("التحديثات", "الحماية", "الصوت والفيديو")
        tabs.forEachIndexed { i, key ->
            val tab = s.root.findViewWithTag<TextView>("settings-tab-$key")
            assertEquals(titles[i], tab.text.toString())
            assertTrue("tab $key must be reachable by remote", tab.isFocusable)
            assertTrue(tab.minHeight >= 48 * s.root.resources.displayMetrics.density)
        }
        // Only the selected page is drawn, and the tab says so to a screen reader.
        assertEquals(View.VISIBLE, s.root.findViewWithTag<View>("settings-page-updates").visibility)
        assertEquals(View.GONE, s.root.findViewWithTag<View>("settings-page-protection").visibility)
        assertTrue(s.root.findViewWithTag<TextView>("settings-tab-updates").contentDescription.contains("الصفحة الحالية"))
        assertFalse(s.root.findViewWithTag<TextView>("settings-tab-protection").contentDescription.contains("الصفحة الحالية"))

        s.root.findViewWithTag<View>("settings-tab-protection").performClick()
        assertEquals("protection", s.settingsPageShown())
        assertEquals(View.VISIBLE, s.root.findViewWithTag<View>("settings-page-protection").visibility)
        assertEquals(View.GONE, s.root.findViewWithTag<View>("settings-page-updates").visibility)

        s.root.findViewWithTag<View>("settings-tab-media").performClick()
        assertEquals("media", s.settingsPageShown())
        assertEquals(View.VISIBLE, s.root.findViewWithTag<View>("settings-page-media").visibility)

        // Long explanations stay folded behind «؟» and open as two tidy lines on demand.
        val media = s.root.findViewWithTag<android.view.ViewGroup>("settings-page-media")
        val help = (0 until media.childCount).map { media.getChildAt(it) }.first { it.tag == "setting-help" } as TextView
        val note = (0 until media.childCount).map { media.getChildAt(it) }.first { it.tag == "setting-note" } as TextView
        assertEquals("؟", help.text.toString())
        assertEquals(View.GONE, note.visibility)
        assertEquals(2, note.maxLines)
        assertEquals(TextUtils.TruncateAt.END, note.ellipsize)
        help.performClick()
        assertEquals(View.VISIBLE, note.visibility)
        assertTrue(help.contentDescription.contains("اقفل الشرح"))
        help.performClick()
        assertEquals(View.GONE, note.visibility)
    }

    @Test fun aDeviceWithoutAnArabicVoiceSaysSoPlainlyAndPointsAtTheRecording() {
        val s = ui()
        s.onSettingsToggle()
        val status = s.root.findViewWithTag<TextView>("warning-text-status")
        // Nothing is claimed while the engine starts, and nothing when it works.
        s.setSpeechVoice(SpeechVoice.CHECKING)
        assertFalse(s.speechVoiceShown())
        s.setSpeechVoice(SpeechVoice.ARABIC)
        assertFalse(s.speechVoiceShown())

        s.setSpeechVoice(SpeechVoice.NO_ARABIC)
        assertTrue(s.speechVoiceShown())
        assertEquals(View.VISIBLE, status.visibility)
        assertTrue(status.text.toString().contains("مفيش صوت عربي"))
        assertTrue("the fallback must be named", status.text.toString().contains("المسجّل"))
    }

    @Test fun theDangerScreenHasItsOwnSwitch() {
        val s = ui()
        s.onSettingsToggle()
        val toggle = s.root.findViewWithTag<android.widget.Switch>("danger-screen-switch")
        assertTrue(s.dangerScreenEnabled())
        assertTrue(toggle.isChecked)
        assertFalse(toggle.isHapticFeedbackEnabled)

        val changes = mutableListOf<Boolean>()
        s.onDangerScreenToggle { changes.add(it) }
        toggle.isChecked = false
        assertEquals(listOf(false), changes)
        assertFalse(s.dangerScreenEnabled())

        // And it can be put back on without touching the voice or the mode.
        s.setDangerScreenEnabled(true)
        assertTrue(s.dangerScreenEnabled())
        assertTrue(toggle.isChecked)
    }

    @Test fun aBlockedInstallGoesToThisAppsOwnPageFirst() {
        val candidates = Updater.unknownSourcesIntents("com.yasser.tvdim")
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, candidates[0].action)
        assertEquals("package:com.yasser.tvdim", candidates[0].data.toString())
        // The generic list is only the fallback, never the first stop.
        assertEquals(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, candidates[1].action)
        assertNull(candidates[1].data)

        // A device that has the per-app page opens it.
        assertEquals(candidates[0], Updater.firstAvailable(candidates) { true })
        // A device that has no page for the app falls back instead of leaving him hunting.
        assertEquals(candidates[1], Updater.firstAvailable(candidates) { it !== candidates[0] })
        // Nothing resolves: the caller is told, and can say so on screen.
        assertNull(Updater.firstAvailable(candidates) { false })
    }

    @Test fun warningTextSettings() {
        val s = ui()
        s.setMode(Mode.ALL)
        s.setProximityAlertSettings(ProximityAlertSettings())
        s.setAppSoundSettings(AppSoundSettings())
        s.setWarningText(WarningText.DEFAULT)
        s.setDangerScreenEnabled(true)
        s.render(UiState(), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "warning-heading"))
        assertEquals("media", s.settingsPageShown())
    }

    @Test fun warningTextSettingsWithoutAnArabicVoice() {
        val s = ui()
        s.setMode(Mode.ALL)
        s.setProximityAlertSettings(ProximityAlertSettings())
        s.setAppSoundSettings(AppSoundSettings())
        s.setSpeechVoice(SpeechVoice.NO_ARABIC)
        s.render(UiState(), animate = false)
        s.onSettingsToggle()
        paparazzi.snapshot(layoutScrolled(s, "warning-heading"))
        assertEquals("media", s.settingsPageShown())
    }

    /** Paparazzi lays out during the snapshot, so the list is laid out here first and then scrolled. */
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

    @Test fun theNewRowDoesNotVibrate() {
        val s = ui()
        s.onSettingsToggle()
        assertFalse(s.root.findViewWithTag<View>("warning-text-field").isHapticFeedbackEnabled)
        assertFalse(s.root.findViewWithTag<View>("danger-screen-row").isHapticFeedbackEnabled)
    }
}
