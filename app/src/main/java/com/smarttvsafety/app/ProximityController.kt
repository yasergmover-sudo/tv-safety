package com.smarttvsafety.app

import java.util.Locale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.tan

/** Result of one update: dim 0..1 (0 = normal, ~maxDim = very dark) and off = screen closed. */
data class DimState(val dim: Float, val off: Boolean, val smoothed: Float)

/**
 * Pure logic, no Android classes, so it can be unit tested.
 * Input: the largest face width as a fraction of the camera image width (0..1), or null when no face.
 *
 * The setting is a distance in centimetres. The camera has no depth sensor, so the distance is worked
 * out from the face width on the image with a pinhole model: a face of [FACE_WIDTH_CM] seen through a
 * lens of [HFOV_DEG] horizontal field of view fills `face / (2 * d * tan(hfov/2))` of the frame. The
 * number is an estimate, not a measurement - see [estimateError].
 */
class ProximityController(
    distanceCm: Float = DEFAULT_DISTANCE_CM,
    private val dimStart: Float = DIM_START_CLOSENESS,
    private val offAt: Float = OFF_CLOSENESS,
    private val offRelease: Float = 0.88f,
    private val maxDim: Float = 0.85f,
    private val alpha: Float = 0.4f,
    private val holdMs: Long = 2000L,
    private val nearHoldMs: Long = 8000L,
    private val decayPerSec: Float = 0.3f,
) {
    /** The distance, in centimetres, at which the danger screen closes the picture. */
    var distanceCm: Float = clampDistance(distanceCm)

    private var smoothed = 0f
    private var off = false
    private var lastSeenMs = 0L
    private var lastUpdateMs = 0L
    private var lastWasNear = false

    fun reset() { smoothed = 0f; off = false; lastSeenMs = 0L; lastUpdateMs = 0L; lastWasNear = false }

    /** 1.0 means "at the distance he set"; the dim starts below it. */
    fun closeness(faceFraction: Float): Float = faceFraction / faceFractionForDistance(distanceCm)

    /** A conservative launch-only check before potentially slow age classification. */
    fun isInitiallyNear(faceFraction: Float) = closeness(faceFraction) > dimStart

    fun update(faceFraction: Float?, nowMs: Long): DimState {
        val dt = if (lastUpdateMs == 0L) 0L else nowMs - lastUpdateMs
        lastUpdateMs = nowMs
        if (faceFraction != null) {
            smoothed = if (lastSeenMs == 0L) faceFraction else smoothed + alpha * (faceFraction - smoothed)
            lastSeenMs = nowMs
            lastWasNear = closeness(smoothed) >= offAt
        } else if (lastSeenMs != 0L) {
            // Face lost. A very close face is the one most likely to be cut off by the frame or to be
            // lost by the detector, so the closer the last reading was, the longer the state is held
            // before the screen is allowed back. A face that was simply far away is released quickly.
            val hold = if (lastWasNear) nearHoldMs else holdMs
            if (nowMs - lastSeenMs > hold) {
                smoothed = max(0f, smoothed - decayPerSec * dt / 1000f)
            }
        }
        val s = closeness(smoothed)
        off = if (off) s >= offRelease else s >= offAt
        val d = if (off) 1f else maxDim * ((s - dimStart) / (offAt - dimStart)).coerceIn(0f, 1f)
        return DimState(d, off, smoothed)
    }

    companion object {
        /** Assumed width of a child's face, in centimetres. Not measured: a 3-8 year old is 11-16 cm. */
        const val FACE_WIDTH_CM = 14f
        /** Assumed horizontal field of view of the front camera, in degrees. Tablets are 55-70. */
        const val HFOV_DEG = 62f

        /** The alert distance he asked for. */
        const val DEFAULT_DISTANCE_CM = 15f
        /** Closer than this the face no longer fits the frame, so a smaller number would be a guess. */
        const val DIST_MIN = 15f
        /** Farther than this a face is a small part of the frame and the estimate is mostly noise. */
        const val DIST_MAX = 60f

        /** Dimming starts at 56% of the distance: 27 cm for a 15 cm alert, as before. */
        const val DIM_START_CLOSENESS = 0.56f
        const val OFF_CLOSENESS = 1f

        private val TAN_HALF = tan(Math.toRadians(HFOV_DEG / 2.0)).toFloat()

        /** The face width, as a fraction of the frame, at [cm] with the assumed face and lens. */
        fun faceFractionForDistance(cm: Float): Float = FACE_WIDTH_CM / (2f * cm * TAN_HALF)

        /** The distance estimate for a face fraction. Rough by nature: it trusts both assumptions above. */
        fun estimateCm(faceFraction: Float): Float {
            if (faceFraction <= 0f) return Float.POSITIVE_INFINITY
            return FACE_WIDTH_CM / (faceFraction * 2f * TAN_HALF)
        }

        /**
         * How far the real distance can sit from the number he sets, from the two assumptions alone:
         * a child's face is 11-16 cm wide, and the lens is somewhere between 55 and 70 degrees. At a
         * 15 cm setting the alert therefore fires somewhere between about 10 and 20 cm. The detector's
         * own box adds a little on top of that; it is not included here because it is not measured.
         */
        fun estimateError(setCm: Float): ClosedFloatingPointRange<Float> {
            // A narrower face, or a wider lens, means the real distance is smaller than the setting.
            val narrowFace = 11f / FACE_WIDTH_CM
            val wideFace = 16f / FACE_WIDTH_CM
            val narrowLens = TAN_HALF / tan(Math.toRadians(55.0 / 2.0)).toFloat()
            val wideLens = TAN_HALF / tan(Math.toRadians(70.0 / 2.0)).toFloat()
            return (setCm * narrowFace * wideLens)..(setCm * wideFace * narrowLens)
        }

        fun clampDistance(v: Float) = min(DIST_MAX, max(DIST_MIN, v))

        /** Whole centimetres only: the camera cannot resolve anything finer, so the field never pretends to. */
        fun quantizeDistance(v: Float) = clampDistance(v.roundToInt().toFloat())

        fun formatDistance(v: Float) = quantizeDistance(v).roundToInt().toString()

        /** Slider stop (0..45) to centimetres: 15 cm to 60 cm, one centimetre a stop. */
        fun distanceFromProgress(p: Int) = clampDistance(DIST_MIN + p.coerceIn(0, (DIST_MAX - DIST_MIN).toInt()))

        fun progressFromDistance(v: Float) = (quantizeDistance(v) - DIST_MIN).roundToInt().coerceIn(0, (DIST_MAX - DIST_MIN).toInt())

        /**
         * Reads what was typed into the distance field. Accepts ٠-٩ and ۰-۹ digits and a comma or the
         * Arabic decimal separator. Null when it is not a number.
         */
        fun parseDistance(text: String): Float? {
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
            return quantizeDistance(v)
        }

        /** "≈ 15 سم" for the settings note. */
        fun formatDistanceLabel(cm: Float) = String.format(Locale.US, "%d", quantizeDistance(cm).roundToInt())
    }
}
