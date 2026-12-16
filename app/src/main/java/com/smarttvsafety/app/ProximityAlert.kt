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

/**
 * Settings that do not encode the trigger threshold, which is being settled separately.
 *
 * [dangerScreen] is its own switch, on top of the three-way mode: the black eye screen can be turned
 * off while the voice keeps warning, and the voice can be turned off while the screen keeps showing.
 * Neither control can silence the other.
 */
data class ProximityAlertSettings(
    val enabled: Boolean = true,
    val mode: ProximityAlertMode = ProximityAlertMode.BOTH,
    val dangerScreen: Boolean = true,
) {
    /** The voice asks the child to step back: the alert is on and the mode includes sound. */
    val playsVoice: Boolean get() = enabled && mode.playsVoice

    /**
     * The alert may touch the screen at all: dim it and show the black danger screen. Its own switch
     * off means the picture is left exactly as it is - no overlay, no dimming, no stop - and only the
     * voice warns. The three-way mode and the alert's own switch still own the screen when this is on.
     */
    val touchesScreen: Boolean get() = enabled && mode.showsDangerScreen && dangerScreen

    /** The black eye screen itself, once the alert is allowed to touch the screen. */
    val showsDangerScreen: Boolean get() = touchesScreen
}

/**
 * What the app is allowed to show for this state. A danger screen switched off leaves the video
 * exactly as it is, so a child who is only being spoken to never gets a half-interrupted picture.
 */
fun ProximityAlertSettings.shownState(st: DimState): DimState =
    if (touchesScreen) st else st.copy(dim = 0f, off = false)

/** User-facing alert event groups. Random recordings within a group remain interchangeable. */
enum class AppAlertSound(val preferenceKey: String, val label: String, val selectable: Boolean) {
    PROXIMITY("proximity", "الإنذار الروبوت", true),
    CALM("calm", "تحذير قريب", true),
    STRONG("strong", "تحذير أقوى", true),
    COUNTDOWN("countdown", "العد التنازلي", false),
    OFF("off", "صوت الشاشة السوداء", false),
    PRAISE("praise", "تشجيع عند الابتعاد", false),
    BLIND_COVERED("camera_covered", "الكاميرا متغطية", false),
    BLIND_PERMISSION("camera_permission", "إذن الكاميرا", false);

    companion object {
        /** The three sounds that exclude each other. Everything else keeps its own switch. */
        val SELECTABLE = values().filter { it.selectable }
        val ALWAYS_ON_GROUPS = values().filterNot { it.selectable }.toSet()
    }
}

/**
 * The selectable alert sounds are one choice: picking one turns the others off, and turning the
 * chosen one off leaves them all off. The countdown, the screen-off line, the praise and the camera
 * alerts are not part of that group and keep their own switches, so a safety warning is never
 * silenced by a sound preference.
 */
data class AppSoundSettings(
    val choice: AppAlertSound? = AppAlertSound.PROXIMITY,
    val others: Set<AppAlertSound> = AppAlertSound.ALWAYS_ON_GROUPS,
) {
    fun isEnabled(sound: AppAlertSound): Boolean =
        if (sound.selectable) sound == choice else sound in others

    fun withEnabled(sound: AppAlertSound, value: Boolean): AppSoundSettings = when {
        !sound.selectable -> copy(others = if (value) others + sound else others - sound)
        value -> copy(choice = sound)
        choice == sound -> copy(choice = null)
        else -> this
    }

    companion object {
        /** The saved choice and the saved switches; anything unset starts on. */
        fun fromPreference(choiceKey: String?, othersOn: (AppAlertSound) -> Boolean): AppSoundSettings =
            AppSoundSettings(
                choice = if (choiceKey == null) AppAlertSound.PROXIMITY
                else AppAlertSound.SELECTABLE.firstOrNull { it.preferenceKey == choiceKey },
                others = AppAlertSound.ALWAYS_ON_GROUPS.filterTo(mutableSetOf()) { othersOn(it) },
            )
    }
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
