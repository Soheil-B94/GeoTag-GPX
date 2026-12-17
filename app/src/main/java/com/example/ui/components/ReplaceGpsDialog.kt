package com.example.ui.components

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.model.GpsConflictPrompt
import com.example.ui.ConflictDecision
import com.example.ui.theme.MonoFontFamily
import com.example.util.LogFormatter
import java.util.Locale

@Composable
fun ReplaceGpsDialog(
    prompt: GpsConflictPrompt,
    onDecision: (ConflictDecision) -> Unit,
) {
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = { /* Require explicit Skip/Replace choice during batch run */ },
        icon = {
            Icon(
                imageVector = Icons.Filled.Warning,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.tertiary,
            )
        },
        title = {
            Text(
                text = stringResource(R.string.replace_gps_title),
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    AsyncImage(
                        model = prompt.photoUri,
                        contentDescription = prompt.fileName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(56.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = prompt.fileName,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = "Track match Δ ${LogFormatter.formatDeltaSeconds(prompt.timeDeltaSeconds)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(12.dp),
                        )
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CoordinateRow(
                        label = "EXISTING GPS",
                        coords = String.format(
                            Locale.US,
                            "%.6f, %.6f",
                            prompt.existingLat,
                            prompt.existingLon,
                        ),
                        accent = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    CoordinateRow(
                        label = "NEW GPX GPS",
                        coords = String.format(
                            Locale.US,
                            "%.6f, %.6f",
                            prompt.newLat,
                            prompt.newLon,
                        ),
                        accent = MaterialTheme.colorScheme.primary,
                    )
                    if (prompt.newElevation != null) {
                        Text(
                            text = String.format(Locale.US, "Elevation: %.1f m", prompt.newElevation),
                            fontFamily = MonoFontFamily,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                OutlinedButton(
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(prompt.googleMapsUrl))
                        runCatching { context.startActivity(intent) }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("open_maps_conflict_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(stringResource(R.string.open_google_maps))
                    Spacer(modifier = Modifier.width(6.dp))
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                }

                Text(
                    text = stringResource(R.string.replace_gps_question),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium,
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    TextButton(
                        onClick = { onDecision(ConflictDecision.SKIP_ALL) },
                        modifier = Modifier.testTag("skip_all_button"),
                    ) {
                        Text("Skip all")
                    }
                    TextButton(
                        onClick = { onDecision(ConflictDecision.REPLACE_ALL) },
                        modifier = Modifier.testTag("replace_all_button"),
                    ) {
                        Text("Replace all")
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onDecision(ConflictDecision.REPLACE) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                ),
                modifier = Modifier.testTag("replace_gps_button"),
            ) {
                Text(stringResource(R.string.replace_photo))
            }
        },
        dismissButton = {
            OutlinedButton(
                onClick = { onDecision(ConflictDecision.SKIP) },
                modifier = Modifier.testTag("skip_gps_button"),
            ) {
                Text(stringResource(R.string.skip_photo))
            }
        },
    )
}

@Composable
private fun CoordinateRow(
    label: String,
    coords: String,
    accent: androidx.compose.ui.graphics.Color,
) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = accent,
        )
        Text(
            text = coords,
            fontFamily = MonoFontFamily,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.Medium,
        )
    }
}
