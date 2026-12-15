package com.sharonZ.slowdown.util

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Test

class UsageDateWindowTest {

    @Test
    fun `date and start boundary use the snapshot timestamp`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val snapshot = Instant.parse("2026-12-13T16:00:00Z").toEpochMilli()

        val window = UsageDateWindow.containing(snapshot, zone)

        assertEquals(LocalDate.parse("2026-12-14"), window.date)
        assertEquals(Instant.parse("2026-12-13T16:00:00Z").toEpochMilli(), window.startTimeMs)
    }

    @Test
    fun `midnight transition assigns snapshots to their own dates`() {
        val zone = ZoneId.of("Asia/Shanghai")
        val beforeMidnight = Instant.parse("2026-12-13T15:59:59.999Z").toEpochMilli()
        val afterMidnight = Instant.parse("2026-12-13T16:00:00Z").toEpochMilli()

        val yesterday = UsageDateWindow.containing(beforeMidnight, zone)
        val today = UsageDateWindow.containing(afterMidnight, zone)

        assertEquals(LocalDate.parse("2026-12-13"), yesterday.date)
        assertEquals(LocalDate.parse("2026-12-14"), today.date)
        assertEquals(Instant.parse("2026-12-12T16:00:00Z").toEpochMilli(), yesterday.startTimeMs)
        assertEquals(Instant.parse("2026-12-13T16:00:00Z").toEpochMilli(), today.startTimeMs)
    }
}
