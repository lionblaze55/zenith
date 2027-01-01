/*
 * The card for the selected object: name and kind, when it rises and sets, where it is now,
 * and (behind the arrow) everything else, including the story of each constellation. What it says is
 * put together by Describer in :sky (objects/Describe.kt).
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.CenterFocusStrong
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.GpsFixed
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.astro.RiseSet
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.learn.AppButton
import io.github.lionblaze55.zenith.objects.FactText
import io.github.lionblaze55.zenith.objects.ObjectInfo
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.sky.SkyController

/** The card for whatever is selected in [sky]. */
@Composable
fun ObjectCard(sky: SkyController, onClose: () -> Unit) {
    val obj = sky.selection ?: return
    val info = sky.info   // null for a moment while it's worked out
    // Where it is now. Worked out again every 30 seconds of the sky's time.
    val now = remember(sky.readout.epochMs / 30_000, obj, info) { sky.azAltOf(obj) }
    var expanded by remember(obj) { mutableStateOf(false) }
    Glass(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).animateContentSize(), RoundedCornerShape(30.dp),
        strong = true,
    ) {
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 16.dp, bottom = 14.dp)) {
            Title(sky, obj, info, onClose)
            Spacer(Modifier.height(14.dp))
            RisingAndSetting(sky, info?.riseSet)
            if (now != null) WhereItIsNow(sky, azimuth = now.first, altitude = now.second)
            if (expanded && info != null) Details(info)
            Spacer(Modifier.height(14.dp))
            Buttons(sky, obj, info, isUp = now == null || now.second >= 0, expanded, onExpand = { expanded = !expanded })
        }
    }
}

@Composable
private fun Title(sky: SkyController, obj: SkyObject, info: ObjectInfo?, onClose: () -> Unit) {
    val kelvin = info?.kelvin ?: (obj as? SkyObject.Star)?.let { sky.objects.starPhysics(it.index).temperature }
    Row(verticalAlignment = Alignment.CenterVertically) {
        ObjectIcon(obj, 46.dp, kelvin, info?.moonPhase)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                info?.title ?: sky.objects.name(obj), style = MaterialTheme.typography.headlineSmall, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                info?.subtitle ?: " ", style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.textDim, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        RoundButton(Icons.Rounded.Close, "Close", size = 44.dp, modifier = Modifier.glows(sky, AppButton.CARD_CLOSE), onClick = onClose)
    }
}

/** When it rises, is highest and sets. Tapping a time shows the sky then. */
@Composable
private fun RisingAndSetting(sky: SkyController, times: RiseSet?) {
    val ctx = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(end = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
        when {
            times == null -> Fact("Rises", "…")
            times.alwaysUp == true -> Fact("Visibility", "Up all day and night")
            times.alwaysUp == false -> Fact("Visibility", "Doesn't rise today")
            else -> {
                val highest = times.transit?.let { "${Format.timeJd(ctx, it)} · ${Format.degrees(times.transitAlt ?: 0.0)}" } ?: "—"
                TimeFact("Rises", times.rise, Format.timeJd(ctx, times.rise), sky)
                TimeFact("Highest", times.transit, highest, sky)
                TimeFact("Sets", times.set, Format.timeJd(ctx, times.set), sky)
            }
        }
    }
}

/** [azimuth] and [altitude] in degrees. */
@Composable
private fun WhereItIsNow(sky: SkyController, azimuth: Double, altitude: Double) {
    val p = LocalPalette.current
    val direction = FactText.compass(azimuth)
    Spacer(Modifier.height(10.dp))
    Text(
        if (altitude >= 0) "Now ${Format.degrees(altitude)} up in the $direction"
        else "Now below the horizon, ${Format.degrees(-altitude)} down in the $direction",
        style = MaterialTheme.typography.bodyMedium, color = if (altitude >= 0) p.good else p.textDim,
    )
    // While pointing, say which way to turn (the arrow on the sky shows it too).
    if (sky.pointing) Text(
        remember(sky.readout) { sky.guidance() } ?: "It's in view", style = MaterialTheme.typography.titleSmall,
        color = p.accent, modifier = Modifier.padding(top = 6.dp),
    )
}

/** The facts, two to a row, and the paragraph about it. */
@Composable
private fun Details(info: ObjectInfo) {
    Column(Modifier.heightIn(max = 340.dp).verticalScroll(rememberScrollState()).padding(top = 12.dp, end = 6.dp)) {
        info.facts.chunked(2).forEach { row ->
            Row(Modifier.fillMaxWidth().padding(vertical = 7.dp)) {
                row.forEach { (label, value) -> Fact(label, value, Modifier.weight(1f)) }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        if (info.about.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Text(info.about, style = MaterialTheme.typography.bodyMedium, color = LocalPalette.current.text.copy(alpha = 0.88f))
        }
    }
}

@Composable
private fun Buttons(sky: SkyController, obj: SkyObject, info: ObjectInfo?, isUp: Boolean, expanded: Boolean, onExpand: () -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (sky.pointing) {
            CardButton(Icons.Rounded.CenterFocusStrong, "Take me there") { sky.flyToSelection() }
        } else {
            // Follow keeps it centred as the sky turns; tap again to let go.
            val following = sky.camera.following
            CardButton(Icons.Rounded.GpsFixed, if (following) "Following" else "Follow", active = following) {
                if (following) sky.camera.letGo() else sky.goTo(obj, SkyController.Arrive.SAME_ZOOM)
            }
            CardButton(
                Icons.Rounded.ZoomIn, if (obj is SkyObject.ConstellationObj) "Frame" else "Zoom", Modifier.glows(sky, AppButton.CARD_ZOOM),
            ) {
                sky.goTo(obj, SkyController.Arrive.ZOOMED)
            }
        }
        // Down below the horizon: offer the time it's best seen.
        val highest = info?.riseSet?.takeIf { it.alwaysUp != false && (it.transitAlt ?: -1.0) > 0 }?.transit
        if (highest != null && !isUp) CardButton(Icons.Rounded.Schedule, "See it up") {
            sky.showSelectionAt(Time.epochMs(highest))
        }
        Spacer(Modifier.weight(1f))
        RoundButton(
            if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, if (expanded) "Fewer details" else "More details",
            size = 44.dp, onClick = onExpand,
        )
    }
}

/** A [Fact] whose value is a time you can tap to move the sky there. */
@Composable
private fun TimeFact(label: String, jd: Double?, value: String, sky: SkyController) {
    val tappable = if (jd == null) Modifier else Modifier.clip(RoundedCornerShape(8.dp))
        .clickable(onClickLabel = "See the sky then") { sky.showSelectionAt(Time.epochMs(jd)) }.padding(vertical = 4.dp)
    Fact(label, value, tappable)
}

/** A capsule with an icon and a word. [active] fills it with the accent colour. */
@Composable
private fun CardButton(icon: ImageVector, label: String, modifier: Modifier = Modifier, active: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier.clip(CircleShape).background(if (active) p.accent else p.chip)
            .border(1.dp, if (active) p.accent else p.stroke, CircleShape)
            .clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, tint = if (active) p.onAccent else p.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, style = MaterialTheme.typography.labelLarge, color = if (active) p.onAccent else p.text)
    }
}
