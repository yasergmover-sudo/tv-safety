package com.smarttvsafety.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The figures he watches, the hold-and-resume rule, and the record that outlives the process. */
class DownloadTransferTest {
    private val megabyte = 1024L * 1024L

    @Test fun theScreenShowsMegabytesOutOfTheTotalAndTheSpeed() {
        assertEquals("١٢٫٥ ميجا", TransferFormat.megabytes(13_107_200L))
        assertEquals("١٢٫٥ ميجا من ٥٧٫٢ ميجا", TransferFormat.downloadedOfTotal(13_107_200L, 60_000_000L))
        assertEquals("١٫٥ ميجا/ث", TransferFormat.speed(1_572_864L))
        assertEquals("٤٥٠ كيلو/ث", TransferFormat.speed(460_800L))
        assertEquals("—", TransferFormat.speed(0L))
    }

    @Test fun thePercentageComesFromTheBytesAndNeverLeavesTheBar() {
        assertEquals(0, TransferFormat.percent(0L, 100L))
        assertEquals(50, TransferFormat.percent(50L, 100L))
        assertEquals(100, TransferFormat.percent(200L, 100L))
        assertEquals(0, TransferFormat.percent(10L, 0L))
    }

    @Test fun theSpeedFollowsRealBytesAndFallsBackToZeroWhenNothingArrives() {
        val meter = SpeedMeter(windowMs = 2_000L)
        assertEquals(0L, meter.sample(0L, 1_000L))
        assertEquals(0L, meter.sample(0L, 2_000L))
        // 1 MB in one second.
        val first = meter.sample(megabyte, 2_500L)
        assertTrue("expected a real speed, got $first", first > 0L)
        // No new bytes: the line has gone quiet.
        assertEquals(0L, meter.sample(megabyte, 4_600L))
    }

    @Test fun aDroppedLineIsHeldAndEverythingElseIsAFailure() {
        assertTrue(DownloadRetry.hold(DownloadFailure.NETWORK))
        assertFalse(DownloadRetry.hold(DownloadFailure.VERIFY))
        assertFalse(DownloadRetry.hold(DownloadFailure.DISK))
        assertFalse(DownloadRetry.hold(DownloadFailure.INCOMPATIBLE))
        assertFalse(DownloadRetry.hold(DownloadFailure.SERVER))
        // Backing off, but never so long that a line that comes back waits half a minute.
        assertEquals(4_000L, DownloadRetry.delayMs(1))
        assertEquals(30_000L, DownloadRetry.delayMs(9))
        assertTrue(DownloadRetry.MAX_ATTEMPTS > 10)
    }

    @Test fun theRecordSurvivesARestartAndKeepsTheAddressItWasDownloadingFrom() {
        val info = UpdateInfo("0.4.17", "", "https://github.com/x/y.apk", 60_000_000L, "a".repeat(64), 23, "https://github.com/x/s.txt")
        val record = DownloadRecord.of(info, DownloadRecord.RUNNING)
        val back = DownloadRecord.fromJson(record.toJson())!!
        assertEquals(info.version, back.versionName)
        assertEquals(info.apkUrl, back.apkUrl)
        assertEquals(info.size, back.size)
        assertEquals(info.sha256, back.sha256)
        assertEquals(info.signerUrl, back.signerUrl)
        assertEquals(DownloadRecord.RUNNING, back.state)
        assertEquals(info, back.toInfo())
    }

    @Test fun aBrokenRecordIsIgnoredRatherThanTrusted() {
        assertNull(DownloadRecord.fromJson(null))
        assertNull(DownloadRecord.fromJson(""))
        assertNull(DownloadRecord.fromJson("not json"))
        assertNull(DownloadRecord.fromJson("""{"versionName":"0.4.17","apkUrl":"http://insecure/x.apk","size":10}"""))
        assertNull(DownloadRecord.fromJson("""{"versionName":"","apkUrl":"https://github.com/x.apk","size":10}"""))
        assertNull(DownloadRecord.fromJson("""{"versionName":"0.4.17","apkUrl":"https://github.com/x.apk","size":0}"""))
    }

    @Test fun aFailureRecordCarriesItsReason() {
        val info = UpdateInfo("0.4.17", "", "https://github.com/x/y.apk", 10L, "b".repeat(64), 23)
        val back = DownloadRecord.fromJson(DownloadRecord.of(info, DownloadRecord.FAILED, DownloadFailure.VERIFY).toJson())!!
        assertEquals(DownloadRecord.FAILED, back.state)
        assertEquals(DownloadFailure.VERIFY.name, back.failure)
    }
}
