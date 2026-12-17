package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GpsFixed
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.data.GeoTagSettings
import com.example.model.InputPhotoItem
import com.example.model.ProcessingStats
import com.example.ui.GeoTagUiState
import com.example.ui.components.TrackPreviewCanvas
import com.example.ui.theme.DeepPineCanvas
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TrailGold
import com.example.util.LogFormatter
import java.util.Locale

@Composable
fun GeotagWorkspaceScreen(
    uiState: GeoTagUiState,
    settings: GeoTagSettings,
    onPickGpx: (android.net.Uri) -> Unit,
    onPickPhotos: (List<android.net.Uri>) -> Unit,
    onPickInputFolder: (android.net.Uri) -> Unit,
    onClearPhotos: () -> Unit,
    onRemovePhoto: (android.net.Uri) -> Unit,
    onPickOutputFolder: (android.net.Uri?) -> Unit,
    onOpenSettingsTab: () -> Unit,
    onStartGeotagging: () -> Unit,
    onCancelGeotagging: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val gpxLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) onPickGpx(uri)
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 100),
    ) { uris ->
        if (uris.isNotEmpty()) onPickPhotos(uris)
    }

    val inputFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickInputFolder(uri)
    }

    val outputFolderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { uri ->
        if (uri != null) onPickOutputFolder(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "hero") {
            HeroBannerCard(
                uiState = uiState,
                settings = settings,
                onOpenSettings = onOpenSettingsTab,
            )
        }

        item(key = "gpx_card") {
            GpxTrackCard(
                uiState = uiState,
                onSelectGpx = { gpxLauncher.launch(arrayOf("*/*")) },
            )
        }

        item(key = "photos_card") {
            InputPhotosCard(
                uiState = uiState,
                onPickPhotos = {
                    photoPickerLauncher.launch(
                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                    )
                },
                onPickFolder = { inputFolderLauncher.launch(null) },
                onClearPhotos = onClearPhotos,
                onRemovePhoto = onRemovePhoto,
            )
        }

        item(key = "output_card") {
            OutputDestinationCard(
                settings = settings,
                isProcessing = uiState.isProcessing,
                onChooseOutputFolder = { outputFolderLauncher.launch(null) },
                onUseDefaultVault = { onPickOutputFolder(null) },
            )
        }

        if (uiState.isProcessing || uiState.stats != null) {
            item(key = "progress_card") {
                AnimatedVisibility(
                    visible = true,
                    enter = fadeIn() + expandVertically(animationSpec = spring(stiffness = Spring.StiffnessMediumLow)),
                ) {
                    ProgressAndStatsCard(uiState = uiState)
                }
            }
        }

        item(key = "action_cta") {
            if (uiState.isProcessing) {
                Button(
                    onClick = onCancelGeotagging,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("cancel_geotag_button"),
                ) {
                    Icon(Icons.Filled.Stop, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.stop_tagging),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            } else {
                val canStart = uiState.gpxTrack != null && uiState.inputPhotos.isNotEmpty()
                Button(
                    onClick = onStartGeotagging,
                    enabled = canStart,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp)
                        .testTag("start_geotag_button"),
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = stringResource(R.string.start_tagging),
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun HeroBannerCard(
    uiState: GeoTagUiState,
    settings: GeoTagSettings,
    onOpenSettings: () -> Unit,
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(DeepPineCanvas),
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_topo_hero_1797518185695),
            contentDescription = "Topographic GPX route banner",
            contentScale = ContentScale.Crop,
            modifier = Modifier.matchParentSize(),
            alpha = 0.55f,
        )
        Box(
            modifier = Modifier
                .matchParentSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            DeepPineCanvas.copy(alpha = 0.45f),
                            DeepPineCanvas.copy(alpha = 0.92f),
                        )
                    )
                ),
        )
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = SignalEmerald.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(50),
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        SignalEmerald.copy(alpha = 0.45f),
                    ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GpsFixed,
                            contentDescription = null,
                            tint = SignalEmerald,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = "EXIF LOSSLESS",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = SignalEmerald,
                        )
                    }
                }

                Surface(
                    color = Color.White.copy(alpha = 0.10f),
                    shape = RoundedCornerShape(50),
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenSettings)
                        .testTag("hero_settings_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Tune,
                            contentDescription = "Open settings",
                            tint = Color.White,
                            modifier = Modifier.size(15.dp),
                        )
                        Text(
                            text = "${LogFormatter.formatOffset(settings.timeOffsetMinutes)} • ±${LogFormatter.formatDeltaSeconds(settings.maxMatchDeltaSeconds.toLong())}",
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                        )
                    }
                }
            }

            Text(
                text = stringResource(R.string.hero_title),
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
            )
            Text(
                text = stringResource(R.string.hero_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = Color.White.copy(alpha = 0.82f),
            )
        }
    }
}

@Composable
private fun GpxTrackCard(
    uiState: GeoTagUiState,
    onSelectGpx: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Route,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.gpx_section_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = uiState.gpxTrack?.fileName ?: "No GPX track selected",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                FilledTonalButton(
                    onClick = onSelectGpx,
                    enabled = !uiState.isProcessing && !uiState.isLoadingGpx,
                    modifier = Modifier.testTag("pick_gpx_button"),
                ) {
                    Text(
                        text = if (uiState.gpxTrack == null) {
                            stringResource(R.string.gpx_pick_button)
                        } else {
                            stringResource(R.string.gpx_change_button)
                        }
                    )
                }
            }

            if (uiState.gpxLoadError != null) {
                Text(
                    text = uiState.gpxLoadError,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.errorContainer)
                        .padding(10.dp),
                )
            }

            uiState.gpxTrack?.let { track ->
                TrackPreviewCanvas(
                    track = track,
                    matchedEntries = uiState.logEntries,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InfoPill(
                        icon = Icons.Filled.Schedule,
                        text = "${LogFormatter.formatUtcTimestamp(track.startUtcMs).substring(5, 16)} → ${LogFormatter.formatUtcTimestamp(track.endUtcMs).substring(11, 19)}",
                        modifier = Modifier.weight(1f),
                    )
                    InfoPill(
                        icon = Icons.Filled.CheckCircle,
                        text = if (track.hasElevation) "Elevation OK" else "2D Track",
                    )
                }
            }
        }
    }
}

@Composable
private fun InputPhotosCard(
    uiState: GeoTagUiState,
    onPickPhotos: () -> Unit,
    onPickFolder: () -> Unit,
    onClearPhotos: () -> Unit,
    onRemovePhoto: (android.net.Uri) -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.secondaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AddPhotoAlternate,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.photos_section_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        val subtitle = when {
                            uiState.inputPhotos.isEmpty() -> "Pick JPEG photos or an INPUT folder"
                            uiState.inputFolderLabel != null -> "${uiState.inputPhotos.size} JPEG(s) from ${uiState.inputFolderLabel}"
                            else -> "${uiState.inputPhotos.size} photo(s) queued"
                        }
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (uiState.inputPhotos.isNotEmpty() && !uiState.isProcessing) {
                    IconButton(
                        onClick = onClearPhotos,
                        modifier = Modifier.testTag("clear_photos_button"),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.DeleteOutline,
                            contentDescription = stringResource(R.string.photos_clear),
                            tint = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onPickPhotos,
                    enabled = !uiState.isProcessing && !uiState.isLoadingPhotos,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_photos_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AddPhotoAlternate,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.photos_pick_gallery))
                }

                OutlinedButton(
                    onClick = onPickFolder,
                    enabled = !uiState.isProcessing && !uiState.isLoadingPhotos,
                    modifier = Modifier
                        .weight(1f)
                        .testTag("pick_input_folder_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.FolderOpen,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.photos_pick_folder))
                }
            }

            if (uiState.inputPhotos.isNotEmpty()) {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    contentPadding = PaddingValues(vertical = 4.dp),
                ) {
                    items(
                        items = uiState.inputPhotos,
                        key = { it.uri.toString() },
                    ) { item ->
                        QueuedPhotoChip(
                            item = item,
                            canRemove = !uiState.isProcessing,
                            onRemove = { onRemovePhoto(item.uri) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QueuedPhotoChip(
    item: InputPhotoItem,
    canRemove: Boolean,
    onRemove: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(14.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(82.dp),
        ) {
            AsyncImage(
                model = item.uri,
                contentDescription = item.fileName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            if (canRemove) {
                IconButton(
                    onClick = onRemove,
                    modifier = Modifier.align(Alignment.TopEnd),
                ) {
                    Box(
                        modifier = Modifier
                            .size(22.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Remove ${item.fileName}",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
            }
        }
        Text(
            text = item.fileName,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun OutputDestinationCard(
    settings: GeoTagSettings,
    isProcessing: Boolean,
    onChooseOutputFolder: () -> Unit,
    onUseDefaultVault: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.tertiaryContainer),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.CreateNewFolder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column {
                        Text(
                            text = stringResource(R.string.output_section_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            text = settings.outputFolderDisplayName
                                ?: stringResource(R.string.output_default_label),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                OutlinedButton(
                    onClick = onChooseOutputFolder,
                    enabled = !isProcessing,
                    modifier = Modifier.testTag("pick_output_folder_button"),
                ) {
                    Text(stringResource(R.string.output_pick_folder))
                }
            }

            if (settings.outputFolderUriString != null) {
                TextButton(
                    onClick = onUseDefaultVault,
                    enabled = !isProcessing,
                    modifier = Modifier.testTag("reset_output_vault_button"),
                ) {
                    Text("Use App Tagged Vault (GPS_TAGGED) instead")
                }
            }
        }
    }
}

@Composable
private fun ProgressAndStatsCard(uiState: GeoTagUiState) {
    val stats = uiState.stats ?: ProcessingStats()
    val total = stats.total.coerceAtLeast(1)
    val completed = stats.processed
    val progress = (completed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    val percent = (progress * 100f).toInt()

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                1.dp,
                MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                RoundedCornerShape(20.dp),
            ),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (uiState.isProcessing) "Processing Photos..." else "Batch Complete",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = "$percent% ($completed/${stats.total})",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )
            }

            LinearProgressIndicator(
                progress = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp)),
            )

            if (uiState.isProcessing && uiState.currentFileName.isNotBlank()) {
                Text(
                    text = "Current file: ${uiState.currentFileName}",
                    fontFamily = MonoFontFamily,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip("Added", stats.added, SignalEmerald, Modifier.weight(1f))
                StatChip("Replaced", stats.replaced, TrailGold, Modifier.weight(1f))
                StatChip("Skipped", stats.skipped, MaterialTheme.colorScheme.secondary, Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatChip("No Match", stats.noMatch, MaterialTheme.colorScheme.onSurfaceVariant, Modifier.weight(1f))
                StatChip("Errors", stats.errors, MaterialTheme.colorScheme.error, Modifier.weight(1f))
                StatChip("Total", stats.total, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun StatChip(
    label: String,
    count: Int,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(accent.copy(alpha = 0.11f))
            .padding(horizontal = 10.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = count.toString(),
            fontFamily = MonoFontFamily,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = accent,
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun InfoPill(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    text: String,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
            .padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(15.dp),
        )
        Text(
            text = text,
            fontFamily = MonoFontFamily,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
