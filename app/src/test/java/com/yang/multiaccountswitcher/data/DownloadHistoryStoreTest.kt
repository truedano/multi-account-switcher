package com.yang.multiaccountswitcher.data

import android.net.Uri
import com.yang.multiaccountswitcher.ui.DownloadItemStatus
import com.yang.multiaccountswitcher.ui.DownloadRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class DownloadHistoryStoreTest {

    @Test
    fun encodeAndDecode_roundTripsValidRecordsAndSanitizesUriScheme() {
        val records = listOf(
            DownloadRecord(
                id = "blob:abc",
                filename = "video.mp4",
                status = DownloadItemStatus.COMPLETED,
                bytesDownloaded = 1024L,
                totalBytes = 2048L,
                uri = Uri.parse("content://media/external/downloads/123"),
                mimeType = "video/mp4",
                updatedAtMillis = 100L,
            ),
            DownloadRecord(
                id = "blob:bad-uri",
                filename = "bad.txt",
                status = DownloadItemStatus.COMPLETED,
                uri = Uri.parse("file:///etc/passwd"),
                updatedAtMillis = 200L,
            ),
            DownloadRecord(
                id = "blob:interrupted",
                filename = "half.mp4",
                status = DownloadItemStatus.IN_PROGRESS,
                updatedAtMillis = 300L,
            ),
            DownloadRecord(
                id = "dm:42",
                filename = "system.zip",
                status = DownloadItemStatus.IN_PROGRESS,
                updatedAtMillis = 400L,
            ),
        )

        val json = DownloadHistoryStore.encode(records)
        assertTrue(!json.contains("file:///etc/passwd"))

        val decoded = DownloadHistoryStore.decode(json, interruptedMessage = "Interrupted")
        assertEquals(4, decoded.size)

        assertEquals(DownloadItemStatus.COMPLETED, decoded[0].status)
        assertEquals("content://media/external/downloads/123", decoded[0].uri.toString())

        assertNull(decoded[1].uri)

        assertEquals(DownloadItemStatus.FAILED, decoded[2].status)
        assertEquals("Interrupted", decoded[2].errorMessage)

        assertEquals(DownloadItemStatus.IN_PROGRESS, decoded[3].status)
    }

    @Test
    fun decode_returnsEmptyOnMalformedJsonAndCapsMaxRecords() {
        assertTrue(DownloadHistoryStore.decode("{bad", "Interrupted").isEmpty())

        val many = (1..80).map { i ->
            DownloadRecord(
                id = "blob:$i",
                filename = "f$i.bin",
                status = DownloadItemStatus.COMPLETED,
                updatedAtMillis = i.toLong(),
            )
        }
        val json = DownloadHistoryStore.encode(many)
        val decoded = DownloadHistoryStore.decode(json, "Interrupted")
        assertEquals(DownloadHistoryStore.MAX_RECORDS, decoded.size)
    }
}
