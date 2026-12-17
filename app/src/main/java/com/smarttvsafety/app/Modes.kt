package com.smarttvsafety.app

enum class Mode { ALL, CHILD_ONLY }

/** One detected face. childScore = averaged "looks like a child" score 0..1, null = not classified yet. */
data class FaceObs(val id: Int?, val fraction: Float, val childScore: Float?)

object ModeSelector {
    const val CHILD_THRESHOLD = 0.5f

    /** Safety-first: a face that is not classified yet is treated as a child. */
    fun isChild(score: Float?) = score == null || score >= CHILD_THRESHOLD

    /** The face fraction that should drive dimming, or null when no relevant face. */
    fun pick(mode: Mode, faces: List<FaceObs>, nearFraction: Float = Float.MAX_VALUE): Float? {
        // Child mode trusts the age model, except when it is not needed: a face already inside the alert
        // distance is treated as a child whatever the model says. A misclassified child used to get no
        // protection at all, which is worse than an adult inside 15 cm being told to step back.
        val relevant = if (mode == Mode.ALL) faces
            else faces.filter { isChild(it.childScore) || it.fraction >= nearFraction }
        return relevant.maxOfOrNull { it.fraction }
    }
}

/** Keeps the last few child scores per tracked face and decides when to run the (slow) classifier again. */
class ScoreTracker(
    private val window: Int = 6,
    private val minSamples: Int = 2,
    private val fastIntervalMs: Long = 250L,
    private val slowIntervalMs: Long = 2000L,
    private val staleMs: Long = 3000L,
) {
    private class Entry(val scores: ArrayDeque<Float> = ArrayDeque(), var lastSample: Long = -1, var lastSeen: Long = 0)
    private val map = HashMap<Int, Entry>()

    @Synchronized fun seen(id: Int, now: Long) { map.getOrPut(id) { Entry() }.lastSeen = now }

    @Synchronized fun add(id: Int, score: Float, now: Long) {
        val e = map.getOrPut(id) { Entry() }
        e.scores.addLast(score); while (e.scores.size > window) e.scores.removeFirst()
        e.lastSample = now; e.lastSeen = now
    }

    /** Mean score, or null while there are fewer than minSamples samples. */
    @Synchronized fun mean(id: Int): Float? {
        val e = map[id] ?: return null
        return if (e.scores.size < minSamples) null else e.scores.sum() / e.scores.size
    }

    @Synchronized fun due(id: Int, now: Long): Boolean {
        val e = map[id] ?: return true
        if (e.lastSample < 0) return true
        val gap = now - e.lastSample
        return if (e.scores.size < minSamples) gap >= fastIntervalMs else gap >= slowIntervalMs
    }

    @Synchronized fun prune(now: Long) { map.entries.removeAll { now - it.value.lastSeen > staleMs } }
    @Synchronized fun clear() = map.clear()
}

/** Weak-CPU guard: after [limit] age-model runs in a row that each took longer than [slowMs], the model is switched off. */
class SlowGuard(private val slowMs: Long = 4000L, private val limit: Int = 3) {
    var tripped = false; private set
    private var count = 0
    fun record(durationMs: Long) {
        if (durationMs > slowMs) { if (++count >= limit) tripped = true } else count = 0
    }
    fun reset() { tripped = false; count = 0 }
}
