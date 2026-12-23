/*
 * What you see first: the splash while the stars load, and the welcome the first time.
 */
package io.github.lionblaze55.zenith.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp

@Composable
fun SplashScreen() {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(p.page), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            ZenithMark(Modifier.size(84.dp))
            Spacer(Modifier.height(18.dp))
            Text("Zenith", style = MaterialTheme.typography.displaySmall)
        }
    }
}

@Composable
fun Welcome(canPoint: Boolean, onLocation: () -> Unit, onSkip: () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize().background(p.page.copy(alpha = 0.72f)).quietClick {}, contentAlignment = Alignment.BottomCenter) {
        Glass(Modifier.fillMaxWidth().padding(12.dp).navigationBarsPadding(), RoundedCornerShape(32.dp), strong = true) {
            Column(Modifier.padding(24.dp)) {
                ZenithMark(Modifier.size(56.dp))
                Spacer(Modifier.height(16.dp))
                Text("Welcome to Zenith", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                Text(
                    (if (canPoint) "Hold your phone up to the sky and Zenith shows you what you're looking at. " else "Drag to look around and pinch to zoom. ") +
                        "To show your sky, it needs to know roughly where you are. Your location never leaves your phone.",
                    style = MaterialTheme.typography.bodyMedium, color = p.textDim,
                )
                Spacer(Modifier.height(20.dp))
                Box(Modifier.fillMaxWidth().clip(CircleShape).background(p.accent).clickable(onClick = onLocation).padding(vertical = 15.dp),
                    contentAlignment = Alignment.Center) {
                    Text("Use my location", style = MaterialTheme.typography.titleSmall, color = p.onAccent)
                }
                Spacer(Modifier.height(8.dp))
                Box(Modifier.fillMaxWidth().clip(CircleShape).clickable(onClick = onSkip).padding(vertical = 13.dp), contentAlignment = Alignment.Center) {
                    Text("Choose a place instead", style = MaterialTheme.typography.titleSmall, color = p.text)
                }
            }
        }
    }
}

/** Zenith's star mark, drawn in code so it's sharp at any size and follows night vision. */
@Composable
fun ZenithMark(modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    androidx.compose.foundation.Canvas(modifier) {
        val c = center
        val r = size.minDimension / 2
        drawCircle(androidx.compose.ui.graphics.Brush.radialGradient(listOf(p.accent.copy(alpha = 0.35f), p.accent.copy(alpha = 0f)), c, r), r, c)
        val star = androidx.compose.ui.graphics.Path().apply {
            val long = r * 0.92f; val short = r * 0.16f
            moveTo(c.x, c.y - long)
            quadraticTo(c.x + short * 0.35f, c.y - short * 0.35f, c.x + long, c.y)
            quadraticTo(c.x + short * 0.35f, c.y + short * 0.35f, c.x, c.y + long)
            quadraticTo(c.x - short * 0.35f, c.y + short * 0.35f, c.x - long, c.y)
            quadraticTo(c.x - short * 0.35f, c.y - short * 0.35f, c.x, c.y - long)
            close()
        }
        drawPath(star, p.accent)
        drawCircle(androidx.compose.ui.graphics.Color.White.copy(alpha = if (p === NightPalette) 0f else 0.9f), r * 0.1f, c)
    }
}
