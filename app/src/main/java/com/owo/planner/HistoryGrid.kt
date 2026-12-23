package com.owo.planner

// HISTORY CALENDAR (STAR, 2026-12-23; Planner feature #4): done periods in gold, shield-saved ones outlined, today ringed.
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import java.time.DayOfWeek
import java.time.LocalDate

class HistoryGrid(c: Context, private val g: Goal) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val r = RectF()
    private val cols = 7
    private val cells: List<Pair<Long, Int>>   // (id, state 0 empty 1 done 2 shield 3 future)
    private val now: Long
    init {
        val today = LocalDate.now()
        val daily = g.repeat == 1 || g.multi
        val list = ArrayList<Pair<Long, Int>>()
        if (daily) {
            val start = today.with(DayOfWeek.MONDAY).minusWeeks(4).toEpochDay()
            now = today.toEpochDay()
            for (d in start until start + 35) list += d to when { d > now -> 3; (g.multi && d in g.sess) || (!g.multi && d in g.hist) -> 1; d in g.shieldedP -> 2; else -> 0 }
        } else if (g.repeat == 2) {
            now = today.with(DayOfWeek.MONDAY).toEpochDay()
            for (i in 19 downTo 0) { val w = now - 7L * i; list += w to when { w in g.hist -> 1; w in g.shieldedP -> 2; else -> 0 } }
        } else {
            now = Rec.cur(3)
            for (i in 11 downTo 0) { val m = now - i; list += m to when { m in g.hist -> 1; m in g.shieldedP -> 2; else -> 0 } }
        }
        cells = list
        contentDescription = "History: ${list.count { it.second == 1 }} done out of ${list.count { it.second != 3 }}"
    }
    private val n get() = if (g.repeat == 3) 6 else if (g.repeat == 2 && !g.multi) 10 else cols
    override fun onMeasure(w: Int, h: Int) {
        val width = MeasureSpec.getSize(w); val size = width / n.toFloat()
        setMeasuredDimension(width, (size * ((cells.size + n - 1) / n)).toInt())
    }
    override fun onDraw(cv: Canvas) {
        val size = width / n.toFloat(); val gap = size * 0.18f; val acc = Pal.accent(g.long)
        cells.forEachIndexed { i, (id, st) ->
            val x = (i % n) * size; val y = (i / n) * size
            r.set(x + gap, y + gap, x + size - gap, y + size - gap)
            p.style = Paint.Style.FILL
            p.color = when (st) { 1 -> Pal.gold; 3 -> 0; else -> (Pal.line and 0x00FFFFFF) or 0x66000000 }
            if (st != 3) cv.drawRoundRect(r, size * 0.22f, size * 0.22f, p)
            if (st == 2) { p.style = Paint.Style.STROKE; p.strokeWidth = size * 0.08f; p.color = Pal.gold; cv.drawRoundRect(r, size * 0.22f, size * 0.22f, p) }
            if (id == now) { p.style = Paint.Style.STROKE; p.strokeWidth = size * 0.07f; p.color = acc
                r.inset(-gap * 0.55f, -gap * 0.55f); cv.drawRoundRect(r, size * 0.28f, size * 0.28f, p) }
        }
    }
}
