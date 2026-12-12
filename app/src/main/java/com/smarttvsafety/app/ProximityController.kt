package com.smarttvsafety.app

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.tan

/** Result of one update: dim 0..1 (0 = normal, ~maxDim = very dark) and off = screen closed. */
data class DimState(val dim: Float, val off: Boolean, val smoothed: Float)

/**
 * Pure logic, no Android classes, so it can be unit tested.
 * Input: the largest face width as a fraction of the camera image width (0..1), or null when no face.
 * Higher fraction = closer.
 */
class ProximityController(
    var sensitivity: Float = 1f,
    private val dimStart: Float = 0.28f,
    private val offAt: Float = 0.50f,
    private val offRelease: Float = 0.44f,
    private val maxDim: Float = 0.85f,
    private val alpha: Float = 0.4f,
    private val holdMs: Long = 2000L,
    private val decayPerSec: Float = 0.3f,
) {
    private var smoothed = 0f
    private var off = false
    private var lastSeenMs = 0L
    private var lastUpdateMs = 0L

    fun reset() { smoothed = 0f; off = false; lastSeenMs = 0L; lastUpdateMs = 0L }

    /** A conservative launch-only check before potentially slow age classification. */
    fun isInitiallyNear(faceFraction: Float) = faceFraction * sensitivity > dimStart

    fun update(faceFraction: Float?, nowMs: Long): DimState {
        val dt = if (lastUpdateMs == 0L) 0L else nowMs - lastUpdateMs
        lastUpdateMs = nowMs
        if (faceFraction != null) {
            smoothed = if (lastSeenMs == 0L) faceFraction else smoothed + alpha * (faceFraction - smoothed)
            lastSeenMs = nowMs
        } else if (lastSeenMs != 0L && nowMs - lastSeenMs > holdMs) {
            // Face lost. A very close face can be cut off by the camera, so we hold the state for holdMs
            // before letting the screen come back slowly.
            smoothed = max(0f, smoothed - decayPerSec * dt / 1000f)
        }
        val s = smoothed * sensitivity
        off = if (off) s >= offRelease else s >= offAt
        val d = if (off) 1f else maxDim * ((s - dimStart) / (offAt - dimStart)).coerceIn(0f, 1f)
        return DimState(d, off, smoothed)
    }

    companion object {
        /**
         * The sensitivity scale, unchanged from the slider: it multiplies the measured face size before it is
         * compared with the dim and off thresholds. 0.60 = least sensitive, 1.60 = most, 1.00 = the default.
         */
        const val SENS_MIN = 0.6f
        const val SENS_MAX = 1.6f
        /** The slider has 101 stops, so the scale moves in steps of 0.01. The number field uses the same step. */
        const val SENS_STEPS = 100

        /** Rough estimate only: assumes face width 14 cm and a 62 degree horizontal field of view. */
        fun estimateCm(faceFraction: Float, faceWidthCm: Float = 14f, hfovDeg: Float = 62f): Float {
            if (faceFraction <= 0f) return Float.POSITIVE_INFINITY
            val t = tan(Math.toRadians(hfovDeg / 2.0)).toFloat()
            return faceWidthCm / (faceFraction * 2f * t)
        }
        fun clampSensitivity(v: Float) = min(SENS_MAX, max(SENS_MIN, v))

        /** Slider stop (0..100) to sensitivity. */
        fun sensitivityFromProgress(p: Int) =
            clampSensitivity(SENS_MIN + p.coerceIn(0, SENS_STEPS) / SENS_STEPS.toFloat())

        /** Sensitivity to the nearest slider stop (0..100). */
        fun progressFromSensitivity(v: Float) =
            Math.round((clampSensitivity(v) - SENS_MIN) * SENS_STEPS).coerceIn(0, SENS_STEPS)

        /** Snaps to a slider stop, so the number and the slider can never disagree. */
        fun quantizeSensitivity(v: Float) = sensitivityFromProgress(progressFromSensitivity(v))

        /** The number as the field shows it: two decimals, dot. */
        fun formatSensitivity(v: Float) = String.format(Locale.US, "%.2f", quantizeSensitivity(v))

        /**
         * Reads what was typed into the number field. Accepts ٠-٩ and ۰-۹ digits and a comma or the Arabic
         * decimal separator, because an Arabic keyboard can send any of them. Null when it is not a number.
         */
        fun parseSensitivity(text: String): Float? {
            val sb = StringBuilder()
            for (ch in text.trim()) {
                when {
                    ch in '0'..'9' -> sb.append(ch)
                    ch in '\u0660'..'\u0669' -> sb.append('0' + (ch - '\u0660'))
                    ch in '\u06F0'..'\u06F9' -> sb.append('0' + (ch - '\u06F0'))
                    ch == '.' || ch == ',' || ch == '\u066B' -> sb.append('.')
                    ch.isWhitespace() -> Unit
                    else -> return null
                }
            }
            val s = sb.toString()
            if (s.isEmpty() || s.count { it == '.' } > 1) return null
            val v = s.toFloatOrNull() ?: return null
            if (!v.isFinite()) return null
            return quantizeSensitivity(v)
        }
    }
}
