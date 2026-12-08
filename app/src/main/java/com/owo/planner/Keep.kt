package com.owo.planner

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.*
import android.view.View
import android.view.animation.DecelerateInterpolator
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.min

/** Counters behind the keepsakes (prefs "keep"). */
class Stats(ctx: Context) {
    private val p = ctx.getSharedPreferences("keep", Context.MODE_PRIVATE)
    val fresh = !p.contains("stats")
    private val o = JSONObject(p.getString("stats", "{}")!!)
    val earned = JSONObject(p.getString("earned", "{}")!!)
    var cheat: Boolean
        get() = p.getBoolean("cheat", false)
        set(v) { p.edit().putBoolean("cheat", v).apply() }
    operator fun get(k: String) = o.optInt(k)
    fun inc(k: String, n: Int = 1) { o.put(k, get(k) + n) }
    fun max(k: String, v: Int) { if (v > get(k)) o.put(k, v) }
    fun set(k: String, v: Int) { o.put(k, v) }
    var lastActive: Long
        get() = o.optLong("lastActive", -1)
        set(v) { o.put("lastActive", v) }
    fun has(id: String) = cheat || earned.has(id)
    fun save() { p.edit().putString("stats", o.toString()).putString("earned", earned.toString()).apply() }
}

class Keepsake(val id: String, val name: String, val how: String, val stat: String, val target: Int, d: String) {
    val path: Path = svg(d)
}

object Keep {
    // developer code is stored only as a hash, so the public source never shows it
    private const val CODE_HASH = "94bf4696517c459100331b6bd645f825dbc3ba7b8844289b0d6258735b6b1d29"
    fun isCode(s: String): Boolean {
        val h = MessageDigest.getInstance("SHA-256").digest(s.trim().uppercase().toByteArray())
        return h.joinToString("") { "%02x".format(it) } == CODE_HASH
    }

    val all = listOf(
        Keepsake("seed", "The Seed", "Plant your first goal", "created", 1,
            "M50,22 C68,36 70,66 50,78 C30,66 32,36 50,22 Z M50,38 L50,66"),
        Keepsake("feather", "First Step", "Tick off your first step", "steps", 1,
            "M28,80 C30,52 48,28 76,20 C74,48 56,70 28,80 Z M28,80 L64,36 M44,60 L36,56 M52,51 L45,45 M58,43 L54,35"),
        Keepsake("tick", "First Tick", "Tick off your first to-do", "todos", 1,
            "M24,30 L60,30 M24,30 L24,76 L70,76 L70,54 M36,50 L48,63 L80,22"),
        Keepsake("sprout", "Seedling", "Finish your first goal", "done", 1,
            "M50,82 L50,50 M50,62 C38,62 28,54 28,42 C40,42 50,50 50,62 M50,54 C50,42 60,32 74,32 C74,46 64,54 50,54 M32,82 L68,82"),
        Keepsake("ember", "Ember", "Keep a daily goal going 3 days in a row", "bestDaily", 3,
            "M50,80 C38,80 32,70 36,60 C39,52 46,50 46,40 C46,36 44,33 42,30 C55,34 65,46 65,62 C65,73 58,80 50,80 Z " +
            "M50,72 C46,72 44,68 45,64 C46,60 50,58 50,54 C54,57 56,62 55,66 C54,70 52,72 50,72 Z O62,28,1.6 O69,38,1.2"),
        Keepsake("lantern", "Lantern", "Finish a goal before 9 am", "morning", 1,
            "O50,15,4 M50,19 L50,25 M38,25 L62,25 L62,30 L38,30 Z M40,30 L40,72 M60,30 L60,72 M36,72 L64,72 L64,78 L36,78 Z " +
            "M50,63 C46,63 45,59 46,56 C47,53 50,52 50,47 C53,50 55,54 54,58 C54,61 52,63 50,63 Z"),
        Keepsake("crescent", "Crescent", "Finish a goal after 10 pm", "night", 1,
            "M62,20 C40,22 26,38 26,54 C26,72 42,84 60,82 C68,81 74,78 78,72 C58,74 44,62 44,46 C44,34 52,25 62,20 Z O74,30,2 O82,46,1.5"),
        Keepsake("map", "The Map", "Break one goal into 5 or more steps", "maxSteps", 5,
            "M20,30 L38,23 L62,31 L80,24 L80,72 L62,79 L38,71 L20,78 Z M38,23 L38,71 M62,31 L62,79 M47,46 L53,52 M53,46 L47,52"),
        Keepsake("quill", "Quill", "Write why it matters for 5 goals", "notes", 5,
            "M28,66 L54,66 L52,82 L30,82 Z M44,62 L76,18 M76,18 C70,30 62,40 50,52 M76,18 C66,22 58,30 52,40"),
        Keepsake("flame", "Flame", "Keep a daily goal going 7 days in a row", "bestDaily", 7,
            "M50,84 C34,84 27,72 31,59 C35,47 46,42 48,24 C61,34 71,48 69,63 C68,75 60,84 50,84 Z " +
            "M50,76 C44,76 41,70 43,64 C45,58 50,57 50,50 C55,55 58,61 57,67 C56,72 54,76 50,76 Z"),
        Keepsake("hourglass", "Hourglass", "Finish a goal on or before its target date", "early", 1,
            "M32,20 L68,20 M32,80 L68,80 M37,20 C37,40 50,42 50,50 C50,58 37,60 37,80 M63,20 C63,40 50,42 50,50 C50,58 63,60 63,80 M43,74 L57,74 L50,66 Z"),
        Keepsake("wind", "Second Wind", "Finish a goal even after it went overdue", "comeback", 1,
            "M18,38 L58,38 C68,38 70,24 61,23 C56,23 54,27 55,30 M18,52 L72,52 C82,52 84,68 74,69 C69,69 67,65 68,62 M26,66 L50,66"),
        Keepsake("compass", "Compass", "Plan 3 long-term goals", "longCreated", 3,
            "O50,50,30 M50,28 L56,50 L50,72 L44,50 Z O50,50,2 M50,12 L50,18 M50,82 L50,88 M12,50 L18,50 M82,50 L88,50"),
        Keepsake("sun", "The Sun", "Keep a weekly goal going 4 weeks in a row", "bestWeekly", 4,
            "O50,50,15 M50,16 L50,26 M50,74 L50,84 M16,50 L26,50 M74,50 L84,50 M26,26 L33,33 M67,67 L74,74 M26,74 L33,67 M67,33 L74,26"),
        Keepsake("star", "North Star", "Finish 10 goals (repeating days count)", "done", 10,
            "M50,14 L56,44 L86,50 L56,56 L50,86 L44,56 L14,50 L44,44 Z O50,50,3 M72,24 L76,20 M28,76 L24,80"),
        Keepsake("summit", "Summit", "Complete a long-term goal", "longDone", 1,
            "M16,78 L40,36 L52,54 L62,42 L84,78 Z M33,48 L39,52 L46,47 M62,42 L62,24 L74,28 L62,32"),
        Keepsake("key", "The Key", "Tick off 50 steps", "steps", 50,
            "O32,50,13 O32,50,4 M45,50 L82,50 M74,50 L74,62 M64,50 L64,59"),
        Keepsake("clock", "Alarm Clock", "Tick off a to-do when its alarm rings", "todoAlarm", 1,
            "O50,55,25 M50,41 L50,55 L61,63 M30,22 C23,24 19,30 19,37 M70,22 C77,24 81,30 81,37 M34,79 L28,87 M66,79 L72,87"),
        Keepsake("broom", "Clean Sweep", "Tick off 5 to-dos in one day", "todoDayBest", 5,
            "M74,14 L50,52 M38,46 L62,60 L52,84 C40,84 26,78 18,68 Z M30,60 L27,72 M39,65 L36,78 M48,70 L45,82"),
        Keepsake("pencil", "The Pencil", "Tick off 10 to-dos", "todos", 10,
            "M24,78 L30,60 L66,24 L78,36 L42,72 Z M24,78 L36,74 M60,30 L72,42 M30,60 L42,72"),
        Keepsake("scroll", "The Scroll", "Tick off 50 to-dos", "todos", 50,
            "M30,20 L70,20 C76,20 78,25 78,30 L78,72 M30,20 C24,20 22,25 22,29 C22,33 25,36 30,36 L30,80 L70,80 C76,80 78,76 78,72 " +
            "M38,40 L68,40 M38,51 L68,51 M38,62 L58,62"),
        Keepsake("anchor", "Anchor", "Open your planner on 30 different days", "days", 30,
            "O50,20,6 M50,26 L50,80 M36,36 L64,36 M24,58 C26,74 38,80 50,80 C62,80 74,74 76,58 M24,58 L20,65 M24,58 L31,62 M76,58 L80,65 M76,58 L69,62"),
        Keepsake("moon", "Full Moon", "Keep a monthly goal going 3 months in a row", "bestMonthly", 3,
            "O50,50,30 O40,40,6 O60,58,8 O59,33,3 O37,62,3"),
        Keepsake("blaze", "Blaze", "Keep a daily goal going 30 days in a row", "bestDaily", 30,
            "M50,86 C35,86 28,75 32,62 C36,50 46,45 48,30 C61,39 70,52 68,66 C67,78 60,86 50,86 Z " +
            "M50,78 C44,78 41,72 43,66 C45,60 50,59 50,52 C55,57 58,63 57,69 C56,74 54,78 50,78 Z " +
            "M26,42 L20,36 M74,42 L80,36 M50,20 L50,12 M34,28 L30,21 M66,28 L70,21"),
        Keepsake("laurel", "Laurel", "Finish 50 goals (repeating days count)", "done", 50,
            "M46,84 C30,74 22,56 26,34 M27,44 C20,40 18,34 20,28 C26,32 28,38 27,44 M30,58 C22,56 18,50 18,44 C25,46 29,52 30,58 " +
            "M37,70 C29,70 24,66 22,60 C29,60 34,64 37,70 M26,34 C22,28 24,22 28,18 C30,24 29,30 26,34 " +
            "M54,84 C70,74 78,56 74,34 M73,44 C80,40 82,34 80,28 C74,32 72,38 73,44 M70,58 C78,56 82,50 82,44 C75,46 71,52 70,58 " +
            "M63,70 C71,70 76,66 78,60 C71,60 66,64 63,70 M74,34 C78,28 76,22 72,18 C70,24 71,30 74,34"),
    )

    /** newly earned keepsakes (also records them) */
    fun check(s: Stats): List<Keepsake> {
        val now = System.currentTimeMillis()
        val new = all.filter { !s.earned.has(it.id) && s[it.stat] >= it.target }
        new.forEach { s.earned.put(it.id, now) }
        s.save()
        return new
    }
}

/** tiny SVG-path reader: M L C Q Z (absolute) + "O cx,cy,r" for circles */
fun svg(d: String): Path {
    val p = Path()
    val t = Regex("[MLCQZO]|-?[0-9.]+").findAll(d).map { it.value }.toList()
    var i = 0; var cmd = 'M'
    fun n() = t[i++].toFloat()
    while (i < t.size) {
        if (t[i][0].isLetter()) {
            cmd = t[i][0]; i++
            if (cmd == 'Z') { p.close(); continue }
        }
        when (cmd) {
            'M' -> { p.moveTo(n(), n()); cmd = 'L' }
            'L' -> p.lineTo(n(), n())
            'C' -> p.cubicTo(n(), n(), n(), n(), n(), n())
            'Q' -> p.quadTo(n(), n(), n(), n())
            'O' -> { val x = n(); val y = n(); p.addCircle(x, y, n(), Path.Direction.CW) }
        }
    }
    return p
}

/** Fine-line keepsake drawing; can "draw itself" when revealed. */
class KeepIcon(ctx: Context, val k: Keepsake) : View(ctx) {
    var earned = false
        set(v) { field = v; invalidate() }
    private var frac = 1f
    private val parts = ArrayList<Pair<Path, Float>>()
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND; strokeWidth = 3.2f
    }
    private val glow = Paint(Paint.ANTI_ALIAS_FLAG)
    private val seg = Path()

    init {
        val pm = PathMeasure(k.path, false)
        do {
            val len = pm.length
            if (len > 0) { val c = Path(); pm.getSegment(0f, len, c, true); parts += c to len }
        } while (pm.nextContour())
    }

    fun reveal(ms: Long = 1500) {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms; interpolator = DecelerateInterpolator(1.4f)
            addUpdateListener { frac = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val s = min(width, height) / 100f
        c.save()
        c.translate((width - 100 * s) / 2, (height - 100 * s) / 2)
        c.scale(s, s)
        if (earned) {
            glow.shader = RadialGradient(50f, 50f, 50f,
                intArrayOf(alpha(Pal.gold, 0.30f * frac), alpha(Pal.gold, 0f)), null, Shader.TileMode.CLAMP)
            c.drawCircle(50f, 50f, 50f, glow)
            line.color = Pal.gold
        } else line.color = alpha(Pal.muted, 0.38f)
        for ((p, len) in parts) {
            if (frac >= 1f) c.drawPath(p, line)
            else { seg.reset(); PathMeasure(p, false).getSegment(0f, len * frac, seg, true); c.drawPath(seg, line) }
        }
        c.restore()
    }
}
