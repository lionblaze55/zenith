/*
 * What you can use in a lesson's `write` function (Lessons.kt): things in the sky by name, a good
 * evening to look at them, and [Script.step].
 *
 * A lesson is written afresh every time it starts, for where you are and what's up. If something
 * it needs never rises there, it gives up ([NeverUp]) and the Learn page says so.
 */
package io.github.lionblaze55.zenith.learn

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.BodyState
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.objects.FactText
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.Framing
import io.github.lionblaze55.zenith.render.Guide
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/** Thrown while writing a lesson that can't be done from here. */
class NeverUp : Exception()

/** Where and when a lesson is written for. */
class Classroom(
    val objects: SkyObjects,
    val place: Observer,
    /** Unix milliseconds. */
    val now: Long,
    /** False on a phone without a compass. */
    val canPoint: Boolean,
    /** The zoom the app opens at, degrees. */
    val normalFov: Double,
    val random: Random = Random.Default,
)

/** A lesson ready to start. */
class WrittenLesson(
    val lesson: Lesson,
    val steps: List<Step>,
    /** Said at the end. */
    val ending: String,
    /** Something to look for outside afterwards. */
    val outside: SkyObject?,
) {
    /** When the lesson's first view is, Unix milliseconds; null if it's the present or it makes no difference. */
    val startsAt: Long? get() = steps.first().let { if (it.show == Show.SPACE) null else it.scene?.epochMs }
}

/** Writes [this] for a place and moment; null if what it's about never gets up there. */
fun Lesson.writeFor(room: Classroom): WrittenLesson? {
    val script = Script(room)
    return try {
        script.write()
        WrittenLesson(this, script.steps, script.ending, script.outside)
    } catch (_: NeverUp) {
        null
    }
}

class Script internal constructor(val room: Classroom) {
    private val objects = room.objects
    private val catalog = objects.catalog
    private val evenings = Evenings(room.place, room.now)

    internal val steps = ArrayList<Step>()
    /** What to say when it's finished. */
    var ending = ""
    /** Offered at the end if it's up in a dark sky: "Find it outside". */
    var outside: SkyObject? = null

    // ---- Things in the sky ----

    /** A star by its proper name, like "Vega". */
    fun star(name: String): SkyObject.Star {
        val index = catalog.namedStars.firstOrNull { it.second == name }?.first
        return SkyObject.Star(requireNotNull(index) { "no star is called $name" })
    }

    fun stars(vararg names: String): List<SkyObject> = names.map(::star)

    /** A nebula, cluster or galaxy by its catalog name, like "M42". */
    fun deepSky(id: String): SkyObject.DeepSkyObj {
        val index = catalog.deepSky.indexOfFirst { it.id == id }
        require(index >= 0) { "nothing is called $id" }
        return SkyObject.DeepSkyObj(index)
    }

    fun planet(body: Body) = SkyObject.Planet(body)

    fun name(obj: SkyObject) = objects.name(obj)

    /** J2000 direction of something at a time in Unix milliseconds. */
    fun directionOf(obj: SkyObject, at: Long = room.now): Vec3 = direction(obj, Time.jdUt(at))

    private fun direction(obj: SkyObject, jd: Double): Vec3 =
        if (obj is SkyObject.Planet) bodyAt(obj.body, jd).dir
        else requireNotNull(objects.directionOf(obj, emptyList())) { "no such thing as $obj" }

    private fun bodyAt(body: Body, jd: Double): BodyState = Ephemeris.of(body, jd, room.place)

    fun magnitude(body: Body, at: Long) = bodyAt(body, Time.jdUt(at)).magnitude

    /** Degrees above the horizon at a time. */
    fun heightOf(obj: SkyObject, at: Long): Double {
        val jd = Time.jdUt(at)
        return Frames.altitude(Frames.worldMatrix(jd, room.place.lat, room.place.lon) * direction(obj, jd))
    }

    /** "25 light years", from the catalog. */
    fun distance(star: SkyObject.Star): String {
        val parsecs = requireNotNull(catalog.starInfo[star.index].distancePc) { "${name(star)} has no distance" }
        return "${FactText.whole(FactText.lightYears(parsecs))} light years"
    }

    /** How many times as wide as the Sun a star is. */
    fun widthInSuns(star: SkyObject.Star): Double = objects.starPhysics(star.index).radius

    /** True in the northern half of the world. */
    val north get() = room.place.lat >= 0

    // ---- When ----

    /** The next good time to see all of these, in Unix milliseconds: now, or some evening. Gives up if there's none. */
    fun evening(things: List<SkyObject>, also: (at: Long) -> Boolean = { true }): Long =
        eveningOrNull(things, also) ?: throw NeverUp()

    fun eveningOrNull(things: List<SkyObject>, also: (at: Long) -> Boolean = { true }): Long? =
        evenings.next({ also(Time.epochMs(it)) }) { jd -> things.map { direction(it, jd) } }

    /** Gives up unless it's true. */
    fun onlyIf(possible: Boolean) {
        if (!possible) throw NeverUp()
    }

    // ---- Where the sky goes ----

    /** A view that fits all of these. [at]: Unix milliseconds. [roomier]: more sky around them. */
    fun view(things: List<SkyObject>, at: Long, roomier: Double = 1.0): Scene =
        viewOf(things.map { directionOf(it, at) }, at, roomier)

    /** The same for J2000 directions. */
    fun viewOf(directions: List<Vec3>, at: Long, roomier: Double = 1.0): Scene {
        val middle = directions.reduce { a, b -> a + b }.normalized()
        val reach = directions.maxOf { angleBetween(it, middle) } * RAD
        return Scene(at, middle, (reach * 2.6 * roomier).coerceIn(room.normalFov * 0.9, 110.0))
    }

    /** Looking towards a compass direction and height, both in degrees. [at] null: now, and running. */
    fun viewTowards(azimuth: Double, altitude: Double, at: Long?, fovDeg: Double? = null): Scene {
        val a = azimuth * DEG
        val h = altitude * DEG
        val horizon = Vec3(sin(a) * cos(h), cos(a) * cos(h), sin(h))
        val world = Frames.worldMatrix(Time.jdUt(at ?: room.now), room.place.lat, room.place.lon)
        return Scene(at, world.transposed() * horizon, fovDeg)
    }

    /** Close up on a planet or the Moon, over half the width of the screen, and staying with it. */
    fun closeUp(body: Body, at: Long): Scene =
        Scene(at, directionOf(planet(body), at), bodyAt(body, Time.jdUt(at)).radiusDeg / 0.28, follow = planet(body))

    // ---- What there is to do ----

    /** Tap any one of these. */
    fun tap(vararg targets: SkyObject) = tap(targets.toList())
    fun tap(targets: List<SkyObject>) = Goal.Tap(targets, all = false)

    /** Tap every one of these, in any order. */
    fun tapAll(targets: List<SkyObject>) = Goal.Tap(targets, all = true)

    /** Get up close, by double-tapping or pinching. */
    fun flyTo(target: SkyObject, at: Long = room.now): Goal.FlyTo {
        // A bit wider than where the app stops when it flies there by itself (SkyController.closeUpFov).
        val close = when (target) {
            is SkyObject.Planet -> Framing.bodyFrameFov(bodyAt(target.body, Time.jdUt(at))).coerceAtMost(30.0) * 1.7
            else -> 4.0
        }
        return Goal.FlyTo(target, close)
    }

    /** A question with one right answer. They're shown in a random order. */
    fun choose(right: String, vararg wrong: String): Goal.Choose =
        Goal.Choose((wrong.map { Goal.Option(it) } + Goal.Option(right, right = true)).shuffled(room.random))

    /** Dots running along these, from the first to the last. */
    fun path(vararg things: SkyObject): List<List<Vec3>> = listOf(things.map { directionOf(it) })

    /**
     * Adds a step. See [Step] for what each part does; only [say] and [goal] are needed.
     *
     * [marks] get a circle and [path] is drawn until it's done; [pathAfter] is drawn then. Without a
     * [hint], Show me points out whatever the goal is.
     */
    fun step(
        say: String, goal: Goal, then: String? = null, scene: Scene? = null, show: Show = Show.STARS, showAfter: Show = show,
        marks: List<SkyObject> = emptyList(), path: List<List<Vec3>> = emptyList(), pathAfter: List<List<Vec3>> = emptyList(),
        hint: Guide? = null, button: AppButton? = null,
    ) {
        val target = when (goal) {
            is Goal.Tap -> goal.targets
            is Goal.FlyTo -> listOf(goal.target)
            else -> emptyList()
        }
        steps += Step(
            say, goal, then, scene, show, showAfter, guide = Guide(marks, path), guideAfter = Guide(paths = pathAfter),
            hint = hint ?: Guide(target), button,
        )
    }
}
