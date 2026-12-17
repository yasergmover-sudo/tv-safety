package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A lens covered in a lit room used to read as a dim room and slip through. It is caught now, and a
 * room that was never lit is reported as dark rather than as a covered lens.
 */
class BlindWatchCoveredRoomTest {

    @Test fun aLensCoveredInALitRoomIsCaught() {
        val b = BlindWatch()
        var t = 0L
        repeat(6) { b.update(0.55f, false, true, t); t += 40L }
        // The cover lets a little light in: 0.09 was read as an ordinary dim room by 0.4.19.
        repeat(12) { b.update(0.09f, false, true, t); t += 40L }
        val r = b.update(0.09f, false, true, t + 3_000L)
        assertEquals(BlindState.COVERED, r.state)
        assertTrue(r.speak)
    }

    @Test fun aRoomThatWasNeverLitReadsAsDarkNotCovered() {
        val b = BlindWatch()
        var t = 0L
        repeat(20) { b.update(0.07f, false, true, t); t += 40L }
        val r = b.update(0.07f, false, true, t + 3_000L)
        assertEquals(BlindState.DARK, r.state)
        assertFalse("a dark room is not announced as a covered lens", r.speak)
    }

    @Test fun pitchBlackIsStillTreatedAsCovered() {
        val b = BlindWatch()
        b.update(0.01f, false, true, 0L)
        val r = b.update(0.01f, false, true, 3_100L)
        assertEquals(BlindState.COVERED, r.state)
        assertTrue(r.speak)
    }

    @Test fun theLightGoingOutIsNotAPermanentVerdict() {
        val b = BlindWatch()
        var t = 0L
        repeat(6) { b.update(0.55f, false, true, t); t += 40L }
        repeat(12) { b.update(0.09f, false, true, t); t += 40L }
        assertEquals(BlindState.COVERED, b.update(0.09f, false, true, t + 3_000L).state)
        // The lights come back: the state clears at once and stays clear.
        var u = t + 3_100L
        repeat(6) { b.update(0.55f, false, true, u); u += 40L }
        assertEquals(BlindState.CLEAR, b.update(0.55f, false, true, u).state)
    }

    @Test fun aFaceStillProvesTheCameraCanSee() {
        val b = BlindWatch()
        b.update(0.01f, false, true, 0L)
        b.update(0.01f, false, true, 4_000L)
        assertEquals(BlindState.CLEAR, b.update(0.01f, true, true, 4_100L).state)
    }
}

/** Child mode: a face already inside the alert distance counts as a child, whatever the age estimate says. */
class ChildModeNearDistanceTest {
    private val alertFraction = ProximityController.faceFractionForDistance(ProximityController.DEFAULT_DISTANCE_CM)

    @Test fun aConfidentAdultInsideTheDistanceStillWarns() {
        val adultAtTheScreen = FaceObs(1, alertFraction * 1.02f, 0.02f)
        val picked = ModeSelector.pick(Mode.CHILD_ONLY, listOf(adultAtTheScreen), alertFraction)
        assertEquals(adultAtTheScreen.fraction, picked!!, 0f)

        val controller = ProximityController(ProximityController.DEFAULT_DISTANCE_CM)
        var t = 1_000L
        var last = DimState(0f, false, 0f)
        repeat(40) {
            last = controller.update(ModeSelector.pick(Mode.CHILD_ONLY, listOf(adultAtTheScreen), alertFraction), t)
            t += 100L
        }
        assertTrue("the trade: an adult this close gets the warning too", last.off)
    }

    @Test fun anAdultOutsideTheDistanceIsStillIgnoredInChildMode() {
        val adultAcrossTheRoom = FaceObs(1, 0.30f, 0.02f)
        assertNull(ModeSelector.pick(Mode.CHILD_ONLY, listOf(adultAcrossTheRoom), alertFraction))
    }

    @Test fun aChildIsStillPickedByTheModelAsBefore() {
        val child = FaceObs(2, 0.40f, 0.93f)
        assertEquals(0.40f, ModeSelector.pick(Mode.CHILD_ONLY, listOf(child), alertFraction)!!, 0f)
    }
}
