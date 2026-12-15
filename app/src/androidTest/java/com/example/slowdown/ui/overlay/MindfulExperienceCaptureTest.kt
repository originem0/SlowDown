package com.sharonZ.slowdown.ui.overlay

import android.content.Context
import android.content.Intent
import android.os.Environment
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performClick
import com.sharonZ.slowdown.R
import com.sharonZ.slowdown.MainActivity
import com.sharonZ.slowdown.SlowDownApp
import com.sharonZ.slowdown.service.UsageWarningType
import com.sharonZ.slowdown.ui.warning.UsageWarningActivity
import org.junit.Assert.assertNotNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import androidx.compose.ui.unit.dp

@RunWith(AndroidJUnit4::class)
class MindfulExperienceCaptureTest {
    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val context: Context
        get() = ApplicationProvider.getApplicationContext()

    @Test
    fun overlayAndLimitWarningRenderBreathCueAndReachableActions() {
        val overlayIntent = Intent(context, OverlayActivity::class.java).apply {
            putExtra(OverlayActivity.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(OverlayActivity.EXTRA_APP_NAME, "Instagram")
            putExtra(OverlayActivity.EXTRA_COUNTDOWN_SECONDS, 3)
            putExtra(OverlayActivity.EXTRA_REDIRECT_PACKAGE, context.packageName)
            putExtra(OverlayActivity.EXTRA_REDIRECT_APP_NAME, "SlowDown")
        }

        val overlayScenario: ActivityScenario<OverlayActivity> = ActivityScenario.launch(overlayIntent)
        try {
            val appName = context.getString(R.string.overlay_about_to_open, "Instagram")
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(appName).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("breathing_orb").assertIsDisplayed().assertWidthIsAtLeast(280.dp)
            composeRule.onNodeWithText(context.getString(R.string.overlay_follow_circle)).assertExists()
            saveDeviceScreenshot("intervention-breathing-v1.3.0")

            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(
                    context.getString(R.string.overlay_continue_using, "Instagram")
                ).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText(
                context.getString(R.string.overlay_continue_using, "Instagram")
            ).assertExists().performScrollTo()
            saveDeviceScreenshot("intervention-breathing-v1.3.0-actions")
            composeRule.onNodeWithText(
                context.getString(R.string.overlay_continue_using, "Instagram")
            ).performClick()
        } finally {
            overlayScenario.close()
        }

        val warningIntent = Intent(context, UsageWarningActivity::class.java).apply {
            putExtra(UsageWarningActivity.EXTRA_WARNING_TYPE, UsageWarningType.LIMIT_REACHED_STRICT.name)
            putExtra(UsageWarningActivity.EXTRA_PACKAGE_NAME, context.packageName)
            putExtra(UsageWarningActivity.EXTRA_APP_NAME, "Instagram")
            putExtra(UsageWarningActivity.EXTRA_USED_MINUTES, 60)
            putExtra(UsageWarningActivity.EXTRA_LIMIT_MINUTES, 60)
            putExtra(UsageWarningActivity.EXTRA_REDIRECT_PACKAGE, context.packageName)
        }

        val warningScenario: ActivityScenario<UsageWarningActivity> = ActivityScenario.launch(warningIntent)
        try {
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText(
                    context.getString(R.string.warning_breath_cue)
                ).fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("breathing_orb").assertIsDisplayed().assertWidthIsAtLeast(280.dp)
            saveDeviceScreenshot("intervention-limit-v1.3.0")
            composeRule.onNodeWithText(context.getString(R.string.warning_go_home))
                .assertExists().performScrollTo()
            saveDeviceScreenshot("intervention-limit-v1.3.0-actions")
        } finally {
            warningScenario.close()
        }
    }

    @Test
    fun dashboardKeepsLargeBreathingOrbAsItsVisualCenter() {
        val app = context.applicationContext as SlowDownApp
        runBlocking {
            app.userPreferences.setOnboardingCompleted(true)
        }

        val scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            composeRule.waitUntil(10_000) {
                composeRule.onAllNodesWithTag("breathing_orb").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithTag("breathing_orb")
                .assertIsDisplayed()
                .assertWidthIsAtLeast(280.dp)
            saveDeviceScreenshot("dashboard-breathing-v1.3.0")
        } finally {
            scenario.close()
        }
    }

    private fun saveDeviceScreenshot(name: String) {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val image = instrumentation.uiAutomation.takeScreenshot()
        assertNotNull("Device screenshot was not available", image)
        instrumentation.uiAutomation.adoptShellPermissionIdentity()
        try {
            val directory = File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                "SlowDownReview"
            ).apply { mkdirs() }
            FileOutputStream(File(directory, "$name.png")).use {
                check(image!!.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            instrumentation.uiAutomation.dropShellPermissionIdentity()
        }
        image!!.recycle()
    }
}
