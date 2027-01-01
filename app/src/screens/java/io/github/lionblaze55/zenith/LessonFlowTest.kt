/*
 * Goes through the lessons on the real screen: dragging, pinching, tapping stars and pressing the
 * buttons they ask for. If a button moves or changes its name, or a star ends up behind the card, this
 * notices that the lesson is stuck. (LessonsTest in :sky plays them from many more places, without a screen.)
 */
package io.github.lionblaze55.zenith

import android.hardware.Sensor
import androidx.activity.ComponentActivity
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.learn.Goal
import io.github.lionblaze55.zenith.learn.LESSONS
import io.github.lionblaze55.zenith.learn.Lesson
import io.github.lionblaze55.zenith.learn.writeFor
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.sky.SkyController
import io.github.lionblaze55.zenith.ui.Backdrop
import io.github.lionblaze55.zenith.ui.SkyScreen
import io.github.lionblaze55.zenith.ui.ZenithTheme
import java.time.Instant
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSensor

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w400dp-h860dp-xhdpi")
class LessonFlowTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<ZenithApp>()
    private lateinit var sky: SkyController
    private val player get() = sky.lesson!!

    /** Opens the app at noon, so a lesson has to find itself a night. */
    private fun open(place: Place = Place(40.71, -74.01, "New York, NY")) {
        app.settings.update {
            it.copy(
                seenWelcome = true, offeredLessons = false, checkUpdates = false, autoLocation = false, startPointing = false,
                manualPlace = place, lessons = emptyMap(),
            )
        }
        val catalog = runBlocking { app.catalog.await() }
        shadowOf(app.getSystemService(android.hardware.SensorManager::class.java))
            .addSensor(ShadowSensor.newInstance(Sensor.TYPE_ROTATION_VECTOR))
        rule.mainClock.autoAdvance = false
        val noon = Instant.parse("2026-06-10T17:00:00Z").toEpochMilli()
        rule.setContent {
            ZenithTheme(night = false) {
                SkyScreen(app, catalog, Backdrop(ImageBitmap(8, 8))) {
                    sky = it
                    it.clock.source = { noon }
                }
            }
        }
        wait(1.0)
    }

    private fun wait(seconds: Double) = repeat((seconds * 20).toInt()) {
        rule.mainClock.advanceTimeBy(50)
        rule.waitForIdle()
        Thread.sleep(4)   // for work in the background
    }

    private fun waitFor(what: String, seconds: Int = 12, condition: () -> Boolean) {
        repeat(seconds * 4) {
            if (condition()) return
            wait(0.25)
        }
        throw AssertionError("still waiting for: $what. ${sky.lesson?.let { "Step ${it.state.step + 1}, ${it.step.say} ${it.state}" }}")
    }

    /** Waits for step [number] (from 1), checks that it asks for this, does it, and goes on if there's something to read. */
    private fun <T : Goal> step(number: Int, goal: Class<T>, act: () -> Unit) {
        waitFor("step $number") { player.state.step == number - 1 && !player.state.done }
        assertTrue("step $number is about $goal: ${player.step.say}", goal.isInstance(player.step.goal))
        wait(2.5)   // the sky gets to where it starts
        assertTrue("step $number isn't done by itself", player.state.step == number - 1 && !player.state.done)
        act()
        waitFor("step $number to be done") { player.state.step != number - 1 || player.state.done }
        if (player.step.then != null && player.state.step == number - 1) {
            wait(0.6)
            rule.onAllNodesWithText("Next").onFirst().performClick()
        }
    }

    private fun drag(times: Int) = repeat(times) {
        rule.onRoot().performTouchInput {
            down(Offset(700f, 800f))
            repeat(10) { moveBy(Offset(-60f, 0f)) }
            up()
        }
        wait(0.1)
    }

    /** Two fingers, [from] and [to] pixels apart. */
    private fun pinch(from: Float, to: Float) {
        rule.onRoot().performTouchInput {
            down(0, Offset(400f - from / 2, 800f))
            down(1, Offset(400f + from / 2, 800f))
            for (i in 1..10) {
                val half = (from + (to - from) * i / 10) / 2
                updatePointerTo(0, Offset(400f - half, 800f))
                updatePointerTo(1, Offset(400f + half, 800f))
                move()
            }
            up(0)
            up(1)
        }
        wait(0.1)
    }

    private fun onScreen(direction: Vec3): Offset =
        sky.lastFrame!!.projector.screen(direction)!!.let { Offset(it.x.toFloat(), it.y.toFloat()) }

    private fun screenPlaceOf(obj: SkyObject): Offset {
        val direction = sky.directionOf(obj)!!
        assertTrue("${sky.objects.name(obj)} is where you can see it", sky.inClearView(direction))
        return onScreen(direction)
    }

    private fun tap(at: Offset) = rule.onRoot().performTouchInput { down(at); up() }

    /** Plays a lesson about the sky to the end, whatever its steps are. */
    private fun play(lesson: Lesson) {
        val written = lesson.writeFor(sky.classroom()) ?: return println("${lesson.title}: not from here")
        sky.startLesson(written) {}
        while (!player.state.finished) {
            val step = player.step
            val number = player.state.step
            try {
                wait(2.6)   // the sky gets to where it starts
                check(!player.state.done) { "done before it's started" }
                when (val goal = step.goal) {
                    is Goal.Tap -> for (target in if (goal.all) goal.targets else goal.targets.take(1)) {
                        tap(screenPlaceOf(target))
                        wait(0.5)
                    }
                    is Goal.TapPlace -> tap(onScreen(goal.direction))
                    is Goal.FlyTo -> screenPlaceOf(goal.target).let { at ->
                        tap(at)
                        wait(0.1)
                        tap(at)
                    }
                    is Goal.Choose -> rule.onNodeWithText(goal.options.first { it.right }.text).performClick()
                    is Goal.Slide -> for (i in 1..goal.steps) {
                        if (player.state.done) break
                        player.slide(i / goal.steps.toDouble())
                        wait(if (goal.steps > 50) 0.05 else 0.1)
                    }
                    else -> error("no idea how to do that")
                }
                waitFor("it to be done", seconds = 4) { player.state.step != number || player.state.done }
            } catch (e: Throwable) {
                throw AssertionError("${lesson.title}, step ${number + 1}, ${step.say} ${e.message}", e)
            }
            wait(0.5)
            if (step.then != null) rule.onNodeWithText("Next").performClick()
            waitFor("the next step") { player.state.step != number || player.state.finished }
        }
        println("${lesson.title}: done")
        wait(0.5)
        rule.onNodeWithText("Back to the sky").performClick()
        wait(0.6)
    }

    @Test fun lessonsAboutTheSkyFromNewYork() {
        open()
        LESSONS.filter { !it.aboutTheApp }.forEach(::play)
    }

    @Test fun lessonsAboutTheSkyFromSydney() {
        open(Place(-33.87, 151.21, "Sydney"))
        LESSONS.filter { !it.aboutTheApp }.forEach(::play)
    }

    /** The card is at its tallest here, and there's the least sky left to see. */
    @Config(qualifiers = "w320dp-h568dp-xhdpi")
    @Test fun lessonsAboutTheSkyOnASmallPhone() {
        open()
        LESSONS.filter { !it.aboutTheApp }.forEach(::play)
    }

    private fun press(description: String) = rule.onNodeWithContentDescription(description).performClick()

    @Test fun gettingAround() {
        open()
        rule.onNodeWithText("Start").performClick()
        waitFor("the lesson to start") { sky.lesson != null }
        assertTrue("it's moved to the evening", !sky.clock.isLive)
        step(1, Goal.LookAround::class.java) { drag(6) }
        step(2, Goal.ZoomIn::class.java) { repeat(3) { pinch(150f, 500f) } }
        step(3, Goal.ZoomOut::class.java) { repeat(6) { pinch(600f, 150f) } }
        step(4, Goal.NormalZoom::class.java) { press("Reset zoom") }
        step(5, Goal.Tap::class.java) {
            val star = (player.step.goal as Goal.Tap).targets.single()
            tap(onScreen(sky.directionOf(star)!!))
        }
        assertTrue("its card is open", sky.selection != null)
        step(6, Goal.FlyTo::class.java) { rule.onNodeWithText("Zoom").performClick() }
        step(7, Goal.CloseCard::class.java) { press("Close") }
        step(8, Goal.PointPhone::class.java) { press("Point at the sky") }
        waitFor("the end") { player.state.finished }
        assertEquals("remembered as done", setOf("around"), app.settings.value.lessons.keys)
        waitFor("the next lesson to be offered") { rule.onAllNodesWithText("Next: Moving through time").fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("Back to the sky").performClick()
        wait(1.0)
        assertNull(sky.lesson)
        assertTrue("back to now, still pointing", sky.clock.isLive && sky.pointing)
    }

    @Test fun movingThroughTime() {
        open()
        press("Learn")
        wait(1.0)
        rule.onNodeWithText("Moving through time").performClick()
        waitFor("the lesson to start") { sky.lesson != null }
        step(1, Goal.OpenTime::class.java) { press("Time") }
        step(2, Goal.MoveTime::class.java) {
            rule.onNodeWithText("drag to move through time", useUnmergedTree = true).performTouchInput {
                down(center)
                repeat(20) { moveBy(Offset(-14f, 0f)) }
                up()
            }
        }
        step(3, Goal.PlayTime::class.java) { press("Play forwards") }
        step(4, Goal.BackToNow::class.java) { rule.onAllNodesWithText("Now").onFirst().performClick() }
        waitFor("the end") { player.state.finished }
        assertTrue("time" in app.settings.value.lessons)
    }

    /** Leaving half way puts everything back, whatever the lesson had changed. */
    @Test fun leavingALesson() {
        open()
        press("Learn")
        wait(1.0)
        rule.onNodeWithText("Orion and his neighbours").performClick()
        waitFor("the lesson to start") { sky.lesson != null }
        wait(2.0)
        rule.onNodeWithText("Show me").performClick()
        wait(0.5)
        press("Leave the lesson")
        wait(1.5)
        assertNull(sky.lesson)
        assertTrue("back to now", sky.clock.isLive)
        assertEquals("the normal zoom", sky.camera.defaultFov, sky.camera.fov, 0.5)
        assertTrue("not counted as done", app.settings.value.lessons.isEmpty())
        rule.onNodeWithContentDescription("Search").assertExists()
    }
}
