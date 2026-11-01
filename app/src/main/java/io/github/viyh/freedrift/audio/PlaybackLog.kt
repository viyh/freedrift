package io.github.viyh.freedrift.audio

import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.util.Log
import androidx.annotation.RequiresApi
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * On-device record of what started, paused, or stopped playback, so "it went quiet at
 * 3am" can be traced to a cause: headphones dropping, another app's audio, a headset
 * button, or the system killing the app. Kept in app storage; nothing leaves the phone.
 */
object PlaybackLog {
    private const val TAG = "FreeDrift"
    private const val FILE = "playback_log.txt"
    private const val MAX_ENTRIES = 500
    private const val TRIM_AT_BYTES = 96 * 1024L
    private const val PREFS = "playback_log"
    private const val KEY_LAST_EXIT_SEEN = "last_exit_seen"

    data class Entry(val at: Long, val message: String)

    private val timeFormat = DateTimeFormatter.ofPattern("EEE MMM d, HH:mm:ss")

    @Synchronized
    fun add(context: Context, message: String, at: Long = System.currentTimeMillis()) {
        Log.i(TAG, message)
        runCatching {
            val file = file(context)
            file.appendText("$at\t${message.replace('\n', ' ')}\n")
            if (file.length() > TRIM_AT_BYTES) {
                file.writeText(file.readLines().takeLast(MAX_ENTRIES).joinToString("\n", postfix = "\n"))
            }
        }
    }

    /** Newest first. */
    @Synchronized
    fun entries(context: Context): List<Entry> = runCatching {
        val file = file(context)
        if (!file.exists()) return@runCatching emptyList()
        file.readLines()
            .mapNotNull { line ->
                val tab = line.indexOf('\t')
                val at = line.substring(0, tab.coerceAtLeast(0)).toLongOrNull() ?: return@mapNotNull null
                Entry(at, line.substring(tab + 1))
            }
            .sortedByDescending { it.at }
    }.getOrDefault(emptyList())

    @Synchronized
    fun clear(context: Context) {
        file(context).delete()
    }

    fun formatTime(at: Long): String =
        timeFormat.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))

    fun export(entries: List<Entry>): String =
        entries.joinToString("\n") { "${formatTime(it.at)}  ${it.message}" }

    /**
     * Logs how earlier app processes ended, when Android recorded it (Android 11+). If the
     * system kills or crashes the app overnight, this is the only trace left behind.
     */
    fun recordProcessExits(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val lastSeen = prefs.getLong(KEY_LAST_EXIT_SEEN, 0L)
        val exits = runCatching {
            context.getSystemService(ActivityManager::class.java)
                .getHistoricalProcessExitReasons(context.packageName, 0, 16)
        }.getOrNull() ?: return
        exits.filter { it.timestamp > lastSeen }
            // Being reclaimed while idle in the background is routine. Dying while on screen
            // or while holding a playback session is what's worth knowing about.
            .filter { it.importance < ActivityManager.RunningAppProcessInfo.IMPORTANCE_CACHED }
            .sortedBy { it.timestamp }
            .forEach { add(context, "App process ended: ${describe(it)}", at = it.timestamp) }
        exits.maxOfOrNull { it.timestamp }?.let {
            prefs.edit().putLong(KEY_LAST_EXIT_SEEN, it).apply()
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun describe(info: ApplicationExitInfo): String {
        val reason = when (info.reason) {
            ApplicationExitInfo.REASON_LOW_MEMORY -> "killed by the system to free memory"
            ApplicationExitInfo.REASON_CRASH -> "crashed"
            ApplicationExitInfo.REASON_CRASH_NATIVE -> "crashed (native code)"
            ApplicationExitInfo.REASON_ANR -> "stopped responding"
            ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "killed for using too many resources"
            ApplicationExitInfo.REASON_USER_REQUESTED -> "stopped on request (force stop, or removed from recents)"
            ApplicationExitInfo.REASON_USER_STOPPED -> "stopped by the user"
            ApplicationExitInfo.REASON_SIGNALED -> "killed (signal ${info.status})"
            ApplicationExitInfo.REASON_EXIT_SELF -> "exited"
            ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "restarted after a permission change"
            ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "killed because a process it depends on died"
            ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "failed to start"
            ApplicationExitInfo.REASON_FREEZER -> "frozen by the system"
            ApplicationExitInfo.REASON_PACKAGE_UPDATED -> "app was updated"
            ApplicationExitInfo.REASON_PACKAGE_STATE_CHANGE -> "app was disabled or changed"
            ApplicationExitInfo.REASON_OTHER -> "killed by the system"
            else -> "ended (reason ${info.reason})"
        }
        val state = when (info.importance) {
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND -> "app was on screen"
            ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND_SERVICE -> "playback session was active"
            else -> "importance ${info.importance}"
        }
        val detail = info.description?.takeIf { it.isNotBlank() }?.let { "; $it" }.orEmpty()
        return "$reason ($state$detail)"
    }

    private fun file(context: Context) = File(context.filesDir, FILE)
}
