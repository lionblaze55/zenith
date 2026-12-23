/*
 * Shown when something is broken: the sky can't be drawn, its data can't be read, or Zenith crashed
 * last time. Says so in plain words and lets you copy the details for a bug report. Settings opens
 * the same page for reporting anything else.
 */
package io.github.lionblaze55.zenith.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.lionblaze55.zenith.report.BugReport

/** Covers everything. [problem] goes in the report; [action] is the way out, like "Try again". */
@Composable
fun ProblemScreen(title: String, message: String, problem: String? = null, action: Pair<String, () -> Unit>? = null) {
    val p = LocalPalette.current
    Column(Modifier.fillMaxSize().background(p.page).quietClick {}.statusBarsPadding().navigationBarsPadding().padding(24.dp)) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = p.text)
        ReportBody(message, problem, action)
    }
}

/** Settings › Report a problem. */
@Composable
fun ReportPage(onClose: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 16.dp).padding(bottom = 16.dp)) {
        PageHeader("Report a problem", null, onClose)
        ReportBody("Copy these details, then paste them into a new issue on GitHub and say what happened.")
    }
}

@Composable
private fun ColumnScope.ReportBody(message: String, problem: String? = null, action: Pair<String, () -> Unit>? = null) {
    val p = LocalPalette.current
    val ctx = LocalContext.current
    val report = remember(problem) { BugReport.text(ctx, problem) }
    val shape = RoundedCornerShape(16.dp)
    Text(message, style = MaterialTheme.typography.bodyMedium, color = p.textDim, modifier = Modifier.padding(vertical = 12.dp))
    Box(
        Modifier.weight(1f).fillMaxWidth().clip(shape).background(p.chip).border(1.dp, p.stroke, shape)
            .verticalScroll(rememberScrollState()).padding(14.dp),
    ) {
        Text(report, style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace), color = p.text)
    }
    Text("This is everything it says. Your location isn't in it, and nothing is sent unless you send it.",
        style = MaterialTheme.typography.bodySmall, color = p.textDim, modifier = Modifier.padding(vertical = 12.dp))
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        WideButton("Copy details", main = true) { copy(ctx, report) }
        WideButton("Open GitHub") { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(BugReport.ISSUES))) }
        action?.let { (label, run) -> WideButton(label, onClick = run) }
    }
}

private fun copy(ctx: Context, text: String) {
    ctx.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("Zenith", text))
    // Android 13 and up says so itself.
    if (Build.VERSION.SDK_INT < 33) Toast.makeText(ctx, "Copied", Toast.LENGTH_SHORT).show()
}

/** A button as wide as the page. [main]: the one most people want. */
@Composable
fun WideButton(label: String, main: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Box(
        Modifier.fillMaxWidth().clip(CircleShape).background(if (main) p.accent else p.chip)
            .clickable(onClick = onClick).padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.titleSmall, color = if (main) p.onAccent else p.text) }
}
