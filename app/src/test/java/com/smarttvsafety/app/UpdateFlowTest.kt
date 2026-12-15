package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The update rules that decide what is offered, when it is checked and what is refused. */
class UpdateFlowTest {
    @Test fun newerIsDecidedByVersionCode() {
        assertTrue(UpdateLogic.newerCode(16, 15L))
        assertFalse(UpdateLogic.newerCode(15, 15L))
        assertFalse(UpdateLogic.newerCode(14, 15L))
        // A release that does not state its versionCode falls back to the name comparison.
        assertFalse(UpdateLogic.newerCode(null, 15L))
    }

    @Test fun autoCheckIsDailyAndAlwaysOnFirstRun() {
        val day = 24 * 3600_000L
        assertTrue(UpdateLogic.shouldAutoCheck(0L, 1_000L))
        assertFalse(UpdateLogic.shouldAutoCheck(1_000L, 1_000L + day - 1))
        assertTrue(UpdateLogic.shouldAutoCheck(1_000L, 1_000L + day))
    }

    @Test fun signerDigestIsReadFromThePublishedFile() {
        val d = "7088515cdaa413189cebb99cc0bd05c3385e2f272d3702a0eeaa5bfe8160b564"
        assertEquals(d, UpdateLogic.parseSignerDigest("$d\n"))
        assertEquals(d, UpdateLogic.parseSignerDigest("SHA256: $d"))
        assertNull(UpdateLogic.parseSignerDigest("no digest here"))
        assertNull(UpdateLogic.parseSignerDigest(null))
    }

    @Test fun certDigestIsStableSha256() {
        assertEquals(
            "2cf24dba5fb0a30e26e83b2ac5b9e29e1b161e5c1fa7425e73043362938b9824",
            UpdateLogic.certDigest("hello".toByteArray()),
        )
    }

    @Test fun releaseBodyGivesTheVersionCodeAndTheSignerAsset() {
        val json = """
        {"tag_name":"v0.4.11","draft":false,"prerelease":false,
         "body":"## Smart TV 0.4.11\n- something\n- Android version: 0.4.11 (versionCode 16)",
         "assets":[
          {"name":"SmartTVSafety-0.4.11-universal.apk","size":111000000,"digest":"sha256:${"a".repeat(64)}",
           "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SmartTVSafety-0.4.11-universal.apk"},
          {"name":"SIGNER-SHA256.txt","size":65,"digest":"sha256:${"b".repeat(64)}",
           "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SIGNER-SHA256.txt"}]}
        """.trimIndent()
        val info = UpdateLogic.parseRelease(json, listOf("arm64-v8a"))!!
        assertEquals(16, info.versionCode)
        assertTrue(info.signerUrl!!.endsWith("SIGNER-SHA256.txt"))
    }

    @Test fun aReleaseWithoutAVerifiableApkIsRefused() {
        val json = """
        {"tag_name":"v0.4.11","body":"(versionCode 16)","assets":[
         {"name":"SmartTVSafety-0.4.11-universal.apk","size":1,"digest":"",
          "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SmartTVSafety-0.4.11-universal.apk"}]}
        """.trimIndent()
        assertNull(UpdateLogic.parseRelease(json, listOf("arm64-v8a")))
    }
}
