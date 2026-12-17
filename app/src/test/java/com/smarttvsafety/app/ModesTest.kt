package com.smarttvsafety.app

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
        val closeChild = FaceObs(1, ProximityController.faceFractionForDistance(14f), 0.9f)
        repeat(40) { last = c.update(ModeSelector.pick(Mode.CHILD_ONLY, listOf(closeChild)), t); t += 100 }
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

class UpdateLogicTest {
    @org.junit.Test fun sameSignerIsRequired() {
        org.junit.Assert.assertTrue(UpdateLogic.matchesInstalledSigner(setOf("release"), setOf("release")))
        org.junit.Assert.assertFalse(UpdateLogic.matchesInstalledSigner(setOf("old"), setOf("new")))
        org.junit.Assert.assertFalse(UpdateLogic.matchesInstalledSigner(setOf("release"), setOf("release", "other")))
        org.junit.Assert.assertFalse(UpdateLogic.matchesInstalledSigner(emptySet(), emptySet()))
    }

    @org.junit.Test fun newerOnly() {
        org.junit.Assert.assertTrue(UpdateLogic.isNewer("v0.4.3", "0.4.2"))
        org.junit.Assert.assertTrue(UpdateLogic.isNewer("0.10.0", "0.9.9"))
        org.junit.Assert.assertTrue(UpdateLogic.isNewer("1.0", "0.9.9"))
        org.junit.Assert.assertFalse(UpdateLogic.isNewer("0.4.2", "0.4.2"))
        org.junit.Assert.assertFalse(UpdateLogic.isNewer("v0.4.1", "0.4.2"))
        org.junit.Assert.assertFalse(UpdateLogic.isNewer("nightly", "0.4.2"))
        org.junit.Assert.assertFalse(UpdateLogic.isNewer("0.5.0-beta", "0.4.2"))
    }
    @org.junit.Test fun oneLineNotes() {
        org.junit.Assert.assertEquals("Fix slow model", UpdateLogic.oneLine("\n## Fix slow model\nmore"))
        org.junit.Assert.assertEquals(110, UpdateLogic.oneLine("x".repeat(300)).length)
        org.junit.Assert.assertEquals("", UpdateLogic.oneLine(null))
    }
    @org.junit.Test fun parsesGithubReleaseJson() {
        val digest = "a".repeat(64)
        val j = """{"tag_name":"v0.4.2","draft":false,"prerelease":false,"body":"Rename and update check","assets":[{"name":"notes.txt","browser_download_url":"https://example.com/n.txt"},{"name":"SmartTVSafety-0.4.2-universal.apk","size":123,"digest":"sha256:$digest","browser_download_url":"https://github.com/a/b/releases/download/v0.4.2/SmartTVSafety-0.4.2-universal.apk"}]}"""
        val r = UpdateLogic.parseRelease(j, listOf("unknown-abi"))!!
        org.junit.Assert.assertEquals("0.4.2", r.version); org.junit.Assert.assertEquals(123L, r.size)
        org.junit.Assert.assertEquals(digest, r.sha256); org.junit.Assert.assertEquals("Rename and update check", r.notes)
        org.junit.Assert.assertNull(UpdateLogic.parseRelease(j.replace("\"prerelease\":false", "\"prerelease\":true"), listOf("unknown-abi")))
        org.junit.Assert.assertNull(UpdateLogic.parseRelease(j.replace("https://github.com", "http://github.com"), listOf("unknown-abi")))
        org.junit.Assert.assertNull(UpdateLogic.parseRelease("{\"tag_name\":\"v0.4.2\",\"assets\":[]}", listOf("unknown-abi")))
    }
}

