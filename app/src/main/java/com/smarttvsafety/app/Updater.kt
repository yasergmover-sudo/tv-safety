package com.smarttvsafety.app

import android.app.Activity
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
    /** versionCode from the release body. The downloaded APK is checked independently. */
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
    /** Every URL that leads to a download or a signer asset must point at this repository's GitHub host. */
    fun isAllowedReleaseUrl(url: String?): Boolean = url != null && url.startsWith("https://github.com/")

    /** Compare by versionCode, which is what Android actually uses to decide an update is newer. */
    fun newerCode(remote: Int?, localCode: Long): Boolean = remote != null && remote.toLong() > localCode

    /** A release's version name is for display only. A missing or malformed code cannot establish an upgrade. */
    fun offerNewer(info: UpdateInfo, installedCode: Long): Boolean = newerCode(info.versionCode, installedCode)

    fun signerVerdict(published: String?, installed: String?): SignerVerdict = when {
        published == null || installed == null -> SignerVerdict.UNAVAILABLE
        published != installed -> SignerVerdict.MISMATCH
        else -> SignerVerdict.MATCH
    }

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
        if (!isAllowedReleaseUrl(url)) return null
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
            ?.takeIf(UpdateLogic::isAllowedReleaseUrl)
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

/** How a download ended: a verified file, or the reason it stopped. */
sealed interface DownloadResult {
    data class Ok(val file: File) : DownloadResult
    data class Failed(val failure: DownloadFailure) : DownloadResult
}

enum class SignerVerdict { MATCH, MISMATCH, UNAVAILABLE }

/** Keeps an ETag only together with the usable release it describes. Confine to the check worker. */
internal class ReleaseFetcher(
    private val openConnection: () -> HttpURLConnection = {
        URL(Updater.LATEST_URL).openConnection() as HttpURLConnection
    },
) {
    private var cached: Pair<String, UpdateInfo>? = null

    fun fetch(supportedAbis: List<String>): UpdateInfo? = try {
        val c = openConnection()
        try {
            c.connectTimeout = 8000; c.readTimeout = 8000; c.useCaches = false
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.setRequestProperty("User-Agent", "tv-safety-update-check")
            cached?.let { c.setRequestProperty("If-None-Match", it.first) }
            when (c.responseCode) {
                HttpURLConnection.HTTP_OK -> {
                    val info = UpdateLogic.parseRelease(c.inputStream.bufferedReader().use { it.readText() }, supportedAbis)
                    val etag = c.getHeaderField("ETag")
                    cached = if (info != null && !etag.isNullOrBlank()) etag to info else null
                    info
                }
                HttpURLConnection.HTTP_NOT_MODIFIED -> cached?.second
                else -> null
            }
        } finally { c.disconnect() }
    } catch (_: Exception) { null }
}

/** Network part. Every call blocks; use a worker, never the camera or UI thread. */
object Updater {
    // Public, unauthenticated GitHub API. Sends no cookies, token, device/user/install id or app version.
    const val LATEST_URL = "https://api.github.com/repos/yasergmover-sudo/tv-safety/releases/latest"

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
        if (!UpdateLogic.isAllowedReleaseUrl(u)) return null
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

    /**
     * The screens to try, in order: this app's own page first, and the generic lists only as a
     * fallback for devices that have no page of their own.
     */
    fun unknownSourcesIntents(pkg: String): List<Intent> = listOf(
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$pkg")),
        Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES),
        Intent(Settings.ACTION_SECURITY_SETTINGS),
        Intent(Settings.ACTION_SETTINGS),
    )

    /** The first candidate this device can actually open, or null when none of them resolves. */
    fun firstAvailable(candidates: List<Intent>, resolves: (Intent) -> Boolean): Intent? =
        candidates.firstOrNull(resolves)

    /**
     * Takes him straight to the per-app «install unknown apps» page. The generic screens are tried
     * only when this device has no page for the app, so a blocked install never leaves him hunting.
     */
    fun openUnknownSources(activity: Activity): Boolean {
        val intent = firstAvailable(unknownSourcesIntents(activity.packageName)) {
            activity.packageManager.resolveActivity(it, 0) != null
        } ?: return false
        return try {
            activity.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    /** Resume only the exact asset, and hand off only a fully verified upgrade. */
    @Synchronized
    fun download(ctx: Context, info: UpdateInfo, onProgress: (Long, Long) -> Unit): File? =
        when (val r = downloadWithReason(ctx, info, onProgress)) {
            is DownloadResult.Ok -> r.file
            is DownloadResult.Failed -> null
        }

    /**
     * The same download, but it says why it stopped, so the screen can tell him in plain Arabic
     * instead of dropping him back to settings. Resume, hash and signer checks are unchanged.
     */
    @Synchronized
    fun downloadWithReason(ctx: Context, info: UpdateInfo, onProgress: (Long, Long) -> Unit): DownloadResult {
        return try {
            if (!UpdateLogic.isAllowedReleaseUrl(info.apkUrl)) return DownloadResult.Failed(DownloadFailure.SERVER)
            val dir = File(ctx.cacheDir, "updates").apply { mkdirs() }
            val part = File(dir, "${info.sha256}.apk.part")
            val out = File(dir, "${info.sha256}.apk")
            if (out.isFile && out.length() == info.size && sha256(out) == info.sha256 && isValidUpgrade(ctx, out)) {
                return DownloadResult.Ok(out)
            }
            if (out.exists()) out.delete()
            // Only a part file longer than the asset is unusable. Anything shorter is a resume point and is kept.
            if (part.exists() && part.length() > info.size) part.delete()
            val have = if (part.exists()) part.length() else 0L
            if (have < info.size) {
                val c = URL(info.apkUrl).openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 30000
                if (have > 0) c.setRequestProperty("Range", "bytes=$have-")
                try {
                    val code = c.responseCode
                    if (code == 416 && have > 0) {
                        // The server cannot resume this file at all. A clean start is the only way forward.
                        part.delete()
                        return DownloadResult.Failed(DownloadFailure.SERVER)
                    }
                    val step = ResumePlan.step(have, code, ResumePlan.contentRangeStart(c.getHeaderField("Content-Range")))
                    if (step !is ResumeStep.Append) {
                        // Nothing was written and nothing was thrown away: the next attempt resumes here.
                        return DownloadResult.Failed(DownloadFailure.SERVER)
                    }
                    // The bar starts at what is already on disk and only ever moves forward from there.
                    val outcome = ResumeTransfer.receive(c.inputStream, part, have, info.size, step, onProgress)
                    if (outcome.total > info.size) { part.delete(); return DownloadResult.Failed(DownloadFailure.VERIFY) }
                } finally { c.disconnect() }
            }
            // A short file is kept for the next attempt; it is a dropped connection, not a bad asset.
            if (part.length() != info.size) return DownloadResult.Failed(DownloadFailure.NETWORK)
            if (sha256(part) != info.sha256) { part.delete(); return DownloadResult.Failed(DownloadFailure.VERIFY) }
            if (!part.renameTo(out)) return DownloadResult.Failed(DownloadFailure.DISK)
            if (isValidUpgrade(ctx, out)) DownloadResult.Ok(out) else { out.delete(); DownloadResult.Failed(DownloadFailure.INCOMPATIBLE) }
        } catch (_: java.io.IOException) {
            DownloadResult.Failed(DownloadFailure.NETWORK)
        } catch (_: Exception) {
            DownloadResult.Failed(DownloadFailure.UNKNOWN)
        }
    }

    /** The verified file already on disk for this release, if an earlier transfer finished. */
    fun existingFile(ctx: Context, info: UpdateInfo): File? {
        if (!UpdateLogic.isAllowedReleaseUrl(info.apkUrl)) return null
        val out = File(File(ctx.cacheDir, "updates"), "${info.sha256}.apk")
        return if (out.isFile && out.length() == info.size && sha256(out) == info.sha256 && isValidUpgrade(ctx, out)) out else null
    }

    private fun sha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { ins ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = ins.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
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
        val base = Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        val installer = installerPackageFor(ctx.packageManager, base)
        return if (installer != null) base.setPackage(installer)
        else Intent.createChooser(base, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    /** The system installer package if it is present, else null so the chooser can ask. */
    internal fun installerPackageFor(pm: PackageManager, intent: Intent): String? {
        for (pkg in INSTALLER_PACKAGES) {
            val probe = Intent(intent).setPackage(pkg)
            if (pm.resolveActivity(probe, 0) != null) return pkg
        }
        return null
    }

    internal val INSTALLER_PACKAGES = listOf("com.android.packageinstaller", "com.google.android.packageinstaller")
    fun canInstall(ctx: Context) = ctx.packageManager.canRequestPackageInstalls()
}

