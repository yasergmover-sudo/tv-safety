package com.smarttvsafety.app

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * Speaks the proximity warning in the device's own voice, in Arabic.
 *
 * Android's TextToSpeech with the engine already on the device: no bundled audio, no styles, no
 * pitch or rate tricks, one natural sentence. When the device has no Arabic voice the caller is
 * told plainly and keeps the recorded warning, so the protection never goes silent.
 */
class SpokenWarning(
    private val ctx: Context,
    /** Told when speech starts and ends, so the video can be ducked for exactly as long as it speaks. */
    private val onSpeaking: (Boolean) -> Unit,
) {
    private var engine: TextToSpeech? = null
    private var ready = false
    private var speaking = false
    /** Which line is being said, so a stale one can be stopped without cutting the one that matters. */
    private var tag: String? = null
    private var utteranceSequence = 0L
    @Volatile private var activeUtteranceId: String? = null
    /** The two installed Arabic voices, when the engine offers more than one. */
    private var softVoice: android.speech.tts.Voice? = null
    private var firmVoice: android.speech.tts.Voice? = null

    /** What the engine can do; [SpeechVoice.CHECKING] until it has started. */
    @Volatile var voice: SpeechVoice = SpeechVoice.CHECKING
        private set

    val isSpeaking: Boolean get() = speaking

    /** Starts the engine and reports what it can do. Safe to call more than once. */
    fun start(onReady: (SpeechVoice) -> Unit) {
        if (engine != null) { onReady(voice); return }
        var created: TextToSpeech? = null
        created = TextToSpeech(ctx.applicationContext) { status ->
            val e = created
            voice = if (status == TextToSpeech.SUCCESS && e != null) {
                val result = try {
                    e.setLanguage(Locale("ar"))
                } catch (_: Throwable) {
                    TextToSpeech.LANG_NOT_SUPPORTED
                }
                if (result == TextToSpeech.LANG_MISSING_DATA || result == TextToSpeech.LANG_NOT_SUPPORTED) {
                    SpeechVoice.NO_ARABIC
                } else {
                    pickVoices(e)
                    SpeechVoice.ARABIC
                }
            } else {
                SpeechVoice.NO_ARABIC
            }
            ready = true
            onReady(voice)
        }
        engine = created
        created?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { if (utteranceId == activeUtteranceId) setSpeaking(true) }
            override fun onDone(utteranceId: String?) { finishUtterance(utteranceId) }
            /** Ignore completion from an utterance replaced by a newer line. */
            override fun onStop(utteranceId: String?, interrupted: Boolean) { finishUtterance(utteranceId) }
            @Deprecated("Superseded by onError(String, Int)", ReplaceWith("onError(utteranceId, -1)"))
            override fun onError(utteranceId: String?) { finishUtterance(utteranceId) }
            override fun onError(utteranceId: String?, errorCode: Int) { finishUtterance(utteranceId) }
        })
    }

    /**
     * The engine's Arabic voices, if it has more than one: the soft tone keeps the engine's own
     * default, the firm tone takes a different Arabic voice when there is one. Gender is never
     * claimed - the engine names its voices, not their owners - and the pitch is never touched.
     */
    private fun pickVoices(e: TextToSpeech) {
        try {
            val arabic = e.voices.orEmpty().filter { it.locale.language == "ar" }.sortedBy { it.name }
            if (arabic.isEmpty()) return
            softVoice = arabic.firstOrNull { it.name.contains("female", true) } ?: arabic.first()
            firmVoice = arabic.firstOrNull { it.name.contains("male", true) && !it.name.contains("female", true) }
                ?: arabic.firstOrNull { it != softVoice }
        } catch (_: Throwable) {
            softVoice = null
            firmVoice = null
        }
    }

    /**
     * True when the line was handed to the device's Arabic voice. False means: use the recording.
     * The soft tone is a little slower and warmer in pace; the firm tone is the engine's own rate.
     * Neither changes the pitch, so neither sounds like a machine pretending to be upset.
     */
    fun speak(text: String, tone: VoiceTone = VoiceTone.SOFT, lineTag: String = "line"): Boolean {
        val e = engine ?: return false
        if (!ready || voice != SpeechVoice.ARABIC) return false
        val wanted = if (tone == VoiceTone.FIRM) firmVoice else softVoice
        if (wanted != null) { try { e.voice = wanted } catch (_: Throwable) {} }
        e.setSpeechRate(if (tone == VoiceTone.FIRM) 1f else 0.95f)
        e.setPitch(1f)
        val utteranceId = "warning-" + (++utteranceSequence)
        activeUtteranceId = utteranceId
        tag = lineTag
        val result = try {
            e.speak(WarningText.sanitize(text), TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }
        if (result != TextToSpeech.SUCCESS) {
            if (activeUtteranceId == utteranceId) {
                activeUtteranceId = null
                setSpeaking(false)
            }
            return false
        }
        setSpeaking(true)
        return true
    }

    /** The line speaking now, or null when it is quiet. */
    val speakingTag: String? get() = if (speaking) tag else null

    /**
     * Stops only the lines in [tags]. A proximity line that has gone stale is dropped without touching
     * the screen-closing line, the praise, or a camera warning that is speaking at the same time.
     */
    fun stopTag(vararg tags: String) {
        if (speaking && tag != null && tag in tags) stop()
    }

    fun stop() {
        activeUtteranceId = null
        try { engine?.stop() } catch (_: Throwable) {}
        setSpeaking(false)
    }

    private fun finishUtterance(utteranceId: String?) {
        if (utteranceId != null && utteranceId == activeUtteranceId) {
            activeUtteranceId = null
            setSpeaking(false)
        }
    }

    fun release() {
        stop()
        try { engine?.shutdown() } catch (_: Throwable) {}
        engine = null
        ready = false
    }

    private fun setSpeaking(value: Boolean) {
        if (!value) tag = null
        if (speaking == value) return
        speaking = value
        onSpeaking(value)
    }

    private companion object {}
}
