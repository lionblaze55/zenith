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
import android.hardware.Sensor
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.report.BugReport
import io.github.lionblaze55.zenith.ui.Backdrop
import io.github.lionblaze55.zenith.ui.Page
import io.github.lionblaze55.zenith.ui.Panel
import io.github.lionblaze55.zenith.ui.ProblemScreen
import io.github.lionblaze55.zenith.ui.SkyScreen
import io.github.lionblaze55.zenith.ui.ZenithTheme
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowSensor

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class ScreenshotTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<ZenithApp>()

    private fun shoot(name: String, scene: String, page: Page = Page.NONE, panel: Panel = Panel.NONE, timeShiftMs: Long = 0,
                      pointing: Boolean = false, aligning: Boolean = false, click: String? = null, type: String? = null) {
        val json = JSONObject(javaClass.classLoader!!.getResource("scene-$scene.json")!!.readText())
        val image = BitmapFactory.decodeStream(javaClass.classLoader!!.getResourceAsStream("scene-$scene.png")).asImageBitmap()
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
        if (pointing) {
            // Give the pretend phone a rotation sensor, so pointing mode is available.
            val sm = app.getSystemService(android.hardware.SensorManager::class.java)
            shadowOf(sm).addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        }
        rule.setContent {
            ZenithTheme(night) {
                SkyScreen(app, catalog, Backdrop(image), page, panel) { sky ->
                    sky.clock.source = { epoch - timeShiftMs }
                    if (timeShiftMs != 0L) sky.clock.jumpTo(epoch)
                    sky.camera.lookAt(json.getDouble("az"), json.getDouble("alt"), json.getDouble("fov"))
                    if (pointing) sky.switchPointing(true)
                    if (aligning) sky.startAligning()
                    when {
                        sel.startsWith("con:") -> sky.select(SkyObject.ConstellationObj(sel.drop(4)))
                        sel.startsWith("planet:") -> sky.select(SkyObject.Planet(Body.valueOf(sel.drop(7))))
                        sel.startsWith("star:") -> sky.select(SkyObject.Star(catalog.starInfo.indexOfFirst { it.name == sel.drop(5) }))
                    }
                }
            }
        }
        // Let the frame loop run and the object card's facts (worked out off the main thread) arrive.
        repeat(40) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(50) }
        rule.mainClock.advanceTimeBy(1000)
        rule.waitForIdle()
        if (click != null) {
            rule.onNodeWithContentDescription(click).performClick()
            repeat(10) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle() }
        }
        if (type != null) {
            // The page opens ready to type in.
            rule.onNode(hasSetTextAction()).assertIsFocused().performTextInput(type)
            repeat(10) { rule.mainClock.advanceTimeBy(100); rule.waitForIdle(); Thread.sleep(50) }
        }
        // A dialog has a window of its own.
        val dialog = if (click != null) ShadowDialog.getLatestDialog()?.window else null
        val view = (dialog ?: rule.activity.window).decorView
        save(name, view)
    }

    private fun save(name: String, view: View) {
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
    @Test fun searchForVega() {
        shoot("search-vega", "home", page = Page.SEARCH, type = "vega")
        rule.onNodeWithText("Vega").assertExists()
        rule.onNodeWithText("Jupiter").assertDoesNotExist()
    }
    @Test fun tonight() = shoot("tonight", "home", page = Page.TONIGHT)
    @Test fun settings() = shoot("settings", "home", page = Page.SETTINGS)
    @Test fun star() = shoot("star", "star")
    @Test fun pointing() = shoot("pointing", "home", pointing = true)
    @Test fun pointingFind() = shoot("pointing-find", "orion", pointing = true)
    @Test fun lineUp() = shoot("line-up", "home", pointing = true, aligning = true)
    @Test fun pickDate() = shoot("pick-date", "home", panel = Panel.TIME, click = "Choose a date")
    @Test fun pickTime() = shoot("pick-time", "home", panel = Panel.TIME, click = "Choose a time")
    @Test fun help() = shoot("help", "home", page = Page.HELP)
    @Test fun report() = shoot("report", "home", page = Page.REPORT)
    @Test fun problem() {
        rule.setContent {
            ZenithTheme(night = false) {
                ProblemScreen("Zenith can't draw the sky on this phone",
                    "Try again. If it keeps happening, please report it so it can be fixed.",
                    BugReport.trace(IllegalStateException("shader didn't compile: (a made-up example)")), "Try again" to {})
            }
        }
        rule.waitForIdle()
        save("problem", rule.activity.window.decorView)
    }
    @Test fun location() = shoot("location", "home", page = Page.LOCATION)
    @Test fun jupiterLater() = shoot("card-later", "jupiter", timeShiftMs = 3 * 3_600_000L)
}
