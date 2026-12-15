package com.sharonZ.slowdown.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The local calendar date and start boundary represented by one UsageStats snapshot. */
data class UsageDateWindow(
    val date: LocalDate,
    val startTimeMs: Long
) {
    companion object {
        fun containing(timestampMs: Long, zoneId: ZoneId = ZoneId.systemDefault()): UsageDateWindow {
            val date = Instant.ofEpochMilli(timestampMs).atZone(zoneId).toLocalDate()
            val startTimeMs = date.atStartOfDay(zoneId).toInstant().toEpochMilli()
            return UsageDateWindow(date, startTimeMs)
        }
    }
}
