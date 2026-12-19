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

    /** The one recorded fallback line: the same sentence as the default, for a device with no Arabic voice. */
    private val proximityFallback = R.raw.w_proximity

    /** Resource id -> SoundPool sound id, loaded lazily on first use. */
    private val loaded = HashMap<Int, Int>()
    /** SoundPool sound id -> resource id, so a load callback can name its clip. */
    private val soundRes = HashMap<Int, Int>()
    /** Resource ids the pool has finished decoding. */
    private val ready = HashSet<Int>()
    private fun soundOf(resId: Int): Int = loaded.getOrPut(resId) {
        pool.load(ctx, resId, 1).also { soundRes[it] = resId }
    }

    /**
     * A clip asked for before the pool has decoded it. SoundPool.load is asynchronous, so the very
     * first play of a clip used to return 0 and be dropped in silence. It is kept here and started
     * the moment it is ready, which is milliseconds later.
     */
    private class Pending(val resId: Int, val lenMs: Long, val kind: PlaybackKind)
    private var pendingClip: Pending? = null
    private val abandonPending = Runnable { pendingClip = null; endPlayback() }

    /** The camera-blind warnings: a chime then the line, already mixed into one clip per case. */
    private val blindCover = R.raw.w_blind_cover
    private val blindPerm = R.raw.w_blind_perm

    private var stream = 0
    private var ducked = false
    private enum class PlaybackKind { NONE, DISTANCE, COURTESY, SCREEN_OFF, BLIND, PROXIMITY, PREVIEW }
    private var playbackKind = PlaybackKind.NONE
    private var focusRequest: AudioFocusRequest? = null
    private val restore = Runnable { endPlayback() }
    /** Set once the pool is gone, so a late load callback cannot touch it. */
    private var released = false

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (released) return@setOnLoadCompleteListener
            val resId = soundRes[sampleId]
            if (status == 0 && resId != null) ready.add(resId)
            val waiting = pendingClip
            if (waiting != null && waiting.resId == resId) {
                pendingClip = null
                handler.removeCallbacks(abandonPending)
                if (status == 0) startClip(waiting.resId, waiting.lenMs, waiting.kind)
                else endPlayback()
            }
        }
    }

    val isBusy: Boolean get() = stream != 0 || ducked || pendingClip != null
    val isProximityPlaying: Boolean get() = playbackKind == PlaybackKind.PROXIMITY && isBusy

    /** The one place a clip is started, so a clip that is still decoding waits instead of vanishing. */
    private fun startClip(resId: Int, len: Long, kind: PlaybackKind): Boolean {
        if (released) return false
        val id = soundOf(resId)
        if (id == 0) return false
        takeFocus()
        handler.removeCallbacks(restore)
        handler.removeCallbacks(abandonPending)
        pendingClip = null
        if (stream != 0) pool.stop(stream)
        stream = 0
        // The previous stream has ended even if the new sample is still decoding.
        playbackKind = PlaybackKind.NONE
        duck(true)
        stream = pool.play(id, 1f, 1f, 1, 0, 1f)
        if (stream == 0) {
            if (resId in ready) { endPlayback(); return false }
            pendingClip = Pending(resId, len, kind)
            handler.postDelayed(abandonPending, PENDING_LOAD_TIMEOUT_MS)
            return true
        }
        playbackKind = kind
        handler.postDelayed(restore, len + 300L)
        return true
    }

    /**
     * The proximity fallback is spoken audio from the selected calm voice, never the legacy buzzer.
     * SoundPool decoding is asynchronous; startClip keeps the request alive until it is ready.
     * [preview] is a one-off test from the settings sheet. The camera loop cancels a real proximity
     * line the moment the child is no longer close, so a preview needs its own kind or the next
     * frame would silence it right after it starts.
     */
    fun playProximityAlert(interrupt: Boolean = false, preview: Boolean = false): Boolean {
        if (released) return false
        if (isBusy) {
            if (!interrupt) return false
            stop()
        }
        val kind = if (preview) PlaybackKind.PREVIEW else PlaybackKind.PROXIMITY
        return startClip(proximityFallback, ProximityWarning.FALLBACK_LEN_MS, kind)
    }

    /** Stop only this proximity line when the child backs away, not a blind-camera warning. */
    fun stopProximityAlert() = stopIf(PlaybackKind.PROXIMITY)

    /** Stop legacy distance speech when the new alert mode takes over. */
    fun stopDistanceWarning() { stopIf(PlaybackKind.DISTANCE) }

    private fun stopIf(kind: PlaybackKind) {
        if (playbackKind == kind || pendingClip?.kind == kind) stop()
    }

    fun stopCourtesyWarning() { stopIf(PlaybackKind.COURTESY) }
    fun stopScreenOffWarning() { stopIf(PlaybackKind.SCREEN_OFF) }
    fun stopBlindWarning() { stopIf(PlaybackKind.BLIND) }

    /**
     * The app cannot see: the lens is covered, or the camera permission is gone. Chime first, then
     * the line, because the chime alone gets attention before the words start.
     */
    fun playBlind(noPermission: Boolean): Boolean {
        val res = if (noPermission) blindPerm else blindCover
        return startClip(res, if (noPermission) 4300L else 4600L, PlaybackKind.BLIND)
    }

    /** Stops the warning at once (the child backed off) and gives the video its volume back. */
    fun stop() {
        if (stream != 0 || ducked || pendingClip != null) {
            handler.removeCallbacks(restore)
            endPlayback()
        }
    }

    fun release() {
        stop()
        released = true
        handler.removeCallbacks(abandonPending)
        pool.release()
    }

    private fun endPlayback() {
        handler.removeCallbacks(abandonPending)
        pendingClip = null
        if (stream != 0) pool.stop(stream)
        stream = 0
        playbackKind = PlaybackKind.NONE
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

    private companion object {
        /** Long enough for a first clip to load on a slow device, short enough not to block the alert. */
        const val PENDING_LOAD_TIMEOUT_MS = 4_000L
    }

    private fun abandonFocus() {
        if (Build.VERSION.SDK_INT >= 26) focusRequest?.let { audio.abandonAudioFocusRequest(it) }
        else {
            @Suppress("DEPRECATION")
            audio.abandonAudioFocus(null)
        }
    }
}
