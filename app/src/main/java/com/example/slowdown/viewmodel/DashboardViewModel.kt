package com.sharonZ.slowdown.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.data.local.dao.AppStat
import com.sharonZ.slowdown.data.local.dao.SuccessRateStat
import com.sharonZ.slowdown.data.local.entity.InterventionRecord
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.BackgroundStartStatus
import com.sharonZ.slowdown.util.MiuiHelper
import com.sharonZ.slowdown.util.PermissionHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class TimePeriod(val labelResId: Int, val hourRange: IntRange) {
    MORNING(R.string.period_morning, 6..11),
    AFTERNOON(R.string.period_afternoon, 12..17),
    EVENING(R.string.period_evening, 18..23),
    LATE_NIGHT(R.string.period_late_night, 0..5)
}

/**
 * 时段统计数据
 */
data class PeriodStat(
    val period: TimePeriod,
    val count: Int
)

/**
 * 今日觉知时刻数据
 * 改为存储资源 ID 而非固定字符串，支持语言切换
 */
data class AwarenessMoment(
    val id: Long,
    val timeString: String,
    val messageResId: Int,
    val appName: String,
    val actualWaitTime: Int
)

data class DashboardUsage(val appCount: Int, val minutes: Int?)

class DashboardViewModel(
    private val repository: SlowDownRepository,
    private val context: Application
) : ViewModel() {

    val todayCount: StateFlow<Int> = repository.getTodayCount()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val todaySuccessRate: StateFlow<SuccessRateStat> = repository.getTodaySuccessRate()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), SuccessRateStat(0, 0))

    val usage = combine(repository.monitoredApps, repository.todayUsageByPackage()) { apps, minutes ->
        val hasRecords = apps.any { it.packageName in minutes }
        DashboardUsage(apps.size, if (hasRecords) apps.sumOf { minutes[it.packageName] ?: 0 } else null)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val topApps: StateFlow<List<AppStat>> = repository.getTopApps()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val serviceEnabled: StateFlow<Boolean> = repository.serviceEnabled
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    // 新增：平均决策时间（秒）
    val averageDecisionTime: StateFlow<Float?> = repository.getTodayAverageDecisionTime()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    // 今日干预记录
    val allTodayMoments = repository.getTodayInterventions().map { records ->
        records.map { record ->
            AwarenessMoment(record.id, formatTimestamp(record.timestamp), getAwarenessMessageResId(record),
                record.appName, record.actualWaitTime)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val periodDistribution: StateFlow<List<PeriodStat>> = repository.getTodayHourlyDistribution()
        .map { hourlyStats ->
            TimePeriod.entries.map { period ->
                val count = hourlyStats
                    .filter { it.hour in period.hourRange }
                    .sumOf { it.count }
                PeriodStat(period, count)
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // MIUI 手动确认状态
    private val miuiAutoStartConfirmed: StateFlow<Boolean> = repository.miuiAutoStartConfirmed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val miuiBatterySaverConfirmed: StateFlow<Boolean> = repository.miuiBatterySaverConfirmed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val miuiLockAppConfirmed: StateFlow<Boolean> = repository.miuiLockAppConfirmed
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), false)

    private val _permissionState = MutableStateFlow(PermissionState())
    val permissionState: StateFlow<PermissionState> = _permissionState.asStateFlow()

    init {
        refreshPermissions()
        // 监听 MIUI 确认状态变化
        viewModelScope.launch {
            combine(
                miuiAutoStartConfirmed,
                miuiBatterySaverConfirmed,
                miuiLockAppConfirmed
            ) { autoStart, battery, lock ->
                Triple(autoStart, battery, lock)
            }.collect { (autoStart, battery, lock) ->
                _permissionState.value = _permissionState.value.copy(
                    miuiAutoStartConfirmed = autoStart,
                    miuiBatterySaverConfirmed = battery,
                    miuiLockAppConfirmed = lock
                )
            }
        }
    }

    /**
     * 格式化时间戳为 "HH:mm" 格式
     */
    private fun formatTimestamp(timestamp: Long): String {
        val calendar = java.util.Calendar.getInstance().apply {
            timeInMillis = timestamp
        }
        val hour = calendar.get(java.util.Calendar.HOUR_OF_DAY)
        val minute = calendar.get(java.util.Calendar.MINUTE)
        return String.format(java.util.Locale.ROOT, "%02d:%02d", hour, minute)
    }

    /**
     * 生成觉知文案资源 ID
     */
    private fun getAwarenessMessageResId(record: InterventionRecord): Int {
        return when (record.userChoice) {
            "cancelled" -> R.plurals.awareness_chose_leave
            "continued" -> R.plurals.awareness_continued_after_breath
            "redirected" -> R.plurals.awareness_chose_redirect
            else -> R.plurals.awareness_paused_before
        }
    }

    fun refreshPermissions() {
        val isMiui = MiuiHelper.isMiui()
        val newState = PermissionState(
            accessibilityEnabled = PermissionHelper.isAccessibilityEnabled(context),
            overlayEnabled = PermissionHelper.canDrawOverlays(context),
            batteryOptimizationDisabled = PermissionHelper.isIgnoringBatteryOptimizations(context),
            usageStatsEnabled = PermissionHelper.hasUsageStatsPermission(context),
            isMiui = isMiui,
            // 三态检测：反射失败 → UNKNOWN，不等同于被拒绝
            miuiBackgroundPopup = if (isMiui) MiuiHelper.backgroundStartStatus(context) else BackgroundStartStatus.GRANTED,
            miuiAutoStartConfirmed = miuiAutoStartConfirmed.value,
            miuiBatterySaverConfirmed = miuiBatterySaverConfirmed.value,
            miuiLockAppConfirmed = miuiLockAppConfirmed.value
        )
        _permissionState.value = newState

        // 只有权限被确定性拒绝/缺失才自动关闭保护（UNKNOWN 不算）；
        // 并且以持久化的开关状态为准，而不是 stateIn 的初始占位值
        if (newState.shouldAutoDisableService) {
            viewModelScope.launch {
                if (repository.serviceEnabled.first()) {
                    repository.setServiceEnabled(false)
                }
            }
        }
    }

    fun setServiceEnabled(enabled: Boolean) {
        viewModelScope.launch {
            repository.setServiceEnabled(enabled)
        }
    }

    fun openAccessibilitySettings() = PermissionHelper.openAccessibilitySettings(context)
    fun openOverlaySettings() = PermissionHelper.openOverlaySettings(context)
    fun openBatterySettings() = PermissionHelper.openBatteryOptimizationSettings(context)

    class Factory(
        private val repository: SlowDownRepository,
        private val context: Application
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return DashboardViewModel(repository, context) as T
        }
    }
}
