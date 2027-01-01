/*
 * The lessons, in the order the Learn page lists them, with every word they say.
 *
 * To change one, change its words or steps here. To add one, write a function like the others and put
 * it in [LESSONS]; docs/How-to-change-things.md has an example. LessonsTest plays every lesson to the
 * end from places all over the world, so run the tests afterwards.
 *
 * Keep each step to one thing to do, and to words someone who's never looked up before knows.
 */
package io.github.lionblaze55.zenith.learn

import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.DEG
import io.github.lionblaze55.zenith.astro.Events
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.astro.angleBetween
import io.github.lionblaze55.zenith.astro.norm180
import io.github.lionblaze55.zenith.learn.Lesson.Group
import io.github.lionblaze55.zenith.learn.Lesson.Picture
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.Guide
import kotlin.math.abs
import kotlin.math.roundToInt

private const val HOUR = 3_600_000L
/** In this time the Earth turns once against the stars, so they're back in the same places. */
private const val STAR_DAY = 86_164_091L
/** In this time it turns once against the Moon. */
private const val MOON_DAY = 89_428_329L

/** From the end of the handle, round the pan and back to where the handle joins it. */
private val BIG_DIPPER = listOf("Alkaid", "Mizar", "Alioth", "Megrez", "Dubhe", "Merak", "Phecda", "Megrez")

val LESSONS: List<Lesson> = listOf(
    Lesson(
        "around", "Getting around", "Drag, zoom, tap and fly", Group.APP, Picture.Hand, aboutTheApp = true, write = Script::gettingAround,
    ),
    Lesson(
        "time", "Moving through time", "See the sky at any hour or date", Group.APP, Picture.Clock, aboutTheApp = true,
        write = Script::movingThroughTime,
    ),
    Lesson(
        "north", "Find north", "From the Big Dipper to the North Star", Group.SKY, Picture.Stars(BIG_DIPPER), write = Script::findNorth,
    ),
    Lesson(
        "south", "Find south", "With the Southern Cross", Group.SKY, Picture.Figure("Cru"), write = Script::findSouth,
    ),
    Lesson(
        "orion", "Orion and his neighbours", "Giant stars, a stellar nursery and the brightest star of all", Group.SKY,
        Picture.Figure("Ori"), write = Script::orion,
    ),
    Lesson(
        "triangle", "The Summer Triangle", "Three bright stars and the Milky Way", Group.SKY,
        Picture.Stars(listOf("Vega", "Deneb", "Altair", "Vega")), write = Script::summerTriangle,
    ),
    Lesson(
        "planets", "Stars that wander", "How to tell a planet from a star", Group.SKY, Picture.Globe(Body.JUPITER), write = Script::planets,
    ),
    Lesson(
        "moon", "Why the Moon changes", "A month of Moons under your finger", Group.SKY, Picture.Globe(Body.MOON), write = Script::moon,
    ),
    Lesson(
        "quiz-stars", "Bright stars", "Eight to find or to name", Group.QUIZ, Picture.Figure("Lyr"), scored = true,
        write = Script::starQuiz,
    ),
    Lesson(
        "quiz-constellations", "Constellations", "Eight to find or to name", Group.QUIZ, Picture.Figure("Cas"), scored = true,
        write = Script::constellationQuiz,
    ),
)

// ---- Using Zenith ----

private fun Script.gettingAround() {
    val at = evening(emptyList())
    // The brightest star that's comfortably up.
    val bright = room.objects.catalog.namedStars.take(60).map { SkyObject.Star(it.first) }
        .firstOrNull { heightOf(it, at) in 25.0..65.0 } ?: throw NeverUp()
    val name = name(bright)
    val width = widthInSuns(bright)

    step(
        "Drag a finger across the sky to look around.", Goal.LookAround(90.0), show = Show.YOURS,
        scene = viewTowards(if (north) 180.0 else 0.0, 35.0, at),
    )
    step("Spread two fingers apart to zoom in. More stars come out, as they do in binoculars.", Goal.ZoomIn(3.0), show = Show.YOURS)
    step("Now pinch them together until you can see the whole sky.", Goal.ZoomOut(115.0), show = Show.YOURS)
    step("This button goes back to the normal zoom.", Goal.NormalZoom, button = AppButton.RESET_ZOOM, show = Show.YOURS)
    step(
        "The bright star in the circle is $name. Tap it.", tap(bright), scene = view(listOf(bright), at), marks = listOf(bright),
        show = Show.YOURS,
        then = "Anything you tap gets a card like this: what it is, when it rises and sets, and where it is now.",
    )
    step(
        "Tap Zoom to fly there.", flyTo(bright), button = AppButton.CARD_ZOOM, show = Show.YOURS,
        then = "This is what $name might look like up close, going by its colour and brightness. It's " +
            when {
                width < 1.5 -> "about as wide as the Sun."
                width < 2.5 -> "about twice as wide as the Sun."
                else -> "about ${width.roundToInt()} times as wide as the Sun."
            },
    )
    step("Close the card to go back.", Goal.CloseCard, button = AppButton.CARD_CLOSE, show = Show.YOURS)
    if (room.canPoint) step(
        "Now hold your phone up and tap the compass. The sky on screen follows the phone.", Goal.PointPhone,
        scene = Scene(epochMs = null, lookAt = null, fovDeg = null), button = AppButton.POINT, show = Show.YOURS,
        then = "This is the sky right now, in the direction you're holding the phone. Outside at night, the stars on screen sit on " +
            "top of the real ones. Drag to stop pointing.",
    )
    ending = "That's all it takes to find your way around."
}

private fun Script.movingThroughTime() {
    step(
        "Zenith can show the sky at any time. Tap Time.", Goal.OpenTime, button = AppButton.TIME, show = Show.YOURS,
        scene = viewTowards(if (north) 180.0 else 0.0, 38.0, at = null, fovDeg = 75.0),
    )
    step(
        "Drag the strip of lines to the left. Each line is an hour: go six hours ahead.", Goal.MoveTime(6.0), show = Show.YOURS,
        then = "In six hours the sky turns a quarter of the way round, because the Earth does.",
    )
    step(
        "Now let it run: tap the double arrow.", Goal.PlayTime, button = AppButton.PLAY, show = Show.YOURS,
        then = "Everything moves across the sky together, from east to west. Pick Days or Months to go faster.",
    )
    step("Tap Now to come back to the present.", Goal.BackToNow, button = AppButton.NOW, show = Show.YOURS)
    ending = "On an object's card, you can also tap the time it rises or sets to see it happen."
}

// ---- The night sky ----

private fun Script.findNorth() {
    onlyIf(room.place.lat > 5)
    val dipper = BIG_DIPPER.distinct().map(::star)
    val merak = star("Merak")
    val dubhe = star("Dubhe")
    val polaris = star("Polaris")
    val at = evening(dipper + polaris)
    val outline = listOf(BIG_DIPPER.map { directionOf(star(it)) })
    val pointer = path(merak, dubhe, polaris)

    step(
        "Seven bright stars here make the shape of a saucepan. That's the Big Dipper. Tap any of them.", tap(dipper),
        scene = view(dipper, at, roomier = 1.5), pathAfter = outline,
        then = "There it is, handle and all. It's part of Ursa Major, the Great Bear, and in Britain it's called the Plough.",
    )
    step(
        "The two stars on the side of the pan furthest from the handle are called the Pointers. Tap both.",
        tapAll(listOf(merak, dubhe)),
    )
    step(
        "Go from Merak, at the bottom of the pan, to Dubhe at the top. Carry on the same way, five times as far again. " +
            "Tap the star you get to.",
        tap(polaris), scene = view(listOf(merak, polaris), at, roomier = 1.5), path = path(merak, dubhe), pathAfter = pointer,
        hint = Guide(listOf(polaris), pointer),
        then = "Polaris, the North Star. Below it on the horizon is north. It's only the ${polaris.index + 1}th brightest star in the " +
            "sky; what makes it special is where it is.",
    )
    step(
        "From here, Polaris is ${heightOf(polaris, at).roundToInt()}° above the horizon. Why that high?",
        choose("It's how far north I am", "It's that many light years away", "It's that time of night"),
        then = "Its height is about your latitude. Travel north and it climbs, until at the Pole it's straight overhead. " +
            "Sailors used it to find out how far north they were.",
    )
    step(
        "Drag to turn the sky through a whole day. Keep an eye on Polaris.",
        Goal.Slide(24, HOUR, smooth = true, ::hours) { position, _ -> position > 0.9 },
        scene = view(listOf(polaris), at, roomier = 1.3).let { Scene(it.epochMs, it.lookAt, 80.0) }, show = Show.ALWAYS_DARK,
        marks = listOf(polaris),
        then = "Everything circles round Polaris, and Polaris stays put. That's why it shows you north at any hour of any night.",
    )
    ending = "Big Dipper, Pointers, Polaris: now you can find north without a compass."
    outside = polaris
}

private fun Script.findSouth() {
    onlyIf(room.place.lat < -5)
    val cross = stars("Acrux", "Mimosa", "Gacrux", "Imai")
    val pointers = stars("Rigil Kentaurus", "Hadar")
    val gacrux = star("Gacrux")
    val acrux = star("Acrux")
    val pole = Vec3(0.0, 0.0, -1.0)
    val at = evening(cross + pointers)
    val shape = path(gacrux, acrux) + path(star("Mimosa"), star("Imai"))
    val line = listOf(listOf(directionOf(gacrux), directionOf(acrux), pole))
    val everything = viewOf((cross + pointers).map { directionOf(it) } + pole, at)

    step(
        "Four stars close together make a small cross, often lying on its side. That's the Southern Cross. Tap any of them.", tap(cross),
        scene = everything, pathAfter = shape,
        then = "That's the one. There are other crosses nearby, but only this one has two bright stars pointing at it.",
    )
    step("Tap those two bright stars. They're called the Pointers.", tapAll(pointers))
    step(
        "Now the long side of the Cross. Start at Gacrux, its reddest star, go through Acrux at the other end, and carry on four and a " +
            "half times as far again. Tap where you end up.",
        Goal.TapPlace(pole, withinDeg = 8.0, name = "the spot"), path = path(gacrux, acrux), pathAfter = line, hint = Guide(paths = line),
        then = "This empty bit of sky is the south celestial pole. Below it on the horizon is south.",
    )
    step(
        "Drag to turn the sky through a whole day. Keep an eye on that spot.",
        Goal.Slide(24, HOUR, smooth = true, ::hours) { position, _ -> position > 0.9 },
        scene = Scene(at, pole, 80.0), show = Show.ALWAYS_DARK,
        then = "Everything circles round it. The north has a star close to its pole. The south has to make do with the Cross.",
    )
    ending = "The Cross, four and a half times its length, straight down: now you can find south without a compass."
    outside = acrux
}

private fun Script.orion() {
    val betelgeuse = star("Betelgeuse")
    val rigel = star("Rigel")
    val sirius = star("Sirius")
    val aldebaran = star("Aldebaran")
    val pleiades = deepSky("M45")
    val nebula = deepSky("M42")
    val belt = stars("Mintaka", "Alnilam", "Alnitak")
    val body = belt + betelgeuse + rigel + stars("Bellatrix", "Saiph")
    // With Sirius if it gets up here at all.
    val withSirius = eveningOrNull(body + sirius)
    val at = withSirius ?: evening(body)

    step(
        "Look for three stars close together in a short, straight row. Tap any of them.", tap(belt), scene = view(body, at, roomier = 1.3),
        showAfter = Show.PICTURES,
        then = "That's the Belt of Orion, the Hunter. You can see him in the evening from December to March, nearly anywhere on Earth.",
    )
    step(
        "Two of his stars are brighter than the others. One is orange. Tap it.", tap(betelgeuse),
        then = "Betelgeuse, his shoulder. It's so big that if it were where the Sun is, it would reach past the orbit of Mars.",
    )
    step(
        "The other bright one, on the far side of the Belt, is blue-white. Tap it.", tap(rigel),
        then = "Rigel, his foot. It gives off as much light as tens of thousands of Suns.",
    )
    step(
        "Which of them is hotter?", choose("Rigel, the blue one", "Betelgeuse, the orange one", "They're the same"),
        then = "With stars it's the other way round from taps: blue is hot and red is cool. Rigel is about 12,000 °C, Betelgeuse " +
            "about 3,300.",
    )
    step(
        "Double-tap Betelgeuse to fly there.", flyTo(betelgeuse), marks = listOf(betelgeuse),
        then = "A churning ball of gas, near the end of its life. One day it will explode, and for a few weeks it will be bright enough " +
            "to see by day.",
    )
    step(
        "Orion's sword hangs ${if (north) "below" else "above"} the Belt: a few faint stars in a line. The one in the middle looks " +
            "fuzzy. Tap it.",
        tap(nebula), scene = Scene(at, directionOf(nebula), 14.0),
        then = "It isn't a star but the Orion Nebula, a cloud of gas 1,300 light years away where new stars are being born. On a dark " +
            "night you can see it without a telescope.",
    )
    if (withSirius != null) step(
        "Follow the line of the Belt, away from orange Aldebaran, to the brightest star in the night sky. Tap it.", tap(sirius),
        scene = view(body + sirius, at), pathAfter = path(belt[0], belt[1], belt[2], sirius),
        hint = Guide(listOf(sirius), path(belt[0], belt[1], belt[2], sirius)),
        then = "Sirius. It's so bright partly because it's close: ${distance(sirius)} away.",
    )
    if (heightOf(pleiades, at) > 8) step(
        "Now follow the Belt the other way, past an orange star, to a tiny cluster. Tap the cluster.", tap(pleiades),
        scene = view(belt + aldebaran + pleiades, at), pathAfter = path(belt[2], belt[1], belt[0], aldebaran, pleiades),
        hint = Guide(listOf(pleiades), path(belt[2], belt[1], belt[0], aldebaran, pleiades)),
        then = "The Pleiades, or Seven Sisters: young stars that were born together. The orange star on the way is Aldebaran, the eye of " +
            "Taurus, the Bull.",
    )
    ending = "Find the Belt, and the rest of this part of the sky follows."
    outside = belt[1]
}

private fun Script.summerTriangle() {
    val vega = star("Vega")
    val deneb = star("Deneb")
    val altair = star("Altair")
    val albireo = star("Albireo")
    val corners = listOf(vega, deneb, altair)
    val at = evening(corners)
    val scene = view(corners, at)

    step(
        "Three bright stars make a big triangle here. Tap all three.", tapAll(corners), scene = scene,
        pathAfter = path(vega, deneb, altair, vega),
        then = "Vega, Deneb and Altair: the Summer Triangle. " +
            (if (north) "It's high in the sky on summer nights." else "The name comes from the north; here it's a winter sight."),
    )
    step(
        "From here they don't look very different. Which one really gives off by far the most light?", choose("Deneb", "Vega", "Altair"),
        then = "Deneb. Altair and Vega are close, ${distance(altair)} and ${distance(vega)} away. Deneb is more than a thousand, and it " +
            "still looks almost as bright.",
    )
    step(
        "Deneb is the tail of Cygnus, the Swan. It's flying into the triangle with its neck stretched out. Tap its head.", tap(albireo),
        show = Show.SHAPES, showAfter = Show.PICTURES, hint = Guide(listOf(albireo), path(deneb, star("Sadr"), albireo)),
        then = "Albireo. In a small telescope it turns out to be two stars, one gold and one blue.",
    )
    step(
        "The Swan flies along a pale band of light. What is it?",
        choose("Billions of stars, too far away to see one by one", "Thin cloud, lit by the Moon", "Dust left behind by comets"),
        show = Show.DARK_SKY,
        then = "It's the Milky Way, our own galaxy, seen from inside. The dark gaps in it are clouds of dust in the way.",
    )
    ending = "On a dark summer night, the Triangle is the quickest way to find the Milky Way."
    outside = vega
}

private fun Script.planets() {
    val jupiter = planet(Body.JUPITER)
    val saturn = planet(Body.SATURN)
    // Nothing brighter near it, so it can be asked for as the brightest.
    val at = evening(listOf(jupiter)) { time ->
        listOf(Body.MOON, Body.VENUS, Body.MARS).all {
            val farAway = angleBetween(directionOf(planet(it), time), directionOf(jupiter, time)) > 50 * DEG
            farAway || magnitude(it, time) > magnitude(Body.JUPITER, time)
        }
    }

    step(
        "One of these stars isn't a star. It's the brightest one here. Tap it.", tap(jupiter),
        scene = view(listOf(jupiter), at, roomier = 1.2),
        then = "That's Jupiter, a planet. Two things give planets away: they hardly twinkle, and from week to week they move.",
    )
    step(
        "Double-tap it to fly there.", flyTo(jupiter, at), marks = listOf(jupiter),
        then = "A ball of gas eleven times as wide as the Earth. Binoculars show its four biggest moons beside it, like tiny stars in " +
            "a row.",
    )
    step(
        "Jupiter turns. Drag to spin it round once, and look out for the Great Red Spot.",
        Goal.Slide(10, HOUR, smooth = true, ::hours) { position, _ -> position > 0.9 }, scene = closeUp(Body.JUPITER, at),
        show = Show.SPACE,
        then = "A day there lasts less than ten hours, the shortest of any planet. The Spot is a storm wider than the Earth.",
    )

    // A year, always at the time of night when the stars are in the same places.
    val year = (0..12).map { directionOf(jupiter, at + it * 30 * STAR_DAY) }
    step(
        "Now a whole year, night by night. The stars stay where they are. Watch Jupiter.",
        Goal.Slide(366, STAR_DAY, smooth = false, ::nights) { position, _ -> position > 0.9 },
        scene = viewOf(year, at, roomier = 1.15), show = Show.SPACE,
        then = "The word planet comes from the Greek for wanderer. When the Earth overtakes Jupiter, it even seems to go backwards " +
            "for a while.",
    )

    val saturnUp = eveningOrNull(listOf(saturn))
    if (saturnUp != null) {
        step("This is another wanderer, Saturn. Double-tap it to fly there.", flyTo(saturn, saturnUp), marks = listOf(saturn),
            scene = view(listOf(saturn), saturnUp))
        step(
            "What are its rings made of?", choose("Pieces of ice", "Solid rock", "Coloured gas"),
            then = "Countless pieces of ice, from specks of dust to the size of a house. The rings are wider than twenty Earths, and in " +
                "most places less than a hundred metres thick.",
        )
    }
    ending = "If it's bright and doesn't twinkle, it's probably a planet."
    outside = jupiter
}

private fun Script.moon() {
    val moon = planet(Body.MOON)
    // There's no ground or daylight in the way here, so any time will do. Three hours before it's highest,
    // the Moon keeps roughly the same tilt from one night to the next, even near the equator.
    val highest = Events.riseSet(Body.MOON, Time.jdUt(room.now), room.place).transit
    val at = if (highest == null) room.now else Time.epochMs(highest) - 3 * HOUR

    /** Slides on, a night at a time, until the Moon is at [elongation] degrees from the Sun. */
    fun until(elongation: Double) = Goal.Slide(30, MOON_DAY, smooth = false, ::nights) { _, time ->
        abs(norm180(Events.moonElongation(Time.jdUt(time)) - elongation)) < 8   // it moves up to 15 degrees a night
    }

    step(
        "This is the Moon today. Drag through the nights until it's full.", until(180.0), scene = closeUp(Body.MOON, at), show = Show.SPACE,
        then = "A full Moon is opposite the Sun in the sky, so we see all of its sunlit side. It rises as the Sun sets.",
    )
    step(
        "Keep going until it's gone.", until(0.0), show = Show.SPACE,
        then = "New Moon. Now it's nearly between us and the Sun, and the sunlit side faces away from us.",
    )
    step(
        "And on, until exactly half of it is lit.", until(90.0), show = Show.SPACE,
        then = "First quarter, a week after new Moon. You can see this one in the afternoon and evening. Another week, and it's full " +
            "again.",
    )
    step(
        "So why does the Moon change shape?",
        choose("We see its sunlit half from different sides", "The Earth's shadow falls on it", "Clouds on the Moon cover it"),
        show = Show.SPACE,
        then = "The Sun always lights half of it. As the Moon goes round us, once a month, we see more or less of that half. The Earth's " +
            "shadow only reaches it now and then: that's an eclipse of the Moon.",
    )
    ending = "Full Moon to full Moon takes 29 and a half days, which is where months come from."
    outside = moon
}

// ---- Test yourself ----

private const val QUESTIONS = 8

/** The ones worth knowing by name. */
private val FAMOUS_STARS = listOf(
    "Sirius", "Canopus", "Arcturus", "Rigil Kentaurus", "Vega", "Capella", "Rigel", "Procyon", "Achernar", "Betelgeuse", "Hadar",
    "Altair", "Acrux", "Aldebaran", "Spica", "Antares", "Pollux", "Castor", "Fomalhaut", "Deneb", "Regulus", "Polaris", "Dubhe",
    "Mizar", "Alnilam", "Bellatrix", "Gacrux",
)

private fun Script.starQuiz() {
    val at = evening(emptyList())
    quiz(FAMOUS_STARS.map(::star).filter { heightOf(it, at) > 15 }, at) { star ->
        val constellation = room.objects.catalog.starInfo[star.index].constellation
        "${name(star)}, in ${name(SkyObject.ConstellationObj(constellation))}, ${distance(star)} away."
    }
}

private fun Script.constellationQuiz() {
    val at = evening(emptyList())
    val wellKnown = room.objects.catalog.constellations.filter { it.rank == 1 }.map { SkyObject.ConstellationObj(it.abbr) }
    quiz(wellKnown.filter { heightOf(it, at) > 20 }, at) { constellation ->
        val name = name(constellation)
        // The first sentence of its story, which usually has the name in it.
        val story = room.objects.catalog.constellation(constellation.abbr)!!.about.lineSequence().first()
            .substringBefore(". ").removeSuffix(".") + "."
        if (name in story) story else "$name. $story"
    }
}

/** Asks for some of [things]: to find one by its name, then to name the next one, and so on. [about]: what to say about it. */
private fun <T : SkyObject> Script.quiz(things: List<T>, at: Long, about: (T) -> String) {
    onlyIf(things.size >= 4)
    things.shuffled(room.random).take(QUESTIONS).forEachIndexed { i, thing ->
        val finding = i % 2 == 0
        // When it has to be found, it isn't simply in the middle: that's between it and another one.
        val beside = things.filter { it != thing && angleBetween(directionOf(it, at), directionOf(thing, at)) < 50 * DEG }
        val scene = view(if (finding && beside.isNotEmpty()) listOf(thing, beside.random(room.random)) else listOf(thing), at)
        val wide = Scene(scene.epochMs, scene.lookAt, if (finding) scene.fovDeg!!.coerceAtLeast(75.0) else 60.0)
        if (finding) step("Find ${name(thing)}.", tap(thing), about(thing), wide, Show.SHAPES, Show.PICTURES)
        else {
            val others = things.filter { it != thing }.shuffled(room.random).take(3).map(::name)
            val question = choose(name(thing), *others.toTypedArray())
            step("What's this?", question, about(thing), wide, Show.SHAPES, Show.PICTURES, marks = listOf(thing))
        }
    }
    ending = "Play again for different ones."
}

// ---- What the sliders say ----

private fun hours(step: Double): String = step.roundToInt().let { if (it == 1) "1 hour" else "$it hours" }
private fun nights(step: Double): String = step.roundToInt().let { if (it == 1) "1 night" else "$it nights" }
