package com.sharonZ.slowdown.viewmodel

import android.app.Application
import com.sharonZ.slowdown.util.AppLog
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.AppInfo
import com.sharonZ.slowdown.util.PackageUtils
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

class AppListViewModel(
    private val repository: SlowDownRepository,
    private val context: Application
) : ViewModel() {

    companion object {
        private const val TAG = "AppListViewModel"
    }

    private val _installedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val installedApps: StateFlow<List<AppInfo>> = _installedApps.asStateFlow()

    val monitoredApps: StateFlow<List<MonitoredApp>> = repository.monitoredApps
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val usageMap = repository.todayUsageByPackage()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading.asStateFlow()

    // Map of package name to today's usage in minutes
    private val _saveError = MutableStateFlow(false)
    val saveError = _saveError.asStateFlow()

    init { loadInstalledApps() }

    fun loadInstalledApps() {
        viewModelScope.launch {
            _isLoading.value = true
            try {
                _installedApps.value = withTimeoutOrNull(15_000L) {
                    withContext(Dispatchers.IO) { PackageUtils.getInstalledApps(context) }
                }.orEmpty()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Unable to list applications", e)
            } finally {
                _isLoading.value = false
            }
        }
    }

    fun toggleApp(appInfo: AppInfo, isMonitored: Boolean) {
        viewModelScope.launch {
            try {
                if (isMonitored) {
                    repository.removeMonitoredApp(appInfo.packageName)
                } else {
                    val app = MonitoredApp(
                        packageName = appInfo.packageName, appName = appInfo.appName,
                        countdownSeconds = repository.defaultCountdown.first()
                    )
                    repository.addSelectedApps(listOf(app))
                    repository.syncAppUsage(appInfo.packageName)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _saveError.value = true
                AppLog.e(TAG, "Unable to update monitoring", e)
            }
        }
    }

    fun dismissError() { _saveError.value = false }

    class Factory(
        private val repository: SlowDownRepository,
        private val context: Application
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppListViewModel(repository, context) as T
        }
    }
}
