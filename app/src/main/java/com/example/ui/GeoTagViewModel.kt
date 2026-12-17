package com.example.ui

import android.app.Application
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.GeoTagSettings
import com.example.data.SettingsRepository
import com.example.exif.ExifGpsProcessor
import com.example.exif.ExifProcessingException
import com.example.gpx.GpxParseException
import com.example.gpx.GpxParser
import com.example.gpx.GpxTrackIndex
import com.example.model.ConflictResolutionMode
import com.example.model.GpsConflictPrompt
import com.example.model.GpxTrack
import com.example.model.InputPhotoItem
import com.example.model.PhotoLogEntry
import com.example.model.PhotoProcessOutcome
import com.example.model.ProcessingStats
import com.example.model.TaggedPhotoRecord
import com.example.util.LogFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class ConflictDecision {
    REPLACE,
    SKIP,
    REPLACE_ALL,
    SKIP_ALL,
}

data class GeoTagUiState(
    val gpxTrack: GpxTrack? = null,
    val gpxLoadError: String? = null,
    val isLoadingGpx: Boolean = false,
    val inputPhotos: List<InputPhotoItem> = emptyList(),
    val inputFolderLabel: String? = null,
    val isLoadingPhotos: Boolean = false,
    val isProcessing: Boolean = false,
    val currentProcessingIndex: Int = 0,
    val currentFileName: String = "",
    val stats: ProcessingStats? = null,
    val logEntries: List<PhotoLogEntry> = emptyList(),
    val fullLogText: String = "",
    val runStartedAtMs: Long? = null,
    val pendingConflict: GpsConflictPrompt? = null,
    val taggedRecords: List<TaggedPhotoRecord> = emptyList(),
    val snackbarMessage: String? = null,
)

class GeoTagViewModel(application: Application) : AndroidViewModel(application) {

    private val settingsRepository = SettingsRepository(application)

    val settings: StateFlow<GeoTagSettings> = settingsRepository.settingsFlow
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = GeoTagSettings(),
        )

    private val _uiState = MutableStateFlow(GeoTagUiState())
    val uiState: StateFlow<GeoTagUiState> = _uiState.asStateFlow()

    private var batchJob: Job? = null
    private var conflictDeferred: CompletableDeferred<ConflictDecision>? = null

    init {
        loadSavedVaultAndLog()
    }

    private fun loadSavedVaultAndLog() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val existingTagged = ExifGpsProcessor.listInternalTaggedRecords(ctx)
            val logFile = File(ctx.filesDir, "logs/log.txt")
            val existingLog = if (logFile.isFile) {
                runCatching { logFile.readText(Charsets.UTF_8) }.getOrDefault("")
            } else {
                ""
            }
            _uiState.update { state ->
                state.copy(
                    taggedRecords = existingTagged,
                    fullLogText = existingLog,
                )
            }
        }
    }

    fun loadGpxFile(uri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingGpx = true, gpxLoadError = null) }
            val result = withContext(Dispatchers.IO) {
                val ctx = getApplication<Application>()
                val name = ExifGpsProcessor.queryDisplayName(ctx, uri)
                try {
                    val track = GpxParser.parseFromUri(ctx, uri, name)
                    Result.success(track)
                } catch (exc: GpxParseException) {
                    Result.failure(exc)
                } catch (exc: Exception) {
                    Result.failure(GpxParseException(exc.message ?: "Failed to load GPX file"))
                }
            }
            result.fold(
                onSuccess = { track ->
                    _uiState.update {
                        it.copy(
                            gpxTrack = track,
                            gpxLoadError = null,
                            isLoadingGpx = false,
                            snackbarMessage = "Loaded ${track.points.size} GPX track points from ${track.fileName}",
                        )
                    }
                },
                onFailure = { error ->
                    _uiState.update {
                        it.copy(
                            gpxLoadError = error.message ?: "Invalid GPX file",
                            isLoadingGpx = false,
                        )
                    }
                },
            )
        }
    }

    fun addPickedPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPhotos = true) }
            val items = withContext(Dispatchers.IO) {
                val ctx = getApplication<Application>()
                uris.mapNotNull { uri ->
                    val rawName = ExifGpsProcessor.queryDisplayName(ctx, uri)
                    val safeName = ensureJpegName(rawName)
                    val size = ExifGpsProcessor.queryFileSize(ctx, uri)
                    InputPhotoItem(uri = uri, fileName = safeName, sizeBytes = size)
                }.sortedWith(compareBy({ it.fileName.lowercase() }, { it.fileName }))
            }
            _uiState.update { state ->
                val existingUris = state.inputPhotos.map { it.uri }.toHashSet()
                val merged = (state.inputPhotos + items.filter { it.uri !in existingUris })
                    .sortedWith(compareBy({ it.fileName.lowercase() }, { it.fileName }))
                state.copy(
                    inputPhotos = merged,
                    inputFolderLabel = null,
                    isLoadingPhotos = false,
                    snackbarMessage = "${merged.size} photo(s) queued for geotagging",
                )
            }
        }
    }

    fun loadInputFolder(treeUri: Uri) {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoadingPhotos = true) }
            val ctx = getApplication<Application>()
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
            val result = withContext(Dispatchers.IO) {
                val docTree = DocumentFile.fromTreeUri(ctx, treeUri)
                    ?: return@withContext null to emptyList<InputPhotoItem>()
                val folderName = docTree.name ?: "INPUT"
                val jpgFiles = docTree.listFiles()
                    .filter { doc ->
                        doc.isFile && doc.name != null && ExifGpsProcessor.isSupportedJpegName(doc.name!!)
                    }
                    .map { doc ->
                        InputPhotoItem(
                            uri = doc.uri,
                            fileName = doc.name!!,
                            sizeBytes = doc.length().takeIf { it > 0L },
                        )
                    }
                    .sortedWith(compareBy({ it.fileName.lowercase() }, { it.fileName }))
                folderName to jpgFiles
            }

            val (folderName, photos) = result
            _uiState.update { state ->
                state.copy(
                    inputPhotos = photos,
                    inputFolderLabel = folderName,
                    isLoadingPhotos = false,
                    snackbarMessage = if (photos.isEmpty()) {
                        "No JPG/JPEG files found in $folderName"
                    } else {
                        "Loaded ${photos.size} JPEG photo(s) from $folderName"
                    },
                )
            }
        }
    }

    fun clearInputPhotos() {
        _uiState.update {
            it.copy(
                inputPhotos = emptyList(),
                inputFolderLabel = null,
            )
        }
    }

    fun removeInputPhoto(uri: Uri) {
        _uiState.update { state ->
            state.copy(inputPhotos = state.inputPhotos.filterNot { it.uri == uri })
        }
    }

    fun setOutputFolder(treeUri: Uri?) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            if (treeUri == null) {
                settingsRepository.setOutputFolder(null, null)
                _uiState.update {
                    it.copy(snackbarMessage = "Using App Tagged Vault (GPS_TAGGED)")
                }
                return@launch
            }
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(
                    treeUri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
                )
            }
            val displayName = withContext(Dispatchers.IO) {
                DocumentFile.fromTreeUri(ctx, treeUri)?.name ?: "GPS_TAGGED"
            }
            settingsRepository.setOutputFolder(treeUri.toString(), displayName)
            _uiState.update {
                it.copy(snackbarMessage = "Output folder set to $displayName")
            }
        }
    }

    fun updateTimeOffsetMinutes(minutes: Int) {
        viewModelScope.launch {
            settingsRepository.setTimeOffsetMinutes(minutes)
        }
    }

    fun updateMaxMatchDeltaSeconds(seconds: Int) {
        viewModelScope.launch {
            settingsRepository.setMaxMatchDeltaSeconds(seconds)
        }
    }

    fun updateConflictMode(mode: ConflictResolutionMode) {
        viewModelScope.launch {
            settingsRepository.setConflictMode(mode)
        }
    }

    fun startGeotagging() {
        val current = _uiState.value
        val track = current.gpxTrack
        if (track == null) {
            _uiState.update { it.copy(snackbarMessage = "Select a .gpx track file first") }
            return
        }
        if (current.inputPhotos.isEmpty()) {
            _uiState.update { it.copy(snackbarMessage = "Select at least one JPG/JPEG photo") }
            return
        }
        if (current.isProcessing) return

        batchJob = viewModelScope.launch {
            val ctx = getApplication<Application>()
            val currentSettings = settings.value
            val startedAtMs = System.currentTimeMillis()
            val photos = current.inputPhotos
            val timeOffsetMs = currentSettings.timeOffsetMinutes * 60_000L
            val maxDeltaMs = currentSettings.maxMatchDeltaSeconds * 1_000L
            val outputTreeUri = currentSettings.outputFolderUriString?.let { Uri.parse(it) }
            val trackIndex = GpxTrackIndex(track.points)

            var stats = ProcessingStats(total = photos.size)
            val entries = mutableListOf<PhotoLogEntry>()
            val newlyTagged = mutableListOf<TaggedPhotoRecord>()
            var sessionConflictOverride: ConflictResolutionMode? = null

            _uiState.update {
                it.copy(
                    isProcessing = true,
                    currentProcessingIndex = 0,
                    currentFileName = photos.first().fileName,
                    stats = stats,
                    logEntries = emptyList(),
                    runStartedAtMs = startedAtMs,
                    fullLogText = LogFormatter.formatRunLog(startedAtMs, emptyList(), null),
                    pendingConflict = null,
                )
            }

            try {
                for ((index, photo) in photos.withIndex()) {
                    _uiState.update {
                        it.copy(
                            currentProcessingIndex = index,
                            currentFileName = photo.fileName,
                        )
                    }

                    val metadataResult = withContext(Dispatchers.IO) {
                        runCatching {
                            ExifGpsProcessor.readPhotoMetadata(ctx, photo.uri, timeOffsetMs)
                        }
                    }

                    val metadata = metadataResult.getOrElse { exc ->
                        stats = stats.copy(errors = stats.errors + 1)
                        entries.add(
                            PhotoLogEntry(
                                fileName = photo.fileName,
                                statusLine = "Error:\n${exc.message ?: "Failed to read EXIF"}",
                                outcome = PhotoProcessOutcome.ERROR,
                            )
                        )
                        updateProgressSnapshot(startedAtMs, entries, stats)
                        continue
                    }

                    val photoUtcMs = metadata.dateTimeOriginalUtcMs
                    if (photoUtcMs == null) {
                        stats = stats.copy(errors = stats.errors + 1)
                        entries.add(
                            PhotoLogEntry(
                                fileName = photo.fileName,
                                statusLine = "Error:\nMissing or invalid DateTimeOriginal",
                                outcome = PhotoProcessOutcome.ERROR,
                            )
                        )
                        updateProgressSnapshot(startedAtMs, entries, stats)
                        continue
                    }

                    val match = trackIndex.findNearest(photoUtcMs, maxDeltaMs)
                    if (match == null) {
                        stats = stats.copy(noMatch = stats.noMatch + 1)
                        entries.add(
                            PhotoLogEntry(
                                fileName = photo.fileName,
                                statusLine = "No matching GPX point",
                                outcome = PhotoProcessOutcome.NO_MATCH,
                            )
                        )
                        updateProgressSnapshot(startedAtMs, entries, stats)
                        continue
                    }

                    val (matchedPoint, deltaMs) = match
                    val deltaSeconds = deltaMs / 1000L

                    if (metadata.hasGps) {
                        val effectiveMode = sessionConflictOverride ?: currentSettings.conflictMode
                        val shouldReplace = when (effectiveMode) {
                            ConflictResolutionMode.ALWAYS_REPLACE -> true
                            ConflictResolutionMode.ALWAYS_SKIP -> false
                            ConflictResolutionMode.ASK_PER_PHOTO -> {
                                val deferred = CompletableDeferred<ConflictDecision>()
                                conflictDeferred = deferred
                                _uiState.update {
                                    it.copy(
                                        pendingConflict = GpsConflictPrompt(
                                            photoUri = photo.uri,
                                            fileName = photo.fileName,
                                            existingLat = metadata.existingLatitude!!,
                                            existingLon = metadata.existingLongitude!!,
                                            newLat = matchedPoint.latitude,
                                            newLon = matchedPoint.longitude,
                                            newElevation = matchedPoint.elevation,
                                            timeDeltaSeconds = deltaSeconds,
                                        )
                                    )
                                }
                                val decision = try {
                                    deferred.await()
                                } finally {
                                    conflictDeferred = null
                                    _uiState.update { it.copy(pendingConflict = null) }
                                }
                                when (decision) {
                                    ConflictDecision.REPLACE -> true
                                    ConflictDecision.SKIP -> false
                                    ConflictDecision.REPLACE_ALL -> {
                                        sessionConflictOverride = ConflictResolutionMode.ALWAYS_REPLACE
                                        true
                                    }
                                    ConflictDecision.SKIP_ALL -> {
                                        sessionConflictOverride = ConflictResolutionMode.ALWAYS_SKIP
                                        false
                                    }
                                }
                            }
                        }

                        if (!shouldReplace) {
                            stats = stats.copy(skipped = stats.skipped + 1)
                            entries.add(
                                PhotoLogEntry(
                                    fileName = photo.fileName,
                                    statusLine = PhotoProcessOutcome.SKIPPED_USER.logStatus,
                                    outcome = PhotoProcessOutcome.SKIPPED_USER,
                                    matchedLatitude = matchedPoint.latitude,
                                    matchedLongitude = matchedPoint.longitude,
                                    deltaSeconds = deltaSeconds,
                                )
                            )
                            updateProgressSnapshot(startedAtMs, entries, stats)
                            continue
                        }

                        val writeResult = withContext(Dispatchers.IO) {
                            runCatching {
                                ExifGpsProcessor.writeGpsLosslessly(
                                    context = ctx,
                                    sourceUri = photo.uri,
                                    fileName = photo.fileName,
                                    point = matchedPoint,
                                    replaceExisting = true,
                                    outputTreeUri = outputTreeUri,
                                    outcome = PhotoProcessOutcome.REPLACED,
                                )
                            }
                        }

                        writeResult.fold(
                            onSuccess = { record ->
                                newlyTagged.add(record)
                                stats = stats.copy(replaced = stats.replaced + 1)
                                entries.add(
                                    PhotoLogEntry(
                                        fileName = photo.fileName,
                                        statusLine = PhotoProcessOutcome.REPLACED.logStatus,
                                        outcome = PhotoProcessOutcome.REPLACED,
                                        matchedLatitude = matchedPoint.latitude,
                                        matchedLongitude = matchedPoint.longitude,
                                        deltaSeconds = deltaSeconds,
                                    )
                                )
                            },
                            onFailure = { exc ->
                                stats = stats.copy(errors = stats.errors + 1)
                                entries.add(
                                    PhotoLogEntry(
                                        fileName = photo.fileName,
                                        statusLine = "Error:\n${exc.message ?: "Write error"}",
                                        outcome = PhotoProcessOutcome.ERROR,
                                    )
                                )
                            },
                        )
                        updateProgressSnapshot(startedAtMs, entries, stats)
                        continue
                    }

                    // No existing GPS -> Add GPS
                    val writeResult = withContext(Dispatchers.IO) {
                        runCatching {
                            ExifGpsProcessor.writeGpsLosslessly(
                                context = ctx,
                                sourceUri = photo.uri,
                                fileName = photo.fileName,
                                point = matchedPoint,
                                replaceExisting = false,
                                outputTreeUri = outputTreeUri,
                                outcome = PhotoProcessOutcome.ADDED,
                            )
                        }
                    }

                    writeResult.fold(
                        onSuccess = { record ->
                            newlyTagged.add(record)
                            stats = stats.copy(added = stats.added + 1)
                            entries.add(
                                PhotoLogEntry(
                                    fileName = photo.fileName,
                                    statusLine = PhotoProcessOutcome.ADDED.logStatus,
                                    outcome = PhotoProcessOutcome.ADDED,
                                    matchedLatitude = matchedPoint.latitude,
                                    matchedLongitude = matchedPoint.longitude,
                                    deltaSeconds = deltaSeconds,
                                )
                            )
                        },
                        onFailure = { exc ->
                            stats = stats.copy(errors = stats.errors + 1)
                            entries.add(
                                PhotoLogEntry(
                                    fileName = photo.fileName,
                                    statusLine = "Error:\n${exc.message ?: "Write error"}",
                                    outcome = PhotoProcessOutcome.ERROR,
                                )
                            )
                        },
                    )
                    updateProgressSnapshot(startedAtMs, entries, stats)
                }

                val finalLog = LogFormatter.formatRunLog(startedAtMs, entries, stats)
                withContext(Dispatchers.IO) {
                    persistLogFile(ctx, finalLog)
                }

                _uiState.update { state ->
                    val existingIds = newlyTagged.map { it.uri.toString() }.toHashSet()
                    val mergedTagged = newlyTagged + state.taggedRecords.filter {
                        it.uri.toString() !in existingIds
                    }
                    state.copy(
                        isProcessing = false,
                        currentProcessingIndex = photos.size,
                        currentFileName = "Done",
                        stats = stats,
                        logEntries = entries.toList(),
                        fullLogText = finalLog,
                        taggedRecords = mergedTagged,
                        snackbarMessage = "Finished: ${stats.added} added, ${stats.replaced} replaced",
                    )
                }
            } catch (_: CancellationException) {
                val cancelledLog = LogFormatter.formatRunLog(
                    startedAtMs = startedAtMs,
                    entries = entries,
                    stats = stats,
                    startupError = "Operation cancelled by user.",
                )
                withContext(Dispatchers.IO) {
                    persistLogFile(ctx, cancelledLog)
                }
                _uiState.update {
                    it.copy(
                        isProcessing = false,
                        pendingConflict = null,
                        stats = stats,
                        logEntries = entries.toList(),
                        fullLogText = cancelledLog,
                        snackbarMessage = "Geotagging run cancelled",
                    )
                }
            }
        }
    }

    private fun updateProgressSnapshot(
        startedAtMs: Long,
        entries: List<PhotoLogEntry>,
        stats: ProcessingStats,
    ) {
        val logText = LogFormatter.formatRunLog(startedAtMs, entries, null)
        _uiState.update {
            it.copy(
                stats = stats,
                logEntries = entries.toList(),
                fullLogText = logText,
            )
        }
    }

    fun resolveConflict(decision: ConflictDecision) {
        conflictDeferred?.complete(decision)
    }

    fun cancelGeotagging() {
        conflictDeferred?.cancel()
        batchJob?.cancel()
    }

    fun exportTaggedPhotoToGallery(record: TaggedPhotoRecord) {
        viewModelScope.launch {
            val ctx = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching { ExifGpsProcessor.exportToGalleryMediaStore(ctx, record) }
            }
            result.fold(
                onSuccess = {
                    _uiState.update {
                        it.copy(snackbarMessage = "Saved ${record.fileName} to Pictures/GPS_TAGGED")
                    }
                },
                onFailure = { exc ->
                    _uiState.update {
                        it.copy(snackbarMessage = exc.message ?: "Failed to save to Gallery")
                    }
                },
            )
        }
    }

    fun exportLogToUri(uri: Uri) {
        viewModelScope.launch {
            val logContent = _uiState.value.fullLogText
            if (logContent.isBlank()) {
                _uiState.update { it.copy(snackbarMessage = "No log content to export yet") }
                return@launch
            }
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = getApplication<Application>().contentResolver.openOutputStream(uri)
                        ?: throw ExifProcessingException("Cannot open output file")
                    out.use { it.write(logContent.toByteArray(Charsets.UTF_8)) }
                }
            }
            result.fold(
                onSuccess = {
                    _uiState.update { it.copy(snackbarMessage = "Exported log.txt") }
                },
                onFailure = { exc ->
                    _uiState.update { it.copy(snackbarMessage = exc.message ?: "Failed to export log") }
                },
            )
        }
    }

    fun clearInternalVault() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val dir = File(ctx.filesDir, "GPS_TAGGED")
            if (dir.isDirectory) {
                dir.listFiles()?.forEach { it.delete() }
            }
            _uiState.update { state ->
                state.copy(
                    taggedRecords = state.taggedRecords.filter { it.isInSafFolder },
                    snackbarMessage = "Cleared App Tagged Vault",
                )
            }
        }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun consumeSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun persistLogFile(ctx: Application, text: String) {
        runCatching {
            val logDir = File(ctx.filesDir, "logs").apply { mkdirs() }
            File(logDir, "log.txt").writeText(text, Charsets.UTF_8)
        }
    }

    private fun ensureJpegName(name: String): String {
        return if (ExifGpsProcessor.isSupportedJpegName(name)) {
            name
        } else {
            val base = name.substringBeforeLast('.', name)
            "$base.jpg"
        }
    }
}
