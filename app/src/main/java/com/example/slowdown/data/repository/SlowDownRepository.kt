package com.sharonZ.slowdown.data.repository

import com.sharonZ.slowdown.data.local.dao.AppStat
import com.sharonZ.slowdown.data.local.dao.DailyStat
import com.sharonZ.slowdown.data.local.dao.HourlyStat
import com.sharonZ.slowdown.data.local.dao.InterventionDao
import com.sharonZ.slowdown.data.local.dao.MonitoredAppDao
import com.sharonZ.slowdown.data.local.dao.SuccessRateStat
import com.sharonZ.slowdown.data.local.dao.UsageRecordDao
import com.sharonZ.slowdown.data.local.dao.MaintenanceDao
import com.sharonZ.slowdown.data.local.dao.ServiceGateDao
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import com.sharonZ.slowdown.util.AppLog
import com.sharonZ.slowdown.data.local.entity.InterventionRecord
import com.sharonZ.slowdown.data.local.entity.MonitoredApp
import com.sharonZ.slowdown.data.local.entity.UsageRecord
import com.sharonZ.slowdown.data.preferences.UserPreferences
import com.sharonZ.slowdown.service.ForegroundEvent
import com.sharonZ.slowdown.service.UsageStatsParser
import com.sharonZ.slowdown.util.DayStartTicker
import com.sharonZ.slowdown.util.UsageDateWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Calendar

class SlowDownRepository(
    private val interventionDao: InterventionDao,
    private val monitoredAppDao: MonitoredAppDao,
    private val usageRecordDao: UsageRecordDao,
    private val userPreferences: UserPreferences,
    private val context: Context,
    // 可注入的"今日"边界源（Bug #9：跨午夜后统计必须翻转到新一天）
    private val dayTicker: DayStartTicker = DayStartTicker(),
    private val maintenanceDao: MaintenanceDao? = null,
    private val serviceGateDao: ServiceGateDao? = null
) {
    companion object {
        private const val TAG = "SlowDownRepository"
    }
    // Preferences
    val serviceEnabled: Flow<Boolean> = userPreferences.serviceEnabled
    val defaultCountdown: Flow<Int> = userPreferences.defaultCountdown
    val cooldownMinutes: Flow<Int> = userPreferences.cooldownMinutes
    val miuiAutoStartConfirmed: Flow<Boolean> = userPreferences.miuiAutoStartConfirmed
    val miuiBackgroundPopupConfirmed: Flow<Boolean> = userPreferences.miuiBackgroundPopupConfirmed
    val miuiBatterySaverConfirmed: Flow<Boolean> = userPreferences.miuiBatterySaverConfirmed
    val miuiLockAppConfirmed: Flow<Boolean> = userPreferences.miuiLockAppConfirmed
    val appLanguage: Flow<String> = userPreferences.appLanguage
    val customReminderTexts: Flow<String> = userPreferences.customReminderTexts

    suspend fun setServiceEnabled(enabled: Boolean) = userPreferences.setServiceEnabled(enabled)
    suspend fun setDefaultCountdown(seconds: Int) = userPreferences.setDefaultCountdown(seconds)
    suspend fun setCooldownMinutes(minutes: Int) = userPreferences.setCooldownMinutes(minutes)
    suspend fun setMiuiAutoStartConfirmed(confirmed: Boolean) = userPreferences.setMiuiAutoStartConfirmed(confirmed)
    suspend fun setMiuiBackgroundPopupConfirmed(confirmed: Boolean) = userPreferences.setMiuiBackgroundPopupConfirmed(confirmed)
    suspend fun setMiuiBatterySaverConfirmed(confirmed: Boolean) = userPreferences.setMiuiBatterySaverConfirmed(confirmed)
    suspend fun setMiuiLockAppConfirmed(confirmed: Boolean) = userPreferences.setMiuiLockAppConfirmed(confirmed)
    suspend fun setAppLanguage(language: String) = userPreferences.setAppLanguage(language)
    suspend fun setCustomReminderTexts(texts: String) = userPreferences.setCustomReminderTexts(texts)

    suspend fun tryAcquireGate(key: String, cooldownMs: Long): Boolean =
        serviceGateDao?.tryAcquireCooldown(key, System.currentTimeMillis(), cooldownMs) ?: true

    suspend fun claimDailyGate(key: String, date: String): Boolean =
        serviceGateDao?.claimOncePerDate(key, date) ?: true

    suspend fun clearServiceGates() {
        serviceGateDao?.clearAll()
    }

    // 数据清理
    /**
     * 清理旧数据（默认保留90天）
     * @param daysToKeep 保留的天数，默认90天
     * @return 删除的记录数
     */
    suspend fun cleanOldData(daysToKeep: Int = 90): Pair<Int, Int> = withContext(Dispatchers.IO) {
        val cutoffTime = System.currentTimeMillis() - (daysToKeep * 24 * 60 * 60 * 1000L)
        val cutoffDate = LocalDate.now().minusDays(daysToKeep.toLong()).toString()

        val deleted = maintenanceDao?.deleteBefore(cutoffTime, cutoffDate)
        val deletedInterventions = deleted?.first ?: interventionDao.deleteRecordsBefore(cutoffTime)
        val deletedUsageRecords = deleted?.second ?: usageRecordDao.deleteRecordsBefore(cutoffDate)

        AppLog.d(TAG, "Cleaned old data: $deletedInterventions interventions, $deletedUsageRecords usage records")
        Pair(deletedInterventions, deletedUsageRecords)
    }

    // Monitored Apps
    val monitoredApps: Flow<List<MonitoredApp>> = monitoredAppDao.getAll()
    val enabledApps: Flow<List<MonitoredApp>> = monitoredAppDao.getEnabled()

    suspend fun isMonitored(packageName: String): Boolean = monitoredAppDao.isMonitored(packageName)
    suspend fun getMonitoredApp(packageName: String): MonitoredApp? = monitoredAppDao.getByPackage(packageName)
    suspend fun addMonitoredApp(app: MonitoredApp) = monitoredAppDao.insert(normalizeApp(app))
    suspend fun addSelectedApps(apps: List<MonitoredApp>) =
        monitoredAppDao.addMissing(apps.map(::normalizeApp))
    suspend fun updateMonitoredApp(app: MonitoredApp) = monitoredAppDao.update(normalizeApp(app))
    suspend fun removeMonitoredApp(packageName: String) {
        monitoredAppDao.deleteByPackage(packageName)
        serviceGateDao?.clearForPackage(packageName)
    }
    suspend fun updateAllCountdownSeconds(seconds: Int) =
        monitoredAppDao.updateAllCountdownSeconds(seconds.coerceIn(3, 30))

    // Interventions
    suspend fun recordIntervention(record: InterventionRecord) = interventionDao.insert(record)

    /**
     * 日期边界随午夜翻转（Bug #9）。
     * 旧实现把 getTodayStart() 在 Flow 构造时固化，ViewModel 跨午夜后
     * "今日数据"仍锚在昨天零点。dayTicker 每天零点重新发射，
     * flatMapLatest 用新边界重建底层 Room 查询。
     */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun <T> todayBound(query: (Long) -> Flow<T>): Flow<T> =
        dayTicker.dayStartFlow().distinctUntilChanged().flatMapLatest { start -> query(start) }

    fun getTodayCount(): Flow<Int> = todayBound { interventionDao.getCountSince(it) }
    fun getTodaySavedMinutes(): Flow<Int> = todayBound { interventionDao.getSavedMinutesSince(it) }
    fun getTodaySuccessRate(): Flow<SuccessRateStat> = todayBound { interventionDao.getSuccessRateSince(it) }
    // 周起点也会随跨天进入新一周，所以同样挂在 dayTicker 上、每天重算
    fun getWeeklyStats(): Flow<List<DailyStat>> = todayBound { interventionDao.getDailyStats(getWeekStart()) }
    fun getTopApps(): Flow<List<AppStat>> = todayBound { interventionDao.getTopApps(getWeekStart()) }
    fun getRecentInterventions(limit: Int = 20): Flow<List<InterventionRecord>> = interventionDao.getRecent(limit)
    fun getTodayInterventions(): Flow<List<InterventionRecord>> = todayBound { interventionDao.getTodayRecords(it) }

    // 平均决策时间（秒）
    fun getTodayAverageDecisionTime(): Flow<Float?> = todayBound { interventionDao.getAverageDecisionTime(it) }

    // 时段分布
    fun getTodayHourlyDistribution(): Flow<List<HourlyStat>> = todayBound { interventionDao.getHourlyDistribution(it) }

    // 新增：获取日期范围内的每日拦截统计
    suspend fun getDailyStatsBetween(startTime: Long, endTime: Long): List<DailyStat> =
        interventionDao.getDailyStatsBetween(startTime, endTime)

    // 新增：获取日期范围内的拦截次数
    suspend fun getCountBetween(startTime: Long, endTime: Long): Int =
        interventionDao.getCountBetween(startTime, endTime)

    // 新增：获取日期范围内的成功率
    suspend fun getSuccessRateBetween(startTime: Long, endTime: Long): SuccessRateStat =
        interventionDao.getSuccessRateBetween(startTime, endTime)

    private fun getWeekStart(): Long {
        return Calendar.getInstance().apply {
            set(Calendar.DAY_OF_WEEK, firstDayOfWeek)
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
    }

    // Usage Records
    fun todayUsageByPackage(): Flow<Map<String, Int>> = todayBound { day ->
        val date = UsageDateWindow.containing(day).date.toString()
        usageRecordDao.getTodayRecords(date).map { records ->
            records.associate { it.packageName to it.usageMinutes }
        }
    }

    /**
     * 获取指定应用在指定日期的使用记录
     */
    suspend fun getUsageRecord(packageName: String, date: String): UsageRecord? {
        return usageRecordDao.getRecord(packageName, date)
    }

    /**
     * 批量获取多个日期的使用记录（优化N+1查询）
     * @param dates 日期列表
     * @return Map<packageName_date, UsageRecord> 方便快速查找
     */
    suspend fun getUsageRecordsByDates(dates: List<String>): Map<String, UsageRecord> {
        val records = usageRecordDao.getRecordsByDates(dates)
        return records.associateBy { "${it.packageName}_${it.date}" }
    }

    /**
     * 更新指定应用的使用分钟数（今日）
     * 使用 UPSERT 操作确保数据一致性
     *
     * 注意：此方法接收的是绝对值（不是增量），会直接覆盖数据库中的记录。
     * 唯一写入者是 UsageStats 同步（syncUsageFor）——v2 重构后不再有
     * 第二条"实时累加"写入路径，数据库的值永远可由系统统计复现。
     */
    private suspend fun updateUsageMinutes(
        packageName: String,
        minutes: Int,
        date: LocalDate,
        snapshotTimestamp: Long
    ) {
        // 边界值验证：使用分钟数应该在合理范围内（0-1440分钟，即一天）
        val validatedMinutes = minutes.coerceIn(0, 1440)

        val record = UsageRecord(
            packageName = packageName,
            date = date.toString(),
            usageMinutes = validatedMinutes,
            lastUpdated = snapshotTimestamp
        )
        usageRecordDao.upsertIfNewer(record)
    }

    /**
     * 获取指定应用今日使用时间（Flow，跨午夜自动翻转到新一天）
     */
    fun getTodayUsage(packageName: String): Flow<Int> =
        todayUsageByPackage().map { it[packageName] ?: 0 }.distinctUntilChanged()

    fun getRecentUsage(packageName: String, days: Int): Flow<List<UsageRecord>> = todayBound { day ->
        val end = UsageDateWindow.containing(day).date
        val start = end.minusDays((days.coerceAtLeast(1) - 1).toLong())
        usageRecordDao.getRecentRecords(packageName, start.toString(), end.toString())
    }

    /**
     * 设置应用每日使用限额
     */
    suspend fun setDailyLimit(packageName: String, minutes: Int?, mode: String = "soft") {
        val app = monitoredAppDao.getByPackage(packageName) ?: return
        val updatedApp = app.copy(
            dailyLimitMinutes = minutes?.coerceIn(1, 1440),
            limitMode = if (mode == "strict") "strict" else "soft"
        )
        monitoredAppDao.update(updatedApp)
    }

    /**
     * 同步所有已监控应用的今日使用时长
     * @return 本次写入数据库的包名集合（用于同步完成回调）
     */
    suspend fun syncAllMonitoredAppsUsage(): Set<String> {
        val packages = monitoredApps.first()
            // isEnabled 只控制干预。仅统计模式仍然需要更新使用时间。
            .map { it.packageName }
            .toSet()
        if (packages.isEmpty()) {
            AppLog.d(TAG, "No monitored apps to sync")
            return emptySet()
        }
        return syncUsageFor(packages)
    }

    /**
     * 同步单个应用的今日使用时长
     */
    suspend fun syncAppUsage(packageName: String) {
        syncUsageFor(setOf(packageName))
    }

    /**
     * 唯一的 UsageStats → 数据库同步实现（Bug #2/#20：此前同样的解析逻辑有三份拷贝）。
     * 事件解析委托给纯函数 UsageStatsParser，本方法只负责取系统事件流和落库。
     */
    private suspend fun syncUsageFor(packages: Set<String>): Set<String> = withContext(Dispatchers.IO) {
        try {
            val usageStatsManager = context.getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager
            if (usageStatsManager == null) {
                AppLog.w(TAG, "UsageStatsManager not available")
                return@withContext emptySet()
            }

            val endTime = System.currentTimeMillis()
            // 日期与起点必须来自同一个快照时刻。分别调用 now() 会在午夜竞态时
            // 把昨天的 UsageEvents 结果落进今天的记录。
            val dateWindow = UsageDateWindow.containing(endTime)
            val startTime = dateWindow.startTimeMs

            val usageEvents = usageStatsManager.queryEvents(startTime, endTime)
            if (usageEvents == null) {
                AppLog.d(TAG, "No usage events available (permission might not be granted)")
                return@withContext emptySet()
            }

            val foregroundMs = UsageStatsParser.foregroundMsByPackage(
                events = drainEvents(usageEvents, packages),
                windowStartMs = startTime,
                windowEndMs = endTime,
                monitoredPackages = packages
            )

            val updated = mutableSetOf<String>()
            for ((pkg, ms) in foregroundMs) {
                // 限额按完整分钟计算。向上取整会让 1 分钟的严格限制在第 1 秒触发。
                val minutes = (ms / 60_000L).toInt()
                updateUsageMinutes(pkg, minutes, dateWindow.date, endTime)
                updated.add(pkg)
            }

            AppLog.d(TAG, "Synced usage for ${updated.size}/${packages.size} apps")
            updated
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            AppLog.e(TAG, "Failed to sync usage: ${e.message}", e)
            emptySet()
        }
    }

    /**
     * 把 Android 的 UsageEvents 流转换为可测试的中性事件列表
     */
    private fun drainEvents(usageEvents: UsageEvents, packages: Set<String>): List<ForegroundEvent> {
        val out = ArrayList<ForegroundEvent>()
        val event = UsageEvents.Event()
        while (usageEvents.hasNextEvent()) {
            usageEvents.getNextEvent(event)
            val pkg = event.packageName ?: continue
            if (pkg !in packages) continue

            val kind = when (event.eventType) {
                // MOVE_TO_FOREGROUND/BACKGROUND 在 API 29 后废弃，但为兼容仍需处理
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_FOREGROUND,
                UsageEvents.Event.ACTIVITY_RESUMED -> ForegroundEvent.Kind.TO_FOREGROUND
                @Suppress("DEPRECATION")
                UsageEvents.Event.MOVE_TO_BACKGROUND,
                UsageEvents.Event.ACTIVITY_PAUSED -> ForegroundEvent.Kind.TO_BACKGROUND
                else -> null
            } ?: continue

            out.add(ForegroundEvent(pkg, kind, event.timeStamp))
        }
        return out
    }

    private fun normalizeApp(app: MonitoredApp): MonitoredApp = app.copy(
        appName = app.appName.trim().take(200),
        interventionType = if (app.interventionType == "breathing") "breathing" else "countdown",
        countdownSeconds = app.countdownSeconds.coerceIn(3, 30),
        dailyLimitMinutes = app.dailyLimitMinutes?.coerceIn(1, 1440),
        limitMode = if (app.limitMode == "strict") "strict" else "soft",
        cooldownMinutes = app.cooldownMinutes?.coerceIn(1, 30)
    )
}
