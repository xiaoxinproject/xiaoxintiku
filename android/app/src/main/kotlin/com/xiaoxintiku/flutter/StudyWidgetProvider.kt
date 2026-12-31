package com.xiaoxintiku.flutter

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

class StudyWidgetProvider : AppWidgetProvider() {
    companion object {
        const val PREFS_NAME = "xiaoxintiku_widget"
        const val KEY_TODAY = "today_count"
        const val KEY_GOAL = "daily_goal"
        const val KEY_WRONG = "wrong_count"
        const val KEY_BANKS = "bank_count"

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, StudyWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            for (id in ids) {
                updateOne(context, manager, id)
            }
        }

        private fun updateOne(
            context: Context,
            manager: AppWidgetManager,
            appWidgetId: Int
        ) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val today = prefs.getInt(KEY_TODAY, 0)
            val goal = prefs.getInt(KEY_GOAL, 30).coerceAtLeast(1)
            val wrong = prefs.getInt(KEY_WRONG, 0)
            val banks = prefs.getInt(KEY_BANKS, 0)
            val percent = ((today.toFloat() / goal.toFloat()) * 100f).toInt().coerceIn(0, 100)

            val views = RemoteViews(context.packageName, R.layout.study_widget)
            views.setTextViewText(R.id.widget_today_progress, "$today/$goal")
            views.setTextViewText(R.id.widget_wrong_count, "$wrong")
            views.setTextViewText(R.id.widget_bank_count, "$banks 个题库")
            views.setProgressBar(R.id.widget_progress_bar, 100, percent, false)

            val intent = Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widget_root, pendingIntent)

            manager.updateAppWidget(appWidgetId, views)
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        for (appWidgetId in appWidgetIds) {
            updateOne(context, appWidgetManager, appWidgetId)
        }
    }
}
