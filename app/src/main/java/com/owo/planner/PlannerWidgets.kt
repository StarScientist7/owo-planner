package com.owo.planner

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Paint

/** Planner's widgets: paper card, serif titles, sage/clay/gold ink (follows the phone's light/dark mode). */
private fun Canvas.paper(w: Float, h: Float) = card(w, h, Pal.card, 22f, Pal.line)
/** a watercolour wash (sage, gold, clay) soaked into the paper below [end] */
private fun Canvas.wash(w: Float, h: Float, end: Float) = glow(w, h, h - 2f, end + 8f, (if (Perk.on) intArrayOf(0xFFB8860B.toInt(), 0xFFFFE08A.toInt(), 0xFFB8860B.toInt()) else intArrayOf(Pal.sage, Pal.gold, Pal.clay)), 22f, 0x50)

private fun openTab(c: Context, tab: Int): PendingIntent = PendingIntent.getActivity(c, 7000 + tab,
    Intent(c, MainActivity::class.java).putExtra("tab", tab).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

/** Today's to-dos: open ones first, ticked ones faded; tap opens the To-do tab */
class TodoWidget : OwoWidget() {
    override fun tap(c: Context) = openTab(c, 4)
    override fun paint(c: Context, cv: Canvas, w: Float, h: Float) {
        cv.paper(w, h)
        val all = Todos.load(c)
        val open = all.filter { !it.done }; val done = all.filter { it.done }
        val pad = 16f
        cv.text("To-do", pad, 34f, 22f, Pal.ink, Fonts.serif)
        cv.text(if (open.isEmpty()) "all clear" else "${open.size} left", w - pad, 32f, 12.5f, Pal.muted, Fonts.sans, Paint.Align.RIGHT)
        if (all.isEmpty()) { cv.wash(w, h, 68f); cv.text("Nothing to do. Lucky you.", pad, 62f, 13.5f, Pal.muted, Fonts.serifIt, max = w - 2 * pad); return }
        val rows = ((h - 52f) / 24f).toInt().coerceAtLeast(1)
        if (all.size <= rows) cv.wash(w, h, 64f + 24f * (all.size - 1) + 6f)
        var y = 64f
        for (t in (open + done).take(rows)) {
            val x = pad + 8f
            if (t.done) { cv.dot(x, y - 4.5f, 7f, Pal.sage); cv.line(x - 3f, y - 4.5f, x - 0.5f, y - 1.5f, Pal.onInk, 1.6f); cv.line(x - 0.5f, y - 1.5f, x + 3.5f, y - 8f, Pal.onInk, 1.6f) }
            else cv.ring(x, y - 4.5f, 6.5f, 0f, Pal.muted, Pal.muted, 1.3f)
            val col = if (t.done) withAlpha(Pal.ink, 0.45f) else Pal.ink
            val alarm = if (!t.done && t.at > System.currentTimeMillis()) "  ⏰ " + android.text.format.DateFormat.getTimeFormat(c).format(java.util.Date(t.at)) else ""
            cv.text(t.text + alarm, x + 14f, y, 14f, col, Fonts.sans, max = w - x - 14f - pad)
            y += 24f
        }
        val more = open.size + done.size - rows
        if (more > 0 && y < h - 6f) cv.text("+$more more", pad + 22f, h - 10f, 11.5f, Pal.muted, Fonts.sans)
    }
}

/** The goal in motion: progress ring, title, and where it's at; tap opens Short (or Long) */
class GoalWidget : OwoWidget() {
    private fun pick(c: Context) = Store(c).goals.filter { !it.done && !it.failed }
        .sortedWith(compareBy<Goal>({ if (it.due < 0) Long.MAX_VALUE else it.due }, { -it.progress }, { it.created })).firstOrNull()
    override fun tap(c: Context) = openTab(c, if (pick(c)?.long == true) 1 else 0)
    override fun paint(c: Context, cv: Canvas, w: Float, h: Float) {
        cv.paper(w, h)
        val g = pick(c)
        val pad = 16f
        if (g == null) {
            cv.ring(w / 2, h / 2 - 12f, minOf(w, h) * 0.2f, 0f, Pal.line, Pal.sage, 4f)
            cv.text("Plant a new goal", w / 2, h - 20f, 14f, Pal.muted, Fonts.serifIt, Paint.Align.CENTER, w - 2 * pad); return
        }
        val acc = Pal.accent(g.long)
        val r = (minOf(w * 0.5f, h - 70f) / 2f).coerceIn(16f, 46f)
        val cy = 18f + r
        cv.ring(w / 2, cy, r, g.progress, withAlpha(acc, 0.18f), acc, 5f)
        cv.text("${(g.progress * 100).toInt()}%", w / 2, cy + r * 0.22f, r * 0.55f, Pal.ink, Fonts.serif, Paint.Align.CENTER)
        cv.text(g.title, w / 2, cy + r + 26f, 15.5f, Pal.ink, Fonts.serif, Paint.Align.CENTER, w - 2 * pad)
        val sub = when {
            g.repeat > 0 && g.streakNow > 0 -> "🔥 ${g.streakNow} ${Rec.unit[g.repeat]}${if (g.streakNow == 1) "" else "s"} in a row"
            g.plan && g.activeStep >= 0 -> "step ${g.activeStep + 1} of ${g.steps.size}"
            g.steps.isNotEmpty() -> "${g.steps.count { it.done }} of ${g.steps.size} steps"
            else -> if (g.long) "long-term" else "short-term"
        }
        if (cy + r + 46f < h) cv.text(sub, w / 2, cy + r + 44f, 12f, Pal.muted, Fonts.sans, Paint.Align.CENTER, w - 2 * pad)
    }
}

/** Best streak right now + keepsakes collected; tap opens Keepsakes */
class StreakWidget : OwoWidget() {
    override fun tap(c: Context) = openTab(c, 3)
    override fun paint(c: Context, cv: Canvas, w: Float, h: Float) {
        cv.paper(w, h)
        val best = Store(c).goals.filter { it.repeat > 0 && !it.done }.maxByOrNull { it.streakNow }
        val n = best?.streakNow ?: 0
        val kept = Stats(c).earned.length(); val total = Keep.all.size
        val pad = 16f; val mid = h / 2
        val bw = cv.text("🔥$n", pad, mid + 9f, 24f, if (n > 0) Pal.clay else Pal.muted, Fonts.serif)
        val line1 = if (n > 0) "${Rec.unit[best!!.repeat]}${if (n == 1) "" else "s"} in a row" else "no streak yet"
        cv.text(line1, pad + bw + 10f, mid - 2f, 13f, Pal.ink, Fonts.sans, max = w - bw - 2 * pad - 10f)
        cv.text("$kept/$total keepsakes", pad + bw + 10f, mid + 15f, 11.5f, Pal.gold, Fonts.sans, max = w - bw - 2 * pad - 10f)
    }
}
