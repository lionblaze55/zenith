/*
 * The small pictures of objects on cards, in search results and on the Tonight page. Drawn with
 * Compose, not with the sky renderer, from the same surface maps and star colours.
 */
package io.github.lionblaze55.zenith.ui

import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Grain
import androidx.compose.material.icons.rounded.Hub
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.objects.StarPhysics
import io.github.lionblaze55.zenith.render.StarColour
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * A small picture for an object: the real surface of planets and the Moon, a star in its own colour,
 * or a symbol.
 *
 * @param kelvin a star's temperature, for its colour
 * @param moonPhase the Moon's lit fraction and elongation; full if null
 */
@Composable
fun ObjectIcon(obj: SkyObject, size: Dp, kelvin: Double? = null, moonPhase: Pair<Double, Double>? = null) {
    when (obj) {
        is SkyObject.Planet -> BodyPicture(obj.body, size, moonPhase?.first ?: 1.0, moonPhase?.second ?: 180.0)
        is SkyObject.Star -> StarPicture(kelvin ?: StarPhysics.SUN_TEMPERATURE, size)
        is SkyObject.DeepSkyObj -> Symbol(Icons.Rounded.Grain, size)
        is SkyObject.ConstellationObj -> Symbol(Icons.Rounded.Hub, size)
    }
}

@Composable
private fun Symbol(icon: ImageVector, size: Dp) {
    val p = LocalPalette.current
    Box(Modifier.size(size).clip(CircleShape).background(p.accentSoft), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = p.accent, modifier = Modifier.size(size * 0.5f))
    }
}

/** Surface maps read so far. They're small ones, so they stay. */
private val textureCache = HashMap<String, ImageBitmap>()

/** A surface map from assets/textures/. */
@Composable
private fun texture(name: String): ImageBitmap {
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
    if (body == Body.SUN) {
        StarPicture(StarPhysics.SUN_TEMPERATURE, size)
        return
    }
    val map = texture(body.texture)
    val night = LocalPalette.current === NightPalette
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2 * (if (body == Body.SATURN) 0.62f else 0.92f)
        val c = center
        if (body == Body.SATURN) ring(c, r, front = false)
        val disc = Path().apply { addOval(Rect(c, r)) }
        clipPath(disc) {
            // The middle half of the map is the hemisphere facing us.
            drawImage(
                map, srcOffset = IntOffset(map.width / 4, 0), srcSize = IntSize(map.width / 2, map.height),
                dstOffset = IntOffset((c.x - r).toInt(), (c.y - r).toInt()), dstSize = IntSize((2 * r).toInt(), (2 * r).toInt()),
            )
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
    val (red, green, blue) = StarColour.of(kelvin)
    val colour = Color(red, green, blue)
    val core = Color(0.5f + 0.5f * red, 0.5f + 0.5f * green, 0.5f + 0.5f * blue)
    val rim = Color(red * 0.62f, green * 0.5f, blue * 0.45f)
    Canvas(Modifier.size(size)) {
        val r = this.size.minDimension / 2 * 0.56f
        val glow = listOf(colour.copy(alpha = 0.55f), colour.copy(alpha = 0.16f), Color.Transparent)
        drawCircle(Brush.radialGradient(glow, center, r * 1.78f), r * 1.78f)
        drawCircle(Brush.radialGradient(0f to core, 0.55f to colour, 1f to rim, center = center, radius = r), r)
        if (night) drawCircle(Color(0x99FF2200), r * 1.8f, blendMode = BlendMode.Multiply)
    }
}

/** Saturn's ring: all of it (to go behind the globe), or only the lower half, which passes in front. */
private fun DrawScope.ring(c: Offset, r: Float, front: Boolean) {
    val w = r * 2.25f
    val h = r * 0.62f
    fun draw() = drawOval(
        Color(0xFFD8C7A0).copy(alpha = 0.85f), Offset(c.x - w, c.y - h), Size(w * 2, h * 2), style = Stroke(width = r * 0.22f),
    )
    if (!front) draw() else clipPath(Path().apply { addRect(Rect(Offset(c.x - w, c.y), Size(w * 2, h * 2))) }) { draw() }
}

/** The dark part of the Moon's disc. Waxing Moons are lit on the right (as seen from the north). */
private fun unlit(c: Offset, r: Float, lit: Double, elongation: Double): Path {
    // The dark part lies between two curves from the top of the disc to the bottom: its edge on the
    // dark side, and the line where day turns to night, which is half an ellipse. Each is given by
    // how far sideways it bulges, in radii.
    val waxing = elongation < 180
    val edge = if (waxing) -1f else 1f
    val nightfall = (1 - 2 * lit).toFloat() * (if (waxing) 1f else -1f)
    fun pointOn(bulge: Float, angle: Double) = Offset(c.x + bulge * r * sin(angle).toFloat(), c.y - r * cos(angle).toFloat())
    return Path().apply {
        moveTo(c.x, c.y - r)
        val steps = 40
        for (i in 0..steps) pointOn(edge, PI * i / steps).let { lineTo(it.x, it.y) }               // down the edge
        for (i in steps downTo 0) pointOn(nightfall, PI * i / steps).let { lineTo(it.x, it.y) }     // and back up
        close()
    }
}
