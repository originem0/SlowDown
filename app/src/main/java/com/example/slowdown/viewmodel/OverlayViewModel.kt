package com.sharonZ.slowdown.viewmodel

import com.sharonZ.slowdown.util.AppLog
import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sharonZ.slowdown.data.local.entity.InterventionRecord
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

class OverlayViewModel(
    private val repository: SlowDownRepository,
    // 必须比本 ViewModel 活得久的作用域（生产环境传 SlowDownApp.applicationScope）。
    // recordAndFinish 之后 Activity 立即 finish()，viewModelScope 会被取消，
    // 写库协程若挂在 viewModelScope 上会非确定性丢失（Bug #3）。
    private val externalScope: CoroutineScope
) : ViewModel() {

    companion object {
        private const val TAG = "SlowDown"
    }

    private val _countdown = MutableStateFlow(10)
    val countdown: StateFlow<Int> = _countdown.asStateFlow()

    private val _canContinue = MutableStateFlow(false)
    val canContinue: StateFlow<Boolean> = _canContinue.asStateFlow()

    private var countdownJob: Job? = null
    private var startTime: Long = 0
    private var packageName: String = ""
    private var appName: String = ""
    private var initialCountdown: Int = 10
    private val recordClaimed = AtomicBoolean(false)

    fun startCountdown(packageName: String, appName: String, seconds: Int) {
        this.packageName = packageName
        this.appName = appName
        this.initialCountdown = seconds.coerceIn(3, 30)
        this.startTime = SystemClock.elapsedRealtime()
        recordClaimed.set(false)

        _countdown.value = this.initialCountdown
        _canContinue.value = false

        countdownJob?.cancel()
        countdownJob = viewModelScope.launch {
            for (i in this@OverlayViewModel.initialCountdown downTo 1) {
                _countdown.value = i
                delay(1000)
            }
            _countdown.value = 0
            _canContinue.value = true
        }
    }

    /**
     * 检查服务是否仍然启用
     * 用于在执行用户操作前验证服务状态
     */
    suspend fun isServiceEnabled(): Boolean {
        return repository.serviceEnabled.first()
    }

    /**
     * 记录干预结果
     * 只有在服务启用时才记录，避免服务禁用后仍写入数据
     *
     * 注意挂在 externalScope 而非 viewModelScope：调用方紧接着就会 finish()
     */
    fun recordAndFinish(userChoice: String) {
        if (!recordClaimed.compareAndSet(false, true)) return
        // 在取消敏感的窗口外先快照状态，避免 Activity 销毁后读到被重置的字段
        val snapshotStartTime = startTime
        val snapshotPackage = packageName
        val snapshotAppName = appName
        val snapshotCountdown = initialCountdown

        externalScope.launch {
            // Bug fix #1: 检查服务是否启用，禁用时跳过记录
            val serviceEnabled = repository.serviceEnabled.first()
            if (!serviceEnabled) {
                AppLog.d(TAG, "[Overlay] Service disabled, skip recording intervention")
                return@launch
            }

            val actualWaitTime = ((SystemClock.elapsedRealtime() - snapshotStartTime) / 1000).toInt()
            // 边界值验证：actualWaitTime应该在合理范围内（1-300秒）
            val validatedWaitTime = actualWaitTime.coerceIn(1, 300)

            repository.recordIntervention(
                InterventionRecord(
                    packageName = snapshotPackage,
                    appName = snapshotAppName,
                    timestamp = System.currentTimeMillis(),
                    interventionType = "countdown",
                    userChoice = userChoice,
                    countdownDuration = snapshotCountdown,
                    actualWaitTime = validatedWaitTime
                )
            )
        }
    }

    override fun onCleared() {
        super.onCleared()
        countdownJob?.cancel()
    }

    class Factory(
        private val repository: SlowDownRepository,
        private val externalScope: CoroutineScope
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return OverlayViewModel(repository, externalScope) as T
        }
    }
}
