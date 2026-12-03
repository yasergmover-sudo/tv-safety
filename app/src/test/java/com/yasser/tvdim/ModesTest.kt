package com.yasser.tvdim

import org.junit.Assert.*
import org.junit.Test

class ModesTest {
    private val child = FaceObs(1, 0.55f, 0.9f)
    private val adult = FaceObs(2, 0.60f, 0.05f)

    @Test fun allModeReactsToAdult() = assertEquals(0.60f, ModeSelector.pick(Mode.ALL, listOf(adult))!!, 0f)
    @Test fun childModeIgnoresAdult() = assertNull(ModeSelector.pick(Mode.CHILD_ONLY, listOf(adult)))
    @Test fun childModeReactsToChild() = assertEquals(0.55f, ModeSelector.pick(Mode.CHILD_ONLY, listOf(child))!!, 0f)
    @Test fun childModeUsesChildEvenIfAdultIsCloser() =
        assertEquals(0.55f, ModeSelector.pick(Mode.CHILD_ONLY, listOf(adult, child))!!, 0f)
    @Test fun allModeUsesClosestOfBoth() = assertEquals(0.60f, ModeSelector.pick(Mode.ALL, listOf(adult, child))!!, 0f)
    @Test fun unclassifiedFaceIsTreatedAsChild() =
        assertEquals(0.4f, ModeSelector.pick(Mode.CHILD_ONLY, listOf(FaceObs(3, 0.4f, null)))!!, 0f)
    @Test fun noFacesGivesNull() { assertNull(ModeSelector.pick(Mode.ALL, emptyList())); assertNull(ModeSelector.pick(Mode.CHILD_ONLY, emptyList())) }

    @Test fun childModeEndToEndAdultNeverDims() {
        val c = ProximityController()
        var t = 1000L; var last = DimState(0f, false, 0f)
        repeat(40) { last = c.update(ModeSelector.pick(Mode.CHILD_ONLY, listOf(adult)), t); t += 100 }
        assertEquals(0f, last.dim, 0f); assertFalse(last.off)
    }
    @Test fun childModeEndToEndChildTurnsOff() {
        val c = ProximityController()
        var t = 1000L; var last = DimState(0f, false, 0f)
        repeat(40) { last = c.update(ModeSelector.pick(Mode.CHILD_ONLY, listOf(child)), t); t += 100 }
        assertTrue(last.off)
    }

    @Test fun trackerNeedsTwoSamplesThenAverages() {
        val s = ScoreTracker()
        assertNull(s.mean(5)); s.add(5, 0.9f, 0); assertNull(s.mean(5)); s.add(5, 0.7f, 300)
        assertEquals(0.8f, s.mean(5)!!, 0.001f)
    }
    @Test fun trackerSchedulesFastThenSlow() {
        val s = ScoreTracker()
        assertTrue(s.due(1, 0)); s.add(1, 0.1f, 0)
        assertFalse(s.due(1, 100)); assertTrue(s.due(1, 300)); s.add(1, 0.1f, 300)
        assertFalse(s.due(1, 1000)); assertTrue(s.due(1, 2400))
    }
    @Test fun trackerKeepsOnlyLastWindow() {
        val s = ScoreTracker(window = 3)
        listOf(1f, 1f, 1f, 0f, 0f, 0f).forEachIndexed { i, v -> s.add(9, v, i * 300L) }
        assertEquals(0f, s.mean(9)!!, 0f)
    }
    @Test fun trackerPrunesGoneFaces() {
        val s = ScoreTracker(); s.add(1, 0.5f, 0); s.add(1, 0.5f, 300); s.prune(10_000)
        assertNull(s.mean(1))
    }
    @Test fun logitsToChildScore() {
        val kid = floatArrayOf(5f, 3f, 0f, -3f, -3f, -3f, -3f, -3f, -3f)
        val adult = floatArrayOf(-3f, -3f, 0f, 5f, 3f, -3f, -3f, -3f, -3f)
        assertTrue(AgeClassifier.childScoreFromLogits(kid) > 0.9f)
        assertTrue(AgeClassifier.childScoreFromLogits(adult) < 0.1f)
    }

    @org.junit.Test fun slowGuardTripsAfterThreeSlowRunsInARow() {
        val g = SlowGuard()
        g.record(5000); g.record(5000); org.junit.Assert.assertFalse(g.tripped)
        g.record(100); g.record(5000); g.record(5000); org.junit.Assert.assertFalse(g.tripped)
        g.record(5000); org.junit.Assert.assertTrue(g.tripped)
        g.reset(); org.junit.Assert.assertFalse(g.tripped)
    }

    @org.junit.Test fun whenModelOffUnclassifiedFacesCountAsChildSoChildModeActsLikeEveryone() {
        val faces = listOf(FaceObs(1, 0.4f, null), FaceObs(2, 0.2f, null))
        org.junit.Assert.assertEquals(0.4f, ModeSelector.pick(Mode.CHILD_ONLY, faces)!!, 0f)
        org.junit.Assert.assertEquals(ModeSelector.pick(Mode.ALL, faces), ModeSelector.pick(Mode.CHILD_ONLY, faces))
    }
}
