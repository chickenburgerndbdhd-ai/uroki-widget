package ru.uroki.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.os.Bundle

/** Второй виджет: то же, что и первый, плюс таблица всей недели внизу. Рисует его ScheduleWidget.refresh. */
class ScheduleWeekWidget : AppWidgetProvider() {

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
