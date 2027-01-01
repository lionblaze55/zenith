/*
 * The controls that float over the sky: the top bar, the ring for pointing, the round buttons, the
 * line-up instructions and the bottom bar.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomInMap
import androidx.compose.material.icons.rounded.ZoomOutMap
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.min
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.learn.AppButton
import io.github.lionblaze55.zenith.objects.FactText
import io.github.lionblaze55.zenith.sky.Readout
import io.github.lionblaze55.zenith.sky.SkyController
import kotlin.math.abs

/**
 * Your location, where you're looking, the sky's time when it isn't now, and any notices. During a
 * lesson about the app, [modifier] leaves room for its card, and the card takes the place of the first two.
 */
@Composable
fun TopBar(
    sky: SkyController, location: PhoneLocation, timeOpen: Boolean, onPlace: () -> Unit, onTime: () -> Unit, onChange: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
        if (sky.lesson == null) Row(
            Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically,
        ) {
            val place = when {
                location.searching -> "Locating…"
                location.guessed -> "${location.place.name}?"
                else -> location.place.name.ifEmpty { "Choose location" }
            }
            Pill(place, Icons.Rounded.LocationOn, Modifier.weight(1f, fill = false), onClick = onPlace)
            Spacer(Modifier.width(10.dp))
            Heading(sky.readout)
        }
        // (The time panel has the same controls, and would be in the way of these.)
        Notice(!sky.clock.isLive && !timeOpen, Modifier) { TimeControls(sky, onTime, onChange) }
        val centred = Modifier.align(Alignment.CenterHorizontally)
        Notice(sky.camera.following && sky.selection != null, centred) {
            Pill(
                "Following ${sky.selection?.let { sky.objects.name(it) } ?: ""}  ✕", Icons.Rounded.GpsFixed, accent = true,
                onClick = { sky.camera.letGo() },
            )
        }
        var dismissed by remember { mutableStateOf(false) }
        Notice(sky.readout.compassOff && !dismissed && !sky.aligning, centred) {
            Pill("Compass is off: wave the phone in a figure 8  ✕", Icons.Rounded.Explore, accent = true, onClick = { dismissed = true })
        }
    }
}

/** Something at the top that comes and goes. */
@Composable
private fun Notice(visible: Boolean, modifier: Modifier, content: @Composable () -> Unit) =
    AnimatedVisibility(
        visible, modifier, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f),
    ) {
        Box(Modifier.padding(top = 8.dp)) { content() }
    }

/** Compass direction and height of the middle of the screen. */
@Composable
private fun Heading(r: Readout) {
    val p = LocalPalette.current
    Glass(shape = CircleShape) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(
                FactText.compass(r.heading), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                color = p.text,
            )
            Spacer(Modifier.width(6.dp))
            Text("${Format.degrees(r.heading)} · ${Format.degrees(abs(r.altitude))}${if (r.altitude < -0.5) "↓" else "↑"}",
                style = MaterialTheme.typography.labelMedium, color = p.textDim)
        }
    }
}

/** The date and time shown, pause for a running time-lapse, and the way back to now. */
@Composable
private fun TimeControls(sky: SkyController, onTime: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    val t = sky.readout.epochMs
    val year = Format.year(t).takeIf { it != Format.year(sky.clock.realNow()) }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Pill(listOfNotNull(Format.dayShort(t), Format.time(ctx, t), year).joinToString(" · "), Icons.Rounded.Schedule,
            Modifier.weight(1f, fill = false), accent = true, onClick = onTime)
        if (sky.clock.rate != 1.0) {
            val stopped = sky.clock.rate == 0.0
            RoundButton(
                if (stopped) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (stopped) "Run time" else "Stop time",
                size = 42.dp,
            ) {
                sky.clock.runAt(if (stopped) 1.0 else 0.0)
                onChange()
            }
        }
        Pill("Now", modifier = Modifier.glows(sky, AppButton.NOW), onClick = {
            sky.clock.goLive()
            onChange()
        })
    }
}

/** While pointing: a ring in the middle of the screen, and the name of what's in it. */
@Composable
fun PointingRing(sky: SkyController, modifier: Modifier) {
    val p = LocalPalette.current
    AnimatedVisibility(sky.pointing, modifier, enter = fadeIn(), exit = fadeOut()) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(64.dp)) {
                drawCircle(p.text.copy(alpha = 0.55f), radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(1.4.dp.toPx()))
            }
            val c = sky.readout.centre
            if (c != null && sky.selection == null && !sky.aligning) {
                Column(Modifier.padding(top = 128.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Pill(c.name, onClick = { sky.select(c.obj) })
                    Spacer(Modifier.height(4.dp))
                    Text(c.kind, style = MaterialTheme.typography.labelMedium, color = p.textDim)
                }
            }
        }
    }
}

/** The round buttons that float above the bottom bar or the object card. */
@Composable
fun FloatingButtons(
    sky: SkyController, store: SettingsStore, onSearch: () -> Unit, onTime: () -> Unit, onLayers: () -> Unit,
    onChange: () -> Unit,
) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), Arrangement.spacedBy(8.dp), Alignment.CenterVertically) {
        if (sky.selection != null) {
            // The object card covers the bottom bar, so its main buttons stay within reach here.
            RoundButton(Icons.Rounded.Search, "Search", size = 46.dp, onClick = onSearch)
            RoundButton(Icons.Rounded.Schedule, "Time", size = 46.dp, onClick = onTime)
            RoundButton(Icons.Rounded.Layers, "Layers", size = 46.dp, onClick = onLayers)
        } else {
            val night = store.value.look.nightMode
            RoundButton(
                Icons.Rounded.RemoveRedEye, if (night) "Turn night vision off" else "Turn night vision on", active = night,
                size = 46.dp,
            ) {
                store.updateLook { it.copy(nightMode = !night) }
            }
            if (sky.pointing && !sky.aligning) Pill(
                "Line up", Icons.Rounded.SwapHoriz, accent = sky.aligned, onClick = { sky.startAligning() },
            )
        }
        Spacer(Modifier.weight(1f))
        // Back to the natural zoom, from zoomed in or from the wide fisheye view.
        AnimatedVisibility(
            sky.camera.zoomedAway, enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
        ) {
            RoundButton(
                if (sky.camera.fov > sky.camera.defaultFov) Icons.Rounded.ZoomInMap else Icons.Rounded.ZoomOutMap, "Reset zoom",
                size = 46.dp, modifier = Modifier.glows(sky, AppButton.RESET_ZOOM),
            ) {
                sky.camera.resetZoom()
                onChange()
            }
        }
        if (sky.canPoint) {
            RoundButton(
                Icons.Rounded.Explore, if (sky.pointing) "Stop pointing" else "Point at the sky", active = sky.pointing,
                size = 54.dp, modifier = Modifier.glows(sky, AppButton.POINT),
            ) {
                sky.switchPointing(!sky.pointing)
                onChange()
            }
        }
    }
}

/** Instructions and buttons while lining the sky up by hand in pointing mode. */
@Composable
fun AlignBar(sky: SkyController) {
    val p = LocalPalette.current
    Glass(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 12.dp), strong = true) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)) {
            Text("Line up the sky", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("Point at the Moon or a bright star you know, then drag sideways until Zenith's one sits on top of it. " +
                "It stays lined up until you close Zenith.", style = MaterialTheme.typography.bodyMedium, color = p.textDim)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (sky.aligned) {
                    Pill("Reset", onClick = { sky.resetAlignment() })
                    Spacer(Modifier.width(8.dp))
                }
                Pill("Done", accent = true, onClick = { sky.stopAligning() })
            }
        }
    }
}

/** The buttons at the bottom while nothing is selected. Time lights up when the sky isn't at the present moment. */
@Composable
fun BottomBar(
    sky: SkyController, onSearch: () -> Unit, onTonight: () -> Unit, onLearn: () -> Unit, onTime: () -> Unit, onLayers: () -> Unit,
    onSettings: () -> Unit,
) {
    Glass(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 14.dp), RoundedCornerShape(30.dp)) {
        BoxWithConstraints(Modifier.padding(6.dp)) {
            // Small enough for the longest word, "Settings", to fit in a sixth of the width, even with large text.
            val usual = MaterialTheme.typography.labelMedium
            val style = with(LocalDensity.current) { usual.copy(fontSize = min(usual.fontSize.toDp(), (maxWidth / 6 - 4.dp) / 4).toSp()) }
            Row(Modifier.fillMaxWidth()) {
                val share = Modifier.weight(1f)
                BarItem(Icons.Rounded.Search, "Search", style, share, onClick = onSearch)
                BarItem(Icons.Rounded.NightsStay, "Tonight", style, share, onClick = onTonight)
                BarItem(Icons.Rounded.School, "Learn", style, share, onClick = onLearn)
                BarItem(
                    Icons.Rounded.Schedule, "Time", style, share.glows(sky, AppButton.TIME), active = !sky.clock.isLive, onClick = onTime,
                )
                BarItem(Icons.Rounded.Layers, "Layers", style, share, onClick = onLayers)
                BarItem(Icons.Rounded.Tune, "Settings", style, share, onClick = onSettings)
            }
        }
    }
}

@Composable
private fun BarItem(
    icon: ImageVector, label: String, style: TextStyle, modifier: Modifier, active: Boolean = false, onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        modifier.clip(RoundedCornerShape(20.dp)).quietClick(onClick).padding(horizontal = 2.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (active) p.accent else p.text, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = style, color = if (active) p.accent else p.textDim, maxLines = 1, softWrap = false)
    }
}
