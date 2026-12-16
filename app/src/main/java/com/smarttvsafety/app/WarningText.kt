package com.smarttvsafety.app

/**
 * The line the app says out loud when a child gets close: his words, spoken by the device's own
 * Arabic voice. Pure Kotlin, so the cleaning rules are unit tested without a device.
 */
object WarningText {
    /** What the app says until he types something of his own. */
    const val DEFAULT = "من فضلك ابعد عن الشاشة"

    /** Long enough for a full sentence, short enough that the child hears it before he is at the screen. */
    const val MAX_LENGTH = 120

    /**
     * One clean line: no newlines or double spaces (the voice reads them as odd pauses), no leading or
     * trailing space, and never empty. An empty field means the default, so the warning can never be silent.
     */
    fun sanitize(input: String?): String {
        val oneLine = (input ?: "").replace(Regex("\\s+"), " ").trim()
        if (oneLine.isEmpty()) return DEFAULT
        if (oneLine.length <= MAX_LENGTH) return oneLine
        return oneLine.take(MAX_LENGTH).trim()
    }

    fun isDefault(text: String): Boolean = sanitize(text) == DEFAULT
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
