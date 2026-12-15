package com.sharonZ.slowdown.viewmodel

import android.app.Application
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.data.local.dao.SuccessRateStat
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.BackgroundStartStatus
import com.sharonZ.slowdown.util.MiuiHelper
import com.sharonZ.slowdown.util.PermissionHelper
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

/**
 * Bug #4 复现：MiuiHelper.canBackgroundStart 在反射检测失败（HyperOS 改内部 API、
 * checkOpNoThrow 不可用等）时返回 false，DashboardViewModel.refreshPermissions
 * 把它当作"权限被拒绝"，静默调用 setServiceEnabled(false) —— 用户的保护被
 * 永久关闭且毫无提示。
 *
 * 契约：检测结果"未知"绝不能触发自动关闭；只有权限被确定性拒绝/缺失才可以。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModelAutoDisableTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: SlowDownRepository
    private val context: Application = mockk(relaxed = true)

    private suspend fun TestScope.collectUsage(
        apps: List<MonitoredApp>,
        records: Map<String, Int>
    ): DashboardViewModel {
        every { repository.monitoredApps } returns flowOf(apps)
        every { repository.todayUsageByPackage() } returns flowOf(records)
        every { MiuiHelper.backgroundStartStatus(any()) } returns BackgroundStartStatus.GRANTED

        val viewModel = DashboardViewModel(repository, context)
        backgroundScope.launch(UnconfinedTestDispatcher(testDispatcher.scheduler)) { viewModel.usage.collect {} }
        advanceUntilIdle()
        return viewModel
    }

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        mockkObject(PermissionHelper)
        mockkObject(MiuiHelper)

        // 核心权限全部就绪
        every { MiuiHelper.isMiui() } returns true
        every { PermissionHelper.isAccessibilityEnabled(any()) } returns true
        every { PermissionHelper.canDrawOverlays(any()) } returns true
        every { PermissionHelper.isIgnoringBatteryOptimizations(any()) } returns true
        every { PermissionHelper.hasUsageStatsPermission(any()) } returns true

        repository = mockk(relaxed = true)
        every { repository.serviceEnabled } returns MutableStateFlow(true)
        every { repository.miuiAutoStartConfirmed } returns MutableStateFlow(true)
        every { repository.miuiBatterySaverConfirmed } returns MutableStateFlow(true)
        every { repository.miuiLockAppConfirmed } returns MutableStateFlow(true)
        every { repository.getTodayCount() } returns flowOf(0)
        every { repository.getTodaySuccessRate() } returns flowOf(SuccessRateStat(0, 0))
        every { repository.monitoredApps } returns flowOf(emptyList())
        every { repository.todayUsageByPackage() } returns flowOf(emptyMap())
        every { repository.getTopApps() } returns flowOf(emptyList())
        every { repository.getTodayAverageDecisionTime() } returns flowOf(null)
        every { repository.getTodayInterventions() } returns flowOf(emptyList())
        every { repository.getTodayHourlyDistribution() } returns flowOf(emptyList())
        coEvery { repository.setServiceEnabled(any()) } returns Unit
    }

    @After
    fun tearDown() {
        unmockkAll()
        Dispatchers.resetMain()
    }

    @Test
    fun `MIUI check failure must not silently disable protection`() = runTest(testDispatcher) {
        // 反射检测失败 → UNKNOWN：不知道 ≠ 被拒绝，绝不能关闭用户的保护
        every { MiuiHelper.backgroundStartStatus(any()) } returns BackgroundStartStatus.UNKNOWN

        DashboardViewModel(repository, context)
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.setServiceEnabled(false) }
    }

    @Test
    fun `MIUI background popup definitively denied disables service`() = runTest(testDispatcher) {
        every { MiuiHelper.backgroundStartStatus(any()) } returns BackgroundStartStatus.DENIED

        DashboardViewModel(repository, context)
        advanceUntilIdle()

        coVerify(atLeast = 1) { repository.setServiceEnabled(false) }
    }

    @Test
    fun `auto disable respects persisted service state not placeholder`() = runTest(testDispatcher) {
        // 权限确实缺失，但持久化的开关本来就是关的 → 不应再写一次 false
        every { MiuiHelper.backgroundStartStatus(any()) } returns BackgroundStartStatus.GRANTED
        every { PermissionHelper.isAccessibilityEnabled(any()) } returns false
        every { repository.serviceEnabled } returns MutableStateFlow(false)

        DashboardViewModel(repository, context)
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.setServiceEnabled(any()) }
    }

    @Test
    fun `genuinely missing core permission still disables service`() = runTest(testDispatcher) {
        every { MiuiHelper.backgroundStartStatus(any()) } returns BackgroundStartStatus.GRANTED
        every { PermissionHelper.isAccessibilityEnabled(any()) } returns false

        DashboardViewModel(repository, context)
        advanceUntilIdle()

        coVerify(atLeast = 1) { repository.setServiceEnabled(false) }
    }

    @Test
    fun `usage with no records stays unknown instead of appearing as zero`() = runTest(testDispatcher) {
        val app = MonitoredApp(packageName = "example.app", appName = "Example")

        val viewModel = collectUsage(listOf(app), emptyMap())

        assertEquals(DashboardUsage(appCount = 1, minutes = null), viewModel.usage.value)
    }

    @Test
    fun `recorded zero usage remains a real zero`() = runTest(testDispatcher) {
        val app = MonitoredApp(packageName = "example.app", appName = "Example")

        val viewModel = collectUsage(listOf(app), mapOf(app.packageName to 0))

        assertEquals(DashboardUsage(appCount = 1, minutes = 0), viewModel.usage.value)
    }
}
