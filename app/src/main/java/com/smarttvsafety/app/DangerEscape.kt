package com.smarttvsafety.app

/**
 * What the app's own controls are doing right now. [controlsOnScreen] is read from the live views and
 * [appForeground] from the activity's own resume state, so neither can go stale between frames.
 */
data class OwnUiState(val controlsOnScreen: Boolean, val appForeground: Boolean) {
    /** One of the app's own screens is in front of the video, so the danger screen must not cover it. */
    val blocksOverlay: Boolean get() = appForeground && controlsOnScreen
}

/**
 * The black danger screen exists to cover the video, not the app's own screens. This decides whether
 * it is drawn at all for one frame.
 *
 * With [escapeOn] false the app behaves exactly as 0.4.19 did: the screen covers everything and there
 * is no way out of it. With it on, the screen steps aside whenever one of the app's own screens is up,
 * and stays away for the grace period after he leaves it through its own control, so it cannot slam
 * back over the settings he is adjusting.
 */
object DangerOverlayPolicy {
    fun showsOverlay(off: Boolean, escapeOn: Boolean, ownUi: OwnUiState, graceActive: Boolean): Boolean = when {
        !off -> false
        !escapeOn -> true
        // Only while the app is in front, and never while one of its own screens is up.
        else -> ownUi.appForeground && !ownUi.controlsOnScreen && !graceActive
    }
}

/** The quiet pause after he leaves the danger screen, before it may cover the picture again. */
class DangerGrace(private val graceMs: Long = DEFAULT_GRACE_MS) {
    private var untilMs = Long.MIN_VALUE

    init { require(graceMs > 0L) }

    fun arm(nowMs: Long) { untilMs = nowMs + graceMs }

    fun active(nowMs: Long): Boolean = nowMs < untilMs

    fun remainingMs(nowMs: Long): Long = (untilMs - nowMs).coerceAtLeast(0L)

    fun reset() { untilMs = Long.MIN_VALUE }

    companion object {
        /** Half a minute: long enough to change a setting without the black screen coming back. */
        const val DEFAULT_GRACE_MS = 30_000L
    }
}

/**
 * Press and hold, never a tap: a child must not be able to leave the danger screen by accident.
 *
 * [tick] returns true exactly once, on the frame the hold completes while the finger is still down.
 * Lifting early calls [release], which cancels it, so a plain tap opens nothing.
 */
class HoldToLeave(private val holdMs: Long = DEFAULT_HOLD_MS) {
    private var startedAtMs: Long? = null
    private var fired = false

    init { require(holdMs > 0L) }

    fun press(nowMs: Long) {
        startedAtMs = nowMs
        fired = false
    }

    /** How much of the hold is done, 0..1, so the control can show it is registering. */
    fun progress(nowMs: Long): Float {
        val start = startedAtMs ?: return 0f
        return ((nowMs - start).toFloat() / holdMs).coerceIn(0f, 1f)
    }

    fun tick(nowMs: Long): Boolean {
        if (fired) return false
        val start = startedAtMs ?: return false
        if (nowMs - start < holdMs) return false
        fired = true
        return true
    }

    /** Lifting the finger early cancels the hold; nothing is opened. */
    fun release() { startedAtMs = null }

    val holding: Boolean get() = startedAtMs != null

    companion object {
        /** Two seconds: long enough that a hand brushing the screen cannot do it. */
        const val DEFAULT_HOLD_MS = 2_000L
    }
}
