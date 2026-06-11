package com.sharonZ.slowdown.viewmodel

import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Bug #3 复现：OverlayActivity 的按钮回调里 recordAndFinish() 之后紧跟 finish()，
 * Activity 销毁触发 onCleared → viewModelScope.cancel()，写库协程在 insert 前
 * 就被取消 —— 干预记录非确定性丢失，统计系统性少记。
 *
 * 契约：用户做出选择后，无论 ViewModel 何时被 clear，记录必须落库。
 */
@OptIn(ExperimentalCoroutinesApi::class)
class OverlayViewModelRecordTest {

    private val testDispatcher = StandardTestDispatcher()
    private lateinit var repository: SlowDownRepository

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        repository = mockk(relaxed = true)
        every { repository.serviceEnabled } returns flowOf(true)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `record survives ViewModel clear right after user choice`() = runTest(testDispatcher) {
        // 生产环境里这个 scope 是 SlowDownApp.applicationScope —— 比任何 Activity 都活得久
        val externalScope = CoroutineScope(SupervisorJob() + testDispatcher)
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, OverlayViewModel.Factory(repository, externalScope))
            .get(OverlayViewModel::class.java)

        vm.recordAndFinish("continued")
        store.clear()   // 模拟 finish() → onCleared → viewModelScope.cancel()
        advanceUntilIdle()

        coVerify(exactly = 1) { repository.recordIntervention(any()) }
    }

    @Test
    fun `record is skipped when service is disabled`() = runTest(testDispatcher) {
        every { repository.serviceEnabled } returns flowOf(false)
        val externalScope = CoroutineScope(SupervisorJob() + testDispatcher)
        val store = ViewModelStore()
        val vm = ViewModelProvider(store, OverlayViewModel.Factory(repository, externalScope))
            .get(OverlayViewModel::class.java)

        vm.recordAndFinish("cancelled")
        advanceUntilIdle()

        coVerify(exactly = 0) { repository.recordIntervention(any()) }
    }
}
