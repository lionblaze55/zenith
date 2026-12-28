/*
 * What lives as long as the app does: the settings and the star catalog. The catalog starts loading
 * the moment the app process starts, so it's usually ready before the first frame.
 */
package io.github.lionblaze55.zenith

import android.app.Application
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.report.BugReport
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.completeWith
import kotlinx.coroutines.launch

class ZenithApp : Application() {
    lateinit var settings: SettingsStore
        private set

    /** The star catalog, constellations and deep-sky objects, once loaded. Fails if they can't be read. */
    val catalog = CompletableDeferred<SkyCatalog>()

    /** For work in the background that should go on when a screen closes. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        BugReport.start(this)
        settings = SettingsStore(this)
        scope.launch {
            catalog.completeWith(runCatching {
                SkyCatalog.load { assets.open(it) }.also { it.readNames() }   // names now, off the main thread
            })
        }
    }
}
