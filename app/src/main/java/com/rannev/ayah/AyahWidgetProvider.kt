package com.rannev.ayah

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class AyahWidgetProvider : AppWidgetProvider() {
    companion object {
        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, AyahWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            if (ids.isNotEmpty()) AyahWidgetProvider().onUpdate(context, manager, ids)
        }

        private fun refresh(context: Context, manager: AppWidgetManager, widgetId: Int) {
            val prefs = context.getSharedPreferences("ayah", Context.MODE_PRIVATE)
            val language = prefs.getString("language", "ru") ?: "ru"
            val currentNumber = prefs.getInt("lastAyah", 1).coerceIn(1, 6236)
            val frequency = prefs.getString("frequency", "off") ?: "off"
            val reminder = when (frequency) {
                "hourly" -> when (language) {
                    "en" -> "Reminder · every hour"
                    "ar" -> "تذكير · كل ساعة"
                    else -> "Напоминание · каждый час"
                }
                "daily" -> when (language) {
                    "en" -> "Daily reminder"
                    "ar" -> "تذكير يومي"
                    else -> "Ежедневное напоминание"
                }
                else -> when (language) {
                    "en" -> "Reminders are off"
                    "ar" -> "التذكيرات متوقفة"
                    else -> "Напоминания выключены"
                }
            }
            val headline = when (language) {
                "en" -> "A quieter moment."
                "ar" -> "لحظة هادئة."
                else -> "Небольшая пауза."
            }

            val views = RemoteViews(context.packageName, R.layout.widget_ayah)
            views.setTextViewText(
                R.id.widgetEyebrow,
                when (language) {
                    "en" -> "AYAH  /  AYAH OF THE DAY"
                    "ar" -> "AYAH  /  آية اليوم"
                    else -> "AYAH  /  АЯТ ДНЯ"
                }
            )
            views.setTextViewText(R.id.widgetHeadline, headline)
            views.setTextViewText(
                R.id.widgetArabic,
                prefs.getString(
                    "dailyWidgetArabic",
                    prefs.getString("widgetArabic", "بِسْمِ اللَّهِ الرَّحْمَٰنِ الرَّحِيمِ")
                )
            )
            views.setTextViewText(
                R.id.widgetTranslation,
                prefs.getString(
                    "dailyWidgetTranslation",
                    prefs.getString("widgetTranslation", reminder)
                )
            )
            views.setTextViewText(
                R.id.widgetReference,
                prefs.getString(
                    "dailyWidgetReference",
                    prefs.getString("widgetReference", "AYAH " + currentNumber)
                )
            )
            views.setTextViewText(R.id.widgetReminder, reminder)
            views.setProgressBar(R.id.widgetProgress, 6236, currentNumber, false)
            views.setTextViewText(R.id.widgetProgressLabel, currentNumber.toString() + " / 6,236")

            val openIntent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                widgetId,
                openIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, pending)
            manager.updateAppWidget(widgetId, views)
        }
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        ids.forEach { refresh(context, manager, it) }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == Intent.ACTION_LOCALE_CHANGED) updateAll(context)
    }
}
