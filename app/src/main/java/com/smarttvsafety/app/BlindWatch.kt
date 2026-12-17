package com.smarttvsafety.app

/** Why the app cannot see: nothing wrong, the lens is covered, the room is dark, or there is no permission. */
enum class BlindState { CLEAR, COVERED, DARK, NO_PERMISSION }

data class BlindInfo(val state: BlindState, val speak: Boolean)

/**
 * Pure logic, no Android classes, so it is unit tested.
 *
 * "Blind" means the app cannot measure distance at all, so it must say so instead of looking like it
 * is protecting the screen. A covered lens reads as an almost black frame with no face; that is darker
 * than a merely dim room, and it has to hold for a moment so a cut to a black scene in the video
 * cannot trigger it. A revoked permission is immediate: there is nothing to measure with.
 *
 * Covered or just dark? Brightness alone cannot always tell them apart, so the app uses what it can:
 * a frame that is blacker than any room ([blackLuma]) is covered; a dim frame is covered only when the
 * room was lit a moment ago and the light then vanished. A dim frame in a room that was never lit is
 * [BlindState.DARK]: the low-light warning already covers that, and the alarming "camera covered"
 * line is not said. A pitch-black room and a covered lens still read the same, and that is said plainly
 * in the spec rather than hidden.
 *
 * Speaking: once when the condition starts, then at most once every [repeatMs] while it lasts. Never
 * a loop, and never for mere darkness. Coming back says nothing, so the praise line stays reserved for
 * the child backing off.
 */
class BlindWatch(
    private val coveredLuma: Float = 0.12f,
    private val blackLuma: Float = 0.04f,
    private val litLuma: Float = 0.25f,
    private val litMemoryMs: Long = 20_000L,
    private val holdMs: Long = 3000L,
    private val repeatMs: Long = 180_000L,
    private val alpha: Float = 0.25f,
) {
    private var smoothed = -1f
    private var coveredSince = -1L
    private var coveredWasLit = false
    private var lastLitMs = Long.MIN_VALUE
    private var lastState = BlindState.CLEAR
    private var lastSpokeMs = Long.MIN_VALUE

    fun reset() {
        smoothed = -1f; coveredSince = -1L; coveredWasLit = false
        lastLitMs = Long.MIN_VALUE; lastState = BlindState.CLEAR; lastSpokeMs = Long.MIN_VALUE
    }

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
                if (smoothed >= litLuma) lastLitMs = nowMs
                if (hasFace || smoothed > coveredLuma) { coveredSince = -1L; BlindState.CLEAR }
                else {
                    if (coveredSince < 0L) {
                        coveredSince = nowMs
                        // Was the room lit a moment ago? Then the light did not go away by itself.
                        coveredWasLit = lastLitMs != Long.MIN_VALUE && nowMs - lastLitMs <= litMemoryMs
                    }
                    if (nowMs - coveredSince >= holdMs)
                        if (smoothed <= blackLuma || coveredWasLit) BlindState.COVERED else BlindState.DARK
                    else BlindState.CLEAR
                }
            }
        }
        val changed = state != lastState
        val waited = lastSpokeMs == Long.MIN_VALUE || nowMs - lastSpokeMs >= repeatMs
        // A dark room is not a covered lens: the low-light warning speaks for it, quietly.
        val alarming = state == BlindState.COVERED || state == BlindState.NO_PERMISSION
        val speak = alarming && (changed || waited)
        lastState = state
        if (speak) lastSpokeMs = nowMs
        return BlindInfo(state, speak)
    }

    fun state() = lastState
}
