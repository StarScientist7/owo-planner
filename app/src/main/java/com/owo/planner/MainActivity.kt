@file:Suppress("DEPRECATION")

package com.owo.planner

import android.animation.LayoutTransition
import android.app.Activity
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.TextUtils
import android.text.style.AbsoluteSizeSpan
import android.text.style.ForegroundColorSpan
import android.text.style.TypefaceSpan
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

class MainActivity : Activity() {
    lateinit var store: Store
    private var tab = 0                     // 0 short-term, 1 long-term, 2 done
    private var expanded = -1L
    private lateinit var root: FrameLayout
    private lateinit var col: LinearLayout
    private lateinit var list: LinearLayout
    private lateinit var summary: TextView
    private lateinit var greet: TextView
    private lateinit var owo: Owo
    private lateinit var scroll: ScrollView
    private lateinit var tipSlot: FrameLayout
    private lateinit var updSlot: FrameLayout
    private lateinit var aboutView: View
    private lateinit var fabView: View
    private var entered = false
    private lateinit var stats: Stats
    private val revealQueue = ArrayDeque<Keepsake>()
    private var revealing = false
    private val prefs by lazy { getSharedPreferences("planner", MODE_PRIVATE) }
    private lateinit var segPill: View
    private lateinit var segRow: LinearLayout
    private val segLabels = ArrayList<TextView>()
    private val cards = ArrayList<Card>()
    private var bar: View? = null
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        Pal.load(this); Fonts.load(this); Sound.init(this)
        store = Store(this)
        tab = getPreferences(MODE_PRIVATE).getInt("tab", 0)
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Pal.bg
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (!Pal.dark) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        setContentView(build())
        store.goals.forEach { it.rollover() }; store.save()
        stats = Stats(this)
        if (stats.fresh) seedStats()
        countDay()
        render()
        if (!prefs.contains("name")) root.post { askName(true) }
        root.postDelayed({ award() }, 600)
    }

    /** first run with keepsakes: credit what was already done */
    private fun seedStats() {
        for (g in store.goals) {
            stats.inc("created"); if (g.long) stats.inc("longCreated")
            g.steps.filter { it.done }.forEach { it.counted = true; stats.inc("steps") }
            if (g.done) { g.scored = true; stats.inc("done"); if (g.long) stats.inc("longDone") }
            if (g.repeat > 0 && g.lastDone >= 0) { g.scoredPeriod = g.lastDone; stats.inc("done") }
            when (g.repeat) { 1 -> stats.max("bestDaily", g.streak); 2 -> stats.max("bestWeekly", g.streak)
                              3 -> stats.max("bestMonthly", g.streak) }
        }
        maxes(); store.save(); stats.save()
    }

    private fun countDay() {
        val t = Fmt.today
        if (stats.lastActive != t) { stats.lastActive = t; stats.inc("days"); stats.save() }
    }

    private fun maxes() {
        stats.max("maxSteps", store.goals.maxOfOrNull { it.steps.size } ?: 0)
        stats.max("notes", store.goals.count { it.note.isNotBlank() })
    }

    /** a goal (or a repeating period) was finished: time-of-day keepsakes */
    private fun clockStats() {
        val h = LocalTime.now().hour
        if (h in 4..8) stats.inc("morning")
        if (h >= 22 || h < 4) stats.inc("night")
    }

    fun award(delay: Long = 0) {
        stats.save()
        val new = Keep.check(stats)
        if (new.isEmpty()) return
        revealQueue.addAll(new)
        ui.postDelayed({ nextReveal() }, delay)
        if (tab == 3) render()
    }

    private fun bindGreeting() {
        val h = LocalTime.now().hour
        val hello = when { h < 5 -> "Still up"; h < 12 -> "Good morning"; h < 17 -> "Good afternoon"; else -> "Good evening" }
        val name = prefs.getString("name", "") ?: ""
        if (name.isEmpty()) { greet.text = "$hello."; return }
        val g = SpannableStringBuilder("$hello,\n")
        val st = g.length
        g.append("$name.")
        g.setSpan(TypefaceSpan(Fonts.serifIt), st, g.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        g.setSpan(ForegroundColorSpan(Pal.clay), st, g.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        greet.text = g
    }

    /** First launch: ask what to call the user. Later: tap the greeting to change it. */
    private fun askName(first: Boolean) {
        val dlg = android.app.Dialog(this)
        val r = dp(28f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dpi(24), dpi(10), dpi(24), dpi(28))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Pal.card); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        box.addView(View(this).apply { background = shape(Pal.line, dp(2f)) },
            lin(dpi(38), dpi(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dpi(18) })
        box.addView(label(if (first) "Welcome." else "Your name", 30f, Pal.ink, Fonts.serif))
        box.addView(label("What should I call you?", 16f, Pal.muted, Fonts.serifIt),
            lin(WRAP, WRAP).apply { topMargin = dpi(4); bottomMargin = dpi(18) })
        val field = EditText(this).apply {
            setText(prefs.getString("name", "")); setSelection(text.length)
            hint = "Your name"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
            textSize = 19f; typeface = Fonts.serif; isSingleLine = true
            background = shape(Pal.field, dp(16f))
            setPadding(dpi(16), dpi(14), dpi(16), dpi(14))
            filters = arrayOf(android.text.InputFilter.LengthFilter(20))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_WORDS or
                android.text.InputType.TYPE_TEXT_VARIATION_PERSON_NAME
            imeOptions = EditorInfo.IME_ACTION_DONE
            textCursorDrawable = GradientCursor()
        }
        box.addView(field, lin(MATCH, WRAP))
        fun done() {
            prefs.edit().putString("name", field.text.toString().trim()).apply()
            bindGreeting(); haptic(greet); dlg.dismiss()
            if (!entered) { entered = true; owo.postDelayed({ owo.enter() }, 900); scroll.postDelayed({ welcomeOrTip() }, 1800) }
            greet.alpha = 0f; greet.animate().alpha(1f).setDuration(500).start()
        }
        field.setOnEditorActionListener { _, _, _ -> done(); true }
        box.addView(label("Continue", 16f, Pal.onInk, Fonts.sansMed).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(16), 0, dpi(16))
            background = ripple(shape(Pal.ink, dp(18f)), dp(18f))
            setOnClickListener { done() }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        if (first) box.addView(label("Skip", 14f, Pal.muted, Fonts.sansMed).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, 0)
            setOnClickListener { field.setText(""); done() }
        }, lin(MATCH, WRAP))
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.setContentView(box)
        dlg.setCancelable(!first)
        dlg.window!!.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
            setLayout(MATCH, WRAP); setGravity(Gravity.BOTTOM)
            setWindowAnimations(android.R.style.Animation_InputMethod); setDimAmount(0.45f)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dlg.show(); field.requestFocus()
    }

    override fun onPause() { owo.removeCallbacks(idle); Love.pause(this); super.onPause() }

    // ---------------------------------------------------------------- OWO
    override fun onWindowFocusChanged(f: Boolean) {
        super.onWindowFocusChanged(f)
        if (!f || entered || !prefs.contains("name")) return          // first launch: after they've told us their name
        entered = true
        owo.postDelayed({ owo.enter() }, 500)
        owo.postDelayed({ if (Tour.welcomed(this)) greetLine() }, 2600)
        scroll.postDelayed({ welcomeOrTip() }, 1400)
    }
    private var lastSay = 0L; private var lastTouch = 0L; private var lastFact = 0L; private var factsThisVisit = 0
    private fun owoSay(text: String, force: Boolean = false) {
        val now = System.currentTimeMillis()
        if (!force && now - lastSay < 20_000) return
        lastSay = now; owo.say(text)
    }
    /** a hello on opening, at most every 30 min */
    private fun greetLine() {
        val pr = getSharedPreferences("owo", MODE_PRIVATE)
        if (System.currentTimeMillis() - pr.getLong("greeted", 0) < 30 * 60_000) return
        val name = prefs.getString("name", "") ?: ""
        val h = LocalTime.now().hour
        val line = when {
            store.goals.isEmpty() -> OwoLines.none()
            h >= 22 || h < 5 -> OwoLines.late(name)
            h < 12 -> OwoLines.morning(name)
            h >= 17 -> OwoLines.evening(name)
            else -> return
        }
        pr.edit().putLong("greeted", System.currentTimeMillis()).apply()
        owoSay(line, force = true)
    }
    override fun dispatchTouchEvent(e: android.view.MotionEvent): Boolean { lastTouch = System.currentTimeMillis(); return super.dispatchTouchEvent(e) }
    /** idle for 45 s: a short fact (at most every 3 minutes, 3 per visit) */
    private val idle = object : Runnable {
        override fun run() {
            val now = System.currentTimeMillis()
            if (now - lastTouch > 45_000 && now - lastFact > 180_000 && factsThisVisit < 3 && hasWindowFocus()) {
                lastFact = now; factsThisVisit++; owoSay(OwoLines.fact())
            }
            owo.postDelayed(this, 5_000)
        }
    }
    /** test copies only: adb shell am start -f 0x20000000 -n com.owo.planner.test/com.owo.planner.MainActivity --es owo_act read */
    private fun owoTest(i: android.content.Intent?) {
        if (!BuildConfig.DEBUG) return
        i?.getStringExtra("owo_name")?.let { n -> i.removeExtra("owo_name"); prefs.edit().putString("name", n).apply(); bindGreeting() }
        val a = i?.getStringExtra("owo_act") ?: return
        i.removeExtra("owo_act")
        owo.postDelayed({
            when (a) {
                "step" -> { owo.react("step"); owoSay(OwoLines.step(2), true) }
                "add" -> { owo.react("add"); owoSay(OwoLines.add("Read 3 books"), true) }
                "done" -> { owo.react("done"); owoSay(OwoLines.done("Read 3 books", prefs.getString("name", "") ?: ""), true) }
                "streak" -> { owo.react("streak"); owoSay(OwoLines.streak(5, "day"), true) }
                "keep" -> { owo.react("keep"); owoSay(OwoLines.keep("Seedling"), true) }
                "morning" -> owoSay(OwoLines.morning(prefs.getString("name", "") ?: ""), true)
                "fact" -> owoSay(OwoLines.fact(), true)
                "tour" -> tour()
                "welcome" -> Tour.welcome(this, "OWO Planner") { tour() }
                "tip" -> { tipSlot.removeAllViews(); tipSlot.addView(Tour.tipCard(this, scroll, (tips().firstOrNull { it.id.startsWith("promo") } ?: tips().first())),
                    FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dpi(14) }) }
                else -> owo.doAct(a)
            }
        }, 300)
    }
    override fun onNewIntent(i: android.content.Intent) { super.onNewIntent(i); setIntent(i) }

    private var resumedOnce = false
    override fun onResume() {
        super.onResume()
        Updater.resume(this); Love.resume(this)
        Updater.check(this, "owo-planner", false) { r -> updStrip(); r?.let { offerUpdate(it) } }
        owoTest(intent)
        lastTouch = System.currentTimeMillis(); factsThisVisit = 0; owo.removeCallbacks(idle); owo.postDelayed(idle, 5_000)
        if (!resumedOnce) { resumedOnce = true; return }
        // new day while the app sat in the background: reset repeating goals, refresh dates
        if (store.goals.map { it.rollover() }.any { it }) store.save()
        countDay(); award()
        if (expanded == -1L) render()
    }

    // ---------------------------------------------------------------- layout
    private fun build(): View {
        root = FrameLayout(this)
        root.addView(PaperBg(this), FrameLayout.LayoutParams(MATCH, MATCH))
        scroll = ScrollView(this).apply { isVerticalScrollBarEnabled = false; clipToPadding = false }
        col = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(col)
        root.addView(scroll, FrameLayout.LayoutParams(MATCH, MATCH))
        // soft fade under the status bar so scrolled content never collides with the clock
        val scrim = View(this).apply {
            background = android.graphics.drawable.GradientDrawable(
                android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(Pal.bg, alpha(Pal.bg, 0.92f), alpha(Pal.bg, 0f)))
        }
        root.addView(scrim, FrameLayout.LayoutParams(MATCH, 0))
        root.setOnApplyWindowInsetsListener { _, ins ->
            col.setPadding(dpi(22), dpi(26) + ins.systemWindowInsetTop, dpi(22), dpi(130))
            scrim.layoutParams = scrim.layoutParams.apply { height = ins.systemWindowInsetTop + dpi(18) }
            ins
        }

        val now = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE · d MMMM")).uppercase()
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // OWO's stage: date row, greeting and summary, with OWO on a see-through layer on top
        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val date = caps(now).apply { textSize = 11.5f }
        top.addView(date, lin(0, WRAP, 1f))
        aboutView = label("i", 17f, Pal.muted, Fonts.serifIt).apply {
            gravity = Gravity.CENTER
            background = ripple(shape(0, dp(17f), dpi(1), alpha(Pal.muted, 0.5f)), dp(17f))
            contentDescription = "About"
            setOnClickListener { about() }
        }
        top.addView(aboutView, lin(dpi(34), dpi(34)))
        head.addView(top, lin(MATCH, WRAP))

        greet = label("", 38f, Pal.ink, Fonts.serif).apply {
            setLineSpacing(0f, 0.92f)
            setOnClickListener { askName(false) }      // tap the greeting to change your name
        }
        head.addView(greet, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        bindGreeting()

        summary = label("", 14.5f, Pal.muted, Fonts.sans)
        head.addView(summary, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        val stage = FrameLayout(this).apply { clipChildren = false; clipToPadding = false; translationZ = 1f }
        stage.addView(head, FrameLayout.LayoutParams(MATCH, WRAP))
        owo = Owo(this); stage.addView(owo, FrameLayout.LayoutParams(MATCH, MATCH))
        col.clipChildren = false; col.clipToPadding = false
        col.addView(stage, lin(MATCH, WRAP))
        // floors come from the REAL text, so any name length works: a long name just shrinks or removes floor 1
        fun inStage(v: View) = android.graphics.Rect(0, 0, v.width, v.height).also { stage.offsetDescendantRectToMyCoords(v, it) }
        fun lastRight(v: TextView): Float { val l = v.layout ?: return inStage(v).right.toFloat()
            return inStage(v).left + v.paddingLeft + l.getLineRight(l.lineCount - 1) }
        fun lastBase(v: TextView): Float { val l = v.layout ?: return inStage(v).bottom.toFloat()
            return inStage(v).top + v.paddingTop + l.getLineBaseline(l.lineCount - 1) + dp(3f) }
        fun textBox(v: TextView): android.graphics.RectF { val r = inStage(v); val l = v.layout
            var w = 0f; if (l != null) for (i in 0 until l.lineCount) w = maxOf(w, l.getLineRight(i))
            return android.graphics.RectF(r.left.toFloat(), r.top.toFloat(), r.left + v.paddingLeft + (if (l != null) w else r.width().toFloat()), r.bottom.toFloat()) }
        /** one box per line of text, so the empty space after a short last line stays usable */
        fun lines(v: TextView): List<android.graphics.RectF> { val r = inStage(v); val l = v.layout ?: return listOf(textBox(v))
            return (0 until l.lineCount).map { i -> android.graphics.RectF(r.left + v.paddingLeft + l.getLineLeft(i), (r.top + v.paddingTop + l.getLineTop(i)).toFloat(),
                r.left + v.paddingLeft + l.getLineRight(i), (r.top + v.paddingTop + l.getLineBottom(i)).toFloat()) } }
        owo.scene(
            floors = {
                val gap = dp(14f); val end = stage.width - dp(2f)
                listOf(android.graphics.RectF(lastRight(greet) + gap, 0f, end, lastBase(greet)),                       // after the name
                       android.graphics.RectF(lastRight(summary) + gap, 0f, end, lastBase(summary)),                   // after "goals in motion"
                       android.graphics.RectF(lastRight(date) + gap, 0f, inStage(aboutView).left - dp(6f), lastBase(date) + dp(4f)))  // date row
            },
            hide = { android.graphics.RectF(inStage(aboutView)) },
            avoid = { lines(greet) + listOf(textBox(summary), textBox(date)) })
        owo.talk = { if (it.isNotEmpty()) owoSay(it) }
        owo.hasStreak = { store.goals.any { it.repeat > 0 && it.streakNow > 0 } }

        updSlot = FrameLayout(this); col.addView(updSlot, lin(MATCH, WRAP))
        tipSlot = FrameLayout(this); col.addView(tipSlot, lin(MATCH, WRAP))

        col.addView(segmented(), lin(MATCH, WRAP).apply { topMargin = dpi(26); bottomMargin = dpi(20) })

        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        col.addView(list, lin(MATCH, WRAP))

        val fab = label("+", 30f, Pal.onInk, Fonts.sans).apply {
            gravity = Gravity.CENTER
            background = ripple(shape(Pal.ink, dp(30f)), dp(30f))
            elevation = dp(8f)
            outlineSpotShadowColor = alpha(0xFF5A3E2B.toInt(), 0.6f)
            contentDescription = "New goal"
            setOnClickListener { newGoal() }
        }
        fabView = fab
        root.addView(fab, FrameLayout.LayoutParams(dpi(60), dpi(60), Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dpi(22); bottomMargin = dpi(24)
        })
        return root
    }

    private fun segmented(): View {
        val track = FrameLayout(this).apply {
            background = shape(alpha(Pal.ink, if (Pal.dark) 0.07f else 0.055f), dp(17f))
            setPadding(dpi(4), dpi(4), dpi(4), dpi(4))
        }
        segPill = View(this).apply {
            background = shape(Pal.pill, dp(14f))
            elevation = dp(1.5f)
            outlineSpotShadowColor = alpha(0xFF5A3E2B.toInt(), 0.4f)
        }
        track.addView(segPill, FrameLayout.LayoutParams(0, 0))
        segRow = LinearLayout(this)
        for (i in 0..3) {
            val t = label("", 14f, Pal.muted, Fonts.sansMed).apply {
                gravity = Gravity.CENTER; setPadding(0, dpi(11), 0, dpi(11))
                setOnClickListener { selectTab(i) }
            }
            segLabels += t
            segRow.addView(t, lin(0, WRAP, 1f))
        }
        segRow.elevation = dp(3f)          // keep labels above the elevated pill
        track.addView(segRow, FrameLayout.LayoutParams(MATCH, WRAP))
        segRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placePill(false) }
        return track
    }

    private fun placePill(animate: Boolean) {
        val w = segRow.width / 4
        if (w == 0) return
        val lp = segPill.layoutParams
        if (lp.width != w || lp.height != segRow.height) {
            lp.width = w; lp.height = segRow.height
            segPill.post { segPill.layoutParams = lp }
        }
        val x = (w * tab).toFloat()
        if (animate) segPill.animate().translationX(x).setDuration(280)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start()
        else segPill.translationX = x
        segLabels.forEachIndexed { i, t -> t.setTextColor(if (i == tab) Pal.ink else Pal.muted) }
    }

    private fun selectTab(i: Int) {
        if (i == tab) return
        tab = i; expanded = -1; Sound.play("tick", 0.35f)
        getPreferences(MODE_PRIVATE).edit().putInt("tab", i).apply()
        placePill(true)
        list.animate().alpha(0f).setDuration(110).withEndAction {
            render()
            list.translationY = dp(10f)
            list.animate().alpha(1f).translationY(0f).setDuration(260).start()
        }.start()
    }

    // ---------------------------------------------------------------- list
    fun render() {
        list.layoutTransition = null
        list.removeAllViews(); cards.clear()
        if (tab == 3) { list.addView(keepsakesView()); refreshCounts(); return }
        val items = when (tab) {
            2 -> store.goals.filter { it.done }.sortedByDescending { it.doneAt }
            else -> store.goals.filter { !it.done && it.long == (tab == 1) }
                .sortedWith(compareBy<Goal> { if (it.repeat == 0) 1 else if (it.doneNow) 2 else 0 }
                    .thenBy { if (it.due < 0) Long.MAX_VALUE else it.due }.thenBy { it.created })
        }
        if (items.isEmpty()) list.addView(emptyView())
        for (g in items) {
            val c = Card(g); cards += c
            list.addView(c.root, lin(MATCH, WRAP).apply { bottomMargin = dpi(14) })
        }
        list.layoutTransition = LayoutTransition().apply { enableTransitionType(LayoutTransition.CHANGING) }
        refreshCounts()
    }

    private fun refreshCounts() {
        val s = store.goals.count { !it.done && !it.long }
        val l = store.goals.count { !it.done && it.long }
        val d = store.goals.count { it.done }
        listOf("Short" to s, "Long" to l, "Done" to d, "Keepsakes" to 0).forEachIndexed { i, (name, n) ->
            segLabels[i].textSize = 13.5f
            val sb = SpannableStringBuilder(name)
            if (n > 0) {
                val st = sb.length
                sb.append("  $n")
                sb.setSpan(AbsoluteSizeSpan(12, true), st, sb.length, 0)
                sb.setSpan(ForegroundColorSpan(alpha(Pal.muted, 0.85f)), st, sb.length, 0)
            }
            segLabels[i].text = sb
        }
        val active = s + l
        summary.text = when {
            active == 0 && d == 0 -> "A blank page. Start with one small goal."
            active == 0 -> "Everything's finished — $d completed. Plant a new one?"
            else -> "$active ${if (active == 1) "goal" else "goals"} in motion · $d completed"
        }
    }

    private fun emptyView(): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpi(20), dpi(48), dpi(20), dpi(20))
        }
        val ring = Ring(this).apply {
            color = when (tab) { 0 -> Pal.sage; 1 -> Pal.clay; else -> Pal.gold }
            showText = false; alpha = 0.7f; set(0.7f, false)
        }
        box.addView(ring, lin(dpi(64), dpi(64)))
        val (a, b) = when (tab) {
            0 -> "No short-term goals yet." to "Things for the next days or weeks. Tap + to add one."
            1 -> "No long-term goals yet." to "The big ones — months or years away. Tap + to begin."
            else -> "Finished goals rest here." to "Every one of them is a small victory."
        }
        box.addView(label(a, 21f, Pal.ink, Fonts.serifIt).apply { gravity = Gravity.CENTER },
            lin(WRAP, WRAP).apply { topMargin = dpi(20) })
        box.addView(label(b, 14f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER },
            lin(WRAP, WRAP).apply { topMargin = dpi(8) })
        return box
    }

    private fun newGoal() {
        Editor(this, null, tab == 1) { g ->
            store.goals += g; store.save(); Sound.play("add"); owo.react("add"); owoSay(OwoLines.add(g.title), force = true)
            stats.inc("created"); if (g.long) stats.inc("longCreated"); maxes(); award(500)
            val want = if (g.long) 1 else 0
            if (tab != want) selectTab(want) else render()
            showBar("Added “${g.title}”", null)
        }.show()
    }

    fun haptic(v: View, confirm: Boolean = false) {
        v.performHapticFeedback(
            if (confirm && Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM
            else HapticFeedbackConstants.KEYBOARD_TAP)
    }

    private fun showBar(msg: String, undo: (() -> Unit)?) {
        bar?.let { root.removeView(it) }
        val b = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = shape(Pal.ink, dp(18f))
            elevation = dp(10f)
            setPadding(dpi(18), dpi(14), dpi(12), dpi(14))
        }
        b.addView(label(msg, 14f, Pal.onInk, Fonts.sans).apply {
            maxLines = 1; ellipsize = TextUtils.TruncateAt.END
        }, lin(0, WRAP, 1f))
        if (undo != null) b.addView(label("UNDO", 13f, Pal.onInk, Fonts.sansMed).apply {
            letterSpacing = 0.12f; setPadding(dpi(12), dpi(4), dpi(8), dpi(4))
            setOnClickListener { undo(); hideBar(b); Sound.play("undo") }
        })
        root.addView(b, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.BOTTOM).apply {
            leftMargin = dpi(18); rightMargin = dpi(22 + 60 + 14); bottomMargin = dpi(28)
        })
        bar = b
        b.translationY = dp(90f); b.alpha = 0f
        b.animate().translationY(0f).alpha(1f).setDuration(280).start()
        ui.postDelayed({ hideBar(b) }, 4000)
    }

    private fun hideBar(b: View) {
        if (b.parent == null) return
        b.animate().translationY(dp(90f)).alpha(0f).setDuration(220)
            .withEndAction { root.removeView(b); if (bar === b) bar = null }.start()
    }

    // ---------------------------------------------------------------- card
    inner class Card(val g: Goal) {
        private val acc = if (g.done || g.doneNow) Pal.gold else Pal.accent(g.long)
        val root = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(Pal.card, dp(24f), if (Pal.dark) dpi(1) else 0, Pal.line)
            elevation = if (Pal.dark) 0f else dp(2f)
            outlineSpotShadowColor = alpha(0xFF6B4E3A.toInt(), 0.35f)
            outlineAmbientShadowColor = alpha(0xFF6B4E3A.toInt(), 0.25f)
            setPadding(dpi(18), dpi(16), dpi(18), dpi(16))
            layoutTransition = LayoutTransition().apply { enableTransitionType(LayoutTransition.CHANGING) }
        }
        private val ring = Ring(this@MainActivity).apply { color = acc; done = g.done || g.doneNow }
        private val meta = label("", 13f, Pal.muted, Fonts.sans)
        private val detail = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL; visibility = View.GONE
        }
        private var countLbl: TextView? = null
        private var completeBtn: TextView? = null

        init {
            val head = LinearLayout(this@MainActivity).apply {
                gravity = Gravity.CENTER_VERTICAL
                foreground = ripple(null, dp(16f))
                setOnClickListener { toggle() }
            }
            head.addView(ring, lin(dpi(50), dpi(50)))
            val txt = LinearLayout(this@MainActivity).apply { orientation = LinearLayout.VERTICAL }
            txt.addView(caps((if (g.long) "LONG-TERM" else "SHORT-TERM") +
                (if (g.repeat > 0) "  ·  " + Rec.adverb[g.repeat].uppercase() else ""), Pal.accent(g.long)))
            txt.addView(label(g.title, 19.5f, Pal.ink, Fonts.serif).apply { setLineSpacing(0f, 0.95f) },
                lin(MATCH, WRAP).apply { topMargin = dpi(3) })
            txt.addView(meta, lin(MATCH, WRAP).apply { topMargin = dpi(3) })
            head.addView(txt, lin(0, WRAP, 1f).apply { leftMargin = dpi(16) })
            root.addView(head, lin(MATCH, WRAP))
            root.addView(detail, lin(MATCH, WRAP))
            ring.set(g.progress, false)
            bindMeta()
            if (g.id == expanded) { buildDetail(); detail.visibility = View.VISIBLE }
        }

        private fun bindMeta() {
            if (g.repeat > 0) {
                val s = g.streakNow
                val fire = if (s > 0) "  ·  🔥 $s-${Rec.unit[g.repeat]} streak" else ""
                meta.text = (if (g.doneNow) "Done ${Rec.now[g.repeat]}" else "Repeats ${Rec.adverb[g.repeat]}") + fire
                meta.setTextColor(Pal.muted)
                return
            }
            when {
                g.done -> { meta.text = "Completed ${Fmt.short(java.time.Instant.ofEpochMilli(g.doneAt)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay())}"; meta.setTextColor(Pal.muted) }
                g.due < 0 -> { meta.text = "No target date"; meta.setTextColor(Pal.muted) }
                else -> {
                    val (t, late) = Fmt.left(g.due)
                    meta.text = "$t · ${Fmt.short(g.due)}"
                    meta.setTextColor(if (late) Pal.clay else Pal.muted)
                }
            }
        }

        private fun toggle() {
            if (expanded == g.id) { expanded = -1; detail.visibility = View.GONE; return }
            cards.firstOrNull { it.g.id == expanded }?.collapse()
            expanded = g.id
            buildDetail(); detail.visibility = View.VISIBLE
        }

        fun collapse() { detail.visibility = View.GONE }

        private fun buildDetail(focusAdd: Boolean = false) {
            detail.removeAllViews()
            detail.addView(View(this@MainActivity).apply { setBackgroundColor(Pal.line) },
                lin(MATCH, dpi(1)).apply { topMargin = dpi(16); bottomMargin = dpi(14) })
            if (g.note.isNotBlank()) detail.addView(label(g.note, 14.5f, alpha(Pal.ink, 0.78f), Fonts.sans).apply {
                setLineSpacing(0f, 1.25f)
            }, lin(MATCH, WRAP).apply { bottomMargin = dpi(14) })

            if (g.steps.isNotEmpty() || !g.done) {
                val hdr = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                hdr.addView(caps("STEPS"), lin(0, WRAP, 1f))
                countLbl = label("", 12.5f, Pal.muted, Fonts.sans)
                hdr.addView(countLbl)
                detail.addView(hdr, lin(MATCH, WRAP).apply { bottomMargin = dpi(4) })
                updateCount()
            }
            for (s in g.steps) {
                val row = LinearLayout(this@MainActivity).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(0, dpi(9), 0, dpi(9))
                    background = ripple(null, dp(12f))
                }
                val dot = CheckDot(this@MainActivity, Pal.accent(g.long)).apply { set(s.done, false) }
                val t = label(s.text, 15f, Pal.ink, Fonts.sans)
                styleStep(t, s.done)
                row.addView(dot, lin(dpi(22), dpi(22)))
                row.addView(t, lin(0, WRAP, 1f).apply { leftMargin = dpi(12) })
                row.setOnClickListener {
                    s.done = !s.done
                    Sound.play(if (s.done) "tick" else "untick")
                    if (s.done && !s.counted) { s.counted = true; stats.inc("steps"); award(400); Love.saved(this@MainActivity) }
                    if (s.done) { owo.react("step"); owoSay(OwoLines.step(g.steps.count { !it.done }), force = g.steps.all { it.done }) }
                    store.save()
                    dot.set(s.done, true); styleStep(t, s.done); haptic(row)
                    ring.set(g.progress, true); updateCount()
                    if (!g.done && g.steps.all { it.done }) completeBtn?.let { b ->
                        b.animate().scaleX(1.08f).scaleY(1.08f).setDuration(180)
                            .withEndAction { b.animate().scaleX(1f).scaleY(1f).setDuration(220).start() }.start()
                    }
                }
                detail.addView(row, lin(MATCH, WRAP))
            }
            if (!g.done) {
                val add = EditText(this@MainActivity).apply {
                    hint = "+  Add a step"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
                    textSize = 14.5f; typeface = Fonts.sans; background = null
                    setPadding(dpi(2), dpi(10), 0, dpi(6)); isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    textCursorDrawable = GradientCursor()
                    setOnEditorActionListener { v, _, _ ->
                        val txt = v.text.toString().trim()
                        if (txt.isNotEmpty()) {
                            g.steps += Step(txt); store.save(); maxes(); award(300); Sound.play("add")
                            ring.set(g.progress, true); buildDetail(focusAdd = true)
                        }
                        true
                    }
                }
                detail.addView(add, lin(MATCH, WRAP))
                if (focusAdd) add.post { add.requestFocus() }
            }

            val actions = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
            fun ghost(t: String, click: () -> Unit) = label(t, 14f, Pal.muted, Fonts.sansMed).apply {
                setPadding(dpi(10), dpi(9), dpi(10), dpi(9))
                background = ripple(null, dp(14f)); setOnClickListener { click() }
            }
            if (!g.done) actions.addView(ghost("Edit") { edit() })
            actions.addView(ghost("Delete") { delete() })
            actions.addView(View(this@MainActivity), lin(0, 1, 1f))
            val off = g.done || g.doneNow
            val btnText = when {
                g.repeat > 0 && g.doneNow -> "Not done yet"
                g.repeat > 0 -> "Done ${Rec.now[g.repeat]}"
                g.done -> "Reopen"
                else -> "Mark complete"
            }
            completeBtn = label(btnText, 14f, if (off) Pal.ink else Pal.card, Fonts.sansMed).apply {
                setPadding(dpi(18), dpi(10), dpi(18), dpi(10))
                background = ripple(if (off) shape(0, dp(20f), dpi(1), Pal.line) else shape(acc, dp(20f)), dp(20f))
                setOnClickListener {
                    when {
                        g.repeat > 0 && g.doneNow -> { g.unmarkDone(); store.save(); haptic(this); render() }
                        g.repeat > 0 -> completeRepeat()
                        g.done -> reopen()
                        else -> complete()
                    }
                }
            }
            actions.addView(completeBtn)
            detail.addView(actions, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        }

        private fun styleStep(t: TextView, done: Boolean) {
            t.setTextColor(if (done) Pal.muted else Pal.ink)
            t.paintFlags = if (done) t.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                           else t.paintFlags and Paint.STRIKE_THRU_TEXT_FLAG.inv()
        }

        private fun updateCount() {
            countLbl?.text = if (g.steps.isEmpty()) "none yet" else "${g.steps.count { it.done }} of ${g.steps.size}"
        }

        private fun leave(then: () -> Unit) {
            root.animate().alpha(0f).translationX(dp(70f)).setDuration(260)
                .withEndAction { expanded = -1; then(); render() }.start()
        }

        private fun complete() {
            g.done = true; g.doneAt = System.currentTimeMillis()
            if (!g.scored) {
                g.scored = true; stats.inc("done"); clockStats(); Love.saved(this@MainActivity)
                if (g.long) stats.inc("longDone")
                if (g.due >= 0) { if (Fmt.today <= g.due) stats.inc("early") else stats.inc("comeback") }
            }
            store.save(); award(1100)
            haptic(root, true); Sound.play(if (g.repeat > 0) "daily" else "complete")
            owo.react("done"); owoSay(OwoLines.done(g.title, prefs.getString("name", "") ?: ""), force = true)
            ring.color = Pal.gold; ring.done = true; ring.invalidate()
            ring.scaleX = 0.8f; ring.scaleY = 0.8f
            ring.animate().scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
            ui.postDelayed({
                leave {
                    showBar("Completed “${g.title}” — well done") {
                        g.done = false; g.doneAt = 0; store.save(); render()
                    }
                }
            }, 650)
        }

        private fun completeRepeat() {
            g.markDone()
            if (g.scoredPeriod != g.lastDone) { g.scoredPeriod = g.lastDone; stats.inc("done"); clockStats() }
            when (g.repeat) { 1 -> stats.max("bestDaily", g.streak); 2 -> stats.max("bestWeekly", g.streak)
                              3 -> stats.max("bestMonthly", g.streak) }
            store.save(); award(1100)
            haptic(root, true); Sound.play(if (g.repeat > 0) "daily" else "complete")
            ring.color = Pal.gold; ring.done = true; ring.invalidate()
            ring.scaleX = 0.8f; ring.scaleY = 0.8f
            ring.animate().scaleX(1f).scaleY(1f).setDuration(380)
                .setInterpolator(android.view.animation.OvershootInterpolator(3f)).start()
            owo.react("streak"); owoSay(OwoLines.streak(g.streak, Rec.unit[g.repeat]), force = true)
            ui.postDelayed({
                expanded = -1; render()
                showBar("Done ${Rec.now[g.repeat]}  ·  🔥 ${g.streak}-${Rec.unit[g.repeat]} streak") {
                    g.unmarkDone(); store.save(); render()
                }
            }, 650)
        }

        private fun reopen() {
            g.done = false; g.doneAt = 0; store.save(); haptic(root)
            leave { showBar("Reopened “${g.title}”", null) }
        }

        private fun delete() {
            val idx = store.goals.indexOf(g)
            store.goals.remove(g); store.save(); haptic(root); Sound.play("delete"); owoSay(OwoLines.deleted(), force = true)
            leave {
                showBar("Deleted “${g.title}”") {
                    store.goals.add(idx.coerceIn(0, store.goals.size), g); store.save(); render()
                }
            }
        }

        private fun edit() {
            Editor(this@MainActivity, g, g.long) {
                store.save(); maxes(); award(500)
                val want = if (g.long) 1 else 0
                if (tab != want) selectTab(want) else render()
            }.show()
        }
    }

    // ---------------------------------------------------------------- keepsakes
    private fun keepsakesView(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val got = Keep.all.count { stats.has(it.id) }
        val head = SpannableStringBuilder("$got")
        head.setSpan(ForegroundColorSpan(Pal.gold), 0, head.length, 0)
        head.append(" of ${Keep.all.size} collected")
        box.addView(label(head, 24f, Pal.ink, Fonts.serif))
        val bar = FrameLayout(this).apply { background = shape(alpha(Pal.gold, 0.16f), dp(3f)) }
        val fill = View(this).apply { background = shape(Pal.gold, dp(3f)); pivotX = 0f }
        bar.addView(fill, FrameLayout.LayoutParams(MATCH, MATCH))
        box.addView(bar, lin(MATCH, dpi(6)).apply { topMargin = dpi(12) })
        fill.scaleX = 0f
        fill.post { fill.animate().scaleX(got.toFloat() / Keep.all.size).setDuration(900)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start() }
        box.addView(label("Discipline leaves keepsakes behind. Tap one to see how it's earned.", 14f,
            Pal.muted, Fonts.serifIt), lin(MATCH, WRAP).apply { topMargin = dpi(10); bottomMargin = dpi(18) })

        val sorted = Keep.all.sortedBy { if (stats.has(it.id)) 0 else 1 }
        for (row in sorted.chunked(2)) {
            val r = LinearLayout(this)
            row.forEachIndexed { i, k ->
                r.addView(tile(k), lin(0, WRAP, 1f).apply {
                    if (i == 0) rightMargin = dpi(7) else leftMargin = dpi(7)
                })
            }
            box.addView(r, lin(MATCH, WRAP).apply { bottomMargin = dpi(14) })
        }
        return box
    }

    private fun tile(k: Keepsake): View {
        val on = stats.has(k.id)
        val t = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            background = ripple(shape(Pal.card, dp(22f), if (Pal.dark || !on) dpi(1) else 0,
                if (on) alpha(Pal.gold, 0.5f) else Pal.line), dp(22f))
            elevation = if (Pal.dark || !on) 0f else dp(2f)
            outlineSpotShadowColor = alpha(0xFF6B4E3A.toInt(), 0.35f)
            setPadding(dpi(12), dpi(16), dpi(12), dpi(14))
            setOnClickListener { keepDetail(k) }
        }
        t.addView(KeepIcon(this, k).apply { earned = on }, lin(dpi(70), dpi(70)))
        t.addView(label(k.name, 16.5f, if (on) Pal.ink else alpha(Pal.ink, 0.55f), Fonts.serif).apply {
            gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        val sub = if (on) "EARNED" else {
            val v = stats[k.stat].coerceAtMost(k.target)
            if (k.target > 1) "$v / ${k.target}" else "LOCKED"
        }
        t.addView(caps(sub, if (on) Pal.gold else Pal.muted).apply { gravity = Gravity.CENTER },
            lin(MATCH, WRAP).apply { topMargin = dpi(4) })
        return t
    }

    /** for the tour's welcome sheet */
    fun sheet() = openSheet()
    private fun openSheet(): Pair<android.app.Dialog, LinearLayout> {
        val dlg = android.app.Dialog(this)
        val r = dp(28f)
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpi(24), dpi(10), dpi(24), dpi(28))
            background = android.graphics.drawable.GradientDrawable().apply {
                setColor(Pal.card); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        box.addView(View(this).apply { background = shape(Pal.line, dp(2f)) },
            lin(dpi(38), dpi(4)).apply { bottomMargin = dpi(18) })
        dlg.requestWindowFeature(android.view.Window.FEATURE_NO_TITLE)
        dlg.setContentView(ScrollView(this).apply { isVerticalScrollBarEnabled = false; addView(box) })
        dlg.window!!.apply {
            setBackgroundDrawable(android.graphics.drawable.ColorDrawable(0))
            setLayout(MATCH, WRAP); setGravity(Gravity.BOTTOM)
            setWindowAnimations(android.R.style.Animation_InputMethod); setDimAmount(0.45f)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        }
        return dlg to box
    }

    private fun pillButton(t: String, filled: Boolean, click: () -> Unit) =
        label(t, 15.5f, if (filled) Pal.onInk else Pal.ink, Fonts.sansMed).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(15), 0, dpi(15))
            background = ripple(if (filled) shape(Pal.ink, dp(18f)) else shape(0, dp(18f), dpi(1), Pal.line), dp(18f))
            setOnClickListener { click() }
        }

    private fun keepDetail(k: Keepsake) {
        val (dlg, box) = openSheet()
        val on = stats.has(k.id)
        val icon = KeepIcon(this, k).apply { earned = on }
        box.addView(icon, lin(dpi(130), dpi(130)))
        box.addView(label(k.name, 30f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { topMargin = dpi(10) })
        box.addView(label(k.how, 15.5f, Pal.muted, Fonts.serifIt).apply { gravity = Gravity.CENTER },
            lin(WRAP, WRAP).apply { topMargin = dpi(6) })
        if (on) {
            val at = stats.earned.optLong(k.id)
            val txt = if (at > 0) "EARNED  ·  " + Fmt.date(java.time.Instant.ofEpochMilli(at)
                .atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()).uppercase() else "EARNED"
            box.addView(caps(txt, Pal.gold), lin(WRAP, WRAP).apply { topMargin = dpi(16) })
        } else {
            val v = stats[k.stat].coerceAtMost(k.target)
            val bar = FrameLayout(this).apply { background = shape(alpha(Pal.muted, 0.18f), dp(3f)) }
            bar.addView(View(this).apply { background = shape(Pal.gold, dp(3f)); pivotX = 0f; scaleX = v.toFloat() / k.target },
                FrameLayout.LayoutParams(MATCH, MATCH))
            box.addView(bar, lin(MATCH, dpi(6)).apply { topMargin = dpi(20) })
            box.addView(caps("$v OF ${k.target}"), lin(WRAP, WRAP).apply { topMargin = dpi(8) })
        }
        box.addView(pillButton("Close", false) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(24) })
        dlg.show()
        if (on) icon.reveal(1100)
    }

    /** full-screen "new keepsake" moment, one at a time */
    private fun nextReveal() {
        if (revealing) return
        val k = revealQueue.removeFirstOrNull() ?: return
        revealing = true
        showReveal("NEW KEEPSAKE", k, k.name, k.how)
    }

    private fun showReveal(kicker: String, k: Keepsake, title: String, sub: String) {
        val ov = FrameLayout(this).apply {
            setBackgroundColor(alpha(Pal.bg, 0.96f)); isClickable = true; alpha = 0f; elevation = dp(20f)
        }
        val c = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dpi(36), 0, dpi(36), 0)
        }
        c.addView(caps(kicker, Pal.gold).apply { textSize = 12f })
        val icon = KeepIcon(this, k).apply { earned = true }
        c.addView(icon, lin(dpi(170), dpi(170)).apply { topMargin = dpi(18) })
        c.addView(label(title, 36f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER },
            lin(WRAP, WRAP).apply { topMargin = dpi(14) })
        c.addView(label(sub, 16f, Pal.muted, Fonts.serifIt).apply { gravity = Gravity.CENTER },
            lin(WRAP, WRAP).apply { topMargin = dpi(8) })
        c.addView(pillButton("Keep it", true) {
            ov.animate().alpha(0f).setDuration(250).withEndAction {
                root.removeView(ov); revealing = false
                if (kicker == "NEW KEEPSAKE" && revealQueue.isEmpty()) { owo.react("keep"); owoSay(OwoLines.keep(title), force = true) }
                if (tab == 3) render()
                nextReveal()
            }.start()
        }, lin(dpi(200), WRAP).apply { topMargin = dpi(34) })
        ov.addView(c, FrameLayout.LayoutParams(MATCH, WRAP, Gravity.CENTER))
        root.addView(ov, FrameLayout.LayoutParams(MATCH, MATCH))
        ov.animate().alpha(1f).setDuration(300).start()
        haptic(root, true); Sound.play("keepsake")
        icon.reveal(1600)
    }

    private fun about() {
        val (dlg, box) = openSheet()
        val ring = Ring(this).apply { color = Pal.sage; showText = false; set(0.75f, false) }
        box.addView(ring, lin(dpi(60), dpi(60)))
        box.addView(label("OWO Planner", 30f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { topMargin = dpi(12) })
        val ver = packageManager.getPackageInfo(packageName, 0).versionName
        var taps = 0
        val verLbl = caps("VERSION $ver" + if (stats.cheat) "  ·  DEVELOPER" else "")
        verLbl.setPadding(dpi(10), dpi(6), dpi(10), dpi(6))
        verLbl.setOnClickListener {
            taps++
            if (taps == 7) { taps = 0; dlg.dismiss(); devCode() }
        }
        box.addView(verLbl, lin(WRAP, WRAP).apply { topMargin = dpi(2) })
        box.addView(label("Small steps, steady hands.", 16f, Pal.muted, Fonts.serifIt),
            lin(WRAP, WRAP).apply { topMargin = dpi(6) })
        box.addView(label("Plan short-term and long-term goals, break them into steps, keep your streaks " +
            "alive, and collect keepsakes for your discipline.",
            14.5f, alpha(Pal.ink, 0.8f), Fonts.sans).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        // love tracker card is TIK-only now; Love.kt still sends the anonymous stats for OWO STATS
        fun row(k: String, v: String) {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(12), 0, dpi(12)) }
            r.addView(caps(k), lin(dpi(96), WRAP))
            r.addView(label(v, 14.5f, Pal.ink, Fonts.sans), lin(0, WRAP, 1f))
            box.addView(View(this).apply { setBackgroundColor(Pal.line) }, lin(MATCH, dpi(1)))
            box.addView(r, lin(MATCH, WRAP))
        }
        box.addView(View(this), lin(1, dpi(14)))
        row("PART OF", "The OWO apps")
        row("FONTS", "Noto Serif Display & Lato (SIL Open Font Licence)")
        row("SOURCE", "github.com/StarScientist7/owo-planner")
        (box.getChildAt(box.childCount - 1) as LinearLayout).apply {
            (getChildAt(1) as TextView).setTextColor(Pal.sage)
            setOnClickListener { startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW,
                android.net.Uri.parse("https://github.com/StarScientist7/owo-planner"))) }
        }
        val snd = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(12), 0, dpi(12)) }
        snd.addView(caps("SOUNDS"), lin(dpi(96), WRAP))
        val sv = label("", 14.5f, Pal.ink, Fonts.sans)
        fun bindSnd() { sv.text = if (Sound.on) "On  ·  quiet when the phone is on silent" else "Off"
            sv.setTextColor(if (Sound.on) Pal.sage else Pal.muted) }
        bindSnd()
        snd.addView(sv, lin(0, WRAP, 1f))
        snd.setOnClickListener { Sound.on = !Sound.on; bindSnd(); haptic(snd); Sound.play("tick") }
        box.addView(View(this).apply { setBackgroundColor(Pal.line) }, lin(MATCH, dpi(1)))
        box.addView(snd, lin(MATCH, WRAP))
        Tour.used(this, "about")
        // About's buttons are a size smaller than the main screen's
        fun small(t: String, filled: Boolean, click: () -> Unit) = pillButton(t, filled, click).apply {
            textSize = 14.5f; setPadding(0, dpi(11), 0, dpi(11)) }
        box.addView(small("Support OWO ♥", true) { dlg.dismiss(); supportSheet() },
            lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        box.addView(small("Check for updates", false) { dlg.dismiss(); checkUpdates() },
            lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        box.addView(small("Change my name", false) { dlg.dismiss(); askName(false) },
            lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        box.addView(small("Show me around again", false) { dlg.dismiss(); tour() },
            lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        box.addView(small("Close", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        dlg.show()
    }

    // ---------------------------------------------------------------- showing people around
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (!Tour.back()) super.onBackPressed() }

    private var welcomedNow = false
    private fun welcomeOrTip() {
        if (welcomedNow || isFinishing) return
        welcomedNow = true
        if (!Tour.welcomed(this)) { Tour.welcome(this, "OWO Planner") { tour() }; return }
        val t = Tour.pickTip(this, tips()) ?: return
        tipSlot.addView(Tour.tipCard(this, scroll, t), FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dpi(14) })
    }

    private fun stNew() = Stop("add a goal",
        "Tap + to add a goal: give it a why, a date if you like, and small steps. Long-term goals live on their own tab.", { listOf(fabView) })
    private fun stTabs() = Stop("your shelves",
        "Short and Long hold your goals, Done keeps the finished ones, and Keepsakes is where your discipline leaves its mark.", { listOf(segRow) })
    private fun stName() = Stop("that's you",
        "Tap your name any time to change it.", { listOf(greet) })
    private fun stAbout() = Stop("the  i  button",
        "Sounds on or off, updates, Support OWO, and this tour again.", { listOf(aboutView) })
    private fun tourStops() = listOf(stNew(), stTabs(),
        Stop("open a goal", "Tap a goal to open it: tick its steps, watch the ring fill, then Complete it. Repeating goals keep a 🔥 streak.",
            { listOf(list) }),
        stName(), stAbout())
    private fun tour() { scroll.smoothScrollTo(0, 0); Tour.run(this, scroll, tourStops()) }

    private fun has(pkg: String) = try { packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }
    private val site = "https://starscientist7.github.io/owo/"
    /** OWO recommends his siblings, but only the apps this phone doesn't already have */
    private fun promos() = listOf(
        Triple("com.owo.tik", "promo_tik", "My friend OWO TIK saves videos and songs from TikTok and YouTube, and shows the data cost first."),
        Triple("com.owo.buzz", "promo_buzz", "OWO Buzz is an alarm that only vibrates: wake up for that early goal without waking the whole room."),
        Triple("com.owo.volt", "promo_volt", "OWO Volt guards your battery and tells you the moment the power goes off."),
        Triple("com.owo.sentinel", "promo_sentinel", "If a thief swaps your SIM, OWO Sentinel quietly texts you where your phone is."),
    ).filter { !has(it.first) }.map { (_, id, text) -> Tip(id, text, link = "Get it free →" to site) }

    /** two Planner tips, then one OWO sibling, and so on */
    private fun tips(): List<Tip> {
        val t = listOf(
            Tip("repeat", "Make a goal repeat daily, weekly or monthly: its steps reset each time and it keeps a 🔥 streak.", stNew()),
            Tip("keeps", "There are 20 keepsakes to collect. Tap a locked one in Keepsakes to see how close you are.", stTabs()),
            Tip("name", "Tap your name at the top to change what I call you.", stName()),
            Tip("undo", "Deleted or completed something by mistake? Tap UNDO on the bar at the bottom."),
            Tip("steps", "Big goal feeling heavy? Open it and add small steps: each tick fills the ring."),
            Tip("about", "Tap  i  to switch sounds off, check for updates, or replay this tour.", stAbout()))
        val pr = promos().shuffled().toMutableList(); val out = ArrayList<Tip>()
        t.forEachIndexed { i, tip -> out += tip; if (i % 2 == 1 && pr.isNotEmpty()) out += pr.removeAt(0) }
        return out + pr
    }

    /** developer code: unlock every keepsake (enter again to go back to the real ones) */
    private fun devCode() {
        val (dlg, box) = openSheet()
        box.addView(label("Developer", 28f, Pal.ink, Fonts.serif))
        box.addView(label(if (stats.cheat) "Enter the code again to switch it off." else "Enter the code.",
            15f, Pal.muted, Fonts.serifIt), lin(WRAP, WRAP).apply { topMargin = dpi(4); bottomMargin = dpi(16) })
        val f = EditText(this).apply {
            hint = "Code"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
            textSize = 18f; typeface = Fonts.sansMed; letterSpacing = 0.2f; gravity = Gravity.CENTER
            isSingleLine = true; background = shape(Pal.field, dp(16f))
            setPadding(dpi(16), dpi(14), dpi(16), dpi(14))
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_PASSWORD
            textCursorDrawable = GradientCursor()
        }
        box.addView(f, lin(MATCH, WRAP))
        fun go() {
            if (!Keep.isCode(f.text.toString())) {
                android.animation.ObjectAnimator.ofFloat(f, "translationX", 0f, 18f, -16f, 12f, -8f, 4f, 0f)
                    .setDuration(420).start()
                haptic(f); return
            }
            dlg.dismiss()
            stats.cheat = !stats.cheat
            render()
            if (stats.cheat) {
                revealing = true
                showReveal("DEVELOPER MODE", Keep.all.first { it.id == "laurel" },
                    "All ${Keep.all.size} keepsakes", "Unlocked. Flex responsibly, STAR.")
            } else showBar("Developer mode off — back to your real keepsakes", null)
        }
        f.setOnEditorActionListener { _, _, _ -> go(); true }
        box.addView(pillButton("Unlock", true) { go() }, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        dlg.show(); f.requestFocus()
        dlg.window!!.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
            android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
    }

    // ---------------------------------------------------------------- support
    private fun supportSheet() {
        val (dlg, box) = openSheet()
        box.addView(label("♥", 30f, Pal.clay, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("Support OWO", 30f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(Support.NOTE, 15f, alpha(Pal.ink, 0.8f), Fonts.sans).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(caps(Support.NETWORK.uppercase(), Pal.sage), lin(WRAP, WRAP).apply { topMargin = dpi(22) })
        box.addView(label(Support.NUMBER, 34f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { topMargin = dpi(2) })
        box.addView(pillButton("Send with MTN MoMo", true) { Support.dial(this) }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        box.addView(pillButton("Copy number", false) { Support.copy(this) }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(label("Any amount is a big thank-you.", 14f, Pal.muted, Fonts.serifIt), lin(WRAP, WRAP).apply { topMargin = dpi(14) })
        dlg.show()
    }

    // ---------------------------------------------------------------- updates
    private fun offerUpdate(r: Updater.Release) {
        val (dlg, box) = openSheet()
        box.addView(caps("UPDATE AVAILABLE", Pal.sage))
        box.addView(label("Version ${r.version}", 30f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { topMargin = dpi(6) })
        box.addView(label("You have ${Updater.current(this)}.", 15f, Pal.muted, Fonts.serifIt))
        if (r.notes.isNotBlank()) box.addView(label(r.notes.replace("**", "").take(600), 14f, alpha(Pal.ink, 0.8f), Fonts.sans).apply {
            setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        val ready = Updater.ready(this, r)
        val info = label(if (ready) "Already downloaded · installs in seconds"
            else "%.1f MB".format(r.size / 1048576.0) + if (Updater.metered(this)) " · on mobile data" else " · on Wi-Fi", 13.5f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER }
        box.addView(info, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        box.addView(pillButton(if (ready) "Install now" else "Update now", true) { Updater.start(this, r) { info.text = it } }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(pillButton("Later", false) { Updater.later(this, r); dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        dlg.setOnDismissListener { updStrip() }
        dlg.show()
    }

    /** after "Later": a small strip stays until they update (says "ready" once it's pre-downloaded on Wi-Fi) */
    private fun updStrip() {
        updSlot.removeAllViews()
        val r = Updater.available(this) ?: return
        val ready = Updater.ready(this, r)
        updSlot.addView(LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(16), dpi(12), dpi(14), dpi(12))
            background = ripple(shape(alpha(Pal.sage, 0.10f), dp(18f), dpi(1), alpha(Pal.sage, 0.5f)), dp(18f))
            addView(label("✦  Planner ${r.version} is " + (if (ready) "ready to install" else "out"), 14f, Pal.ink, Fonts.sansMed), lin(0, WRAP, 1f))
            addView(label(if (ready) "Install →" else "Update →", 13.5f, Pal.sage, Fonts.sansMed))
            setOnClickListener { offerUpdate(r) }
        }, FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dpi(14) })
    }

    private fun checkUpdates() {
        if (!Updater.online(this)) { android.widget.Toast.makeText(this, "No internet right now", android.widget.Toast.LENGTH_SHORT).show(); return }
        Updater.check(this, "owo-planner", true) { r ->
            if (r != null) offerUpdate(r)
            else android.widget.Toast.makeText(this, "You're up to date (v${Updater.current(this)})", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    /** thin ink-coloured text cursor */
    inner class GradientCursor : android.graphics.drawable.GradientDrawable() {
        init { setColor(Pal.ink); setSize(dpi(2), dpi(20)) }
    }
}
