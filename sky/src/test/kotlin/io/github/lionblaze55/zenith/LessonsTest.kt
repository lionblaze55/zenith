package io.github.lionblaze55.zenith

import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Observer
import io.github.lionblaze55.zenith.astro.RAD
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.learn.Classroom
import io.github.lionblaze55.zenith.learn.Goal
import io.github.lionblaze55.zenith.learn.LESSONS
import io.github.lionblaze55.zenith.learn.LessonRun
import io.github.lionblaze55.zenith.learn.Scene
import io.github.lionblaze55.zenith.learn.Show
import io.github.lionblaze55.zenith.learn.Situation
import io.github.lionblaze55.zenith.learn.Step
import io.github.lionblaze55.zenith.learn.WrittenLesson
import io.github.lionblaze55.zenith.learn.writeFor
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.render.Camera
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Guide
import io.github.lionblaze55.zenith.render.Layers
import io.github.lionblaze55.zenith.render.Projector
import java.time.Instant
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Plays the lessons the way someone would, from places all over the world. */
class LessonsTest {
    private val platform = DesktopPlatform()
    private val objects = SkyObjects(SkyCatalog.load { platform.open(it) })
    private val newYork = Observer(40.71, -74.01)
    private val january = at("2027-01-01T06:15:00Z")

    private fun at(time: String) = Instant.parse(time).toEpochMilli()

    private fun room(place: Observer, now: Long, seed: Int = 1) =
        Classroom(objects, place, now, canPoint = true, normalFov = 55.0, Random(seed))

    /** A phone with a finger on it. */
    private inner class Player(val written: WrittenLesson, val room: Classroom) {
        val run = LessonRun(written, objects)
        private val density = 2.0f
        private var azimuth = 180.0
        private var altitude = 35.0
        private var fov = room.normalFov
        private var epochMs = room.now
        private var stepStart = room.now
        private var timeOpen = false
        private var cardOpen = false
        private var pointing = false
        private var rate = 1.0

        private val world get() = Frames.worldMatrix(Time.jdUt(epochMs), room.place.lat, room.place.lon)
        private fun frame() = FrameOutput(
            Projector(world, Camera.lookAt(azimuth, altitude), fov, 800, 1720, refraction = false),
            Ephemeris.all(Time.jdUt(epochMs), room.place), limitMag = 6.0,
        )

        private fun lookAt(dir: Vec3) = Camera.azAlt(world * dir).let { (az, alt) ->
            azimuth = az
            altitude = alt
        }

        private fun go(scene: Scene) {
            epochMs = scene.epochMs ?: room.now
            scene.lookAt?.let(::lookAt)
            fov = scene.fovDeg ?: room.normalFov
        }

        private fun watch() = run.watch(
            Situation(azimuth, altitude, fov, room.normalFov, cardOpen, pointing, timeOpen, epochMs, rate, epochMs == room.now, 0.1),
            frame(),
        )

        private fun tap(at: Vec3): SkyObject? {
            val f = frame()
            val p = requireNotNull(f.projector.screen(at)) { "behind you" }
            val hit = objects.pick(f, p.x, p.y, density, deepSkyShown = false)
            return run.tapped(hit, p.x, p.y, density, f)
        }

        private fun directionOf(obj: SkyObject) = objects.directionOf(obj, frame().bodies)!!

        /** What you're asked to find is there to be found, without having to look under the ground. */
        private fun checkInView(obj: SkyObject, step: Step) {
            val dir = directionOf(obj)
            val p = frame().projector
            assertTrue("${objects.name(obj)} is on screen", p.screen(dir)?.let { p.onScreen(it) } == true)
            val height = Frames.altitude(world * dir)
            if (step.show.layers(Layers()).ground) assertTrue("${objects.name(obj)} is up ($height°)", height > 5)
        }

        fun play() {
            assertTrue("has steps", written.steps.size >= 3)
            assertTrue("has an ending", written.ending.isNotBlank())
            while (!run.state.finished) {
                val step = run.step
                step.scene?.let(::go)
                stepStart = epochMs
                try {
                    watch()
                    assertTrue("isn't done before it's started", !run.state.done)
                    doIt(step)
                    assertTrue("is done", run.state.done)
                } catch (e: Throwable) {
                    throw AssertionError("step ${run.state.step + 1}, \"${step.say}\": ${e.message}", e)
                }
                run.next()
            }
        }

        private fun doIt(step: Step) {
            when (val goal = step.goal) {
                is Goal.Read -> run.next()
                is Goal.LookAround -> while (!run.state.done) { azimuth += 5; watch() }
                is Goal.ZoomIn -> while (!run.state.done) { fov /= 1.1; watch() }
                is Goal.ZoomOut -> while (!run.state.done) { fov = (fov * 1.1).coerceAtMost(150.0); watch() }
                is Goal.NormalZoom -> { fov = room.normalFov; watch() }
                is Goal.Tap -> {
                    goal.targets.forEach { checkInView(it, step) }
                    // Nowhere near first: it says so, and which way to go.
                    val far = frame().projector.j2000At(60.0, 60.0)
                    if (goal.targets.none { angle(directionOf(it), far) < 12 || it is SkyObject.ConstellationObj }) {
                        assertNull(tap(far))
                        assertNotNull("says it's wrong", run.state.feedback)
                    }
                    val needed = if (goal.all) goal.targets else listOf(goal.targets.last())
                    for (target in needed) assertEquals(target, tap(directionOf(target)))
                }
                is Goal.TapPlace -> tap(goal.direction)
                is Goal.FlyTo -> {
                    checkInView(goal.target, step)
                    lookAt(directionOf(goal.target))
                    fov = goal.fovDeg * 0.9
                    cardOpen = true
                    watch()
                }
                is Goal.Choose -> {
                    assertEquals("one right answer", 1, goal.options.count { it.right })
                    assertEquals("all different", goal.options.size, goal.options.map { it.text }.toSet().size)
                    run.choose(goal.options.indexOfFirst { !it.right })
                    assertTrue(!run.state.done && run.state.feedback != null)
                    run.choose(goal.options.indexOfFirst { it.right })
                }
                is Goal.Slide -> {
                    var position = 0.0
                    while (!run.state.done && position < 1) {
                        position += 1.0 / goal.steps
                        epochMs = stepStart + run.slide(position)
                        watch()
                    }
                }
                is Goal.CloseCard -> { cardOpen = false; watch() }
                is Goal.PointPhone -> { pointing = true; watch() }
                is Goal.OpenTime -> { timeOpen = true; watch() }
                is Goal.MoveTime -> while (!run.state.done) { epochMs += 1_800_000; watch() }
                is Goal.PlayTime -> { rate = 1200.0; while (!run.state.done) watch() }
                is Goal.BackToNow -> { epochMs = room.now; rate = 1.0; watch() }
            }
        }

        private fun angle(a: Vec3, b: Vec3) = io.github.lionblaze55.zenith.astro.angleBetween(a, b) * RAD
    }

    @Test fun `every lesson can be finished, wherever and whenever you are`() {
        val places = mapOf(
            "New York" to newYork, "London" to Observer(51.5, -0.1), "Reykjavik" to Observer(64.1, -21.9), "Tromsø" to Observer(69.6, 18.9),
            "Mexico City" to Observer(19.4, -99.1), "Singapore" to Observer(1.35, 103.8), "Nairobi" to Observer(-1.3, 36.8),
            "Sydney" to Observer(-33.9, 151.2), "Ushuaia" to Observer(-54.8, -68.3), "Fiji" to Observer(-17.7, 178.0),
        )
        val times = listOf("2027-01-01T06:15:00Z", "2027-04-10T18:00:00Z", "2027-06-21T12:00:00Z", "2028-10-03T01:00:00Z").map(::at)
        for ((where, place) in places) {
            val never = HashSet<String>()
            for ((i, now) in times.withIndex()) for (lesson in LESSONS) {
                val room = room(place, now, seed = i)
                val written = lesson.writeFor(room)
                if (written == null) never += lesson.id else try {
                    Player(written, room).play()
                } catch (e: AssertionError) {
                    throw AssertionError("${lesson.title} in $where on ${Instant.ofEpochMilli(now)}, ${e.message}", e)
                }
            }
            println("$where: ${if (never.isEmpty()) "every lesson" else "no $never"}")
            assertTrue("nothing to learn in $where: $never", never.size <= 3)
            // You can always find one of the two ways.
            if (place.lat > 25) assertTrue("no north in $where", "north" !in never)
            if (place.lat < -25) assertTrue("no south in $where", "south" !in never)
        }
    }

    /** Wherever someone might tap a constellation, as long as it isn't closer to another one. */
    @Test fun `a constellation can be tapped anywhere`() {
        val from = Observer(0.0, 0.0)
        for (c in objects.catalog.constellations.filter { it.rank == 1 }) {
            val obj = SkyObject.ConstellationObj(c.abbr)
            val world = Frames.worldMatrix(Time.jdUt(january), from.lat, from.lon)
            val (az, alt) = Camera.azAlt(world * c.label)
            val f = FrameOutput(Projector(world, Camera.lookAt(az, alt), 90.0, 800, 1720, false), emptyList(), 6.0)
            val step = Step("", Goal.Tap(listOf(obj), false), null, null, Show.SHAPES, Show.SHAPES, Guide(), Guide(), Guide(), null)
            for (place in c.points + c.label) {
                val quiz = WrittenLesson(LESSONS.last(), listOf(step), "", null)
                val p = f.projector.screen(place) ?: continue
                assertEquals("${c.name} at $place", obj, LessonRun(quiz, objects).tapped(null, p.x, p.y, 2f, f))
            }
        }
    }

    @Test fun `right the first time scores the most`() {
        val quiz = LESSONS.first { it.id == "quiz-stars" }
        val run = LessonRun(quiz.writeFor(room(newYork, january))!!, objects)
        // The second question is a choice.
        run.next()
        val options = (run.step.goal as Goal.Choose).options
        run.choose(options.indexOfFirst { it.right })
        assertEquals(3, run.state.points)
        run.next()
        run.next()
        val more = (run.step.goal as Goal.Choose).options
        run.choose(more.indexOfFirst { !it.right })
        run.choose(more.indexOfFirst { it.right })
        assertEquals("a point for the second try", 4, run.state.points)
        assertEquals(24, run.mostPoints)
    }

    @Test fun `it says what you tapped and which way to go`() {
        val orion = LESSONS.first { it.id == "orion" }.writeFor(room(newYork, january))!!
        val run = LessonRun(orion, objects)
        run.next()   // "Tap the orange one"
        val scene = orion.steps[0].scene!!
        val world = Frames.worldMatrix(Time.jdUt(scene.epochMs!!), newYork.lat, newYork.lon)
        val (az, alt) = Camera.azAlt(world * scene.lookAt!!)
        val f = FrameOutput(Projector(world, Camera.lookAt(az, alt), 55.0, 800, 1720, false), emptyList(), 6.0)
        val rigel = objects.search("rigel").first().obj
        val p = f.projector.screen(objects.directionOf(rigel, emptyList())!!)!!
        assertNull(run.tapped(rigel, p.x, p.y, 2f, f))
        println(run.state.feedback)
        assertTrue(run.state.feedback!!.startsWith("That's Rigel. Look "))
    }

    /** Not a check so much as a way to read them all. */
    @Test fun `the words fit on the card`() {
        for (place in listOf(newYork, Observer(-33.9, 151.2))) for (lesson in LESSONS) {
            val written = lesson.writeFor(room(place, january)) ?: continue
            println("\n${lesson.title} (${written.startsAt?.let { Instant.ofEpochMilli(it) } ?: "now"})")
            for (step in written.steps) {
                println("  - ${step.say}\n      ${step.then ?: "(straight on)"}")
                assertTrue("too long: ${step.say}", step.say.length <= 210)
                assertTrue("too long: ${step.then}", (step.then?.length ?: 0) <= 260)
                assertTrue("nothing odd in: ${step.say} ${step.then}", "null" !in step.say && "  " !in step.say + step.then.orEmpty())
            }
            println("  = ${written.ending}")
        }
    }
}
