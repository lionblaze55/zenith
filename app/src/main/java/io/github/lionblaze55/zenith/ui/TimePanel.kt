/*
 * Time travel. Drag the dial left or right to move the sky backwards or forwards by the
 * chosen step (minutes up to years), or play it as a time-lapse. "Now" comes back to the
 * present.
 */
package io.github.lionblaze55.zenith.ui

import android.text.format.DateFormat
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.sky.SkyController
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong

private enum class Picking { NOTHING, DATE, TIME }

/** Calendar and clock pickers for jumping straight to a date or time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateOrTimePicker(picking: Picking, sky: SkyController, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val zone = ZoneId.systemDefault()
    val shown = remember(picking) { Instant.ofEpochMilli(sky.clock.now()).atZone(zone) }
    fun go(to: ZonedDateTime) {
        // Choosing a moment stops a running time-lapse, so you stay at it.
        if (sky.clock.rate != 1.0 && sky.clock.rate != 0.0) sky.clock.runAt(1.0)
        sky.clock.jumpTo(to.toInstant().toEpochMilli())
        onDone()
    }
    if (picking == Picking.DATE) {
        // The picker counts days in UTC.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = shown.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = min(1800, shown.year)..max(2200, shown.year),
        )
        DatePickerDialog(onDismissRequest = onDone,
            confirmButton = {
                val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                TextButton({ picked?.let { go(shown.with(it)) } }) { Text("Go") }
            },
            dismissButton = { TextButton(onDone) { Text("Cancel") } },
        ) { DatePicker(state) }
    } else if (picking == Picking.TIME) {
        val state = rememberTimePickerState(shown.hour, shown.minute, DateFormat.is24HourFormat(ctx))
        AlertDialog(onDismissRequest = onDone,
            confirmButton = { TextButton({ go(shown.withHour(state.hour).withMinute(state.minute).withSecond(0)) }) { Text("Go") } },
            dismissButton = { TextButton(onDone) { Text("Cancel") } },
            text = { TimePicker(state) },
        )
    }
}

private data class Step(val label: String, val ms: Long, val rate: Double)

private val STEPS = listOf(
    Step("Minutes", 60_000L, 60.0),
    Step("Hours", 3_600_000L, 1200.0),
    Step("Days", 86_400_000L, 21_600.0),
    Step("Months", 2_629_746_000L, 604_800.0),
    Step("Years", 31_556_952_000L, 7_776_000.0),
)

@Composable
fun TimePanel(visible: Boolean, sky: SkyController, onDismiss: () -> Unit, onChange: () -> Unit) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    var stepIndex by remember { mutableIntStateOf(1) }
    var drift by remember { mutableFloatStateOf(0f) }   // dial offset in pixels, for drawing
    val step = STEPS[stepIndex]
    var picking by remember { mutableStateOf(Picking.NOTHING) }
    BottomSheet(visible, onDismiss, dim = 0.1f) {
        val t = sky.readout.epochMs
        val offset = Format.offset(t - sky.clock.realNow())
        Row(verticalAlignment = Alignment.Bottom) {
            Column(Modifier.weight(1f)) {
                // Tap either to choose it exactly.
                Row(
                    Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Choose a date") { picking = Picking.DATE }
                        .padding(vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(Format.dayLong(t), style = MaterialTheme.typography.titleSmall, color = p.textDim)
                    Spacer(Modifier.width(7.dp))
                    Icon(Icons.Rounded.CalendarMonth, "Choose a date", tint = p.accent, modifier = Modifier.size(16.dp))
                }
                Row(Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = "Choose a time") { picking = Picking.TIME },
                    verticalAlignment = Alignment.CenterVertically) {
                    Text(Format.time(ctx, t), style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.width(9.dp))
                    Icon(Icons.Rounded.Edit, "Choose a time", tint = p.accent, modifier = Modifier.size(16.dp))
                }
            }
            Text(if (sky.clock.isLive) "Live" else offset, style = MaterialTheme.typography.titleSmall,
                color = if (sky.clock.isLive) p.good else p.accent,
                modifier = Modifier.padding(bottom = 8.dp))
        }
        Spacer(Modifier.height(14.dp))

        // The dial: one tick per step; dragging a tick's width moves time by one step.
        val tickPx = 26f
        Box(
            Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp)).background(p.chip)
                .pointerInput(stepIndex) {
                    var carry = 0f
                    detectHorizontalDragGestures(onDragEnd = { carry = 0f }) { change, dx ->
                        change.consume()
                        if (sky.clock.rate != 1.0) sky.clock.runAt(1.0)
                        drift += dx
                        carry -= dx
                        val steps = carry / tickPx
                        val whole = steps.toLong()
                        // Minutes and hours move smoothly; longer steps click from tick to tick.
                        if (stepIndex <= 1) {
                            sky.clock.shift((steps * step.ms).roundToLong()); carry = 0f
                        } else if (whole != 0L) {
                            sky.clock.shift(whole * step.ms); carry -= whole * tickPx
                        }
                        onChange()
                    }
                },
        ) {
            Canvas(Modifier.fillMaxWidth().height(64.dp)) {
                val mid = size.width / 2
                val start = (drift % tickPx)
                var x = start - tickPx * 2
                var i = 0
                while (x < size.width + tickPx) {
                    val major = ((x - drift) / tickPx).roundToLong() % 5 == 0L
                    val h = if (major) size.height * 0.42f else size.height * 0.24f
                    val fade = 1f - (kotlin.math.abs(x - mid) / mid).coerceIn(0f, 1f)
                    drawLine(
                        p.text.copy(alpha = 0.15f + 0.55f * fade), Offset(x, (size.height - h) / 2),
                        Offset(x, (size.height + h) / 2), strokeWidth = if (major) 3f else 2f,
                    )
                    x += tickPx; i++
                }
                drawLine(Brush.verticalGradient(listOf(p.accent.copy(alpha = 0f), p.accent, p.accent.copy(alpha = 0f))),
                    Offset(mid, 4f), Offset(mid, size.height - 4f), strokeWidth = 5f)
            }
            Text("drag to move through time", style = MaterialTheme.typography.labelMedium, color = p.textFaint,
                modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp))
        }
        Spacer(Modifier.height(12.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            STEPS.forEachIndexed { i, s ->
                val on = i == stepIndex
                Box(
                    Modifier.weight(1f).clip(CircleShape).background(if (on) p.accentSoft else Color.Transparent)
                        .border(1.dp, if (on) p.accent.copy(alpha = 0.5f) else p.stroke, CircleShape)
                        .clickable {
                            stepIndex = i
                            if (sky.clock.rate != 1.0 && sky.clock.rate != 0.0) sky.clock.runAt(s.rate * kotlin.math.sign(sky.clock.rate))
                        }
                        .padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) { Text(s.label, style = MaterialTheme.typography.labelMedium, color = if (on) p.text else p.textDim) }
            }
        }
        Spacer(Modifier.height(14.dp))

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            RoundButton(Icons.Rounded.FastRewind, "Play backwards", active = sky.clock.rate < 0) {
                sky.clock.runAt(if (sky.clock.rate < 0) 1.0 else -step.rate); onChange()
            }
            RoundButton(if (sky.clock.rate == 0.0) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                if (sky.clock.rate == 0.0) "Run" else "Stop time", size = 54.dp,
                active = sky.clock.rate == 0.0) {
                sky.clock.runAt(if (sky.clock.rate == 0.0) 1.0 else 0.0); onChange()
            }
            RoundButton(Icons.Rounded.FastForward, "Play forwards", active = sky.clock.rate > 1) {
                sky.clock.runAt(if (sky.clock.rate > 1) 1.0 else step.rate); onChange()
            }
            Spacer(Modifier.weight(1f))
            Row(
                Modifier.clip(CircleShape).background(p.accent).clickable { sky.clock.goLive(); onChange() }
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Restore, null, tint = p.onAccent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Now", style = MaterialTheme.typography.labelLarge, color = p.onAccent)
            }
        }
    }
    if (picking != Picking.NOTHING) {
        // Zenith's text styles carry their own colour; the pickers need to choose theirs (dark
        // on the selected day, for example).
        fun TextStyle.plain() = copy(color = Color.Unspecified)
        val plain = MaterialTheme.typography.run {
            copy(
                titleMedium = titleMedium.plain(), titleSmall = titleSmall.plain(),
                bodyLarge = bodyLarge.plain(), bodyMedium = bodyMedium.plain(),
                labelLarge = labelLarge.plain(), labelMedium = labelMedium.plain(),
            )
        }
        CompositionLocalProvider(LocalTextStyle provides TextStyle.Default) {
            MaterialTheme(typography = plain) { DateOrTimePicker(picking, sky) { picking = Picking.NOTHING; onChange() } }
        }
    }
}
