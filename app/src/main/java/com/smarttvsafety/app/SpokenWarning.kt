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
            override fun onStart(utteranceId: String?) = setSpeaking(true)
            override fun onDone(utteranceId: String?) = setSpeaking(false)
            @Deprecated("Superseded by onError(String, Int)", ReplaceWith("onError(utteranceId, -1)"))
            override fun onError(utteranceId: String?) = setSpeaking(false)
            override fun onError(utteranceId: String?, errorCode: Int) = setSpeaking(false)
        })
    }

    /** True when the line was handed to the device's Arabic voice. False means: use the recording. */
    fun speak(text: String): Boolean {
        val e = engine ?: return false
        if (!ready || voice != SpeechVoice.ARABIC) return false
        // One natural voice: the engine's own rate and pitch, nothing added.
        e.setSpeechRate(1f)
        e.setPitch(1f)
        val result = try {
            e.speak(WarningText.sanitize(text), TextToSpeech.QUEUE_FLUSH, null, UTTERANCE)
        } catch (_: Throwable) {
            TextToSpeech.ERROR
        }
        if (result != TextToSpeech.SUCCESS) { setSpeaking(false); return false }
        setSpeaking(true)
        return true
    }

    fun stop() {
        try { engine?.stop() } catch (_: Throwable) {}
        setSpeaking(false)
    }

    fun release() {
        stop()
        try { engine?.shutdown() } catch (_: Throwable) {}
        engine = null
        ready = false
    }

    private fun setSpeaking(value: Boolean) {
        if (speaking == value) return
        speaking = value
        onSpeaking(value)
    }

    private companion object {
        const val UTTERANCE = "proximity-warning"
    }
}
