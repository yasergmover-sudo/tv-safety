package com.smarttvsafety.app

import android.content.Context
import android.content.Intent
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * The part of the sound stack that only a real Android system can answer: a real SoundPool, a real
 * TextToSpeech engine, and the real Activity lifecycle going to the background and back.
 *
 * Runs on the Android 8.0 emulator the release workflow already boots. What it cannot answer - the
 * camera distance estimate and a real device's Arabic voice - is listed in the report as device-only.
 */
@RunWith(AndroidJUnit4::class)
class SoundStackInstrumentedTest {

    private val ctx: Context get() = ApplicationProvider.getApplicationContext()
    private val players = ArrayList<WarningPlayer>()
    private val speeches = ArrayList<SpokenWarning>()

    @After fun releaseEverything() {
        for (p in players) p.release()
        for (s in speeches) s.release()
    }

    private fun player(ducked: (Boolean) -> Unit = {}): WarningPlayer =
        WarningPlayer(ctx, ducked).also { players.add(it) }

    private fun speech(onSpeaking: (Boolean) -> Unit = {}): SpokenWarning =
        SpokenWarning(ctx, onSpeaking).also { speeches.add(it) }

    @Test fun aRealClipStartsAndStoppingItFreesTheVoiceAtOnce() {
        val ducks = ArrayList<Boolean>()
        val p = player { ducks.add(it) }
        assertFalse("a fresh player is idle", p.isBusy)
        assertTrue("the fallback clip was accepted", p.playProximityAlert(preview = true))
        assertTrue("and it is playing", p.isBusy)
        p.stop()
        assertFalse("stopping frees the voice at once", p.isBusy)
        assertTrue("the picture gets its volume back", ducks.isNotEmpty() && !ducks.last())
    }

    @Test fun proximityFallbackUsesTheSelectedCalmVoiceOnTheRealSoundPool() {
        val p = player()
        p.style = VoiceStyle.SERIOUS
        assertTrue(p.playProximityAlert())
        // It either plays now or finishes loading and plays: both are a working alert, never silence.
        var seen = false
        for (i in 0 until 60) {
            if (p.isProximityPlaying) { seen = true; break }
            Thread.sleep(100)
        }
        assertTrue("the alert actually played on the device", seen)
        p.stopProximityAlert()
        assertFalse(p.isProximityPlaying)
    }

    @Test fun theSpeechEngineSettlesOnADefiniteAnswerInsteadOfCheckingForEver() {
        val latch = CountDownLatch(1)
        val answer = AtomicReference(SpeechVoice.CHECKING)
        val s = speech()
        s.start { v -> answer.set(v); latch.countDown() }
        assertTrue("the engine answered", latch.await(30, TimeUnit.SECONDS))
        // ARABIC when the image has an Arabic voice, NO_ARABIC when it has none: both are answers,
        // and the recorded warning covers the second case.
        assertNotEquals(SpeechVoice.CHECKING, answer.get())
        assertFalse("nothing is speaking before it is asked to", s.isSpeaking)
    }

    @Test fun theAppGoesToTheBackgroundAndComesBackWithNothingStillTalking() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            var original: MainActivity? = null
            scenario.onActivity { activity ->
                original = activity
                val p = field(activity, "player") as WarningPlayer?
                assertNotNull("the player is wired to the running activity", p)
                val player = p!!
                assertTrue("the fallback clip is accepted by the real SoundPool",
                    player.playProximityAlert(preview = true))
                assertTrue("the clip is actually playing before HOME", player.isBusy)
                assertFalse("a preview clip is not the proximity alert", player.isProximityPlaying)
            }
            // Exercise the actual Android HOME/background path instead of synthesizing lifecycle
            // states with ActivityScenario.moveToState(CREATED), which leaves API 26 activities
            // stopped and does not model a user returning from the launcher.
            val instrumentation = InstrumentationRegistry.getInstrumentation()
            assertTrue(
                "the launcher accepts HOME",
                instrumentation.uiAutomation.performGlobalAction(
                    android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME
                ),
            )
            var stopped = false
            val stopDeadline = System.currentTimeMillis() + 12_000
            while (!stopped && System.currentTimeMillis() < stopDeadline) {
                scenario.onActivity { activity ->
                    stopped = !activity.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)
                }
                if (!stopped) Thread.sleep(100)
            }
            assertTrue("the activity really entered the background", stopped)
            // onPause has run once the lifecycle is below STARTED, so the app has had its chance
            // to stop playback and speech before these assertions sample the real players.
            scenario.onActivity { activity ->
                val p = field(activity, "player") as WarningPlayer?
                assertNotNull("the player is still wired after the app leaves the screen", p)
                val player = p!!
                assertFalse("nothing keeps playing after the app leaves the screen", player.isBusy)
                assertFalse("no proximity alert keeps ringing after the app leaves the screen",
                    player.isProximityPlaying)
                val s = field(activity, "spokenWarning") as SpokenWarning?
                assertNotNull("the speech wrapper is still wired after the app leaves the screen", s)
                assertFalse("nothing keeps speaking after the app leaves the screen", s!!.isSpeaking)
            }

            // Bring the existing task back from the launcher, preserving the original Activity.
            // Called on the activity itself and without NEW_TASK: on API 26 that routes to
            // setTaskFromSourceRecord, which moves this task to the front, finds the running
            // MainActivity by component and resumes that same instance (REORDER_TO_FRONT).
            // The launch intent keeps the same action/category/component shape so ActivityScenario
            // keeps tracking the original instance and can close it cleanly.
            scenario.onActivity { activity ->
                activity.startActivity(
                    Intent(Intent.ACTION_MAIN)
                        .addCategory(Intent.CATEGORY_LAUNCHER)
                        .setClass(activity, MainActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT)
                )
            }
            var resumed = false
            val resumeDeadline = System.currentTimeMillis() + 12_000
            while (!resumed && System.currentTimeMillis() < resumeDeadline) {
                scenario.onActivity { activity ->
                    resumed = activity.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
                }
                if (!resumed) Thread.sleep(100)
            }
            assertTrue("the original activity returns to the foreground", resumed)
            scenario.onActivity { activity ->
                assertNotNull("the original activity was captured before HOME", original)
                assertSame("the same activity instance returns, not a recreated one", original, activity)
                val p = field(activity, "player") as WarningPlayer?
                assertNotNull("the player is still wired after returning to the foreground", p)
                val player = p!!
                assertFalse("coming back does not restart the warning", player.isBusy)
                assertFalse("coming back does not restart the proximity alert", player.isProximityPlaying)
                val s = field(activity, "spokenWarning") as SpokenWarning?
                assertNotNull("the speech wrapper is still wired after returning to the foreground", s)
                assertFalse("coming back does not restart the speech", s!!.isSpeaking)
            }
        }
    }

    @Test fun videoPlaybackPositionSurvivesActivityRecreation() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            var duration = 0
            val prepareDeadline = System.currentTimeMillis() + 12_000
            while (duration <= 1_000 && System.currentTimeMillis() < prepareDeadline) {
                scenario.onActivity { activity ->
                    duration = (field(activity, "video") as android.widget.VideoView).duration
                }
                if (duration <= 1_000) Thread.sleep(100)
            }
            assertTrue("the bundled demo video is prepared", duration > 1_000)

            val targetPosition = minOf(5_000, duration / 2)
            scenario.onActivity { activity ->
                (field(activity, "video") as android.widget.VideoView).seekTo(targetPosition)
            }

            var seekReached = false
            val seekDeadline = System.currentTimeMillis() + 8_000
            while (!seekReached && System.currentTimeMillis() < seekDeadline) {
                scenario.onActivity { activity ->
                    val video = field(activity, "video") as android.widget.VideoView
                    seekReached = video.currentPosition >= targetPosition - 300
                }
                if (!seekReached) Thread.sleep(100)
            }
            assertTrue("the player reaches the requested position before recreation", seekReached)

            scenario.recreate()
            var restoredPosition = 0
            var resumed = false
            val restoreDeadline = System.currentTimeMillis() + 15_000
            while ((!resumed || restoredPosition < targetPosition - 500) &&
                System.currentTimeMillis() < restoreDeadline
            ) {
                scenario.onActivity { activity ->
                    val video = field(activity, "video") as android.widget.VideoView
                    restoredPosition = video.currentPosition
                    resumed = video.isPlaying
                }
                if (!resumed || restoredPosition < targetPosition - 500) Thread.sleep(150)
            }
            assertTrue("video playback resumes after Activity recreation", resumed)
            assertTrue(
                "the restored playback position is retained (target=$targetPosition, actual=$restoredPosition)",
                restoredPosition >= targetPosition - 500,
            )
        }
    }

    @Test fun everyScreenInTheAppOpensWithoutCrashing() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.moveToState(Lifecycle.State.RESUMED)
            scenario.onActivity { activity ->
                val ui = field(activity, "ui") as ScreenUi
                ui.onSettingsToggle()
                assertTrue("the settings sheet opens", ui.settingsShown())
                ui.onSettingsToggle()
                assertFalse("and closes again", ui.settingsShown())
                ui.showUpdateProgress(UpdateProgressUi.Ready("0.4.22"))
                assertTrue("the download screen opens", ui.updateProgressShown())
                ui.hideSheet()
                assertFalse(ui.sheetShown())
            }
        }
    }

    /** Reads a private field of the running activity, so the test looks at the real objects. */
    private fun field(activity: MainActivity, name: String): Any? {
        val f = MainActivity::class.java.getDeclaredField(name)
        f.isAccessible = true
        return f.get(activity)
    }
}
