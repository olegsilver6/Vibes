package com.vibex.vibes

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.vibex.vibes.ui.navigation.VibesNavHost
import com.vibex.vibes.ui.theme.LocalShowRatings
import com.vibex.vibes.ui.theme.VibesTheme
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        hideSystemBars()

        val app = application as VibesApp

        setContent {
            val showRatings by remember(app) {
                app.settingsRepository.settings
                    .map { it.showRatings }
                    .distinctUntilChanged()
            }.collectAsState(initial = true)
            VibesTheme {
                CompositionLocalProvider(LocalShowRatings provides showRatings) {
                    VibesNavHost()
                }
            }
        }
        window.setBackgroundDrawable(null)
    }

    override fun onResume() {
        super.onResume()
        (application as VibesApp).appUpdateManager.onActivityResumed()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars()
    }

    private fun hideSystemBars() {
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
