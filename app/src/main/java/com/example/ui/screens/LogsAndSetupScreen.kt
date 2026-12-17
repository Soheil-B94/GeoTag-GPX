package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.GeoTagSettings
import com.example.model.ConflictResolutionMode
import com.example.ui.GeoTagUiState
import com.example.ui.theme.DeepPineCanvas
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.util.LogFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LogsAndSetupScreen(
    uiState: GeoTagUiState,
    settings: GeoTagSettings,
    onUpdateTimeOffsetMinutes: (Int) -> Unit,
    onUpdateMaxMatchDeltaSeconds: (Int) -> Unit,
    onUpdateConflictMode: (ConflictResolutionMode) -> Unit,
    onExportLog: (android.net.Uri) -> Unit,
    onNotifyMessage: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val clipboard = LocalClipboardManager.current
    val exportLogLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/plain"),
    ) { uri ->
        if (uri != null) onExportLog(uri)
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "time_offset_card") {
            TimeOffsetSettingsCard(
                timeOffsetMinutes = settings.timeOffsetMinutes,
                onUpdateOffset = onUpdateTimeOffsetMinutes,
            )
        }

        item(key = "match_delta_card") {
            MaxMatchDeltaCard(
                currentSeconds = settings.maxMatchDeltaSeconds,
                onUpdateSeconds = onUpdateMaxMatchDeltaSeconds,
            )
        }

        item(key = "conflict_mode_card") {
            ConflictModeCard(
                currentMode = settings.conflictMode,
                onSelectMode = onUpdateConflictMode,
            )
        }

        item(key = "log_viewer_card") {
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = "Run Log (log.txt)",
                                style = MaterialTheme.typography.titleMedium,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                val logText = uiState.fullLogText
                                if (logText.isNotBlank()) {
                                    clipboard.setText(AnnotatedString(logText))
                                    onNotifyMessage("Copied log.txt to clipboard")
                                }
                            },
                            enabled = uiState.fullLogText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("copy_log_button"),
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.copy_log))
                        }

                        FilledTonalButton(
                            onClick = { exportLogLauncher.launch("log.txt") },
                            enabled = uiState.fullLogText.isNotBlank(),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("export_log_button"),
                        ) {
                            Icon(Icons.Filled.FileDownload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(stringResource(R.string.export_log))
                        }
                    }

                    val displayText = uiState.fullLogText.ifBlank {
                        "No batch runs recorded yet.\nRun a geotagging batch to generate log.txt output."
                    }

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(DeepPineCanvas)
                            .horizontalScroll(rememberScrollState())
                            .padding(14.dp),
                    ) {
                        Text(
                            text = displayText,
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = Color(0xFFD7EBE2),
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TimeOffsetSettingsCard(
    timeOffsetMinutes: Int,
    onUpdateOffset: (Int) -> Unit,
) {
    val hours = timeOffsetMinutes / 60
    val minutes = timeOffsetMinutes % 60
    val sampleBaseMs = 12 * 3_600_000L // 12:00:00
    val shiftedMs = sampleBaseMs + (timeOffsetMinutes * 60_000L)
    val previewStr = LogFormatter.formatUtcTimestamp(shiftedMs).substring(11, 19)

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Icon(
                    imageVector = Icons.Filled.Schedule,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                )
                Column {
                    Text(
                        text = "Camera Time Offset (TIME_OFFSET)",
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = "Added to camera DateTimeOriginal to obtain UTC time",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column {
                    Text(
                        text = LogFormatter.formatOffset(timeOffsetMinutes),
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        text = "12:00:00 camera → $previewStr UTC",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }

                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdateOffset(timeOffsetMinutes - 60) },
                        modifier = Modifier.testTag("offset_minus_hour"),
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "Subtract 1 hour")
                    }
                    Text(
                        text = "${hours}h",
                        fontFamily = MonoFontFamily,
                        style = MaterialTheme.typography.labelLarge,
                    )
                    IconButton(
                        onClick = { onUpdateOffset(timeOffsetMinutes + 60) },
                        modifier = Modifier.testTag("offset_plus_hour"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add 1 hour")
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Fine minute drift (${minutes}m)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = { onUpdateOffset(timeOffsetMinutes - 1) },
                        modifier = Modifier.testTag("offset_minus_min"),
                    ) {
                        Icon(Icons.Filled.Remove, contentDescription = "Subtract 1 minute")
                    }
                    IconButton(
                        onClick = { onUpdateOffset(timeOffsetMinutes + 1) },
                        modifier = Modifier.testTag("offset_plus_min"),
                    ) {
                        Icon(Icons.Filled.Add, contentDescription = "Add 1 minute")
                    }
                }
            }

            val presets = listOf(
                0 to "0h UTC",
                5 * 60 to "+5h (EST)",
                8 * 60 to "+8h (PST)",
                -1 * 60 to "-1h (CET)",
                -2 * 60 to "-2h (EET)",
                -9 * 60 to "-9h (JST)",
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                presets.forEach { (mins, label) ->
                    FilterChip(
                        selected = timeOffsetMinutes == mins,
                        onClick = { onUpdateOffset(mins) },
                        label = { Text(label) },
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MaxMatchDeltaCard(
    currentSeconds: Int,
    onUpdateSeconds: (Int) -> Unit,
) {
    val options = listOf(
        60 to "1 min",
        120 to "2 min",
        300 to "5 min (Default)",
        900 to "15 min",
        1800 to "30 min",
        3600 to "1 hour",
    )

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
            Text(
                text = "Max Match Window (MAX_MATCH_DELTA)",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Maximum allowed time gap between photo timestamp and nearest GPX point",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                options.forEach { (secs, label) ->
                    FilterChip(
                        selected = currentSeconds == secs,
                        onClick = { onUpdateSeconds(secs) },
                        label = { Text(label) },
                    )
                }
            }
        }
    }
}

@Composable
private fun ConflictModeCard(
    currentMode: ConflictResolutionMode,
    onSelectMode: (ConflictResolutionMode) -> Unit,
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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Photos With Existing GPS",
                style = MaterialTheme.typography.titleMedium,
            )
            ConflictResolutionMode.entries.forEach { mode ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .selectable(
                            selected = mode == currentMode,
                            onClick = { onSelectMode(mode) },
                            role = Role.RadioButton,
                        )
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    RadioButton(
                        selected = mode == currentMode,
                        onClick = null,
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = mode.label,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            text = mode.subtitle,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}
