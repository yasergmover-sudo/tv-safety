package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.HttpURLConnection
import java.net.URL
import java.io.IOException

/** The update rules that decide what is offered, when it is checked and what is refused. */
class UpdateFlowTest {
    @Test fun newerIsDecidedByVersionCodeEvenWhenTagLooksNewer() {
        val info = UpdateInfo("99.1", "", "", 1, "", 16)
        assertTrue(UpdateLogic.offerNewer(info, 15L))
        assertFalse(UpdateLogic.offerNewer(info, 16L))
        assertFalse(UpdateLogic.offerNewer(info, 17L))
        assertFalse(UpdateLogic.offerNewer(info.copy(versionCode = null), 15L))
    }

    @Test fun foregroundPollIntervalIsTenMinutes() {
        assertEquals(600_000L, MainActivity.UPDATE_POLL_INTERVAL_MS)
    }

    @Test fun downloadRequiresBothSignerDigestsAndAnExactMatch() {
        assertEquals(SignerVerdict.MATCH, UpdateLogic.signerVerdict("a", "a"))
        assertEquals(SignerVerdict.MISMATCH, UpdateLogic.signerVerdict("a", "b"))
        assertEquals(SignerVerdict.UNAVAILABLE, UpdateLogic.signerVerdict(null, "b"))
        assertEquals(SignerVerdict.UNAVAILABLE, UpdateLogic.signerVerdict("a", null))
        assertEquals(SignerVerdict.UNAVAILABLE, UpdateLogic.signerVerdict(null, null))
    }

    @Test fun notModifiedUsesPreviouslyValidatedReleaseAndFailuresAreRetried() {
        val ok = Response(200, releaseJson(), "W/\"release-16\"")
        val limited = Response(403)
        val unchanged = Response(304)
        val changed = Response(200, releaseJson(17), "\"release-17\"")
        val responses = listOf(ok, limited, unchanged, changed).iterator()
        val fetcher = ReleaseFetcher { responses.next() }
        val abis = listOf("arm64-v8a")
        val original = fetcher.fetch(abis)!!
        assertNull(ok.getRequestProperty("If-None-Match"))
        assertNull(fetcher.fetch(abis))
        assertEquals(original, fetcher.fetch(abis))
        assertEquals("W/\"release-16\"", unchanged.getRequestProperty("If-None-Match"))
        assertEquals(17, fetcher.fetch(abis)?.versionCode)
        assertTrue(listOf(ok, limited, unchanged, changed).all { it.disconnected })
    }

    @Test fun malformedResponseCannotLeaveAnEtagForTheOldRelease() {
        val notModifiedBeforeSuccess = Response(304)
        val ok = Response(200, releaseJson(), "\"release-16\"")
        val unusable = Response(200, "{}", "\"new-but-invalid\"")
        val notModified = Response(304)
        val responses = listOf(notModifiedBeforeSuccess, ok, unusable, notModified).iterator()
        val fetcher = ReleaseFetcher { responses.next() }
        val abis = listOf("arm64-v8a")
        assertNull(fetcher.fetch(abis))
        assertEquals(16, fetcher.fetch(abis)?.versionCode)
        assertNull(fetcher.fetch(abis))
        assertNull(fetcher.fetch(abis))
        assertNull(notModified.getRequestProperty("If-None-Match"))
    }

    private class Response(private val status: Int, private val body: String? = null, private val etag: String? = null) :
        HttpURLConnection(URL("https://example.invalid/latest")) {
        var disconnected = false
        override fun connect() = Unit
        override fun usingProxy() = false
        override fun disconnect() { disconnected = true }
        override fun getResponseCode() = status
        override fun getInputStream() = body?.byteInputStream() ?: throw IOException("Response has no body")
        override fun getHeaderField(name: String?) = if (name.equals("ETag", ignoreCase = true)) etag else null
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
        val info = UpdateLogic.parseRelease(releaseJson(), listOf("arm64-v8a"))!!
        assertEquals(16, info.versionCode)
        assertTrue(info.signerUrl!!.endsWith("SIGNER-SHA256.txt"))
    }

    private fun releaseJson(code: Int = 16) = """
        {"tag_name":"v0.4.11","draft":false,"prerelease":false,
         "body":"## Smart TV 0.4.11\n- something\n- Android version: 0.4.11 (versionCode $code)",
         "assets":[
          {"name":"SmartTVSafety-0.4.11-universal.apk","size":111000000,"digest":"sha256:${"a".repeat(64)}",
           "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SmartTVSafety-0.4.11-universal.apk"},
          {"name":"SIGNER-SHA256.txt","size":65,"digest":"sha256:${"b".repeat(64)}",
           "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SIGNER-SHA256.txt"}]}
        """.trimIndent()

    @Test fun aReleaseWithoutAVerifiableApkIsRefused() {
        val json = """
        {"tag_name":"v0.4.11","body":"(versionCode 16)","assets":[
         {"name":"SmartTVSafety-0.4.11-universal.apk","size":1,"digest":"",
          "browser_download_url":"https://github.com/o/r/releases/download/v0.4.11/SmartTVSafety-0.4.11-universal.apk"}]}
        """.trimIndent()
        assertNull(UpdateLogic.parseRelease(json, listOf("arm64-v8a")))
    }
}
