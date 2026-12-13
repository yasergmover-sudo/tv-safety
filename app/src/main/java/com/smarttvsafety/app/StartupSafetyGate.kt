package com.smarttvsafety.app

/**
 * The startup fast-path is valid only while the startup artwork is actually presented.
 * It must never remain latched behind a permission prompt or on a restored Activity.
 */
internal object StartupSafetyGate {
    fun shouldEnable(cameraGranted: Boolean, isRestored: Boolean, animationsEnabled: Boolean): Boolean =
        cameraGranted && !isRestored && animationsEnabled
}
