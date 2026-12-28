/*
 * The built-in updater, the same one Aquilo and Vigil use. Zenith checks GitHub for a newer release,
 * downloads its APK and hands it to Android's installer. Releases are signed with the same key,
 * so they install over the top and keep your settings.
 *
 * When it checks:
 *   - on app open, if "Check for updates when the app opens" is on (AppSettings.checkUpdates),
 *     at most once every [AUTO_CHECK_GAP_MS] so GitHub's limit of 60 requests an hour per
 *     address is never close;
 *   - whenever "Check for updates now" is tapped in Settings.
 *
 * The popup's "Don't show again" turns checkUpdates off; Settings turns it back on.
 */
package io.github.lionblaze55.zenith.update

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.lionblaze55.zenith.data.AppSettings
import java.io.File
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Checks GitHub for new releases, downloads them and opens the installer. */
object AppUpdater {
    /** The GitHub repository releases come from. A fork has to change this, or it will offer Zenith's updates. */
    const val REPO = "lionblaze55/zenith"

    /** Shortest time between automatic checks. */
    const val AUTO_CHECK_GAP_MS = 6 * 3_600_000L

    /** A release on GitHub. [apkUrl] is its APK download, [pageUrl] its release page. */
    data class Release(val version: String, val notes: String, val apkUrl: String, val pageUrl: String, val size: Long)

    private const val PREFS = "updater"

    /** The installed version name, like "0.1.0". */
    fun installedVersion(ctx: Context): String =
        runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull().orEmpty()

    /**
     * True if version [remote] is newer than [local]. Compares number by number, so 1.10.0 is
     * newer than 1.9.2. A leading "v" is ignored.
     */
    fun isNewer(remote: String, local: String): Boolean {
        /** "v1.3.6" as [1, 3, 6]. */
        fun parts(v: String) = v.trim().removePrefix("v").split('.', '-').map { it.toIntOrNull() ?: 0 }
        val a = parts(remote)
        val b = parts(local)
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x > y
        }
        return false
    }

    /** True if it's time for an automatic check: the setting is on and the last check is old. */
    fun shouldAutoCheck(ctx: Context, settings: AppSettings): Boolean {
        if (!settings.checkUpdates) return false
        val last = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("lastCheck", 0)
        return System.currentTimeMillis() - last > AUTO_CHECK_GAP_MS
    }

    /** The latest release on GitHub, or null if it has no APK. Throws if GitHub can't be reached. */
    suspend fun latest(ctx: Context): Release? {
        val json = JSONObject(get("https://api.github.com/repos/$REPO/releases/latest"))
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong("lastCheck", System.currentTimeMillis()).apply()
        val assets = json.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val a = assets.getJSONObject(i)
            if (a.optString("name").endsWith(".apk")) {
                return Release(
                    version = json.optString("tag_name").removePrefix("v"),
                    notes = cleanNotes(json.optString("body")),
                    apkUrl = a.getString("browser_download_url"),
                    pageUrl = json.optString("html_url"),
                    size = a.optLong("size"),
                )
            }
        }
        return null
    }

    /** When GitHub was last asked (epoch ms), 0 if never. Shown in Settings. */
    fun lastChecked(ctx: Context): Long = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getLong("lastCheck", 0)

    /** True if Android lets Zenith open the installer (the "Install unknown apps" switch). */
    fun canInstall(ctx: Context): Boolean = ctx.packageManager.canRequestPackageInstalls()

    /** The newer release, or null if this is the latest. */
    suspend fun newer(ctx: Context): Release? = latest(ctx)?.takeIf { isNewer(it.version, installedVersion(ctx)) }

    /**
     * Release notes as plain text. Lines the changelog wrapped are joined back up, markdown
     * headings, bold and links are removed, and the install footer is dropped (it's for people
     * reading the release page, not the app).
     */
    fun cleanNotes(md: String): String {
        val lines = mutableListOf<String>()
        for (raw in md.lines()) {
            if (raw.trimStart().startsWith("**Install")) break
            val wrapped = raw.startsWith("  ") && raw.isNotBlank() && lines.isNotEmpty() && lines.last().isNotBlank()
            val t = raw.trim().trimStart('#').trim()
                .replace("**", "").replace(Regex("\\[([^]]+)]\\([^)]+\\)"), "$1")
                .let { if (it.startsWith("- ") || it.startsWith("* ")) "• " + it.drop(2) else it }
            if (wrapped) lines[lines.lastIndex] = lines.last() + " " + t else lines += t
        }
        return lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }

    /**
     * Downloads [r]'s APK into the app's cache, calling [progress] with 0..1 as it goes.
     * Returns the file. Old downloads are removed first.
     */
    suspend fun download(ctx: Context, r: Release, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
        val dir = File(ctx.cacheDir, "updates")
        dir.mkdirs()
        dir.listFiles()?.forEach { it.delete() }
        val out = File(dir, "Zenith-${r.version}.apk")
        val conn = URL(r.apkUrl).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 15_000
            conn.readTimeout = 30_000
            conn.instanceFollowRedirects = true
            conn.setRequestProperty("User-Agent", USER_AGENT)
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            val total = conn.contentLengthLong.takeIf { it > 0 } ?: r.size
            conn.inputStream.use { input ->
                out.outputStream().use { output ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastShown = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        output.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val percent = (done * 100 / total).toInt()
                            if (percent != lastShown) {
                                lastShown = percent
                                withContext(Dispatchers.Main) { progress(done.toFloat() / total) }
                            }
                        }
                    }
                }
            }
            out
        } finally { conn.disconnect() }
    }

    /**
     * Hands a downloaded APK to Android's installer, which asks the user to confirm. The first
     * time, Android also asks to allow Zenith to install apps and offers a switch for it.
     */
    fun install(ctx: Context, apk: File) {
        val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", apk)
        ctx.startActivity(Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    private const val USER_AGENT = "Zenith (FOSS Android app; github.com/lionblaze55/zenith)"

    /** Downloads [url] as text. Throws on network errors and non-2xx responses. */
    private suspend fun get(url: String): String = withContext(Dispatchers.IO) {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 12_000
            conn.readTimeout = 15_000
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            if (conn.responseCode !in 200..299) throw IOException("HTTP ${conn.responseCode}")
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }
}
