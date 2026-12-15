package com.sharonZ.slowdown.service

import android.os.Handler
import android.os.Looper
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * 使用时间追踪管理器（v2：单一数据源重构）
 *
 * 架构决策：UsageStatsManager 是唯一计时数据源（Bug #2 修复）。
 * 旧版同时维护"无障碍事件手动累加"和"UsageStats 同步覆盖"两套写入，
 * 共享一个不分包名的缓冲区——造成跨应用串数据、同步间隙双重计数、
 * strict 模式基于虚高数据强制关闭应用。与其修补对账逻辑，不如只留一个写入者：
 * - 计时精度退化为同步间隔（接近限额时 60s），对"提醒类"产品足够
 * - 数据库里的值永远来自系统统计，可解释、可复现
 *
 * 职责：
 * 1. 定期触发 UsageStats → 数据库同步（接近限额时自动缩短间隔）
 * 2. 同步完成后通知监听者复查当前前台应用的警告
 * 3. 基于数据库值给出警告决策（阈值逻辑在 UsageWarningPolicy）
 */
class UsageTrackingManager(
    private val repository: SlowDownRepository
) {
    companion object {
        private const val TAG = "UsageTrackingManager"
        private const val DEFAULT_SYNC_INTERVAL_MS = 5 * 60 * 1000L  // 默认 5 分钟
        private const val SHORT_SYNC_INTERVAL_MS = 60 * 1000L        // 接近限额时 1 分钟
        private const val SHORT_LIMIT_THRESHOLD = 10                 // 限额小于 10 分钟时使用短同步间隔
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val syncMutex = Mutex()
    private var currentSyncInterval = DEFAULT_SYNC_INTERVAL_MS

    // 同步完成后的回调，参数是本次同步中更新的包名集合
    private var onSyncCompleteListener: ((Set<String>) -> Unit)? = null

    fun setOnSyncCompleteListener(listener: ((Set<String>) -> Unit)?) {
        onSyncCompleteListener = listener
    }

    // 定期同步任务
    private val syncRunnable = object : Runnable {
        override fun run() {
            AppLog.d(TAG, "Running periodic UsageStats sync (interval: ${currentSyncInterval / 1000}s)")
            scope.launch {
                try {
                    syncUsageStats()
                    updateSyncInterval()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    AppLog.e(TAG, "Failed to sync usage stats: ${e.message}")
                }
            }
            handler.postDelayed(this, currentSyncInterval)
        }
    }

    /**
     * 启动定期同步
     */
    fun startPeriodicSync() {
        scope.launch {
            updateSyncInterval()
            AppLog.d(TAG, "Starting periodic sync (interval: ${currentSyncInterval / 1000}s)")
            handler.post(syncRunnable)
        }
    }

    /**
     * 停止定期同步（服务销毁时调用，同时取消进行中的同步协程）
     */
    fun stopPeriodicSync() {
        AppLog.d(TAG, "Stopping periodic sync")
        handler.removeCallbacks(syncRunnable)
        scope.cancel()
    }

    /**
     * 立即同步使用统计（用于打开应用时即时获取最新数据）。
     * 同步完成后 onSyncCompleteListener 会触发警告复查，调用方无需 sleep 等待。
     */
    fun syncNow() {
        AppLog.d(TAG, "Triggering immediate UsageStats sync")
        scope.launch {
            try {
                syncUsageStats()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                AppLog.e(TAG, "Failed to sync usage stats: ${e.message}")
            }
        }
    }

    /**
     * 单一写入路径：解析与落库统一在 repository（共享 UsageStatsParser）
     */
    suspend fun syncUsageStats() {
        syncMutex.withLock {
            val updatedPackages = repository.syncAllMonitoredAppsUsage()
            if (updatedPackages.isNotEmpty()) {
                onSyncCompleteListener?.invoke(updatedPackages)
            }
        }
    }

    /**
     * 根据监控应用的状态动态调整同步间隔
     * 使用 1 分钟间隔的条件（满足任一）：
     * - 有应用限额 < 10 分钟
     * - 有应用使用时间 ≥ 80% 限额（且该应用启用了提醒）
     * 否则使用默认 5 分钟间隔
     */
    private suspend fun updateSyncInterval() {
        val monitoredApps = repository.monitoredApps.first()
        val todayDate = java.time.LocalDate.now().toString()

        var needShortInterval = false

        for (app in monitoredApps) {
            if (!app.isEnabled) continue

            val dailyLimit = app.dailyLimitMinutes
            if (dailyLimit == null || dailyLimit <= 0) continue  // 无限制的应用不影响同步间隔

            // 条件1：限额 < 10 分钟
            if (dailyLimit < SHORT_LIMIT_THRESHOLD) {
                needShortInterval = true
                AppLog.d(TAG, "Short interval needed: ${app.packageName} has limit $dailyLimit < $SHORT_LIMIT_THRESHOLD min")
                break
            }

            // 条件2：使用时间 ≥ 80% 限额
            val usageRecord = repository.getUsageRecord(app.packageName, todayDate)
            val currentMinutes = usageRecord?.usageMinutes ?: 0
            val usageRatio = currentMinutes.toDouble() / dailyLimit

            if (usageRatio >= UsageWarningPolicy.WARNING_THRESHOLD) {
                needShortInterval = true
                AppLog.d(TAG, "Short interval needed: ${app.packageName} at ${(usageRatio * 100).toInt()}%")
                break
            }
        }

        val newInterval = if (needShortInterval) SHORT_SYNC_INTERVAL_MS else DEFAULT_SYNC_INTERVAL_MS

        if (newInterval != currentSyncInterval) {
            AppLog.d(TAG, "Sync interval changed: ${currentSyncInterval / 1000}s -> ${newInterval / 1000}s")
            currentSyncInterval = newInterval
        }
    }

    /**
     * 检查使用时间警告类型。
     * 直接读数据库值（由定期/即时同步保持新鲜），决策逻辑在 UsageWarningPolicy。
     */
    suspend fun checkUsageWarning(packageName: String): UsageWarningType? {
        val app = repository.getMonitoredApp(packageName) ?: return null
        if (!app.isEnabled) return null
        val todayDate = java.time.LocalDate.now().toString()
        val currentMinutes = repository.getUsageRecord(packageName, todayDate)?.usageMinutes ?: 0

        val warning = UsageWarningPolicy.decideWarning(currentMinutes, app.dailyLimitMinutes, app.limitMode)
        AppLog.d(TAG, "checkUsageWarning($packageName): $currentMinutes/${app.dailyLimitMinutes} min, mode=${app.limitMode} -> $warning")
        return warning
    }
}

/**
 * 使用时间警告类型
 */
enum class UsageWarningType {
    SOFT_REMINDER,          // ≥80% 软提醒（深呼吸弹窗）
    LIMIT_REACHED_SOFT,     // 100% 软提醒（温和警告，可继续）
    LIMIT_REACHED_STRICT    // 100% 强制关闭
}
