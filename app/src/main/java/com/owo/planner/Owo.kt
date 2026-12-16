package com.owo.planner

// OWO, the scholar edition: Planner's little mascot. Same OWO as in TIK and Buzz (two round "O" eyes,
// a "w" mouth), here with round gold reading glasses and a pencil tucked behind his ear, in Planner's
// paper palette (cream, gold, clay, sage). Drawn in code, no images, never makes a sound.
//   • stage: a see-through layer over the header. scene() gives him floors measured from the REAL text
//     (after the last line of the greeting, whatever the name's length; after the summary line; between
//     the date and the (i)). Floors too narrow for him are skipped, so long names just move him elsewhere.
//   • portrait = true: a still OWO inside a card (welcome, tour, tips) who waves hello.
// Acts every 8-15 s: planning (notebook + ticks), gardening (a seed sprouts), climbing (builds steps,
// plants a flag), reading (pages turn), tending the ember (only while a streak is alive), late-night nap.

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class Owo(c: Context, private val portrait: Boolean = false) : View(c) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()
    private val rr = RectF()
    private val moving = ValueAnimator.areAnimatorsEnabled()
    private val PIf = PI.toFloat()

    // ---- the scene (stage mode) ----
    private var floorsOf: (() -> List<RectF>)? = null
    private var hideOf: (() -> RectF?)? = null
    private var avoidOf: (() -> List<RectF>)? = null
    /** true while any repeating goal has a live streak: unlocks "tending the ember" */
    var hasStreak: () -> Boolean = { false }
    fun scene(floors: () -> List<RectF>, hide: () -> RectF?, avoid: () -> List<RectF> = { emptyList() }) {
        floorsOf = floors; hideOf = hide; avoidOf = avoid
    }

    // ---- speech ----
    private var speech = ""; private var speechT = -1f; private var speechDur = 0f
    private var speechLayout: android.text.StaticLayout? = null
    private val tp = android.text.TextPaint(Paint.ANTI_ALIAS_FLAG)
    private var held = ""
    private fun sayHeld() { if (held.isNotEmpty()) { val h = held; held = ""; postDelayed({ say(h) }, 900) } }
    fun say(text: String) {
        if (!portrait && !onStage && text.isNotBlank()) { held = text; return }   // not out yet: say it when he walks on
        if (portrait || !onStage || text.isBlank()) return
        speech = text; speechT = 0f; speechLayout = null
        speechDur = (2.4f + text.length * 0.055f).coerceIn(2.8f, 6.5f)
        if (!moving) postDelayed({ speech = ""; speechT = -1f; invalidate() }, (speechDur * 1000).toLong())
        kick(); invalidate()
    }
    var talk: ((String) -> Unit)? = null
    private fun floors() = floorsOf?.invoke()?.filter { it.width() >= body * 3.2f }.orEmpty()

    // ---- where he is ----
    private var x = -1f; private var gy = -1f
    private var target = -1f
    private var floor = 0
    private var face = -1f
    private var onStage = !moving || portrait
    private var last = 0L
    private var clock = 0f
    private var hopT = -1f; private var hx0 = 0f; private var hy0 = 0f; private var hx1 = 0f; private var hy1 = 0f; private var hopTo = 0
    private var hopDur = 0.6f

    private var nextBlink = 2f; private var blinkT = -1f
    private var nextGlance = 3f; private var look = 0f; private var lookTo = 0f; private var lookDown = 0f
    private var nextStroll = 6f
    private var jumpT = -1f; private var waveT = -1f; private var nodT = -1f
    // ---- picked up by a finger ----
    private var pressed = false; private var dragging = false
    private var downX = 0f; private var downY = 0f
    private var dragX = 0f; private var dragG = 0f; private var swing = 0f; private var lastDragX = 0f
    private var fallT = -1f; private var fx0 = 0f; private var fg0 = 0f; private var fx1 = 0f; private var fg1 = 0f
    private var fallFloor = 0; private var fallDur = 0.4f; private var landT = -1f
    private val slop = android.view.ViewConfiguration.get(c).scaledTouchSlop

    // ---- acts ----
    private var act = ""; private var actT = 0f; private var actReady = false; private var nextAct = 9f
    private class Bit(val x: Float, val glyph: String, val color: Int, val life: Float, val rise: Float, var t: Float = 0f, val dy: Float = 0f)
    private val bits = ArrayList<Bit>(); private var bitEvery = 0f
    private var count = 0
    private var propX = 0f                                  // where a prop (pot, steps, ember) stands

    private fun d(v: Float) = context.dp(v)
    private val body get() = d(13f)
    private val k get() = if (portrait) height / context.dp(56f) else 1f
    private val wide get() = width / k
    private fun cur() = floors().getOrNull(floor) ?: floors().firstOrNull()
    private fun lo() = (cur()?.left ?: 0f) + body * 1.5f
    private fun hi() = (cur()?.right ?: wide) - body * 1.5f

    init {
        contentDescription = "OWO, Planner's little mascot"
        if (portrait) nextAct = 1e9f
    }

    override fun onMeasure(w: Int, h: Int) =
        if (portrait) setMeasuredDimension(resolveSize(context.dpi(56), w), resolveSize(context.dpi(56), h))
        else setMeasuredDimension(MeasureSpec.getSize(w),
            if (MeasureSpec.getMode(h) == MeasureSpec.EXACTLY) MeasureSpec.getSize(h) else 0)

    fun wave() { if (moving) { waveT = 0f; kick() } }

    /** on opening: he hops down from behind the (i) onto the first floor that fits him */
    fun enter() {
        if (!moving || portrait) { onStage = true; place(); invalidate(); sayHeld(); return }
        if (onStage) return
        val f = floors().firstOrNull() ?: run { postDelayed({ enter() }, 800); return }   // layout not ready yet
        val h = hideOf?.invoke()
        onStage = true; floor = 0; face = -1f; sayHeld()
        if (h == null) { place(); kick(); return }
        x = h.centerX(); gy = h.bottom - d(2f)
        hx0 = x; hy0 = gy; hopTo = 0
        hx1 = (f.left + f.width() * (0.5f + Random.nextFloat() * 0.3f)).coerceIn(f.left + body * 1.5f, f.right - body * 1.5f)
        hy1 = f.bottom; hopDur = 0.75f; hopT = 0f
        kick()
    }
    private fun place() {
        if (portrait) return
        val f = floors().firstOrNull() ?: return
        floor = 0; gy = f.bottom; x = (lo() + hi()) / 2; target = x
    }

    // ---------------------------------------------------------------- reactions (called by Planner)
    fun react(what: String) {
        if (!onStage || portrait || !moving) return
        when (what) {
            "step" -> { if (act.isEmpty() || act == "write") { nodT = 0f; bits += Bit(x + body * 0.8f, "✓", Pal.sage, 1.0f, d(14f)) } }
            "add" -> { endAct(); waveT = 0f }
            "done", "keep" -> { endAct(); jumpT = 0f; startAct("cheer") }
            "streak" -> { endAct(); jumpT = 0f; startAct("cheer"); bits += Bit(x, "🔥", Pal.clay, 1.3f, d(20f)) }
        }
        kick()
    }

    // ---------------------------------------------------------------- touch
    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (portrait || !onStage || !moving) return false
        val r = body
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val near = hopT < 0 && fallT < 0 && abs(e.x - x) < r * 2.2f && abs(e.y - (gy - r * 1.3f)) < r * 2.2f
                if (!near) return false
                pressed = true; downX = e.x; downY = e.y
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                if (!pressed) return false
                if (!dragging && kotlin.math.hypot(e.x - downX, e.y - downY) > slop) {
                    dragging = true; parent?.requestDisallowInterceptTouchEvent(true)
                    endAct(); jumpT = -1f; waveT = -1f
                    lastDragX = x
                }
                if (dragging) { holdAt(e.x, e.y); kick() }
            }
            MotionEvent.ACTION_UP -> {
                if (dragging) drop()
                else if (pressed) {
                    val wasNapping = act == "nap"
                    endAct(); jumpT = 0f; waveT = if (wasNapping) -1f else 0f
                    if (wasNapping) bits += Bit(x, "!", Pal.clay, 0.9f, d(12f))
                    face = if (Random.nextBoolean()) -1f else 1f; kick(); performClick()
                    talk?.invoke(if (wasNapping) OwoLines.wake() else if (Random.nextInt(3) == 0) OwoLines.tap() else "")
                }
                pressed = false
            }
            MotionEvent.ACTION_CANCEL -> { if (dragging) drop(); pressed = false }
        }
        return true
    }

    private fun holdAt(fx: Float, fy: Float) {
        val r = body
        dragX = fx.coerceIn(r * 1.3f, width - r * 1.3f)
        dragG = (fy + r * 2.2f).coerceIn(r * 2.4f, height.toFloat() + r * 0.5f)
    }

    private fun drop() {
        dragging = false; pressed = false
        val fl = floors()
        if (fl.isEmpty()) { x = dragX; gy = dragG; target = x; return }
        val r = body
        fun cost(f: RectF): Float {
            val out = when { dragX < f.left -> f.left - dragX; dragX > f.right -> dragX - f.right; else -> 0f }
            val below = f.bottom - dragG
            return out + (if (below >= -r) below * 0.6f else -below * 2f)
        }
        val i = fl.indices.minBy { cost(fl[it]) }
        val f = fl[i]
        fx0 = dragX; fg0 = dragG
        fx1 = dragX.coerceIn(f.left + r * 1.5f, f.right - r * 1.5f); fg1 = f.bottom
        fallFloor = i
        fallDur = (0.18f + kotlin.math.sqrt(abs(fg1 - fg0) / d(300f))).coerceIn(0.18f, 0.6f)
        fallT = 0f; kick()
        if (Random.nextInt(3) == 0) talk?.invoke(OwoLines.drop())
    }
    override fun performClick(): Boolean { super.performClick(); return true }

    override fun onSizeChanged(w: Int, h: Int, ow: Int, oh: Int) {
        if (portrait) { x = wide / 2; target = x; return }
        if (onStage && gy < 0) post { place(); invalidate() }
    }

    // ---- runs only while visible ----
    private val seen = Rect()
    private fun visible() = isAttachedToWindow && windowVisibility == VISIBLE && isShown && getGlobalVisibleRect(seen)
    private var ticking = false
    private fun kick() { if (moving && !ticking) { ticking = true; last = 0L; postInvalidateOnAnimation() } }
    private val retry = Runnable { if (visible()) kick() else recheck() }
    private fun recheck() { removeCallbacks(retry); postDelayed(retry, 600) }
    override fun onWindowVisibilityChanged(v: Int) { super.onWindowVisibilityChanged(v); if (v == VISIBLE) kick() }
    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        kick(); if (portrait) postDelayed({ wave() }, 250)
    }
    override fun onDetachedFromWindow() { removeCallbacks(retry); ticking = false; super.onDetachedFromWindow() }

    // ---------------------------------------------------------------- life
    private fun step(dt: Float) {
        clock += dt
        val napping = act == "nap" && actReady
        nextBlink -= dt
        if (nextBlink <= 0 && !napping) { blinkT = 0f; nextBlink = 2.5f + Random.nextFloat() * 2.5f; if (Random.nextInt(5) == 0) nextBlink = 0.35f }
        if (blinkT >= 0) { blinkT += dt; if (blinkT > 0.16f) blinkT = -1f }
        nextGlance -= dt
        if (nextGlance <= 0 && act.isEmpty()) {
            lookTo = listOf(-1f, -0.5f, 0f, 0f, 0.5f, 1f).random(); lookDown = 0f
            nextGlance = 1.5f + Random.nextFloat() * 3f
        }
        look += (lookTo - look) * (dt * 6f).coerceAtMost(1f)
        bits.forEach { it.t += dt }; bits.removeAll { it.t > it.life }
        if (jumpT >= 0) { jumpT += dt; if (jumpT > 0.45f) jumpT = -1f }
        if (waveT >= 0) { waveT += dt; if (waveT > 1.1f) waveT = -1f }
        if (nodT >= 0) { nodT += dt; if (nodT > 0.5f) nodT = -1f }
        if (speechT >= 0) { speechT += dt; if (speechT > speechDur) { speechT = -1f; speech = "" } }
        if (portrait || !onStage) return

        if (landT >= 0) { landT += dt; if (landT > 0.3f) landT = -1f }
        if (dragging) {
            swing += ((lastDragX - dragX) * 0.9f - swing) * (dt * 8f).coerceAtMost(1f)
            lastDragX = dragX; lookTo = 0f
            return
        }
        if (fallT >= 0) {
            fallT += dt / fallDur
            if (fallT >= 1f) { fallT = -1f; x = fx1; gy = fg1; floor = fallFloor; target = x; landT = 0f; swing = 0f; nextStroll = 3f }
            return
        }
        if (hopT >= 0) {
            hopT += dt / hopDur
            if (hopT >= 1f) { hopT = -1f; x = hx1; gy = hy1; floor = hopTo; target = x; hopDur = 0.6f; landT = 0f }
            return
        }
        val fl = floors()
        if (fl.isEmpty()) return
        if (floor >= fl.size) { hopTo(nearest(fl)); return }
        // his floor moved under him (e.g. the name changed): if he's no longer on it, hop to the nearest one that fits
        val here = fl[floor]
        if (x < here.left + body * 0.5f || x > here.right - body * 0.5f || abs(gy - here.bottom) > body * 0.6f) {
            endAct(); hopTo(nearest(fl)); return
        }
        gy = here.bottom
        if (target > hi() + 1 && x <= hi() + 1) target = hi()      // the floor got shorter (e.g. a longer name)
        if (target < lo() - 1 && x >= lo() - 1) target = lo()
        if (x > hi() + body && act.isEmpty() && abs(target - x) < 1f) target = hi()

        if (act.isEmpty() && abs(target - x) < 1f && jumpT < 0) {
            nextAct -= dt
            if (nextAct <= 0) {
                val h = java.time.LocalTime.now().hour
                val pool = mutableListOf("write", "garden", "climb", "read")
                if (hasStreak()) { pool += "ember"; pool += "ember" }
                if (h >= 22 || h < 5) { pool += "nap"; pool += "nap" }
                startAct(pool.random())
            }
        }
        if (act.isNotEmpty()) runAct(dt)

        if (act.isEmpty() && abs(target - x) < 1f) {
            nextStroll -= dt
            if (nextStroll <= 0) {
                nextStroll = 6f + Random.nextFloat() * 8f
                if (fl.size > 1 && Random.nextFloat() < 0.35f) hopTo((floor + 1) % fl.size)
                else target = lo() + Random.nextFloat() * (hi() - lo()).coerceAtLeast(0f)
            }
        }
        val dx = target - x
        if (abs(dx) >= 1f) {
            face = if (dx < 0) -1f else 1f; if (act.isEmpty()) lookTo = face
            x += dx.coerceIn(-d(32f) * dt, d(32f) * dt)
        }
    }

    private fun nearest(fl: List<RectF>): Int = fl.indices.minBy { i ->
        val f = fl[i]; val dx = when { x < f.left -> f.left - x; x > f.right -> x - f.right; else -> 0f }
        dx + abs(f.bottom - gy) }

    private fun hopTo(n: Int) {
        val f = floors().getOrNull(n) ?: return
        hx0 = x; hy0 = gy; hopTo = n
        hx1 = (f.left + body * 1.5f + Random.nextFloat() * (f.width() - body * 3f).coerceAtLeast(0f))
        hy1 = f.bottom; hopT = 0f
        face = if (hx1 < x) -1f else 1f; lookTo = face
    }

    // ---------------------------------------------------------------- acts
    fun doAct(a: String) {
        if (!onStage || portrait || !moving) return
        endAct(); if (a == "hop") { if (hopT < 0) hopTo((floor + 1) % floors().size.coerceAtLeast(1)) } else startAct(a); kick()
    }

    private fun startAct(a: String) {
        act = a; actT = 0f; bitEvery = 0.2f; actReady = true; count = 0
        if (a == "garden" || a == "climb" || a == "ember") {   // a prop beside him: make room on whichever side has more
            val room = d(if (a == "climb") 50f else 40f)
            val leftRoom = x - lo(); val rightRoom = hi() - x
            if (leftRoom >= room || leftRoom >= rightRoom) { target = if (leftRoom >= room) x else (lo() + room).coerceAtMost(hi()); face = -1f }
            else { target = if (rightRoom >= room) x else (hi() - room).coerceAtLeast(lo()); face = 1f }
            actReady = false
        }
    }
    private fun endAct() { act = ""; actReady = false; nextAct = 8f + Random.nextFloat() * 7f; lookDown = 0f }
    private fun runAct(dt: Float) {
        if (!actReady) {
            if (abs(target - x) < 1f) {
                actReady = true
                val side = if (x - lo() >= hi() - x) -1f else 1f
                face = side; propX = x + side * body * (if (act == "climb") 2.6f else 2.2f)
            } else return
        }
        actT += dt
        bitEvery -= dt
        when (act) {
            "write" -> {
                lookTo = 0f; lookDown = 1f
                if (actT > 0.6f && bitEvery <= 0 && count < 3) { bitEvery = 1.1f; count++; bits += Bit(x + body * 1.2f, "✓", Pal.sage, 1.3f, d(16f), dy = -body * 0.2f) }
                if (actT > 4.4f) endAct()
            }
            "garden" -> {
                lookTo = face; lookDown = 0.6f
                if (actT in 0.4f..1.9f && bitEvery <= 0) { bitEvery = 0.18f; bits += Bit(propX + (Random.nextFloat() - 0.5f) * body * 0.5f, "·", Pal.sage, 0.45f, -d(10f), dy = -body * 0.2f) }
                if (actT > 3.6f && count == 0) { count = 1; lookDown = 0f }
                if (actT > 5.2f) endAct()
            }
            "climb" -> {
                lookTo = face
                if (actT > 3.2f && count == 0) { count = 1; jumpT = 0f; bits += Bit(propX, "✦", Pal.gold, 0.9f, d(18f), dy = -body * 1.6f) }
                if (actT > 4.8f) endAct()
            }
            "read" -> {
                lookTo = 0f; lookDown = 1f
                if (actT > 5.4f) endAct()
            }
            "ember" -> {
                lookTo = face; lookDown = 0.5f
                if (bitEvery <= 0) { bitEvery = 0.4f; bits += Bit(propX + (Random.nextFloat() - 0.5f) * body * 0.4f, "·", Pal.gold, 0.9f, d(22f), dy = body * 1.2f) }
                if (actT > 5.2f) endAct()
            }
            "nap" -> {
                if (bitEvery <= 0) { bitEvery = 0.9f; bits += Bit(x + body * 0.7f, listOf("z", "Z", "z").random(), Pal.muted, 2.2f, d(30f)) }
                if (actT > 9f) endAct()
            }
            "cheer" -> {
                if (bitEvery <= 0 && actT < 0.8f) {
                    bitEvery = 0.12f
                    bits += Bit(x + (Random.nextFloat() - 0.5f) * body * 3f, "✦", listOf(Pal.gold, Pal.clay, Pal.sage).random(), 0.9f, d(22f))
                }
                if (actT > 1.4f) endAct()
            }
        }
    }

    // ---------------------------------------------------------------- drawing
    override fun onDraw(c: Canvas) {
        if (moving && ticking) {
            if (!visible()) { ticking = false; recheck(); return }
            val now = SystemClock.uptimeMillis()
            val dt = if (last == 0L) 0f else ((now - last) / 1000f).coerceAtMost(0.05f)
            last = now; step(dt)
            postInvalidateOnAnimation()
        }
        if (!onStage) return
        if (!portrait && gy < 0) return
        c.save(); c.scale(k, k)
        if (!dragging && fallT < 0) hideOf?.invoke()?.let { h ->
            path.reset(); path.addCircle(h.centerX(), h.centerY(), h.width() / 2 + d(1.5f), Path.Direction.CW)
            c.clipOutPath(path)
        }
        val r = body
        val hopping = hopT >= 0
        val walking = !hopping && abs(target - x) >= 1f
        var cxBase = x; var ground = if (portrait) height / k - d(5f) else gy
        var lift = 0f
        val held = dragging
        if (held) { cxBase = dragX; ground = dragG }
        if (fallT >= 0) { val t = fallT * fallT; cxBase = fx0 + (fx1 - fx0) * fallT; ground = fg0 + (fg1 - fg0) * t }
        if (hopping) {
            val t = hopT
            cxBase = hx0 + (hx1 - hx0) * t
            ground = hy0 + (hy1 - hy0) * t
            lift = sin(PI * t).toFloat() * d(16f)
        }
        val hop = if (jumpT >= 0) sin(PI * jumpT / 0.45f).toFloat() * d(12f) else 0f
        val bob = if (walking) abs(sin(clock * 9f)) * d(1.8f) else 0f
        val napping = act == "nap" && actReady
        val breathe = when { !moving || walking -> 0f; napping -> sin(clock * 1.3f) * 0.06f; else -> sin(clock * 2.4f) * 0.035f }
        val nod = if (nodT >= 0) sin(PIf * nodT / 0.5f) * d(2f) else 0f
        val cx = cxBase
        val cy = ground - d(4f) - r - hop - bob - lift
        val airborne = held || fallT >= 0

        // floating bits (ticks, z's, sparkles, water drops, sparks) behind him
        if (bits.isNotEmpty()) {
            p.style = Paint.Style.FILL; p.textAlign = Paint.Align.CENTER; p.typeface = Fonts.sansMed
            for (b in bits) {
                val f = b.t / b.life
                val zz = b.glyph == "z" || b.glyph == "Z"
                p.textSize = d(when { zz -> 11f + 5f * f; b.glyph == "·" -> 18f; else -> 12f + 4f * f })
                p.color = alpha(b.color, (if (f < 0.15f) f / 0.15f else 1f - (f - 0.15f) / 0.85f).coerceIn(0f, 1f))
                val drift = if (zz) f * d(14f) else if (b.glyph == "·") 0f else sin(b.t * 5f) * d(4f)
                c.drawText(b.glyph, b.x + drift, cy - r * 0.7f - f * b.rise + b.dy, p)
            }
        }
        if (actReady && !airborne) when (act) {
            "garden" -> drawPot(c, ground, r)
            "climb" -> drawSteps(c, ground, r)
            "ember" -> drawEmber(c, ground, r)
        }

        if (!airborne) {
            p.style = Paint.Style.FILL; p.color = alpha(0xFF000000.toInt(), if (Pal.dark) 0.45f else 0.12f)
            val sw = r * (0.95f - (hop + lift) / d(40f)).coerceAtLeast(0.4f)
            rr.set(cx - sw, ground - d(2.2f), cx + sw, ground + d(1.8f)); c.drawOval(rr, p)
        }

        // feet
        val step = if (walking) sin(clock * 9f) * d(2.5f) else 0f
        p.color = if (Pal.dark) 0xFF5A524A.toInt() else 0xFF4A3F37.toInt()
        for ((i, side) in listOf(-1f, 1f).withIndex()) {
            val fx = cx + side * r * 0.45f + (if (i == 0) step else -step)
            val up = when {
                airborne -> -d(1.5f) + (if (held) sin(clock * 8f + i * 2f) * d(1.6f) else 0f)
                hop > 0 || lift > 0 -> (hop + lift) * 0.7f
                walking && (i == 0) == (step > 0) -> abs(step) * 0.6f
                else -> 0f
            }
            val fy = ground - d(3.2f) - up
            rr.set(fx - d(4f), fy - d(2.6f), fx + d(4f), fy + d(2.6f)); c.drawOval(rr, p)
        }

        c.save()
        if (held) c.rotate((swing * 0.6f).coerceIn(-28f, 28f) + sin(clock * 5f) * 3f, cx, cy - r)
        if (napping) c.rotate(6f, cx, ground)                                       // head drooping over the book
        if (landT >= 0) { val q = sin(PI * landT / 0.3f).toFloat() * 0.16f; c.scale(1f + q, 1f - q, cx, ground) }
        c.scale(1f - breathe * 0.6f, 1f + breathe, cx, cy + r)
        c.translate(0f, nod)

        drawPencil(c, cx, cy, r)                                                   // behind his head: only the end pokes out
        // body
        p.style = Paint.Style.FILL; p.color = cream()
        rr.set(cx - r * 1.08f, cy - r, cx + r * 1.08f, cy + r); c.drawOval(rr, p)
        if (!Pal.dark) { p.style = Paint.Style.STROKE; p.strokeWidth = d(1.2f); p.color = alpha(0xFF000000.toInt(), 0.2f); c.drawOval(rr, p) }

        // face
        val fx = cx + look * r * 0.22f + face * r * 0.06f
        val ey = cy - r * 0.1f + lookDown * r * 0.08f
        val eo = r * 0.38f; val er = r * 0.22f
        val ink = 0xFF2B2724.toInt()
        val happy = act == "cheer" || (act == "garden" && count == 1) || (act == "climb" && count == 1) || (act == "ember" && actReady)
        val shut = napping && !airborne
        p.strokeCap = Paint.Cap.ROUND
        for (side in listOf(-1f, 1f)) {
            val ex = fx + side * eo
            p.style = Paint.Style.STROKE; p.strokeWidth = d(1.7f); p.color = ink
            when {
                airborne -> { c.drawCircle(ex, ey, er * 1.1f, p); p.style = Paint.Style.FILL; c.drawCircle(ex, ey, er * 0.3f, p) }
                happy -> { rr.set(ex - er, ey - er * 0.6f, ex + er, ey + er * 1.2f); c.drawArc(rr, 200f, 140f, false, p) }
                shut -> c.drawLine(ex - er, ey + er * 0.2f, ex + er, ey + er * 0.2f, p)
                blinkT >= 0 -> c.drawLine(ex - er, ey, ex + er, ey, p)
                else -> {
                    c.drawCircle(ex, ey, er, p)
                    p.style = Paint.Style.FILL
                    c.drawCircle(ex + look * er * 0.35f, ey + er * (0.1f + 0.3f * lookDown), er * 0.45f, p)
                }
            }
        }
        drawGlasses(c, cx, fx, ey, eo, er, r)
        p.style = Paint.Style.FILL; p.color = alpha(Pal.clay, if (happy) 0.5f else 0.32f)
        for (side in listOf(-1f, 1f)) { rr.set(fx + side * r * 0.78f - d(2.6f), ey + r * 0.3f, fx + side * r * 0.78f + d(2.6f), ey + r * 0.48f); c.drawOval(rr, p) }
        // mouth
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.6f); p.strokeJoin = Paint.Join.ROUND; p.color = ink
        val my = cy + r * 0.4f
        val talking = speechT in 0f..(0.35f + speech.length * 0.045f).coerceAtMost(3f) && ((speechT * 8f).toInt() % 2 == 0)
        when {
            airborne -> c.drawCircle(fx, my + r * 0.08f, r * 0.12f, p)
            talking && !shut -> { p.style = Paint.Style.FILL; rr.set(fx - r * 0.15f, my - r * 0.02f, fx + r * 0.15f, my + r * 0.24f); c.drawOval(rr, p) }
            shut -> c.drawCircle(fx, my + r * 0.06f, r * 0.07f, p)
            else -> {
                val mw = r * 0.24f; val mh = r * (if (hop > d(4f) || act == "cheer") 0.24f else 0.15f)
                path.reset()
                path.moveTo(fx - mw, my); path.lineTo(fx - mw / 2, my + mh); path.lineTo(fx, my)
                path.lineTo(fx + mw / 2, my + mh); path.lineTo(fx + mw, my)
                c.drawPath(path, p)
            }
        }

        when {
            airborne -> { arm(c, cx, cy, r, -1f, 0.9f + sin(clock * 9f) * 0.3f); arm(c, cx, cy, r, 1f, 0.9f + sin(clock * 9f + 2f) * 0.3f) }
            waveT >= 0 -> arm(c, cx, cy, r, face, Math.toRadians(45.0 + 28.0 * sin(waveT * 14f)).toFloat())
            act == "cheer" -> { arm(c, cx, cy, r, -1f, 1.2f + 0.2f * sin(actT * 16f)); arm(c, cx, cy, r, 1f, 1.2f + 0.2f * sin(actT * 16f + 1f)) }
            act == "write" -> drawNotebook(c, cx, cy, r)
            act == "read" || napping -> drawBook(c, cx, cy, r, napping)
            act == "garden" && actReady -> drawCan(c, cx, cy, r)
            act == "ember" && actReady -> { arm(c, cx, cy, r, face, 0.2f + sin(clock * 3f) * 0.08f) }   // warming a hand
            act == "climb" && actReady && actT < 3.2f -> arm(c, cx, cy, r, face, 0.15f + abs(sin(actT * 6f)) * 0.5f)
        }
        c.restore()
        c.restore()
        if (speechT >= 0 && speech.isNotEmpty() && !portrait) drawSpeech(c, cx, cy, r)
    }

    /** round gold reading glasses; the side arms run to the edge of his head, never past it */
    private fun drawGlasses(c: Canvas, bodyX: Float, fx: Float, ey: Float, eo: Float, er: Float, r: Float) {
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.3f); p.color = Pal.gold
        val gr = er * 1.55f
        for (s in listOf(-1f, 1f)) c.drawCircle(fx + s * eo, ey, gr, p)
        c.drawLine(fx - eo + gr, ey - er * 0.2f, fx + eo - gr, ey - er * 0.2f, p)             // bridge
        val leftEdge = bodyX - r * 1.0f; val rightEdge = bodyX + r * 1.0f
        if (fx - eo - gr > leftEdge + d(1f)) c.drawLine(fx - eo - gr, ey - er * 0.3f, leftEdge, ey - er * 0.55f, p)
        if (fx + eo + gr < rightEdge - d(1f)) c.drawLine(fx + eo + gr, ey - er * 0.3f, rightEdge, ey - er * 0.55f, p)
    }

    /** a pencil tucked behind his ear */
    private fun drawPencil(c: Canvas, cx: Float, cy: Float, r: Float) {
        c.save(); c.rotate(-50f, cx + r * 0.62f, cy - r * 0.62f)
        val px = cx + r * 0.62f; val py = cy - r * 0.62f; val len = r * 1.3f; val w = r * 0.2f
        p.style = Paint.Style.FILL; p.color = Pal.gold
        rr.set(px - len / 2, py - w / 2, px + len / 2, py + w / 2); c.drawRect(rr, p)
        p.color = Pal.clay; rr.set(px + len / 2 - w * 0.2f, py - w / 2, px + len / 2 + w * 0.9f, py + w / 2); c.drawRoundRect(rr, w * 0.3f, w * 0.3f, p)   // eraser
        p.color = 0xFFE8D7B8.toInt(); path.reset(); path.moveTo(px - len / 2, py - w / 2); path.lineTo(px - len / 2 - w * 1.1f, py); path.lineTo(px - len / 2, py + w / 2); path.close(); c.drawPath(path, p)
        p.color = 0xFF2B2724.toInt(); c.drawCircle(px - len / 2 - w * 0.95f, py, w * 0.16f, p)  // lead
        c.restore()
    }

    private fun drawSpeech(c: Canvas, cx: Float, cy: Float, r: Float) {
        tp.typeface = Fonts.serifIt; tp.textSize = d(15.5f); tp.color = Pal.ink
        val maxW = (width * 0.55f).toInt().coerceAtLeast(d(120f).toInt())
        val lay = speechLayout ?: android.text.StaticLayout.Builder.obtain(speech, 0, speech.length, tp, maxW)
            .setLineSpacing(0f, 1.0f).setIncludePad(false).build().also { speechLayout = it }
        var tw = 0f; for (i in 0 until lay.lineCount) tw = maxOf(tw, lay.getLineWidth(i))
        val padX = d(12f); val padY = d(7f); val tail = d(7f)
        val bw = tw + padX * 2; val bh = lay.height + padY * 2
        val headY = cy - r * 0.4f
        val cands = listOf(
            RectF(cx - r * 1.5f - tail - bw, headY - bh / 2, cx - r * 1.5f - tail, headY + bh / 2),
            RectF(cx - bw / 2, cy - r * 1.35f - tail - bh, cx + bw / 2, cy - r * 1.35f - tail),
            RectF(cx + r * 1.5f + tail, headY - bh / 2, cx + r * 1.5f + tail + bw, headY + bh / 2),
            RectF(cx - bw + r, cy + r + tail + d(4f), cx + r, cy + r + tail + d(4f) + bh),
            RectF(cx + r * 0.6f - bw, cy - r * 1.35f - tail - bh, cx + r * 0.6f, cy - r * 1.35f - tail))
        val avoid = avoidOf?.invoke().orEmpty() + listOfNotNull(hideOf?.invoke())
        fun cost(b: RectF): Float {
            var k = 0f
            if (b.left < 0) k += -b.left * 40; if (b.right > width) k += (b.right - width) * 40
            if (b.top < -d(2f)) k += (-d(2f) - b.top) * 60; if (b.bottom > height + d(4f)) k += (b.bottom - height - d(4f)) * 40
            for (a in avoid) { val o = RectF(); if (o.setIntersect(a, b)) k += o.width() * o.height() / d(1f) }
            return k
        }
        val (bi, best) = cands.withIndex().minBy { cost(it.value) }
        val b = RectF(best); if (b.left < d(2f)) b.offset(d(2f) - b.left, 0f); if (b.right > width - d(2f)) b.offset(width - d(2f) - b.right, 0f)
        val a = (minOf(speechT / 0.18f, (speechDur - speechT) / 0.3f)).coerceIn(0f, 1f)
        val pop = 0.85f + 0.15f * (speechT / 0.18f).coerceAtMost(1f)
        c.save(); c.scale(pop, pop, b.centerX(), b.centerY())
        path.reset()
        val tx: Float; val ty: Float
        when (bi) {
            0 -> { tx = b.right; ty = headY.coerceIn(b.top + d(8f), b.bottom - d(8f)); path.moveTo(tx - d(1f), ty - d(5f)); path.lineTo(tx + tail, ty + d(1f)); path.lineTo(tx - d(1f), ty + d(5f)) }
            1 -> { tx = cx.coerceIn(b.left + d(12f), b.right - d(12f)); ty = b.bottom; path.moveTo(tx - d(5f), ty - d(1f)); path.lineTo(tx, ty + tail); path.lineTo(tx + d(5f), ty - d(1f)) }
            2 -> { tx = b.left; ty = headY.coerceIn(b.top + d(8f), b.bottom - d(8f)); path.moveTo(tx + d(1f), ty - d(5f)); path.lineTo(tx - tail, ty + d(1f)); path.lineTo(tx + d(1f), ty + d(5f)) }
            4 -> { tx = (cx - r * 0.2f).coerceIn(b.left + d(12f), b.right - d(12f)); ty = b.bottom; path.moveTo(tx - d(5f), ty - d(1f)); path.lineTo(tx + d(2f), ty + tail); path.lineTo(tx + d(5f), ty - d(1f)) }
            else -> { tx = (cx - r * 0.3f).coerceIn(b.left + d(12f), b.right - d(12f)); ty = b.top; path.moveTo(tx - d(5f), ty + d(1f)); path.lineTo(tx + d(2f), ty - tail); path.lineTo(tx + d(5f), ty + d(1f)) }
        }
        path.close()
        val bubble = Path().apply { addRoundRect(b, d(14f), d(14f), Path.Direction.CW) }
        bubble.op(path, Path.Op.UNION); path.set(bubble)
        p.style = Paint.Style.FILL; p.color = alpha(Pal.card, a)
        p.setShadowLayer(d(8f), 0f, d(2f), alpha(0xFF000000.toInt(), (if (Pal.dark) 0.35f else 0.14f) * a)); c.drawPath(path, p); p.clearShadowLayer()
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.1f); p.color = alpha(Pal.gold, 0.7f * a); c.drawPath(path, p)
        tp.alpha = (255 * a).toInt()      // each line by hand: Layout.draw() skips lines that fall outside OWO's own box
        for (i in 0 until lay.lineCount)
            c.drawText(speech, lay.getLineStart(i), lay.getLineEnd(i), b.left + padX + lay.getLineLeft(i), b.top + padY + lay.getLineBaseline(i), tp)
        c.restore()
    }

    private fun arm(c: Canvas, cx: Float, cy: Float, r: Float, side: Float, a: Float) {
        val len = r * 0.85f
        val sx = cx + side * r * 0.92f; val sy = cy + r * 0.38f
        val ex = sx + side * cos(a) * len; val ey = sy - sin(a) * len
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d(3.4f); p.color = cream()
        c.drawLine(sx, sy, ex, ey, p)
        p.style = Paint.Style.FILL; c.drawCircle(ex, ey, d(2.8f), p)
        if (!Pal.dark) { p.style = Paint.Style.STROKE; p.strokeWidth = d(1f); p.color = alpha(0xFF000000.toInt(), 0.2f); c.drawCircle(ex, ey, d(2.8f), p) }
    }
    private fun hand(c: Canvas, sx: Float, sy: Float, ex: Float, ey: Float) {
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d(3.2f); p.color = cream()
        c.drawLine(sx, sy, ex, ey, p); p.style = Paint.Style.FILL; c.drawCircle(ex, ey, d(2.6f), p)
    }

    /** a tiny notebook held in front, one hand scribbling with a pencil */
    private fun drawNotebook(c: Canvas, cx: Float, cy: Float, r: Float) {
        val up = (actT / 0.3f).coerceAtMost(1f)
        val nx = cx; val ny = cy + r * 0.85f - up * r * 0.15f
        p.style = Paint.Style.FILL; p.color = Pal.clay
        rr.set(nx - r * 0.75f, ny - r * 0.45f, nx + r * 0.75f, ny + r * 0.42f); c.drawRoundRect(rr, d(2f), d(2f), p)
        p.color = 0xFFFFFCF7.toInt(); rr.inset(d(1.6f), d(1.6f)); c.drawRect(rr, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d(0.8f); p.color = alpha(0xFF8C8279.toInt(), 0.7f)
        val lines = ((actT - 0.4f) / 1.1f).toInt().coerceIn(0, 3)
        for (i in 0 until 3) {
            val y = rr.top + rr.height() * (0.3f + i * 0.25f)
            val w = if (i < lines) 1f else if (i == lines) ((actT - 0.4f) % 1.1f / 1.1f).coerceIn(0f, 1f) else 0f
            if (w > 0f) c.drawLine(rr.left + d(2f), y, rr.left + d(2f) + (rr.width() - d(4f)) * w, y, p)
        }
        val hx = rr.left + d(3f) + (rr.width() - d(6f)) * (((actT - 0.4f) % 1.1f / 1.1f).coerceIn(0f, 1f)) + sin(actT * 30f) * d(0.6f)
        val hy = rr.top + rr.height() * (0.3f + lines.coerceAtMost(2) * 0.25f) - d(1f)
        hand(c, cx - r * 0.85f, cy + r * 0.4f, nx - r * 0.7f, ny)                  // holding hand
        hand(c, cx + r * 0.85f, cy + r * 0.35f, hx, hy)                            // writing hand
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.6f); p.color = Pal.gold
        c.drawLine(hx, hy, hx + d(4f), hy - d(6f), p)
    }

    /** a little book open in his hands; a page turns every ~1.4 s (or he naps over it) */
    private fun drawBook(c: Canvas, cx: Float, cy: Float, r: Float, napping: Boolean) {
        val bx = cx; val by = cy + r * 0.78f
        val w = r * 0.72f; val h = r * 0.5f
        p.style = Paint.Style.FILL; p.color = Pal.clay
        rr.set(bx - w - d(1.5f), by - h - d(1f), bx + w + d(1.5f), by + h * 0.6f + d(1.5f)); c.drawRoundRect(rr, d(2f), d(2f), p)
        p.color = 0xFFFFFCF7.toInt()
        rr.set(bx - w, by - h, bx - d(0.6f), by + h * 0.6f); c.drawRect(rr, p)
        rr.set(bx + d(0.6f), by - h, bx + w, by + h * 0.6f); c.drawRect(rr, p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d(0.7f); p.color = alpha(0xFF8C8279.toInt(), 0.6f)
        for (i in 0 until 3) { val y = by - h * 0.6f + i * h * 0.45f
            c.drawLine(bx - w + d(2f), y, bx - d(2f), y, p); c.drawLine(bx + d(2f), y, bx + w - d(2f), y, p) }
        if (!napping) {
            val t = (actT % 1.4f) / 1.4f
            if (actT > 0.8f && t > 0.7f) {                                         // the turning page
                val f = (t - 0.7f) / 0.3f
                p.style = Paint.Style.FILL; p.color = 0xFFF1EADF.toInt()
                val pw = w * cos(PIf * f)
                rr.set(minOf(bx, bx + pw), by - h - d(1.5f) * sin(PIf * f), maxOf(bx, bx + pw), by + h * 0.6f); c.drawRect(rr, p)
            }
            if (actT in 2.6f..3.2f) hand(c, cx + r * 0.85f, cy + r * 0.35f, cx + r * 0.62f, cy - r * 0.15f)   // pushes his glasses up
            else hand(c, cx + r * 0.85f, cy + r * 0.4f, bx + w, by - h * 0.2f)
            hand(c, cx - r * 0.85f, cy + r * 0.4f, bx - w, by - h * 0.2f)
        }
    }

    /** a clay pot; water drops fall from his little can and a seedling sprouts */
    private fun drawPot(c: Canvas, ground: Float, r: Float) {
        val px = propX
        val top = ground - r * 0.8f
        p.style = Paint.Style.FILL; p.color = Pal.clay
        path.reset(); path.moveTo(px - r * 0.55f, top); path.lineTo(px + r * 0.55f, top)
        path.lineTo(px + r * 0.4f, ground - d(1f)); path.lineTo(px - r * 0.4f, ground - d(1f)); path.close(); c.drawPath(path, p)
        rr.set(px - r * 0.62f, top - r * 0.14f, px + r * 0.62f, top + r * 0.08f); c.drawRoundRect(rr, d(1.5f), d(1.5f), p)
        val g = ((actT - 1.6f) / 1.8f).coerceIn(0f, 1f)                          // the sprout grows
        if (g > 0f) {
            val sh = r * 1.0f * g
            p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d(1.6f); p.color = Pal.sage
            c.drawLine(px, top - r * 0.1f, px, top - r * 0.1f - sh, p)
            if (g > 0.5f) {
                val l = (g - 0.5f) / 0.5f; p.style = Paint.Style.FILL
                for (s in listOf(-1f, 1f)) {
                    c.save(); c.rotate(s * 35f, px, top - r * 0.1f - sh * 0.8f)
                    rr.set(px, top - r * 0.1f - sh * 0.8f - r * 0.14f * l, px + s * r * 0.42f * l, top - r * 0.1f - sh * 0.8f + r * 0.14f * l)
                    rr.sort(); c.drawOval(rr, p); c.restore()
                }
            }
        }
    }
    private fun drawCan(c: Canvas, cx: Float, cy: Float, r: Float) {
        val pour = actT in 0.3f..2.0f
        val hx = cx + face * r * 1.25f; val hy = cy + r * 0.1f
        hand(c, cx + face * r * 0.88f, cy + r * 0.38f, hx, hy)
        c.save(); c.rotate(if (pour) face * 28f else 0f, hx, hy)
        p.style = Paint.Style.FILL; p.color = Pal.sage
        rr.set(hx - r * 0.3f, hy - r * 0.05f, hx + r * 0.3f, hy + r * 0.45f); c.drawRoundRect(rr, d(2f), d(2f), p)
        p.style = Paint.Style.STROKE; p.strokeWidth = d(1.6f)
        c.drawLine(hx + face * r * 0.28f, hy + r * 0.1f, hx + face * r * 0.7f, hy - r * 0.15f, p)     // spout
        c.restore()
    }

    /** he stacks three small steps, then a tiny flag pops up on top */
    private fun drawSteps(c: Canvas, ground: Float, r: Float) {
        val n = ((actT - 0.3f) / 0.8f).toInt().coerceIn(0, 3) + (if (actT > 0.3f) 1 else 0)
        val bw = r * 0.62f; val bh = r * 0.42f
        p.style = Paint.Style.FILL
        for (i in 0 until n.coerceAtMost(3)) {
            val pop = ((actT - 0.3f - i * 0.8f) / 0.25f).coerceIn(0f, 1f)
            val x0 = propX + (i - 1) * bw * (-face)
            val h = bh * (i + 1) * pop
            p.color = if (i % 2 == 0) Pal.gold else alpha(Pal.gold, 0.75f)
            rr.set(x0 - bw / 2, ground - d(1f) - h, x0 + bw / 2, ground - d(1f)); c.drawRoundRect(rr, d(1.5f), d(1.5f), p)
        }
        if (actT > 3.2f) {                                                      // the flag on the top step
            val tx = propX + bw * (-face); val ty = ground - d(1f) - bh * 3
            val f = ((actT - 3.2f) / 0.3f).coerceAtMost(1f)
            p.style = Paint.Style.STROKE; p.strokeWidth = d(1.3f); p.color = Pal.ink
            c.drawLine(tx, ty, tx, ty - r * 0.9f * f, p)
            p.style = Paint.Style.FILL; p.color = Pal.clay
            val wv = sin(actT * 8f) * d(1f)
            path.reset(); path.moveTo(tx, ty - r * 0.9f * f); path.lineTo(tx + r * 0.5f * f, ty - r * 0.75f * f + wv); path.lineTo(tx, ty - r * 0.58f * f); path.close(); c.drawPath(path, p)
        }
    }

    /** a small flickering flame on the ground: his streak's ember */
    private fun drawEmber(c: Canvas, ground: Float, r: Float) {
        val a = (minOf(actT / 0.5f, (5.2f - actT) / 0.5f)).coerceIn(0f, 1f)
        if (a <= 0f) return
        val ex = propX; val base = ground - d(2f)
        val h = r * (0.95f + sin(clock * 11f) * 0.08f + sin(clock * 17f) * 0.05f); val w = r * 0.42f
        for ((col, s) in listOf(Pal.clay to 1f, Pal.gold to 0.62f)) {
            p.style = Paint.Style.FILL; p.color = alpha(col, a)
            path.reset(); path.moveTo(ex, base - h * s)
            path.cubicTo(ex + w * s, base - h * s * 0.55f, ex + w * s * 0.9f, base, ex, base)
            path.cubicTo(ex - w * s * 0.9f, base, ex - w * s, base - h * s * 0.55f, ex, base - h * s)
            c.drawPath(path, p)
        }
        p.color = alpha(Pal.muted, 0.6f * a)                                    // two little logs
        p.style = Paint.Style.STROKE; p.strokeCap = Paint.Cap.ROUND; p.strokeWidth = d(2.2f)
        c.drawLine(ex - w, base + d(1f), ex + w, base - d(1f), p); c.drawLine(ex - w, base - d(1f), ex + w, base + d(1f), p)
    }

    private fun cream() = if (Pal.dark) 0xFFF4EEE4.toInt() else 0xFFFFFCF5.toInt()
}
