/*
 * The update popup, carried over from Aquilo and Vigil. When the app opens and AppUpdater finds a newer
 * release on GitHub, this shows what's new with three choices:
 *   Update             downloads the APK with a progress bar, then opens Android's installer;
 *   Later              closes it until the next check (at most every 6 hours);
 *   Don't show again   turns off checking on open, until it's turned back on in Settings.
 * Settings › App updates uses the same dialog for "Check for updates now".
 */
package io.github.lionblaze55.zenith.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import io.github.lionblaze55.zenith.data.AppSettings
import io.github.lionblaze55.zenith.update.AppUpdater
import kotlinx.coroutines.launch

/**
 * Checks for an update when the app opens, if [settings] allow it, and shows the popup when
 * there is one. [disableChecks] turns the setting off ("Don't show again").
 */
@Composable
fun UpdatePrompt(settings: AppSettings, disableChecks: () -> Unit) {
    val ctx = LocalContext.current
    var release by remember { mutableStateOf<AppUpdater.Release?>(null) }
    LaunchedEffect(Unit) {
        if (!AppUpdater.shouldAutoCheck(ctx, settings)) return@LaunchedEffect
        // A failed check (offline, GitHub busy) is silent; it tries again on a later open.
        release = runCatching { AppUpdater.newer(ctx) }.getOrNull()
    }
    release?.let { r ->
        UpdateDialog(r, showNever = true, onDismiss = { release = null }, onNever = {
            disableChecks()
            release = null
            Toast.makeText(ctx, "You can check for updates in Settings", Toast.LENGTH_LONG).show()
        })
    }
}

/**
 * The popup for release [r]: version, notes and the buttons. While downloading it shows progress
 * and can't be dismissed by tapping outside.
 */
@Composable
fun UpdateDialog(r: AppUpdater.Release, showNever: Boolean, onDismiss: () -> Unit, onNever: () -> Unit = {}) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var downloading by remember { mutableStateOf(false) }
    var progress by remember { mutableFloatStateOf(0f) }
    var error by remember { mutableStateOf<String?>(null) }
    Dialog(onDismissRequest = { if (!downloading) onDismiss() }, properties = DialogProperties(dismissOnClickOutside = !downloading)) {
        UpdateCard(r, AppUpdater.installedVersion(ctx), showNever, downloading, progress, error, onDismiss, onNever) {
            downloading = true
            error = null
            progress = 0f
            scope.launch {
                runCatching { AppUpdater.download(ctx, r) { progress = it } }
                    .onSuccess {
                        AppUpdater.install(ctx, it)
                        onDismiss()
                    }
                    .onFailure { error = "Couldn't download the update. Check your connection and try again." }
                downloading = false
            }
        }
    }
}

/** What the popup shows. Kept separate from the dialog window so tests can draw it. */
@Composable
fun UpdateCard(
    r: AppUpdater.Release, installed: String, showNever: Boolean, downloading: Boolean, progress: Float, error: String?,
    onDismiss: () -> Unit, onNever: () -> Unit, onUpdate: () -> Unit,
) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(p.glassStrong).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            "Update available", color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Medium,
            style = MaterialTheme.typography.titleLarge,
        )
        Text("Zenith ${r.version} is ready. You have $installed.", color = p.textDim, style = MaterialTheme.typography.bodyMedium)
        if (r.notes.isNotBlank()) {
            Column(Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())) {
                Text(r.notes, color = p.text, style = MaterialTheme.typography.bodyMedium)
            }
        }
        when {
            downloading -> {
                LinearProgressIndicator({ progress }, Modifier.fillMaxWidth().padding(top = 4.dp), color = p.accent, trackColor = p.chip)
                Text("Downloading… ${(progress * 100).toInt()}%", color = p.textDim, style = MaterialTheme.typography.bodySmall)
            }
            error != null -> Text(error, color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodyMedium)
        }
        if (!downloading) {
            Button(
                onClick = onUpdate,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                colors = ButtonDefaults.buttonColors(containerColor = p.accent, contentColor = p.onAccent),
            ) { Text(if (error != null) "Try again" else "Update", style = MaterialTheme.typography.titleSmall, color = p.onAccent) }
            Row(Modifier.fillMaxWidth()) {
                if (showNever) TextButton(onClick = onNever) { Text("Don't show again", color = p.textDim) }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("Later", color = p.text) }
            }
        }
    }
}
