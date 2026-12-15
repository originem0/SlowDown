package com.sharonZ.slowdown.viewmodel

import com.sharonZ.slowdown.data.local.entity.UsageRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class StatisticsUsageAggregationTest {
    @Test
    fun `no usage records remain unknown`() {
        assertNull(emptyList<UsageRecord>().sumUsageMinutesOrNull())
    }

    @Test
    fun `a recorded zero remains zero`() {
        val records = listOf(UsageRecord(packageName = "example.app", date = "2026-12-15", usageMinutes = 0))
        assertEquals(0, records.sumUsageMinutesOrNull())
    }

    @Test
    fun `existing records are summed`() {
        val records = listOf(
            UsageRecord("first.app", "2026-12-15", 12),
            UsageRecord("second.app", "2026-12-15", 8)
        )
        assertEquals(20, records.sumUsageMinutesOrNull())
    }
}
