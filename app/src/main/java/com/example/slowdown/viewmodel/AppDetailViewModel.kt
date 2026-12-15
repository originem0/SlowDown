package com.sharonZ.slowdown.viewmodel

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.data.local.entity.UsageRecord
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.AppInfo
import com.sharonZ.slowdown.util.AppLog
import com.sharonZ.slowdown.util.PackageUtils
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

class AppDetailViewModel(
    private val repository: SlowDownRepository,
    private val context: Application,
    private val packageName: String
) : ViewModel() {

    private val _loaded = MutableStateFlow(false)
    val loaded = _loaded.asStateFlow()
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()
    private val updates = Mutex()

    private val _monitoredApp = MutableStateFlow<MonitoredApp?>(null)
    val monitoredApp: StateFlow<MonitoredApp?> = _monitoredApp.asStateFlow()

    private val _appInfo = MutableStateFlow<AppInfo?>(null)
    val appInfo: StateFlow<AppInfo?> = _appInfo.asStateFlow()

    val todayUsage: StateFlow<Int> = repository.getTodayUsage(packageName)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val recentUsage: StateFlow<List<UsageRecord>> = repository.getRecentUsage(packageName, 7)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    // 全局冷却时间（用于 UI 显示）
    val globalCooldownMinutes: StateFlow<Int> = repository.cooldownMinutes
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 5)

    private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val installedApps: StateFlow<List<AppInfo>> = _installedApps.asStateFlow()

    init {
        loadAppData()
        loadInstalledApps()
    }

    private fun loadAppData() {
        viewModelScope.launch {
            // Observe changes to the monitored app
            repository.monitoredApps
                .map { apps -> apps.find { it.packageName == packageName } }
                .collect { app ->
                    _monitoredApp.value = app
                    _loaded.value = true
                }
        }
    }

    private fun loadInstalledApps() {
        viewModelScope.launch {
            val apps = withContext(Dispatchers.IO) { PackageUtils.getInstalledApps(context) }
            _installedApps.value = apps
            _appInfo.value = apps.find { it.packageName == packageName }
        }
    }

    // 连续切换模式、冷却、跳转时，始终从上一笔已提交的配置继续修改。
    private fun update(change: (MonitoredApp) -> MonitoredApp) {
        viewModelScope.launch {
            try {
                updates.withLock {
                    val app = repository.getMonitoredApp(packageName) ?: return@withLock
                    repository.updateMonitoredApp(change(app))
                    _failed.value = false
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e("AppDetail", "Unable to save changes", e)
                _failed.value = true
            }
        }
    }

    fun updateRedirectApp(pkg: String?) = update { it.copy(redirectPackage = pkg) }
    fun updateVideoAppMode(enabled: Boolean) = update { it.copy(isVideoApp = enabled) }
    fun updateCooldownMinutes(minutes: Int?) = update { it.copy(cooldownMinutes = minutes) }
    fun updateRestrictionMode(isEnabled: Boolean, limitMode: String, dailyLimitMinutes: Int?) = update {
        it.copy(isEnabled = isEnabled, limitMode = limitMode, dailyLimitMinutes = dailyLimitMinutes)
    }

    class Factory(
        private val repository: SlowDownRepository,
        private val context: Application,
        private val packageName: String
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppDetailViewModel(repository, context, packageName) as T
        }
    }
}

/** 最近七个自然日，未使用的天数也计入分母。 */
internal fun sevenDayAverage(records: List<UsageRecord>): Int = records.sumOf { it.usageMinutes } / 7
