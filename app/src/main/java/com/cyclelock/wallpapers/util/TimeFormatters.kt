package com.cyclelock.wallpapers.util

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object TimeFormatters {

    fun formatRelative(timestampMillis: Long, nowMillis: Long = System.currentTimeMillis()): String {
        if (timestampMillis <= 0L) return "Never"
        val diff = (nowMillis - timestampMillis).coerceAtLeast(0L)
        val seconds = diff / 1000L
        val minutes = seconds / 60L
        val hours = minutes / 60L
        val days = hours / 24L

        return when {
            seconds < 15 -> "Just now"
            seconds < 60 -> "${seconds}s ago"
            minutes < 60 -> "${minutes}m ago"
            hours < 24 -> "${hours}h ago"
            days == 1L -> "Yesterday"
            days < 7 -> "${days}d ago"
            else -> formatDateShort(timestampMillis)
        }
    }

    fun formatDateTime(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return "—"
        val fmt = SimpleDateFormat("MMM d, h:mm a", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }

    fun formatDateShort(timestampMillis: Long): String {
        if (timestampMillis <= 0L) return "—"
        val fmt = SimpleDateFormat("MMM d", Locale.getDefault())
        return fmt.format(Date(timestampMillis))
    }

    fun formatIntervalLabel(minutes: Int): String {
        return when {
            minutes < 60 -> "Every $minutes min"
            minutes == 60 -> "Every 1 hour"
            minutes % 60 == 0 -> "Every ${minutes / 60} hours"
            else -> "Every $minutes min"
        }
    }
}
