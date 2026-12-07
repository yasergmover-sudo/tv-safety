package com.smarttvsafety.app

/** What the low-light guard says: warn = the camera cannot see well enough to trust. */
data class LightState(val warn: Boolean, val luma: Float, val darkMs: Long)

/**
 * Pure logic, no Android classes, so it can be unit tested.
 *
 * Input: the average brightness of one camera frame (0 = black, 1 = white) and whether a face was
 * found in that same frame. The guard warns only when the scene stays dark AND no face is seen, long
 * enough that a single dark frame, a cut to a dark scene or someone blinking cannot cause it.
 *
 * A face the detector can see is the strongest proof that the camera can see, so it clears at once.
 * Brightness is smoothed, so one bright flash does not clear it either.
 */
class LightWatch(
    private val darkLuma: Float = 0.22f,   // below this the scene is too dark to trust
    private val brightLuma: Float = 0.28f, // above this the scene is clearly lit again (hysteresis)
    private val holdMs: Long = 4000L,      // how long dark + no face must hold before warning
    private val alpha: Float = 0.25f,      // smoothing of the brightness, per frame
) {
    private var smoothed = -1f
    private var darkSince = 0L
    private var warn = false

    fun reset() { smoothed = -1f; darkSince = 0L; warn = false }

    fun update(luma: Float, hasFace: Boolean, nowMs: Long): LightState {
        smoothed = if (smoothed < 0f) luma else smoothed + alpha * (luma - smoothed)
        when {
            hasFace -> clear()
            smoothed >= brightLuma -> clear()
            smoothed <= darkLuma -> {
                if (darkSince == 0L) darkSince = nowMs
                if (nowMs - darkSince >= holdMs) warn = true
            }
            // In between: hold what we had, so dipping back into the dark does not restart the wait.
        }
        return LightState(warn, smoothed, if (darkSince == 0L) 0L else nowMs - darkSince)
    }

    private fun clear() { warn = false; darkSince = 0L }
}
