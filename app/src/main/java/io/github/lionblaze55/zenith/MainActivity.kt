package io.github.lionblaze55.zenith

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.ui.SkyScreen
import io.github.lionblaze55.zenith.ui.SplashScreen
import io.github.lionblaze55.zenith.ui.ZenithTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Light-on-dark system bars over the sky, always.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        val app = application as ZenithApp
        setContent {
            val settings = app.settings.value
            ZenithTheme(night = settings.look.nightMode) {
                val catalog by produceState<SkyCatalog?>(null) { value = app.catalog.await() }
                LaunchedEffect(settings.keepScreenOn) {
                    if (settings.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val c = catalog
                if (c == null) SplashScreen() else SkyScreen(app, c)
            }
        }
    }
}
