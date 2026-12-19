package dev.decaf.launcher.core.feed

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat

object NoteReminderScheduler {

    const val CHANNEL_ID = "decaf_note_reminders"
    const val CHANNEL_NAME = "便签提醒"
    const val EXTRA_NOTE_ID = "extra_note_id"
    const val EXTRA_NOTE_CONTENT = "extra_note_content"

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) return false
        }
        return runCatching {
            NotificationManagerCompat.from(context).areNotificationsEnabled()
        }.getOrDefault(true)
    }

    fun ensureNotificationChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                val channel = NotificationChannel(
                    CHANNEL_ID,
                    CHANNEL_NAME,
                    NotificationManager.IMPORTANCE_DEFAULT,
                ).apply {
                    description = "负一屏便签定时提醒"
                }
                manager.createNotificationChannel(channel)
            }
        }
    }

    fun scheduleReminder(
        context: Context,
        noteId: String,
        content: String,
        triggerAtMs: Long,
        nowMs: Long = System.currentTimeMillis(),
    ): Boolean {
        if (noteId.isBlank() || content.isBlank()) return false
        if (triggerAtMs <= nowMs) {
            cancelReminder(context, noteId)
            return false
        }

        ensureNotificationChannel(context)
        val alarmManager = runCatching {
            context.getSystemService(AlarmManager::class.java)
        }.getOrNull() ?: return false

        val pendingIntent = buildPendingIntent(
            context = context,
            noteId = noteId,
            content = content,
            flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        ) ?: return false

        return runCatching {
            alarmManager.setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP,
                triggerAtMs,
                pendingIntent,
            )
            true
        }.getOrDefault(false)
    }

    fun cancelReminder(context: Context, noteId: String) {
        if (noteId.isBlank()) return
        val alarmManager = runCatching {
            context.getSystemService(AlarmManager::class.java)
        }.getOrNull()
        val pendingIntent = buildPendingIntent(
            context = context,
            noteId = noteId,
            content = "",
            flags = PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE,
        )
        if (pendingIntent != null) {
            runCatching { alarmManager?.cancel(pendingIntent) }
            runCatching { pendingIntent.cancel() }
        }
    }

    fun notificationIdFor(noteId: String): Int =
        (noteId.hashCode() and 0x7FFFFFFF).coerceAtLeast(1)

    private fun buildPendingIntent(
        context: Context,
        noteId: String,
        content: String,
        flags: Int,
    ): PendingIntent? = runCatching {
        val intent = Intent(context.applicationContext, NoteReminderReceiver::class.java).apply {
            putExtra(EXTRA_NOTE_ID, noteId)
            putExtra(EXTRA_NOTE_CONTENT, content)
        }
        PendingIntent.getBroadcast(
            context.applicationContext,
            notificationIdFor(noteId),
            intent,
            flags,
        )
    }.getOrNull()
}
