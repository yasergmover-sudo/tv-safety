package com.smarttvsafety.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScreenLayoutPolicyTest {
    @Test fun exactly900DpDoesNotUseTheLargeLandscapeLayout() {
        assertFalse(ScreenLayoutPolicy.isLargeLandscape(1440, 900, 1.6f))
    }

    @Test fun landscapeWiderThan900DpUsesTheLargeLayout() {
        assertTrue(ScreenLayoutPolicy.isLargeLandscape(1456, 900, 1.6f))
    }

    @Test fun shortLandscapeRemainsCompact() {
        assertFalse(ScreenLayoutPolicy.isLargeLandscape(1920, 800, 1.6f))
    }

    @Test fun portraitDoesNotUseTheLargeLandscapeLayout() {
        assertFalse(ScreenLayoutPolicy.isLargeLandscape(900, 1440, 1f))
    }

    @Test fun invalidDensityFailsClosed() {
        assertFalse(ScreenLayoutPolicy.isLargeLandscape(1920, 1080, 0f))
    }
}
