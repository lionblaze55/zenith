/*
 * Building blocks shared by the screens: glass panels, round buttons, rows, toggles, sliders
 * and the sheet that slides up from the bottom. A new page made from these looks like the rest and
 * turns red with night vision by itself.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.SliderState
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** A translucent dark panel with a hairline edge. [strong]: less see-through, for text over a busy sky. */
@Composable
fun Glass(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(24.dp),
    strong: Boolean = false,
    content: @Composable BoxScope.() -> Unit,
) {
    val p = LocalPalette.current
    Box(
        modifier.clip(shape).background(if (strong) p.glassStrong else p.glass).border(1.dp, p.stroke, shape),
        content = content,
    )
}

/** Clickable without the ripple, for things over the sky where a grey flash looks wrong. */
@Composable
fun Modifier.quietClick(onClick: () -> Unit): Modifier =
    clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, onClick = onClick)

/** A round glass button with an icon. [active] fills it with the accent colour. */
@Composable
fun RoundButton(
    icon: ImageVector, description: String, active: Boolean = false, size: Dp = 48.dp, modifier: Modifier = Modifier, onClick: () -> Unit,
) {
    val p = LocalPalette.current
    Box(
        modifier.size(size).clip(CircleShape)
            .background(if (active) p.accent else p.glass)
            .border(1.dp, if (active) p.accent else p.stroke, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = if (active) p.onAccent else p.text, modifier = Modifier.size(size * 0.46f))
    }
}

/** A small capsule with an icon and text, e.g. the location and time at the top. */
@Composable
fun Pill(text: String, icon: ImageVector? = null, modifier: Modifier = Modifier, accent: Boolean = false, onClick: (() -> Unit)? = null) {
    val p = LocalPalette.current
    Glass(modifier.let { if (onClick != null) it.clip(CircleShape).clickable(onClick = onClick) else it }, CircleShape) {
        Row(
            Modifier.padding(horizontal = 14.dp, vertical = if (onClick != null) 11.dp else 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (icon != null) {
                Icon(icon, null, tint = if (accent) p.accent else p.textDim, modifier = Modifier.size(15.dp))
                Spacer(Modifier.width(7.dp))
            }
            Text(
                text, style = MaterialTheme.typography.labelLarge, color = if (accent) p.accent else p.text, maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** A section heading in small capitals. */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(
        text.uppercase(), style = MaterialTheme.typography.labelSmall, color = LocalPalette.current.textDim,
        modifier = modifier.padding(top = 18.dp, bottom = 8.dp),
    )
}

/** A row with a title, an optional line under it and something on the right. */
@Composable
fun SettingRow(
    title: String, subtitle: String? = null, icon: ImageVector? = null, onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).let { if (onClick != null) it.clickable(onClick = onClick) else it }
            .padding(horizontal = 4.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = p.textDim, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = p.text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
        if (trailing != null) {
            Spacer(Modifier.width(12.dp))
            trailing()
        }
    }
}

/** A [SettingRow] with a switch. Tapping anywhere on it flips the switch. */
@Composable
fun SwitchRow(title: String, subtitle: String? = null, checked: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val p = LocalPalette.current
    SettingRow(title, subtitle, icon, onClick = { onChange(!checked) }) {
        Switch(
            checked, onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = p.onAccent, checkedTrackColor = p.accent, uncheckedThumbColor = p.textDim,
                uncheckedTrackColor = p.chip, uncheckedBorderColor = p.stroke,
            ),
        )
    }
}

/** A slider with its name and value above it. */
@Composable
fun SliderRow(title: String, value: Float, range: ClosedFloatingPointRange<Float>, valueText: String, onChange: (Float) -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = p.text, modifier = Modifier.weight(1f))
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = p.textDim)
        }
        val state = remember(range) { SliderState(value, trackRange = range) }
        state.value = value
        Slider(
            state, onChange,
            colors = SliderDefaults.colors(thumbColor = p.accent, activeTrackColor = p.accent, inactiveTrackColor = p.chip),
            modifier = Modifier.height(36.dp),
        )
    }
}

/** A line of text to type in, with a [hint] while it's empty. [onDone] runs on the keyboard's action key. */
@Composable
fun InputLine(state: TextFieldState, hint: String, keyboard: KeyboardOptions, modifier: Modifier = Modifier, onDone: () -> Unit = {}) {
    val p = LocalPalette.current
    val style = MaterialTheme.typography.bodyLarge
    Box(modifier) {
        if (state.text.isEmpty()) Text(hint, style = style, color = p.textFaint)
        BasicTextField(
            state, Modifier.fillMaxWidth(), lineLimits = TextFieldLineLimits.SingleLine,
            textStyle = style.copy(color = p.text), cursorBrush = SolidColor(p.accent),
            keyboardOptions = keyboard,
            onKeyboardAction = { default ->
                onDone()
                default()
            },
        )
    }
}

/** A square-ish toggle tile with an icon and a name, like a quick-settings tile. */
@Composable
fun ToggleTile(label: String, icon: ImageVector, on: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(18.dp)
    Column(
        modifier.clip(shape).background(if (on) p.accentSoft else p.chip)
            .border(1.dp, if (on) p.accent.copy(alpha = 0.55f) else p.stroke, shape)
            .toggleable(on, role = Role.Switch) { onClick() }.padding(vertical = 14.dp, horizontal = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(icon, null, tint = if (on) p.accent else p.textDim, modifier = Modifier.size(22.dp))
        Text(
            label, style = MaterialTheme.typography.labelMedium, color = if (on) p.text else p.textDim, maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A fact: a small label over its value. */
@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    Column(modifier) {
        Text(label.uppercase(), style = MaterialTheme.typography.labelSmall, color = p.textDim)
        Spacer(Modifier.height(3.dp))
        Text(value, style = MaterialTheme.typography.titleSmall, color = p.text)
    }
}

/**
 * A panel that slides up from the bottom over a sky dimmed by [dim]. Tapping outside or pressing back
 * calls [onDismiss].
 */
@Composable
fun BottomSheet(visible: Boolean, onDismiss: () -> Unit, dim: Float = 0.35f, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(visible, enter = fadeIn(tween(200)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(p.page.copy(alpha = dim)).quietClick(onDismiss))
        }
        AnimatedVisibility(
            visible, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(320)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(260)) { it } + fadeOut(tween(200)),
        ) {
            Glass(
                Modifier.widthIn(max = 560.dp).fillMaxWidth().padding(horizontal = 8.dp)
                    .navigationBarsPadding().padding(bottom = 8.dp).quietClick {},
                RoundedCornerShape(30.dp), strong = true,
            ) {
                Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 18.dp)) {
                    Box(Modifier.align(Alignment.CenterHorizontally).size(36.dp, 4.dp).clip(CircleShape).background(p.stroke))
                    Spacer(Modifier.height(10.dp))
                    content()
                }
            }
        }
    }
}

/** A titled full-screen page with a back button, for Tonight, Search and Settings. */
@Composable
fun PageHeader(title: String, subtitle: String? = null, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    val p = LocalPalette.current
    Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        RoundButton(Icons.AutoMirrored.Rounded.ArrowBack, "Back", size = 48.dp, onClick = onBack)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = p.text)
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall, color = p.textDim)
        }
        actions()
    }
}
