package com.xiaoxintiku.flutter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.view.View
import android.widget.RemoteViews
import org.json.JSONArray
import org.json.JSONObject

/**
 * 桌面「微复习 · 今日一题」可交互小组件 + 通知栏直接答题卡片。
 * 作答结果写入 SharedPreferences 待回放队列，下次打开 App 自动同步到 FSRS 与今日打卡。
 */
class MicroReviewWidgetProvider : AppWidgetProvider() {
    companion object {
        const val PREFS_NAME = StudyWidgetProvider.PREFS_NAME
        const val KEY_QUEUE = "micro_review_queue"
        const val KEY_INDEX = "micro_review_index"
        const val KEY_SELECTED = "micro_review_selected"
        const val KEY_PENDING_ANSWERS = "micro_review_pending_answers"

        const val ACTION_ANSWER = "com.xiaoxintiku.flutter.MICRO_REVIEW_ANSWER"
        const val ACTION_NEXT = "com.xiaoxintiku.flutter.MICRO_REVIEW_NEXT"
        const val EXTRA_OPTION = "option_index"
        const val EXTRA_FROM_NOTIFY = "from_notify"

        private const val CHANNEL_ID = "micro_review_channel"
        private const val NOTIFY_ID = 2906
        private val OPT_IDS = intArrayOf(R.id.mr_opt_a, R.id.mr_opt_b, R.id.mr_opt_c, R.id.mr_opt_d)
        private val OPT_LABELS = arrayOf("A", "B", "C", "D")

        fun syncQueue(context: Context, queueJson: String) {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val prevIndex = prefs.getInt(KEY_INDEX, 0)
            val arr = try {
                JSONArray(queueJson)
            } catch (_: Exception) {
                JSONArray()
            }
            val safeIndex = if (arr.length() > 0) prevIndex.coerceIn(0, arr.length() - 1) else 0
            prefs.edit()
                .putString(KEY_QUEUE, arr.toString())
                .putInt(KEY_INDEX, safeIndex)
                .apply()
            updateAll(context)
        }

        fun drainPendingAnswers(context: Context): String {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val raw = prefs.getString(KEY_PENDING_ANSWERS, "[]") ?: "[]"
            prefs.edit().putString(KEY_PENDING_ANSWERS, "[]").apply()
            return raw
        }

        fun updateAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(
                ComponentName(context, MicroReviewWidgetProvider::class.java)
            )
            if (ids.isEmpty()) return
            val views = buildViews(context, fromNotification = false)
            for (id in ids) {
                manager.updateAppWidget(id, views)
            }
        }

        fun showNotification(context: Context): Boolean {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                val granted = context.checkSelfPermission(
                    android.Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) return false
            }

            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val arr = loadQueue(prefs)
            if (arr.length() == 0) return false
            val idx = prefs.getInt(KEY_INDEX, 0).coerceIn(0, arr.length() - 1)
            val item = arr.optJSONObject(idx) ?: return false

            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val ch = NotificationChannel(
                    CHANNEL_ID,
                    "微复习卡片",
                    NotificationManager.IMPORTANCE_DEFAULT
                ).apply {
                    description = "在通知栏直接完成 FSRS 今日微复习"
                    setShowBadge(false)
                }
                nm.createNotificationChannel(ch)
            }

            val openIntent = PendingIntent.getActivity(
                context,
                9100,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

            val customViews = buildViews(context, fromNotification = true)
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                @Suppress("DEPRECATION")
                Notification.Builder(context)
            }

            builder
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("微复习 · ${item.optString("bankTitle", "今日一题")}")
                .setContentText(item.optString("stem", ""))
                .setContentIntent(openIntent)
                .setCustomBigContentView(customViews)
                .setStyle(Notification.DecoratedCustomViewStyle())
                .setAutoCancel(false)
                .setOnlyAlertOnce(true)

            nm.notify(NOTIFY_ID, builder.build())
            return true
        }

        private fun loadQueue(prefs: android.content.SharedPreferences): JSONArray {
            return try {
                JSONArray(prefs.getString(KEY_QUEUE, "[]") ?: "[]")
            } catch (_: Exception) {
                JSONArray()
            }
        }

        private fun buildViews(context: Context, fromNotification: Boolean): RemoteViews {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val views = RemoteViews(context.packageName, R.layout.micro_review_widget)
            val arr = loadQueue(prefs)

            val openIntent = PendingIntent.getActivity(
                context,
                if (fromNotification) 9200 else 9201,
                Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.mr_badge, openIntent)
            views.setOnClickPendingIntent(R.id.mr_stem, openIntent)

            val nextIntent = PendingIntent.getBroadcast(
                context,
                if (fromNotification) 9310 else 9300,
                Intent(context, MicroReviewWidgetProvider::class.java).apply {
                    action = ACTION_NEXT
                    putExtra(EXTRA_FROM_NOTIFY, fromNotification)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.mr_next_btn, nextIntent)

            if (arr.length() == 0) {
                views.setTextViewText(R.id.mr_bank_title, "待同步")
                views.setTextViewText(R.id.mr_counter, "0/0")
                views.setTextViewText(R.id.mr_stem, "打开小新题库后自动同步微复习题目")
                views.setViewVisibility(R.id.mr_feedback, View.GONE)
                for (i in 0..3) {
                    views.setTextViewText(OPT_IDS[i], OPT_LABELS[i])
                    views.setInt(OPT_IDS[i], "setBackgroundResource", R.drawable.widget_opt_bg)
                }
                return views
            }

            val idx = prefs.getInt(KEY_INDEX, 0).coerceIn(0, arr.length() - 1)
            val selected = prefs.getInt(KEY_SELECTED, -1)
            val item = arr.optJSONObject(idx) ?: return views
            val bankTitle = item.optString("bankTitle", "题库")
            val stem = item.optString("stem", "")
            val correctIdx = item.optInt("correctIndex", 0).coerceIn(0, 3)
            val opts = item.optJSONArray("options") ?: JSONArray()

            views.setTextViewText(R.id.mr_bank_title, bankTitle)
            views.setTextViewText(R.id.mr_counter, "${idx + 1}/${arr.length()}")
            views.setTextViewText(R.id.mr_stem, stem)

            for (i in 0..3) {
                val optText = opts.optString(i, "")
                val label = if (optText.isNotEmpty()) "${OPT_LABELS[i]}. $optText" else OPT_LABELS[i]
                views.setTextViewText(OPT_IDS[i], label)
                val bgRes = when {
                    selected < 0 -> R.drawable.widget_opt_bg
                    i == correctIdx -> R.drawable.widget_opt_ok_bg
                    i == selected && selected != correctIdx -> R.drawable.widget_opt_err_bg
                    else -> R.drawable.widget_opt_bg
                }
                views.setInt(OPT_IDS[i], "setBackgroundResource", bgRes)
                views.setViewVisibility(OPT_IDS[i], if (i < opts.length() || opts.length() == 0) View.VISIBLE else View.INVISIBLE)

                val ansIntent = PendingIntent.getBroadcast(
                    context,
                    (if (fromNotification) 9410 else 9400) + i,
                    Intent(context, MicroReviewWidgetProvider::class.java).apply {
                        action = ACTION_ANSWER
                        putExtra(EXTRA_OPTION, i)
                        putExtra(EXTRA_FROM_NOTIFY, fromNotification)
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                views.setOnClickPendingIntent(OPT_IDS[i], ansIntent)
            }

            if (selected >= 0) {
                val ok = selected == correctIdx
                views.setViewVisibility(R.id.mr_feedback, View.VISIBLE)
                views.setTextViewText(
                    R.id.mr_feedback,
                    if (ok) "✓ 答对，已记录复习进度" else "✕ 正确答案：${OPT_LABELS[correctIdx]}"
                )
                views.setTextColor(
                    R.id.mr_feedback,
                    if (ok) 0xFF6EE7B7.toInt() else 0xFFFCA5A5.toInt()
                )
            } else {
                views.setViewVisibility(R.id.mr_feedback, View.GONE)
            }
            return views
        }

        private fun appendPendingAnswer(
            prefs: android.content.SharedPreferences,
            bankId: String,
            questionId: String,
            isCorrect: Boolean
        ) {
            val arr = try {
                JSONArray(prefs.getString(KEY_PENDING_ANSWERS, "[]") ?: "[]")
            } catch (_: Exception) {
                JSONArray()
            }
            arr.put(
                JSONObject().apply {
                    put("bankId", bankId)
                    put("questionId", questionId)
                    put("isCorrect", isCorrect)
                    put("ts", System.currentTimeMillis())
                }
            )
            prefs.edit().putString(KEY_PENDING_ANSWERS, arr.toString()).apply()
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        val fromNotify = intent.getBooleanExtra(EXTRA_FROM_NOTIFY, false)
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        when (intent.action) {
            ACTION_ANSWER -> {
                val arr = loadQueue(prefs)
                if (arr.length() == 0) return
                val idx = prefs.getInt(KEY_INDEX, 0).coerceIn(0, arr.length() - 1)
                val already = prefs.getInt(KEY_SELECTED, -1)
                if (already >= 0) return
                val chosen = intent.getIntExtra(EXTRA_OPTION, -1)
                if (chosen !in 0..3) return
                val item = arr.optJSONObject(idx) ?: return
                val correctIdx = item.optInt("correctIndex", 0).coerceIn(0, 3)
                prefs.edit().putInt(KEY_SELECTED, chosen).apply()
                appendPendingAnswer(
                    prefs,
                    item.optString("bankId", ""),
                    item.optString("questionId", ""),
                    chosen == correctIdx
                )
                updateAll(context)
                if (fromNotify) showNotification(context)
            }
            ACTION_NEXT -> {
                val arr = loadQueue(prefs)
                if (arr.length() == 0) return
                val nextIdx = (prefs.getInt(KEY_INDEX, 0) + 1) % arr.length()
                prefs.edit()
                    .putInt(KEY_INDEX, nextIdx)
                    .putInt(KEY_SELECTED, -1)
                    .apply()
                updateAll(context)
                if (fromNotify) showNotification(context)
            }
        }
    }

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        updateAll(context)
    }
}
