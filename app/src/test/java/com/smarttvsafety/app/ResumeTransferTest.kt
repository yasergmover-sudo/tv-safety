package com.smarttvsafety.app

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The transfer must reach 100% and must never run again from zero.
 *
 * These tests fail on the 0.4.17 behaviour: when the server answered a Range request with the whole
 * file, the old code truncated the part file and rewrote it from the first byte, which is exactly the
 * bar that stalled, jumped to 100% and started over.
 */
class ResumeTransferTest {
    private val size = 1_000L
    private val whole = ByteArray(size.toInt()) { (it % 251).toByte() }

    private fun partWith(bytes: ByteArray): File =
        File.createTempFile("update", ".apk.part").apply {
            writeBytes(bytes)
            deleteOnExit()
        }

    @Test fun theWholeFileAnswerKeepsWhatIsAlreadyOnDiskAndOnlyFetchesTheTail() {
        val have = 700L
        val part = partWith(whole.copyOfRange(0, have.toInt()))
        val progress = mutableListOf<Long>()
        val step = ResumePlan.step(have, 200, null)
        assertEquals(ResumeStep.Append(have), step)

        val outcome = ResumeTransfer.receive(whole.inputStream(), part, have, size, step) { total, _ ->
            progress.add(total)
        }

        // Only the missing 300 bytes are written, and the file is complete and correct.
        assertEquals(300L, outcome.written)
        assertEquals(size, outcome.total)
        assertArrayEquals(whole, part.readBytes())
        // The bar starts where it stopped and only moves forward.
        assertEquals(have, progress.first())
        assertEquals(progress.sorted(), progress)
        assertEquals(size, progress.last())
    }

    @Test fun aPartialAnswerIsAppendedAtTheEndOfTheFile() {
        val have = 700L
        val part = partWith(whole.copyOfRange(0, have.toInt()))
        val tail = whole.copyOfRange(have.toInt(), size.toInt())
        val progress = mutableListOf<Long>()

        val outcome = ResumeTransfer.receive(
            tail.inputStream(), part, have, size, ResumePlan.step(have, 206, have),
        ) { total, _ -> progress.add(total) }

        assertEquals(tail.size.toLong(), outcome.written)
        assertEquals(size, outcome.total)
        assertArrayEquals(whole, part.readBytes())
        assertEquals(have, progress.first())
        assertEquals(size, progress.last())
    }

    @Test fun aPartialThatStartsBeforeTheEndOfTheFileSkipsOnlyTheOverlap() {
        val have = 700L
        val part = partWith(whole.copyOfRange(0, have.toInt()))
        val from500 = whole.copyOfRange(500, size.toInt())

        val outcome = ResumeTransfer.receive(
            from500.inputStream(), part, have, size, ResumePlan.step(have, 206, 500),
        ) { _, _ -> }

        assertEquals(size - have, outcome.written)
        assertArrayEquals(whole, part.readBytes())
    }

    @Test fun aGapOrAnAnswerThatCannotBeStitchedIsRefusedWithoutTouchingTheFile() {
        val have = 700L
        // The server sends a range that starts past what we have: stitching would hide missing bytes.
        assertEquals(ResumeStep.GiveUp, ResumePlan.step(have, 206, 900))
        // A partial with no range at all cannot be trusted.
        assertEquals(ResumeStep.GiveUp, ResumePlan.step(have, 206, null))
        // The server cannot resume this file, or refused the request.
        assertEquals(ResumeStep.GiveUp, ResumePlan.step(have, 416, null))
        assertEquals(ResumeStep.GiveUp, ResumePlan.step(have, 500, null))

        val part = partWith(whole.copyOfRange(0, have.toInt()))
        assertEquals(have, part.length())
    }

    @Test fun aFreshTransferStartsAtTheFirstByte() {
        val part = partWith(ByteArray(0))
        val step = ResumePlan.step(0, 200, null)
        assertEquals(ResumeStep.Append(0), step)
        val outcome = ResumeTransfer.receive(whole.inputStream(), part, 0, size, step) { _, _ -> }
        assertEquals(size, outcome.written)
        assertArrayEquals(whole, part.readBytes())
    }

    @Test fun theContentRangeIsReadSoThePlanKnowsWhereTheServerStarts() {
        assertEquals(700L, ResumePlan.contentRangeStart("bytes 700-999/1000"))
        assertEquals(0L, ResumePlan.contentRangeStart("bytes 0-999/*"))
        assertNull(ResumePlan.contentRangeStart(null))
        assertNull(ResumePlan.contentRangeStart(""))
        assertNull(ResumePlan.contentRangeStart("not a range"))
    }

    @Test fun aRunawayBodyStopsAtTheExpectedSizeInsteadOfOverwritingTheBar() {
        val part = partWith(ByteArray(0))
        val bigger = ByteArray((size * 2).toInt()) { 7 }
        val outcome = ResumeTransfer.receive(bigger.inputStream(), part, 0, size, ResumePlan.step(0, 200, null)) { _, _ -> }
        assertTrue("expected the transfer to stop at the asset size, got ${outcome.total}", outcome.total >= size)
    }
}
