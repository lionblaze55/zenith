/*
 * What a lesson is made of. The lessons themselves, with all their words, are in Lessons.kt.
 *
 * A lesson is a list of steps. Each step says what to do and has a [Goal]; when you've done it, the
 * lesson says what you found and moves on. Everything happens on the real sky.
 *
 *   Lesson       what the Learn page lists, and the function that writes its steps
 *   Script       what that function can use: stars by name, a good evening, the steps (Script.kt)
 *   LessonRun    a lesson under way: which step, what's been done, what to say (LessonRun.kt)
 *
 * None of it knows about Android. The app shows the words and moves the sky (app/.../sky/LessonPlayer.kt).
 */
package io.github.lionblaze55.zenith.learn

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.Guide
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Look
import kotlin.math.max

class Lesson(
    /** Remembers that it's been done. Never change one that has been released. */
    val id: String,
    val title: String,
    /** One line for the Learn page. */
    val summary: String,
    val group: Group,
    val picture: Picture,
    /**
     * True for lessons about the app: its buttons stay on screen, and the lesson sits above them.
     * In the others everything else makes way for the sky.
     */
    val aboutTheApp: Boolean = false,
    /** True for quizzes, which count points. */
    val scored: Boolean = false,
    /** Writes the steps for one place and moment. */
    val write: Script.() -> Unit,
) {
    /** The headings on the Learn page. */
    enum class Group(val title: String) { APP("Using Zenith"), SKY("The night sky"), QUIZ("Test yourself") }

    /** The small picture beside it on the Learn page. */
    sealed interface Picture {
        /** Stars joined up by name, as one or more lines. */
        class Stars(vararg val lines: List<String>) : Picture
        /** A constellation's stick figure. */
        class Figure(val abbr: String) : Picture
        class Globe(val body: Body) : Picture
        data object Hand : Picture
        data object Clock : Picture
    }
}

/** One thing to do. Made with [Script.step]. */
class Step(
    /** What to do, in a sentence or two. */
    val say: String,
    val goal: Goal,
    /** Said once it's done, with a button to go on. Null: a tick, and straight on to the next step. */
    val then: String?,
    /** Where the sky goes before this step; null leaves it alone. */
    val scene: Scene?,
    /** What's drawn until it's done, and after. */
    val show: Show,
    val showAfter: Show,
    /** What's pointed out on the sky until it's done, and after. */
    val guide: Guide,
    val guideAfter: Guide,
    /** What the Show me button points out. */
    val hint: Guide,
    /** The button that glows, in lessons about the app. */
    val button: AppButton?,
)

/** What's drawn during a step, so that the sky doesn't give the answer away. It doesn't change your settings. */
enum class Show(
    /** False: nothing has its name next to it. */
    val names: Boolean,
    /** Leaves out the faint stars, as the lights of a small town do. It makes the bright ones easier to find. */
    private val fromTown: Boolean,
    val layers: (Layers) -> Layers,
) {
    /** Whatever your settings say. */
    YOURS(names = true, fromTown = false, { it }),
    /** Only the stars. */
    STARS(names = false, fromTown = true, { plain(it) }),
    /** The same from somewhere dark, with the Milky Way. */
    DARK_SKY(names = false, fromTown = false, { plain(it) }),
    /** With the constellations' stick figures. */
    SHAPES(names = false, fromTown = true, { plain(it).copy(constellationLines = true) }),
    /** Figures, drawings and names. */
    PICTURES(
        names = true, fromTown = true,
        { plain(it).copy(constellationLines = true, constellationArt = true, constellationNames = true, starNames = true) },
    ),
    /** Stars at any hour: no daylight. */
    ALWAYS_DARK(names = false, fromTown = false, { plain(it).copy(atmosphere = false) }),
    /** No daylight and no ground, to keep something in view whatever the time. */
    SPACE(
        names = true, fromTown = false,
        { plain(it).copy(atmosphere = false, ground = false, compass = false, refraction = false, milkyWay = false) },
    );

    /** How things look: as you've set it, apart from the town's lights. */
    fun look(yours: Look): Look =
        if (!fromTown) yours
        else yours.copy(lightPollution = max(yours.lightPollution, 0.8f), starBrightness = max(yours.starBrightness, 1.4f))
}

/** Everything that isn't really there, off; everything that is, on. */
private fun plain(yours: Layers) = Layers(
    constellationLines = false, constellationArt = false, constellationNames = false, starNames = false, deepSky = false,
    refraction = yours.refraction,
)

/** A moment and a view for a step to start from. */
class Scene(
    /** Unix milliseconds, or null for now. */
    val epochMs: Long?,
    /** J2000 direction to turn to; null stays where it is. */
    val lookAt: Vec3?,
    /** Zoom, degrees across the screen's shorter side; null for the normal one. */
    val fovDeg: Double?,
    /** Keep this centred as time passes. */
    val follow: SkyObject? = null,
)

/** Buttons of the app a step can point out. */
enum class AppButton { TIME, RESET_ZOOM, CARD_ZOOM, CARD_CLOSE, POINT, PLAY, NOW }

/** What you have to do. LessonRun decides when it's been done; to add one, the compiler shows you where. */
sealed interface Goal {
    /** Nothing: read it and go on. */
    data object Read : Goal

    // ---- Fingers on the sky ----

    /** Turn the view this far in all. */
    class LookAround(val degrees: Double) : Goal
    /** Zoom in this many times. */
    class ZoomIn(val times: Double) : Goal
    /** Zoom out until the view is this wide. */
    class ZoomOut(val toFovDeg: Double) : Goal
    /** Tap these: [all] of them in any order, or any one. */
    class Tap(val targets: List<SkyObject>, val all: Boolean) : Goal
    /** Tap within [withinDeg] of a J2000 direction where there's nothing to see. */
    class TapPlace(val direction: Vec3, val withinDeg: Double, val name: String) : Goal
    /** Get close to something: [fovDeg] or less, with it in the middle. */
    class FlyTo(val target: SkyObject, val fovDeg: Double) : Goal

    // ---- On the lesson's card ----

    /** Pick the right answer: the one that [Option.right] is set for. */
    class Choose(val options: List<Option>) : Goal
    class Option(val text: String, val right: Boolean = false)

    /**
     * Drag a slider that moves time: [steps] steps of [stepMs] each. [smooth]: also between steps.
     * [label] names a position. Done when [reached] says so, given the position (0..1) and the time.
     */
    class Slide(
        val steps: Int, val stepMs: Long, val smooth: Boolean,
        val label: (step: Double) -> String, val reached: (position: Double, epochMs: Long) -> Boolean,
    ) : Goal

    // ---- The app's own buttons ----

    data object NormalZoom : Goal
    data object CloseCard : Goal
    data object PointPhone : Goal
    data object OpenTime : Goal
    class MoveTime(val hours: Double) : Goal
    data object PlayTime : Goal
    data object BackToNow : Goal
}
