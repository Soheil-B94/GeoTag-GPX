package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.example.model.GpxTrack
import com.example.model.PhotoLogEntry
import com.example.model.PhotoProcessOutcome
import com.example.ui.theme.DeepPineCanvas
import com.example.ui.theme.MonoFontFamily
import com.example.ui.theme.SignalEmerald
import com.example.ui.theme.TrailGold
import java.util.Locale
import kotlin.math.cos

@Composable
fun TrackPreviewCanvas(
    track: GpxTrack,
    matchedEntries: List<PhotoLogEntry>,
    modifier: Modifier = Modifier,
) {
    val sampledPoints = remember(track) {
        val pts = track.points
        if (pts.size <= 350) pts
        else {
            val step = pts.size.toDouble() / 350.0
            List(350) { idx -> pts[(idx * step).toInt().coerceAtMost(pts.lastIndex)] } + pts.last()
        }
    }

    val matchedPins = remember(matchedEntries) {
        matchedEntries.filter {
            (it.outcome == PhotoProcessOutcome.ADDED || it.outcome == PhotoProcessOutcome.REPLACED) &&
                it.matchedLatitude != null &&
                it.matchedLongitude != null
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(DeepPineCanvas)
            .border(1.dp, SignalEmerald.copy(alpha = 0.25f), RoundedCornerShape(16.dp))
            .padding(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "TRACK PREVIEW",
                style = MaterialTheme.typography.labelSmall,
                color = SignalEmerald,
            )
            Text(
                text = "${track.points.size} pts",
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFFB7D6C8),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(148.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF091A14)),
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val pad = 20.dp.toPx()
                val drawW = (size.width - pad * 2f).coerceAtLeast(1f)
                val drawH = (size.height - pad * 2f).coerceAtLeast(1f)

                // Subtle cartographic grid lines
                val gridColor = Color(0xFF1A3A2F)
                for (i in 1..3) {
                    val y = size.height * i / 4f
                    drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
                for (i in 1..5) {
                    val x = size.width * i / 6f
                    drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
                }

                val midLatRad = Math.toRadians((track.minLat + track.maxLat) / 2.0)
                val cosLat = cos(midLatRad).coerceAtLeast(0.1)
                val rawSpanLon = (track.maxLon - track.minLon) * cosLat
                val rawSpanLat = track.maxLat - track.minLat

                val spanLon = if (rawSpanLon < 1e-6) 1e-4 else rawSpanLon
                val spanLat = if (rawSpanLat < 1e-6) 1e-4 else rawSpanLat

                val scale = minOf(drawW / spanLon.toFloat(), drawH / spanLat.toFloat())
                val contentW = spanLon.toFloat() * scale
                val contentH = spanLat.toFloat() * scale
                val offsetX = (size.width - contentW) / 2f
                val offsetY = (size.height - contentH) / 2f

                fun project(lat: Double, lon: Double): Offset {
                    val x = offsetX + (((lon - track.minLon) * cosLat).toFloat() * scale)
                    val y = offsetY + contentH - ((lat - track.minLat).toFloat() * scale)
                    return Offset(x, y)
                }

                if (sampledPoints.isNotEmpty()) {
                    val path = Path()
                    val first = project(sampledPoints.first().latitude, sampledPoints.first().longitude)
                    path.moveTo(first.x, first.y)
                    for (i in 1 until sampledPoints.size) {
                        val pt = project(sampledPoints[i].latitude, sampledPoints[i].longitude)
                        path.lineTo(pt.x, pt.y)
                    }

                    // Glow stroke
                    drawPath(
                        path = path,
                        color = SignalEmerald.copy(alpha = 0.28f),
                        style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )
                    // Main route stroke
                    drawPath(
                        path = path,
                        color = SignalEmerald,
                        style = Stroke(width = 3.5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                    )

                    val startPt = project(sampledPoints.first().latitude, sampledPoints.first().longitude)
                    val endPt = project(sampledPoints.last().latitude, sampledPoints.last().longitude)

                    drawCircle(color = Color.White, radius = 6.5f, center = startPt)
                    drawCircle(color = SignalEmerald, radius = 4f, center = startPt)

                    drawCircle(color = Color.White, radius = 6.5f, center = endPt)
                    drawCircle(color = TrailGold, radius = 4f, center = endPt)
                }

                for (pin in matchedPins) {
                    val pt = project(pin.matchedLatitude!!, pin.matchedLongitude!!)
                    drawCircle(color = TrailGold.copy(alpha = 0.35f), radius = 10f, center = pt)
                    drawCircle(color = TrailGold, radius = 5f, center = pt)
                }
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = String.format(Locale.US, "%.4f°, %.4f°", track.minLat, track.minLon),
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF91B2A4),
            )
            Text(
                text = if (matchedPins.isNotEmpty()) "${matchedPins.size} tagged pin(s)" else "Start • End",
                fontFamily = MonoFontFamily,
                style = MaterialTheme.typography.labelSmall,
                color = TrailGold,
            )
        }
    }
}
