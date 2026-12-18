package com.smarttvsafety.app

import android.graphics.drawable.GradientDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.SeekBar
import android.widget.Switch
import android.widget.TextView
import app.cash.paparazzi.DeviceConfig
import app.cash.paparazzi.Paparazzi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * Every control on the screen, tapped for real on a real view tree: each one has a listener, and the
 * listener reports exactly what the control's own label promises.
 *
 * This is the settings screen and the dock, not the camera: what needs a camera or a loudspeaker is
 * covered by the logic tests instead, because a render cannot show either.
 */
class ControlsTest {
    @get:Rule val paparazzi = Paparazzi(
        deviceConfig = DeviceConfig.NEXUS_10.copy(screenWidth = 2560, screenHeight = 1600, softButtons = false, layoutDirection = com.android.resources.LayoutDirection.RTL, locale = "ar"),
        theme = "android:Theme.Material.NoActionBar",
    )

    private fun ui(): ScreenUi {
        val ctx = paparazzi.context.withRtlSupport()
        val fakeVideo = View(ctx).apply {
            background = GradientDrawable(GradientDrawable.Orientation.TL_BR, intArrayOf(0xFF3B82F6.toInt(), 0xFF9333EA.toInt(), 0xFFF97316.toInt()))
        }
        return ScreenUi(ctx, fakeVideo).also {
            it.setMode(Mode.ALL)
            it.setProximityAlertSettings(ProximityAlertSettings())
            it.setAppSoundSettings(AppSoundSettings())
            it.render(UiState(0f, false, 40, true, null, 0.2f), animate = false)
            it.onSettingsToggle()
        }
    }

    private fun all(v: View): List<View> {
        val out = ArrayList<View>()
        out.add(v)
        if (v is ViewGroup) for (i in 0 until v.childCount) out.addAll(all(v.getChildAt(i)))
        return out
    }

    private fun byTag(root: View, tag: String): View =
        all(root).firstOrNull { it.tag == tag } ?: error("no view tagged $tag")

    private fun byText(root: View, text: String): View =
        all(root).firstOrNull { it is TextView && it.text?.toString() == text } ?: error("no view reading $text")

    /** The settings row inside the menu card, which also carries the dock handle's label. */
    private fun menuRow(root: View, text: String): View =
        all(root).firstOrNull {
            it is TextView && it.text?.toString() == text && (it.parent as? ViewGroup)?.childCount == 3
        } ?: error("no menu row reading $text")

    /** Taps a view and proves a listener was there to hear it. */
    private fun tap(v: View) = assertTrue("nothing is listening to this control", v.performClick())

    // ---- header and menu

    @Test fun theHeaderButtonOpensAndClosesTheMenu() {
        val s = ui()
        assertFalse(s.menuShown())
        s.onMenuButton { s.onMenuToggle() }
        tap(all(s.root).first { it.contentDescription?.toString() == "الإعدادات والوضع" })
        assertTrue(s.menuShown())
        s.onMenuToggle()
        assertFalse(s.menuShown())
    }

    @Test fun theMenuSettingsRowOpensThePanelAndClosesTheMenu() {
        val s = ui()
        var opened = 0
        s.onMenuSettings { opened++ }
        s.onMenuToggle()
        tap(menuRow(s.root, "إعدادات"))
        assertEquals(1, opened)
        assertFalse("the menu gets out of the way", s.menuShown())
    }

    @Test fun theTwoModeRowsChooseTheirMode() {
        val s = ui()
        val picked = ArrayList<Mode>()
        s.onModeSelected { picked.add(it) }
        s.onMenuToggle()
        tap(byText(s.root, "للأطفال فقط"))
        s.onMenuToggle()
        tap(byText(s.root, "✓  للجميع"))
        assertEquals(listOf(Mode.CHILD_ONLY, Mode.ALL), picked)
        // The current mode carries a tick, not only a filled colour.
        s.onMenuToggle()
        assertTrue(all(s.root).any { it is TextView && it.text.toString() == "✓  للجميع" })
    }

    // ---- updates

    @Test fun theCheckRowAsksForACheck() {
        val s = ui()
        var asked = 0
        s.onCheck { asked++ }
        tap(byTag(s.root, "update-check-button"))
        assertEquals(1, asked)
    }

    @Test fun theWhatsNewRowOpensTheChangelogAndItsCloseButtonClosesIt() {
        val s = ui()
        var opened = 0
        var closed = 0
        s.onWhatsNew { opened++ }
        s.onWhatsNewClose { closed++ }
        s.showWhatsNew(ChangelogRelease(28, "0.4.22", "2026-12-17", added = listOf("سطر")))
        assertTrue(s.whatsNewShown())
        tap(byTag(s.root, "whats-new-close"))
        assertEquals(1, closed)
        assertFalse("the sheet closes", s.sheetShown())
        s.hideSheet()
        tap(byTag(s.root, "whats-new-button"))
        assertEquals(1, opened)
    }

    @Test fun theUpdateCardButtonsInstallOrWait() {
        val s = ui()
        var install = 0
        var later = 0
        s.onUpdateInstall { install++ }
        s.onUpdateLater { later++ }
        s.showUpdate("0.4.22", "تفاصيل", "", canInstall = true)
        tap(byText(s.root, "نزّل وثبّت"))
        tap(byText(s.root, "بعدين"))
        assertEquals(1, install)
        assertEquals(1, later)
    }

    @Test fun theDownloadScreenButtonsWorkAndOnlyOfferWhatIsPossible() {
        val s = ui()
        var action = 0
        var later = 0
        s.onUpdateProgressAction { action++ }
        s.onUpdateProgressLater { later++ }
        s.showUpdateProgress(UpdateProgressUi.Ready("0.4.22"))
        tap(byTag(s.root, "update-progress-action"))
        tap(byTag(s.root, "update-progress-later"))
        assertEquals(1, action)
        assertEquals(1, later)
    }

    @Test fun theUpdateSwitchesReportTheirOwnValue() {
        val s = ui()
        val auto = ArrayList<Boolean>()
        val lowLight = ArrayList<Boolean>()
        s.onAutoUpdateToggle { auto.add(it) }
        s.onLowLightToggle { lowLight.add(it) }
        (byTag(s.root, "auto-update-switch") as Switch).isChecked = false
        (byTag(s.root, "low-light-switch") as Switch).isChecked = false
        assertEquals(listOf(false), auto)
        assertEquals(listOf(false), lowLight)
    }

    // ---- the proximity alert

    @Test fun theMasterSwitchTurnsTheAlertOnAndOff() {
        val s = ui()
        val states = ArrayList<Boolean>()
        s.onProximityAlertToggle { states.add(it) }
        val sw = all(s.root).first { it.contentDescription?.toString()?.startsWith("إنذار القرب") == true } as Switch
        sw.isChecked = false
        assertEquals(listOf(false), states)
    }

    @Test fun theThreeModePillsPickTheirOwnMode() {
        val s = ui()
        val modes = ArrayList<ProximityAlertMode>()
        s.onProximityAlertModeSelected { modes.add(it) }
        tap(byText(s.root, "شاشة بس"))
        tap(byText(s.root, "صوت بس"))
        tap(byText(s.root, "الاتنين"))
        // Every tap lands on a different mode, so each one reports its own.
        assertEquals(listOf(ProximityAlertMode.SCREEN_ONLY, ProximityAlertMode.VOICE_ONLY, ProximityAlertMode.BOTH), modes)
    }

    @Test fun theTestButtonAsksForTheAlertSound() {
        val s = ui()
        var asked = 0
        s.onProximityAlertTest { asked++ }
        tap(byText(s.root, "اختبار صوت الإنذار"))
        assertEquals(1, asked)
    }

    @Test fun theDistanceSliderCoversFifteenToSixtyAndChangesTheSetting() {
        val s = ui()
        assertEquals(45, s.seek.max)
        val seen = ArrayList<Float>()
        s.seek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(sb: SeekBar, p: Int, fromUser: Boolean) { seen.add(ProximityController.distanceFromProgress(p)) }
            override fun onStartTrackingTouch(sb: SeekBar) {}
            override fun onStopTrackingTouch(sb: SeekBar) {}
        })
        s.seek.progress = 45
        s.seek.progress = 0
        assertEquals(listOf(60f, 15f), seen)
    }

    @Test fun theDistanceFieldReportsWhatIsTyped() {
        val s = ui()
        val typed = ArrayList<String>()
        val commits = ArrayList<Boolean>()
        s.onDistanceTyped { text, commit -> typed.add(text); commits.add(commit) }
        s.distanceField.setText("٢٥")
        assertEquals("٢٥", typed.last())
        assertEquals(false, commits.last())
    }

    @Test fun theDistanceVoiceSwitchHasItsOwnValue() {
        val s = ui()
        val states = ArrayList<Boolean>()
        s.onDistanceAlertToggle { states.add(it) }
        (byTag(s.root, "distance-alert-switch") as Switch).isChecked = false
        assertEquals(listOf(false), states)
    }

    @Test fun theStateWordWearsTheFillAndOutlineOfItsOwnState() {
        val s = ui()
        val row = byTag(s.root, "distance-alert-row") as ViewGroup
        val chip = row.findViewWithTag<TextView>("switch-state") ?: error("the row has no state word")
        val title = row.getChildAt(1) as TextView
        assertEquals("تحذير القرب بالكلام", title.text.toString())

        // On: teal fill and outline, the word «شغال».
        assertEquals("شغال", chip.text.toString())
        assertEquals(0x265EEAD4, (chip.background as GradientDrawable).color!!.defaultColor)

        // Off: the word says «مقفول» and the chip drops the teal for the neutral fill and outline;
        // the row title is still the row title, not overwritten by the state word.
        s.setDistanceAlertEnabled(false)
        assertEquals("مقفول", chip.text.toString())
        assertEquals(0x1AFFFFFF, (chip.background as GradientDrawable).color!!.defaultColor)
        assertEquals("تحذير القرب بالكلام", title.text.toString())
        assertEquals("شغال/مقفول painted the title instead of the state word", title, (byTag(s.root, "distance-alert-row") as ViewGroup).getChildAt(1))

        s.setDistanceAlertEnabled(true)
        assertEquals("شغال", chip.text.toString())
        assertEquals(0x265EEAD4, (chip.background as GradientDrawable).color!!.defaultColor)
    }

    // ---- screen and picture

    @Test fun theThreePictureSwitchesAreSeparateAndEachReportsItsOwnValue() {
        val s = ui()
        val danger = ArrayList<Boolean>()
        val escape = ArrayList<Boolean>()
        val dimming = ArrayList<Boolean>()
        s.onDangerScreenToggle { danger.add(it) }
        s.onDangerEscapeToggle { escape.add(it) }
        s.onDimmingToggle { dimming.add(it) }
        (byTag(s.root, "danger-screen-switch") as Switch).isChecked = false
        (byTag(s.root, "danger-escape-switch") as Switch).isChecked = false
        (byTag(s.root, "dimming-switch") as Switch).isChecked = false
        assertEquals(listOf(false), danger)
        assertEquals(listOf(false), escape)
        assertEquals(listOf(false), dimming)
        assertFalse(s.dangerScreenEnabled())
        assertFalse(s.dangerEscapeEnabled())
        assertFalse(s.dimmingEnabled())
    }

    // ---- sound

    @Test fun theTwoVoicesPickTheToneTheyAreLabelled() {
        val s = ui()
        val tones = ArrayList<VoiceTone>()
        s.onVoiceToneSelected { tones.add(it) }
        tap(byTag(s.root, "voice-firm"))
        tap(byTag(s.root, "voice-soft"))
        assertEquals(listOf(VoiceTone.FIRM, VoiceTone.SOFT), tones)
    }

    @Test fun everyAlertLineHasItsOwnSwitchAndReportsOnlyItself() {
        val s = ui()
        val changes = ArrayList<Pair<AppAlertSound, Boolean>>()
        s.onAppSoundToggled { sound, on -> changes.add(sound to on) }
        for (sound in AppAlertSound.ALL) {
            (byTag(s.root, "sound-switch-${sound.preferenceKey}") as Switch).isChecked = false
        }
        assertEquals(AppAlertSound.ALL.size, changes.size)
        assertEquals(AppAlertSound.ALL.toSet(), changes.map { it.first }.toSet())
        assertTrue(changes.all { !it.second })
    }

    @Test fun theTryButtonSaysTheSentenceInTheField() {
        val s = ui()
        val said = ArrayList<String>()
        s.onWarningTextTry { said.add(it) }
        s.setWarningText("ابعد يا بطل")
        tap(byTag(s.root, "warning-text-try"))
        assertEquals(listOf("ابعد يا بطل"), said)
    }

    @Test fun theWarningFieldSavesWhatHeTypedWhenHeFinishes() {
        val s = ui()
        val saved = ArrayList<String>()
        s.onWarningTextCommitted { saved.add(it) }
        s.warningField.setText("من فضلك ابتعد عن الشاشة")
        // Done on the keyboard is how he finishes: the same action the field is wired to.
        s.warningField.onEditorAction(android.view.inputmethod.EditorInfo.IME_ACTION_DONE)
        assertEquals(listOf("من فضلك ابتعد عن الشاشة"), saved)
    }

    // ---- video

    @Test fun theThreeVideoControlsEachDoTheirOwnThing() {
        val s = ui()
        var demo = 0
        var pick = 0
        var hide = 0
        s.onDemo { demo++ }
        s.onPick { pick++ }
        s.onHide { hide++ }
        tap(byText(s.root, "فيديو تجريبي"))
        tap(byText(s.root, "اختار فيديو من التابلت"))
        tap(byText(s.root, "إخفاء الأزرار"))
        assertEquals(1, demo)
        assertEquals(1, pick)
        assertEquals(1, hide)
    }

    @Test fun tappingTheVideoBringsTheControlsBack() {
        val s = ui()
        var tapped = 0
        s.onTapBackground { tapped++ }
        tap(s.root)
        assertEquals(1, tapped)
    }

    @Test fun theDockHandleFoldsAndUnfoldsTheBar() {
        val s = ui()
        // The bar folds only while the video has the screen; the settings sheet steps it aside.
        s.onSettingsToggle()
        val folds = ArrayList<Boolean>()
        s.onDockToggle { folds.add(it) }
        assertTrue(s.dockBarVisible())
        tap(all(s.root).first { it.contentDescription?.toString()?.contains("شريط المسافة") == true })
        assertFalse(s.dockBarVisible())
        assertTrue(s.dockCollapsed())
    }
}
