/*
 * The close-up: one star, planet or the Moon filling the screen, as if you'd flown there.
 *
 * It's laid out like the object card on the sky (same header, same picture, same facts), so
 * it feels like that card opened up rather than a different app. Drag to go round, pinch to
 * come closer, double-tap to go back to the starting view.
 */
package io.github.lionblaze55.zenith.ui

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLSurfaceView
import android.util.Log
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.closeup.CloseUpFacts
import io.github.lionblaze55.zenith.closeup.CloseUpFactsBuilder
import io.github.lionblaze55.zenith.closeup.CloseUpRenderer
import io.github.lionblaze55.zenith.closeup.CloseUpSubject
import io.github.lionblaze55.zenith.closeup.StarPhysics
import io.github.lionblaze55.zenith.render.SkyObject
import io.github.lionblaze55.zenith.render.StarColour
import io.github.lionblaze55.zenith.sky.AndroidGl
import io.github.lionblaze55.zenith.sky.AndroidSkyPlatform
import io.github.lionblaze55.zenith.sky.SkyController
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.max
import kotlin.math.min

/** What to show for the current selection, worked out from the sky at the time shown. */
fun closeUpSubject(sky: SkyController): Pair<CloseUpSubject, CloseUpFacts>? {
    val jd = Time.jdUt(sky.skyTime())
    val obs = sky.observer()
    return when (val obj = sky.selection) {
        is SkyObject.Star -> {
            val i = obj.index
            val phys = sky.objects.starPhysics(i)
            val name = sky.objects.starName(i)
            CloseUpSubject.Star(name, phys, -sky.catalog.stars.dir(i)) to
                CloseUpFactsBuilder.forStar(name, phys, sky.catalog.starInfo[i].distancePc)
        }
        is SkyObject.Planet -> {
            val st = Ephemeris.of(obj.body, jd, obs)
            val sun = Ephemeris.of(Body.SUN, jd, obs)
            val toSun = if (obj.body == Body.SUN) -st.dir else (sun.dir * sun.distance - st.dir * st.distance).normalized()
            CloseUpSubject.Planet(obj.body, -st.dir, toSun, st.primeMeridian) to CloseUpFactsBuilder.forBody(obj.body, st.distance)
        }
        else -> null
    }
}

@Composable
fun CloseUpScreen(
    subject: Pair<CloseUpSubject, CloseUpFacts>, sky: SkyController, night: Boolean, onClose: () -> Unit,
    /** A pre-rendered picture to show instead of the live view (screenshot tests, which have no GPU). */
    still: ImageBitmap? = null,
) {
    val (target, facts) = subject
    val p = LocalPalette.current
    BackHandler(onBack = onClose)
    var view by remember { mutableStateOf<CloseUpView?>(null) }
    // The card fades in once the fly-in has mostly happened.
    val cardAlpha = remember { Animatable(if (still != null) 1f else 0f) }
    LaunchedEffect(Unit) { cardAlpha.animateTo(1f, tween(500, delayMillis = (CloseUpRenderer.INTRO_SECONDS * 450).toInt())) }
    val doubleTapMs = LocalViewConfiguration.current.doubleTapTimeoutMillis

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        if (still != null) Image(still, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else AndroidView(
            factory = { ctx -> CloseUpView(ctx, target).also { view = it; it.night(night) } },
            modifier = Modifier.fillMaxSize().pointerInput(Unit) {
                var lastTap = 0L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val v = view
                    v?.touching(true)
                    var moved = false
                    do {
                        val e = awaitPointerEvent()
                        val zoom = e.calculateZoom()
                        val pan = e.calculatePan()
                        if (zoom != 1f) { v?.zoom(zoom); moved = true }
                        if (pan.getDistance() > 0.5f) { v?.orbit(pan.x, pan.y); moved = true }
                        e.changes.forEach { if (it.positionChanged()) it.consume() }
                    } while (e.changes.any { it.pressed })
                    v?.touching(false)
                    if (!moved) {
                        if (down.uptimeMillis - lastTap < doubleTapMs) { v?.reset(); lastTap = 0L } else lastTap = down.uptimeMillis
                    }
                }
            },
        )
        LaunchedEffect(night) { view?.night(night) }

        // Back, like the other full-screen pages.
        Row(Modifier.statusBarsPadding().padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back to the sky", size = 44.dp, onClick = onClose)
            Spacer(Modifier.width(10.dp))
            Pill("Close-up", modifier = Modifier.alpha(0.92f))
        }

        Glass(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 10.dp)
                .widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).alpha(cardAlpha.value),
            RoundedCornerShape(30.dp), strong = true,
        ) {
            Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 16.dp)) {
                // The same header as the object card on the sky.
                Row(verticalAlignment = Alignment.CenterVertically) {
                    when (target) {
                        is CloseUpSubject.Star -> StarPicture(target.physics.temperature, 46.dp)
                        is CloseUpSubject.Planet -> BodyPicture(target.body, 46.dp)
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(facts.title, style = MaterialTheme.typography.headlineSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(facts.kind, style = MaterialTheme.typography.bodyMedium, color = p.textDim, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                Spacer(Modifier.height(14.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    facts.numbers.forEach { (k, v) -> Fact(k, v) }
                }
                Spacer(Modifier.height(14.dp))
                SizeScale(target, facts)
                Spacer(Modifier.height(10.dp))
                Text(facts.source, style = MaterialTheme.typography.bodySmall, color = p.textFaint)
            }
        }
    }
}

/**
 * The subject next to the Sun (for stars) or the Earth (for planets), to scale. When one is
 * far bigger, only an arc of its edge fits and the small one sits beside it as a dot.
 */
@Composable
private fun SizeScale(target: CloseUpSubject, facts: CloseUpFacts) {
    val p = LocalPalette.current
    val subjectColour = when (target) {
        is CloseUpSubject.Star -> Color(StarColour.argb(target.physics.temperature))
        is CloseUpSubject.Planet -> if (target.body == Body.SUN) Color(StarColour.argb(StarPhysics.SUN_TEMPERATURE)) else bodyColour(target.body)
    }
    val refColour = if (facts.referenceName == "the Sun") Color(StarColour.argb(StarPhysics.SUN_TEMPERATURE)) else Color(0xFF5C8FD6)
    Column {
        Text(
            if (facts.sizeRatio in 0.95..1.05) "About the size of ${facts.referenceName}"
            else "${CloseUpFactsBuilder.times(facts.sizeRatio)} the size of ${facts.referenceName}",
            style = MaterialTheme.typography.labelSmall, color = p.textDim,
        )
        Spacer(Modifier.height(6.dp))
        Canvas(Modifier.fillMaxWidth().height(46.dp).clipToBounds()) {
            val h = size.height
            val cy = h / 2
            val big = max(facts.sizeRatio, 1.0)
            val small = min(facts.sizeRatio, 1.0)
            val bigColour = if (facts.sizeRatio >= 1) subjectColour else refColour
            val smallColour = if (facts.sizeRatio >= 1) refColour else subjectColour
            val smallR = max(h / 2 * (small / big).toFloat() * 0.95f, 1.5f)
            val bigR = h / 2 * 0.95f
            if (small / big > 0.02) {
                // Both fit: two discs side by side.
                drawCircle(Brush.radialGradient(listOf(bigColour, bigColour.copy(alpha = 0.75f)), Offset(bigR, cy), bigR), bigR, Offset(bigR, cy))
                drawCircle(smallColour, smallR, Offset(bigR * 2 + 12.dp.toPx() + smallR, cy))
            } else {
                // The small one is a dot; only the curved edge of the big one fits, glowing
                // inwards and fading off to the right.
                val px = 4.dp.toPx()
                val r = (px * big / small).toFloat()
                val edgeX = size.width * 0.18f
                val centre = Offset(edgeX + r, cy)
                drawCircle(
                    Brush.horizontalGradient(
                        0f to bigColour, 0.35f to bigColour.copy(alpha = 0.45f), 1f to Color.Transparent,
                        startX = edgeX, endX = size.width,
                    ),
                    r, centre,
                )
                drawCircle(bigColour, r, centre, style = Stroke(1.5.dp.toPx()))
                drawCircle(smallColour, px, Offset(edgeX - 16.dp.toPx(), cy))
            }
        }
    }
}

/** The colour a planet's dot has in the sky. */
private fun bodyColour(b: Body): Color {
    val c = io.github.lionblaze55.zenith.render.SkyRenderer.PLANET_TINT[b] ?: floatArrayOf(0.8f, 0.8f, 0.8f)
    return if (b == Body.MOON) Color(0xFFC9C9C4) else Color(c[0], c[1], c[2])
}

/** The GL view for one close-up. Draws continuously while shown (the surface slowly turns). */
@SuppressLint("ViewConstructor")
class CloseUpView(context: Context, subject: CloseUpSubject) : GLSurfaceView(context) {
    private val r = CloseUpRenderer(AndroidGl(), AndroidSkyPlatform(context.assets), subject)
    private var last = 0L
    private val start = System.nanoTime()
    private var ok = false

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 8, 0, 0)
        // The close-up is drawn per pixel; render a little below full resolution on very
        // dense screens, where it can't be told apart, to keep it smooth.
        val dm = resources.displayMetrics
        val scale = if (dm.density > 2.6f) 0.75f else 1f
        if (scale < 1f) holder.setFixedSize((dm.widthPixels * scale).toInt(), (dm.heightPixels * scale).toInt())
        setRenderer(object : Renderer {
            override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
                ok = runCatching { r.init() }.onFailure { Log.e("Zenith", "close-up init failed", it) }.isSuccess
            }
            override fun onSurfaceChanged(gl: GL10?, width: Int, height: Int) = r.resize(width, height)
            override fun onDrawFrame(gl: GL10?) {
                if (!ok) return
                val now = System.nanoTime()
                val dt = if (last == 0L) 0.0 else min((now - last) / 1e9, 0.1)
                last = now
                r.draw((now - start) / 1e9, dt)
            }
        })
        renderMode = RENDERMODE_CONTINUOUSLY
    }

    fun touching(on: Boolean) = queueEvent { r.touching = on }
    fun orbit(dx: Float, dy: Float) = queueEvent { r.orbit(dx, dy) }
    fun zoom(f: Float) = queueEvent { r.zoom(f) }
    fun reset() = queueEvent { r.goHome() }
    fun night(on: Boolean) = queueEvent { r.nightMode = on }

}
