package com.sharonZ.slowdown.ui.overlay

import android.content.Context
import android.content.Intent
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Bug #7 设备端验证：singleTop + REORDER_TO_FRONT 复用旧实例时，
 * onNewIntent 必须刷新弹窗内容，否则显示上一个应用的"继续使用"按钮。
 *
 * 通过真实系统路径触发：同任务内以 singleTop 再次 startActivity，
 * 系统会向现有实例投递 onNewIntent。
 *
 * 运行：./gradlew connectedDebugAndroidTest（需要连接设备/模拟器）
 */
@RunWith(AndroidJUnit4::class)
class OverlayActivityNewIntentTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun intentFor(pkg: String, appName: String): Intent {
        val context = ApplicationProvider.getApplicationContext<Context>()
        return Intent(context, OverlayActivity::class.java).apply {
            putExtra(OverlayActivity.EXTRA_PACKAGE_NAME, pkg)
            putExtra(OverlayActivity.EXTRA_APP_NAME, appName)
            putExtra(OverlayActivity.EXTRA_COUNTDOWN_SECONDS, 3)
        }
    }

    @Test
    fun reusedInstanceShowsNewAppName() {
        ActivityScenario.launch<OverlayActivity>(intentFor("app.first", "FirstApp")).use { scenario ->
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("FirstApp", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }

            // 同任务 singleTop 再次启动 → 系统向现有实例投递 onNewIntent
            scenario.onActivity { activity ->
                activity.startActivity(
                    intentFor("app.second", "SecondApp")
                        .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                )
            }

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("SecondApp", substring = true)
                    .fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("SecondApp", substring = true).assertExists()
        }
    }
}
