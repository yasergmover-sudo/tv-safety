package com.smarttvsafety.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StartupSafetyGateTest {
    @Test fun enablesOnlyForFreshLaunchWithCameraAndAnimations() {
        assertTrue(StartupSafetyGate.shouldEnable(cameraGranted = true, isRestored = false, animationsEnabled = true))
    }

    @Test fun disabledWhenCameraPermissionIsMissing() {
        assertFalse(StartupSafetyGate.shouldEnable(cameraGranted = false, isRestored = false, animationsEnabled = true))
    }

    @Test fun disabledWhenActivityIsRestored() {
        assertFalse(StartupSafetyGate.shouldEnable(cameraGranted = true, isRestored = true, animationsEnabled = true))
    }

    @Test fun disabledWhenAnimationsAreDisabled() {
        assertFalse(StartupSafetyGate.shouldEnable(cameraGranted = true, isRestored = false, animationsEnabled = false))
    }
}
