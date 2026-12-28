/*
 * Zenith's look: dark glass panels floating over the sky, Inter for text, a warm gold accent
 * that matches the selection ring, and a red palette for night vision that switches together
 * with the sky.
 *
 * Screens never name a colour themselves: they take one from LocalPalette.current, so changing it
 * here changes it everywhere. (The sky's own colours are in the passes in :sky.)
 */
package io.github.lionblaze55.zenith.ui

import android.content.res.AssetManager
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** The colours every screen uses. */
data class Palette(
    val text: Color,
    /** Second lines and labels. */
    val textDim: Color,
    /** Hints and small print. */
    val textFaint: Color,
    /** Panels over the sky. */
    val glass: Color,
    /** Panels that need to be readable over anything (sheets, full pages). */
    val glassStrong: Color,
    /** Behind full pages. */
    val page: Color,
    /** Thin edges. */
    val stroke: Color,
    /** Buttons and tiles that are off. */
    val chip: Color,
    /** What's on, chosen or worth tapping. */
    val accent: Color,
    /** Behind tiles that are on. */
    val accentSoft: Color,
    /** Text on [accent]. */
    val onAccent: Color,
    /** Good news, like "up now". */
    val good: Color,
)

val DayPalette = Palette(
    text = Color(0xFFEEF2FA),
    textDim = Color(0xFFA3AEC4),
    textFaint = Color(0xFF66728A),
    glass = Color(0xB80B101B),
    glassStrong = Color(0xF00A0E18),
    page = Color(0xFF060911),
    stroke = Color(0x1CFFFFFF),
    chip = Color(0x14FFFFFF),
    accent = Color(0xFFFFD27A),
    accentSoft = Color(0x29FFD27A),
    onAccent = Color(0xFF1C1305),
    good = Color(0xFF8FD6A8),
)

val NightPalette = Palette(
    text = Color(0xFFFF5446),
    textDim = Color(0xFFB8392F),
    textFaint = Color(0xFF6E211B),
    glass = Color(0xD00A0202),
    glassStrong = Color(0xF5080101),
    page = Color(0xFF050000),
    stroke = Color(0x30FF3B2F),
    chip = Color(0x18FF3B2F),
    accent = Color(0xFFFF3B2F),
    accentSoft = Color(0x33FF3B2F),
    onAccent = Color(0xFF120000),
    good = Color(0xFFFF5446),
)

/** The palette in use. Read it with LocalPalette.current. */
val LocalPalette = compositionLocalOf { DayPalette }

/** Inter, loaded from the APK's assets (the same font the sky labels use). */
fun interFamily(assets: AssetManager): FontFamily = FontFamily(
    listOf(300, 400, 500, 600, 700).map { w -> Font("fonts/Inter.ttf", assets, FontWeight(w)) }
)

/** Wraps the whole app: colours, text styles and the Material colours the date pickers use. */
@Composable
fun ZenithTheme(night: Boolean, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val inter = remember { interFamily(ctx.assets) }
    val p = if (night) NightPalette else DayPalette
    val scheme = darkColorScheme(
        primary = p.accent, onPrimary = p.onAccent, secondary = p.accent, background = p.page, surface = p.glassStrong,
        onSurface = p.text, onBackground = p.text, surfaceVariant = p.chip, onSurfaceVariant = p.textDim, outline = p.stroke,
        // Used by the date and time pickers.
        surfaceContainerHigh = if (night) Color(0xFF120303) else Color(0xFF111725),
        surfaceContainerHighest = if (night) Color(0xFF260806) else Color(0xFF1E2638),
        primaryContainer = if (night) Color(0xFF4A0F0B) else Color(0xFF4A3D20), onPrimaryContainer = p.text,
        tertiaryContainer = if (night) Color(0xFF4A0F0B) else Color(0xFF4A3D20), onTertiaryContainer = p.text,
        outlineVariant = p.stroke,
    )
    val base = TextStyle(fontFamily = inter, color = p.text)
    val type = Typography(
        displaySmall = base.copy(fontSize = 34.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.6).sp),
        headlineSmall = base.copy(fontSize = 24.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.3).sp),
        titleLarge = base.copy(fontSize = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp),
        titleMedium = base.copy(fontSize = 16.sp, fontWeight = FontWeight.Medium),
        titleSmall = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        bodyLarge = base.copy(fontSize = 16.sp, lineHeight = 23.sp),
        bodyMedium = base.copy(fontSize = 14.sp, lineHeight = 20.sp),
        bodySmall = base.copy(fontSize = 12.5.sp, lineHeight = 17.sp),
        labelLarge = base.copy(fontSize = 14.sp, fontWeight = FontWeight.Medium),
        labelMedium = base.copy(fontSize = 12.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.2.sp),
        labelSmall = base.copy(fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 1.1.sp),
    )
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, typography = type, content = content)
    }
}
