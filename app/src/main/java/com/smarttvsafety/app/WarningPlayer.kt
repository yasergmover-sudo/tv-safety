package com.smarttvsafety.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper

/**
 * Plays the bundled warning clips and ducks the video while one is playing.
 *
 * The video is quietened through [onDuck] rather than by touching the system volume, so nothing
 * else on the tablet changes. Playback is independent of the video: it works while the video is
 * paused and while the screen-off view is showing.
 */
class WarningPlayer(private val ctx: Context, private val onDuck: (Boolean) -> Unit) {
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attrs).build()

    private val soundIds = HashMap<VoiceWarnings.Clip, Int>()
    /** Clip lengths in ms; keep in step with the files in res/raw. */
    private val lengthsMs = mapOf(
        VoiceWarnings.Clip.CALM to 2850L,
        VoiceWarnings.Clip.STRONG to 2800L,
        VoiceWarnings.Clip.OFF to 5150L,
    )
    private var stream = 0
    private var ducked = false
    private var focusRequest: AudioFocusRequest? = null
    private val restore = Runnable { endPlayback() }

    init {
        soundIds[VoiceWarnings.Clip.CALM] = pool.load(ctx, R.raw.warn_calm, 1)
        soundIds[VoiceWarnings.Clip.STRONG] = pool.load(ctx, R.raw.warn_strong, 1)
        soundIds[VoiceWarnings.Clip.OFF] = pool.load(ctx, R.raw.warn_off, 1)
    }

    fun play(clip: VoiceWarnings.Clip) {
        val id = soundIds[clip] ?: return
        takeFocus()
        handler.removeCallbacks(restore)
        if (stream != 0) pool.stop(stream)
        duck(true)
        stream = pool.play(id, 1f, 1f, 1, 0, 1f)
        handler.postDelayed(restore, (lengthsMs[clip] ?: 3000L) + 300L)
    }

    /** Stops the warning at once (the child backed off) and gives the video its volume back. */
    fun stop() { if (stream != 0 || ducked) { handler.removeCallbacks(restore); endPlayback() } }

    fun release() { stop(); pool.release() }

    private fun endPlayback() {
        if (stream != 0) pool.stop(stream)
        stream = 0
        duck(false)
        abandonFocus()
    }

    private fun duck(on: Boolean) { ducked = on; onDuck(on) }

    private fun takeFocus() {
        if (Build.VERSION.SDK_INT >= 26) {
            val r = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(attrs).setWillPauseWhenDucked(false).build().also { focusRequest = it }
            audio.requestAudioFocus(r)
        } else {
            @Suppress("DEPRECATION")
            audio.requestAudioFocus(null, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
        }
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(null)
        }
    }
}
