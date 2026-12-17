package com.example.model

import android.net.Uri

data class GpsPoint(
    val timestampUtcMs: Long,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double?,
)

data class GpxTrack(
    val fileName: String,
    val sourceUri: Uri,
    val points: List<GpsPoint>,
    val startUtcMs: Long,
    val endUtcMs: Long,
    val minLat: Double,
    val maxLat: Double,
    val minLon: Double,
    val maxLon: Double,
    val hasElevation: Boolean,
)

data class InputPhotoItem(
    val uri: Uri,
    val fileName: String,
    val sizeBytes: Long?,
)

data class PhotoMetadata(
    val dateTimeOriginalUtcMs: Long?,
    val rawDateTimeOriginal: String?,
    val existingLatitude: Double?,
    val existingLongitude: Double?,
) {
    val hasGps: Boolean
        get() = existingLatitude != null && existingLongitude != null
}

enum class ConflictResolutionMode(val label: String, val subtitle: String) {
    ASK_PER_PHOTO(
        label = "Ask per photo",
        subtitle = "Pause and show existing vs. GPX coordinates before replacing",
    ),
    ALWAYS_SKIP(
        label = "Always skip existing",
        subtitle = "Keep existing GPS coordinates untouched",
    ),
    ALWAYS_REPLACE(
        label = "Always replace existing",
        subtitle = "Overwrite existing GPS tags with matched GPX point",
    ),
}

enum class PhotoProcessOutcome(val logStatus: String, val displayLabel: String) {
    ADDED("Added", "GPS Added"),
    REPLACED("Replaced", "GPS Replaced"),
    SKIPPED_USER("Skipped (User)", "Skipped"),
    NO_MATCH("No matching GPX point", "No Match"),
    ERROR("Error", "Error"),
}

data class PhotoLogEntry(
    val fileName: String,
    val statusLine: String,
    val outcome: PhotoProcessOutcome,
    val matchedLatitude: Double? = null,
    val matchedLongitude: Double? = null,
    val deltaSeconds: Long? = null,
)

data class ProcessingStats(
    val total: Int = 0,
    val added: Int = 0,
    val replaced: Int = 0,
    val skipped: Int = 0,
    val noMatch: Int = 0,
    val errors: Int = 0,
) {
    val processed: Int
        get() = added + replaced + skipped + noMatch + errors
}

data class GpsConflictPrompt(
    val photoUri: Uri,
    val fileName: String,
    val existingLat: Double,
    val existingLon: Double,
    val newLat: Double,
    val newLon: Double,
    val newElevation: Double?,
    val timeDeltaSeconds: Long,
) {
    val googleMapsUrl: String
        get() = "https://maps.google.com/?q=%.6f,%.6f".format(java.util.Locale.US, newLat, newLon)
}

data class TaggedPhotoRecord(
    val id: String,
    val uri: Uri,
    val fileName: String,
    val latitude: Double,
    val longitude: Double,
    val elevation: Double?,
    val outcome: PhotoProcessOutcome,
    val timestampUtcMs: Long?,
    val sizeBytes: Long?,
    val isInSafFolder: Boolean,
)
