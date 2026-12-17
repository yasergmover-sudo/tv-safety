package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules that keep two lines from talking over each other: one voice at a time, the more important
 * line takes over, nothing is queued, and a line about something that already ended is dropped.
 */
class LineArbiterTest {

    @Test fun anythingMaySpeakWhenNothingIsSpeaking() {
        for (kind in LineKind.values()) assertTrue(kind.name, LineArbiter().mayStart(kind))
    }

    @Test fun aQuieterLineNeverCutsTheOneSpeaking() {
        val a = LineArbiter()
        a.started(LineKind.PROXIMITY)
        // The praise line and the «جرّب» button wait for their turn; they never talk over the alert.
        assertFalse(a.mayStart(LineKind.COURTESY))
        assertFalse(a.mayStart(LineKind.DISTANCE))
        // The same urgency does not interrupt either: the sentence in progress finishes.
        assertFalse(a.mayStart(LineKind.PROXIMITY))
    }

    @Test fun aMoreImportantLineTakesOverImmediately() {
        val a = LineArbiter()
        a.started(LineKind.COURTESY)
        assertTrue("the screen closing matters more than a word of praise", a.mayStart(LineKind.SCREEN_OFF))
        a.started(LineKind.SCREEN_OFF)
        assertTrue("a covered camera is said at once, whatever is talking", a.mayStart(LineKind.BLIND))
    }

    @Test fun theUrgencyOrderIsTheOneTheSettingsPromise() {
        assertTrue(LineKind.BLIND.urgency > LineKind.SCREEN_OFF.urgency)
        assertTrue(LineKind.SCREEN_OFF.urgency > LineKind.PROXIMITY.urgency)
        assertTrue(LineKind.PROXIMITY.urgency > LineKind.COURTESY.urgency)
        assertEquals(LineKind.PROXIMITY.urgency, LineKind.DISTANCE.urgency)
        assertEquals(LineKind.values().size, LineKind.values().map { it.tag }.toSet().size)
    }

    @Test fun aLateCallbackCannotClearANewerLine() {
        val a = LineArbiter()
        a.started(LineKind.PROXIMITY)
        a.started(LineKind.BLIND)
        // The proximity utterance reports it ended after the blind line already took over.
        a.finished(LineKind.PROXIMITY)
        assertEquals(LineKind.BLIND, a.speaking)
        a.finished(LineKind.BLIND)
        assertNull(a.speaking)
        assertFalse(a.busy)
    }

    @Test fun stoppingDistanceAlertsDoesNotClearTheIndependentCameraWarning() {
        val a = LineArbiter()
        a.started(LineKind.BLIND)
        a.finished(LineKind.DISTANCE)
        a.finished(LineKind.PROXIMITY)
        assertEquals(LineKind.BLIND, a.speaking)
        assertTrue(a.busy)
    }

    @Test fun finishingWithoutAKindClearsWhateverIsSpeaking() {
        val a = LineArbiter()
        a.started(LineKind.SCREEN_OFF)
        a.finished()
        assertNull(a.speaking)
    }

    @Test fun resetSilencesTheArbiterForTheNextEpisode() {
        val a = LineArbiter()
        a.started(LineKind.BLIND)
        a.reset()
        assertFalse(a.busy)
        assertTrue(a.mayStart(LineKind.COURTESY))
    }

    @Test fun theVideoComesBackOnlyWhenEveryVoiceHasStopped() {
        val d = DuckMixer()
        assertFalse(d.ducked)
        d.setRecording(true)
        assertTrue(d.ducked)
        // The device's voice stops while a recording still plays: the picture must stay quiet.
        d.setSpeech(true)
        d.setRecording(false)
        assertTrue(d.ducked)
        d.setSpeech(false)
        assertFalse(d.ducked)
    }

    @Test fun resettingTheMixerBringsTheVolumeBackOnce() {
        val d = DuckMixer()
        d.setRecording(true); d.setSpeech(true)
        d.reset()
        assertFalse(d.ducked)
    }
}

/** A result delivered after the screen is gone is dropped, not thrown. */
class DroppingExecutorTest {
    @Test fun workRunsWhileThePoolIsOpen() {
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        val e = DroppingExecutor(pool)
        val latch = java.util.concurrent.CountDownLatch(1)
        e.execute { latch.countDown() }
        assertTrue("the work ran", latch.await(5, java.util.concurrent.TimeUnit.SECONDS))
        pool.shutdown()
    }

    @Test fun workArrivingAfterShutdownIsDroppedInsteadOfThrown() {
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        val e = DroppingExecutor(pool)
        pool.shutdown()
        var ran = false
        e.execute { ran = true }   // must not throw
        assertFalse("nothing ran after the pool was gone", ran)
        assertEquals(1, e.dropped)
    }

    @Test fun manyLateResultsAreAllDropped() {
        val pool = java.util.concurrent.Executors.newSingleThreadExecutor()
        val e = DroppingExecutor(pool)
        pool.shutdown()
        repeat(50) { e.execute { } }
        assertEquals(50, e.dropped)
    }
}
