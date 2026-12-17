package com.example.util

import com.example.model.PhotoLogEntry
import com.example.model.ProcessingStats
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object LogFormatter {

    fun formatRunLog(
        startedAtMs: Long,
        entries: List<PhotoLogEntry>,
        stats: ProcessingStats?,
        startupError: String? = null,
    ): String {
        val sb = StringBuilder()
        val headerFmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US)
        sb.append(headerFmt.format(Date(startedAtMs))).append("\n\n")

        if (!startupError.isNullOrBlank()) {
            sb.append("Error:\n").append(startupError).append("\n\n")
        }

        for (entry in entries) {
            sb.append(entry.fileName).append('\n')
            sb.append(entry.statusLine).append("\n\n")
        }

        if (stats != null) {
            sb.append(formatSummary(stats)).append('\n')
        }
        return sb.toString()
    }

    fun formatSummary(stats: ProcessingStats): String {
        return buildString {
            appendLine("=================================")
            appendLine("Finished")
            appendLine("=================================")
            appendLine("Total Photos : ${stats.total}")
            appendLine("GPS Added    : ${stats.added}")
            appendLine("GPS Replaced : ${stats.replaced}")
            appendLine("Skipped      : ${stats.skipped}")
            appendLine("No Match     : ${stats.noMatch}")
            append("Errors       : ${stats.errors}")
        }
    }

    fun formatUtcTimestamp(utcMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US).apply {
            timeZone = java.util.TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(utcMs))
    }

    fun formatOffset(totalMinutes: Int): String {
        val sign = if (totalMinutes >= 0) "+" else "-"
        val absMin = kotlin.math.abs(totalMinutes)
        val hrs = absMin / 60
        val mins = absMin % 60
        return if (mins == 0) {
            "${sign}${hrs}h"
        } else {
            "${sign}${hrs}h ${mins}m"
        }
    }

    fun formatDeltaSeconds(seconds: Long): String {
        val absSec = kotlin.math.abs(seconds)
        return when {
            absSec < 60L -> "${absSec}s"
            absSec % 60L == 0L -> "${absSec / 60L}m"
            else -> "${absSec / 60L}m ${absSec % 60L}s"
        }
    }
}
