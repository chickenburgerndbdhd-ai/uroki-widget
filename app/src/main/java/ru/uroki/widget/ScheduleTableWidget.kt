package ru.uroki.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

/** Третий виджет: только большая таблица расписания на неделю. Рисует его ScheduleWidget.refresh. */
class ScheduleTableWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        ScheduleWidget.refresh(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        ScheduleWidget.refresh(context)
    }

    override fun onDisabled(context: Context) {
        ScheduleWidget.refresh(context)
    }
}
