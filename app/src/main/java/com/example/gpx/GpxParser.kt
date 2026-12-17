package com.example.gpx

import android.content.Context
import android.net.Uri
import android.util.Xml
import com.example.model.GpsPoint
import com.example.model.GpxTrack
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserException
import java.io.IOException
import java.io.InputStream
import java.util.Calendar
import java.util.GregorianCalendar
import java.util.TimeZone
import kotlin.math.abs

class GpxParseException(message: String, cause: Throwable? = null) : Exception(message, cause)

object GpxParser {

    private val ISO_TIME_REGEX = Regex(
        """^(\d{4})-(\d{2})-(\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})?$"""
    )

    fun parseFromUri(context: Context, uri: Uri, fileName: String): GpxTrack {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw GpxParseException("Unable to open GPX file $fileName")

        return stream.use { input ->
            parseFromStream(input, uri, fileName)
        }
    }

    fun parseFromStream(inputStream: InputStream, sourceUri: Uri, fileName: String): GpxTrack {
        val trackPoints = mutableListOf<GpsPoint>()
        val routePoints = mutableListOf<GpsPoint>()

        try {
            val parser = Xml.newPullParser().apply {
                setFeature(XmlPullParser.FEATURE_PROCESS_NAMESPACES, false)
                setInput(inputStream, "UTF-8")
            }

            var currentLat: Double? = null
            var currentLon: Double? = null
            var currentEle: Double? = null
            var currentTimeMs: Long? = null
            var inTrackPoint = false
            var inRoutePoint = false
            var currentTag: String? = null
            val textBuffer = StringBuilder()

            var eventType = parser.eventType
            while (eventType != XmlPullParser.END_DOCUMENT) {
                when (eventType) {
                    XmlPullParser.START_TAG -> {
                        val tag = parser.name?.lowercase()
                        textBuffer.setLength(0)
                        when (tag) {
                            "trkpt" -> {
                                inTrackPoint = true
                                currentLat = parser.getAttributeValue(null, "lat")?.toFiniteDouble()
                                currentLon = parser.getAttributeValue(null, "lon")?.toFiniteDouble()
                                currentEle = null
                                currentTimeMs = null
                            }
                            "rtept" -> {
                                inRoutePoint = true
                                currentLat = parser.getAttributeValue(null, "lat")?.toFiniteDouble()
                                currentLon = parser.getAttributeValue(null, "lon")?.toFiniteDouble()
                                currentEle = null
                                currentTimeMs = null
                            }
                            "ele", "time" -> {
                                if (inTrackPoint || inRoutePoint) {
                                    currentTag = tag
                                }
                            }
                        }
                    }

                    XmlPullParser.TEXT -> {
                        if (currentTag != null && (inTrackPoint || inRoutePoint)) {
                            textBuffer.append(parser.text)
                        }
                    }

                    XmlPullParser.END_TAG -> {
                        val tag = parser.name?.lowercase()
                        if (tag == currentTag && (inTrackPoint || inRoutePoint)) {
                            val value = textBuffer.toString().trim()
                            when (tag) {
                                "ele" -> currentEle = value.toFiniteDouble()
                                "time" -> currentTimeMs = parseIsoUtcMillis(value)
                            }
                            currentTag = null
                        } else if (tag == "trkpt" && inTrackPoint) {
                            buildPoint(currentLat, currentLon, currentEle, currentTimeMs)?.let {
                                trackPoints.add(it)
                            }
                            inTrackPoint = false
                        } else if (tag == "rtept" && inRoutePoint) {
                            buildPoint(currentLat, currentLon, currentEle, currentTimeMs)?.let {
                                routePoints.add(it)
                            }
                            inRoutePoint = false
                        }
                    }
                }
                eventType = parser.next()
            }
        } catch (exc: XmlPullParserException) {
            throw GpxParseException("Invalid GPX XML in $fileName: ${exc.message}", exc)
        } catch (exc: IOException) {
            throw GpxParseException("Failed to read GPX file $fileName: ${exc.message}", exc)
        }

        val points = (trackPoints.ifEmpty { routePoints })
            .sortedBy { it.timestampUtcMs }

        if (points.isEmpty()) {
            throw GpxParseException("GPX file $fileName contains no valid timestamped track points.")
        }

        var minLat = Double.POSITIVE_INFINITY
        var maxLat = Double.NEGATIVE_INFINITY
        var minLon = Double.POSITIVE_INFINITY
        var maxLon = Double.NEGATIVE_INFINITY
        var hasEle = false

        for (pt in points) {
            if (pt.latitude < minLat) minLat = pt.latitude
            if (pt.latitude > maxLat) maxLat = pt.latitude
            if (pt.longitude < minLon) minLon = pt.longitude
            if (pt.longitude > maxLon) maxLon = pt.longitude
            if (pt.elevation != null) hasEle = true
        }

        return GpxTrack(
            fileName = fileName,
            sourceUri = sourceUri,
            points = points,
            startUtcMs = points.first().timestampUtcMs,
            endUtcMs = points.last().timestampUtcMs,
            minLat = minLat,
            maxLat = maxLat,
            minLon = minLon,
            maxLon = maxLon,
            hasElevation = hasEle,
        )
    }

    private fun buildPoint(
        lat: Double?,
        lon: Double?,
        ele: Double?,
        timeMs: Long?,
    ): GpsPoint? {
        if (lat == null || lon == null || timeMs == null) return null
        if (abs(lat) > 90.0 || abs(lon) > 180.0) return null
        return GpsPoint(
            timestampUtcMs = timeMs,
            latitude = lat,
            longitude = lon,
            elevation = ele,
        )
    }

    fun parseIsoUtcMillis(raw: String): Long? {
        val match = ISO_TIME_REGEX.matchEntire(raw.trim()) ?: return null
        val year = match.groupValues[1].toIntOrNull() ?: return null
        val month = match.groupValues[2].toIntOrNull() ?: return null
        val day = match.groupValues[3].toIntOrNull() ?: return null
        val hour = match.groupValues[4].toIntOrNull() ?: return null
        val minute = match.groupValues[5].toIntOrNull() ?: return null
        val second = match.groupValues[6].toIntOrNull() ?: return null
        val fracStr = match.groupValues[7]
        val tzStr = match.groupValues[8]

        val millis = if (fracStr.isNotEmpty()) {
            fracStr.take(3).padEnd(3, '0').toIntOrNull() ?: 0
        } else {
            0
        }

        val cal = GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
            isLenient = false
            clear()
            set(year, month - 1, day, hour, minute, second)
            set(Calendar.MILLISECOND, millis)
        }

        val baseMs = try {
            cal.timeInMillis
        } catch (_: IllegalArgumentException) {
            return null
        }

        if (tzStr.isEmpty() || tzStr == "Z") {
            return baseMs
        }

        val sign = if (tzStr[0] == '+') 1L else -1L
        val digits = tzStr.substring(1).replace(":", "")
        if (digits.length < 4) return null
        val tzHours = digits.substring(0, 2).toLongOrNull() ?: return null
        val tzMinutes = digits.substring(2, 4).toLongOrNull() ?: return null
        val offsetMs = sign * ((tzHours * 60L) + tzMinutes) * 60_000L
        return baseMs - offsetMs
    }

    private fun String.toFiniteDouble(): Double? {
        val v = toDoubleOrNull() ?: return null
        return if (v.isFinite()) v else null
    }
}

class GpxTrackIndex(private val points: List<GpsPoint>) {

    fun findNearest(targetUtcMs: Long, maxDeltaMs: Long): Pair<GpsPoint, Long>? {
        if (points.isEmpty()) return null

        var low = 0
        var high = points.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (points[mid].timestampUtcMs < targetUtcMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }

        var bestPoint: GpsPoint? = null
        var bestDelta = Long.MAX_VALUE

        if (low > 0) {
            val prev = points[low - 1]
            val d = abs(prev.timestampUtcMs - targetUtcMs)
            if (d < bestDelta) {
                bestDelta = d
                bestPoint = prev
            }
        }
        if (low < points.size) {
            val curr = points[low]
            val d = abs(curr.timestampUtcMs - targetUtcMs)
            if (d < bestDelta) {
                bestDelta = d
                bestPoint = curr
            }
        }

        val matched = bestPoint ?: return null
        return if (bestDelta <= maxDeltaMs) {
            matched to bestDelta
        } else {
            null
        }
    }
}
