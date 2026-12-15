package com.sharonZ.slowdown

import android.app.Application
import com.sharonZ.slowdown.util.AppLog
import com.sharonZ.slowdown.data.local.AppDatabase
import com.sharonZ.slowdown.data.preferences.UserPreferences
import com.sharonZ.slowdown.data.repository.SlowDownRepository
import com.sharonZ.slowdown.util.LocaleHelper
import com.sharonZ.slowdown.util.NotificationHelper
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class SlowDownApp : Application() {

    companion object {
        private const val TAG = "SlowDownApp"
    }

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    val userPreferences: UserPreferences by lazy { UserPreferences(this) }
    val repository: SlowDownRepository by lazy {
        SlowDownRepository(
            interventionDao = database.interventionDao(),
            monitoredAppDao = database.monitoredAppDao(),
            usageRecordDao = database.usageRecordDao(),
            userPreferences = userPreferences,
            context = this,
            maintenanceDao = database.maintenanceDao(),
            serviceGateDao = database.serviceGateDao()
        )
    }

    // 缓存语言设置，避免 Activity 启动时阻塞 I/O
    // 使用 @Volatile 确保多线程可见性
    @Volatile
    var cachedLanguage: String = "en"
        private set

    fun updateCachedLanguage(language: String) {
        cachedLanguage = if (language == "zh") "zh" else "en"
    }

    /**
     * 应用所选语言的 Context（用于 Activity 之外取字符串：通知、Service、
     * 持 applicationContext 的 ViewModel）。Application context 本身不参与
     * per-Activity 的 LocaleHelper 流程，直接 getString 会落到系统语言。
     */
    fun localizedAppContext(): android.content.Context =
        LocaleHelper.setLocale(this, cachedLanguage)

    // Application 级别的协程作用域。
    // 公开给"必须比 Activity/ViewModel 活得久"的写操作使用（如干预记录落库），
    // 避免 viewModelScope 随 finish() 取消导致写入丢失（Bug #3）。
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)

    override fun attachBaseContext(base: android.content.Context?) {
        super.attachBaseContext(base)
    }

    override fun onCreate() {
        super.onCreate()

        // Setup global exception handler for crash logging
        setupExceptionHandler()

        // 提前创建前台服务与提醒通知频道。
        NotificationHelper.createNotificationChannel(this)

        // 异步预加载语言设置，后续 Activity 可直接使用缓存
        applicationScope.launch {
            try {
                cachedLanguage = userPreferences.appLanguage.first()
                AppLog.d(TAG, "[Language Cache] Initial language loaded: $cachedLanguage")

                // 持续监听语言变化并更新缓存
                userPreferences.appLanguage.collect { newLanguage ->
                    cachedLanguage = newLanguage
                    AppLog.d(TAG, "[Language Cache] Language updated: $newLanguage")
                }
            } catch (e: Exception) {
                AppLog.e(TAG, "[Language Cache] Failed to load language, using default", e)
                cachedLanguage = "en"
            }
        }
    }

    /**
     * Setup global uncaught exception handler.
     * This logs crashes for debugging and allows graceful degradation.
     */
    private fun setupExceptionHandler() {
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()

        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            AppLog.e(TAG, "===== UNCAUGHT EXCEPTION =====")
            AppLog.e(TAG, "Thread: ${thread.name}")
            AppLog.e(TAG, "Exception: ${throwable.javaClass.simpleName}")
            AppLog.e(TAG, "Message: ${throwable.message}")
            AppLog.e(TAG, "Stack trace:", throwable)

            // Log cause chain
            var cause = throwable.cause
            var depth = 0
            while (cause != null && depth < 5) {
                AppLog.e(TAG, "Caused by: ${cause.javaClass.simpleName}: ${cause.message}")
                cause = cause.cause
                depth++
            }

            AppLog.e(TAG, "==============================")

            // Pass to default handler (which will crash the app, but we've logged it)
            defaultHandler?.uncaughtException(thread, throwable)
        }
    }
}
