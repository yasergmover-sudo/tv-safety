package com.smarttvsafety.app

/**
 * Decides which spoken warning, if any, plays for one frame.
 *
 * Pure Kotlin, no Android classes, so the timing rules are unit tested.
 * The words live in res/raw/warn_calm.ogg, warn_strong.ogg and warn_off.ogg: replacing those
 * files changes what he hears. The numbers below are the only thing that decides when each plays.
 *
 * "Closeness" is the same 0..1 number the gauge uses: smoothed face fraction times sensitivity,
 * where 0.50 is the screen-off threshold. At the default sensitivity that is roughly
 * 0.34 = 34 cm, 0.44 = 27 cm, 0.30 = 39 cm (ProximityController.estimateCm, itself an estimate).
 */
class VoiceWarnings(
    var enabled: Boolean = true,
    private val calmAt: Float = 0.34f,
    private val strongAt: Float = 0.44f,
    private val clearBelow: Float = 0.30f,
    private val minGapMs: Long = 7000L,
) {
    enum class Clip { NONE, CALM, STRONG, OFF }

    private var last = Clip.NONE
    private var lastMs = Long.MIN_VALUE

    fun reset() { last = Clip.NONE; lastMs = Long.MIN_VALUE }

    /** @return the clip to play now, or NONE. */
    fun onUpdate(closeness: Float, off: Boolean, nowMs: Long): Clip {
        if (!enabled) return Clip.NONE
        val target = when {
            off -> Clip.OFF
            closeness >= strongAt -> Clip.STRONG
            closeness >= calmAt -> Clip.CALM
            else -> Clip.NONE
        }
        if (target == Clip.NONE) {
            // Backed off far enough: re-arm so the next approach warns straight away.
            if (closeness < clearBelow) reset()
            return Clip.NONE
        }
        // The screen-off warning says what to do to get the screen back: once per episode is enough.
        if (target == Clip.OFF && last == Clip.OFF) return Clip.NONE
        val escalating = target.ordinal > last.ordinal
        val waited = lastMs == Long.MIN_VALUE || nowMs - lastMs >= minGapMs
        if (escalating || waited) { last = target; lastMs = nowMs; return target }
        return Clip.NONE
    }
}
