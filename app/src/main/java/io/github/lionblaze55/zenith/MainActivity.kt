/*
 * The app's only activity. Everything on screen is Compose; this waits for the star catalog and
 * shows the sky (SkyScreen), or says what's wrong.
 */
package io.github.lionblaze55.zenith

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.report.BugReport
import io.github.lionblaze55.zenith.ui.ProblemScreen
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
                // Null while it's loading.
                val catalog by produceState<Result<SkyCatalog>?>(null) { value = runCatching { app.catalog.await() } }
                var crash by remember { mutableStateOf(BugReport.lastCrash()) }
                LaunchedEffect(settings.keepScreenOn) {
                    if (settings.keepScreenOn) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                }
                val loaded = catalog
                when {
                    // Before anything else, so it shows even if the sky is what keeps crashing.
                    crash != null -> ProblemScreen(
                        title = "Zenith stopped working last time",
                        message = "Sorry about that. These details say what went wrong.",
                        action = "Continue" to {
                            BugReport.forgetCrash()
                            crash = null
                        },
                    )
                    loaded == null -> SplashScreen()
                    else -> loaded.fold(
                        onSuccess = { SkyScreen(app, it) },
                        onFailure = {
                            ProblemScreen("Zenith can't read its star data", "Installing it again may help.", BugReport.trace(it))
                        },
                    )
                }
            }
        }
    }
}
