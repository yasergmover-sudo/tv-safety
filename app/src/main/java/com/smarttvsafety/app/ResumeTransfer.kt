package com.smarttvsafety.app

import java.io.File
import java.io.InputStream
import java.io.OutputStream

/**
 * How the bytes arriving now line up with the part file already on disk.
 *
 * This is the one place that decides whether a transfer continues or starts again, because the
 * symptom he reported (a bar that stalls near the end and then runs from zero) came from a
 * re-download that quietly overwrote the part file. Nothing here ever throws bytes away that are
 * already correct: a server that answers a Range request with the whole file is handled by
 * skipping the prefix, not by truncating the file.
 */
sealed interface ResumeStep {
    /** Keep every byte on disk and skip [skip] bytes of the response body before appending. */
    data class Append(val skip: Long) : ResumeStep

    /** The response cannot be stitched onto what is on disk. The part file is left untouched. */
    data object GiveUp : ResumeStep
}

object ResumePlan {
    /** "bytes 7340032-57671679/57671680" -> 7340032. Null when the header is missing or not that shape. */
    fun contentRangeStart(header: String?): Long? {
        val m = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""").find(header ?: "") ?: return null
        return m.groupValues[1].toLongOrNull()
    }

    /**
     * @param have bytes already in the part file.
     * @param code the HTTP status of this attempt.
     * @param rangeStart the first byte the server says it is sending, when it says so.
     */
    fun step(have: Long, code: Int, rangeStart: Long?): ResumeStep = when {
        // The server ignored the Range header and sent the whole asset. Skip what we already have
        // instead of rewriting it: the bar holds at its real position and no byte is fetched twice.
        code == 200 -> ResumeStep.Append(have.coerceAtLeast(0L))
        code == 206 -> when {
            rangeStart == null -> ResumeStep.GiveUp      // a partial with no range cannot be trusted
            rangeStart == have -> ResumeStep.Append(0L)
            rangeStart in 0 until have -> ResumeStep.Append(have - rangeStart)
            else -> ResumeStep.GiveUp                     // a gap: never stitch over missing bytes
        }
        else -> ResumeStep.GiveUp
    }
}

/**
 * Writes a response body onto the part file. Pure file and stream work, so a fake response can
 * prove the transfer never rewinds, without a socket or a device.
 */
object ResumeTransfer {
    /** [total] is the size of the file now on disk; [written] counts only the bytes appended this time. */
    data class Outcome(val total: Long, val written: Long)

    private const val BUFFER = 64 * 1024

    fun receive(
        input: InputStream,
        part: File,
        have: Long,
        size: Long,
        step: ResumeStep,
        onProgress: (Long, Long) -> Unit,
    ): Outcome {
        require(step is ResumeStep.Append) { "only an append can be written" }
        // The part file is the record of what we have; never open it for truncation here.
        var total = part.length().coerceAtLeast(0L)
        if (total > size) total = have.coerceIn(0L, size)
        var skip = step.skip
        var written = 0L
        onProgress(total, size)
        part.parentFile?.mkdirs()
        input.use { ins ->
            OutputStreamFor(part, append = true).use { os ->
                val buf = ByteArray(BUFFER)
                while (true) {
                    val n = ins.read(buf)
                    if (n < 0) break
                    if (skip > 0) {
                        val drop = minOf(skip, n.toLong()).toInt()
                        skip -= drop
                        if (drop == n) continue
                        // The skipped bytes are already on disk: they are not counted twice.
                        os.write(buf, drop, n - drop)
                        written += n - drop
                        total += n - drop
                    } else {
                        os.write(buf, 0, n)
                        written += n
                        total += n
                    }
                    onProgress(total, size)
                    if (total > size) break   // a runaway body: the caller discards the part
                }
            }
        }
        return Outcome(total, written)
    }

    @Suppress("FunctionName")
    private fun OutputStreamFor(file: File, append: Boolean): OutputStream = java.io.FileOutputStream(file, append)
}
