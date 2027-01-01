/*
 * The Learn page: the lessons under their headings, with a small picture of each, when its sky is
 * from, and which ones you've done. The lessons are in :sky's learn/Lessons.kt.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.TouchApp
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Vec3
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.learn.LESSONS
import io.github.lionblaze55.zenith.learn.Lesson
import io.github.lionblaze55.zenith.learn.Lesson.Picture
import io.github.lionblaze55.zenith.learn.writeFor
import io.github.lionblaze55.zenith.sky.SkyController
import kotlin.math.abs
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** What's known about a lesson here and now. */
private sealed interface Chance {
    /** Its sky is from [at], Unix milliseconds; null if that's now or makes no difference. */
    class Possible(val at: Long?) : Chance
    data object Never : Chance
}

@Composable
fun LearnPage(sky: SkyController, store: SettingsStore, onClose: () -> Unit, onStart: (Lesson) -> Unit) {
    // Finding a good evening for each takes a moment, so they're filled in one by one.
    val chances by produceState(emptyMap<String, Chance>()) {
        val room = sky.classroom()
        for (lesson in LESSONS) {
            val chance = withContext(Dispatchers.Default) { lesson.writeFor(room)?.let { Chance.Possible(it.startsAt) } ?: Chance.Never }
            value = value + (lesson.id to chance)
        }
    }
    val done = store.value.lessons
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Learn", "Short lessons you do on the sky itself", onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
            Column(Modifier.widthIn(max = 560.dp)) {
                for (group in Lesson.Group.entries) {
                    SectionLabel(group.title)
                    // What can't be seen from here goes last.
                    val lessons = LESSONS.filter { it.group == group }.sortedBy { chances[it.id] == Chance.Never }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        for (lesson in lessons) LessonRow(
                            sky.catalog, lesson, chances[lesson.id], done[lesson.id], now = sky.clock.realNow(),
                        ) { onStart(lesson) }
                    }
                }
                Spacer(Modifier.navigationBarsPadding().height(32.dp))
            }
        }
    }
}

/** [points]: null if it hasn't been finished yet. */
@Composable
private fun LessonRow(catalog: SkyCatalog, lesson: Lesson, chance: Chance?, points: Int?, now: Long, onClick: () -> Unit) {
    val p = LocalPalette.current
    val possible = chance != Chance.Never
    Row(
        Modifier.fillMaxWidth().alpha(if (possible) 1f else 0.5f).clip(RoundedCornerShape(20.dp)).background(p.chip)
            .clickable(enabled = possible, onClick = onClick).padding(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LessonPicture(catalog, lesson.picture)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(lesson.title, style = MaterialTheme.typography.titleMedium, color = p.text)
            Text(lesson.summary, style = MaterialTheme.typography.bodySmall, color = p.textDim)
            val note = when {
                chance == Chance.Never -> "Never high enough where you are"
                lesson.scored && points != null -> "Your best: $points points"
                chance is Chance.Possible && chance.at != null && lesson.group == Lesson.Group.SKY -> skyOf(chance.at, now)
                else -> null
            }
            if (note != null) {
                Text(note, style = MaterialTheme.typography.bodySmall, color = p.accent, modifier = Modifier.padding(top = 2.dp))
            }
        }
        if (points != null) {
            Spacer(Modifier.width(10.dp))
            Box(Modifier.size(24.dp).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) {
                Icon(Icons.Rounded.Check, "Done", tint = p.accent, modifier = Modifier.size(16.dp))
            }
        }
    }
}

/** "Tonight's sky, 9:40 PM" or "The sky of Sat, May 8". [now]: the real time. Both in Unix milliseconds. */
@Composable
private fun skyOf(epochMs: Long, now: Long): String =
    if (epochMs - now < 20 * 3_600_000L) "Tonight's sky, ${Format.time(LocalContext.current, epochMs)}"
    else "The sky of ${Format.dayShort(epochMs)}"

@Composable
private fun LessonPicture(catalog: SkyCatalog, picture: Picture) {
    val p = LocalPalette.current
    Box(Modifier.size(56.dp).clip(RoundedCornerShape(16.dp)).background(p.page), contentAlignment = Alignment.Center) {
        when (picture) {
            is Picture.Hand -> Icon(Icons.Rounded.TouchApp, null, tint = p.accent, modifier = Modifier.size(28.dp))
            is Picture.Clock -> Icon(Icons.Rounded.Schedule, null, tint = p.accent, modifier = Modifier.size(28.dp))
            is Picture.Globe -> BodyPicture(picture.body, 40.dp)
            is Picture.Figure -> StarFigure(remember(picture) { figure(catalog, picture.abbr) })
            is Picture.Stars -> StarFigure(
                remember(picture) { picture.lines.map { line -> line.map { name -> starCalled(catalog, name) } } },
            )
        }
    }
}

/** A constellation's stick figure, as lines of J2000 directions. */
private fun figure(catalog: SkyCatalog, abbr: String): List<List<Vec3>> =
    catalog.constellation(abbr)?.lines.orEmpty().map { line ->
        line.toList().chunked(3) { (x, y, z) -> Vec3(x.toDouble(), y.toDouble(), z.toDouble()) }
    }

private fun starCalled(catalog: SkyCatalog, name: String): Vec3 = catalog.stars.dir(catalog.namedStars.first { it.second == name }.first)

/** Stars and the lines between them, north up, filling the space there is. */
@Composable
private fun StarFigure(lines: List<List<Vec3>>) {
    val p = LocalPalette.current
    val points = remember(lines) {
        val middle = lines.flatten().reduce { a, b -> a + b }.normalized()
        // Flat coordinates around the middle: east is left on the sky, and y goes down on a screen.
        val east = (Vec3(0.0, 0.0, 1.0) cross middle).normalized()
        val north = middle cross east
        fun flat(d: Vec3) = (d dot middle).let { Offset((-(d dot east) / it).toFloat(), (-(d dot north) / it).toFloat()) }
        val flat = lines.map { line -> line.map(::flat) }
        val all = flat.flatten()
        val centre = Offset((all.minOf { it.x } + all.maxOf { it.x }) / 2, (all.minOf { it.y } + all.maxOf { it.y }) / 2)
        val reach = all.maxOf { max(abs(it.x - centre.x), abs(it.y - centre.y)) }
        flat.map { line -> line.map { (it - centre) / reach } }
    }
    Canvas(Modifier.size(38.dp)) {
        fun place(at: Offset) = center + at * (size.minDimension / 2)
        for (line in points) for ((a, b) in line.zipWithNext()) drawLine(p.accent.copy(alpha = 0.45f), place(a), place(b), 1.2.dp.toPx())
        for (star in points.flatten().distinct()) drawCircle(p.text, 1.8.dp.toPx(), place(star))
    }
}
