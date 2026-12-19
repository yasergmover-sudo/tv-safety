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
 * One switch per behaviour, and none of them touches another: the spoken distance line, the dimming
 * and the black danger screen each have their own switch, and the three-way mode decides which of
 * them the alert may use at all. Turning one off never silences or brightens the others.
 */
data class ProximityAlertSettings(
    val enabled: Boolean = true,
    val mode: ProximityAlertMode = ProximityAlertMode.BOTH,
    /** The black warning-triangle screen. */
    val dangerScreen: Boolean = true,
    /** The spoken line that asks the child to step back, at 70% of the distance. */
    val distanceVoice: Boolean = true,
    /** Dimming the picture in steps as someone approaches. */
    val dimming: Boolean = true,
    /** The way out of the danger screen: on by default, and the only thing that can turn it off is this. */
    val adjustFromDangerScreen: Boolean = true,
) {
    /** The voice asks the child to step back: the alert, the mode and its own switch all allow it. */
    val playsVoice: Boolean get() = enabled && mode.playsVoice && distanceVoice

    /** The alert may touch the screen at all: dim it, or show the black danger screen, or both. */
    val touchesScreen: Boolean get() = enabled && mode.showsDangerScreen && (dangerScreen || dimming)

    /** The black warning-triangle screen itself, once its own switch and the mode allow it. */
    val showsDangerScreen: Boolean get() = enabled && mode.showsDangerScreen && dangerScreen

    /** The picture darkens with closeness, on its own switch. */
    val dimsPicture: Boolean get() = enabled && mode.showsDangerScreen && dimming
}

/**
 * What the app is allowed to show for this state. The two screen behaviours are separated: the black
 * screen can be switched off while the picture still dims, and the dimming can be switched off while
 * the black screen still shows. Both off leaves the picture exactly as it is.
 */
fun ProximityAlertSettings.shownState(st: DimState): DimState = st.copy(
    dim = if (dimsPicture) st.dim else 0f,
    off = showsDangerScreen && st.off,
)

/**
 * The alert events that keep their own on/off switch. Every one of them is spoken in the same calm
 * voice; the switch decides whether the line is said at all, never how loud or how harsh it is.
 * The staged distance lines (calm, strong) are not here: they are part of the alert itself and are
 * always said while the alert is on.
 */
enum class AppAlertSound(val preferenceKey: String, val label: String, val explanation: String) {
    OFF("off", "جملة إغلاق الشاشة", "بيقول جملة قصيرة لما الشاشة تقفل خالص."),
    PRAISE("praise", "التشجيع", "بيقول كلمة حلوة لما الطفل يبعد وترجع الصورة زي ما كانت."),
    BLIND_COVERED("camera_covered", "تنبيه الكاميرا المتغطية", "بيقولك إن حاجة سادة الكاميرا، فالتطبيق مش شايف اللي قدام الشاشة."),
    BLIND_PERMISSION("camera_permission", "تنبيه إذن الكاميرا", "بيقولك إن إذن الكاميرا مقفول، فالتطبيق مش قادر يحمي.");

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
 * The recorded set that stands in for [tone] on a device with no Arabic voice. Both sets ship inside
 * the app, so the fallback speaks in the same register he chose instead of always in the soft one.
 */
fun VoiceStyle.forTone(tone: VoiceTone): VoiceStyle =
    if (tone == VoiceTone.FIRM) VoiceStyle.SERIOUS else VoiceStyle.FUNNY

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
 * The single spoken proximity warning: his one sentence, started at 70% of the distance he set and
 * stopped when the child steps back. The staged lines (calm/strong/screen-off/praise) are not part
 * of the proximity path; only this sentence is ever said.
 */
object ProximityWarning {
    const val THRESHOLD = 0.70f
    /** The one bundled recording used only when the device has no Arabic voice. */
    const val FALLBACK_CLIP = "w_proximity"
    const val FALLBACK_LEN_MS = 3503L
    val FALLBACK_CLIPS: List<String> = listOf(FALLBACK_CLIP)

    fun isActive(closeness: Float, voiceEnabled: Boolean): Boolean =
        voiceEnabled && closeness >= THRESHOLD

    fun lineFor(warningText: String): String = WarningText.sanitize(warningText)
}

/**
 * The one gate the proximity line goes through: the cadence repeats [WarningText.DEFAULT] or the
 * line he typed, and only while the child is within the warning distance. No second line exists.
 */
class ProximityVoice(private val cadence: AlertCadence = AlertCadence()) {
    fun lineFor(active: Boolean, nowMs: Long, voiceBusy: Boolean, warningText: String): String? {
        if (!active) {
            cadence.reset()
            return null
        }
        if (!cadence.shouldPlay(active = true, nowMs = nowMs, playerBusy = voiceBusy)) return null
        return ProximityWarning.lineFor(warningText)
    }

    fun reset() = cadence.reset()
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
