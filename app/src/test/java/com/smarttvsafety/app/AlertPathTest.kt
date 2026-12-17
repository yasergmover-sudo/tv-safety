package com.smarttvsafety.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The path from one detected face to the screen and the voice, frame by frame. A render shows that the
 * triangle exists; this shows that the trigger actually reaches it at the distance he set.
 */
class AlertPathTest {

    private fun frames(cm: Float, distance: Float, count: Int = 40): DimState {
        val c = ProximityController(distance)
        var t = 1000L
        var st = DimState(0f, false, 0f)
        repeat(count) {
            st = c.update(ProximityController.faceFractionForDistance(cm), t)
            t += 100
        }
        return st
    }

    @Test fun anAdultWalkingInAtFifteenCentimetresGetsBothTheVoiceAndTheTriangle() {
        val c = ProximityController(15f)
        // 40 cm: nothing.
        val far = frames(40f, 15f)
        assertFalse(far.off)
        assertTrue(c.closeness(far.smoothed) < MainActivity.PROXIMITY_WARNING_THRESHOLD)
        // 20 cm: the spoken line starts, the picture is only dimmed.
        val talking = frames(20f, 15f)
        assertTrue(c.closeness(talking.smoothed) >= MainActivity.PROXIMITY_WARNING_THRESHOLD)
        assertFalse(talking.off)
        // 15 cm: the danger screen closes the picture.
        val near = frames(15f, 15f)
        assertTrue(near.off)
    }

    @Test fun aChildWhoFillsTheFrameIsTreatedAsVeryCloseNotAsHalfTheFrame() {
        // The detector reports a box across the whole frame when the face is cut off by the edge.
        val c = ProximityController(15f)
        var t = 1000L
        var st = DimState(0f, false, 0f)
        repeat(40) { st = c.update(1f, t); t += 100 }
        assertTrue(st.off)
        // Half the frame is a face at about 23 cm, which must not be reported as at the screen.
        val half = frames(23f, 15f)
        assertFalse(half.off)
    }

    @Test fun aCloseChildWhoDisappearsFromTheDetectorStaysProtected() {
        val c = ProximityController(15f)
        var t = 1000L
        var st = DimState(0f, false, 0f)
        repeat(40) { st = c.update(ProximityController.faceFractionForDistance(14f), t); t += 100 }
        assertTrue(st.off)
        // The face is lost (cut off, too close to focus): the old code dropped the alert after two
        // seconds. It now holds for eight, which is the whole point of the fix.
        repeat(60) { st = c.update(null, t); t += 100 }
        assertTrue(st.off)
    }
}
