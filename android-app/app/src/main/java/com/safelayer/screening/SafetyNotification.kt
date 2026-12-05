package com.safelayer.screening

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.safelayer.MainActivity

fun safetyNotification(context: Context, title: String, text: String, id: Int) {
    val manager = context.getSystemService(NotificationManager::class.java)
    val channel = "safety_alerts"
    manager.createNotificationChannel(NotificationChannel(channel, "Safety alerts", NotificationManager.IMPORTANCE_HIGH))
    val open = PendingIntent.getActivity(context, 0, Intent(context, MainActivity::class.java),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val notification = Notification.Builder(context, channel)
        .setSmallIcon(android.R.drawable.ic_dialog_alert).setContentTitle(title).setContentText(text)
        .setVisibility(Notification.VISIBILITY_PRIVATE).setAutoCancel(true).setContentIntent(open).build()
    runCatching { manager.notify(id, notification) }
}
