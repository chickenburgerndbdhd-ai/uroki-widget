package ru.uroki.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Bundle
import android.os.SystemClock
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.Spanned
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.ForegroundColorSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import java.util.Calendar
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.sin

class ScheduleWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        refresh(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle?
    ) {
        refresh(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            ACTION_TICK,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> refresh(context)
        }
    }

    override fun onDisabled(context: Context) {
        refresh(context)
    }

    companion object {
        const val ACTION_TICK = "ru.uroki.widget.TICK"

        fun refresh(ctx: Context) {
            val mgr = AppWidgetManager.getInstance(ctx)
            val small = mgr.getAppWidgetIds(ComponentName(ctx, ScheduleWidget::class.java))
            val week = mgr.getAppWidgetIds(ComponentName(ctx, ScheduleWeekWidget::class.java))
            val table = mgr.getAppWidgetIds(ComponentName(ctx, ScheduleTableWidget::class.java))
            if (small.isEmpty() && week.isEmpty() && table.isEmpty()) {
                cancelAlarm(ctx)
                return
            }
            val now = Calendar.getInstance()
            if (small.isNotEmpty()) mgr.updateAppWidget(small, build(ctx, now, R.layout.widget, false))
            if (week.isNotEmpty()) mgr.updateAppWidget(week, build(ctx, now, R.layout.widget_week, true))
            if (table.isNotEmpty()) mgr.updateAppWidget(table, buildTable(ctx, now))
            scheduleNext(ctx, now)
        }

        private fun dayOfWeek(now: Calendar): Int = (now.get(Calendar.DAY_OF_WEEK) + 5) % 7

        private fun minutesOf(now: Calendar): Double =
            now.get(Calendar.HOUR_OF_DAY) * 60 + now.get(Calendar.MINUTE) + now.get(Calendar.SECOND) / 60.0

        private fun tickIntent(ctx: Context): PendingIntent {
            val i = Intent(ctx, ScheduleWidget::class.java).setAction(ACTION_TICK)
            return PendingIntent.getBroadcast(ctx, 1, i, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        }

        private fun cancelAlarm(ctx: Context) {
            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.cancel(tickIntent(ctx))
        }

        private fun scheduleNext(ctx: Context, now: Calendar) {
            val p = Schedule.parse(Store.load(ctx))
            val dow = dayOfWeek(now)
            val st = Schedule.widgetState(p, dow, minutesOf(now))
            val nowMs = now.timeInMillis

            val dayStart = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 0)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }.timeInMillis

            val active = st.mode == "lesson" || st.mode == "break" || (st.mode == "before" && st.left <= 100)
            var next = nowMs + (if (active) 5 else 30) * 60_000L

            for (l in Schedule.timed(Schedule.lessonsOf(p, dow))) {
                for (m in listOf(l.start!!, l.end!!)) {
                    val t = dayStart + m * 60_000L + 1_000L
                    if (t > nowMs && t < next) next = t
                }
            }
            val midnight = dayStart + 24 * 60 * 60_000L + 60_000L
            if (midnight < next) next = midnight

            val am = ctx.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, tickIntent(ctx))
        }

        private fun ringBitmap(frac: Double, on: Int, off: Int, check: Boolean, fg: Int): Bitmap {
            val size = 132
            val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG)
            val n = 24
            val filled = Math.round(frac.coerceIn(0.0, 1.0) * n).toInt()
            for (i in 0 until n) {
                val a = -Math.PI / 2 + i.toDouble() / n * Math.PI * 2
                paint.color = if (i < filled) on else off
                c.drawCircle((66 + 55 * cos(a)).toFloat(), (66 + 55 * sin(a)).toFloat(), 6f, paint)
            }
            if (check) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = 7f
                paint.strokeCap = Paint.Cap.ROUND
                paint.strokeJoin = Paint.Join.ROUND
                paint.color = fg
                val path = Path()
                path.moveTo(46f, 68f)
                path.lineTo(60f, 82f)
                path.lineTo(88f, 50f)
                c.drawPath(path, paint)
            }
            return bmp
        }

        private fun shortLeft(left: Double): String {
            val m = ceil(left).toInt().coerceAtLeast(1)
            return if (m < 100) "${m}м" else "${Math.round(m / 60.0)}ч"
        }

        private fun weekBitmap(
            p: Parsed, dow: Int, st: State, mins: Double,
            fg: Int, muted: Int, accent: Int, accentText: Int, line: Int,
            big: Boolean = false, live: Boolean = true
        ): Bitmap {
            val cols = if (p.days[6].any { it != null } || dow == 6) 7 else 6
            val perDay = (0 until cols).map { Schedule.lessonsOf(p, it) }
            val rows = (perDay.maxOfOrNull { it.size } ?: 1).coerceIn(1, 10)
            val w = 1000
            val numW = if (big) 40 else 34
            val colW = (w - numW) / cols.toFloat()
            val headH = if (big) 56 else 44
            val rowH = if (big) 74 else 38
            val h = headH + rows * rowH + 6
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val c = Canvas(bmp)
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)

            if (dow < cols) {
                paint.color = (accent and 0x00FFFFFF) or 0x26000000
                c.drawRoundRect(RectF(numW + dow * colW + 2f, 0f, numW + (dow + 1) * colW - 2f, h.toFloat()), 14f, 14f, paint)
            }

            paint.textSize = if (big) 26f else 22f
            paint.typeface = Typeface.DEFAULT_BOLD
            paint.textAlign = Paint.Align.CENTER
            for (d in 0 until cols) {
                paint.color = if (d == dow) accentText else muted
                c.drawText(Schedule.DAY_SHORT[d].uppercase(), numW + (d + 0.5f) * colW, if (big) 38f else 30f, paint)
            }
            paint.color = line
            paint.strokeWidth = 2f
            c.drawLine(8f, headH.toFloat(), w - 8f, headH.toFloat(), paint)

            paint.textAlign = Paint.Align.LEFT
            val size = if (big) 22f else if (cols > 6) 21f else 23f
            for (i in 0 until rows) {
                val top = headH + i * rowH
                if (big && i > 0) {
                    paint.color = line
                    c.drawLine(8f, top.toFloat(), w - 8f, top.toFloat(), paint)
                }
                paint.typeface = Typeface.DEFAULT
                paint.textSize = if (big) 20f else 18f
                paint.color = muted
                c.drawText("${i + 1}", 8f, top + (if (big) 36f else 26f), paint)
                for (d in 0 until cols) {
                    val l = perDay[d].getOrNull(i) ?: continue
                    val isNow = live && st.mode == "lesson" && d == dow && st.cur?.n == l.n
                    val past = live && d == dow && mins >= (l.end ?: Int.MAX_VALUE)
                    val color = when {
                        isNow -> accentText
                        l.subject == null || past -> muted
                        else -> fg
                    }
                    val face = if (isNow) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
                    val text = l.subject ?: "—"
                    val x = numW + d * colW + 7f
                    if (big) {
                        val tp = TextPaint(Paint.ANTI_ALIAS_FLAG)
                        tp.textSize = size
                        tp.typeface = face
                        tp.color = color
                        val layout = StaticLayout.Builder
                            .obtain(text, 0, text.length, tp, (colW - 14f).toInt())
                            .setMaxLines(2)
                            .setEllipsize(TextUtils.TruncateAt.END)
                            .build()
                        c.save()
                        c.translate(x, top + 10f)
                        layout.draw(c)
                        c.restore()
                    } else {
                        paint.textSize = size
                        paint.typeface = face
                        paint.color = color
                        val txt = TextUtils.ellipsize(text, paint, colW - 14f, TextUtils.TruncateAt.END).toString()
                        c.drawText(txt, x, top + 26f, paint)
                    }
                }
            }
            return bmp
        }

        private fun buildTable(ctx: Context, now: Calendar): RemoteViews {
            val p = Schedule.parse(Store.load(ctx))
            val dow = dayOfWeek(now)
            val mins = minutesOf(now)
            val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (p.theme) {
                "light" -> false
                "auto" -> night
                else -> true
            }
            val accent = Schedule.resolveColor(p.colorRaw).first
            val fg = Color.parseColor(if (dark) "#F3F3F1" else "#0C0C0D")
            val muted = Color.parseColor(if (dark) "#8E8E96" else "#5D5D64")
            val line = Color.parseColor(if (dark) "#2B2B30" else "#CDCDC9")
            val accentText = if (dark) Schedule.mix(accent, Color.WHITE, 0.72) else Schedule.mix(accent, Color.BLACK, 0.88)

            val rv = RemoteViews(ctx.packageName, R.layout.widget_table)
            rv.setInt(R.id.root, "setBackgroundResource", if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light)
            val st = Schedule.widgetState(p, dow, mins)
            rv.setImageViewBitmap(R.id.week, weekBitmap(p, dow, st, mins, fg, muted, accent, accentText, line, big = true, live = false))
            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.root, open)
            return rv
        }

        private fun build(ctx: Context, now: Calendar, layout: Int, withWeek: Boolean): RemoteViews {
            val p = Schedule.parse(Store.load(ctx))
            val dow = dayOfWeek(now)
            val mins = minutesOf(now)
            val st = Schedule.widgetState(p, dow, mins)

            val night = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
            val dark = when (p.theme) {
                "light" -> false
                "auto" -> night
                else -> true
            }
            val accent = Schedule.resolveColor(p.colorRaw).first
            val fg = Color.parseColor(if (dark) "#F3F3F1" else "#0C0C0D")
            val muted = Color.parseColor(if (dark) "#8E8E96" else "#5D5D64")
            val off = Color.parseColor(if (dark) "#4C4C53" else "#A2A2A8")
            val accentText = if (dark) Schedule.mix(accent, Color.WHITE, 0.72) else Schedule.mix(accent, Color.BLACK, 0.88)

            var label = ""
            var big = ""
            var icon = "▮▮ "
            var sub = ""
            var name = ""
            var ringFrac = 0.0
            var check = false

            when (st.mode) {
                "lesson" -> {
                    val cur = st.cur!!
                    label = "Урок ${cur.n} · идёт"
                    big = cur.subject ?: ""
                    icon = "● "
                    ringFrac = st.frac
                    val nxt = st.next
                    if (nxt != null) {
                        sub = "Далее в ${Schedule.hh(nxt.start!!)}:"
                        name = nxt.subject ?: ""
                    } else {
                        sub = "Конец в ${Schedule.hh(cur.end!!)}"
                        name = "Последний урок"
                    }
                }
                "break" -> {
                    val nxt = st.next!!
                    label = "Перемена · до ${Schedule.hh(nxt.start!!)}"
                    big = "Перемена"
                    ringFrac = st.frac
                    sub = "Урок ${nxt.n} в ${Schedule.hh(nxt.start)}:"
                    name = nxt.subject ?: ""
                }
                "before" -> {
                    val nxt = st.next!!
                    label = "Уроки скоро"
                    big = "Уроков ещё нет"
                    sub = "Сегодня в ${Schedule.hh(nxt.start!!)}:"
                    name = nxt.subject ?: ""
                }
                else -> {
                    label = if (st.mode == "after") "Уроки закончились" else "Сегодня без уроков"
                    big = "Уроков нет"
                    ringFrac = 1.0
                    check = true
                    val nx = st.nx
                    if (nx != null) {
                        sub = (if (nx.k == 1) "Завтра" else Schedule.DAY_SHORT[nx.d]) + " в ${Schedule.hh(nx.first.start!!)}:"
                        name = nx.first.subject ?: ""
                    } else {
                        sub = "Расписание пустое"
                        name = "Добавь уроки"
                    }
                }
            }

            val rv = RemoteViews(ctx.packageName, layout)
            rv.setInt(R.id.root, "setBackgroundResource", if (dark) R.drawable.widget_bg_dark else R.drawable.widget_bg_light)

            rv.setTextViewText(R.id.label, label.uppercase())
            rv.setTextColor(R.id.label, accentText)

            val bigText = SpannableStringBuilder(icon + big)
            bigText.setSpan(ForegroundColorSpan(accentText), 0, icon.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            rv.setTextViewText(R.id.big, bigText)
            rv.setTextColor(R.id.big, fg)

            rv.setTextViewText(R.id.sub, sub)
            rv.setTextColor(R.id.sub, muted)
            rv.setTextViewText(R.id.name, name)
            rv.setTextColor(R.id.name, fg)

            rv.setImageViewBitmap(R.id.ring, ringBitmap(ringFrac, accent, off, check, fg))
            when (st.mode) {
                "lesson", "break" -> {
                    rv.setViewVisibility(R.id.ring_time, View.VISIBLE)
                    rv.setViewVisibility(R.id.ring_text, View.GONE)
                    rv.setChronometerCountDown(R.id.ring_time, true)
                    rv.setChronometer(R.id.ring_time, SystemClock.elapsedRealtime() + (st.left * 60_000).toLong(), null, true)
                    rv.setTextColor(R.id.ring_time, fg)
                }
                "before" -> {
                    rv.setViewVisibility(R.id.ring_time, View.GONE)
                    rv.setViewVisibility(R.id.ring_text, View.VISIBLE)
                    rv.setTextViewText(R.id.ring_text, shortLeft(st.left))
                    rv.setTextColor(R.id.ring_text, fg)
                }
                else -> {
                    rv.setViewVisibility(R.id.ring_time, View.GONE)
                    rv.setViewVisibility(R.id.ring_text, View.GONE)
                }
            }

            rv.setTextViewText(R.id.day_label, Schedule.DAY_SHORT[st.listDay].uppercase())
            rv.setTextColor(R.id.day_label, muted)

            val list = SpannableStringBuilder()
            val flags = Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            Schedule.lessonsOf(p, st.listDay).forEachIndexed { i, l ->
                if (i > 0) list.append('\n')
                val start = list.length
                list.append("${l.n}. ${l.subject ?: "—"}")
                val end = list.length
                val isNow = st.mode == "lesson" && st.listDay == dow && st.cur?.n == l.n
                if (isNow) {
                    list.setSpan(ForegroundColorSpan(accentText), start, end, flags)
                    list.setSpan(StyleSpan(Typeface.BOLD), start, end, flags)
                } else if (l.subject == null) {
                    list.setSpan(ForegroundColorSpan(muted), start, end, flags)
                }
            }
            rv.setTextViewText(R.id.list, list)
            rv.setTextColor(R.id.list, fg)

            if (withWeek) {
                val line = Color.parseColor(if (dark) "#2B2B30" else "#CDCDC9")
                rv.setImageViewBitmap(R.id.week, weekBitmap(p, dow, st, mins, fg, muted, accent, accentText, line))
            }

            val open = PendingIntent.getActivity(
                ctx, 0, Intent(ctx, MainActivity::class.java),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            rv.setOnClickPendingIntent(R.id.root, open)
            return rv
        }
    }
}
