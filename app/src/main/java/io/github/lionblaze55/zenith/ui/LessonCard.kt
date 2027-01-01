/*
 * What a lesson looks like on screen: the card with what to do and what you found, the moving
 * fingertips that show a gesture, and the glow round a button. What it says is in :sky's
 * learn/Lessons.kt; what it does to the sky is in sky/LessonPlayer.kt.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.learn.AppButton
import io.github.lionblaze55.zenith.learn.Goal
import io.github.lionblaze55.zenith.learn.LessonState
import io.github.lionblaze55.zenith.learn.Show
import io.github.lionblaze55.zenith.learn.Step
import io.github.lionblaze55.zenith.sky.LessonPlayer
import io.github.lionblaze55.zenith.sky.SkyController
import kotlin.math.PI
import kotlin.math.cos
import kotlinx.coroutines.delay

// ---- The card ----

/** The lesson that's running. [next]: another lesson to offer at the end, if there is one. */
@Composable
fun LessonCard(sky: SkyController, player: LessonPlayer, next: String?, onNext: () -> Unit, onAgain: () -> Unit) {
    val state = player.state
    Glass(
        Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp).animateContentSize().quietClick {},
        RoundedCornerShape(30.dp), strong = true,
    ) {
        Column(Modifier.padding(start = 18.dp, end = 12.dp, top = 12.dp, bottom = 14.dp)) {
            CardTop(sky, player)
            if (state.finished) Ending(sky, player, next, onNext, onAgain)
            else AnimatedContent(
                state.step, label = "step",
                transitionSpec = { slideInHorizontally(tween(300)) { it / 6 } + fadeIn(tween(260)) togetherWith fadeOut(tween(120)) },
            ) { number ->
                // (While the old step fades out, it keeps showing how it ended.)
                val shown = remember { arrayOf(state) }.also { if (state.step == number) it[0] = state }[0]
                StepContent(player, player.written.steps[number], shown)
            }
        }
    }
    Feelings(state)
    // Nothing more to say about this step: a moment to see the tick, and on.
    LaunchedEffect(state.step, state.done) {
        if (state.done && !state.finished && player.step.then == null) {
            delay(900)
            player.run.next()
        }
    }
}

/** The lesson's name, how far along it is, when the sky is from, and the way out. */
@Composable
private fun CardTop(sky: SkyController, player: LessonPlayer) {
    val p = LocalPalette.current
    val state = player.state
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            val ctx = LocalContext.current
            val time = sky.readout.epochMs
            // (In space there's no day or night, so the hour says nothing.)
            val whenItIs = when {
                player.lesson.aboutTheApp || state.finished -> ""
                player.show == Show.SPACE -> " · ${Format.dayShort(time)}"
                else -> " · ${Format.dayShort(time)}, ${Format.time(ctx, time)}"
            }
            Text(
                player.lesson.title + whenItIs, style = MaterialTheme.typography.labelMedium, color = p.textDim, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.height(8.dp))
            Row(Modifier.padding(end = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                player.written.steps.indices.forEach { i ->
                    val part by animateFloatAsState(
                        if (i < state.step || state.finished) 1f else if (i == state.step) state.progress.toFloat() else 0f, label = "part",
                    )
                    Box(Modifier.weight(1f).height(4.dp).clip(CircleShape).background(p.chip)) {
                        Box(Modifier.fillMaxWidth(part).height(4.dp).clip(CircleShape).background(p.accent))
                    }
                }
            }
        }
        RoundButton(Icons.Rounded.Close, "Leave the lesson", size = 40.dp) { sky.leaveLesson() }
    }
}

@Composable
private fun StepContent(player: LessonPlayer, step: Step, state: LessonState) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(end = 6.dp)) {
        Spacer(Modifier.height(10.dp))
        // A question stays there with its answer; otherwise what you found takes the place of what to do.
        val question = step.goal is Goal.Choose
        if (!state.done || question || step.then == null) Row(verticalAlignment = Alignment.CenterVertically) {
            if (state.done && !question) Tick()
            Text(step.say, style = MaterialTheme.typography.bodyLarge, color = p.text)
        }
        when (val goal = step.goal) {
            is Goal.Choose -> Answers(goal, state, player.run::choose)
            is Goal.Slide -> TimeSlider(goal, state, player::slide)
            is Goal.Tap -> if (goal.all && !state.done) Found(state.found.size, goal.targets.size)
            else -> {}
        }
        if (state.done) step.then?.let { then ->
            if (question) Spacer(Modifier.height(12.dp))
            Row(Modifier.semantics { liveRegion = LiveRegionMode.Polite }) {
                if (!question) Tick()
                Text(then, style = MaterialTheme.typography.bodyLarge, color = p.text)
            }
        }
        AnimatedVisibility(state.feedback != null && !state.done) {
            val text = remember { arrayOf("") }.also { state.feedback?.let { new -> it[0] = new } }[0]
            Text(
                text, style = MaterialTheme.typography.bodyMedium, color = p.accent,
                modifier = Modifier.padding(top = 8.dp).semantics { liveRegion = LiveRegionMode.Polite },
            )
        }
        if (!state.done || step.then != null) {
            Spacer(Modifier.height(14.dp))
            StepButtons(player, state)
        }
    }
}

@Composable
private fun StepButtons(player: LessonPlayer, state: LessonState) {
    val p = LocalPalette.current
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        when {
            state.done && player.lesson.scored -> Text(
                "${state.points} points", style = MaterialTheme.typography.titleSmall, color = p.textDim,
            )
            !state.done && player.run.canHelp -> Pill("Show me", onClick = { player.showMe() })
        }
        Spacer(Modifier.weight(1f))
        if (state.done) Text(
            "Next", style = MaterialTheme.typography.labelLarge, color = p.onAccent,
            modifier = Modifier.clip(CircleShape).background(p.accent).clickable { player.run.next() }
                .padding(horizontal = 24.dp, vertical = 12.dp),
        )
        else Pill("Skip", onClick = { player.run.next() })
    }
}

/** The end: what to remember, the score, and where to go from here. */
@Composable
private fun Ending(sky: SkyController, player: LessonPlayer, next: String?, onNext: () -> Unit, onAgain: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(end = 6.dp, top = 10.dp)) {
        if (player.lesson.scored) Text(
            "${player.state.points} of ${player.run.mostPoints} points", style = MaterialTheme.typography.headlineSmall, color = p.accent,
            modifier = Modifier.padding(bottom = 6.dp),
        )
        Row {
            if (!player.lesson.scored) Tick()
            Text(player.written.ending, style = MaterialTheme.typography.bodyLarge, color = p.text)
        }
        Spacer(Modifier.height(16.dp))
        if (player.canFindOutside) {
            WideButton(if (sky.canPoint) "Find it outside" else "See where it is now", main = true) { sky.findOutside() }
            Spacer(Modifier.height(8.dp))
        }
        when {
            player.lesson.scored -> WideButton("Play again", main = true, onClick = onAgain)
            next != null -> WideButton("Next: $next", main = !player.canFindOutside, onClick = onNext)
        }
        Spacer(Modifier.height(8.dp))
        WideButton("Back to the sky") { sky.leaveLesson() }
    }
}

@Composable
private fun Tick() {
    val p = LocalPalette.current
    Box(Modifier.size(24.dp).clip(CircleShape).background(p.accent), contentAlignment = Alignment.Center) {
        Icon(Icons.Rounded.Check, "Done", tint = p.onAccent, modifier = Modifier.size(16.dp))
    }
    Spacer(Modifier.width(10.dp))
}

/** A dot for each thing to find, filled in as you find them. */
@Composable
private fun Found(found: Int, of: Int) {
    val p = LocalPalette.current
    Row(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        repeat(of) { i ->
            Box(
                Modifier.size(10.dp).clip(CircleShape).background(if (i < found) p.accent else p.chip)
                    .border(1.dp, if (i < found) p.accent else p.stroke, CircleShape),
            )
        }
    }
}

@Composable
private fun Answers(goal: Goal.Choose, state: LessonState, onChoose: (Int) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        goal.options.forEachIndexed { i, option ->
            val right = state.done && option.right
            val wrong = i in state.wrong
            // Once it's answered, only the right one and your guesses matter.
            if (state.done && !right && !wrong) return@forEachIndexed
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(if (right) p.accentSoft else p.chip)
                    .border(1.dp, if (right) p.accent else p.stroke, RoundedCornerShape(16.dp))
                    .clickable(enabled = !state.done && !wrong) { onChoose(i) }.padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    option.text, style = MaterialTheme.typography.titleSmall, color = if (wrong) p.textFaint else p.text,
                    modifier = Modifier.weight(1f),
                )
                if (right) Icon(Icons.Rounded.Check, "Right", tint = p.accent, modifier = Modifier.size(18.dp))
                if (wrong) Icon(Icons.Rounded.Close, "Wrong", tint = p.textFaint, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** The slider that moves time. */
@Composable
private fun TimeSlider(goal: Goal.Slide, state: LessonState, onSlide: (Double) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.padding(top = 6.dp)) {
        val slider = remember(goal) { SliderState(0f) }
        slider.value = state.slider.toFloat()
        Slider(
            slider, { onSlide(it.toDouble()) }, enabled = !state.done,
            colors = SliderDefaults.colors(
                thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.chip, disabledThumbColor = p.accent,
                disabledActiveTrackColor = p.accent, disabledInactiveTrackColor = p.chip,
            ),
            modifier = Modifier.height(44.dp),
        )
        Text(goal.label(state.slider * goal.steps), style = MaterialTheme.typography.labelMedium, color = p.textDim)
        if (state.done) Spacer(Modifier.height(10.dp))
    }
}

/** A tick you can feel when a step is done, and a different one when it's wrong. */
@Composable
private fun Feelings(state: LessonState) {
    val haptics = LocalHapticFeedback.current
    LaunchedEffect(state.step, state.done, state.found.size) {
        if (state.done || state.found.isNotEmpty()) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
    }
    LaunchedEffect(state.misses) { if (state.misses > 0) haptics.performHapticFeedback(HapticFeedbackType.Reject) }
}

/** Beside the card of a lesson that has the sky to itself: back to where the step started, once you've wandered off. */
@Composable
fun LessonButtons(player: LessonPlayer) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(46.dp), horizontalArrangement = Arrangement.End) {
        AnimatedVisibility(player.strayed, enter = fadeIn(), exit = fadeOut()) {
            RoundButton(Icons.Rounded.Replay, "Back to where the step started", size = 46.dp) { player.lookAtScene() }
        }
    }
}

// ---- Showing a gesture ----

/** Fingertips that make the gesture the lesson is asking for, until you start making it yourself. */
@Composable
fun GestureDemo(player: LessonPlayer, modifier: Modifier) {
    val state = player.state
    val gesture = when (player.step.goal) {
        is Goal.LookAround -> Gesture.DRAG
        is Goal.ZoomIn -> Gesture.SPREAD
        is Goal.ZoomOut -> Gesture.PINCH
        is Goal.FlyTo -> if (player.lesson.aboutTheApp) null else Gesture.DOUBLE_TAP
        else -> null
    }
    AnimatedVisibility(
        gesture != null && !state.done && state.progress < 0.04, modifier, enter = fadeIn(tween(400, delayMillis = 500)),
        exit = fadeOut(tween(200)),
    ) {
        val p = LocalPalette.current
        val t by rememberInfiniteTransition("gesture").animateFloat(
            0f, 1f, infiniteRepeatable(tween(if (gesture == Gesture.DOUBLE_TAP) 1500 else 2000, easing = LinearEasing)), label = "gesture",
        )
        Canvas(Modifier.size(220.dp)) {
            // There and back: 0 to 1 over the first three quarters, then a pause with the fingers lifted.
            val move = ((1 - cos(PI * (t / 0.75).coerceAtMost(1.0))) / 2).toFloat()
            val shown = (if (t < 0.1f) t / 0.1f else 1 - ((t - 0.75f) / 0.15f)).coerceIn(0f, 1f)
            val away = 78.dp.toPx()
            fun tip(x: Float, y: Float, alpha: Float = shown, size: Float = 1f) = fingertip(center + Offset(x, y), alpha, size, p)
            when (gesture) {
                Gesture.DRAG -> tip(away * (1 - 2 * move), 0f)
                Gesture.SPREAD -> (0.25f + 0.75f * move).let { tip(away * it, -away * it * 0.7f); tip(-away * it, away * it * 0.7f) }
                Gesture.PINCH -> (1f - 0.75f * move).let { tip(away * it, -away * it * 0.7f); tip(-away * it, away * it * 0.7f) }
                Gesture.DOUBLE_TAP -> for (at in listOf(0.1f, 0.32f)) {
                    val since = (t - at) / 0.2f
                    if (since in 0f..1f) tip(0f, 0f, alpha = 1 - since, size = 0.8f + 0.7f * since)
                }
                null -> {}
            }
        }
    }
}

private enum class Gesture { DRAG, SPREAD, PINCH, DOUBLE_TAP }

private fun DrawScope.fingertip(at: Offset, alpha: Float, size: Float, p: Palette) {
    drawCircle(p.accent.copy(alpha = 0.28f * alpha), 24.dp.toPx() * size, at)
    drawCircle(p.accent.copy(alpha = 0.95f * alpha), 24.dp.toPx() * size, at, style = Stroke(2.dp.toPx()))
}

// ---- Making a button glow ----

/** Makes a button glow while a lesson asks for it. [button]: which one it is. */
@Composable
fun Modifier.glows(sky: SkyController, button: AppButton): Modifier {
    if (sky.lesson?.button != button) return this
    val p = LocalPalette.current
    val t by rememberInfiniteTransition("glow").animateFloat(
        0f, 1f, infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Restart), label = "glow",
    )
    return drawWithContent {
        drawContent()
        val spread = 9.dp.toPx() * t
        drawRoundRect(
            p.accent.copy(alpha = 1 - t), Offset(-spread, -spread), Size(size.width + 2 * spread, size.height + 2 * spread),
            CornerRadius(size.minDimension / 2 + spread), style = Stroke(2.5.dp.toPx()),
        )
        drawRoundRect(p.accent.copy(alpha = 0.22f * (1 - t) + 0.08f), cornerRadius = CornerRadius(size.minDimension / 2))
    }
}
