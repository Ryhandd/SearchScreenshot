package com.ryhandd.searchscreenshot.ui

import android.content.Context
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.ryhandd.searchscreenshot.App

/** What every window of the app has in common: its language, its colours, and that it reaches to the edges of the screen. */
abstract class AppActivity : ComponentActivity() {

    /** Library texts, such as the calendar, follow the language of the app instead of the phone. */
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        applyOverrideConfiguration(Configuration().apply { setLocale(Indonesian) })
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
    }

    fun show(content: @Composable () -> Unit) {
        val looks = (application as App).looks
        setContent {
            val theme by looks.theme.collectAsStateWithLifecycle()
            val dark = theme.isDark()
            SideEffect { matchBars(dark) }
            AppTheme(dark, content)
        }
    }

    /** The clock and the buttons of Android lie on top of the app, so they have to stand out from it. */
    private fun matchBars(dark: Boolean) = WindowCompat.getInsetsController(window, window.decorView).run {
        isAppearanceLightStatusBars = !dark
        isAppearanceLightNavigationBars = !dark
    }
}
