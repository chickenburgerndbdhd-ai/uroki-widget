package ru.uroki.widget

import android.content.Context
import android.graphics.Color

data class Bell(val start: Int, val end: Int)
data class Entry(val subject: String, val room: String, val hw: String = "")
data class Lesson(val n: Int, val subject: String?, val room: String, val start: Int?, val end: Int?, val hw: String = "")
data class Parsed(
    val bells: List<Bell>,
    val days: List<List<Entry?>>,
    val theme: String,
    val colorRaw: String?,
    val errors: List<String>
)
data class NextDay(val k: Int, val d: Int, val first: Lesson)
data class State(
    val mode: String,
    val listDay: Int,
    val cur: Lesson? = null,
    val next: Lesson? = null,
    val left: Double = 0.0,
    val frac: Double = 0.0,
    val breakLen: Int = 0,
    val nx: NextDay? = null
)

object Store {
    private const val PREFS = "uroki"
    private const val KEY = "schedule"

    fun load(ctx: Context): String {
        val saved = ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)
        return if (saved.isNullOrBlank()) Schedule.DEFAULT_TEXT else saved
    }

    fun save(ctx: Context, text: String) {
        ctx.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putString(KEY, text).apply()
    }
}

object Schedule {
    private const val NONE = -2
    private const val BELLS = -1

    val DAY_ALIAS = mapOf(
        "пн" to 0, "по" to 0, "вт" to 1, "ср" to 2, "чт" to 3, "че" to 3,
        "пт" to 4, "пя" to 4, "сб" to 5, "су" to 5, "вс" to 6, "во" to 6
    )
    val DAY_SHORT = listOf("Пн", "Вт", "Ср", "Чт", "Пт", "Сб", "Вс")

    val DEFAULT_COLOR: Int = Color.parseColor("#D71921")
    private val COLOR_NAMES = mapOf(
        "red" to "#D71921", "красный" to "#D71921",
        "green" to "#22B04B", "зелёный" to "#22B04B", "зеленый" to "#22B04B",
        "blue" to "#3D7BFF", "синий" to "#3D7BFF", "голубой" to "#3D7BFF",
        "yellow" to "#F5C518", "жёлтый" to "#F5C518", "желтый" to "#F5C518",
        "orange" to "#FF7A1A", "оранжевый" to "#FF7A1A",
        "purple" to "#8B5CF6", "фиолетовый" to "#8B5CF6",
        "pink" to "#FF4F9A", "розовый" to "#FF4F9A",
        "white" to "#F4F4F2", "белый" to "#F4F4F2"
    )

    val DEFAULT_TEXT = """# Звонки
08:30-09:15
09:25-10:15
10:35-11:20
11:30-12:15
12:35-13:20
13:40-14:25
14:35-15:20

# Пн
-
Разговоры о важном
Информатика
Русский язык
Физика
История
Алгебра
География

# Вт
ОБЗР
Английский
Русский
Литература
Биология
Обществознание
Химия

# Ср
Физкультура
Английский язык
Алгебра
Статистика
Биология
Литература
Русский язык
Доп русский

# Чт
Английский язык
Черчение
Физика
География
Алгебра
Геометрия
Литература
Доп математика

# Пт
Алгебра
Геометрия
История
Физика
Физкультура
Химия

# Сб

# Тема: dark
# Цвет: #D71921
"""

    private val BELL_RE = Regex("""(\d{1,2})[:.](\d{2})\s*[-–—]\s*(\d{1,2})[:.](\d{2})""")
    private val THEME_RE = Regex("""^тема\s*[:：]\s*(.*)$""")
    private val COLOR_RE = Regex("""^цвет\s*[:：]\s*(.*)$""")
    private val HEX_RE = Regex("""^#?([0-9a-f]{3}|[0-9a-f]{6})$""")

    fun parse(text: String): Parsed {
        val bells = ArrayList<Bell>()
        val days = List(7) { ArrayList<Entry?>() }
        val errors = ArrayList<String>()
        var theme = "dark"
        var colorRaw: String? = null
        var section = NONE

        for (raw in text.split(Regex("\r?\n"))) {
            val line = raw.trim()
            if (line.isEmpty()) continue

            if (line.startsWith("#")) {
                val low = line.trimStart('#').trim().lowercase()
                val mt = THEME_RE.find(low)
                if (mt != null) {
                    val v = mt.groupValues[1].trim()
                    theme = when (v) {
                        "dark", "тёмная", "темная" -> "dark"
                        "light", "светлая" -> "light"
                        "auto", "авто", "system" -> "auto"
                        else -> {
                            errors.add("Тему «$v» не понял, оставил dark.")
                            "dark"
                        }
                    }
                    section = NONE
                    continue
                }
                val mc = COLOR_RE.find(low)
                if (mc != null) {
                    colorRaw = mc.groupValues[1].trim()
                    section = NONE
                    continue
                }
                if (low.startsWith("звонки")) {
                    section = BELLS
                    continue
                }
                section = DAY_ALIAS[low.take(2)] ?: NONE
                continue
            }

            if (section == BELLS) {
                val m = BELL_RE.find(line)
                if (m != null) {
                    val g = m.groupValues
                    bells.add(Bell(g[1].toInt() * 60 + g[2].toInt(), g[3].toInt() * 60 + g[4].toInt()))
                } else {
                    errors.add("Не понял время звонка: $line")
                }
            } else if (section in 0..6) {
                if (line == "-" || line == "—" || line == "–") {
                    days[section].add(null)
                } else {
                    val parts = line.split('|').map { it.trim() }
                    val subject = parts[0]
                    val room = parts.getOrElse(1) { "" }
                    val hw = if (parts.size > 2) parts.drop(2).joinToString(" | ") else ""
                    days[section].add(if (subject.isEmpty()) null else Entry(subject, room, hw))
                }
            }
        }
        return Parsed(bells, days, theme, colorRaw, errors)
    }

    fun lessonsOf(p: Parsed, d: Int): List<Lesson> =
        p.days[d].mapIndexed { i, e ->
            val b = p.bells.getOrNull(i)
            Lesson(i + 1, e?.subject, e?.room ?: "", b?.start, b?.end, e?.hw ?: "")
        }

    fun timed(ls: List<Lesson>): List<Lesson> = ls.filter { it.subject != null && it.start != null && it.end != null }

    fun findNext(p: Parsed, dow: Int): NextDay? {
        for (k in 1..7) {
            val d = (dow + k) % 7
            val t = timed(lessonsOf(p, d))
            if (t.isNotEmpty()) return NextDay(k, d, t[0])
        }
        return null
    }

    fun widgetState(p: Parsed, dow: Int, mins: Double): State {
        val sch = timed(lessonsOf(p, dow))
        if (sch.isEmpty()) {
            val nx = findNext(p, dow)
            return State("off", nx?.d ?: dow, nx = nx)
        }
        val first = sch[0]
        val firstStart: Int = first.start ?: 0
        if (mins < firstStart) {
            return State("before", dow, next = first, left = firstStart - mins)
        }
        val i = sch.indexOfFirst { mins >= (it.start ?: 0) && mins < (it.end ?: 0) }
        if (i >= 0) {
            val cur = sch[i]
            val s: Int = cur.start ?: 0
            val e: Int = cur.end ?: 0
            return State(
                "lesson", dow,
                cur = cur,
                next = sch.getOrNull(i + 1),
                left = e - mins,
                frac = (mins - s) / (e - s).toDouble()
            )
        }
        val upcoming = sch.firstOrNull { (it.start ?: 0) > mins }
        if (upcoming == null) {
            val nx = findNext(p, dow)
            return State("after", nx?.d ?: dow, nx = nx)
        }
        val prev = sch.lastOrNull { (it.end ?: 0) <= mins } ?: first
        val upStart: Int = upcoming.start ?: 0
        val prevEnd: Int = prev.end ?: 0
        return State(
            "break", dow,
            next = upcoming,
            left = upStart - mins,
            frac = (mins - prevEnd) / (upStart - prevEnd).toDouble(),
            breakLen = upStart - prevEnd
        )
    }

    /** Returns the color and whether the text was understood. */
    fun resolveColor(raw: String?): Pair<Int, Boolean> {
        if (raw.isNullOrBlank()) return DEFAULT_COLOR to true
        val v = raw.trim().lowercase()
        val m = HEX_RE.find(v)
        if (m != null) {
            var h = m.groupValues[1]
            if (h.length == 3) h = h.map { "$it$it" }.joinToString("")
            return Color.parseColor("#$h") to true
        }
        val named = COLOR_NAMES[v]
        if (named != null) return Color.parseColor(named) to true
        return DEFAULT_COLOR to false
    }

    /** Black or white, whichever reads better on top of [c]. */
    fun onColor(c: Int): Int {
        fun lin(v: Int): Double {
            val x = v / 255.0
            return if (x <= 0.03928) x / 12.92 else Math.pow((x + 0.055) / 1.055, 2.4)
        }
        val l = 0.2126 * lin(Color.red(c)) + 0.7152 * lin(Color.green(c)) + 0.0722 * lin(Color.blue(c))
        return if ((l + 0.05) / 0.05 > 1.05 / (l + 0.05)) Color.BLACK else Color.WHITE
    }

    /** Mix [c] with [other]; [keep] is the share of [c] (0..1). */
    fun mix(c: Int, other: Int, keep: Double): Int {
        fun m(a: Int, b: Int) = Math.round(a * keep + b * (1 - keep)).toInt().coerceIn(0, 255)
        return Color.rgb(m(Color.red(c), Color.red(other)), m(Color.green(c), Color.green(other)), m(Color.blue(c), Color.blue(other)))
    }

    fun hh(m: Int): String = "${m / 60}:${(m % 60).toString().padStart(2, '0')}"
    fun hhmm(m: Int): String = "${(m / 60).toString().padStart(2, '0')}:${(m % 60).toString().padStart(2, '0')}"
}
