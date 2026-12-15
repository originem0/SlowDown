package com.sharonZ.slowdown.ui.warning

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import com.sharonZ.slowdown.util.AppLog
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import com.sharonZ.slowdown.ui.components.BreathingOrb
import com.sharonZ.slowdown.ui.components.MindfulBreath
import com.sharonZ.slowdown.ui.components.MindfulAtmosphere
import com.sharonZ.slowdown.ui.components.rememberMindfulBreath
import androidx.compose.ui.unit.sp
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.SlowDownApp
import com.sharonZ.slowdown.service.UsageWarningType
import com.sharonZ.slowdown.ui.theme.*
import com.sharonZ.slowdown.data.local.entity.InterventionRecord
import com.sharonZ.slowdown.util.LocaleHelper
import com.sharonZ.slowdown.util.PackageUtils
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 使用时间警告 Activity
 * 当用户使用时间达到 80% 或 100% 限额时显示的全屏警告界面
 */
class UsageWarningActivity : ComponentActivity() {

    companion object {
        private const val TAG = "SlowDown"
        const val EXTRA_WARNING_TYPE = "warning_type"
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_APP_NAME = "app_name"
        const val EXTRA_USED_MINUTES = "used_minutes"
        const val EXTRA_LIMIT_MINUTES = "limit_minutes"
        const val EXTRA_REDIRECT_PACKAGE = "redirect_package"
    }

    /** 警告参数。singleTop 实例被复用时通过 onNewIntent 整体替换（Bug #7） */
    private data class WarningArgs(
        val warningType: UsageWarningType,
        val packageName: String,
        val appName: String,
        val usedMinutes: Int,
        val limitMinutes: Int,
        val redirectPackage: String?
    )

    private var warningArgs by mutableStateOf<WarningArgs?>(null)
    private var shownAtMs: Long = 0
    private val recordClaimed = AtomicBoolean(false)

    private fun parseArgs(intent: Intent): WarningArgs? {
        val warningTypeStr = intent.getStringExtra(EXTRA_WARNING_TYPE) ?: return null
        val warningType = try {
            UsageWarningType.valueOf(warningTypeStr)
        } catch (e: IllegalArgumentException) {
            AppLog.e(TAG, "[UsageWarning] Invalid warningType: $warningTypeStr")
            return null
        }
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return null
        return WarningArgs(
            warningType = warningType,
            packageName = packageName,
            appName = intent.getStringExtra(EXTRA_APP_NAME) ?: packageName,
            usedMinutes = intent.getIntExtra(EXTRA_USED_MINUTES, 0),
            limitMinutes = intent.getIntExtra(EXTRA_LIMIT_MINUTES, 0),
            redirectPackage = intent.getStringExtra(EXTRA_REDIRECT_PACKAGE)
        )
    }

    /**
     * 记录本次警告的用户选择（Bug #3：此前 strict 模式的干预完全没有进统计）。
     * 挂在 applicationScope 上：回调里紧接着 finish()，不能用会被销毁取消的作用域。
     */
    private fun recordIntervention(userChoice: String) {
        val app = application as? SlowDownApp ?: return
        val args = warningArgs ?: return
        if (!recordClaimed.compareAndSet(false, true)) return
        val waitSeconds = ((SystemClock.elapsedRealtime() - shownAtMs) / 1000).toInt().coerceIn(0, 300)
        app.applicationScope.launch {
            if (!app.repository.serviceEnabled.first()) return@launch
            app.repository.recordIntervention(
                InterventionRecord(
                    packageName = args.packageName,
                    appName = args.appName,
                    timestamp = System.currentTimeMillis(),
                    interventionType = "usage_warning",
                    userChoice = userChoice,
                    countdownDuration = 0,
                    actualWaitTime = waitSeconds
                )
            )
        }
    }

    override fun attachBaseContext(newBase: Context?) {
        if (newBase == null) {
            super.attachBaseContext(newBase)
            return
        }

        // Bug fix #8: 使用缓存的语言设置，避免 runBlocking 导致的 ANR 风险
        val app = newBase.applicationContext as? SlowDownApp
        val language = app?.cachedLanguage ?: "en"

        val localizedContext = LocaleHelper.setLocale(newBase, language)
        super.attachBaseContext(localizedContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLog.d(TAG, "[UsageWarning] onCreate called")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (warningArgs?.warningType == UsageWarningType.LIMIT_REACHED_STRICT) {
                    recordIntervention("cancelled")
                    PackageUtils.goHome(this@UsageWarningActivity)
                }
                finish()
            }
        })

        // 锁屏之上显示并点亮屏幕（FSI 回退场景）。
        // 不再使用 FLAG_DISMISS_KEYGUARD（Bug #5）：警告界面没有任何理由解除用户的锁屏
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val args = parseArgs(intent) ?: run {
            AppLog.e(TAG, "[UsageWarning] Missing/invalid extras, finishing")
            finish()
            return
        }
        warningArgs = args
        shownAtMs = SystemClock.elapsedRealtime()

        AppLog.d(TAG, "[UsageWarning] warningType=${args.warningType}, packageName=${args.packageName}, " +
                "appName=${args.appName}, used=${args.usedMinutes}, limit=${args.limitMinutes}")

        setContent {
            SlowDownTheme {
                warningArgs?.let { current ->
                    UsageWarningScreen(
                        warningType = current.warningType,
                        appName = current.appName,
                        usedMinutes = current.usedMinutes,
                        limitMinutes = current.limitMinutes,
                        redirectPackage = current.redirectPackage,
                        onContinue = {
                            AppLog.d(TAG, "[UsageWarning] User chose to continue using ${current.packageName}")
                            recordIntervention("continued")
                            // 启动目标应用，让用户继续使用
                            PackageUtils.launchApp(this, current.packageName)
                            finish()
                        },
                        onExit = {
                            AppLog.d(TAG, "[UsageWarning] User chose to exit ${current.packageName}")
                            recordIntervention("cancelled")
                            PackageUtils.goHome(this)
                            finish()
                        },
                        onRedirect = { redirectPkg ->
                            AppLog.d(TAG, "[UsageWarning] User chose to redirect to $redirectPkg")
                            recordIntervention("redirected")
                            PackageUtils.launchApp(this, redirectPkg)
                            finish()
                        },
                        onGoHome = {
                            AppLog.d(TAG, "[UsageWarning] User chose to go home")
                            recordIntervention("cancelled")
                            PackageUtils.goHome(this)
                            finish()
                        }
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        AppLog.d(TAG, "[UsageWarning] onNewIntent: refreshing args for reused instance")

        val args = parseArgs(intent) ?: return
        warningArgs = args
        shownAtMs = SystemClock.elapsedRealtime()
        recordClaimed.set(false)
    }

}

/**
 * 使用时间警告界面
 */
@Composable
private fun UsageWarningScreen(
    warningType: UsageWarningType,
    appName: String,
    usedMinutes: Int,
    limitMinutes: Int,
    redirectPackage: String?,
    onContinue: () -> Unit,
    onExit: () -> Unit,
    onRedirect: (String) -> Unit,
    onGoHome: () -> Unit
) {
    val breath = rememberMindfulBreath()
    val accent = when (warningType) {
        UsageWarningType.SOFT_REMINDER -> Mint
        UsageWarningType.LIMIT_REACHED_SOFT -> Sunlight
        UsageWarningType.LIMIT_REACHED_STRICT -> Mist
    }

    Box(Modifier.fillMaxSize()) {
        MindfulAtmosphere(breathScale = breath.scale, accent = accent)

        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            when (warningType) {
                UsageWarningType.SOFT_REMINDER -> UsageWarning80PercentContent(
                    appName = appName,
                    usedMinutes = usedMinutes,
                    limitMinutes = limitMinutes,
                    breath = breath,
                    onContinue = onContinue,
                    onExit = onExit
                )
                UsageWarningType.LIMIT_REACHED_SOFT -> LimitReachedSoftContent(
                    appName = appName,
                    usedMinutes = usedMinutes,
                    breath = breath,
                    redirectPackage = redirectPackage,
                    onRedirect = onRedirect,
                    onContinue = onContinue,
                    onExit = onExit
                )
                UsageWarningType.LIMIT_REACHED_STRICT -> LimitReachedStrictContent(
                    appName = appName,
                    usedMinutes = usedMinutes,
                    limitMinutes = limitMinutes,
                    breath = breath,
                    redirectPackage = redirectPackage,
                    onRedirect = onRedirect,
                    onGoHome = onGoHome
                )
            }
        }
    }
}

@Composable
private fun WarningBreathCue(breath: MindfulBreath, accent: Color) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        BreathingOrb(
            size = 300.dp,
            breathScale = breath.scale,
            accent = accent
        ) {
            Text(
                text = stringResource(
                    when (breath.inhaling) {
                        true -> R.string.mindful_breathe_in
                        false -> R.string.mindful_breathe_out
                        null -> R.string.overlay_deep_breath
                    }
                ),
                color = Mist,
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center
            )
        }
        Text(
            text = stringResource(R.string.warning_breath_cue),
            color = Mist.copy(alpha = 0.82f),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center
        )
    }
}

/**
 * 80% 使用时间提醒内容
 */
@Composable
private fun UsageWarning80PercentContent(
    appName: String,
    usedMinutes: Int,
    limitMinutes: Int,
    breath: MindfulBreath,
    onContinue: () -> Unit,
    onExit: () -> Unit
) {
    val remainingMinutes = limitMinutes - usedMinutes

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(max = SlowDownDesign.readingWidth)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // 顶部提示语
        Text(
            text = stringResource(R.string.warning_gentle_reminder),
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.titleMedium,
            letterSpacing = 4.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 主标题
        Text(
            text = stringResource(R.string.warning_remaining_minutes, appName, remainingMinutes),
            color = Color.White.copy(alpha = 0.9f),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 副文案
        Text(
            text = stringResource(R.string.warning_used_minutes, usedMinutes),
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(18.dp))
        WarningBreathCue(breath, Mint)
        Spacer(modifier = Modifier.height(20.dp))

        // 鼓励文案
        Text(
            text = stringResource(R.string.warning_good_time_pause),
            color = Mist,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(48.dp))

        // 退出按钮（推荐）
        Button(
            onClick = onExit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Sage500, contentColor = DeepPine)
        ) {
            Text(
                text = stringResource(R.string.warning_take_a_rest),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Medium
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 继续按钮
        TextButton(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = stringResource(R.string.warning_continue_aware),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * 100% 软提醒内容（允许继续使用）
 */
@Composable
private fun LimitReachedSoftContent(
    appName: String,
    usedMinutes: Int,
    breath: MindfulBreath,
    redirectPackage: String?,
    onRedirect: (String) -> Unit,
    onContinue: () -> Unit,
    onExit: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(max = SlowDownDesign.readingWidth)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // 顶部提示语
        Text(
            text = stringResource(R.string.warning_soft_reminder),
            color = Sunlight,
            style = MaterialTheme.typography.titleMedium,
            letterSpacing = 4.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 主标题
        Text(
            text = stringResource(R.string.warning_limit_reached, appName),
            color = Color.White.copy(alpha = 0.9f),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 使用时间
        Text(
            text = stringResource(R.string.warning_used_minutes, usedMinutes),
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(18.dp))
        WarningBreathCue(breath, Sunlight)
        Spacer(modifier = Modifier.height(20.dp))

        // 鼓励文案
        Text(
            text = stringResource(R.string.warning_do_something_else),
            color = Sunlight,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            lineHeight = 28.sp
        )

        Spacer(modifier = Modifier.height(48.dp))

        // 跳转替代应用按钮
        if (redirectPackage != null) {
            Button(
                onClick = { onRedirect(redirectPackage) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Sage500, contentColor = DeepPine)
            ) {
                Text(
                    text = stringResource(R.string.warning_go_do_other),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // 退出按钮
        OutlinedButton(
            onClick = onExit,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text(
                text = stringResource(R.string.warning_go_home),
                style = MaterialTheme.typography.titleMedium
            )
        }

        Spacer(modifier = Modifier.height(24.dp))

        // 继续使用按钮
        TextButton(
            onClick = onContinue,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
        ) {
            Text(
                text = stringResource(R.string.warning_use_more),
                color = Color.White.copy(alpha = 0.75f),
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
}

/**
 * 100% 强制关闭内容（不允许继续使用）
 * @param limitMinutes 限额分钟数，0 表示无限制模式（强制阻止）
 */
@Composable
private fun LimitReachedStrictContent(
    appName: String,
    usedMinutes: Int,
    limitMinutes: Int,
    breath: MindfulBreath,
    redirectPackage: String?,
    onRedirect: (String) -> Unit,
    onGoHome: () -> Unit
) {
    // 无限制模式：limitMinutes = 0
    val isNoLimitMode = limitMinutes == 0

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .widthIn(max = SlowDownDesign.readingWidth)
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 16.dp)
    ) {
        // 顶部提示语
        Text(
            text = stringResource(if (isNoLimitMode) R.string.warning_focus_guard else R.string.warning_today_stop),
            color = Mist,
            style = MaterialTheme.typography.titleMedium,
            letterSpacing = 4.sp
        )

        Spacer(modifier = Modifier.height(12.dp))

        // 主标题
        Text(
            text = stringResource(
                if (isNoLimitMode) R.string.warning_app_restricted else R.string.warning_quota_used_up,
                appName
            ),
            color = Color.White.copy(alpha = 0.9f),
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )

        Spacer(modifier = Modifier.height(8.dp))

        // 使用时间或限制说明
        Text(
            text = if (isNoLimitMode)
                stringResource(R.string.warning_app_not_available)
            else
                stringResource(R.string.warning_used_minutes, usedMinutes),
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.bodyMedium
        )

        Spacer(modifier = Modifier.height(18.dp))
        WarningBreathCue(breath, Mist)
        Spacer(modifier = Modifier.height(20.dp))

        // 鼓励文案
        Text(
            text = stringResource(if (isNoLimitMode) R.string.warning_give_space else R.string.warning_tomorrow_new_day),
            color = Mist,
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center,
            lineHeight = 28.sp
        )

        Spacer(modifier = Modifier.height(48.dp))

        // 跳转替代应用按钮
        if (redirectPackage != null) {
            Button(
                onClick = { onRedirect(redirectPackage) },
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 56.dp),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Sage500, contentColor = DeepPine)
            ) {
                Text(
                    text = stringResource(R.string.warning_go_do_other),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }

        // 返回桌面按钮
        OutlinedButton(
            onClick = onGoHome,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White)
        ) {
            Text(
                text = stringResource(R.string.warning_go_home),
                style = MaterialTheme.typography.titleMedium
            )
        }

        // 没有继续使用选项
    }
}
