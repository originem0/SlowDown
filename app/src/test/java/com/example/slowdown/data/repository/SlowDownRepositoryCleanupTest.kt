package com.sharonZ.slowdown.data.repository

import com.sharonZ.slowdown.data.local.dao.InterventionDao
import com.sharonZ.slowdown.data.local.dao.MonitoredAppDao
import com.sharonZ.slowdown.data.local.dao.UsageRecordDao
import com.sharonZ.slowdown.data.preferences.UserPreferences
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.LocalDate

/**
 * Bug #11：cleanOldData 此前是无人调用的死代码（数据库无限增长）。
 * 本测试锁定其行为契约（90 天截止线），调用接线在 AppMonitorService.onServiceConnected
 * 和每日重置分支。
 */
class SlowDownRepositoryCleanupTest {

    private lateinit var interventionDao: InterventionDao
    private lateinit var usageRecordDao: UsageRecordDao
    private lateinit var repository: SlowDownRepository

    @Before
    fun setup() {
        interventionDao = mockk(relaxed = true)
        usageRecordDao = mockk(relaxed = true)
        repository = SlowDownRepository(
            interventionDao = interventionDao,
            monitoredAppDao = mockk<MonitoredAppDao>(relaxed = true),
            usageRecordDao = usageRecordDao,
            userPreferences = mockk<UserPreferences>(relaxed = true),
            context = mockk(relaxed = true)
        )
    }

    @Test
    fun `cleanOldData deletes both tables at the 90-day cutoff`() = runTest {
        val timestampSlot = slot<Long>()
        val dateSlot = slot<String>()
        coEvery { interventionDao.deleteRecordsBefore(capture(timestampSlot)) } returns 3
        coEvery { usageRecordDao.deleteRecordsBefore(capture(dateSlot)) } returns 5

        val before = System.currentTimeMillis()
        val (deletedInterventions, deletedUsage) = repository.cleanOldData()
        val after = System.currentTimeMillis()

        assertEquals(3, deletedInterventions)
        assertEquals(5, deletedUsage)

        // 时间戳截止线 = 调用时刻 - 90 天（允许执行耗时误差）
        val expectedLow = before - 90L * 24 * 60 * 60 * 1000
        val expectedHigh = after - 90L * 24 * 60 * 60 * 1000
        assertTrue(
            "截止时间戳应是 90 天前，实际 ${timestampSlot.captured}",
            timestampSlot.captured in expectedLow..expectedHigh
        )

        // 日期截止线 = 今天 - 90 天
        assertEquals(LocalDate.now().minusDays(90).toString(), dateSlot.captured)
    }

    @Test
    fun `custom retention days are honored`() = runTest {
        val dateSlot = slot<String>()
        coEvery { interventionDao.deleteRecordsBefore(any()) } returns 0
        coEvery { usageRecordDao.deleteRecordsBefore(capture(dateSlot)) } returns 0

        repository.cleanOldData(daysToKeep = 30)

        assertEquals(LocalDate.now().minusDays(30).toString(), dateSlot.captured)
        coVerify(exactly = 1) { interventionDao.deleteRecordsBefore(any()) }
    }
}
