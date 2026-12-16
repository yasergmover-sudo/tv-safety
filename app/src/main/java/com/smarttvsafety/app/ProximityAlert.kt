package com.smarttvsafety.app

/** User-selectable output for the proximity warning feature. */
enum class ProximityAlertMode(val preferenceValue: String) {
    SCREEN_ONLY("screen"),
    VOICE_ONLY("voice"),
    BOTH("both");

    val playsVoice: Boolean get() = this == VOICE_ONLY || this == BOTH
    val showsDangerScreen: Boolean get() = this == SCREEN_ONLY || this == BOTH

    companion object {
        fun fromPreference(value: String?): ProximityAlertMode =
            values().firstOrNull { it.preferenceValue == value } ?: BOTH
    }
}

/** Settings that do not encode the trigger threshold, which is being settled separately. */
data class ProximityAlertSettings(
    val enabled: Boolean = true,
    val mode: ProximityAlertMode = ProximityAlertMode.BOTH,
)

/** User-facing alert event groups. Random recordings within a group remain interchangeable. */
enum class AppAlertSound(val preferenceKey: String, val label: String) {
    PROXIMITY("proximity", "الإنذار الروبوت"),
    CALM("calm", "تحذير قريب"),
    STRONG("strong", "تحذير أقوى"),
    COUNTDOWN("countdown", "العد التنازلي"),
    OFF("off", "صوت الشاشة السوداء"),
    PRAISE("praise", "تشجيع عند الابتعاد"),
    BLIND_COVERED("camera_covered", "الكاميرا متغطية"),
    BLIND_PERMISSION("camera_permission", "إذن الكاميرا"),
}

data class AppSoundSettings(val enabled: Set<AppAlertSound> = AppAlertSound.values().toSet()) {
    fun isEnabled(sound: AppAlertSound) = sound in enabled
    fun withEnabled(sound: AppAlertSound, value: Boolean): AppSoundSettings = copy(
        enabled = if (value) enabled + sound else enabled - sound
    )
}

/**
 * Repeats an active voice alert with a quiet pause between clips. The caller supplies the single
 * proximity-active state, so this class never invents a second trigger or threshold.
 */
class AlertCadence(private val repeatIntervalMs: Long = DEFAULT_REPEAT_INTERVAL_MS) {
    private var lastStartedAtMs: Long? = null

    init { require(repeatIntervalMs > 0L) }

    /** Immediate first warning even if a clip is busy; later repeats wait for idle and the interval. */
    fun shouldPlay(active: Boolean, nowMs: Long, playerBusy: Boolean): Boolean {
        if (!active) {
            reset()
            return false
        }
        val last = lastStartedAtMs
        if (last == null) {
            lastStartedAtMs = nowMs
            return true
        }
        if (playerBusy || nowMs - last < repeatIntervalMs) return false
        lastStartedAtMs = nowMs
        return true
    }

    fun reset() { lastStartedAtMs = null }

    companion object {
        /** A 1.8s clip followed by 3.2s of quiet, not a back-to-back siren. */
        const val DEFAULT_REPEAT_INTERVAL_MS = 5_000L
    }
}
