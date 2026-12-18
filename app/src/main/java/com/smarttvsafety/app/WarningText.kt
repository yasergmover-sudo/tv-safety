package com.smarttvsafety.app

/**
 * The line the app says out loud when a child gets close: his words, spoken by the device's own
 * Arabic voice. Pure Kotlin, so the cleaning rules are unit tested without a device.
 */
object WarningText {
    /** What the app says until he types something of his own. */
    const val DEFAULT = "من فضلك ابتعد عن شاشه"

    /** The default shipped before 0.4.26; an untouched saved default migrates to [DEFAULT]. */
    const val LEGACY_DEFAULT = "من فضلك ابتعد عن الشاشة"

    /** Long enough for a full sentence, short enough that the child hears it before he is at the screen. */
    const val MAX_LENGTH = 120

    /**
     * One clean line: no newlines or double spaces (the voice reads them as odd pauses), no leading or
     * trailing space, and never empty. An empty field means the default, so the warning can never be silent.
     */
    fun sanitize(input: String?): String {
        val oneLine = (input ?: "").replace(Regex("\\s+"), " ").trim()
        if (oneLine.isEmpty()) return DEFAULT
        if (oneLine == LEGACY_DEFAULT) return DEFAULT
        if (oneLine.length <= MAX_LENGTH) return oneLine
        val cut = oneLine.take(MAX_LENGTH).trim()
        return if (cut == LEGACY_DEFAULT) DEFAULT else cut
    }

    fun isDefault(text: String): Boolean = sanitize(text) == DEFAULT
}

/**
 * The words every alert says, all in the same calm register: a sentence to a child, never a siren,
 * never a shout. The device's Arabic voice reads them at its own natural rate and pitch; the bundled
 * recordings are only the fallback for a device with no Arabic voice.
 */
object GentleLines {
    /** The closest stage: his own sentence. */
    const val CALM = WarningText.DEFAULT
    /** Still too close: one step back, asked plainly. */
    const val STRONG = "قربت أوي من الشاشة، ارجع خطوة لورا"
    /** The screen is closing now, and it comes back. */
    const val OFF = "الشاشة هتقفل شوية لحد ما تبعد"
    /** He backed off. */
    const val PRAISE = "برافو، كده تمام"
    /** The lens is covered, so nothing is being measured. */
    const val BLIND_COVERED = "خلي بالك، الكاميرا متغطية، الحماية متوقفة"
    /** The camera permission is gone. */
    const val BLIND_PERMISSION = "إذن الكاميرا مقفول، والتطبيق مش شايف"

    /** The same line in the firm voice: an instruction, still calm, never a shout. */
    const val STRONG_FIRM = "ارجع خطوة لورا. أنت قريب أوي من الشاشة"
    const val OFF_FIRM = "الشاشة بتقفل دلوقتي. ابعد عشان ترجع."

    /** The line for one staged warning, in the voice he chose. */
    fun forClip(clip: VoiceWarnings.Clip, tone: VoiceTone = VoiceTone.SOFT): String? = when (clip) {
        VoiceWarnings.Clip.CALM -> CALM
        VoiceWarnings.Clip.STRONG -> if (tone == VoiceTone.FIRM) STRONG_FIRM else STRONG
        VoiceWarnings.Clip.OFF -> if (tone == VoiceTone.FIRM) OFF_FIRM else OFF
        VoiceWarnings.Clip.PRAISE -> PRAISE
        VoiceWarnings.Clip.NONE -> null
    }
}

/** What the device's speech engine can do, in the words the settings screen shows. */
enum class SpeechVoice(val label: String) {
    /** The engine is still starting; nothing is claimed yet. */
    CHECKING(""),

    /** Arabic is installed: the app speaks his line in one natural voice. */
    ARABIC(""),

    /**
     * No Arabic voice on this device. Said plainly, and the recorded warning keeps working, so
     * turning the text on can never leave the child unprotected.
     */
    NO_ARABIC("مفيش صوت عربي على الجهاز ده، فالتطبيق هيقول التحذير المسجّل بدل النص. جرّب تنزّل صوت عربي من إعدادات الجهاز."),
}
