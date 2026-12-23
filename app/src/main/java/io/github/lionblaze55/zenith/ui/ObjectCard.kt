/*
 * The card for the selected object: name and kind, when it rises and sets, where it is now,
 * and (tap "Details") everything else, including the story of each constellation.
 */
package io.github.lionblaze55.zenith.ui

import android.graphics.BitmapFactory
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.objects.ObjectInfo
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.objects.StarPhysics
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.render.StarColour
import io.github.lionblaze55.zenith.sky.SkyController
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun ObjectCard(sky: SkyController, onClose: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val obj = sky.selection ?: return
    val info = sky.info
    var expanded by remember(obj) { mutableStateOf(false) }
    Glass(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).animateContentSize(), RoundedCornerShape(30.dp),
        strong = true,
    ) {
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                ObjectIcon(obj, info, 46.dp, (obj as? SkyObject.Star)?.let { sky.objects.starPhysics(it.index).temperature })
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        info?.title ?: sky.objects.name(obj), style = MaterialTheme.typography.headlineSmall, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        info?.subtitle ?: " ", style = MaterialTheme.typography.bodyMedium, color = p.textDim, maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                RoundButton(Icons.Rounded.Close, "Close", size = 44.dp, onClick = onClose)
            }
            Spacer(Modifier.height(14.dp))

            // Rise, highest, set, and where it is now.
            val rs = info?.riseSet
            Row(Modifier.fillMaxWidth().padding(end = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                when {
                    rs == null -> Fact("Rises", "…")
                    rs.alwaysUp == true -> Fact("Visibility", "Up all day and night")
                    rs.alwaysUp == false -> Fact("Visibility", "Doesn't rise today")
                    else -> {
                        // Tap a time to see the sky then.
                        TimeFact("Rises", rs.rise, Format.timeJd(ctx, rs.rise), sky)
                        TimeFact(
                            "Highest", rs.transit,
                            rs.transit?.let { "${Format.timeJd(ctx, it)} · ${Format.degrees(rs.transitAlt ?: 0.0)}" } ?: "—", sky,
                        )
                        TimeFact("Sets", rs.set, Format.timeJd(ctx, rs.set), sky)
                    }
                }
            }
            val now = remember(sky.readout.epochMs / 30_000, obj, info) { sky.horizonOf(obj) }
            if (now != null) {
                val alt = Math.toDegrees(kotlin.math.asin(now.z.coerceIn(-1.0, 1.0)))
                val az = (Math.toDegrees(kotlin.math.atan2(now.x, now.y)) + 360) % 360
                Spacer(Modifier.height(10.dp))
                Text(
                    if (alt >= 0) "Now ${Format.degrees(alt)} up in the ${SkyObjects.compass(az)}"
                    else "Now below the horizon, ${Format.degrees(-alt)} down in the ${SkyObjects.compass(az)}",
                    style = MaterialTheme.typography.bodyMedium, color = if (alt >= 0) p.good else p.textDim,
                )
                // While pointing, say which way to turn (the arrow on the sky shows it too).
                if (sky.pointing) Text(remember(sky.readout) { sky.guidance() } ?: "It's in view",
                    style = MaterialTheme.typography.titleSmall,
                    color = p.accent, modifier = Modifier.padding(top = 6.dp))
            }

            if (expanded && info != null) {
                Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(top = 12.dp, end = 6.dp)) {
                    info.facts.chunked(2).forEach { row ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                            row.forEach { (k, v) -> Fact(k, v, Modifier.weight(1f)) }
                            if (row.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                    if (info.about.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Text(info.about, style = MaterialTheme.typography.bodyMedium, color = p.text.copy(alpha = 0.88f))
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                if (sky.pointing) {
                    CardButton(Icons.Rounded.CenterFocusStrong, "Take me there") { sky.flyToSelection() }
                } else {
                    // Follow keeps it centred as the sky turns; tap again to let go.
                    CardButton(Icons.Rounded.GpsFixed, if (sky.camera.following) "Following" else "Follow", active = sky.camera.following) {
                        if (sky.camera.following) sky.camera.letGo() else sky.goTo(obj, SkyController.Arrive.SAME_ZOOM)
                    }
                    CardButton(Icons.Rounded.ZoomIn, if (obj is SkyObject.ConstellationObj) "Frame" else "Zoom") {
                        sky.goTo(obj, SkyController.Arrive.ZOOMED)
                    }
                }
                // Down below the horizon: offer the time it's best seen.
                val best = info?.riseSet?.takeIf { it.alwaysUp != false && (it.transitAlt ?: -1.0) > 0 }?.transit
                if (best != null && now != null && now.z < 0) CardButton(Icons.Rounded.Schedule, "See it up") {
                    sky.showSelectionAt(Time.epochMs(best))
                }
                Spacer(Modifier.weight(1f))
                RoundButton(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    if (expanded) "Fewer details" else "More details", size = 44.dp,
                ) { expanded = !expanded }
            }
        }
    }
}

/** A [Fact] whose value is a time you can tap to move the sky there. */
@Composable
private fun TimeFact(label: String, jd: Double?, value: String, sky: SkyController) {
    Fact(label, value, if (jd == null) Modifier else Modifier.clip(RoundedCornerShape(8.dp))
        .clickable(onClickLabel = "See the sky then") { sky.showSelectionAt(Time.epochMs(jd)) }.padding(vertical = 4.dp))
}

@Composable
private fun CardButton(icon: ImageVector, label: String, quiet: Boolean = false, active: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.clip(CircleShape)
            .background(when { active -> p.accent; quiet -> Color.Transparent; else -> p.chip })
            .border(1.dp, when { active -> p.accent; quiet -> Color.Transparent; else -> p.stroke }, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = when { active -> p.onAccent; quiet -> p.textDim; else -> p.accent }, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = when { active -> p.onAccent; quiet -> p.textDim; else -> p.text })
    }
}

/** A small picture for an object: the real surface of planets and the Moon (with its phase), or a symbol. */
@Composable
fun ObjectIcon(obj: SkyObject, info: ObjectInfo?, size: Dp, kelvin: Double? = null, moonPhase: Pair<Double, Double>? = null) {
    val p = LocalPalette.current
    when (obj) {
        is SkyObject.Planet -> {
            val phase = info?.moonPhase ?: moonPhase
            BodyPicture(obj.body, size, phase?.first ?: 1.0, phase?.second ?: 180.0)
        }
        is SkyObject.Star -> StarPicture(info?.kelvin ?: kelvin ?: 5800.0, size)
        else -> {
            val icon = when (obj) {
                is SkyObject.Star -> Icons.Rounded.AutoAwesome
                is SkyObject.DeepSkyObj -> Icons.Rounded.Grain
                else -> Icons.Rounded.Hub
            }
            Box(Modifier.size(size).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) {
                Icon(icon, null, tint = p.accent, modifier = Modifier.size(size * 0.5f))
            }
        }
    }
}

private val textureCache = HashMap<String, ImageBitmap>()

@Composable
private fun texture(name: String): ImageBitmap? {
    val ctx = LocalContext.current
    return remember(name) {
        textureCache.getOrPut(name) {
            ctx.assets.open("textures/$name.webp").use { BitmapFactory.decodeStream(it) }.asImageBitmap()
        }
    }
}

/**
 * A planet, the Sun or the Moon as a small lit globe. For the Moon, [lit] (0..1) and
 * [elongation] (degrees from the Sun, < 180 waxing) shade its phase.
 */
@Composable
fun BodyPicture(body: Body, size: Dp, lit: Double = 1.0, elongation: Double = 180.0) {
    if (body == Body.SUN) { StarPicture(StarPhysics.SUN_TEMPERATURE, size); return }
    val tex = texture(body.texture)
    val night = LocalPalette.current === NightPalette
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2 * (if (body == Body.SATURN) 0.62f else 0.92f)
        val c = center
        if (body == Body.SATURN) ring(c, r, front = false)
        val disc = Path().apply { addOval(Rect(c, r)) }
        clipPath(disc) {
            if (tex != null) {
                // The middle half of the map is the hemisphere facing us.
                drawImage(tex, IntOffset(tex.width / 4, 0), IntSize(tex.width / 2, tex.height),
                    IntOffset((c.x - r).toInt(), (c.y - r).toInt()), IntSize((2 * r).toInt(), (2 * r).toInt()))
            } else {
                drawCircle(Brush.radialGradient(listOf(Color(0xFFFFFBEF), Color(0xFFFFD98A)), c, r), r, c)
            }
            // Gentle shading towards the limb.
            drawCircle(Brush.radialGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.45f)), c, r), r, c)
            if (body == Body.MOON) drawPath(unlit(c, r, lit, elongation), Color(0xF0060810))
        }
        if (body == Body.SATURN) ring(c, r, front = true)
        if (night) drawCircle(Color(0x99FF2200), r * 1.6f, c, blendMode = BlendMode.Multiply)
    }
}

/**
 * A star as a small glowing disc, in the same colour scale as its dot in the sky and its
 * card: a hot white centre fading to the star's colour, a darker rim and a soft glow.
 */
@Composable
fun StarPicture(kelvin: Double, size: Dp) {
    val night = LocalPalette.current === NightPalette
    val c = StarColour.of(kelvin)
    val col = Color(c[0], c[1], c[2])
    val core = Color(0.5f + 0.5f * c[0], 0.5f + 0.5f * c[1], 0.5f + 0.5f * c[2])
    val rim = Color(c[0] * 0.62f, c[1] * 0.5f, c[2] * 0.45f)
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2 * 0.56f
        val ctr = center
        drawCircle(
            Brush.radialGradient(listOf(col.copy(alpha = 0.55f), col.copy(alpha = 0.16f), Color.Transparent), ctr, r * 1.78f),
            r * 1.78f, ctr,
        )
        drawCircle(Brush.radialGradient(0f to core, 0.55f to col, 1f to rim, center = ctr, radius = r), r, ctr)
        if (night) drawCircle(Color(0x99FF2200), r * 1.8f, ctr, blendMode = BlendMode.Multiply)
    }
}

private fun DrawScope.ring(c: Offset, r: Float, front: Boolean) {
    val w = r * 2.25f; val h = r * 0.62f
    val col = Color(0xFFD8C7A0).copy(alpha = 0.85f)
    val stroke = Stroke(width = r * 0.22f)
    if (front) {
        // Only the lower half of the ring passes in front of the globe.
        clipPath(Path().apply { addRect(Rect(Offset(c.x - w, c.y), Size(w * 2, h * 2))) }) {
            drawOval(col, Offset(c.x - w, c.y - h), Size(w * 2, h * 2), style = stroke)
        }
    } else drawOval(col, Offset(c.x - w, c.y - h), Size(w * 2, h * 2), style = stroke)
}

/** The dark part of the Moon's disc. Waxing Moons are lit on the right (as seen from the north). */
private fun unlit(c: Offset, r: Float, lit: Double, elongation: Double): Path {
    val waxing = elongation < 180
    val e = (1 - 2 * lit).toFloat() * (if (waxing) 1f else -1f)
    val side = if (waxing) -1f else 1f
    return Path().apply {
        moveTo(c.x, c.y - r)
        val steps = 40
        // Limb on the dark side, top to bottom.
        for (i in 0..steps) {
            val t = PI * i / steps
            lineTo(c.x + side * r * sin(t).toFloat(), c.y - r * cos(t).toFloat())
        }
        // Terminator, bottom to top.
        for (i in steps downTo 0) {
            val t = PI * i / steps
            lineTo(c.x + e * r * sin(t).toFloat(), c.y - r * cos(t).toFloat())
        }
        close()
    }
}
