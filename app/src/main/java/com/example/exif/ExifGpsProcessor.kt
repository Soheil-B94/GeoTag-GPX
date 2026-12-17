package com.example.exif

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.documentfile.provider.DocumentFile
import androidx.exifinterface.media.ExifInterface
import com.example.model.GpsPoint
import com.example.model.PhotoMetadata
import com.example.model.PhotoProcessOutcome
import com.example.model.TaggedPhotoRecord
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.GregorianCalendar
import java.util.Locale
import java.util.TimeZone

class ExifProcessingException(message: String, cause: Throwable? = null) : Exception(message, cause)

object ExifGpsProcessor {

    private val DATETIME_ORIGINAL_REGEX = Regex(
        """^(\d{4})[:\-](\d{2})[:\-](\d{2})[T ](\d{2}):(\d{2}):(\d{2})(?:\.(\d+))?(Z|[+-]\d{2}:?\d{2})?$"""
    )

    private val XMP_GPS_TAG_REGEX = Regex(
        """<exif:GPS[^>]*>.*?</exif:GPS[^>]*>|<exif:GPS[^>]*/>|\s+exif:GPS[A-Za-z0-9_]+="[^"]*"""",
        setOf(RegexOption.DOT_MATCHES_ALL)
    )

    private val GPS_CLEAR_TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_MAP_DATUM,
        ExifInterface.TAG_GPS_VERSION_ID,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
    )

    fun readPhotoMetadata(
        context: Context,
        uri: Uri,
        timeOffsetMs: Long,
    ): PhotoMetadata {
        val stream = context.contentResolver.openInputStream(uri)
            ?: throw ExifProcessingException("Unable to open image stream")

        val exif = stream.use { input ->
            try {
                ExifInterface(input)
            } catch (exc: IOException) {
                throw ExifProcessingException("Failed to read EXIF metadata: ${exc.message}", exc)
            }
        }

        val rawDt = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)?.trim()?.takeIf { it.isNotEmpty() }
            ?: exif.getAttribute(ExifInterface.TAG_DATETIME_DIGITIZED)?.trim()?.takeIf { it.isNotEmpty() }
            ?: extractXmpDateTimeOriginal(exif.getAttribute(ExifInterface.TAG_XMP))

        val utcMs = rawDt?.let { parseDateTimeOriginalToUtcMs(it, timeOffsetMs) }

        val latLong = exif.latLong
        val existingLat = latLong?.getOrNull(0)?.takeIf { it.isFinite() }
        val existingLon = latLong?.getOrNull(1)?.takeIf { it.isFinite() }

        return PhotoMetadata(
            dateTimeOriginalUtcMs = utcMs,
            rawDateTimeOriginal = rawDt,
            existingLatitude = existingLat,
            existingLongitude = existingLon,
        )
    }

    fun parseDateTimeOriginalToUtcMs(raw: String, timeOffsetMs: Long): Long? {
        val match = DATETIME_ORIGINAL_REGEX.matchEntire(raw.trim()) ?: return null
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

        val normalizedUtcMs = if (tzStr.isEmpty() || tzStr == "Z") {
            baseMs
        } else {
            val sign = if (tzStr[0] == '+') 1L else -1L
            val digits = tzStr.substring(1).replace(":", "")
            if (digits.length < 4) return null
            val tzHours = digits.substring(0, 2).toLongOrNull() ?: return null
            val tzMinutes = digits.substring(2, 4).toLongOrNull() ?: return null
            val tzOffsetMs = sign * ((tzHours * 60L) + tzMinutes) * 60_000L
            baseMs - tzOffsetMs
        }

        return normalizedUtcMs + timeOffsetMs
    }

    private fun extractXmpDateTimeOriginal(xmpXml: String?): String? {
        if (xmpXml.isNullOrBlank()) return null
        val elementRegex = Regex("""<exif:DateTimeOriginal>(.*?)</exif:DateTimeOriginal>""")
        elementRegex.find(xmpXml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let {
            return it
        }
        val attrRegex = Regex("""exif:DateTimeOriginal="([^"]+)"""")
        return attrRegex.find(xmpXml)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    /**
     * Writes GPS metadata into a staged copy of the JPEG using ExifInterface without
     * decoding or recompressing image pixels, then moves/writes it into the destination.
     */
    fun writeGpsLosslessly(
        context: Context,
        sourceUri: Uri,
        fileName: String,
        point: GpsPoint,
        replaceExisting: Boolean,
        outputTreeUri: Uri?,
        outcome: PhotoProcessOutcome,
    ): TaggedPhotoRecord {
        checkDestinationDoesNotExist(context, fileName, outputTreeUri)

        val stagingDir = File(context.cacheDir, "staging").apply { mkdirs() }
        val stagingFile = File(stagingDir, "${System.nanoTime()}_$fileName")

        try {
            val inputStream = context.contentResolver.openInputStream(sourceUri)
                ?: throw ExifProcessingException("Cannot open source image $fileName")

            inputStream.use { input ->
                stagingFile.outputStream().use { out ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
            }

            val exif = ExifInterface(stagingFile.absolutePath)

            if (replaceExisting) {
                for (tag in GPS_CLEAR_TAGS) {
                    exif.setAttribute(tag, null)
                }
                val xmp = exif.getAttribute(ExifInterface.TAG_XMP)
                if (!xmp.isNullOrBlank()) {
                    val cleanedXmp = XMP_GPS_TAG_REGEX.replace(xmp, "")
                    exif.setAttribute(ExifInterface.TAG_XMP, cleanedXmp)
                }
            }

            exif.setLatLong(point.latitude, point.longitude)
            exif.setAttribute(ExifInterface.TAG_GPS_MAP_DATUM, "WGS-84")
            exif.setAttribute(ExifInterface.TAG_GPS_VERSION_ID, "2.3.0.0")

            val utcDate = Date(point.timestampUtcMs)
            val dateStampFmt = SimpleDateFormat("yyyy:MM:dd", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val timeStampFmt = SimpleDateFormat("HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            exif.setAttribute(ExifInterface.TAG_GPS_DATESTAMP, dateStampFmt.format(utcDate))
            exif.setAttribute(ExifInterface.TAG_GPS_TIMESTAMP, timeStampFmt.format(utcDate))

            if (point.elevation != null && point.elevation.isFinite()) {
                exif.setAltitude(point.elevation)
            }

            exif.saveAttributes()

            val resultUri: Uri
            val isSaf: Boolean

            if (outputTreeUri != null) {
                val treeDoc = DocumentFile.fromTreeUri(context, outputTreeUri)
                    ?: throw ExifProcessingException("Selected output folder is inaccessible")
                if (!treeDoc.canWrite()) {
                    throw ExifProcessingException("Write permission denied for output folder")
                }
                val created = treeDoc.createFile("image/jpeg", fileName)
                    ?: throw ExifProcessingException("Unable to create $fileName in output folder")

                val outStream = context.contentResolver.openOutputStream(created.uri, "w")
                    ?: throw ExifProcessingException("Unable to open output stream for $fileName")

                outStream.use { out ->
                    FileInputStream(stagingFile).use { stagedIn ->
                        stagedIn.copyTo(out, bufferSize = 32 * 1024)
                    }
                }
                resultUri = created.uri
                isSaf = true
            } else {
                val internalOutputDir = File(context.filesDir, "GPS_TAGGED").apply { mkdirs() }
                val destFile = File(internalOutputDir, fileName)
                if (destFile.exists()) {
                    throw ExifProcessingException("Destination file already exists in GPS_TAGGED: $fileName")
                }
                if (!stagingFile.renameTo(destFile)) {
                    FileInputStream(stagingFile).use { stagedIn ->
                        destFile.outputStream().use { out ->
                            stagedIn.copyTo(out, bufferSize = 32 * 1024)
                        }
                    }
                }
                resultUri = Uri.fromFile(destFile)
                isSaf = false
            }

            val finalSize = if (isSaf) {
                queryFileSize(context, resultUri)
            } else {
                File(resultUri.path ?: "").length()
            }

            return TaggedPhotoRecord(
                id = "${fileName}_${System.nanoTime()}",
                uri = resultUri,
                fileName = fileName,
                latitude = point.latitude,
                longitude = point.longitude,
                elevation = point.elevation,
                outcome = outcome,
                timestampUtcMs = point.timestampUtcMs,
                sizeBytes = finalSize,
                isInSafFolder = isSaf,
            )
        } catch (exc: ExifProcessingException) {
            throw exc
        } catch (exc: Exception) {
            throw ExifProcessingException(exc.message ?: "Failed to write GPS metadata", exc)
        } finally {
            if (stagingFile.exists()) {
                stagingFile.delete()
            }
        }
    }

    private fun checkDestinationDoesNotExist(
        context: Context,
        fileName: String,
        outputTreeUri: Uri?,
    ) {
        if (outputTreeUri != null) {
            val treeDoc = DocumentFile.fromTreeUri(context, outputTreeUri)
                ?: throw ExifProcessingException("Selected output folder is inaccessible")
            if (treeDoc.findFile(fileName) != null) {
                throw ExifProcessingException("Destination file already exists in GPS_TAGGED: $fileName")
            }
        } else {
            val internalOutputDir = File(context.filesDir, "GPS_TAGGED")
            val destFile = File(internalOutputDir, fileName)
            if (destFile.exists()) {
                throw ExifProcessingException("Destination file already exists in GPS_TAGGED: $fileName")
            }
        }
    }

    fun exportToGalleryMediaStore(context: Context, record: TaggedPhotoRecord): Uri {
        val values = ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME, record.fileName)
            put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/GPS_TAGGED")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
        }

        val resolver = context.contentResolver
        val targetUri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
            ?: throw ExifProcessingException("Could not create MediaStore entry for ${record.fileName}")

        try {
            val srcStream = if (record.uri.scheme == "file") {
                FileInputStream(File(record.uri.path!!))
            } else {
                resolver.openInputStream(record.uri)
            } ?: throw ExifProcessingException("Cannot read tagged image ${record.fileName}")

            srcStream.use { input ->
                val outStream = resolver.openOutputStream(targetUri)
                    ?: throw ExifProcessingException("Cannot write to Gallery")
                outStream.use { out ->
                    input.copyTo(out, bufferSize = 32 * 1024)
                }
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val doneValues = ContentValues().apply {
                    put(MediaStore.Images.Media.IS_PENDING, 0)
                }
                resolver.update(targetUri, doneValues, null, null)
            }

            return targetUri
        } catch (exc: Exception) {
            resolver.delete(targetUri, null, null)
            throw exc
        }
    }

    fun listInternalTaggedRecords(context: Context): List<TaggedPhotoRecord> {
        val dir = File(context.filesDir, "GPS_TAGGED")
        if (!dir.isDirectory) return emptyList()

        return dir.listFiles()
            ?.filter { it.isFile && isSupportedJpegName(it.name) }
            ?.sortedByDescending { it.lastModified() }
            ?.mapNotNull { file ->
                val exif = runCatching { ExifInterface(file.absolutePath) }.getOrNull()
                val latLong = exif?.latLong ?: return@mapNotNull null
                val ele = exif.getAltitude(Double.NaN).takeIf { it.isFinite() }
                TaggedPhotoRecord(
                    id = file.absolutePath,
                    uri = Uri.fromFile(file),
                    fileName = file.name,
                    latitude = latLong[0],
                    longitude = latLong[1],
                    elevation = ele,
                    outcome = PhotoProcessOutcome.ADDED,
                    timestampUtcMs = null,
                    sizeBytes = file.length(),
                    isInSafFolder = false,
                )
            }
            ?: emptyList()
    }

    fun isSupportedJpegName(name: String): Boolean {
        val lower = name.lowercase(Locale.US)
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
    }

    fun queryDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return File(uri.path ?: "photo.jpg").name
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) {
                    cursor.getString(idx)?.takeIf { it.isNotBlank() }?.let { return it }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "image.jpg"
    }

    fun queryFileSize(context: Context, uri: Uri): Long? {
        if (uri.scheme == "file") {
            return File(uri.path ?: return null).length()
        }
        context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val idx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (idx >= 0 && !cursor.isNull(idx)) {
                    return cursor.getLong(idx)
                }
            }
        }
        return null
    }
}
