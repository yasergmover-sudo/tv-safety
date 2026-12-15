package com.smarttvsafety.app

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import android.os.Build
import android.os.Handler
import android.os.Looper

/** Which set of recorded lines is used. Both sets stay bundled, so switching needs no rebuild. */
enum class VoiceStyle { FUNNY, SERIOUS }

/**
 * Plays the bundled warning clips and ducks the video while one is playing.
 *
 * Each stage owns a pool of clips per style. Adding a recording means adding it to the pool and
 * its length to [lengthsMs]; nothing else changes. A style with no clips is simply not offered.
 */
class WarningPlayer(private val ctx: Context, private val onDuck: (Boolean) -> Unit) {
    private val audio = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val handler = Handler(Looper.getMainLooper())
    private val attrs = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()
    private val pool = SoundPool.Builder().setMaxStreams(1).setAudioAttributes(attrs).build()

    var style: VoiceStyle = VoiceStyle.FUNNY

    /** The playful set he recorded. */
    private val funny = mapOf(
        VoiceWarnings.Clip.CALM to intArrayOf(R.raw.w_f1_a, R.raw.w_f1_b, R.raw.w_f1_c, R.raw.w_f1_d, R.raw.w_f1_e),
        VoiceWarnings.Clip.STRONG to intArrayOf(R.raw.w_f2_a, R.raw.w_f2_b, R.raw.w_f2_c, R.raw.w_f2_d, R.raw.w_f2_e),
        VoiceWarnings.Clip.OFF to intArrayOf(R.raw.w_f3_a, R.raw.w_f3_b, R.raw.w_f3_c, R.raw.w_f3_d, R.raw.w_f3_e),
        VoiceWarnings.Clip.COUNTDOWN to intArrayOf(R.raw.w_cd),
        VoiceWarnings.Clip.PRAISE to intArrayOf(R.raw.w_pr),
    )

    /**
     * The serious set. Empty until those recordings arrive; while it is empty the style picker
     * stays hidden, so no option can ever play silence.
     */
    private val serious: Map<VoiceWarnings.Clip, IntArray> = emptyMap()

    private fun pools(s: VoiceStyle) = if (s == VoiceStyle.SERIOUS) serious else funny

    /** Clip lengths in ms, same order as the pools. Keep in step with the files. */
    private val lengthsMs: Map<VoiceWarnings.Clip, LongArray> = mapOf(
        VoiceWarnings.Clip.CALM to longArrayOf(4000L, 3579L, 3163L, 3181L, 3552L),
        VoiceWarnings.Clip.STRONG to longArrayOf(1525L, 2848L, 3056L, 2141L, 1717L),
        VoiceWarnings.Clip.OFF to longArrayOf(2145L, 2553L, 1732L, 2394L, 2894L),
        VoiceWarnings.Clip.COUNTDOWN to longArrayOf(5000L),
        VoiceWarnings.Clip.PRAISE to longArrayOf(1754L),
    )

    private val soundIds: Map<VoiceWarnings.Clip, IntArray> =
        funny.mapValues { (_, ids) -> IntArray(ids.size) { pool.load(ctx, ids[it], 1) } }

    private var stream = 0
    private var ducked = false
    private var focusRequest: AudioFocusRequest? = null
    private val restore = Runnable { endPlayback() }

    fun hasStyle(s: VoiceStyle) = pools(s).isNotEmpty()

    fun counts(): Map<VoiceWarnings.Clip, Int> = pools(style).mapValues { it.value.size }

    fun play(clip: VoiceWarnings.Clip, slot: Int) {
        val ids = soundIds[clip] ?: return
        if (slot !in ids.indices) return
        val len = lengthsMs[clip]?.getOrNull(slot) ?: 3000L
        takeFocus()
        handler.removeCallbacks(restore)
        if (stream != 0) pool.stop(stream)
        duck(true)
        stream = pool.play(ids[slot], 1f, 1f, 1, 0, 1f)
        handler.postDelayed(restore, len + 300L)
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
