/*
 * Plays a lesson on the sky. :sky's LessonRun knows the steps and decides when each one is done; this
 * moves the sky to where a step starts, tells LessonRun what's going on, and puts everything back at
 * the end. ui/LessonCard.kt shows it.
 *
 * While a lesson runs, SkyController asks it what to draw and passes taps on to it.
 */
package io.github.lionblaze55.zenith.sky

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.learn.AppButton
import io.github.lionblaze55.zenith.learn.Goal
import io.github.lionblaze55.zenith.learn.LessonRun
import io.github.lionblaze55.zenith.learn.LessonState
import io.github.lionblaze55.zenith.learn.Scene
import io.github.lionblaze55.zenith.learn.Show
import io.github.lionblaze55.zenith.learn.Situation
import io.github.lionblaze55.zenith.learn.Step
import io.github.lionblaze55.zenith.learn.WrittenLesson
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Guide
import kotlin.math.abs
import kotlin.math.ln

/** [onFinished] gets the points scored (0 for lessons without). */
class LessonPlayer(val written: WrittenLesson, private val sky: SkyController, private val onFinished: (points: Int) -> Unit) {
    val lesson get() = written.lesson
    val run = LessonRun(written, sky.objects)
    /** How it's going, for the screen. */
    var state by mutableStateOf(run.state)
        private set
    val step: Step get() = written.steps[state.step]

    /** True if the time panel is open. Set by the screen. */
    var timeOpen = false
    private val pointedBefore = sky.pointing

    // ---- What the sky shows ----

    val show: Show get() = if (state.done) step.showAfter else step.show
    val guide: Guide get() = run.guide
    /** The app's button to make glow, if any. */
    val button: AppButton? get() = if (state.done) null else step.button

    // ---- Going from step to step ----

    /** The view the current step started from. */
    private var scene: Scene? = null
    /** The sky's time when the step started, for sliders. */
    private var startedAt = 0L
    /** True until the sky has got to where the step starts. */
    private var arriving = false

    /** Call once, when the lesson is on screen. */
    fun start() {
        sky.switchPointing(false)
        sky.select(null)
        run.onChange = ::changed
        begin()
    }

    private fun changed(new: LessonState) {
        val old = state
        state = new
        when {
            new.finished -> if (!old.finished) onFinished(new.points)
            new.step != old.step -> begin()
            new.done && !old.done && !lesson.aboutTheApp -> reveal()
        }
    }

    private fun begin() {
        if (!lesson.aboutTheApp) sky.select(null)
        step.scene?.let { go(it) }
        startedAt = sky.clock.now()
    }

    private fun go(to: Scene) {
        scene = to
        val time = to.epochMs
        if (time == null) sky.clock.goLive() else {
            // In lessons about the sky it stands still, so nothing sets while you're thinking.
            sky.clock.runAt(if (lesson.aboutTheApp) 1.0 else 0.0)
            sky.clock.jumpTo(time)
        }
        lookAtScene()
        arriving = true
    }

    /** Turns back to where the step started from. */
    fun lookAtScene() {
        val at = scene ?: return
        val fov = at.fovDeg ?: sky.camera.defaultFov
        val follow = at.follow
        val direction = at.lookAt
        when {
            follow != null -> sky.turnTo(follow, fov)
            direction != null -> sky.turnTo(direction, fov)
            else -> sky.camera.resetZoom()
        }
    }

    /** What you were looking for gets the ring and its name, if it hasn't already. */
    private fun reveal() {
        when (val goal = step.goal) {
            is Goal.FlyTo -> if (sky.selection != goal.target) sky.select(goal.target)
            is Goal.Choose -> step.guide.marks.singleOrNull()?.let { sky.select(it) }
            else -> {}
        }
    }

    // ---- What you do ----

    /** The sky was tapped. True if the lesson dealt with it; otherwise the app does what it always does. */
    fun tapped(hit: SkyObject?, x: Float, y: Float, density: Float, frame: FrameOutput): Boolean {
        val found = run.tapped(hit, x.toDouble(), y.toDouble(), density, frame)
        if (lesson.aboutTheApp) return false
        if (found != null && found != sky.selection) sky.select(found)
        return true
    }

    /** What a double tap meant, if it's something the step asks you to fly to. */
    fun aimedAt(hit: SkyObject?, x: Float, y: Float, density: Float, frame: FrameOutput): SkyObject? =
        if (step.goal is Goal.FlyTo) run.tapped(hit, x.toDouble(), y.toDouble(), density, frame) else null

    /** The slider on the card was moved to [position] (0..1). */
    fun slide(position: Double) {
        if (!state.done) sky.clock.jumpTo(startedAt + run.slide(position))
    }

    /** Points out what to do, and turns to it if it's out of view. */
    fun showMe() {
        run.showMe()
        val hint = step.hint
        val target: Vec3 = (hint.marks - state.found.toSet()).firstOrNull()?.let { sky.directionOf(it) }
            ?: hint.paths.firstOrNull()?.last() ?: return
        if (!sky.inClearView(target)) sky.turnTo(target, sky.camera.fov)
    }

    // ---- Every frame ----

    private var lastTime = 0L
    /** True when you've turned or zoomed well away from where the step started. */
    var strayed by mutableStateOf(false)
        private set

    /** Call once per frame, after the camera has moved. */
    fun watch(nanos: Long) {
        val seconds = if (lastTime == 0L) 0.0 else ((nanos - lastTime) / 1e9).coerceIn(0.0, 0.1)
        lastTime = nanos
        if (arriving) {
            if (sky.camera.flying) return
            arriving = false
        }
        val camera = sky.camera
        run.watch(
            Situation(
                camera.azimuth, camera.altitude, camera.fov, camera.defaultFov, cardOpen = sky.selection != null, pointing = sky.pointing,
                timeOpen = timeOpen, epochMs = sky.clock.now(), rate = sky.clock.rate, live = sky.clock.isLive, seconds = seconds,
            ),
            sky.lastFrame,
        )
        strayed = hasStrayed()
    }

    private fun hasStrayed(): Boolean {
        val from = scene?.takeIf { !lesson.aboutTheApp && step.goal !is Goal.FlyTo } ?: return false
        val direction = from.lookAt?.let { sky.horizonOf(it) } ?: return false
        val fov = from.fovDeg ?: sky.camera.defaultFov
        // (Following the Moon or Jupiter, it's never lost, only zoomed.)
        val away = if (from.follow != null) 0.0 else angleBetween(Camera.forward(sky.camera.view), direction) * RAD
        return away > fov * 0.6 || abs(ln(sky.camera.fov / fov)) > 0.5
    }

    // ---- The end ----

    /** True if what the lesson was about can be seen outside right now. */
    val canFindOutside: Boolean by lazy { written.outside?.let { sky.isUpNow(it) } == true }

    /** Puts the sky back as it was. */
    fun putBack() {
        sky.clock.goLive()
        sky.select(null)
        sky.camera.resetZoom()
        if (pointedBefore) sky.switchPointing(true)
    }
}
