/*
 * Starts loading the sky (catalog, star names) the moment the app process starts, so it's
 * usually ready before the first frame.
 */
package io.github.lionblaze55.zenith

import android.app.Application
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class ZenithApp : Application() {
    lateinit var settings: SettingsStore
        private set

    /** The star catalog, constellations and deep-sky objects, once loaded. */
    val catalog = CompletableDeferred<SkyCatalog>()

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onCreate() {
        super.onCreate()
        settings = SettingsStore(this)
        scope.launch {
            val c = SkyCatalog.load { assets.open(it) }
            c.starInfo.size   // read the names now, off the main thread
            c.namedStars.size
            catalog.complete(c)
        }
    }
}
