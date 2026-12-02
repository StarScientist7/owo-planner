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
            path.moveTo(cx - s * 0.18f, cy + s * 0.01f)
            path.lineTo(cx - s * 0.05f, cy + s * 0.13f)
            path.lineTo(cx + s * 0.19f, cy - s * 0.12f)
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
