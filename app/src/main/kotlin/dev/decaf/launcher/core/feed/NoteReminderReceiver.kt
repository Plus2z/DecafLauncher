package dev.decaf.launcher.core.feed

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

class NoteReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val noteId = intent.getStringExtra(NoteReminderScheduler.EXTRA_NOTE_ID)
            ?.takeIf { it.isNotBlank() } ?: return
        val content = intent.getStringExtra(NoteReminderScheduler.EXTRA_NOTE_CONTENT)
            ?.trim()
            .orEmpty()
            .ifEmpty { "便签提醒" }

        if (!NoteReminderScheduler.hasNotificationPermission(context)) {
            return
        }

        NoteReminderScheduler.ensureNotificationChannel(context)

        val launchIntent = runCatching {
            context.packageManager.getLaunchIntentForPackage(context.packageName)?.apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            }
        }.getOrNull()

        val contentPendingIntent = launchIntent?.let {
            runCatching {
                android.app.PendingIntent.getActivity(
                    context,
                    NoteReminderScheduler.notificationIdFor(noteId),
                    it,
                    android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE,
                )
            }.getOrNull()
        }

        val notification = NotificationCompat.Builder(context, NoteReminderScheduler.CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle("便签提醒")
            .setContentText(content)
            .setStyle(NotificationCompat.BigTextStyle().bigText(content))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .apply {
                if (contentPendingIntent != null) {
                    setContentIntent(contentPendingIntent)
                }
            }
            .build()

        try {
            NotificationManagerCompat.from(context)
                .notify(NoteReminderScheduler.notificationIdFor(noteId), notification)
        } catch (_: SecurityException) {
            // Notification permission may have been revoked concurrently.
        } catch (_: Throwable) {
            // Best-effort notification delivery.
        }
    }
}
