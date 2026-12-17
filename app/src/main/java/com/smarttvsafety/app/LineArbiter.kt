package com.smarttvsafety.app

/**
 * One voice at a time. Pure Kotlin, no Android classes, so the rules are unit tested.
 *
 * Every spoken line goes through the arbiter before it is said. A line never plays over another: a new
 * line takes over only when it matters more than the one already speaking, and otherwise it is
 * dropped. Nothing is queued, so a child can never hear a sentence about something that already ended.
 */
enum class LineKind(val urgency: Int, val tag: String) {
    /** The app cannot see: the lens is covered, or the camera permission is gone. */
    BLIND(3, "blind"),

    /** The screen is closing, or has just closed. */
    SCREEN_OFF(2, "off"),

    /** The distance line: the repeating alert and the staged calm/strong lines. */
    PROXIMITY(1, "proximity"),
    DISTANCE(1, "distance"),

    /** A word of praise, and the «جرّب» button. Nice to hear, never worth cutting anything for. */
    COURTESY(0, "courtesy"),
}

/**
 * Who is speaking right now, and whether a new line may take over.
 *
 * Equal urgency does not interrupt: two lines that matter the same never talk over each other, and the
 * one already speaking finishes. That is what keeps the alert from stuttering the same sentence twice.
 */
class LineArbiter {
    private var current: LineKind? = null

    /** The line speaking now, or null when the app is quiet. */
    val speaking: LineKind? get() = current
    val busy: Boolean get() = current != null

    /** True when [kind] may start now: nothing is speaking, or this line matters more. */
    fun mayStart(kind: LineKind): Boolean {
        val now = current ?: return true
        return kind.urgency > now.urgency
    }

    fun started(kind: LineKind) { current = kind }

    /** The line ended. With a [kind], only that line is cleared, so a late callback cannot clear a newer one. */
    fun finished(kind: LineKind? = null) {
        if (kind == null || current == kind) current = null
    }

    fun reset() { current = null }
}

/**
 * The video is turned down while any voice is speaking, not only while one of them is. Two speakers
 * (the device's own voice and the bundled recordings) report here, so the picture's volume comes back
 * exactly once, when the last of them stops.
 */
class DuckMixer {
    private var recording = false
    private var speech = false

    val ducked: Boolean get() = recording || speech

    fun setRecording(on: Boolean) { recording = on }
    fun setSpeech(on: Boolean) { speech = on }
    fun reset() { recording = false; speech = false }
}

/**
 * Runs work on a pool that may already be shut down.
 *
 * The camera and ML Kit hand results back through an executor, and those results can arrive after the
 * activity is gone. A plain executor throws [java.util.concurrent.RejectedExecutionException] from
 * inside the library's own callback, which is an uncaught exception in the app process. Here the work
 * is simply dropped: a frame that no longer matters is cancelled, never a crash.
 */
class DroppingExecutor(private val pool: java.util.concurrent.ExecutorService) : java.util.concurrent.Executor {
    @Volatile var dropped = 0
        private set

    override fun execute(command: Runnable) {
        try {
            pool.execute(command)
        } catch (_: java.util.concurrent.RejectedExecutionException) {
            dropped++
        }
    }
}
