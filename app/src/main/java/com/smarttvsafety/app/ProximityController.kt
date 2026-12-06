package com.smarttvsafety.app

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
        /** Rough estimate only: assumes face width 14 cm and a 62 degree horizontal field of view. */
        fun estimateCm(faceFraction: Float, faceWidthCm: Float = 14f, hfovDeg: Float = 62f): Float {
            if (faceFraction <= 0f) return Float.POSITIVE_INFINITY
            val t = tan(Math.toRadians(hfovDeg / 2.0)).toFloat()
            return faceWidthCm / (faceFraction * 2f * t)
        }
        fun clampSensitivity(v: Float) = min(1.6f, max(0.6f, v))
    }
}
