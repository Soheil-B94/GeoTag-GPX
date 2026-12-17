package com.example

import android.net.Uri
import com.example.exif.ExifGpsProcessor
import com.example.gpx.GpxParser
import com.example.gpx.GpxTrackIndex
import com.example.model.PhotoLogEntry
import com.example.model.PhotoProcessOutcome
import com.example.model.ProcessingStats
import com.example.util.LogFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GeoTagLogicTest {

    @Test
    fun `parse GPX track points and match nearest within max delta`() {
        val gpxXml = """
            <?xml version="1.0" encoding="UTF-8"?>
            <gpx version="1.1" creator="test">
              <trk>
                <trkseg>
                  <trkpt lat="37.774900" lon="-122.419400">
                    <ele>15.5</ele>
                    <time>2026-06-01T10:00:00Z</time>
                  </trkpt>
                  <trkpt lat="37.775500" lon="-122.418000">
                    <ele>22.0</ele>
                    <time>2026-06-01T10:02:00Z</time>
                  </trkpt>
                </trkseg>
              </trk>
            </gpx>
        """.trimIndent()

        val track = GpxParser.parseFromStream(
            inputStream = ByteArrayInputStream(gpxXml.toByteArray(Charsets.UTF_8)),
            sourceUri = Uri.parse("content://test/track.gpx"),
            fileName = "track.gpx",
        )

        assertEquals(2, track.points.size)
        assertTrue(track.hasElevation)

        val index = GpxTrackIndex(track.points)

        // Camera clock in UTC-5 (+5h offset to UTC): 05:01:40 local -> 10:01:40 UTC -> nearest is 10:02:00 (20s delta)
        val photoUtcMs = ExifGpsProcessor.parseDateTimeOriginalToUtcMs(
            raw = "2026:06:01 05:01:40",
            timeOffsetMs = 5 * 3_600_000L,
        )
        assertNotNull(photoUtcMs)

        val match = index.findNearest(photoUtcMs!!, maxDeltaMs = 5 * 60_000L)
        assertNotNull(match)
        assertEquals(37.7755, match!!.first.latitude, 1e-6)
        assertEquals(20_000L, match.second)

        // Outside 5-minute window -> null
        val farUtcMs = ExifGpsProcessor.parseDateTimeOriginalToUtcMs(
            raw = "2026:06:01 12:00:00",
            timeOffsetMs = 0L,
        )!!
        assertNull(index.findNearest(farUtcMs, maxDeltaMs = 5 * 60_000L))
    }

    @Test
    fun `log formatter produces expected summary block`() {
        val stats = ProcessingStats(
            total = 4,
            added = 2,
            replaced = 1,
            skipped = 1,
            noMatch = 0,
            errors = 0,
        )
        val logText = LogFormatter.formatRunLog(
            startedAtMs = 1_780_000_000_000L,
            entries = listOf(
                PhotoLogEntry("IMG_001.JPG", "Added", PhotoProcessOutcome.ADDED),
                PhotoLogEntry("IMG_002.JPG", "Skipped (User)", PhotoProcessOutcome.SKIPPED_USER),
            ),
            stats = stats,
        )

        assertTrue(logText.contains("IMG_001.JPG\nAdded"))
        assertTrue(logText.contains("Total Photos : 4"))
        assertTrue(logText.contains("GPS Added    : 2"))
        assertTrue(logText.contains("GPS Replaced : 1"))
        assertTrue(logText.contains("Skipped      : 1"))
    }
}
