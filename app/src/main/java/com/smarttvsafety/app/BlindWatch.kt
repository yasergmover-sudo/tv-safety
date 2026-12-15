package com.smarttvsafety.app

/** Why the app cannot see: nothing wrong, the lens is covered, or it has no camera permission. */
enum class BlindState { CLEAR, COVERED, NO_PERMISSION }

data class BlindInfo(val state: BlindState, val speak: Boolean)

/**
 * Pure logic, no Android classes, so it is unit tested.
 *
 * "Blind" means the app cannot measure distance at all, so it must say so instead of looking like it
 * is protecting the screen. A covered lens reads as an almost black frame with no face; that is
 * darker than a merely dim room, and it has to hold for a moment so a cut to a black scene in the
 * video cannot trigger it. A revoked permission is immediate: there is nothing to measure with.
 *
 * Speaking: once when the condition starts, then at most once every [repeatMs] while it lasts. Never
 * a loop. Coming back says nothing, so the praise line stays reserved for the child backing off.
 */
class BlindWatch(
    private val coveredLuma: Float = 0.05f,
    private val holdMs: Long = 3000L,
    private val repeatMs: Long = 180_000L,
    private val alpha: Float = 0.25f,
) {
    private var smoothed = -1f
    private var coveredSince = -1L
    private var lastState = BlindState.CLEAR
    private var lastSpokeMs = Long.MIN_VALUE

    fun reset() { smoothed = -1f; coveredSince = -1L; lastState = BlindState.CLEAR; lastSpokeMs = Long.MIN_VALUE }

    /**
     * @param luma average brightness of the camera frame, or null when no frame is arriving
     * @param hasFace whether the detector found a face in that frame
     * @param hasPermission whether the camera permission is granted right now
     */
    fun update(luma: Float?, hasFace: Boolean, hasPermission: Boolean, nowMs: Long): BlindInfo {
        val state = when {
            !hasPermission -> BlindState.NO_PERMISSION
            luma == null -> lastState          // no frames yet: do not guess
            else -> {
                smoothed = if (smoothed < 0f) luma else smoothed + alpha * (luma - smoothed)
                if (hasFace || smoothed > coveredLuma) { coveredSince = -1L; BlindState.CLEAR }
                else {
                    if (coveredSince < 0L) coveredSince = nowMs
                    if (nowMs - coveredSince >= holdMs) BlindState.COVERED else BlindState.CLEAR
                }
            }
        }
        val changed = state != lastState
        val waited = lastSpokeMs == Long.MIN_VALUE || nowMs - lastSpokeMs >= repeatMs
        val speak = state != BlindState.CLEAR && (changed || waited)
        lastState = state
        if (speak) lastSpokeMs = nowMs
        return BlindInfo(state, speak)
    }

    fun state() = lastState
}
