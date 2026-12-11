package com.owo.planner

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.*
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlin.math.min
import kotlin.math.roundToInt

/** Calm "paper & ink" palette, with a night version. */
/** Planner's perk for the Gold Crown (20 friends): a wax seal on finished goals and gold-leaf paper */
object Perk { var on = false }

/** the crown holder's wax seal: a pressed blob of red wax with a gold star, for finished goals */
class WaxSeal(ctx: Context) : android.view.View(ctx) {
    private val p = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG); private val path = android.graphics.Path()
    override fun onDraw(c: android.graphics.Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(width, height) / 2f * 0.92f
        path.reset()
        for (i in 0..48) { val a = Math.PI * 2 * i / 48; val rr = r * (0.9f + 0.1f * kotlin.math.sin(a * 7 + 0.6).toFloat() * kotlin.math.cos(a * 3).toFloat())
            val x = cx + rr * kotlin.math.cos(a).toFloat(); val y = cy + rr * kotlin.math.sin(a).toFloat(); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        path.close()
        p.style = android.graphics.Paint.Style.FILL
        p.shader = android.graphics.RadialGradient(cx - r * 0.3f, cy - r * 0.35f, r * 1.3f, intArrayOf(0xFFD9534A.toInt(), 0xFFA3261F.toInt(), 0xFF6E1410.toInt()), null, android.graphics.Shader.TileMode.CLAMP)
        c.drawPath(path, p); p.shader = null
        p.style = android.graphics.Paint.Style.STROKE; p.strokeWidth = r * 0.07f; p.color = 0x55000000; c.drawCircle(cx, cy, r * 0.66f, p)
        p.color = 0x40FFFFFF; p.strokeWidth = r * 0.04f; c.drawCircle(cx - r * 0.02f, cy - r * 0.03f, r * 0.66f, p)
        p.style = android.graphics.Paint.Style.FILL; p.color = 0xFFE8C15A.toInt(); path.reset()
        for (i in 0..9) { val a = Math.toRadians(-90.0 + 36 * i); val rr = if (i % 2 == 0) r * 0.42f else r * 0.18f
            val x = cx + rr * kotlin.math.cos(a).toFloat(); val y = cy + rr * kotlin.math.sin(a).toFloat(); if (i == 0) path.moveTo(x, y) else path.lineTo(x, y) }
        path.close(); c.drawPath(path, p)
    }
}

object Pal {
    var dark = false
    var bg = 0; var card = 0; var pill = 0; var ink = 0; var muted = 0; var line = 0
    var sage = 0; var clay = 0; var gold = 0; var field = 0; var onInk = 0
    private fun c(v: Long) = v.toInt()
    fun load(ctx: Context) {
        dark = (ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        if (dark) {
            bg = c(0xFF141318); card = c(0xFF1E1C24); pill = c(0xFF2C2933); ink = c(0xFFEFE8DE)
            muted = c(0xFF948C9C); line = c(0xFF2E2B36); sage = c(0xFF93B7A0); clay = c(0xFFDDA088)
            gold = c(0xFFD9BC7A); field = c(0xFF26232D); onInk = c(0xFF141318)
        } else {
            bg = c(0xFFF4EEE5); card = c(0xFFFFFCF7); pill = c(0xFFFFFCF7); ink = c(0xFF2B2724)
            muted = c(0xFF8C8279); line = c(0xFFE9E0D4); sage = c(0xFF6B8C77); clay = c(0xFFB8755C)
            gold = c(0xFFB8954C); field = c(0xFFF1EADF); onInk = c(0xFFFFFCF7)
        }
        Perk.on = Love.friends(ctx) >= 20
        if (Perk.on) {      // gold-leaf paper: gilded parchment, gold-edged cards
            if (dark) { bg = c(0xFF17140E); card = c(0xFF221D14); pill = c(0xFF2E271A); line = c(0xFF5A4724); gold = c(0xFFE6C36A); field = c(0xFF2A2418) }
            else { bg = c(0xFFF2E6CB); card = c(0xFFFFF9EA); pill = c(0xFFFFF9EA); line = c(0xFFDCC48C); gold = c(0xFFB8902E); field = c(0xFFF6EDD6) }
        }
    }
    fun accent(long: Boolean) = if (long) clay else sage
}

object Fonts {
    lateinit var serif: Typeface
    lateinit var serifIt: Typeface
    lateinit var sans: Typeface        // bundled Lato: phone theme fonts can't change the look
    lateinit var sansMed: Typeface
    fun load(ctx: Context) {
        if (::serif.isInitialized) return
        sans = Typeface.createFromAsset(ctx.assets, "fonts/sans.ttf")
        sansMed = Typeface.createFromAsset(ctx.assets, "fonts/sans-medium.ttf")
        serif = Typeface.createFromAsset(ctx.assets, "fonts/serif.ttf")
        serifIt = Typeface.createFromAsset(ctx.assets, "fonts/serif-italic.ttf")
    }
}

object Fmt {
    val today: Long get() = LocalDate.now().toEpochDay()
    fun date(day: Long): String = LocalDate.ofEpochDay(day).format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy"))
    fun short(day: Long): String {
        val d = LocalDate.ofEpochDay(day)
        val p = if (d.year == LocalDate.now().year) "d MMM" else "d MMM yyyy"
        return d.format(DateTimeFormatter.ofPattern(p))
    }
    /** text + overdue flag */
    fun left(day: Long): Pair<String, Boolean> {
        val d = day - today
        fun pl(n: Long, w: String) = "$n $w${if (n == 1L) "" else "s"}"
        return when {
            d == 0L -> "Due today" to false
            d == 1L -> "Due tomorrow" to false
            d < 0 -> "${pl(-d, "day")} overdue" to true
            d < 14 -> "${pl(d, "day")} left" to false
            d < 60 -> "${pl(d / 7, "week")} left" to false
            d < 730 -> "${pl(d / 30, "month")} left" to false
            else -> "${pl(d / 365, "year")} left" to false
        }
    }
}

fun Context.dp(v: Float) = v * resources.displayMetrics.density
fun Context.dpi(v: Number) = dp(v.toFloat()).roundToInt()
fun alpha(c: Int, a: Float) = (c and 0x00FFFFFF) or ((a * 255).roundToInt() shl 24)
fun shape(color: Int, radius: Float, stroke: Int = 0, strokeColor: Int = 0) = GradientDrawable().apply {
    setColor(color); cornerRadius = radius; if (stroke > 0) setStroke(stroke, strokeColor)
}
fun ripple(content: Drawable?, radius: Float) =
    RippleDrawable(ColorStateList.valueOf(alpha(Pal.ink, 0.10f)), content, shape(Color.WHITE, radius))
fun Context.label(text: CharSequence, sp: Float, color: Int, tf: Typeface) = TextView(this).apply {
    this.text = text; textSize = sp; setTextColor(color); typeface = tf
}
fun Context.caps(text: String, color: Int = Pal.muted) = label(text, 10.5f, color, Fonts.sansMed).apply {
    letterSpacing = 0.16f
}
fun lin(w: Int, h: Int, weight: Float = 0f) = LinearLayout.LayoutParams(w, h, weight)
const val MATCH = -1
const val WRAP = -2

/** Paper background with three soft colour glows. */
class PaperBg(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    override fun onDraw(c: Canvas) {
        c.drawColor(Pal.bg)
        val w = width.toFloat(); val h = height.toFloat()
        val a = if (Pal.dark) 0.15f else 0.24f
        blob(c, w * 1.0f, h * 0.04f, w * 0.85f, Pal.sage, a)
        blob(c, -w * 0.1f, h * 0.48f, w * 0.75f, Pal.clay, a * 0.75f)
        blob(c, w * 0.95f, h * 1.0f, w * 0.9f, Pal.gold, a * 0.7f)
    }
    private fun blob(c: Canvas, x: Float, y: Float, r: Float, color: Int, a: Float) {
        p.shader = RadialGradient(x, y, r, intArrayOf(alpha(color, a), alpha(color, a * 0.4f), alpha(color, 0f)),
            floatArrayOf(0f, 0.5f, 1f), Shader.TileMode.CLAMP)
        c.drawCircle(x, y, r, p)
    }
}

/** Progress ring; shows % or a check when done. */
class Ring(ctx: Context) : View(ctx) {
    var color = Pal.sage
    var done = false
    var failed = false                   // a plan that ended with ✗: filled ring with a cross
    var showText = true
    private var shown = 0f
    private var anim: ValueAnimator? = null
    private val track = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val txt = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.sansMed }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val tick = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val oval = RectF()
    private val path = Path()

    fun set(p: Float, animate: Boolean) {
        anim?.cancel()
        if (!animate) { shown = p; invalidate(); return }
        anim = ValueAnimator.ofFloat(shown, p).apply {
            duration = 750; interpolator = DecelerateInterpolator(1.6f)
            addUpdateListener { shown = it.animatedValue as Float; invalidate() }
            start()
        }
    }

    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat()
        val sw = context.dp(3.5f)
        val cx = width / 2f; val cy = height / 2f; val r = s / 2 - sw
        if (done) {
            fill.color = color
            c.drawCircle(cx, cy, s / 2 - sw / 2, fill)
            tick.color = Pal.card; tick.strokeWidth = sw * 0.9f
            path.reset()
            if (failed) {
                val k = s * 0.14f
                path.moveTo(cx - k, cy - k); path.lineTo(cx + k, cy + k)
                path.moveTo(cx + k, cy - k); path.lineTo(cx - k, cy + k)
            } else {
                path.moveTo(cx - s * 0.18f, cy + s * 0.01f)
                path.lineTo(cx - s * 0.05f, cy + s * 0.13f)
                path.lineTo(cx + s * 0.19f, cy - s * 0.12f)
            }
            c.drawPath(path, tick)
            return
        }
        track.strokeWidth = sw; track.color = alpha(color, 0.18f)
        c.drawCircle(cx, cy, r, track)
        arc.strokeWidth = sw; arc.color = color
        oval.set(cx - r, cy - r, cx + r, cy + r)
        val sweep = 360f * shown
        if (sweep > 0.5f) c.drawArc(oval, -90f, sweep, false, arc)
        if (showText) {
            txt.textSize = s * 0.25f; txt.color = Pal.ink
            c.drawText("${(shown * 100).roundToInt()}%", cx, cy - (txt.descent() + txt.ascent()) / 2, txt)
        }
    }
}

/** Round checkbox for steps. */
class CheckDot(ctx: Context, var color: Int) : View(ctx) {
    var checked = false
        private set
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    fun set(v: Boolean, animate: Boolean) {
        checked = v; invalidate()
        if (animate) {
            scaleX = 0.7f; scaleY = 0.7f
            animate().scaleX(1f).scaleY(1f).setDuration(260).setInterpolator(OvershootInterpolator(3f)).start()
        }
    }
    override fun onDraw(c: Canvas) {
        val s = min(width, height).toFloat(); val cx = width / 2f; val cy = height / 2f
        val sw = context.dp(1.6f)
        if (checked) {
            p.style = Paint.Style.FILL; p.color = color
            c.drawCircle(cx, cy, s / 2 - sw / 2, p)
            p.style = Paint.Style.STROKE; p.strokeWidth = sw * 1.2f; p.color = Pal.card
            p.strokeCap = Paint.Cap.ROUND; p.strokeJoin = Paint.Join.ROUND
            path.reset()
            path.moveTo(cx - s * 0.2f, cy + s * 0.01f)
            path.lineTo(cx - s * 0.05f, cy + s * 0.15f)
            path.lineTo(cx + s * 0.21f, cy - s * 0.13f)
            c.drawPath(path, p)
        } else {
            p.style = Paint.Style.STROKE; p.strokeWidth = sw; p.color = alpha(Pal.muted, 0.6f)
            c.drawCircle(cx, cy, s / 2 - sw, p)
        }
    }
}

/** Notebook index tab icon: a fine-line drawing (100×100 path) with an optional gold count badge. */
class TabIcon(ctx: Context, d: String) : View(ctx) {
    private val path = svg(d)
    var color = Pal.muted
        set(v) { field = v; invalidate() }
    var count = 0
        set(v) { field = v; invalidate() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val dot = Paint(Paint.ANTI_ALIAS_FLAG)
    private val num = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = Fonts.sansMed }

    override fun onDraw(c: Canvas) {
        val s = context.dp(24f); val k = s / 100f
        val x0 = (width - s) / 2f; val y0 = height - s - context.dp(1f)      // room above for the badge
        c.save(); c.translate(x0, y0); c.scale(k, k)
        line.color = color; line.strokeWidth = context.dp(1.7f) / k
        c.drawPath(path, line); c.restore()
        if (count > 0) {
            val r = context.dp(8f); val cx = x0 + s + context.dp(2f); val cy = y0 + context.dp(3f)
            dot.color = Pal.gold; c.drawCircle(cx, cy, r, dot)
            num.color = Pal.onInk; num.textSize = context.dp(if (count > 9) 8.5f else 10f)
            c.drawText(if (count > 99) "99" else "$count", cx, cy - (num.descent() + num.ascent()) / 2, num)
        }
    }
}

/** A pencil underline that sketches itself (left to right) under the chosen tab. */
class InkLine(ctx: Context) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private var frac = 1f
    private val full = Path(); private val part = Path()
    private var pm: PathMeasure? = null
    fun sketch() {
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 420; interpolator = DecelerateInterpolator(1.4f)
            addUpdateListener { frac = it.animatedValue as Float; invalidate() }
        }.start()
    }
    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        val m = h / 2f
        full.reset()                                    // a slightly wobbly hand stroke with a little flick at the end
        full.moveTo(w * 0.04f, m + h * 0.12f)
        full.cubicTo(w * 0.3f, m - h * 0.18f, w * 0.6f, m + h * 0.2f, w * 0.9f, m - h * 0.08f)
        full.quadTo(w * 0.95f, m - h * 0.16f, w * 0.97f, m - h * 0.3f)
        pm = PathMeasure(full, false)
    }
    override fun onDraw(c: Canvas) {
        val m = pm ?: return
        paint.color = Pal.gold; paint.strokeWidth = context.dp(2.4f)
        part.reset(); m.getSegment(0f, m.length * frac, part, true)
        c.drawPath(part, paint)
    }
}

/**
 * A hand-drawn notebook doodle for the About tiles (100×100 drawing box).
 * [lines] in ink, [accent] in gold (dashed if [dashed]), [mark] in clay; [seal] = a filled clay wax seal (x, y, r)
 * with a tiny heart. It sketches itself in with [sketch]: every stroke at once, like a pencil drawing it.
 */
class Doodle(ctx: Context, lines: String, accent: String = "", mark: String = "", private val dashed: Boolean = false,
             private val seal: FloatArray? = null) : View(ctx) {
    private val paths = listOf(svg(lines), svg(accent), svg(mark))
    private val heart = svg("M-4,-1 C-4,-5 0,-5 0,-2 C0,-5 4,-5 4,-1 C4,2 0,4 0,5 C0,4 -4,2 -4,-1")
    private val pen = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val part = Path()
    private var frac = 1f
    fun sketch(delay: Long = 0, ms: Long = 520) {
        frac = 0f; invalidate()
        ValueAnimator.ofFloat(0f, 1f).apply {
            duration = ms; startDelay = delay; interpolator = DecelerateInterpolator(1.3f)
            addUpdateListener { frac = it.animatedValue as Float; invalidate() }
        }.start()
    }
    private fun draw(c: Canvas, p: Path) {
        val m = PathMeasure(p, false)
        do { part.reset(); m.getSegment(0f, m.length * frac, part, true); c.drawPath(part, pen) } while (m.nextContour())
    }
    override fun onDraw(c: Canvas) {
        val s = minOf(width, height).toFloat(); val k = s / 100f
        c.save(); c.translate((width - s) / 2f, (height - s) / 2f); c.scale(k, k)
        pen.strokeWidth = context.dp(1.6f) / k
        pen.color = Pal.ink; pen.pathEffect = null; draw(c, paths[0])
        pen.color = Pal.gold; pen.pathEffect = if (dashed) android.graphics.DashPathEffect(floatArrayOf(5f, 6f), 0f) else null; draw(c, paths[1])
        pen.color = Pal.clay; pen.pathEffect = null; draw(c, paths[2])
        seal?.let { (x, y, r) ->
            val g = ((frac - 0.6f) / 0.4f).coerceIn(0f, 1f)          // the seal is pressed on last
            if (g > 0f) {
                fill.color = Pal.clay; c.drawCircle(x, y, r * (0.6f + 0.4f * g), fill)
                pen.color = Pal.onInk; pen.strokeWidth = context.dp(1.1f) / k
                c.save(); c.translate(x, y); c.scale(g, g); c.drawPath(heart, pen); c.restore()
            }
        }
        c.restore()
    }
}
