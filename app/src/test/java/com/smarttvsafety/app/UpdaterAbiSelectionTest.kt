package com.smarttvsafety.app

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdaterAbiSelectionTest {
    private fun release(vararg names: String): String {
        val assets = JSONArray()
        names.forEach { name ->
            assets.put(
                JSONObject()
                    .put("name", name)
                    .put("browser_download_url", "https://github.com/yasergmover-sudo/tv-safety/releases/download/v0.4.10/$name")
                    .put("size", 123L)
                    .put("digest", "sha256:${"a".repeat(64)}"),
            )
        }
        return JSONObject()
            .put("tag_name", "v0.4.10")
            .put("body", "## تي في سيفتي 0.4.10")
            .put("assets", assets)
            .toString()
    }

    @Test fun arm64DeviceGetsArm64EvenWhenArm32IsFirstInRelease() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm32.apk", "SmartTVSafety-0.4.10-arm64.apk", "SmartTVSafety-0.4.10-universal.apk"),
            listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("SmartTVSafety-0.4.10-arm64.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun arm32DeviceGetsArm32() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm64.apk", "SmartTVSafety-0.4.10-arm32.apk", "SmartTVSafety-0.4.10-universal.apk"),
            listOf("armeabi-v7a"),
        )
        assertEquals("SmartTVSafety-0.4.10-arm32.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun x86DeviceGetsX86Build() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm32.apk", "SmartTVSafety-0.4.10-x86_64.apk", "SmartTVSafety-0.4.10-universal.apk"),
            listOf("x86_64"),
        )
        assertEquals("SmartTVSafety-0.4.10-x86_64.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun devicePreferenceOrderWinsOverReleaseAssetOrder() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm32.apk", "SmartTVSafety-0.4.10-arm64.apk", "SmartTVSafety-0.4.10-universal.apk"),
            listOf("arm64-v8a", "armeabi-v7a"),
        )
        assertEquals("SmartTVSafety-0.4.10-arm64.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun unknownAbiFallsBackToUniversal() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm32.apk", "SmartTVSafety-0.4.10-universal.apk"),
            listOf("mips64"),
        )
        assertEquals("SmartTVSafety-0.4.10-universal.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun emptyAbiListFallsBackToUniversal() {
        val info = UpdateLogic.parseRelease(
            release("SmartTVSafety-0.4.10-arm64.apk", "SmartTVSafety-0.4.10-universal.apk"),
            emptyList(),
        )
        assertEquals("SmartTVSafety-0.4.10-universal.apk", info?.apkUrl?.substringAfterLast('/'))
    }

    @Test fun missingDeviceBuildAndUniversalFailsClosed() {
        assertNull(UpdateLogic.parseRelease(release("SmartTVSafety-0.4.10-arm32.apk"), listOf("arm64-v8a")))
    }

    @Test fun httpAssetIsRejected() {
        val json = JSONObject(release("SmartTVSafety-0.4.10-arm64.apk"))
        val assets = json.getJSONArray("assets")
        assets.getJSONObject(0).put("browser_download_url", "http://github.com/untrusted.apk")
        assertNull(UpdateLogic.parseRelease(json.toString(), listOf("arm64-v8a")))
    }

    @Test fun missingSha256DigestIsRejected() {
        val json = JSONObject(release("SmartTVSafety-0.4.10-arm64.apk"))
        json.getJSONArray("assets").getJSONObject(0).put("digest", "")
        assertNull(UpdateLogic.parseRelease(json.toString(), listOf("arm64-v8a")))
    }
}

