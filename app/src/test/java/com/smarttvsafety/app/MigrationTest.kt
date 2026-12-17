package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The family's installed copy still has an abstract 0.60-1.60 sensitivity saved. 0.4.19 sets the alert
 * in centimetres and starts every install at 15 cm, so that old number is not carried over. What this
 * pins is that the reset always lands on 15 cm and that the resulting threshold can actually fire.
 */
class MigrationTest {

    /** The same rule MainActivity applies on the first launch after the update. */
    private fun migrated(savedDistanceCm: Float?, savedSensitivity: Float) =
        ProximityController.quantizeDistance(savedDistanceCm ?: ProximityController.DEFAULT_DISTANCE_CM)

    @Test fun anInstallFromBeforeTheUpdateStartsAtFifteenCentimetres() {
        assertEquals(15f, migrated(null, 1f), 0f)
        assertEquals(15f, migrated(null, 0.6f), 0f)
        assertEquals(15f, migrated(null, 1.6f), 0f)
    }

    @Test fun aDistanceAlreadySavedAfterTheUpdateIsKept() {
        assertEquals(30f, migrated(30f, 1f), 0f)
        assertEquals(15f, migrated(9f, 1f), 0f)   // below the control: clamped
        assertEquals(60f, migrated(99f, 1f), 0f)  // above the control: clamped
    }

    @Test fun theResetThresholdCanActuallyFire() {
        val cm = migrated(null, 1f)
        assertTrue(cm in ProximityController.DIST_MIN..ProximityController.DIST_MAX)
        // A threshold below the detector's minimum face size would never be reached.
        val trigger = ProximityController.faceFractionForDistance(cm)
        assertTrue(trigger > 0.1f)
        assertTrue(trigger <= 1f)
    }

    @Test fun aResetInstallStillClosesTheScreenAtFifteenCentimetres() {
        val c = ProximityController(migrated(null, 1f))
        var t = 1000L
        var st = DimState(0f, false, 0f)
        repeat(40) { st = c.update(ProximityController.faceFractionForDistance(14f), t); t += 100 }
        assertTrue(st.off)
    }
}
