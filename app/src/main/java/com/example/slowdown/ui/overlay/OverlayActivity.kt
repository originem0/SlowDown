package com.sharonZ.slowdown.ui.overlay

import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.sharonZ.slowdown.util.AppLog
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.res.stringResource
import com.sharonZ.slowdown.ui.components.BreathingOrb
import com.sharonZ.slowdown.ui.components.MindfulAtmosphere
import com.sharonZ.slowdown.ui.components.rememberMindfulBreath
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.SlowDownApp
import com.sharonZ.slowdown.ui.theme.*
import com.sharonZ.slowdown.util.LocaleHelper
import com.sharonZ.slowdown.util.NotificationHelper
import com.sharonZ.slowdown.util.PackageUtils
import com.sharonZ.slowdown.viewmodel.OverlayViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

class OverlayActivity : ComponentActivity() {

    companion object {
        private const val TAG = "SlowDown"
        private const val REMINDER_LOAD_TIMEOUT_MS = 500L  // 自定义提醒语加载超时
        const val EXTRA_PACKAGE_NAME = "package_name"
        const val EXTRA_APP_NAME = "app_name"
        const val EXTRA_COUNTDOWN_SECONDS = "countdown_seconds"
        const val EXTRA_REDIRECT_PACKAGE = "redirect_package"
        const val EXTRA_REDIRECT_APP_NAME = "redirect_app_name"
        const val EXTRA_IS_LIMIT_REACHED = "is_limit_reached"  // 是否已达限额
        const val EXTRA_USED_MINUTES = "used_minutes"  // 已使用分钟数
        const val EXTRA_LIMIT_MINUTES = "limit_minutes"  // 限额分钟数
    }

    private val viewModel: OverlayViewModel by viewModels {
        val app = application as SlowDownApp
        OverlayViewModel.Factory(app.repository, app.applicationScope)
    }

    override fun attachBaseContext(newBase: Context?) {
        if (newBase == null) {
            super.attachBaseContext(newBase)
            return
        }

        // 使用缓存的语言设置，避免阻塞 I/O（从 1000ms 降至 <1ms）
        val app = newBase.applicationContext as? SlowDownApp
        val language = app?.cachedLanguage ?: "en"

        val localizedContext = LocaleHelper.setLocale(newBase, language)
        super.attachBaseContext(localizedContext)
    }

    /** 弹窗参数。单例 Activity 被 REORDER_TO_FRONT 复用时通过 onNewIntent 整体替换 */
    private data class OverlayArgs(
        val packageName: String,
        val appName: String,
        val countdownSeconds: Int,
        val redirectPackage: String?,
        val redirectAppName: String,
        val isLimitReached: Boolean,
        val usedMinutes: Int,
        val limitMinutes: Int
    )

    // Bug #7：singleTop + REORDER_TO_FRONT 下旧实例会被复用，extras 必须是可更新状态，
    // 否则后台残留的旧弹窗被带回前台时显示的是上一个应用的"继续使用"按钮
    private var overlayArgs by mutableStateOf<OverlayArgs?>(null)

    private fun parseArgs(intent: Intent): OverlayArgs? {
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME) ?: return null
        return OverlayArgs(
            packageName = packageName,
            appName = intent.getStringExtra(EXTRA_APP_NAME) ?: packageName,
            countdownSeconds = intent.getIntExtra(EXTRA_COUNTDOWN_SECONDS, 10),
            redirectPackage = intent.getStringExtra(EXTRA_REDIRECT_PACKAGE),
            redirectAppName = intent.getStringExtra(EXTRA_REDIRECT_APP_NAME)
                ?: getString(R.string.overlay_redirect_app_default),
            isLimitReached = intent.getBooleanExtra(EXTRA_IS_LIMIT_REACHED, false),
            usedMinutes = intent.getIntExtra(EXTRA_USED_MINUTES, 0),
            limitMinutes = intent.getIntExtra(EXTRA_LIMIT_MINUTES, 0)
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        AppLog.d(TAG, "[Overlay] onCreate called")

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                viewModel.recordAndFinish("cancelled")
                PackageUtils.goHome(this@OverlayActivity)
                finish()
            }
        })

        // 取消通知
        NotificationHelper.cancelNotification(this)

        // 锁屏之上显示并点亮屏幕（FSI 回退场景）。
        // 不再使用 FLAG_DISMISS_KEYGUARD（Bug #5）：健康提醒没有任何理由解除用户的锁屏
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setShowWhenLocked(true)
        setTurnScreenOn(true)

        val args = parseArgs(intent) ?: run {
            AppLog.e(TAG, "[Overlay] No packageName in intent, finishing")
            finish()
            return
        }
        overlayArgs = args

        AppLog.d(TAG, "[Overlay] packageName=${args.packageName}, appName=${args.appName}, countdown=${args.countdownSeconds}, isLimitReached=${args.isLimitReached}")

        viewModel.startCountdown(args.packageName, args.appName, args.countdownSeconds)

        setContent {
            // 异步加载自定义提醒语，避免阻塞 UI 渲染
            var customReminderText by remember { mutableStateOf<String?>(null) }

            LaunchedEffect(Unit) {
                customReminderText = withTimeoutOrNull(REMINDER_LOAD_TIMEOUT_MS) {
                    val texts = (application as SlowDownApp).userPreferences.customReminderTexts.first()
                    val lines = texts.split("\n").filter { it.isNotBlank() }.take(10)
                    lines.randomOrNull()
                }
            }

            SlowDownTheme {
                overlayArgs?.let { current ->
                    MindfulOverlayScreen(
                        viewModel = viewModel,
                        appName = current.appName,
                        redirectPackage = current.redirectPackage,
                        redirectAppName = current.redirectAppName,
                        isLimitReached = current.isLimitReached,
                        usedMinutes = current.usedMinutes,
                        customReminderText = customReminderText,
                        onContinue = {
                            viewModel.recordAndFinish("continued")
                            try {
                                PackageUtils.launchApp(this, current.packageName)
                            } catch (e: Exception) {
                                AppLog.e(TAG, "[Overlay] Failed to launch app ${current.packageName}: ${e.message}")
                            }
                            finish()
                        },
                        onRedirect = { redirectPkg ->
                            viewModel.recordAndFinish("redirected")
                            try {
                                PackageUtils.launchApp(this, redirectPkg)
                            } catch (e: Exception) {
                                AppLog.e(TAG, "[Overlay] Failed to launch redirect app $redirectPkg: ${e.message}")
                            }
                            finish()
                        },
                        onCancel = {
                            viewModel.recordAndFinish("cancelled")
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
        AppLog.d(TAG, "[Overlay] onNewIntent: refreshing args for reused instance")
        NotificationHelper.cancelNotification(this)

        val args = parseArgs(intent) ?: return
        overlayArgs = args
        // 新一轮干预：重启倒计时
        viewModel.startCountdown(args.packageName, args.appName, args.countdownSeconds)
    }

}

@Composable
private fun MindfulOverlayScreen(
    viewModel: OverlayViewModel,
    appName: String,
    redirectPackage: String?,
    redirectAppName: String,
    isLimitReached: Boolean,
    usedMinutes: Int,
    customReminderText: String?,
    onContinue: () -> Unit,
    onRedirect: (String) -> Unit,
    onCancel: () -> Unit
) {
    val countdown by viewModel.countdown.collectAsState()
    val canContinue by viewModel.canContinue.collectAsState()
    val breath = rememberMindfulBreath()
    val accent = if (isLimitReached) Sunlight else Mint

    Box(Modifier.fillMaxSize()) {
        MindfulAtmosphere(
            breathScale = breath.scale,
            accent = accent
        )

        Column(
            modifier = Modifier
                .widthIn(max = SlowDownDesign.readingWidth)
                .fillMaxWidth()
                .align(Alignment.Center)
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(if (isLimitReached) R.string.overlay_take_a_break else R.string.overlay_deep_breath),
                color = accent,
                style = MaterialTheme.typography.labelLarge,
                letterSpacing = 2.sp
            )

            Spacer(Modifier.height(14.dp))

            Text(
                text = if (isLimitReached) stringResource(R.string.overlay_limit_reached, appName)
                    else stringResource(R.string.overlay_about_to_open, appName),
                color = Mist,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center
            )

            if (isLimitReached) {
                Spacer(Modifier.height(8.dp))
                Text(
                    text = stringResource(R.string.overlay_used_today, usedMinutes),
                    color = Mist.copy(alpha = 0.76f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }

            Spacer(Modifier.height(16.dp))

            BreathingOrb(
                size = 336.dp,
                breathScale = breath.scale,
                accent = accent
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.semantics(mergeDescendants = true) {}
                ) {
                    if (canContinue) {
                        Icon(
                            imageVector = Icons.Rounded.Check,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(48.dp)
                        )
                    } else {
                        Text(
                            text = countdown.toString(),
                            color = Color.White,
                            style = MaterialTheme.typography.displayLarge.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Light
                        )
                        Text(
                            text = stringResource(R.string.overlay_seconds_suffix),
                            color = Mist.copy(alpha = 0.78f),
                            style = MaterialTheme.typography.labelMedium,
                            letterSpacing = 1.5.sp
                        )
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(if (canContinue) R.string.overlay_can_continue else R.string.overlay_follow_circle),
                color = if (canContinue) accent else Mist.copy(alpha = 0.84f),
                style = MaterialTheme.typography.bodyMedium,
                textAlign = TextAlign.Center
            )

            if (!customReminderText.isNullOrBlank()) {
                Spacer(Modifier.height(18.dp))
                Surface(
                    color = Mist.copy(alpha = 0.07f),
                    contentColor = Mist,
                    shape = RoundedCornerShape(18.dp)
                ) {
                    Text(
                        text = customReminderText,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            Button(
                onClick = onContinue,
                enabled = canContinue,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(18.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Mint,
                    contentColor = DeepPine,
                    disabledContainerColor = Mist.copy(alpha = 0.12f),
                    disabledContentColor = Mist.copy(alpha = 0.58f)
                )
            ) {
                Text(
                    text = if (canContinue) stringResource(R.string.overlay_continue_using, appName)
                        else stringResource(R.string.overlay_please_wait, countdown),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }

            if (redirectPackage != null) {
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { onRedirect(redirectPackage) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Mist),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Mist.copy(alpha = 0.34f))
                ) {
                    Text(stringResource(R.string.overlay_open_redirect, redirectAppName))
                }
            }

            Spacer(Modifier.height(6.dp))
            TextButton(onClick = onCancel, modifier = Modifier.heightIn(min = 48.dp)) {
                Text(
                    text = stringResource(R.string.overlay_give_up_go_home),
                    color = Mist.copy(alpha = 0.76f),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
