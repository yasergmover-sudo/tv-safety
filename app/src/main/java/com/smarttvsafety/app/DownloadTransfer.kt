package com.smarttvsafety.app

import org.json.JSONObject

/**
 * Where a download stands. The service writes it, the screen reads it, and it is persisted so a
 * download can be shown again after the app was closed.
 */
sealed interface DownloadUiState {
    val version: String

    data class Running(
        override val version: String,
        val bytes: Long,
        val total: Long,
        val bytesPerSecond: Long,
        val waitingForNetwork: Boolean,
    ) : DownloadUiState

    data class Ready(override val version: String) : DownloadUiState

    data class Failed(override val version: String, val failure: DownloadFailure) : DownloadUiState
}

/** Transfer figures, written so he can watch them move. */
object TransferFormat {
    /** 12.4 ميجا · من 57.3 ميجا */
    fun megabytes(bytes: Long): String = "${oneDecimal(bytes.toDouble() / (1024.0 * 1024.0))} ميجا"

    fun downloadedOfTotal(bytes: Long, total: Long): String = "${megabytes(bytes)} من ${megabytes(total)}"

    /** Below a megabyte per second the speed reads in kilobytes, which is what he will see on a weak line. */
    fun speed(bytesPerSecond: Long): String = when {
        bytesPerSecond <= 0L -> "—"
        bytesPerSecond < 1024L * 1024L -> "${bytesPerSecond / 1024} كيلو/ث"
        else -> "${oneDecimal(bytesPerSecond.toDouble() / (1024.0 * 1024.0))} ميجا/ث"
    }

    fun percent(bytes: Long, total: Long): Int =
        if (total <= 0L) 0 else ((bytes * 100L) / total).coerceIn(0L, 100L).toInt()

    private fun oneDecimal(v: Double): String {
        val tenths = Math.round(v * 10.0)
        return "${tenths / 10}.${Math.abs(tenths % 10)}"
    }
}

/**
 * Bytes per second over a short window, so one slow packet does not make the number jump around.
 * Pure: it is fed (bytes, now) and answers, which is what makes it testable without a socket.
 */
class SpeedMeter(private val windowMs: Long = 2_000L) {
    private val samples = ArrayDeque<Pair<Long, Long>>()

    fun reset() = samples.clear()

    fun sample(bytes: Long, nowMs: Long): Long {
        samples.addLast(nowMs to bytes)
        while (samples.size > 2 && nowMs - samples.first().first > windowMs) samples.removeFirst()
        val first = samples.first()
        val elapsed = nowMs - first.first
        if (elapsed < 500L) return lastSpeed
        val delta = bytes - first.second
        if (delta <= 0L) return 0L
        lastSpeed = (delta * 1000L) / elapsed
        return lastSpeed
    }

    private var lastSpeed = 0L
}

/** A dropped line is not a failure: the partial file stays and the transfer picks up where it stopped. */
object DownloadRetry {
    const val MAX_ATTEMPTS = 60

    fun hold(failure: DownloadFailure): Boolean = failure == DownloadFailure.NETWORK

    /** 2s, 4s, 8s ... capped at 30s, so a line that comes back is used straight away. */
    fun delayMs(attempt: Int): Long {
        val step = 1L shl attempt.coerceIn(1, 4)
        return (2_000L * step).coerceAtMost(30_000L)
    }
}

/**
 * The record that outlives the process. It is what lets the app reopen onto a download that is still
 * running instead of starting from nothing.
 */
data class DownloadRecord(
    val versionName: String,
    val versionCode: Int,
    val apkUrl: String,
    val size: Long,
    val sha256: String,
    val signerUrl: String?,
    val state: String,
    val failure: String? = null,
) {
    fun toInfo(): UpdateInfo = UpdateInfo(versionName, "", apkUrl, size, sha256, versionCode, signerUrl)

    fun toJson(): String = JSONObject().apply {
        put("versionName", versionName)
        put("versionCode", versionCode)
        put("apkUrl", apkUrl)
        put("size", size)
        put("sha256", sha256)
        put("signerUrl", signerUrl ?: JSONObject.NULL)
        put("state", state)
        put("failure", failure ?: JSONObject.NULL)
    }.toString()

    companion object {
        const val RUNNING = "running"
        const val READY = "ready"
        const val FAILED = "failed"

        fun of(info: UpdateInfo, state: String, failure: DownloadFailure? = null) = DownloadRecord(
            versionName = info.version,
            versionCode = info.versionCode ?: 0,
            apkUrl = info.apkUrl,
            size = info.size,
            sha256 = info.sha256,
            signerUrl = info.signerUrl,
            state = state,
            failure = failure?.name,
        )

        fun fromJson(text: String?): DownloadRecord? {
            if (text.isNullOrBlank()) return null
            return try {
                val o = JSONObject(text)
                val name = o.optString("versionName")
                val url = o.optString("apkUrl")
                val sha = o.optString("sha256")
                val size = o.optLong("size", 0L)
                if (name.isEmpty() || !url.startsWith("https://") || size <= 0L) return null
                DownloadRecord(
                    versionName = name,
                    versionCode = o.optInt("versionCode", 0),
                    apkUrl = url,
                    size = size,
                    sha256 = sha,
                    signerUrl = o.optString("signerUrl").takeIf { it.startsWith("https://") },
                    state = o.optString("state", FAILED),
                    failure = o.optString("failure").takeIf { it.isNotEmpty() && it != "null" },
                )
            } catch (_: Exception) {
                null
            }
        }
    }
}

/** In-process channel between the download service and the screen. */
object DownloadCenter {
    @Volatile var state: DownloadUiState? = null
        private set
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<(DownloadUiState?) -> Unit>()

    fun publish(next: DownloadUiState?) {
        state = next
        listeners.forEach { listener -> runCatching { listener(next) } }
    }

    fun listen(listener: (DownloadUiState?) -> Unit) {
        listeners.add(listener)
        listener(state)
    }

    fun stopListening(listener: (DownloadUiState?) -> Unit) {
        listeners.remove(listener)
    }

    fun clear() {
        listeners.clear()
        state = null
    }
}
