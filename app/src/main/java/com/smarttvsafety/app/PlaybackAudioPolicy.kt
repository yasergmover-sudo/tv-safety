package com.smarttvsafety.app

/** Central audio policy so demo playback and warning ducking cannot undo one another. */
internal object PlaybackAudioPolicy {
    private const val DUCKED_VIDEO_VOLUME = 0.18f

    /**
     * The bundled demo is always silent because its embedded soundtrack is not part of the user's
     * chosen viewing experience. A user-selected video keeps its sound and is ducked only for alerts.
     */
    fun videoVolume(isBundledDemo: Boolean, isDucked: Boolean): Float = when {
        isBundledDemo -> 0f
        isDucked -> DUCKED_VIDEO_VOLUME
        else -> 1f
    }
}
