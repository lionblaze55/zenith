/*
 * A lesson under way: which step it's on, whether you've done it, and what to say about it.
 *
 * It's told what happens ([LessonRun.tapped], [LessonRun.choose], and [LessonRun.watch] once per
 * frame) and keeps the outcome in [LessonRun.state], which the app shows. It never moves the sky
 * itself; app/.../sky/LessonPlayer.kt does that when the step changes.
 */
package io.github.lionblaze55.zenith.learn

import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.astro.norm180
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Guide
import io.github.lionblaze55.zenith.render.Pt
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.ln

/** What the app is doing right now, for [LessonRun.watch]. */
class Situation(
    /** Where you're looking and how far in, degrees. */
    val azimuth: Double, val altitude: Double, val fovDeg: Double, val normalFov: Double,
    val cardOpen: Boolean,
    val pointing: Boolean,
    val timeOpen: Boolean,
    /** The sky's time, how fast it runs, and whether that's the present. */
    val epochMs: Long, val rate: Double, val live: Boolean,
    /** Seconds since the last time. */
    val seconds: Double,
)

/** How a lesson is going. A new one is made for every change. */
data class LessonState(
    val step: Int = 0,
    /** The step has been done; its closing words show until you go on. */
    val done: Boolean = false,
    /** How much of the step is done, 0..1. */
    val progress: Double = 0.0,
    /** About the last thing you tried, like "That's Capella." */
    val feedback: String? = null,
    /** Show me was pressed. */
    val helped: Boolean = false,
    /** Of a [Goal.Tap] with several: the ones found so far. */
    val found: List<SkyObject> = emptyList(),
    /** Of a [Goal.Choose]: the wrong answers tried. */
    val wrong: Set<Int> = emptySet(),
    /** Of a [Goal.Slide]: where the slider is, 0..1. */
    val slider: Double = 0.0,
    /** Wrong tries in this step. */
    val misses: Int = 0,
    val points: Int = 0,
    /** The whole lesson is done. */
    val finished: Boolean = false,
)

class LessonRun(val written: WrittenLesson, private val objects: SkyObjects) {
    val lesson = written.lesson
    val steps = written.steps

    /** Called with every new [state]. */
    var onChange: (LessonState) -> Unit = {}
    var state = LessonState()
        private set(value) {
            if (field == value) return
            field = value
            onChange(value)
        }

    val step: Step get() = steps[state.step]
    /** The most points there are to get. */
    val mostPoints get() = steps.count { it.goal !is Goal.Read } * POINTS_FIRST_TRY

    /** What to point out on the sky now. */
    val guide: Guide
        get() = when {
            state.done -> step.guideAfter
            state.helped -> Guide((step.guide.marks + step.hint.marks - state.found.toSet()).distinct(), step.hint.paths)
            else -> step.guide
        }

    /** True if the Show me button has something to add to what's pointed out already. */
    val canHelp: Boolean
        get() = !state.done && !state.helped && step.button == null && step.hint != step.guide &&
            (step.hint.marks.isNotEmpty() || step.hint.paths.isNotEmpty())

    // ---- Going on ----

    /** Goes on to the next step, or finishes. Before the step is done, that skips it. */
    fun next() {
        start = null
        state =
            if (state.step == steps.lastIndex) state.copy(finished = true, done = true)
            else LessonState(step = state.step + 1, points = state.points)
    }

    /** The Show me button. */
    fun showMe() {
        if (!state.done) state = state.copy(helped = true, feedback = null)
    }

    private fun succeed(found: List<SkyObject> = state.found) {
        val worth = when {
            !lesson.scored || state.helped -> 0
            state.misses == 0 -> POINTS_FIRST_TRY
            state.misses == 1 -> POINTS_SECOND_TRY
            else -> 0
        }
        state = state.copy(done = true, progress = 1.0, feedback = null, found = found, points = state.points + worth)
    }

    private fun miss(feedback: String) {
        state = state.copy(feedback = feedback, misses = state.misses + 1)
    }

    // ---- Tapping the sky ----

    /**
     * The sky was tapped at ([x], [y]) pixels, where the app would normally select [hit]. Returns what
     * should be selected: what you were asked for, if that's what it was.
     */
    fun tapped(hit: SkyObject?, x: Double, y: Double, density: Float, frame: FrameOutput): SkyObject? {
        if (state.done) return null
        when (val goal = step.goal) {
            is Goal.Tap -> {
                val target = targetAt(goal.targets, hit, x, y, density, frame)
                when {
                    target == null -> miss(notThat(hit, goal.targets - state.found.toSet(), x, y, frame))
                    target in state.found -> return target
                    else -> {
                        val found = state.found + target
                        if (!goal.all || found.size == goal.targets.size) succeed(found)
                        else state = state.copy(found = found, progress = found.size / goal.targets.size.toDouble(), feedback = null)
                    }
                }
                return target
            }
            is Goal.TapPlace -> {
                val away = angleBetween(frame.projector.j2000At(x, y), goal.direction) * RAD
                if (away <= goal.withinDeg) succeed()
                else miss("Not quite. " + sentence(goal.name, frame.projector.screen(goal.direction), x, y, frame))
            }
            // The first of two taps: it gets its ring, so you know you hit it.
            is Goal.FlyTo -> return targetAt(listOf(goal.target), hit, x, y, density, frame)
            else -> {}
        }
        return null
    }

    /** Which of the [targets] a tap meant, if any. */
    private fun targetAt(
        targets: List<SkyObject>, hit: SkyObject?, x: Double, y: Double, density: Float, frame: FrameOutput,
    ): SkyObject? {
        val constellation = targets.filterIsInstance<SkyObject.ConstellationObj>()
        if (constellation.isNotEmpty()) {
            val tapped = frame.projector.j2000At(x, y)
            return constellation.firstOrNull { isIn(it.abbr, tapped) }
        }
        if (hit in targets) return hit
        // Near enough counts, unless it's clearly something else that was meant.
        val nearest = targets.minByOrNull { distance(it, x, y, frame) } ?: return null
        val away = distance(nearest, x, y, frame)
        val rival = if (hit != null && stands(hit)) distance(hit, x, y, frame) else Double.MAX_VALUE
        return nearest.takeIf { away < NEAR_ENOUGH * density && away <= rival }
    }

    /** On one of a constellation's stars, near its lines or about where its name goes: any of them will do. */
    private fun isIn(abbr: String, direction: Vec3): Boolean {
        if (objects.constellationAt(direction) == abbr) return true
        val c = objects.catalog.constellation(abbr) ?: return false
        if (angleBetween(c.label, direction) * RAD < c.reach * 0.35) return true
        // (Some share a star, so a tie counts for both.)
        val nearest = objects.catalog.constellations.minOf { it.distanceTo(direction) }
        return c.distanceTo(direction) < nearest + 0.5 * DEG
    }

    /** True for things bright enough to have been tapped on purpose. */
    private fun stands(obj: SkyObject) = when (obj) {
        is SkyObject.Star -> objects.catalog.stars.mag[obj.index] < 3.5
        is SkyObject.Planet -> true
        else -> false
    }

    /** Pixels between a tap and something; endless if that's behind you. */
    private fun distance(obj: SkyObject, x: Double, y: Double, frame: FrameOutput): Double =
        screen(obj, frame)?.let { hypot(it.x - x, it.y - y) } ?: Double.MAX_VALUE

    private fun screen(obj: SkyObject, frame: FrameOutput): Pt? =
        objects.directionOf(obj, frame.bodies)?.let { frame.projector.screen(it) }

    /** "That's Capella. Vega is down and to the left." */
    private fun notThat(hit: SkyObject?, targets: List<SkyObject>, x: Double, y: Double, frame: FrameOutput): String {
        val wanted = targets.minBy { distance(it, x, y, frame) }
        // For a constellation, say which one it was; otherwise only what has a name people know.
        val constellation =
            if (wanted is SkyObject.ConstellationObj) objects.nearestFigure(frame.projector.j2000At(x, y)) else null
        val tapped = when {
            constellation != null -> objects.name(SkyObject.ConstellationObj(constellation))
            hit is SkyObject.Star -> objects.catalog.starInfo[hit.index].name.takeIf { stands(hit) && it.isNotEmpty() }
            hit is SkyObject.Planet -> if (hit.body.isPlanet) objects.name(hit) else "the ${objects.name(hit)}"
            else -> null
        }
        val first = if (tapped != null) "That's $tapped." else "Not that one."
        // When any of several will do, or their names would give it away, only the way there.
        val about = if (lesson.scored) objects.name(wanted) else "Look"
        return "$first " + sentence(about, screen(wanted, frame), x, y, frame)
    }

    /** "Vega is up and to the left.", or for "Look": "Look up and to the left." */
    private fun sentence(what: String, at: Pt?, x: Double, y: Double, frame: FrameOutput): String {
        val way = if (at == null) "behind you" else wayTo(at.x - x, at.y - y)
        val far = if (at != null && !frame.projector.onScreen(at)) ", off the screen" else ""
        return if (what == "Look") "Look $way$far." else "${what.replaceFirstChar { it.uppercase() }} is $way$far."
    }

    /** The direction of ([dx], [dy]) pixels, y down, in words. */
    private fun wayTo(dx: Double, dy: Double): String {
        val sideways = if (dx < 0) "to the left" else "to the right"
        val upwards = if (dy < 0) "up" else "down"
        return when {
            abs(dx) > 2.4 * abs(dy) -> sideways
            abs(dy) > 2.4 * abs(dx) -> if (dy < 0) "higher up" else "lower down"
            else -> "$upwards and $sideways"
        }
    }

    // ---- The lesson's card ----

    /** Answer number [option] was picked. */
    fun choose(option: Int) {
        val goal = step.goal as? Goal.Choose ?: return
        if (state.done) return
        if (goal.options[option].right) succeed()
        else if (option !in state.wrong) {
            state = state.copy(wrong = state.wrong + option)
            miss("Not that one. Have another go.")
        }
    }

    /** The slider was dragged to [position] (0..1). Returns how far that moves time from where the step began, in milliseconds. */
    fun slide(position: Double): Long {
        val goal = step.goal as? Goal.Slide ?: return 0
        val steps = position.coerceIn(0.0, 1.0) * goal.steps
        val at = if (goal.smooth) steps else Math.round(steps).toDouble()
        state = state.copy(slider = at / goal.steps)
        return (at * goal.stepMs).toLong()
    }

    // ---- Once per frame ----

    /** How things were when the step began, or when its view had settled. */
    private var start: Situation? = null
    private var last: Situation? = null
    private var turned = 0.0
    private var playedFor = 0.0

    /** Checks the goals that aren't taps or answers. Call it only once the step's scene has arrived. */
    fun watch(now: Situation, frame: FrameOutput?) {
        val before = last
        last = now
        val from = start ?: now.also {
            start = it
            turned = 0.0
            playedFor = 0.0
        }
        if (state.done || from === now) return
        when (val goal = step.goal) {
            is Goal.LookAround -> {
                if (before != null) turned += turnedBetween(before, now)
                progress(turned / goal.degrees)
            }
            is Goal.ZoomIn -> progress(ln(from.fovDeg / now.fovDeg) / ln(goal.times))
            is Goal.ZoomOut -> progress(ln(now.fovDeg / from.fovDeg) / ln(goal.toFovDeg / from.fovDeg))
            is Goal.NormalZoom -> if (abs(ln(now.fovDeg / now.normalFov)) < 0.02) succeed()
            is Goal.FlyTo -> if (frame != null && closeTo(goal, now, frame)) succeed()
            is Goal.Slide ->
                if (state.slider > 0 && goal.reached(state.slider, now.epochMs)) succeed()
                else if (state.slider > state.progress) state = state.copy(progress = state.slider)
            is Goal.CloseCard -> if (!now.cardOpen) succeed()
            is Goal.PointPhone -> if (now.pointing) succeed()
            is Goal.OpenTime -> if (now.timeOpen) succeed()
            is Goal.MoveTime -> progress(abs(now.epochMs - from.epochMs) / (goal.hours * 3_600_000))
            is Goal.PlayTime -> {
                if (abs(now.rate) > 1) playedFor += now.seconds
                progress(playedFor / PLAY_SECONDS)
            }
            is Goal.BackToNow -> if (now.live) succeed()
            is Goal.Read, is Goal.Tap, is Goal.TapPlace, is Goal.Choose -> {}
        }
    }

    /** Never goes backwards, so a wobble doesn't undo anything. */
    private fun progress(to: Double) {
        if (to >= 1) succeed()
        else if (to > state.progress + 0.01) state = state.copy(progress = to)
    }

    private fun turnedBetween(a: Situation, b: Situation): Double =
        hypot(norm180(b.azimuth - a.azimuth) * cos(b.altitude * DEG), b.altitude - a.altitude)

    private fun closeTo(goal: Goal.FlyTo, now: Situation, frame: FrameOutput): Boolean {
        if (now.fovDeg > goal.fovDeg) return false
        val target: Vec3 = objects.directionOf(goal.target, frame.bodies) ?: return false
        val at = frame.projector.screen(target) ?: return false
        return frame.projector.onScreen(at)
    }

    private companion object {
        /** How close a tap has to be to what's asked for, in dp. Kinder than usual: it's a lesson. */
        const val NEAR_ENOUGH = 40.0
        const val POINTS_FIRST_TRY = 3
        const val POINTS_SECOND_TRY = 1
        /** How long a time-lapse has to run to have been seen. */
        const val PLAY_SECONDS = 4.0
    }
}
