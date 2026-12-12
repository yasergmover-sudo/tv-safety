package com.smarttvsafety.app

/** Timers only change the chrome. Safety never waits for a timer. */
internal class PlaybackChrome {
    var controlsRequested = true
    var dockCollapsed = false
    var settingsOpen = false
    var safety = Safety.CLEAR
        private set

    enum class Safety {
        CLEAR, DIMMING, LOW_LIGHT, OFF;

        companion object {
            fun from(off: Boolean, dim: Float, lowLight: Boolean) = when {
                off -> OFF
                lowLight -> LOW_LIGHT
                dim > 0f -> DIMMING
                else -> CLEAR
            }
        }
    }

    fun update(off: Boolean, dim: Float, lowLight: Boolean) {
        safety = Safety.from(off, dim, lowLight)
        if (off) settingsOpen = false
    }

    val controlsVisible get() = controlsRequested && safety != Safety.OFF
    val dockVisible get() = safety != Safety.OFF &&
        (safety != Safety.CLEAR || controlsVisible && !settingsOpen)
    val dockExpanded get() = dockVisible && (safety != Safety.CLEAR || !dockCollapsed)
    val dockCanToggle get() = dockVisible && safety == Safety.CLEAR
}
