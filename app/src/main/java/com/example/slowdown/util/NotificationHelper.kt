package com.sharonZ.slowdown.util

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import com.sharonZ.slowdown.MainActivity
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.SlowDownApp
import com.sharonZ.slowdown.service.UsageWarningType
import com.sharonZ.slowdown.ui.overlay.OverlayActivity

/**
 * 通知帮助类 - 使用 Full-Screen Intent 实现类似闹钟的全屏弹窗
 *
 * 注意：此方法主要作为备用方案使用。
 * 主要启动方式是直接启动 Activity（launchOverlayDirectly），
 * 只有在直接启动失败时才会回退到 Full-Screen Intent。
 *
 * 工作原理：
 * 1. 如果设备锁屏或屏幕关闭 -> 直接启动全屏 Activity
 * 2. 如果设备正在使用 -> 显示高优先级 heads-up 通知
 */
object NotificationHelper {

    private const val TAG = "SlowDown"
    private const val CHANNEL_ID = "slowdown_intervention"
    private const val NOTIFICATION_ID = NotificationIds.INTERVENTION

    // 前台服务通知 - 防止 MIUI 冻结 AccessibilityService
    private const val FOREGROUND_CHANNEL_ID = "slowdown_foreground"
    const val FOREGROUND_NOTIFICATION_ID = NotificationIds.FOREGROUND_SERVICE

    // 使用时间警告通知（ID 按包名动态分配，见 NotificationIds.usageWarning）
    private const val USAGE_WARNING_CHANNEL_ID = "slowdown_usage_warning"

    /**
     * 通知文案要跟随应用内选择的语言（Bug #13：此前全部硬编码中文）。
     * Service/Application context 不参与 per-Activity 的 LocaleHelper 流程，
     * 直接 getString 会落到系统语言，所以这里统一包一层。
     */
    private fun localized(context: Context): Context =
        (context.applicationContext as? SlowDownApp)?.localizedAppContext() ?: context

    fun createNotificationChannel(context: Context) {
        val ctx = localized(context)
        val channel = NotificationChannel(
            CHANNEL_ID,
            ctx.getString(R.string.notification_channel_intervention_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = ctx.getString(R.string.notification_channel_intervention_desc)
            setShowBadge(false)
            enableVibration(true)
            // 锁屏隐藏内容：通知正文包含用户正在打开的应用名，属于行为隐私
            lockscreenVisibility = NotificationCompat.VISIBILITY_PRIVATE
        }

        // 前台服务通知渠道 - 低优先级，静音
        val foregroundChannel = NotificationChannel(
            FOREGROUND_CHANNEL_ID,
            ctx.getString(R.string.notification_channel_foreground_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = ctx.getString(R.string.notification_channel_foreground_desc)
            setShowBadge(false)
            enableVibration(false)
            setSound(null, null)
        }

        // 使用时间警告通知渠道
        val usageWarningChannel = NotificationChannel(
            USAGE_WARNING_CHANNEL_ID,
            ctx.getString(R.string.notification_channel_usage_warning_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = ctx.getString(R.string.notification_channel_usage_warning_desc)
            setShowBadge(true)
            enableVibration(true)
        }

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.createNotificationChannel(channel)
        notificationManager.createNotificationChannel(foregroundChannel)
        notificationManager.createNotificationChannel(usageWarningChannel)
        AppLog.d(TAG, "[NotificationHelper] Notification channels created")
    }

    /**
     * 发送带有 Full-Screen Intent 的通知（备用方案）
     *
     * 此方法主要在直接启动 Activity 失败时使用。
     *
     * 行为：
     * - 锁屏时：直接弹出全屏界面
     * - 亮屏时：显示 heads-up 通知，点击后打开界面
     */
    fun showInterventionNotification(
        context: Context,
        packageName: String,
        appName: String,
        countdownSeconds: Int,
        redirectPackage: String?,
        isLimitReached: Boolean = false,
        usedMinutes: Int = 0,
        limitMinutes: Int = 0
    ) {
        AppLog.d(TAG, "[NotificationHelper] showInterventionNotification for $appName, isLimitReached=$isLimitReached")

        // 创建打开 OverlayActivity 的 Intent
        val fullScreenIntent = Intent(context, OverlayActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_NO_USER_ACTION or
                    Intent.FLAG_ACTIVITY_EXCLUDE_FROM_RECENTS
            putExtra(OverlayActivity.EXTRA_PACKAGE_NAME, packageName)
            putExtra(OverlayActivity.EXTRA_APP_NAME, appName)
            putExtra(OverlayActivity.EXTRA_COUNTDOWN_SECONDS, countdownSeconds)
            putExtra(OverlayActivity.EXTRA_REDIRECT_PACKAGE, redirectPackage)
            putExtra(OverlayActivity.EXTRA_IS_LIMIT_REACHED, isLimitReached)
            putExtra(OverlayActivity.EXTRA_USED_MINUTES, usedMinutes)
            putExtra(OverlayActivity.EXTRA_LIMIT_MINUTES, limitMinutes)
        }

        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            System.currentTimeMillis().toInt(), // 唯一的 requestCode
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // 构建通知 - 根据是否达到限额显示不同文案（跟随应用内语言）
        val ctx = localized(context)
        val contentText = if (isLimitReached) {
            ctx.getString(R.string.notification_intervention_text_limit, appName)
        } else {
            ctx.getString(R.string.notification_intervention_text_opening, appName)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(ctx.getString(R.string.notification_intervention_title))
            .setContentText(contentText)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM) // 关键：使用闹钟类别
            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
            .setAutoCancel(true)
            .setOngoing(true) // 持续通知，防止被滑掉
            // 关键：设置 Full-Screen Intent
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setContentIntent(fullScreenPendingIntent)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.notify(NOTIFICATION_ID, notification)
        AppLog.d(TAG, "[NotificationHelper] Notification with full-screen intent sent")
    }

    /**
     * 创建前台服务通知 - 用于保持 AccessibilityService 活跃
     * 这是防止 MIUI 冻结服务的关键
     */
    fun buildForegroundNotification(context: Context): Notification {
        // 确保通知渠道已创建
        createNotificationChannel(context)

        // 点击通知打开主界面
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, FOREGROUND_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(localized(context).getString(R.string.notification_foreground_title))
            .setContentText(localized(context).getString(R.string.notification_foreground_text))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .setContentIntent(pendingIntent)
            .build()
    }

    fun cancelNotification(context: Context) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        notificationManager.cancel(NOTIFICATION_ID)
    }

    /**
     * 检查是否有全屏通知权限（Android 11+）
     */
    fun canUseFullScreenIntent(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // Android 14+ 需要检查权限
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            notificationManager.canUseFullScreenIntent()
        } else {
            // Android 11-13 默认允许
            true
        }
    }

    /**
     * 打开全屏通知权限设置（Android 14+）
     */
    fun openFullScreenIntentSettings(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            try {
                val intent = Intent(android.provider.Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT).apply {
                    data = android.net.Uri.parse("package:${context.packageName}")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK
                }
                context.startActivity(intent)
            } catch (e: Exception) {
                AppLog.e(TAG, "[NotificationHelper] Failed to open full-screen intent settings: ${e.message}")
            }
        }
    }

    /**
     * 显示使用时间警告通知
     */
    fun showUsageWarningNotification(
        context: Context,
        packageName: String,
        appName: String,
        warningType: UsageWarningType
    ) {
        AppLog.d(TAG, "[NotificationHelper] showUsageWarningNotification for $appName, type: $warningType")

        val ctx = localized(context)
        val (title, content) = when (warningType) {
            UsageWarningType.SOFT_REMINDER -> {
                ctx.getString(R.string.usage_warning_title_soft) to
                        ctx.getString(R.string.usage_warning_content_soft, appName)
            }
            UsageWarningType.LIMIT_REACHED_SOFT -> {
                ctx.getString(R.string.usage_warning_title_limit_soft) to
                        ctx.getString(R.string.usage_warning_content_limit_soft, appName)
            }
            UsageWarningType.LIMIT_REACHED_STRICT -> {
                // 注意措辞必须诚实：strict 模式是反复弹窗拦截，并没有真正"关闭"应用
                ctx.getString(R.string.usage_warning_title_limit_strict) to
                        ctx.getString(R.string.usage_warning_content_limit_strict, appName)
            }
        }

        // 点击通知打开主界面
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            System.currentTimeMillis().toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, USAGE_WARNING_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(content)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        // 每个应用稳定 ID（同应用更新而非堆叠），与固定 ID 区隔离，详见 NotificationIds
        val notificationId = NotificationIds.usageWarning(packageName)
        notificationManager.notify(notificationId, notification)
        AppLog.d(TAG, "[NotificationHelper] Usage warning notification sent with id: $notificationId")
    }
}
