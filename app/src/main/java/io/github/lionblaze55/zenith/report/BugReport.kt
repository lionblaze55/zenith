/*
 * What goes into a bug report: which Zenith, which phone, and what went wrong. Nothing is ever
 * sent anywhere. The Problem page (ui/ProblemPage.kt) shows it, with a button to copy it.
 */
package io.github.lionblaze55.zenith.report

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import io.github.lionblaze55.zenith.update.AppUpdater
import java.io.File
import java.time.Instant
import java.util.concurrent.ConcurrentLinkedQueue

object BugReport {
    /** Where to report a problem: a new issue with the bug form. */
    const val ISSUES = "https://github.com/${AppUpdater.REPO}/issues/new?template=bug.md"

    /** The graphics chip and driver, filled in by the GL view. */
    @Volatile var graphics = "not started"

    /** What [note] wrote down since Zenith opened. */
    private val notes = ConcurrentLinkedQueue<String>()
    private lateinit var crashFile: File

    /** Call once, first thing: from now on a crash is written down before the app closes. */
    fun start(context: Context) {
        crashFile = File(context.filesDir, "last-crash.txt")
        val android = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                crashFile.writeText("${Instant.now()}, thread ${thread.name}\n${trace(error)}")
            } finally {
                android?.uncaughtException(thread, error)
            }
        }
    }

    /** What the last crash left behind, until [forgetCrash]. */
    fun lastCrash(): String? = crashFile.takeIf { it.exists() }?.readText()

    fun forgetCrash() {
        crashFile.delete()
    }

    /** Writes down something that failed but that Zenith can do without. */
    fun note(what: String, error: Throwable) {
        Log.w("Zenith", what, error)
        if (notes.size < 20) notes += "$what: $error"
    }

    /** The whole report. [problem] is what's wrong right now, if something is. It never includes your location. */
    fun text(context: Context, problem: String? = null): String = buildString {
        appendLine("Zenith ${AppUpdater.installedVersion(context)}")
        appendLine("${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Graphics: $graphics")
        section("Problem", problem)
        section("Last crash", lastCrash())
        section("Closed by Android", closedByAndroid(context).joinToString("\n"))
        section("Also failed", notes.joinToString("\n"))
    }.trim()

    /** An error with the places in the code it went through. */
    fun trace(error: Throwable): String = error.stackTraceToString().take(8000)

    private fun StringBuilder.section(title: String, body: String?) {
        if (!body.isNullOrBlank()) appendLine().appendLine("$title:").appendLine(body.trim())
    }

    /** Crashes that never reach our handler, like one inside the graphics driver. Android 11 and up remembers them. */
    private fun closedByAndroid(context: Context): List<String> {
        if (Build.VERSION.SDK_INT < 30) return emptyList()
        val kinds = mapOf(
            ApplicationExitInfo.REASON_CRASH to "crash",
            ApplicationExitInfo.REASON_CRASH_NATIVE to "native crash",
            ApplicationExitInfo.REASON_ANR to "stopped responding",
            ApplicationExitInfo.REASON_LOW_MEMORY to "out of memory",
        )
        val exits = runCatching {
            context.getSystemService(ActivityManager::class.java).getHistoricalProcessExitReasons(null, 0, 10)
        }.getOrDefault(emptyList())
        return exits.mapNotNull { e ->
            kinds[e.reason]?.let { kind -> "${Instant.ofEpochMilli(e.timestamp)} $kind ${e.description.orEmpty()}".trim() }
        }
    }
}
