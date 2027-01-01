/*
 * Gestures and tips, opened from Settings. The words are in [HELP]; docs/Exploring-the-sky.md says
 * the same at more length.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** The gestures, on one page that works offline. [onLearn] opens the lessons. */
@Composable
fun HelpPage(canPoint: Boolean, onLearn: () -> Unit, onClose: () -> Unit) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().statusBarsPadding().padding(horizontal = 16.dp)) {
        PageHeader("Gestures and tips", null, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Spacer(Modifier.height(8.dp))
            WideButton("Learn by doing instead", main = true, onClick = onLearn)
            HELP.forEach { (section, tips) ->
                if (section == "Pointing" && !canPoint) return@forEach
                SectionLabel(section)
                tips.forEach { (title, body) ->
                    Column(Modifier.padding(vertical = 7.dp, horizontal = 4.dp)) {
                        Text(title, style = MaterialTheme.typography.titleSmall)
                        Text(body, style = MaterialTheme.typography.bodyMedium, color = p.textDim)
                    }
                }
            }
            Spacer(Modifier.navigationBarsPadding().height(32.dp))
        }
    }
}

private val HELP = listOf(
    "Looking around" to listOf(
        "Drag" to "Moves the sky.",
        "Pinch" to "Zooms. Pinch out for a fisheye view of the whole sky. The button at the bottom right goes back to the normal zoom.",
        "Tap" to "Opens a card for the star, planet, nebula or constellation under your finger.",
        "Double-tap" to "Flies to an object and zooms in on it. On empty sky, zooms in there.",
    ),
    "On a card" to listOf(
        "Follow" to "Keeps the object in view as the sky turns. Drag the sky to let go.",
        "Zoom" to "Flies in close. Keep pinching into a star to see it as a sphere.",
        "Rises, Highest and Sets" to "Tap a time to see the sky at that moment. Now, at the top, brings you back.",
    ),
    "Pointing" to listOf(
        "The compass button" to "Hold the phone up and the sky on screen follows it. Dragging turns pointing off.",
        "Line up" to "If the sky is turned to one side, wave the phone in a figure 8. If it's still off, tap Line up and drag the " +
            "sky into place.",
        "Finding something" to "Pick it in Search, then follow the arrow. The card says which way to turn.",
    ),
    "Time" to listOf(
        "The dial" to "Drag it to move through time, or tap the date or the clock to choose one.",
        "Play" to "Runs time forwards or backwards. The pause button stays at the top when you close the panel.",
    ),
    "In the dark" to listOf(
        "The eye button" to "Turns everything red, so your eyes stay used to the dark.",
    ),
)
