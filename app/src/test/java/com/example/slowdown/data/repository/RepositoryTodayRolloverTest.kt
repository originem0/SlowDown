package com.sharonZ.slowdown.data.repository

import com.sharonZ.slowdown.data.local.dao.InterventionDao
import com.sharonZ.slowdown.data.local.dao.MonitoredAppDao
import com.sharonZ.slowdown.data.local.dao.UsageRecordDao
import com.sharonZ.slowdown.data.preferences.UserPreferences
import com.sharonZ.slowdown.util.DayStartTicker
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.take
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Bug #9 复现：getTodayCount 等"今日"查询的日期边界必须跟随午夜翻转，
 * 而不是在 Flow 构造时固化。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RepositoryTodayRolloverTest {

    private val dayMs = 24 * 60 * 60 * 1000L

    @Test
    fun `getTodayCount requeries with new boundary after day rollover`() = runTest {
        val day1Start = 1_750_000_000_000L
        val day2Start = day1Start + dayMs

        // 用可控的 ticker 流模拟跨午夜
        val tickerFlow = MutableStateFlow(day1Start)
        val ticker = mockk<DayStartTicker>()
        every { ticker.dayStartFlow() } returns tickerFlow

        val queriedBounds = mutableListOf<Long>()
        val interventionDao = mockk<InterventionDao>(relaxed = true)
        every { interventionDao.getCountSince(any()) } answers {
            queriedBounds.add(firstArg())
            flowOf(queriedBounds.size)
        }

        val repository = SlowDownRepository(
            interventionDao = interventionDao,
            monitoredAppDao = mockk<MonitoredAppDao>(relaxed = true),
            usageRecordDao = mockk<UsageRecordDao>(relaxed = true),
            userPreferences = mockk<UserPreferences>(relaxed = true),
            context = mockk(relaxed = true),
            dayTicker = ticker
        )

        val collected = mutableListOf<Int>()
        val job = launch { repository.getTodayCount().take(2).toList(collected) }
        runCurrent()

        // 午夜翻转
        tickerFlow.value = day2Start
        runCurrent()
        job.join()

        assertEquals("跨天后必须用新零点重新查询", listOf(day1Start, day2Start), queriedBounds)
        assertEquals(2, collected.size)
    }
}
