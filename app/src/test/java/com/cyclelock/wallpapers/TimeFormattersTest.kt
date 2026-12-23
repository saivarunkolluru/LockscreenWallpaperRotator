package com.cyclelock.wallpapers

import com.cyclelock.wallpapers.util.TimeFormatters
import org.junit.Assert.assertEquals
import org.junit.Test

class TimeFormattersTest {

    @Test
    fun formatsRelativeTimestamps() {
        val now = 1_000_000_000L
        assertEquals("Never", TimeFormatters.formatRelative(0L, now))
        assertEquals("Just now", TimeFormatters.formatRelative(now - 5_000L, now))
        assertEquals("42s ago", TimeFormatters.formatRelative(now - 42_000L, now))
        assertEquals("7m ago", TimeFormatters.formatRelative(now - 7 * 60_000L, now))
        assertEquals("3h ago", TimeFormatters.formatRelative(now - 3 * 3_600_000L, now))
        assertEquals("Yesterday", TimeFormatters.formatRelative(now - 28 * 3_600_000L, now))
        assertEquals("4d ago", TimeFormatters.formatRelative(now - 4 * 86_400_000L, now))
    }

    @Test
    fun formatsIntervalLabels() {
        assertEquals("Every 15 min", TimeFormatters.formatIntervalLabel(15))
        assertEquals("Every 1 hour", TimeFormatters.formatIntervalLabel(60))
        assertEquals("Every 6 hours", TimeFormatters.formatIntervalLabel(360))
        assertEquals("Every 24 hours", TimeFormatters.formatIntervalLabel(1440))
    }
}
