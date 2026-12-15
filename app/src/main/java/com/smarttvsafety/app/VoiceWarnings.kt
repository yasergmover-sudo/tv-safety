package com.smarttvsafety.app

import kotlin.random.Random

/**
 * Decides which spoken warning, if any, plays for one frame.
 *
 * Pure Kotlin, no Android classes, so the timing rules are unit tested.
 * The words live in res/raw (see WarningPlayer for the file names); this class only decides
 * which pool to draw from and which slot inside it, never the same slot twice in a row.
 *
 * "Closeness" is the same 0..1 number the gauge uses: smoothed face fraction times sensitivity,
 * where 0.50 is the screen-off threshold. At the default sensitivity that is roughly
 * 0.34 = 34 cm, 0.44 = 27 cm, 0.46 = 25 cm, 0.30 = 39 cm (ProximityController.estimateCm, an estimate).
 */
class VoiceWarnings(
    var enabled: Boolean = true,
    var calmAt: Float = 0.34f,
    var strongAt: Float = 0.44f,
    var countdownAt: Float = 0.46f,
    var clearBelow: Float = 0.30f,
    var minGapMs: Long = 7000L,
    private val random: Random = Random.Default,
) {
    enum class Clip { NONE, CALM, STRONG, COUNTDOWN, OFF, PRAISE }

    /** [slot] indexes the pool for [clip]; -1 means nothing to play. */
    data class Decision(val clip: Clip = Clip.NONE, val slot: Int = -1)

    private var last = Clip.NONE
    private var lastMs = Long.MIN_VALUE
    private val lastSlot = HashMap<Clip, Int>()
    private var countedDown = false

    fun reset() { last = Clip.NONE; lastMs = Long.MIN_VALUE; countedDown = false }

    /**
     * @param counts how many clips each pool holds, so the picker knows what it can choose from.
     */
    fun onUpdate(closeness: Float, off: Boolean, nowMs: Long, counts: Map<Clip, Int>): Decision {
        if (!enabled) return Decision()
        if (!off && closeness < clearBelow) {
            // Backed off far enough: a praise line if we have one, then start again from the calm line.
            val praised = last != Clip.NONE && (counts[Clip.PRAISE] ?: 0) > 0
            val d = if (praised) Decision(Clip.PRAISE, 0) else Decision()
            reset()
            return d
        }
        if (off) {
            if (last == Clip.OFF) return Decision()   // once per screen-off episode
            return emit(Clip.OFF, nowMs, counts)
        }
        if (closeness >= countdownAt && !countedDown) {
            countedDown = true
            return emit(Clip.COUNTDOWN, nowMs, counts)
        }
        val target = when {
            closeness >= strongAt -> Clip.STRONG
            closeness >= calmAt -> Clip.CALM
            else -> Clip.NONE
        }
        if (target == Clip.NONE) return Decision()
        val escalating = target.ordinal > last.ordinal
        val waited = lastMs == Long.MIN_VALUE || nowMs - lastMs >= minGapMs
        if (!escalating && !waited) return Decision()
        return emit(target, nowMs, counts)
    }

    private fun emit(clip: Clip, nowMs: Long, counts: Map<Clip, Int>): Decision {
        val n = counts[clip] ?: 0
        if (n <= 0) return Decision()
        val slot = if (n == 1) 0 else {
            var s = random.nextInt(n)
            if (s == lastSlot[clip]) s = (s + 1) % n   // never the same line twice in a row
            s
        }
        last = clip; lastMs = nowMs; lastSlot[clip] = slot
        return Decision(clip, slot)
    }
}
