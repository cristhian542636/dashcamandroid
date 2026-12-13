package dev.localdashcam.recording

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import dev.localdashcam.MainActivity
import dev.localdashcam.R
import dev.localdashcam.util.Permissions

object Notifications {
    const val CHANNEL_RECORDING = "recording"
    const val CHANNEL_ALERTS = "alerts"
    const val ID_RECORDING = 1
    const val ID_ALERT = 2

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RECORDING, "Grabación", NotificationManager.IMPORTANCE_LOW).apply {
                description = "Notificación fija mientras la dashcam graba"
                setShowBadge(false)
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALERTS, "Avisos", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "Grabación interrumpida, temperatura alta, almacenamiento lleno"
            },
        )
    }

    private fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context, 0,
        Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun serviceAction(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getService(
            context, requestCode,
            Intent(context, RecordingService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    fun recording(context: Context, text: String): Notification =
        NotificationCompat.Builder(context, CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Dashcam grabando")
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context))
            .addAction(0, "Proteger clip", serviceAction(context, RecordingService.ACTION_LOCK, 1))
            .addAction(0, "Detener", serviceAction(context, RecordingService.ACTION_STOP, 2))
            .build()

    /** Aviso importante (no fijo). Tocarlo abre la app. */
    fun alert(context: Context, title: String, text: String) {
        if (!Permissions.hasNotifications(context)) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openAppIntent(context))
            .build()
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(ID_ALERT, n)
    }

    fun updateRecording(context: Context, text: String) {
        if (!Permissions.hasNotifications(context)) return
        @Suppress("MissingPermission")
        NotificationManagerCompat.from(context).notify(ID_RECORDING, recording(context, text))
    }
}
