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
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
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
import androidx.compose.ui.unit.sp
import io.github.lionblaze55.zenith.learn.AppButton
import io.github.lionblaze55.zenith.sky.SkyController
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToLong
import kotlin.math.sign
import kotlin.math.truncate

/**
 * What a tick on the dial stands for.
 *
 * @property ms milliseconds per tick
 * @property rate how many times faster than real time the time-lapse runs
 * @property smooth the sky moves with your finger; otherwise it clicks from tick to tick
 */
private class Step(val label: String, val ms: Long, val rate: Double, val smooth: Boolean)

private val STEPS = listOf(
    Step("Minutes", 60_000L, 60.0, smooth = true),               // a minute a second
    Step("Hours", 3_600_000L, 1200.0, smooth = true),            // 20 minutes a second
    Step("Days", 86_400_000L, 21_600.0, smooth = false),         // 6 hours a second
    Step("Months", 2_629_746_000L, 604_800.0, smooth = false),   // a week a second
    Step("Years", 31_556_952_000L, 7_776_000.0, smooth = false), // 90 days a second
)

/** The panel at the bottom of the screen. [onChange] runs after every change of time, so the sky is redrawn. */
@Composable
fun TimePanel(visible: Boolean, sky: SkyController, onDismiss: () -> Unit, onChange: () -> Unit) {
    var step by remember { mutableStateOf(STEPS[1]) }
    var picking by remember { mutableStateOf(Picking.NOTHING) }
    BottomSheet(visible, onDismiss, dim = 0.1f) {
        DateAndTime(sky, onPick = { picking = it })
        Spacer(Modifier.height(14.dp))
        Dial(sky, step, onChange)
        Spacer(Modifier.height(12.dp))
        StepChoices(step) {
            step = it
            // A running time-lapse carries on in the same direction at the new speed.
            if (isPlaying(sky)) sky.clock.runAt(it.rate * sign(sky.clock.rate))
        }
        Spacer(Modifier.height(14.dp))
        PlayButtons(sky, step, onChange)
    }
    if (picking != Picking.NOTHING) PickerStyle {
        DateOrTimePicker(picking, sky) {
            picking = Picking.NOTHING
            onChange()
        }
    }
}

/** True while a time-lapse runs, either way. */
private fun isPlaying(sky: SkyController) = sky.clock.rate != 1.0 && sky.clock.rate != 0.0

/** The date and time the sky shows (tap either to choose it exactly), and how far that is from now. */
@Composable
private fun DateAndTime(sky: SkyController, onPick: (Picking) -> Unit) {
    val p = LocalPalette.current
    val shown = sky.readout.epochMs
    val live = sky.clock.isLive
    Row(verticalAlignment = Alignment.Bottom) {
        Column(Modifier.weight(1f)) {
            Tappable("Choose a date", Modifier.padding(vertical = 5.dp), onClick = { onPick(Picking.DATE) }) {
                Text(Format.dayLong(shown), style = MaterialTheme.typography.titleSmall, color = p.textDim)
                Spacer(Modifier.width(7.dp))
                Icon(Icons.Rounded.CalendarMonth, "Choose a date", tint = p.accent, modifier = Modifier.size(16.dp))
            }
            Tappable("Choose a time", onClick = { onPick(Picking.TIME) }) {
                Text(Format.time(LocalContext.current, shown), style = MaterialTheme.typography.displaySmall)
                Spacer(Modifier.width(9.dp))
                Icon(Icons.Rounded.Edit, "Choose a time", tint = p.accent, modifier = Modifier.size(16.dp))
            }
        }
        Text(
            if (live) "Live" else Format.offset(shown - sky.clock.realNow()), style = MaterialTheme.typography.titleSmall,
            color = if (live) p.good else p.accent, modifier = Modifier.padding(bottom = 8.dp),
        )
    }
}

@Composable
private fun Tappable(does: String, inside: Modifier = Modifier, onClick: () -> Unit, content: @Composable RowScope.() -> Unit) = Row(
    Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClickLabel = does, onClick = onClick).then(inside),
    verticalAlignment = Alignment.CenterVertically, content = content,
)

/** A strip of ticks to drag. A tick's width moves time by one [step]. */
@Composable
private fun Dial(sky: SkyController, step: Step, onChange: () -> Unit) {
    val p = LocalPalette.current
    val tickPx = 26f
    var drift by remember { mutableFloatStateOf(0f) }   // how far the ticks have been dragged, pixels
    Box(
        Modifier.fillMaxWidth().height(64.dp).clip(RoundedCornerShape(18.dp)).background(p.chip).pointerInput(step) {
            var pending = 0f   // pixels dragged that time hasn't moved for yet
            detectHorizontalDragGestures(onDragEnd = { pending = 0f }) { change, dx ->
                change.consume()
                if (sky.clock.rate != 1.0) sky.clock.runAt(1.0)
                drift += dx
                pending -= dx   // dragging left goes forwards
                val ticks = if (step.smooth) pending / tickPx else truncate(pending / tickPx)
                if (ticks != 0f) {
                    sky.clock.shift((ticks * step.ms.toDouble()).roundToLong())
                    pending -= ticks * tickPx
                }
                onChange()
            }
        },
    ) {
        Canvas(Modifier.fillMaxWidth().height(64.dp)) {
            val middle = size.width / 2
            // Ticks every tickPx, every fifth one longer, fading towards the sides.
            var x = drift % tickPx - tickPx * 2
            while (x < size.width + tickPx) {
                val major = ((x - drift) / tickPx).roundToLong() % 5 == 0L
                val length = size.height * if (major) 0.42f else 0.24f
                val fade = 1f - (abs(x - middle) / middle).coerceIn(0f, 1f)
                drawLine(
                    p.text.copy(alpha = 0.15f + 0.55f * fade), Offset(x, (size.height - length) / 2),
                    Offset(x, (size.height + length) / 2), strokeWidth = if (major) 3f else 2f,
                )
                x += tickPx
            }
            val clear = p.accent.copy(alpha = 0f)
            drawLine(
                Brush.verticalGradient(listOf(clear, p.accent, clear)), Offset(middle, 4f), Offset(middle, size.height - 4f),
                strokeWidth = 5f,
            )
        }
        Text(
            "drag to move through time", style = MaterialTheme.typography.labelMedium, color = p.textFaint,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 4.dp),
        )
    }
}

@Composable
private fun StepChoices(chosen: Step, onChoose: (Step) -> Unit) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        for (step in STEPS) {
            val on = step === chosen
            Box(
                Modifier.weight(1f).clip(CircleShape).background(if (on) p.accentSoft else Color.Transparent)
                    .border(1.dp, if (on) p.accent.copy(alpha = 0.5f) else p.stroke, CircleShape)
                    .clickable { onChoose(step) }.padding(vertical = 8.dp),
                contentAlignment = Alignment.Center,
            ) {
                // (Smaller if it has to be, on a narrow phone with large text.)
                Text(
                    step.label, style = MaterialTheme.typography.labelMedium, color = if (on) p.text else p.textDim, maxLines = 1,
                    softWrap = false, autoSize = TextAutoSize.StepBased(8.sp, MaterialTheme.typography.labelMedium.fontSize),
                )
            }
        }
    }
}

/** Backwards, stop, forwards, and Now. */
@Composable
private fun PlayButtons(sky: SkyController, step: Step, onChange: () -> Unit) {
    val p = LocalPalette.current
    val rate = sky.clock.rate
    val stopped = rate == 0.0
    fun runAt(newRate: Double) {
        sky.clock.runAt(newRate)
        onChange()
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // Pressing one that's on goes back to normal speed.
        RoundButton(Icons.Rounded.FastRewind, "Play backwards", active = rate < 0) { runAt(if (rate < 0) 1.0 else -step.rate) }
        RoundButton(
            if (stopped) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (stopped) "Run" else "Stop time", active = stopped,
            size = 54.dp,
        ) { runAt(if (stopped) 1.0 else 0.0) }
        RoundButton(Icons.Rounded.FastForward, "Play forwards", active = rate > 1, modifier = Modifier.glows(sky, AppButton.PLAY)) {
            runAt(if (rate > 1) 1.0 else step.rate)
        }
        Spacer(Modifier.weight(1f))
        Row(
            Modifier.glows(sky, AppButton.NOW).clip(CircleShape).background(p.accent).clickable {
                sky.clock.goLive()
                onChange()
            }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Restore, null, tint = p.onAccent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Now", style = MaterialTheme.typography.labelLarge, color = p.onAccent, softWrap = false)
        }
    }
}

// ---- Choosing a date or time from a calendar or clock ----

private enum class Picking { NOTHING, DATE, TIME }

/** Calendar and clock pickers for jumping straight to a date or time. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DateOrTimePicker(picking: Picking, sky: SkyController, onDone: () -> Unit) {
    val zone = ZoneId.systemDefault()
    val shown = remember(picking) { Instant.ofEpochMilli(sky.clock.now()).atZone(zone) }
    fun go(to: ZonedDateTime) {
        // Choosing a moment ends a time-lapse, so you stay at it.
        if (isPlaying(sky)) sky.clock.runAt(1.0)
        sky.clock.jumpTo(to.toInstant().toEpochMilli())
        onDone()
    }
    if (picking == Picking.DATE) {
        // The picker counts days in UTC.
        val state = rememberDatePickerState(
            initialSelectedDateMillis = shown.toLocalDate().atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
            yearRange = min(1800, shown.year)..max(2200, shown.year),
        )
        DatePickerDialog(
            onDismissRequest = onDone,
            confirmButton = {
                val picked = state.selectedDateMillis?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
                TextButton({ picked?.let { go(shown.with(it)) } }) { Text("Go") }
            },
            dismissButton = { TextButton(onDone) { Text("Cancel") } },
        ) { DatePicker(state) }
    } else if (picking == Picking.TIME) {
        val state = rememberTimePickerState(shown.hour, shown.minute, DateFormat.is24HourFormat(LocalContext.current))
        AlertDialog(
            onDismissRequest = onDone,
            confirmButton = { TextButton({ go(shown.withHour(state.hour).withMinute(state.minute).withSecond(0)) }) { Text("Go") } },
            dismissButton = { TextButton(onDone) { Text("Cancel") } },
            text = { TimePicker(state) },
        )
    }
}

/**
 * Zenith's text styles carry their own colour; the pickers need to choose theirs (dark on the
 * selected day, for example), so this takes the colours out.
 */
@Composable
private fun PickerStyle(content: @Composable () -> Unit) {
    fun TextStyle.plain() = copy(color = Color.Unspecified)
    val plain = MaterialTheme.typography.run {
        copy(
            titleMedium = titleMedium.plain(), titleSmall = titleSmall.plain(),
            bodyLarge = bodyLarge.plain(), bodyMedium = bodyMedium.plain(),
            labelLarge = labelLarge.plain(), labelMedium = labelMedium.plain(),
        )
    }
    CompositionLocalProvider(LocalTextStyle provides TextStyle.Default) { MaterialTheme(typography = plain, content = content) }
}
