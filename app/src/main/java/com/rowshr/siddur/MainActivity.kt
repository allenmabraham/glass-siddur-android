package com.rowshr.siddur

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.rowshr.siddur.fold.LocalFoldInfo
import com.rowshr.siddur.fold.rememberFoldInfo
import com.rowshr.siddur.ui.DeepLink
import com.rowshr.siddur.ui.LocalAppContainer
import com.rowshr.siddur.ui.SiddurApp

class MainActivity : ComponentActivity() {
    private var deepLink by mutableStateOf<DeepLink?>(null)
    private var deepLinkCount = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // A recreated activity restores its back stack; replaying the launch route would push it a second time.
        if (savedInstanceState == null) handleRoute(intent)
        val container = (application as SiddurApplication).container
        setContent {
            val fold by rememberFoldInfo(this)
            CompositionLocalProvider(LocalAppContainer provides container, LocalFoldInfo provides fold) {
                SiddurApp(deepLink = deepLink)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRoute(intent)
    }

    /** `adb shell am start -n com.rowshr.siddur/.MainActivity --es route reader/ASHKENAZ/0.0.0` opens a screen directly (screenshots, tests), whether or not the app is already running. */
    private fun handleRoute(intent: Intent?) {
        val route = intent?.getStringExtra("route") ?: return
        deepLink = DeepLink(route, ++deepLinkCount)
    }
}
