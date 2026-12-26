package com.dayflow.app.integrations.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import android.text.format.DateUtils
import android.view.View
import android.widget.RemoteViews
import com.dayflow.app.DayflowApplication
import com.dayflow.app.MainActivity
import com.dayflow.app.R
import com.dayflow.app.core.util.DayInsights
import com.dayflow.app.domain.repository.PrefKeys
import com.dayflow.app.integrations.notification.NotificationHelper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * Homescreen widget: the next three items plus a quick-add button.
 * Redrawn by [DayflowApplication] on data changes and by the system every 30 minutes.
 */
class DayflowWidgetProvider : AppWidgetProvider() {

    // shortcut: past items and calendar-only changes can lag up to 30 min; schedule alarms if that bothers.
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val app = context.applicationContext as DayflowApplication
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                runCatching { refresh(app) }
            } finally {
                pending.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != ACTION_COMPLETE_TASK) return super.onReceive(context, intent)
        val taskId = intent.data?.lastPathSegment ?: return
        val app = context.applicationContext as DayflowApplication
        val pending = goAsync()
        app.applicationScope.launch {
            try {
                runCatching {
                    WidgetItems.completeIfOpen(taskId, { app.repository.observeTasks().first() }, app.repository::toggleTask)
                    refresh(app)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        private const val ACTION_COMPLETE_TASK = "com.dayflow.app.widget.COMPLETE_TASK"

        private class Row(val row: Int, val done: Int, val title: Int, val time: Int)

        private val rows = listOf(
            Row(R.id.widget_row1, R.id.widget_done1, R.id.widget_title1, R.id.widget_when1),
            Row(R.id.widget_row2, R.id.widget_done2, R.id.widget_title2, R.id.widget_when2),
            Row(R.id.widget_row3, R.id.widget_done3, R.id.widget_title3, R.id.widget_when3)
        )

        suspend fun refresh(app: DayflowApplication) {
            val manager = AppWidgetManager.getInstance(app)
            val ids = manager.getAppWidgetIds(ComponentName(app, DayflowWidgetProvider::class.java))
            if (ids.isEmpty()) return

            val now = System.currentTimeMillis()
            val stored = app.repository.observeEvents().first()
            val external = if (app.preferencesRepository.boolPref(PrefKeys.CALENDAR_SYNC, true).first()) {
                val from = now - DateUtils.DAY_IN_MILLIS
                app.calendarService.readEvents(from, now + 8 * DateUtils.DAY_IN_MILLIS, stored.mapNotNull { it.calendarEventId }.toSet())
            } else emptyList()
            val routines = app.personalRepository.routines()
            val tomorrow = Calendar.getInstance().apply { timeInMillis = now; add(Calendar.DAY_OF_YEAR, 1) }.timeInMillis
            val items = WidgetItems.upcoming(
                stored + external + DayInsights.routinesToday(routines, now) + DayInsights.routinesToday(routines, tomorrow),
                app.repository.observeTasks().first(),
                app.repository.observeReminders().first(),
                now
            )
            manager.updateAppWidget(ids, render(app, items, app.preferencesRepository.getLanguage().first()))
        }

        private fun render(context: Context, items: List<WidgetItem>, language: String): RemoteViews {
            val text = NotificationHelper.localized(context, language)
            val locale = Locale.forLanguageTag(language)
            val views = RemoteViews(context.packageName, R.layout.widget_dayflow)
            rows.forEachIndexed { i, ids ->
                val item = items.getOrNull(i)
                views.setViewVisibility(ids.row, if (item == null) View.GONE else View.VISIBLE)
                if (item != null) {
                    views.setTextViewText(ids.title, item.title)
                    views.setTextViewText(ids.time, whenLabel(item, locale))
                }
                views.setViewVisibility(ids.done, if (item?.taskId == null) View.GONE else View.VISIBLE)
                item?.taskId?.let { id ->
                    views.setContentDescription(ids.done, text.getString(R.string.widget_complete_task, item.title))
                    views.setOnClickPendingIntent(ids.done, completeTask(context, id))
                }
            }
            views.setViewVisibility(R.id.widget_empty, if (items.isEmpty()) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.widget_empty, text.getString(R.string.today_empty_title))
            views.setContentDescription(R.id.widget_add, text.getString(R.string.widget_quick_add))
            views.setOnClickPendingIntent(android.R.id.background, openApp(context, MainActivity.ACTION_WIDGET_OPEN))
            views.setOnClickPendingIntent(R.id.widget_add, openApp(context, MainActivity.ACTION_QUICK_ADD))
            return views
        }

        private fun whenLabel(item: WidgetItem, locale: Locale): String {
            val millis = item.millis ?: return ""
            val skeleton = when {
                !item.hasTime -> "EEEdMMM"
                DateUtils.isToday(millis) -> "Hm"
                else -> "EEEdMMMHm"
            }
            return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(millis)
        }

        // The task id in the data URI gives every task its own PendingIntent.
        private fun completeTask(context: Context, taskId: String): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            Intent(context, DayflowWidgetProvider::class.java)
                .setAction(ACTION_COMPLETE_TASK)
                .setData(Uri.Builder().scheme("dayflow").authority("task").appendPath(taskId).build()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        // The distinct action keeps these PendingIntents apart from the notification ones.
        private fun openApp(context: Context, action: String): PendingIntent = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java)
                .setAction(action)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
