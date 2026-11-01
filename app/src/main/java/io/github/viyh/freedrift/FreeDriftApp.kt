package io.github.viyh.freedrift

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import io.github.viyh.freedrift.audio.PlaybackLog

class FreeDriftApp : Application() {
    override fun onCreate() {
        super.onCreate()
        logCrashes()
        PlaybackLog.recordProcessExits(this)
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_PLAYBACK,
            getString(R.string.channel_playback),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            setShowBadge(false)
            setSound(null, null)
            enableVibration(false)
        }
        nm.createNotificationChannel(channel)
    }

    /** Puts uncaught exceptions in the playback log; Android's exit record only says "crashed". */
    private fun logCrashes() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching {
                val where = e.stackTrace.firstOrNull()
                    ?.let { " at ${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
                    .orEmpty()
                PlaybackLog.add(this, "Crash: ${e.javaClass.simpleName}: ${e.message}$where")
            }
            previous?.uncaughtException(thread, e)
        }
    }

    companion object {
        const val CHANNEL_PLAYBACK = "playback"
        const val NOTIF_ID = 1001
    }
}
