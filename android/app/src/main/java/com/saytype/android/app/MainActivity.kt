package com.saytype.android.app

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.View
import android.view.ViewTreeObserver
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.lifecycleScope
import com.saytype.android.app.system.AppLocale
import com.saytype.android.core
import com.saytype.android.core.settings.Settings
import com.saytype.android.design.OtTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private var contentReady = false
    private var link by mutableStateOf<DeepLink?>(null)

    override fun attachBaseContext(newBase: Context) = super.attachBaseContext(AppLocale.wrap(newBase))

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) follow(intent)
        lifecycleScope.launch { AppLocale.adoptSystemChoice(this@MainActivity) }
        holdSplash()
        val stored: Flow<Settings?> = core.settingsRepository.settings
        setContent {
            val settings = stored.collectAsState(null).value ?: return@setContent
            SideEffect { contentReady = true }
            OtTheme(settings.appearance) {
                val dark = OtTheme.colors.isDark
                LaunchedEffect(dark) {
                    val bars = if (dark) SystemBarStyle.dark(Color.TRANSPARENT) else SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    enableEdgeToEdge(bars, bars)
                }
                Box(Modifier.fillMaxSize().background(OtTheme.colors.bgPrimary)) {
                    AppRoot(settings, link, onLinkFollowed = { link = null })
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        follow(intent)
    }

    private fun holdSplash() {
        val content = findViewById<View>(android.R.id.content)
        content.viewTreeObserver.addOnPreDrawListener(
            object : ViewTreeObserver.OnPreDrawListener {
                override fun onPreDraw(): Boolean {
                    if (contentReady) content.viewTreeObserver.removeOnPreDrawListener(this)
                    return contentReady
                }
            },
        )
    }

    private fun follow(intent: Intent) {
        if (intent.flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0) return
        link = DeepLink.parse(intent.data?.scheme, intent.data?.host, intent.component?.className) ?: return
    }
}
