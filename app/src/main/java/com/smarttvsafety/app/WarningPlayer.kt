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

    /** One stage of one style: the clips, and each clip's length in ms (keep in step with the files). */
    private class Pool(val ids: IntArray, val lenMs: LongArray)

    /** The playful set he recorded. */
    private val funny: Map<VoiceWarnings.Clip, Pool> = mapOf(
        VoiceWarnings.Clip.CALM to Pool(
            intArrayOf(R.raw.w_f1_a, R.raw.w_f1_b, R.raw.w_f1_c, R.raw.w_f1_d, R.raw.w_f1_e),
            longArrayOf(4000L, 3579L, 3163L, 3181L, 3552L)),
        VoiceWarnings.Clip.STRONG to Pool(
            intArrayOf(R.raw.w_f2_a, R.raw.w_f2_b, R.raw.w_f2_c, R.raw.w_f2_d, R.raw.w_f2_e),
            longArrayOf(1525L, 2848L, 3056L, 2141L, 1717L)),
        VoiceWarnings.Clip.OFF to Pool(
            intArrayOf(R.raw.w_f3_a, R.raw.w_f3_b, R.raw.w_f3_c, R.raw.w_f3_d, R.raw.w_f3_e),
            longArrayOf(2145L, 2553L, 1732L, 2394L, 2894L)),
        VoiceWarnings.Clip.PRAISE to Pool(intArrayOf(R.raw.w_pr), longArrayOf(1754L)),
    )

    /** The serious set. The praise line is shared: it works in either voice. */
    private val serious: Map<VoiceWarnings.Clip, Pool> = mapOf(
        VoiceWarnings.Clip.CALM to Pool(
            intArrayOf(R.raw.w_s1_a, R.raw.w_s1_b, R.raw.w_s1_c, R.raw.w_s1_d, R.raw.w_s1_e),
            longArrayOf(2253L, 1383L, 1380L, 1934L, 1990L)),
        VoiceWarnings.Clip.STRONG to Pool(
            intArrayOf(R.raw.w_s2_a, R.raw.w_s2_b, R.raw.w_s2_c, R.raw.w_s2_d, R.raw.w_s2_e),
            longArrayOf(1130L, 1351L, 2680L, 2362L, 2826L)),
        VoiceWarnings.Clip.OFF to Pool(
            intArrayOf(R.raw.w_s3_a, R.raw.w_s3_b, R.raw.w_s3_c, R.raw.w_s3_d, R.raw.w_s3_e),
            longArrayOf(2099L, 2039L, 2525L, 1932L, 2158L)),
        VoiceWarnings.Clip.PRAISE to Pool(intArrayOf(R.raw.w_pr), longArrayOf(1754L)),
    )

    private fun pools(s: VoiceStyle) = if (s == VoiceStyle.SERIOUS) serious else funny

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
    private enum class PlaybackKind { NONE, DISTANCE, COURTESY, SCREEN_OFF, BLIND, PROXIMITY }
    private var playbackKind = PlaybackKind.NONE
    private val proximityWarning = R.raw.proximity_warning
    private val proximityWarningLengthMs = 1800L
    private var focusRequest: AudioFocusRequest? = null
    private val restore = Runnable { endPlayback() }
    private var proximitySoundId = 0
    private var proximityLoaded = false
    /** Set once the pool is gone, so a late load callback cannot touch it. */
    private var released = false
    private var pendingProximityAlert = false
    /** A clip that never loads must not leave the player looking busy for ever. */
    private val dropPending = Runnable { pendingProximityAlert = false }

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (released) return@setOnLoadCompleteListener
            val resId = soundRes[sampleId]
            if (status == 0 && resId != null) ready.add(resId)
            if (sampleId == proximitySoundId) {
                proximityLoaded = status == 0
                val pending = pendingProximityAlert
                pendingProximityAlert = false
                handler.removeCallbacks(dropPending)
                if (pending && proximityLoaded) startProximityAlertPlayback()
            }
            val waiting = pendingClip
            if (status == 0 && waiting != null && waiting.resId == resId) {
                pendingClip = null
                startClip(waiting.resId, waiting.lenMs, waiting.kind)
            }
        }
        proximitySoundId = pool.load(ctx, proximityWarning, 1)
        if (proximitySoundId != 0) loaded[proximityWarning] = proximitySoundId
    }

    val isBusy: Boolean get() = stream != 0 || ducked || pendingProximityAlert
    val isProximityPlaying: Boolean get() = playbackKind == PlaybackKind.PROXIMITY && isBusy

    fun hasStyle(s: VoiceStyle) = pools(s).isNotEmpty()

    fun counts(): Map<VoiceWarnings.Clip, Int> = pools(style).mapValues { it.value.ids.size }

    /** True when the clip was taken: it is playing now, or the moment the pool finishes decoding it. */
    fun play(clip: VoiceWarnings.Clip, slot: Int): Boolean {
        val p = pools(style)[clip] ?: return false
        if (slot !in p.ids.indices) return false
        val kind = when (clip) {
            VoiceWarnings.Clip.PRAISE -> PlaybackKind.COURTESY
            VoiceWarnings.Clip.OFF -> PlaybackKind.SCREEN_OFF
            else -> PlaybackKind.DISTANCE
        }
        return startClip(p.ids[slot], p.lenMs.getOrNull(slot) ?: 3000L, kind)
    }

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

    fun playProximityAlert(interrupt: Boolean = false): Boolean {
        if (released) return false
        if (isBusy) {
            if (!interrupt) return false
            stop()
        }
        if (!proximityLoaded) {
            if (proximitySoundId == 0) return false
            if (!pendingProximityAlert) {
                pendingProximityAlert = true
                handler.removeCallbacks(dropPending)
                handler.postDelayed(dropPending, PENDING_LOAD_TIMEOUT_MS)
            }
            return true
        }
        return startProximityAlertPlayback()
    }

    private fun startProximityAlertPlayback(): Boolean {
        if (stream != 0 || ducked) return false
        takeFocus()
        handler.removeCallbacks(restore)
        duck(true)
        stream = pool.play(proximitySoundId, 1f, 1f, 1, 0, 1f)
        if (stream == 0) {
            endPlayback()
            return false
        }
        playbackKind = PlaybackKind.PROXIMITY
        handler.postDelayed(restore, proximityWarningLengthMs + 300L)
        return true
    }

    /** Stop only this proximity clip when the child backs away, not a blind-camera warning. */
    fun stopProximityAlert() {
        pendingProximityAlert = false
        stopIf(PlaybackKind.PROXIMITY)
    }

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
        pendingProximityAlert = false
        handler.removeCallbacks(dropPending)
        if (stream != 0 || ducked || pendingClip != null) { handler.removeCallbacks(restore); endPlayback() }
    }

    fun release() {
        stop()
        released = true
        handler.removeCallbacks(abandonPending)
        handler.removeCallbacks(dropPending)
        pool.release()
    }

    private fun endPlayback() {
        handler.removeCallbacks(dropPending)
        handler.removeCallbacks(abandonPending)
        pendingClip = null
        pendingProximityAlert = false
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
