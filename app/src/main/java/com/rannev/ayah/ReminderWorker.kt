package com.rannev.ayah

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

class ReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val prefs = applicationContext.getSharedPreferences("ayah", Context.MODE_PRIVATE)
        val language = prefs.getString("language", "ru") ?: "ru"
        val title = when (language) {
            "en" -> "A moment for an ayah"
            "ar" -> "لحظة مع آية"
            else -> "Время для одного аята"
        }
        val reference = prefs.getString("dailyWidgetReference", "").orEmpty()
        val body = when (language) {
            "en" -> "Today's ayah is ready" + if (reference.isBlank()) "." else " · " + reference
            "ar" -> "آية اليوم بانتظارك" + if (reference.isBlank()) "." else " · " + reference
            else -> "Аят дня уже ждёт" + if (reference.isBlank()) "." else " · " + reference
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                MainActivity.NOTIFICATION_CHANNEL_ID,
                "AYAH reading reminders",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            applicationContext.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
        val pending = PendingIntent.getActivity(
            applicationContext,
            11,
            Intent(applicationContext, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(applicationContext, MainActivity.NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        return try {
            NotificationManagerCompat.from(applicationContext).notify(11, notification)
            AyahWidgetProvider.updateAll(applicationContext)
            Result.success()
        } catch (_: SecurityException) {
            Result.success()
        }
    }
}
