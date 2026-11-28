package com.you.plot

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.you.plot.app.navigation.AppNavHost
import com.you.plot.core.designsystem.theme.AppTheme
import dagger.hilt.android.AndroidEntryPoint
import com.you.plot.core.data.repos.ThemeRepo
import androidx.hilt.navigation.compose.hiltViewModel
import com.you.plot.core.data.repos.PreferencesRepo
import com.you.plot.core.data.repos.ThemeMode
import com.you.plot.account.requestGoogleIdToken
import com.you.plot.core.domain.repos.AccountRepo
import androidx.lifecycle.lifecycleScope
import javax.inject.Inject
import kotlinx.coroutines.launch

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var accountRepo: AccountRepo

    @Inject
    lateinit var prefsRepo: PreferencesRepo

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        completeAuthIntent(intent)

        setContent {
            val themeRepo: ThemeRepo = hiltViewModel()

            val themeMode = themeRepo.selectedTheme
            val isDarkTheme = when (themeMode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            AppTheme(useDarkTheme = isDarkTheme) {
                AppNavHost(
                    themeRepo = themeRepo,
                    requestGoogleIdToken = { requestGoogleIdToken(this@MainActivity, BuildConfig.GoogleWebClientId) },
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        completeAuthIntent(intent)
    }

    private fun completeAuthIntent(intent: android.content.Intent?) {
        val callback = intent?.dataString ?: return
        lifecycleScope.launch { runCatching { accountRepo.completeAuthCallback(callback) } }
    }
}
