/*
 * Renders Zenith's screens with Robolectric and saves them as PNGs in app/build/screens/, for
 * the website and README. Run with:
 *
 *     ./gradlew testDebugUnitTest -Pscreens --tests '*ScreenshotTest*'
 *
 * Robolectric can't run OpenGL, so the sky behind the controls is a still from the real
 * renderer (src/screens/resources/scene-*.png, made by ./gradlew :sky:test -Psky), with the
 * view, time and place it was drawn for (scene-*.json). The screen is set to the same view,
 * so labels, cards and the sky line up.
 */
package io.github.lionblaze55.zenith

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.ui.Backdrop
import io.github.lionblaze55.zenith.ui.Page
import io.github.lionblaze55.zenith.ui.Panel
import io.github.lionblaze55.zenith.ui.SkyScreen
import io.github.lionblaze55.zenith.ui.ZenithTheme
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.RobolectricTestRunner
import java.io.File

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<ZenithApp>()

    private fun shoot(name: String, scene: String, page: Page = Page.NONE, panel: Panel = Panel.NONE, timeShiftMs: Long = 0,
                      closeUp: String? = null, star: String? = null) {
        val json = JSONObject(javaClass.classLoader!!.getResource("scene-$scene.json")!!.readText())
        val image = BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream("scene-$scene.png")).asImageBitmap()
        val closeUpImage = closeUp?.let { BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream("$it.png")).asImageBitmap() }
        val night = json.getBoolean("night")
        val newYork = json.getDouble("lat") > 39
        val placeName = if (newYork) "New York, NY" else "Flagstaff, AZ"
        java.util.TimeZone.setDefault(java.util.TimeZone.getTimeZone(if (newYork) "America/New_York" else "America/Phoenix"))
        app.settings.update {
            it.copy(seenWelcome = true, checkUpdates = false, autoLocation = false, startPointing = false,
                manualPlace = Place(json.getDouble("lat"), json.getDouble("lon"), placeName),
                look = it.look.copy(nightMode = night))
        }
        val catalog = runBlocking { app.catalog.await() }
        // The sky screen redraws on every frame, so it's never "idle": drive the clock by hand.
        rule.mainClock.autoAdvance = false
        val epoch = json.getLong("epochMs")
        val sel = json.getString("selection")
        rule.setContent {
            ZenithTheme(night) {
                SkyScreen(app, catalog, Backdrop(image, closeUp = closeUpImage), page, panel) { sky ->
                    sky.clock = { epoch - timeShiftMs }
                    if (timeShiftMs != 0L) sky.setSkyTime(epoch)
                    sky.lookAt(json.getDouble("az"), json.getDouble("alt"), json.getDouble("fov"))
                    when {
                        star != null -> sky.select(SkyObject.Star(catalog.starInfo.indexOfFirst { it.name == star }))
                        sel.startsWith("con:") -> sky.select(SkyObject.ConstellationObj(sel.drop(4)))
                        sel.startsWith("planet:") -> sky.select(SkyObject.Planet(Body.valueOf(sel.drop(7))))
                    }
                }
            }
        }
        // Let the frame loop run and the object card's facts (worked out off the main thread) arrive.
        repeat(40) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(50) }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        val view = rule.activity.window.decorView
        val bmp = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
        view.draw(android.graphics.Canvas(bmp))
        val dir = File("build/screens").apply { mkdirs() }
        File(dir, "$name.png").outputStream().use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun home() = shoot("home", "home")
    @Test fun constellation() = shoot("constellation", "orion")
    @Test fun jupiter() = shoot("jupiter", "jupiter")
    @Test fun moon() = shoot("moon", "moon")
    @Test fun milkyWay() = shoot("milkyway", "milkyway")
    @Test fun nightVision() = shoot("night-vision", "night")
    @Test fun time() = shoot("time", "home", panel = Panel.TIME, timeShiftMs = 3 * 3_600_000L)
    @Test fun layers() = shoot("layers", "home", panel = Panel.LAYERS)
    @Test fun search() = shoot("search", "home", page = Page.SEARCH)
    @Test fun tonight() = shoot("tonight", "home", page = Page.TONIGHT)
    @Test fun settings() = shoot("settings", "home", page = Page.SETTINGS)
    @Test fun closeUpStar() = shoot("closeup-star", "orion", page = Page.CLOSEUP, closeUp = "closeup-betelgeuse", star = "Betelgeuse")
    @Test fun closeUpPlanet() = shoot("closeup-planet", "jupiter", page = Page.CLOSEUP, closeUp = "closeup-jupiter")
}
