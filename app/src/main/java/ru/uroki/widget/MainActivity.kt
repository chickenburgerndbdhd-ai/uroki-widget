package ru.uroki.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val density = resources.displayMetrics.density
        fun dp(v: Int): Int = (v * density).toInt()

        val accent = Schedule.resolveColor(Schedule.parse(Store.load(this)).colorRaw).first
        val onAccent = Schedule.onColor(accent)
        val fg = Color.parseColor("#F3F3F1")
        val muted = Color.parseColor("#8E8E96")
        val surface = Color.parseColor("#101012")
        val line = Color.parseColor("#2B2B30")

        fun shape(fill: Int, stroke: Int?, radius: Int): GradientDrawable {
            val g = GradientDrawable()
            g.cornerRadius = dp(radius).toFloat()
            g.setColor(fill)
            if (stroke != null) g.setStroke(dp(1), stroke)
            return g
        }

        fun params(top: Int): LinearLayout.LayoutParams {
            val lp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            lp.topMargin = dp(top)
            return lp
        }

        fun button(label: String, filled: Boolean): Button {
            val b = Button(this)
            b.text = label
            b.isAllCaps = false
            b.textSize = 15f
            b.stateListAnimator = null
            b.setTextColor(if (filled) onAccent else fg)
            b.background = shape(if (filled) accent else Color.TRANSPARENT, if (filled) null else line, 100)
            b.minHeight = dp(48)
            b.minimumHeight = dp(48)
            return b
        }

        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setPadding(dp(20), dp(24), dp(20), dp(32))

        val title = TextView(this)
        title.text = "Уроки"
        title.textSize = 28f
        title.setTextColor(fg)
        title.typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        root.addView(title)

        val pin = button("Добавить виджет", true)
        root.addView(pin, params(16))
        val pinWeek = button("Добавить виджет с неделей", false)
        root.addView(pinWeek, params(8))
        val pinTable = button("Добавить большое расписание", false)
        root.addView(pinTable, params(8))

        val help = TextView(this)
        help.text = "# Звонки — время каждого урока по порядку\n" +
            "# Пн … # Сб — предметы по порядку\n" +
            "«-» — урока нет (окно)\n" +
            "Кабинет через черту: Физика | 8\n" +
            "Домашка третьим: Физика | 8 | §12, №5\n" +
            "Без кабинета: Физика || §12, №5\n" +
            "# Тема: dark, light или auto\n" +
            "# Цвет: #D71921 или red, green, blue…"
        help.textSize = 12f
        help.typeface = Typeface.MONOSPACE
        help.setTextColor(muted)
        help.setLineSpacing(0f, 1.3f)
        root.addView(help, params(20))

        val input = EditText(this)
        input.setText(Store.load(this))
        input.typeface = Typeface.MONOSPACE
        input.textSize = 14f
        input.setTextColor(fg)
        input.background = shape(surface, line, 20)
        input.setPadding(dp(14), dp(14), dp(14), dp(14))
        input.gravity = Gravity.TOP or Gravity.START
        input.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        input.minLines = 16
        input.setHorizontallyScrolling(false)
        root.addView(input, params(12))

        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        val save = button("Сохранить", true)
        val reset = button("Вернуть образец", false)
        row.addView(save, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        val resetLp = LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
        resetLp.marginStart = dp(8)
        row.addView(reset, resetLp)
        root.addView(row, params(12))

        val status = TextView(this)
        status.textSize = 13f
        status.typeface = Typeface.MONOSPACE
        status.setTextColor(muted)
        root.addView(status, params(14))

        fun requestPin(cls: Class<*>) {
            val mgr = AppWidgetManager.getInstance(this)
            if (mgr.isRequestPinAppWidgetSupported) {
                mgr.requestPinAppWidget(ComponentName(this, cls), null, null)
            } else {
                status.text = "Зажми пустое место на главном экране → Виджеты → Уроки."
            }
        }
        pin.setOnClickListener { requestPin(ScheduleWidget::class.java) }
        pinWeek.setOnClickListener { requestPin(ScheduleWeekWidget::class.java) }
        pinTable.setOnClickListener { requestPin(ScheduleTableWidget::class.java) }

        reset.setOnClickListener {
            input.setText(Schedule.DEFAULT_TEXT)
            status.text = "Образец вставлен. Нажми «Сохранить», чтобы применить."
        }

        save.setOnClickListener {
            val text = input.text.toString()
            val p = Schedule.parse(text)
            Store.save(this, text)
            ScheduleWidget.refresh(this)

            val notes = ArrayList<String>(p.errors)
            if (p.bells.isEmpty()) {
                notes.add("Нет блока «# Звонки» со временем уроков. Виджет покажет расписание, но «идёт урок» работать не будет.")
            } else {
                val over = ArrayList<String>()
                p.days.forEachIndexed { i, d -> if (d.size > p.bells.size) over.add(Schedule.DAY_SHORT[i]) }
                if (over.isNotEmpty()) {
                    notes.add(over.joinToString(", ") + ": уроков больше, чем звонков, у лишних нет времени.")
                }
            }
            if (!Schedule.resolveColor(p.colorRaw).second) {
                notes.add("Цвет «${p.colorRaw}» не понял, оставил красный.")
            }

            val stamp = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
            val sb = StringBuilder("Сохранено в $stamp")
            for (n in notes) sb.append("\n• ").append(n)
            status.text = sb.toString()
        }

        val scroll = ScrollView(this)
        scroll.setBackgroundColor(Color.BLACK)
        scroll.isFillViewport = true
        scroll.addView(root)
        setContentView(scroll)
    }
}
