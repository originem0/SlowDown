package com.sharonZ.slowdown

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.rememberNavController
import com.sharonZ.slowdown.ui.navigation.SlowDownNavGraph
import com.sharonZ.slowdown.ui.onboarding.OnboardingScreen
import com.sharonZ.slowdown.ui.theme.SlowDownTheme
import com.sharonZ.slowdown.util.LocaleHelper
import com.sharonZ.slowdown.viewmodel.OnboardingViewModel
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {

    override fun attachBaseContext(newBase: Context?) {
        if (newBase == null) {
            super.attachBaseContext(newBase)
            return
        }

        // attachBaseContext 必须同步返回。DataStore 冷启动读取在 onCreate 中异步完成。
        val app = newBase.applicationContext as? SlowDownApp
        val language = app?.cachedLanguage ?: "en"

        val localizedContext = LocaleHelper.setLocale(newBase, language)
        super.attachBaseContext(localizedContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val app = application as SlowDownApp
        val repository = app.repository

        // 比较 Activity 实际语言，应用缓存可能已经先于这里更新。
        lifecycleScope.launch {
            app.userPreferences.appLanguage.collect { language ->
                if (LocaleHelper.getCurrentLanguage(this@MainActivity) != language && !isFinishing) {
                    app.updateCachedLanguage(language)
                    recreate()
                }
            }
        }

        setContent {
            SlowDownTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    val completed by app.userPreferences.onboardingCompleted.collectAsState(initial = null)
                    when (completed) {
                        null -> {
                            // Show loading indicator while checking preferences
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator()
                            }
                        }
                        false -> {
                            val onboardingViewModel: OnboardingViewModel = viewModel(
                                // ViewModel 比 Activity 活得久（语言切换会 recreate()），
                                // 必须持 applicationContext，否则每次重建泄漏一个 Activity（Bug #6）
                                factory = OnboardingViewModel.Factory(repository, app)
                            )
                            OnboardingScreen(
                                viewModel = onboardingViewModel,
                                onComplete = {}
                            )
                        }
                        else -> {
                            val navController = rememberNavController()
                            SlowDownNavGraph(
                                navController = navController,
                                repository = repository,
                                application = app
                            )
                        }
                    }
                }
            }
        }
    }
}
