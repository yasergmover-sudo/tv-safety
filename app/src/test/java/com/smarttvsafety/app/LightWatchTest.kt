package com.smarttvsafety.app

import org.junit.Assert.*
import org.junit.Test

class LightWatchTest {
    private fun feed(w: LightWatch, luma: Float, face: Boolean, from: Long, count: Int, step: Long = 100): Pair<LightState, Long> {
        var t = from; var s = LightState(false, 0f, 0)
        repeat(count) { s = w.update(luma, face, t); t += step }
        return s to t
    }

    /** A dark room with nobody in it: the app must say it cannot see. */
    @Test fun darkRoomWithNoFaceWarns() {
        val (s, _) = feed(LightWatch(), 0.06f, false, 1000, 60) // 6 s
        assertTrue(s.warn)
    }

    /** One dark frame (a cut, a flicker) must never be enough. */
    @Test fun singleDarkFrameDoesNotWarn() {
        val w = LightWatch()
        val (a, t) = feed(w, 0.55f, false, 1000, 30)
        assertFalse(a.warn)
        val s = w.update(0.01f, false, t)
        assertFalse(s.warn)
    }

    /** A short dip of a second or two is not "cannot see". */
    @Test fun shortDarkDipDoesNotWarn() {
        val w = LightWatch()
        val (_, t1) = feed(w, 0.55f, false, 1000, 20)
        val (a, t2) = feed(w, 0.05f, false, t1, 20) // 2 s dark
        assertFalse(a.warn)
        val (b, _) = feed(w, 0.55f, false, t2, 10)
        assertFalse(b.warn)
    }

    /** Dark, but a face is there: the camera is seeing fine, so no warning even after a long time. */
    @Test fun darkRoomWithFaceDoesNotWarn() {
        val (s, _) = feed(LightWatch(), 0.05f, true, 1000, 100) // 10 s
        assertFalse(s.warn)
    }

    /** The warning must stay on while the room is still dark and still empty. */
    @Test fun warningStaysWhileStillDark() {
        val w = LightWatch()
        val (a, t) = feed(w, 0.06f, false, 1000, 60)
        assertTrue(a.warn)
        val (b, _) = feed(w, 0.05f, false, t, 40)
        assertTrue(b.warn)
    }

    /** A face appearing clears it immediately, even in the same dark room. */
    @Test fun faceAppearingClearsTheWarning() {
        val w = LightWatch()
        val (a, t) = feed(w, 0.06f, false, 1000, 60)
        assertTrue(a.warn)
        val (b, _) = feed(w, 0.06f, true, t, 3)
        assertFalse(b.warn)
    }

    /** Light clears it, without waiting. */
    @Test fun brighteningClearsTheWarning() {
        val w = LightWatch()
        val (a, t) = feed(w, 0.06f, false, 1000, 60)
        assertTrue(a.warn)
        val (b, _) = feed(w, 0.6f, false, t, 10)
        assertFalse(b.warn)
    }

    /** One bright flash (a cut in the video) is smoothed away and does not clear it. */
    @Test fun oneBrightFrameDoesNotClearTheWarning() {
        val w = LightWatch()
        val (a, t) = feed(w, 0.06f, false, 1000, 60)
        assertTrue(a.warn)
        val (b, _) = feed(w, 0.9f, false, t, 1)
        assertTrue(b.warn)
    }

    /** Nothing has been measured before the first frame. */
    @Test fun startsQuiet() {
        val s = LightWatch().update(0.9f, false, 1000)
        assertFalse(s.warn)
    }

    /** Reset (mode change) drops any warning. */
    @Test fun resetClearsTheWarning() {
        val w = LightWatch()
        val (a, _) = feed(w, 0.06f, false, 1000, 60)
        assertTrue(a.warn)
        w.reset()
        val s = w.update(0.06f, false, 9000)
        assertFalse(s.warn)
    }
}
