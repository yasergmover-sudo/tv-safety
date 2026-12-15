package com.smarttvsafety.app

import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/** What the latest GitHub release offers. */
data class UpdateInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val size: Long,
    val sha256: String,
    /** versionCode from the release body, when the release states it. The real comparison happens on the APK. */
    val versionCode: Int? = null,
    /** The release's own SIGNER-SHA256.txt asset, checked before any download. */
    val signerUrl: String? = null,
)

/** Pure helpers (unit tested). */
object UpdateLogic {
    /** "v0.4.2" or "0.4.2" -> [0,4,2]; null if it is not a plain dotted number. */
    fun parseVersion(s: String): List<Int>? {
        val t = s.trim().removePrefix("v").removePrefix("V")
        if (!Regex("""\d+(\.\d+){0,3}""").matches(t)) return null
        return t.split(".").map { it.toIntOrNull() ?: return null }
    }
    /** true only when [remote] is strictly newer than [local]. Unparseable = false (never offer). */
    fun isNewer(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return false
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }
    /** Compare by versionCode, which is what Android actually uses to decide an update is newer. */
    fun newerCode(remote: Int?, localCode: Long): Boolean = remote != null && remote.toLong() > localCode

    /** Auto-check once a day: true on first run or when the last check is old enough. */
    fun shouldAutoCheck(lastCheckMs: Long, nowMs: Long, everyMs: Long = 24 * 3600_000L): Boolean =
        lastCheckMs <= 0L || nowMs - lastCheckMs >= everyMs

    /** The 64 hex digits from a SIGNER-SHA256.txt asset, or null when the file is not that. */
    fun parseSignerDigest(text: String?): String? =
        Regex("""[a-fA-F0-9]{64}""").find(text ?: "")?.value?.lowercase()

    /** SHA-256 of a certificate's encoded bytes, the same digest the release publishes. */
    fun certDigest(certBytes: ByteArray): String {
        val md = java.security.MessageDigest.getInstance("SHA-256")
        return md.digest(certBytes).joinToString("") { "%02x".format(it) }
    }

    internal fun matchesInstalledSigner(current: Set<String>, candidate: Set<String>): Boolean =
        current.isNotEmpty() && current == candidate

    /** One short line from the release body: first non-empty line, markdown marks removed, max 110 chars. */
    fun oneLine(body: String?): String {
        val line = (body ?: "").lineSequence().map { it.trim().trimStart('#', '-', '*', ' ') }.firstOrNull { it.isNotEmpty() } ?: ""
        return if (line.length > 110) line.take(107) + "..." else line
    }
    /** Parses the GitHub "latest release" JSON. Returns null for drafts, prereleases, missing ABI APKs or unverifiable assets. */
    fun parseRelease(json: String, supportedAbis: List<String>): UpdateInfo? {
        val o = JSONObject(json)
        if (o.optBoolean("draft") || o.optBoolean("prerelease")) return null
        val tag = o.optString("tag_name", "")
        if (parseVersion(tag) == null) return null
        val assets = o.optJSONArray("assets") ?: return null
        val byName = (0 until assets.length()).map { assets.getJSONObject(it) }
            .associateBy { it.optString("name") }
        val abiAssets = mapOf(
            "arm64-v8a" to "SmartTVSafety-${tag.removePrefix("v").removePrefix("V")}-arm64.apk",
            "armeabi-v7a" to "SmartTVSafety-${tag.removePrefix("v").removePrefix("V")}-arm32.apk",
            "x86_64" to "SmartTVSafety-${tag.removePrefix("v").removePrefix("V")}-x86_64.apk",
        )
        // Android reports supported ABIs in preference order. Never pick the first
        // APK in the GitHub asset list: that ordering is unrelated to this device.
        val selected = supportedAbis.asSequence()
            .mapNotNull { abiAssets[it] }
            .mapNotNull { byName[it] }
            .firstOrNull()
            ?: byName["SmartTVSafety-${tag.removePrefix("v").removePrefix("V")}-universal.apk"]
            ?: return null

        val url = selected.optString("browser_download_url", "")
        if (!url.startsWith("https://github.com/")) return null
        val size = selected.optLong("size", -1)
        if (size <= 0L) return null
        val digest = selected.optString("digest", "")
        // A release without a verifiable SHA-256 must not be offered as an update.
        val sha = if (digest.matches(Regex("(?i)^sha256:[a-f0-9]{64}$"))) {
            digest.substringAfter(':').lowercase()
        } else return null
        val body = o.optString("body")
        val code = Regex("""\(versionCode (\d+)\)""").find(body)?.groupValues?.get(1)?.toIntOrNull()
        val signerUrl = byName["SIGNER-SHA256.txt"]?.optString("browser_download_url", "")
            ?.takeIf { it.startsWith("https://github.com/") }
        return UpdateInfo(
            tag.removePrefix("v").removePrefix("V"),
            oneLine(body),
            url,
            size,
            sha,
            code,
            signerUrl,
        )
    }
}

/** Network part. Every call is blocking and must be run off the main thread, on its own executor (never the camera one). */
object Updater {
    // Public, unauthenticated GitHub API. Sends no cookies, no token, no device/user/install id, and no app version.
    const val LATEST_URL = "https://api.github.com/repos/yasergmover-sudo/tv-safety/releases/latest"

    /** Returns the release info, or null for ANY failure (offline, timeout, rate limit, bad JSON). One try, no retry. */
    fun fetchLatest(): UpdateInfo? = try {
        val c = URL(LATEST_URL).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
        c.setRequestProperty("Accept", "application/vnd.github+json")
        c.setRequestProperty("User-Agent", "tv-safety-update-check")
        try {
            if (c.responseCode == 200) {
                UpdateLogic.parseRelease(c.inputStream.bufferedReader().readText(), Build.SUPPORTED_ABIS.toList())
            } else null
        } finally { c.disconnect() }
    } catch (_: Throwable) { null }

    /**
     * The certificate digest of the installed app. Compared with the release's SIGNER-SHA256.txt
     * before anything is downloaded, so an APK that could never install is never fetched at all.
     */
    @Suppress("DEPRECATION")
    fun installedSignerSha256(ctx: Context): String? {
        return try {
        val modern = Build.VERSION.SDK_INT >= 28
        val flags = if (modern) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pkg = ctx.packageManager.getPackageInfo(ctx.packageName, flags)
        val sigs = if (modern) pkg.signingInfo?.apkContentsSigners else pkg.signatures
        sigs?.firstOrNull()?.let { UpdateLogic.certDigest(it.toByteArray()) }
    } catch (_: Throwable) { null }
    }

    /** Reads the small SIGNER-SHA256.txt next to the APK asset. 65 bytes, one request. */
    fun fetchSignerSha256(info: UpdateInfo): String? {
        return try {
        val u = info.signerUrl ?: return null
        val c = URL(u).openConnection() as HttpURLConnection
        c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
        try {
            if (c.responseCode == 200) UpdateLogic.parseSignerDigest(c.inputStream.bufferedReader().readText()) else null
        } finally { c.disconnect() }
    } catch (_: Throwable) { null }
    }

    /** The system screen where he can allow installs from this app, one tap away. */
    fun unknownSourcesIntent(ctx: Context): Intent =
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + ctx.packageName))

    /** Downloads to the app's private cache and checks size, sha256 (when GitHub gives it), package name and that it is newer. Returns the file or null. */
    fun download(ctx: Context, info: UpdateInfo, onProgress: (Int) -> Unit): File? {
        return try {
        val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
        val part = File(dir, "update.apk.part")
        val out = File(dir, "update.apk")
        // Another release, another file: start clean instead of appending to the wrong bytes.
        if (out.exists() && out.length() == info.size) out.delete()
        if (part.exists() && part.length() >= info.size) part.delete()
        var have = if (part.exists()) part.length() else 0L
        val c = URL(info.apkUrl).openConnection() as HttpURLConnection
        c.connectTimeout = 15000; c.readTimeout = 30000
        if (have > 0) c.setRequestProperty("Range", "bytes=" + have + "-")
        val code = c.responseCode
        if (have > 0 && code != 206) {           // server ignored the range: start over
            part.delete(); have = 0L
            c.disconnect()
            return download(ctx, info, onProgress)
        }
        if (code != 200 && code != 206) { c.disconnect(); return null }
        var total = have
        c.inputStream.use { ins -> java.io.FileOutputStream(part, have > 0).use { os ->
            val buf = ByteArray(64 * 1024); var last = -1
            while (true) {
                val n = ins.read(buf); if (n < 0) break
                os.write(buf, 0, n); total += n
                if (info.size > 0) { val p = (total * 100 / info.size).toInt(); if (p != last) { last = p; onProgress(p) } }
            }
        } }
        c.disconnect()
        if (total != info.size) return null            // partial: keep the .part file for the next attempt
        val md = MessageDigest.getInstance("SHA-256")
        part.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        val hex = md.digest().joinToString("") { "%02x".format(it) }
        if (hex != info.sha256) { part.delete(); return null }
        if (!part.renameTo(out)) { part.delete(); return null }
        if (isValidUpgrade(ctx, out)) out else { out.delete(); null }
    } catch (_: Throwable) { null }
    }

    @Suppress("DEPRECATION")
    private fun isValidUpgrade(ctx: Context, f: File): Boolean {
        val modern = Build.VERSION.SDK_INT >= 28
        val flags = if (modern) PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES
        val pm = ctx.packageManager
        val pi = pm.getPackageArchiveInfo(f.path, flags) ?: return false
        val cur = pm.getPackageInfo(ctx.packageName, flags)
        val candidateCode = if (modern) pi.longVersionCode else pi.versionCode.toLong()
        val currentCode = if (modern) cur.longVersionCode else cur.versionCode.toLong()
        fun signers(pkg: PackageInfo): Set<String> {
            val signatures = if (modern) pkg.signingInfo?.apkContentsSigners else pkg.signatures
            return signatures.orEmpty().map { it.toCharsString() }.toSet()
        }
        // This release line keeps one stable signing key. A key migration needs explicit setup,
        // not an installer dialog for an APK we already know cannot update this installation.
        return pi.packageName == ctx.packageName && candidateCode > currentCode &&
            UpdateLogic.matchesInstalledSigner(signers(cur), signers(pi))
    }

    /** Opens Android's own installer. The user still has to tap Install there. */
    fun installIntent(ctx: Context, apk: File): Intent {
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", apk)
        return Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
}

