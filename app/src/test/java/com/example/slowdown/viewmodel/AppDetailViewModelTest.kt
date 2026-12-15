package com.sharonZ.slowdown.viewmodel

import com.sharonZ.slowdown.data.local.entity.UsageRecord
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

/**
 * AppDetailViewModel 逻辑的单元测试
 * 测试周平均使用时间计算
 */
class AppDetailViewModelTest {

    @Test
    fun `getWeeklyAverage returns 0 when no records`() {
        val records = emptyList<UsageRecord>()
        val average = sevenDayAverage(records)
        assertEquals(0, average)
    }

    @Test
    fun `getWeeklyAverage returns correct average for single record`() {
        val records = listOf(
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().toString(),
                usageMinutes = 60
            )
        )
        val average = sevenDayAverage(records)
        assertEquals(8, average)
    }

    @Test
    fun `getWeeklyAverage returns correct average for multiple records`() {
        val records = listOf(
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().toString(),
                usageMinutes = 60
            ),
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().minusDays(1).toString(),
                usageMinutes = 30
            ),
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().minusDays(2).toString(),
                usageMinutes = 90
            )
        )
        val average = sevenDayAverage(records)
        assertEquals(25, average)
    }

    @Test
    fun `getWeeklyAverage handles uneven division`() {
        val records = listOf(
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().toString(),
                usageMinutes = 10
            ),
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().minusDays(1).toString(),
                usageMinutes = 20
            )
        )
        val average = sevenDayAverage(records)
        assertEquals(4, average)
    }

    @Test
    fun `getWeeklyAverage with integer division rounds down`() {
        val records = listOf(
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().toString(),
                usageMinutes = 10
            ),
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().minusDays(1).toString(),
                usageMinutes = 11
            ),
            UsageRecord(
                packageName = "com.example.app",
                date = LocalDate.now().minusDays(2).toString(),
                usageMinutes = 12
            )
        )
        val average = sevenDayAverage(records)
        assertEquals(4, average)
    }
}
