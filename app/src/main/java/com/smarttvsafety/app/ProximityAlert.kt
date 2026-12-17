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
 * Settings that do not encode the trigger distance, which is the distance control's own job.
 *
 * [dangerScreen] is its own switch, on top of the three-way mode: the black warning-triangle screen
 * can be turned off while the voice keeps warning, and the voice can be turned off while the screen
 * keeps showing. Neither control can silence the other.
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

    /** The black warning-triangle screen itself, once the alert is allowed to touch the screen. */
    val showsDangerScreen: Boolean get() = touchesScreen
}

/**
 * What the app is allowed to show for this state. A danger screen switched off leaves the video
 * exactly as it is, so a child who is only being spoken to never gets a half-interrupted picture.
 */
fun ProximityAlertSettings.shownState(st: DimState): DimState =
    if (touchesScreen) st else st.copy(dim = 0f, off = false)

/**
 * The alert events that keep their own on/off switch. Every one of them is spoken in the same calm
 * voice; the switch decides whether the line is said at all, never how loud or how harsh it is.
 * The staged distance lines (calm, strong) are not here: they are part of the alert itself and are
 * always said while the alert is on.
 */
enum class AppAlertSound(val preferenceKey: String, val label: String) {
    COUNTDOWN("countdown", "العد التنازلي قبل ما الشاشة تقفل"),
    OFF("off", "جملة الشاشة اللي بتقفل"),
    PRAISE("praise", "تشجيع لما يبعد"),
    BLIND_COVERED("camera_covered", "الكاميرا متغطية"),
    BLIND_PERMISSION("camera_permission", "إذن الكاميرا");

    companion object {
        val ALL: List<AppAlertSound> = values().toList()
    }
}

/**
 * The two voices every alert can be said in. Both are human and calm; they differ in firmness, not
 * in volume: the soft one asks, the firm one tells. Neither is the old robotic sound.
 */
enum class VoiceTone(val preferenceValue: String, val label: String) {
    SOFT("soft", "صوت هادي"),
    FIRM("firm", "صوت حازم");

    companion object {
        fun fromPreference(value: String?): VoiceTone =
            values().firstOrNull { it.preferenceValue == value } ?: SOFT
    }
}

/**
 * Which alert lines may be spoken, and in which of the two voices. Everything starts on, and each
 * line has its own switch: a child is never left without the warning because a sound preference was
 * turned off somewhere else. The soft voice is the default.
 */
data class AppSoundSettings(
    val choice: VoiceTone = VoiceTone.SOFT,
    val enabled: Set<AppAlertSound> = AppAlertSound.ALL.toSet(),
) {
    fun isEnabled(sound: AppAlertSound): Boolean = sound in enabled

    fun withEnabled(sound: AppAlertSound, value: Boolean): AppSoundSettings =
        copy(enabled = if (value) enabled + sound else enabled - sound)

    fun withChoice(tone: VoiceTone): AppSoundSettings = copy(choice = tone)

    companion object {
        /** The saved voice and switches; anything unset starts on, and the voice starts soft. */
        fun fromPreference(choiceKey: String?, othersOn: (AppAlertSound) -> Boolean): AppSoundSettings =
            AppSoundSettings(
                choice = VoiceTone.fromPreference(choiceKey),
                enabled = AppAlertSound.ALL.filterTo(mutableSetOf()) { othersOn(it) },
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
        /** A short line followed by a few seconds of quiet, not a back-to-back siren. */
        const val DEFAULT_REPEAT_INTERVAL_MS = 5_000L
    }
}
