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
    private var tab = 0                     // 0 short-term, 1 long-term, 2 done, 3 keepsakes, 4 to-do
    private val ORDER = listOf(4, 0, 1, 2, 3)   // left-to-right order on screen
    private var todos = mutableListOf<Todo>()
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
    private lateinit var shareView: View
    private lateinit var fabView: View
    private var entered = false
    private lateinit var stats: Stats
    private val revealQueue = ArrayDeque<Keepsake>()
    private var revealing = false
    private val prefs by lazy { getSharedPreferences("planner", MODE_PRIVATE) }
    private lateinit var segInk: InkLine
    private lateinit var segRow: LinearLayout
    private val segLabels = ArrayList<TextView>()
    private val segIcons = ArrayList<TabIcon>()
    private val cards = ArrayList<Card>()
    private var bar: View? = null
    private var navB = 0   // nav-bar height on Android 15+ (edge to edge), else 0
    private val ui = Handler(Looper.getMainLooper())

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        wasWelcomed = getSharedPreferences("tour", MODE_PRIVATE).getBoolean("welcomed", false)
        Pal.load(this); Fonts.load(this); Sound.init(this)
        store = Store(this)
        todos = Todos.load(this); Todos.armAll(this)
        tab = intent.getIntExtra("tab", getPreferences(MODE_PRIVATE).getInt("tab", 0))
        window.statusBarColor = Color.TRANSPARENT
        window.navigationBarColor = Pal.bg
        var f = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        if (!Pal.dark) f = f or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        window.decorView.systemUiVisibility = f
        setContentView(build())
        store.goals.forEach { it.rollover() }; store.save(); ui.postDelayed({ shieldNews() }, 3500)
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
        if (android.os.Build.VERSION.SDK_INT >= 35) { val t0 = box; val pb0 = t0.paddingBottom   // Android 15+ (edge to edge): keep the sheet clear of the nav bar and keyboard
            decorView.setOnApplyWindowInsetsListener { v, ins -> t0.setPadding(t0.paddingLeft, t0.paddingTop, t0.paddingRight, pb0 + ins.getInsets(android.view.WindowInsets.Type.navigationBars() or android.view.WindowInsets.Type.ime()).bottom); v.onApplyWindowInsets(ins) } }
            setWindowAnimations(android.R.style.Animation_InputMethod); setDimAmount(0.45f)
            setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE)
        }
        dlg.show(); field.requestFocus()
    }

    override fun onPause() { owo.removeCallbacks(idle); Love.onReply = null; Love.pause(this); Widgets.refresh(this); Streaks.clear(this); Streaks.schedule(this); super.onPause() }

    // ---------------------------------------------------------------- OWO
    override fun onWindowFocusChanged(f: Boolean) {
        super.onWindowFocusChanged(f)
        if (f && tab == 4 && ::store.isInitialized) {                 // back from the shade: a to-do may have been ticked there
            val fresh = Todos.load(this)
            if (fresh.map { it.done to it.at } != todos.map { it.done to it.at }) { todos = fresh; stats = Stats(this); render(); award(400) }
        }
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
                lastFact = now; factsThisVisit++; owoSay(if (Math.random() < 0.3) OwoLines.hint() else OwoLines.fact())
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
    override fun onNewIntent(i: android.content.Intent) {
        super.onNewIntent(i); setIntent(i)
        if (i.getIntExtra("tab", -1) == 4) { todos = Todos.load(this); stats = Stats(this); if (tab != 4) selectTab(4) else render(); award(400) }
    }

    private var resumedOnce = false
    /** STREAK SHIELD (Planner feature #5): OWO tells you when one saved a streak */
    private fun shieldNews() {
        val g = store.goals.firstOrNull { it.shieldNews } ?: return
        store.goals.forEach { it.shieldNews = false }; store.save()
        owo.react("streak"); owoSay("🛡 Shield used! You missed a ${Rec.unit[g.repeat]}, but your ${g.streak}-${Rec.unit[g.repeat]} streak on “${g.title.take(24)}” lives on.", force = true)
    }

    override fun onResume() {
        super.onResume()
        Updater.resume(this); Love.onReply = { replySheet(it) }; Love.resume(this)
        if (Crash.unseen(this)) owo.post { if (!isFinishing) crashSheet() }
        else { val nf = Love.newFriends(this)
            val ks = if (wasWelcomed) Love.newKeepsake(this) else 0     // never on top of the welcome tour
            if (ks > 0) owo.post { if (!isFinishing) keepsakeSheet(ks) }
            else if (nf > 0) owo.post { if (!isFinishing) cheerSheet() }
            else if (wasWelcomed && Love.shouldAskInvite(this)) owo.post { if (!isFinishing) inviteAskSheet() }
            else if (wasWelcomed && !WhatsNew.shownNow && TipJar.due(this)) owo.post { if (!isFinishing) tipSheet() }
            else if (wasWelcomed && !WhatsNew.shownNow) Love.shareNudge(this)?.let { line -> owo.postDelayed({ if (!isFinishing) owo.say(line) }, 1800) }
        }
        Updater.check(this, "owo-planner", false) { r -> updStrip(); r?.let { offerUpdate(it) } }
        owoTest(intent)
        lastTouch = System.currentTimeMillis(); factsThisVisit = 0; owo.removeCallbacks(idle); owo.postDelayed(idle, 5_000)
        if (!resumedOnce) { resumedOnce = true; return }
        todos = Todos.load(this)
        // new day while the app sat in the background: reset repeating goals, refresh dates
        if (store.goals.map { it.rollover() }.any { it }) store.save()
        shieldNews()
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
            // Android 15+ draws under the nav bar: lift the list end, the + button and the undo bar clear of it
            navB = if (android.os.Build.VERSION.SDK_INT >= 35) ins.systemWindowInsetBottom else 0
            col.setPadding(dpi(22), dpi(26) + ins.systemWindowInsetTop, dpi(22), dpi(130) + navB)
            scrim.layoutParams = scrim.layoutParams.apply { height = ins.systemWindowInsetTop + dpi(18) }
            if (::fabView.isInitialized) fabView.let { f -> f.layoutParams = (f.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = dpi(24) + navB } }
            bar?.let { b -> b.layoutParams = (b.layoutParams as FrameLayout.LayoutParams).apply { bottomMargin = dpi(28) + navB } }
            ins
        }

        val now = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE · d MMMM")).uppercase()
        val top = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
        // OWO's stage: date row, greeting and summary, with OWO on a see-through layer on top
        val head = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val date = caps(now).apply { textSize = 11.5f }
        top.addView(date, lin(0, WRAP, 1f))
        shareView = ShareGlyph(this, Pal.muted, 1.4f).apply {
            contentDescription = "Share ${ShareApp.NAME} with a friend"
            background = ripple(shape(0, dp(17f), dpi(1), alpha(Pal.muted, 0.5f)), dp(17f)); setOnClickListener { v -> (v as ShareGlyph).fly(); v.postDelayed({ shareSheet() }, 380) }
        }
        top.addView(shareView, lin(dpi(34), dpi(34)).apply { rightMargin = dpi(8) })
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
                       android.graphics.RectF(lastRight(date) + gap, 0f, inStage(shareView).left - dp(6f), lastBase(date) + dp(4f)))  // date row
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
            setOnClickListener { if (tab == 4) todoInput?.let { it.requestFocus(); showKeys(it) } else newGoal() }
        }
        fabView = fab
        root.addView(fab, FrameLayout.LayoutParams(dpi(60), dpi(60), Gravity.BOTTOM or Gravity.END).apply {
            rightMargin = dpi(22); bottomMargin = dpi(24) + navB
        })
        return root
    }

    /** notebook index tabs: a fine-line icon over a short word, gold count badges, a pencil underline */
    private val TAB_ICON = mapOf(
        4 to "M22,28 L58,28 M22,28 L22,78 L72,78 L72,54 M34,50 L47,64 L80,22",
        0 to "M32,20 L68,20 M32,80 L68,80 M37,20 C37,40 50,42 50,50 C50,58 37,60 37,80 M63,20 C63,40 50,42 50,50 C50,58 63,60 63,80",
        1 to "M12,78 L40,32 L54,54 L64,42 L88,78 Z M64,42 L64,20 L77,25 L64,30",
        2 to "O50,50,32 M36,51 L46,62 L66,38",
        3 to "M28,80 C30,52 48,28 76,20 C74,48 56,70 28,80 Z M28,80 L64,36 M44,60 L36,56 M52,51 L45,45 M58,43 L54,35")
    private val TAB_NAME = mapOf(4 to "To-do", 0 to "Short", 1 to "Long", 2 to "Done", 3 to "Keepsakes")

    private fun segmented(): View {
        val track = FrameLayout(this).apply {
            background = shape(alpha(Pal.ink, if (Pal.dark) 0.05f else 0.04f), dp(20f))
            setPadding(dpi(2), dpi(4), dpi(2), dpi(4))
        }
        segRow = LinearLayout(this)
        for (i in ORDER) {
            val col = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
                background = ripple(null, dp(16f)); contentDescription = TAB_NAME[i]
                setOnClickListener { selectTab(i) }
            }
            val ic = TabIcon(this, TAB_ICON[i]!!)
            col.addView(ic, lin(MATCH, dpi(36)))
            val t = label(TAB_NAME[i]!!, 12f, Pal.muted, Fonts.sansMed).apply {
                gravity = Gravity.CENTER; maxLines = 1; setPadding(0, dpi(4), 0, 0)
                setAutoSizeTextTypeUniformWithConfiguration(9, 12, 1, android.util.TypedValue.COMPLEX_UNIT_SP)
            }
            col.addView(t, lin(MATCH, WRAP))
            segIcons += ic; segLabels += t
            segRow.addView(col, lin(0, WRAP, 1f))
        }
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        box.addView(segRow, lin(MATCH, WRAP))
        segInk = InkLine(this)
        box.addView(segInk, lin(0, dpi(10)))
        track.addView(box, FrameLayout.LayoutParams(MATCH, WRAP))
        segRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> placePill(false) }
        return track
    }

    private fun placePill(animate: Boolean) {
        val w = segRow.width / 5
        if (w == 0) return
        val iw = (w * 0.62f).toInt()
        val lp = segInk.layoutParams
        if (lp.width != iw) { lp.width = iw; segInk.post { segInk.layoutParams = lp } }
        val x = w * ORDER.indexOf(tab) + (w - iw) / 2f
        if (animate) { segInk.translationX = x; segInk.sketch() } else segInk.translationX = x
        segLabels.forEachIndexed { p, t -> t.setTextColor(if (ORDER[p] == tab) Pal.ink else Pal.muted) }
        segIcons.forEachIndexed { p, ic -> ic.color = if (ORDER[p] == tab) Pal.gold else Pal.muted }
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
        if (tab == 4) { list.addView(todosView()); refreshCounts(); return }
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
        if (tab != 2) list.addView(howLink("How do goals work?") { goalTour() }, lin(MATCH, WRAP))
        list.layoutTransition = LayoutTransition().apply { enableTransitionType(LayoutTransition.CHANGING) }
        refreshCounts()
    }

    private fun refreshCounts() {
        val s = store.goals.count { !it.done && !it.long }
        val l = store.goals.count { !it.done && it.long }
        val d = store.goals.count { it.done }
        val open = todos.count { !it.done }
        val byTab = mapOf(4 to ("To-do" to open), 0 to ("Short" to s), 1 to ("Long" to l), 2 to ("Done" to 0), 3 to ("Keepsakes" to 0))
        ORDER.map { byTab[it]!! }.forEachIndexed { i, (_, n) -> segIcons[i].count = n }
        val active = s + l
        val ok = store.goals.count { it.done && !it.failed }
        summary.text = when {
            active == 0 && ok == 0 && d == 0 -> "A blank page. Start with one small goal."
            active == 0 && ok == 0 -> "Nothing in motion. Plant a new goal?"
            active == 0 -> "Everything's finished — $ok completed. Plant a new one?"
            else -> "$active ${if (active == 1) "goal" else "goals"} in motion · $ok completed"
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
            leftMargin = dpi(18); rightMargin = dpi(22 + 60 + 14); bottomMargin = dpi(28) + navB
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
        private val acc = if (g.failed) Pal.clay else if (g.done || g.doneNow) Pal.gold else Pal.accent(g.long)
        val root = LinearLayout(this@MainActivity).apply {
            orientation = LinearLayout.VERTICAL
            background = shape(Pal.card, dp(24f), if (Pal.dark || Perk.on) dpi(1) else 0, Pal.line)
            elevation = if (Pal.dark) 0f else dp(2f)
            outlineSpotShadowColor = alpha(0xFF6B4E3A.toInt(), 0.35f)
            outlineAmbientShadowColor = alpha(0xFF6B4E3A.toInt(), 0.25f)
            setPadding(dpi(18), dpi(16), dpi(18), dpi(16))
            layoutTransition = LayoutTransition().apply { enableTransitionType(LayoutTransition.CHANGING) }
        }
        private val ring = Ring(this@MainActivity).apply { color = acc; done = g.done || g.doneNow; failed = g.failed }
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
            if (Perk.on && g.done && !g.failed) head.addView(WaxSeal(this@MainActivity).apply { rotation = (g.title.hashCode() % 25).toFloat() }, lin(dpi(40), dpi(40)).apply { leftMargin = dpi(8) })   // crown holders seal their wins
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
                val st = g.strength.takeIf { g.hist.size >= 3 }?.let { "  ·  💪 $it%" } ?: ""
                val sh = if (g.shields > 0) "  ·  🛡" else ""
                meta.text = when {
                    g.multi && g.doneNow -> "Done this week (${g.sessWeek} of ${g.times})"
                    g.multi -> "${g.sessWeek} of ${g.times} this week" + if (g.todayDone) " · done today" else ""
                    g.doneNow -> "Done ${Rec.now[g.repeat]}"
                    else -> "Repeats ${Rec.adverb[g.repeat]}"
                } + fire + st + sh
                meta.setTextColor(Pal.muted)
                return
            }
            when {
                g.failed -> { meta.text = "Didn't happen" + if (g.failReason.isNotBlank()) " · ${g.failReason}" else ""; meta.setTextColor(Pal.clay); meta.maxLines = 1
                    meta.ellipsize = TextUtils.TruncateAt.END }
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
            if (g.failed) {
                detail.addView(caps("DIDN'T HAPPEN", Pal.clay))
                detail.addView(label(g.failReason.ifBlank { "No reason given." }, 14.5f, alpha(Pal.ink, 0.78f), Fonts.serifIt),
                    lin(MATCH, WRAP).apply { topMargin = dpi(4); bottomMargin = dpi(14) })
            }
            // HISTORY CALENDAR (Planner feature #4)
            if (g.repeat > 0) {
                detail.addView(caps(when (g.repeat) { 1 -> "LAST 5 WEEKS"; 2 -> if (g.multi) "LAST 5 WEEKS" else "LAST 20 WEEKS"; else -> "LAST 12 MONTHS" }))
                detail.addView(HistoryGrid(this@MainActivity, g), lin(MATCH, WRAP).apply { topMargin = dpi(6); bottomMargin = dpi(4) })
                val line = listOfNotNull("Strength ${g.strength}%".takeIf { g.hist.size >= 3 }, if (g.shields > 0) "🛡 shield ready: one missed ${Rec.unit[g.repeat]} won't break the streak" else null)
                if (line.isNotEmpty()) detail.addView(label(line.joinToString("  ·  "), 12.5f, Pal.muted, Fonts.sans), lin(MATCH, WRAP).apply { bottomMargin = dpi(14) })
                else detail.addView(View(this@MainActivity), lin(1, dpi(10)))
            }
            if (g.done) {
                detail.addView(caps("HOW IT WENT"))
                detail.addView(label(g.reflection.ifBlank { "Tap to write how it went." }, 14.5f,
                    if (g.reflection.isBlank()) Pal.muted else alpha(Pal.ink, 0.78f), Fonts.serifIt).apply {
                    setLineSpacing(0f, 1.25f); setOnClickListener { reflect(g) { render() } }
                }, lin(MATCH, WRAP).apply { topMargin = dpi(4); bottomMargin = dpi(14) })
            }

            if (g.steps.isNotEmpty() || !g.done) {
                val hdr = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL }
                hdr.addView(caps("STEPS"), lin(0, WRAP, 1f))
                countLbl = label("", 12.5f, Pal.muted, Fonts.sans)
                hdr.addView(countLbl)
                detail.addView(hdr, lin(MATCH, WRAP).apply { bottomMargin = dpi(4) })
                updateCount()
            }
            val active = g.activeStep
            for ((idx, s) in g.steps.withIndex()) {
                if (g.plan) { detail.addView(planRow(idx, s, active)); continue }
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
                    if (s.done && !s.counted && realStep(s)) { s.counted = true; stats.inc("steps"); award(400); Love.saved(this@MainActivity) }
                    if (s.done) { owo.react("step"); owoSay(OwoLines.step(g.steps.count { !it.done }), force = g.steps.all { it.done }) }
                    store.save()
                    dot.set(s.done, true); styleStep(t, s.done); haptic(row)
                    ring.set(g.progress, true); updateCount()
                    autoFinish()
                }
                detail.addView(row, lin(MATCH, WRAP))
            }
            if (!g.done && !(g.plan && g.steps.any { it.failed })) {
                val add = EditText(this@MainActivity).apply {
                    hint = "+  Add a step"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
                    textSize = 14.5f; typeface = Fonts.sans; background = null
                    setPadding(dpi(2), dpi(10), 0, dpi(6)); isSingleLine = true
                    imeOptions = EditorInfo.IME_ACTION_DONE
                    textCursorDrawable = GradientCursor()
                    setOnEditorActionListener { v, _, _ ->
                        val txt = v.text.toString().trim()
                        if (txt.isNotEmpty()) {
                            g.steps += Step(txt, added = System.currentTimeMillis()); store.save(); maxes(); award(300); Sound.play("add")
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
            val off = g.done || g.doneNow || g.todayDone
            val btnText = when {
                g.multi && g.todayDone -> "Not done today"
                g.multi && g.doneNow -> "Week done ✓"
                g.multi -> "Done today"
                g.repeat > 0 && g.doneNow -> "Not done yet"
                g.repeat > 0 -> "Done ${Rec.now[g.repeat]}"
                g.failed -> "Try again"
                g.done -> "Reopen"
                else -> "Mark complete"
            }
            completeBtn = label(btnText, 14f, if (off) Pal.ink else Pal.card, Fonts.sansMed).apply {
                setPadding(dpi(18), dpi(10), dpi(18), dpi(10))
                background = ripple(if (off) shape(0, dp(20f), dpi(1), Pal.line) else shape(acc, dp(20f)), dp(20f))
                setOnClickListener {
                    when {
                        g.multi && g.todayDone -> { undoSession(); haptic(this); render() }
                        g.multi && g.doneNow -> {}
                        g.repeat > 0 && g.doneNow -> { g.unmarkDone(); store.save(); haptic(this); render() }
                        g.repeat > 0 -> completeRepeat()
                        g.failed -> tryAgain()
                        g.done -> reopen()
                        else -> complete()
                    }
                }
            }
            if (!(g.plan && !g.done && g.repeat == 0 && g.steps.any { !it.done })) actions.addView(completeBtn)   // a plan finishes by its last ✓
            detail.addView(actions, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        }

        /** a step of a step-by-step plan: only the next one can be ticked ✓ or marked ✗ */
        private fun planRow(idx: Int, s: Step, active: Int): View {
            val row = LinearLayout(this@MainActivity).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(9), 0, dpi(9)) }
            row.addView(label("${idx + 1}", 12f, Pal.muted, Fonts.sansMed).apply { gravity = Gravity.CENTER }, lin(dpi(22), WRAP))
            val t = label(s.text, 15f, Pal.ink, Fonts.sans)
            row.addView(t, lin(0, WRAP, 1f).apply { leftMargin = dpi(10) })
            when {
                s.failed -> { t.setTextColor(Pal.clay); t.paintFlags = t.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
                    row.addView(label("✗", 16f, Pal.clay, Fonts.sansMed)) }
                s.done -> { styleStep(t, true); row.addView(label("✓", 16f, Pal.accent(g.long), Fonts.sansMed))
                    if (!g.done && idx == (if (active < 0) g.steps.size else active) - 1) row.setOnClickListener {   // undo the latest only
                        s.done = false; store.save(); Sound.play("untick"); haptic(row); ring.set(g.progress, true); buildDetail() } }
                idx == active && !g.done -> {
                    fun mark(txt: String, color: Int, filled: Boolean, click: () -> Unit) = label(txt, 15f, if (filled) Pal.card else color, Fonts.sansMed).apply {
                        gravity = Gravity.CENTER
                        background = ripple(if (filled) shape(color, dp(16f)) else shape(0, dp(16f), dpi(1), color), dp(16f))
                        setOnClickListener { click() }
                    }
                    row.addView(mark("✗", Pal.clay, false) { failStep(idx) }, lin(dpi(40), dpi(34)).apply { rightMargin = dpi(8) })
                    row.addView(mark("✓", Pal.accent(g.long), true) {
                        s.done = true; Sound.play("tick"); haptic(row)
                        if (!s.counted && realStep(s)) { s.counted = true; stats.inc("steps"); award(400); Love.saved(this@MainActivity) }
                        owo.react("step"); owoSay(OwoLines.step(g.steps.count { !it.done }), force = g.steps.all { it.done })
                        store.save(); ring.set(g.progress, true); buildDetail(); autoFinish()
                    }, lin(dpi(40), dpi(34)))
                }
                else -> { t.setTextColor(Pal.muted); row.alpha = 0.5f }      // later steps wait their turn
            }
            return row
        }

        /** ✗: this step and every later one didn't happen, and the goal ends (reason optional) */
        private fun failStep(idx: Int) {
            val (dlg, box) = openSheet()
            box.addView(label("Didn't happen?", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
            box.addView(label("“${g.steps[idx].text}” and the steps after it will be marked ✗, and the plan ends. You can try again later.",
                14.5f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
            val why = EditText(this@MainActivity).apply {
                hint = "Why? (optional)"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
                textSize = 15f; typeface = Fonts.sans; background = shape(Pal.field, dp(16f))
                setPadding(dpi(16), dpi(14), dpi(16), dpi(14)); minLines = 2; gravity = Gravity.TOP or Gravity.START
                textCursorDrawable = GradientCursor()
            }
            box.addView(why, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
            box.addView(pillButton("Mark ✗ and end the plan", true) {
                dlg.dismiss()
                for (i in idx until g.steps.size) g.steps[i].failed = true
                g.failed = true; g.failReason = why.text.toString().trim(); g.done = true; g.doneAt = System.currentTimeMillis()
                store.save(); haptic(root); Sound.play("delete")
                leave { showBar("Plan ended at step ${idx + 1}", null); reflect(g) { render() } }
            }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
            box.addView(pillButton("Cancel", false) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
            dlg.show()
        }

        private fun tryAgain() {
            g.steps.forEach { if (it.failed) { it.failed = false; it.done = false } }
            g.failed = false; g.failReason = ""; g.done = false; g.doneAt = 0
            store.save(); haptic(root)
            leave { showBar("Back on it: “${g.title}”", null) }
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

        /** the last step was ticked: the goal finishes itself (UNDO is on the bar) */
        private fun autoFinish() {
            if (g.done || g.doneNow || g.steps.isEmpty() || !g.steps.all { it.done }) return
            ui.postDelayed({
                if (!g.done && !g.doneNow && !g.todayDone && g.steps.all { it.done }) { if (g.repeat > 0) completeRepeat() else complete() }
            }, 550)
        }

        private fun complete() {
            g.done = true; g.doneAt = System.currentTimeMillis()
            val quick = !realGoal(g)
            if (!g.scored && !quick) {
                g.scored = true; stats.inc("done"); clockStats(); Love.saved(this@MainActivity); TipJar.happy(this@MainActivity)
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
                    showBar(if (quick) "Too quick for keepsakes this time" else "Completed “${g.title}” — well done") {
                        g.done = false; g.doneAt = 0; store.save(); render()
                    }
                    ui.postDelayed({ reflect(g, after = { if (!quick && Brag.shouldOffer(this@MainActivity, g.long)) bragSheet(g) }) { render() } }, 900)
                }
            }, 650)
        }

        private fun undoSession() {
            val d = java.time.LocalDate.now().toEpochDay()
            val wasWeek = g.doneNow; g.sess.remove(d)
            if (wasWeek && g.sessWeek < g.times) g.unmarkDone()
            store.save()
        }
        private fun completeRepeat() {
            if (g.multi) {                                  // "3 times a week": today counts; the week is done when enough days are
                val d = java.time.LocalDate.now().toEpochDay(); if (d !in g.sess) g.sess += d
                if (g.sessWeek < g.times || g.doneNow) {
                    store.save(); haptic(root, true); Sound.play("daily"); owo.react("done")
                    ui.postDelayed({ expanded = -1; render()
                        showBar("${g.sessWeek} of ${g.times} this week  ·  ${g.times - g.sessWeek} to go") { undoSession(); render() } }, 400)
                    return
                }
            }
            g.markDone()
            if (g.scoredPeriod != g.lastDone && realGoal(g)) { g.scoredPeriod = g.lastDone; stats.inc("done"); clockStats() }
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

    // ---------------------------------------------------------------- fair play: no speed-running keepsakes
    /** a step counts if it was ticked at least a minute after it was added */
    private fun realStep(s: Step) = s.added == 0L || System.currentTimeMillis() - s.added >= 60_000L
    /** a goal counts if it was finished at least an hour after it was planned */
    private fun realGoal(g: Goal) = System.currentTimeMillis() - g.created >= 3600_000L

    /** "how did it go?" after finishing (or ending) a goal: optional, just for you */
    private fun reflect(g: Goal, after: (() -> Unit)? = null, then: () -> Unit) {
        val (dlg, box) = openSheet()
        if (after != null) dlg.setOnDismissListener { ui.postDelayed({ if (!isFinishing) after() }, 350) }
        box.addView(label("How did it go?", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        box.addView(label("“${g.title}”. What went well, what did you learn? Optional, only for you.", 14.5f, Pal.muted, Fonts.sans)
            .apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        val t = EditText(this).apply {
            setText(g.reflection); hint = "A line for future you"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
            textSize = 15f; typeface = Fonts.sans; background = shape(Pal.field, dp(16f))
            setPadding(dpi(16), dpi(14), dpi(16), dpi(14)); minLines = 3; gravity = Gravity.TOP or Gravity.START
            textCursorDrawable = GradientCursor()
        }
        box.addView(t, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        box.addView(pillButton("Save", true) { g.reflection = t.text.toString().trim(); store.save(); dlg.dismiss(); then() },
            lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        box.addView(pillButton(if (g.reflection.isBlank()) "Skip" else "Cancel", false) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        dlg.show()
    }

    // ---------------------------------------------------------------- to-dos
    private var todoInput: EditText? = null
    private fun showKeys(v: View) = getSystemService(android.view.inputmethod.InputMethodManager::class.java).showSoftInput(v, 0)
    private fun saveTodos() { Todos.save(this, todos); refreshCounts() }

    private fun todosView(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val add = EditText(this).apply {
            hint = "+  Add a to-do"; setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
            textSize = 16f; typeface = Fonts.sans; background = shape(Pal.field, dp(18f)); isSingleLine = true
            setPadding(dpi(18), dpi(15), dpi(18), dpi(15)); imeOptions = EditorInfo.IME_ACTION_DONE
            textCursorDrawable = GradientCursor()
            setOnEditorActionListener { v, _, _ ->
                val txt = v.text.toString().trim()
                if (txt.isNotEmpty()) {                          // only the rows are redrawn, so the box keeps focus for the next one
                    todos.add(0, Todo(System.currentTimeMillis(), txt)); saveTodos(); Sound.play("add")
                    v.text = ""; fillTodos()
                }
                true
            }
        }
        todoInput = add
        box.addView(add, lin(MATCH, WRAP).apply { bottomMargin = dpi(14) })
        val rows = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        todoRows = rows
        box.addView(rows, lin(MATCH, WRAP))
        fillTodos()
        box.addView(howLink("How do to-dos work?") { todoTour() }, lin(MATCH, WRAP).apply { topMargin = dpi(6) })
        return box
    }

    private var todoRows: LinearLayout? = null
    private var firstChip: View? = null; private var firstTodo: View? = null
    private var keepHead: View? = null; private var keepTile: View? = null; private var keepBar: View? = null

    /** small "How does this work?" link at the foot of a tab: starts that tab's own short tour */
    private fun howLink(text: String, go: () -> Unit) = label(SpannableStringBuilder("?   $text").apply {
            setSpan(ForegroundColorSpan(Pal.gold), 0, 1, 0) }, 14f, Pal.muted, Fonts.sansMed).apply {
        gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(14)); background = ripple(null, dp(16f))
        setOnClickListener { go() }
        howView = this
    }
    private var howView: View? = null
    private fun fillTodos() {
        val box = todoRows ?: return
        box.removeAllViews(); firstChip = null; firstTodo = null
        val open = todos.filter { !it.done }.sortedWith(compareBy<Todo> { if (it.at < 0) Long.MAX_VALUE else it.at }.thenByDescending { it.id })
        val done = todos.filter { it.done }.sortedByDescending { it.doneAt }
        if (todos.isEmpty()) {
            box.addView(label("Nothing to do. Lucky you.", 21f, Pal.ink, Fonts.serifIt).apply { gravity = Gravity.CENTER },
                lin(MATCH, WRAP).apply { topMargin = dpi(30) })
            box.addView(label("Quick things for today or tomorrow. Tap ⏰ on one to get an alarm when it's time.", 14f, Pal.muted, Fonts.sans)
                .apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        }
        for (t in open + done) box.addView(todoRow(t))
        if (done.isNotEmpty()) box.addView(label("Clear finished", 14f, Pal.muted, Fonts.sansMed).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(14))
            setOnClickListener {
                val gone = todos.filter { it.done }; todos.removeAll(gone); saveTodos(); render()
                showBar("Cleared ${gone.size} finished") { todos.addAll(gone); saveTodos(); render() }
            }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(6) })
    }

    private fun todoRow(t: Todo): View {
        val row = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL; setPadding(dpi(14), dpi(12), dpi(10), dpi(12))
            background = shape(Pal.card, dp(18f), if (Pal.dark) dpi(1) else 0, Pal.line)
            elevation = if (Pal.dark) 0f else dp(1.5f)
            outlineSpotShadowColor = alpha(0xFF6B4E3A.toInt(), 0.3f)
        }
        val dot = CheckDot(this, Pal.sage).apply { set(t.done, false) }
        row.addView(dot, lin(dpi(24), dpi(24)))
        val txt = label(t.text, 16f, if (t.done) Pal.muted else Pal.ink, Fonts.sans)
        if (t.done) txt.paintFlags = txt.paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        row.addView(txt, lin(0, WRAP, 1f).apply { leftMargin = dpi(12) })
        if (!t.done) {
            val late = t.at in 1 until System.currentTimeMillis()
            val chip = label(if (t.at < 0) "⏰" else "⏰ " + whenText(t.at), 13f, if (late) Pal.clay else if (t.at < 0) Pal.muted else Pal.ink, Fonts.sansMed).apply {
                setPadding(dpi(12), dpi(7), dpi(12), dpi(7)); contentDescription = "Alarm"
                background = ripple(shape(0, dp(15f), dpi(1), if (t.at < 0) Pal.line else alpha(Pal.sage, 0.8f)), dp(15f))
                setOnClickListener { alarmSheet(t) }
            }
            row.addView(chip, lin(WRAP, WRAP).apply { leftMargin = dpi(8) })
            if (firstChip == null) { firstChip = chip; firstTodo = row }
        }
        row.setOnClickListener {
            t.done = !t.done; t.doneAt = if (t.done) System.currentTimeMillis() else 0
            if (t.done) Todos.disarm(this, t.id) else Todos.arm(this, t)
            Sound.play(if (t.done) "tick" else "untick"); haptic(row)
            if (t.done) { owo.react("step"); Love.saved(this); if (Todos.credit(t, stats)) award(500) }
            saveTodos(); dot.set(t.done, true); ui.postDelayed({ render() }, 350)
        }
        row.isFocusable = false
        row.setOnLongClickListener {
            val i = todos.indexOf(t); todos.remove(t); Todos.disarm(this, t.id); saveTodos(); Sound.play("delete"); render()
            showBar("Deleted “${t.text}”") { todos.add(i.coerceIn(0, todos.size), t); Todos.arm(this, t); saveTodos(); render() }
            true
        }
        return FrameLayout(this).apply { addView(row); setPadding(0, 0, 0, dpi(10)) }
    }

    private fun whenText(at: Long): String {
        val z = java.time.Instant.ofEpochMilli(at).atZone(java.time.ZoneId.systemDefault())
        val day = when (z.toLocalDate().toEpochDay() - Fmt.today) { 0L -> "Today"; 1L -> "Tomorrow"; else -> z.format(DateTimeFormatter.ofPattern("EEE d MMM")) }
        return z.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase() + " · " + day
    }

    /** when should it ring? day chips + a time picker */
    private fun alarmSheet(t: Todo) {
        val (dlg, box) = openSheet()
        val start = if (t.at > 0) java.time.Instant.ofEpochMilli(t.at).atZone(java.time.ZoneId.systemDefault()).toLocalDateTime()
                    else java.time.LocalDateTime.now().plusHours(1).withMinute(0)
        var day = start.toLocalDate(); var time = start.toLocalTime()
        box.addView(label("Remind me", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        box.addView(label(t.text, 15f, Pal.muted, Fonts.serifIt).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(4) })
        val days = LinearLayout(this).apply { gravity = Gravity.CENTER }
        val timeBtn = label("", 34f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, dpi(10)) }
        fun bind() {
            days.removeAllViews()
            val today = LocalDate.now()
            for ((name, d) in listOf("Today" to today, "Tomorrow" to today.plusDays(1))) {
                val on = day == d
                days.addView(label(name, 14f, if (on) Pal.card else Pal.ink, Fonts.sansMed).apply {
                    setPadding(dpi(16), dpi(9), dpi(16), dpi(9))
                    background = ripple(if (on) shape(Pal.sage, dp(17f)) else shape(0, dp(17f), dpi(1), Pal.line), dp(17f))
                    setOnClickListener { day = d; bind() }
                }, lin(WRAP, WRAP).apply { rightMargin = dpi(8) })
            }
            val other = day != today && day != today.plusDays(1)
            days.addView(label(if (other) day.format(DateTimeFormatter.ofPattern("EEE d MMM")) else "Pick a day…", 14f, if (other) Pal.card else Pal.ink, Fonts.sansMed).apply {
                setPadding(dpi(16), dpi(9), dpi(16), dpi(9))
                background = ripple(if (other) shape(Pal.sage, dp(17f)) else shape(0, dp(17f), dpi(1), Pal.line), dp(17f))
                setOnClickListener {
                    android.app.DatePickerDialog(this@MainActivity, if (Pal.dark) R.style.DateDark else R.style.DateLight,
                        { _, y, m, dd -> day = LocalDate.of(y, m + 1, dd); bind() }, day.year, day.monthValue - 1, day.dayOfMonth).show()
                }
            })
            timeBtn.text = time.format(DateTimeFormatter.ofPattern("h:mm a")).lowercase()
        }
        bind()
        box.addView(days, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        timeBtn.setOnClickListener {
            android.app.TimePickerDialog(this, if (Pal.dark) R.style.DateDark else R.style.DateLight,
                { _, h, m -> time = LocalTime.of(h, m); bind() }, time.hour, time.minute, false).show()
        }
        box.addView(timeBtn, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        box.addView(label("tap the time to change it", 12.5f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER })
        box.addView(pillButton("Set alarm", true) {
            val at = day.atTime(time).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            if (at <= System.currentTimeMillis()) { showBar("That time has already passed", null); return@pillButton }
            t.at = at; saveTodos(); Todos.arm(this, t); dlg.dismiss(); render(); Sound.play("add")
            if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != android.content.pm.PackageManager.PERMISSION_GRANTED)
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 7)   // the alarm shows as a notification
            else if (onTimeDue()) onTimeSheet()
            showBar("Alarm set for ${whenText(at)}", null)
        }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        if (t.at > 0) box.addView(pillButton("No alarm", false) {
            t.at = -1; Todos.disarm(this, t.id); saveTodos(); dlg.dismiss(); render()
        }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        dlg.show()
    }

    // ---------------------------------------------------------------- keepsakes
    private fun keepsakesView(): View {
        val box = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val got = Keep.all.count { stats.has(it.id) }
        val head = SpannableStringBuilder("$got")
        head.setSpan(ForegroundColorSpan(Pal.gold), 0, head.length, 0)
        head.append(" of ${Keep.all.size} collected")
        box.addView(label(head, 24f, Pal.ink, Fonts.serif).also { keepHead = it })
        val bar = FrameLayout(this).apply { background = shape(alpha(Pal.gold, 0.16f), dp(3f)) }
        val fill = View(this).apply { background = shape(Pal.gold, dp(3f)); pivotX = 0f }
        bar.addView(fill, FrameLayout.LayoutParams(MATCH, MATCH))
        box.addView(bar, lin(MATCH, dpi(6)).apply { topMargin = dpi(12) }); keepBar = bar
        fill.scaleX = 0f
        fill.post { fill.animate().scaleX(got.toFloat() / Keep.all.size).setDuration(900)
            .setInterpolator(android.view.animation.DecelerateInterpolator(2f)).start() }
        box.addView(label("Discipline leaves keepsakes behind. Tap one to see how it's earned.", 14f,
            Pal.muted, Fonts.serifIt), lin(MATCH, WRAP).apply { topMargin = dpi(10); bottomMargin = dpi(18) })

        keepTile = null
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
        box.addView(howLink("How do keepsakes work?") { keepTour() }, lin(MATCH, WRAP))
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
        if (!on && keepTile == null) keepTile = t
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
        if (android.os.Build.VERSION.SDK_INT >= 35) { val t0 = box; val pb0 = t0.paddingBottom   // Android 15+ (edge to edge): keep the sheet clear of the nav bar and keyboard
            decorView.setOnApplyWindowInsetsListener { v, ins -> t0.setPadding(t0.paddingLeft, t0.paddingTop, t0.paddingRight, pb0 + ins.getInsets(android.view.WindowInsets.Type.navigationBars() or android.view.WindowInsets.Type.ime()).bottom); v.onApplyWindowInsets(ins) } }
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
        val stops = ArrayList<Stop>(); val details = ArrayList<View>()      // the About tour, built alongside the sheet
        fun row(k: String, v: String) {
            val r = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(0, dpi(12), 0, dpi(12)) }
            r.addView(caps(k), lin(dpi(96), WRAP))
            r.addView(label(v, 14.5f, Pal.ink, Fonts.sans), lin(0, WRAP, 1f))
            box.addView(View(this).apply { setBackgroundColor(Pal.line) }, lin(MATCH, dpi(1)))
            box.addView(r, lin(MATCH, WRAP)); details += r
        }
        box.addView(View(this), lin(1, dpi(14)))
        row("PART OF", "The OWO apps")
        row("FONTS", "Noto Serif Display & Lato (SIL Open Font Licence)")
        // SOURCE row removed (STAR, 2026-12-23: Play builds; the code stays public on GitHub)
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
        stops += Stop("the details", "What this app is part of, its fonts, and its source code: tap SOURCE to see every line on GitHub.", { details })
        stops += Stop("sounds", "Tap to turn the little sounds on or off. They stay quiet whenever your phone is on silent.", { listOf(snd) })
        Tour.used(this, "about")
        // About's buttons are a size smaller than the main screen's
        fun small(t: String, filled: Boolean, click: () -> Unit) = pillButton(t, filled, click).apply {
            textSize = 14.5f; setPadding(0, dpi(11), 0, dpi(11)) }
        small("Support & feedback ♥", true) { dlg.dismiss(); supportSheet() }.let { b -> box.addView(b, lin(MATCH, WRAP).apply { topMargin = dpi(16) }); stops += Stop("support & feedback", "Tell OWO what you think (an idea, a bug, a kind word), straight to the person who makes it. And if OWO helps you, a small tip is welcome. Totally optional.", { listOf(b) }) }
        box.addView(Love.shareRow(this, { t, s, c -> label(t, s, c, Fonts.sans) }, Pal.ink, Pal.muted, Pal.sage, Pal.line, ask = { off -> countsOffSheet(off) }))
        // the little tools: one row of hand-drawn tiles instead of a stack of buttons (more fit later without a longer page)
        val tools = LinearLayout(this)
        val doodles = mutableListOf<Doodle>()
        fun tile(word: String, d: Doodle, go: () -> Unit) {
            val t = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER
                setPadding(0, dpi(12), 0, dpi(10)); background = shape(Pal.card, dp(16f), dpi(1), Pal.line)
                contentDescription = word; isClickable = true
                setOnClickListener { d.sketch(0, 300); Sound.play("tick", 0.6f); postDelayed({ dlg.dismiss(); go() }, 330) }
            }
            t.addView(d, lin(dpi(40), dpi(40)))
            t.addView(label(word, 12.5f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(6) })
            tools.addView(t, lin(0, WRAP, 1f).apply { if (tools.childCount > 0) leftMargin = dpi(8) })
            doodles += d
        }
        tile("Updates", Doodle(this, "M26,14 L58,14 L74,30 L74,86 L26,86 Z M58,14 L58,30 L74,30 M36,48 L62,48 M36,60 L62,60 M36,72 L52,72",
            accent = "M86,4 L86,20 M78,12 L94,12 M82,8 L90,16 M90,8 L82,16")) { checkUpdates() }
        tile("Back up", Doodle(this, "M12,28 L88,28 L88,78 L12,78 Z M12,28 L50,58 L88,28 M12,78 L40,54 M88,78 L60,54",
            seal = floatArrayOf(50f, 58f, 11f))) { backupSheet() }
        tile("Tour", Doodle(this, "M10,24 L36,15 L64,25 L90,16 L90,76 L64,85 L36,75 L10,84 Z M36,15 L36,75 M64,25 L64,85",
            accent = "M18,70 C28,62 30,48 44,50 C58,52 56,38 70,38", dashed = true, mark = "M70,30 L82,42 M82,30 L70,42")) { tour() }
        tile("My name", Doodle(this, "M60,12 L84,36 L52,66 L36,70 L40,54 Z M52,66 L63,45 M40,54 L63,45",
            accent = "M10,86 C18,72 24,94 32,82 C38,72 44,92 52,84 C58,78 62,86 66,86 L90,86", mark = "O63,45,3")) { askName(false) }
        box.addView(tools, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        stops += Stop("the little tools", "Updates checks for a new version. Back up saves your planner to a file. Tour replays the walk-through. My name changes how OWO greets you.", { listOf(tools) })
        dlg.setOnShowListener { doodles.forEachIndexed { i, d -> d.sketch(250L + i * 110L) } }
        var touring = false
        dlg.setOnDismissListener { if (touring) Tour.back() }      // closing the sheet mid-About-tour ends that tour (only that one)
        dlg.show()
        if (Tour.aboutNext) { Tour.aboutNext = false
            box.postDelayed({ touring = true
                Tour.run(this, box.parent as ScrollView, stops, onEnd = { touring = false }, root = dlg.findViewById(android.R.id.content)) }, 450) }
    }

    // ---------------------------------------------------------------- showing people around
    @Deprecated("Deprecated in Java")
    override fun onBackPressed() { if (!Tour.back()) super.onBackPressed() }

    private var welcomedNow = false
    private fun welcomeOrTip() {
        if (welcomedNow || isFinishing) return
        welcomedNow = true
        if (!Tour.welcomed(this)) { WhatsNew.mark(this); Tour.welcome(this, "OWO Planner") { tour() }; return }
        if (WhatsNew.due(this)) { whatsNewSheet(); return }
        val t = Tour.pickTip(this, tips()) ?: return
        tipSlot.addView(Tour.tipCard(this, scroll, t), FrameLayout.LayoutParams(MATCH, WRAP).apply { topMargin = dpi(14) })
    }

    private fun stNew() = Stop("add a goal",
        "Tap + to add a goal: a why, a date if you like, and small steps. On the To-do tab, + adds a to-do.", { listOf(fabView) },
        extra = "Show me how goals work" to { openTour(0) { goalTour() } })
    private fun stTabs() = Stop("your shelves",
        "To-do for quick things, Short and Long for goals, Done for finished ones, Keepsakes for rewards. A gold badge counts what's waiting.",
        { listOf(segRow) }, extra = "Show me how to-dos work" to { openTour(4) { todoTour() } })
    private fun stHow() = Stop("need a hand?",
        "Every tab has this little  ?  link at the very bottom. Tap it any time and I'll show you how that tab works.",
        { listOfNotNull(howView?.takeIf { it.isShown }) })
    private fun stName() = Stop("that's you",
        "Tap your name any time to change it.", { listOf(greet) })
    private fun stAbout() = Stop("share and  i ",
        "The paper plane shares OWO Planner with a friend. The  i  holds sounds on or off, updates, Support OWO, and this tour again.", { listOf(shareView, aboutView) },
        extra = "Show me the About page" to { Tour.aboutNext = true; about() })
    private fun stKeep() = Stop("friend keepsakes", "Friends who type your invite code earn you keepsakes: 5 friends get you the Silver Pin, 20 get you the Gold Crown plus wax seals and gold-leaf paper. Your code and how close you are live under the paper plane.", { listOf(shareView) })
    private fun tourStops() = listOf(stTabs(), stHow(), stNew(), stName(), stKeep(), stAbout())

    /** switch to a tab, then start its own tour once the page has drawn */
    private fun openTour(t: Int, go: () -> Unit) { selectTab(t); ui.postDelayed({ go() }, 550) }

    private fun miniRun(stops: List<Stop>) { scroll.smoothScrollTo(0, 0); ui.postDelayed({ Tour.run(this, scroll, stops) }, 250) }

    private fun todoTour() = miniRun(listOfNotNull(
        todoInput?.let { v -> Stop("add to-dos", "Type one and press Enter. The box stays open, so you can add the next one straight away.", { listOf(v) }) },
        firstChip?.let { v -> Stop("alarms", "Tap ⏰ to be reminded today, tomorrow or any day. It rings like an alarm clock, with Done ✓ and In 10 min on the notification.", { listOf(v) }) },
        firstTodo?.let { v -> Stop("tick or delete", "Tap a to-do to tick it off. Long-press to delete it (UNDO is on the bar). Ticked to-dos earn keepsakes too.", { listOf(v) }) }
            ?: todoInput?.let { v -> Stop("alarms and ticks", "Once you add one, tap ⏰ on it for an alarm, tap it to tick it off, or long-press to delete.", { listOf(v) }) }))

    private fun goalTour() {
        val card = cards.firstOrNull()?.root
        miniRun(listOfNotNull(
            card?.let { v -> Stop("open a goal", "Tap a goal to open it. Each ticked step fills the ring, and ticking the last step finishes the goal by itself.", { listOf(v) }) },
            Stop("step-by-step plans", "In the goal editor, pick Step-by-step plan: steps then go one at a time, ✓ if it happened or ✗ if it didn't. A ✗ ends the plan honestly, and Try again starts over.", { listOfNotNull(card ?: fabView) }),
            Stop("repeating goals", "A goal can repeat daily, weekly or monthly. Its steps reset each time and it keeps a 🔥 streak.", { listOf(fabView) })))
    }

    private fun keepTour() = miniRun(listOfNotNull(
        keepHead?.let { v -> Stop("${Keep.all.size} to collect", "Goals, steps, streaks and to-dos all earn keepsakes. They're never taken away.", { listOfNotNull(v, keepBar) }) },
        keepTile?.let { v -> Stop("how to earn one", "Tap any keepsake to see how it's earned and how close you are.", { listOf(v) }) },
        Stop("fair play", "A goal counts only if finished at least an hour after you planned it, and a step or to-do at least a minute after you added it. No speedruns. 😉", { listOfNotNull(keepHead) })))
    private fun tour() { scroll.smoothScrollTo(0, 0); Tour.run(this, scroll, tourStops()) }

    private fun has(pkg: String) = try { packageManager.getPackageInfo(pkg, 0); true } catch (e: Exception) { false }
    private val site = "https://starscientist7.github.io/owo/"
    /** OWO recommends his siblings, but only the apps this phone doesn't already have */
    private fun promos() = listOf(
        Triple("com.owo.tik", "promo_tik", "My friend OWO TIK saves videos, songs and pictures from a link in almost any app, in the best quality, and shows the data cost first."),
        Triple("com.owo.buzz", "promo_buzz", "OWO Buzz is an alarm that only vibrates: wake up for that early goal without waking the whole room."),
        Triple("com.owo.volt", "promo_volt", "OWO Volt guards your battery and tells you the moment the power goes off."),
        Triple("com.owo.sentinel", "promo_sentinel", "If a thief swaps your SIM, OWO Sentinel quietly texts you where your phone is."),
    ).filter { !has(it.first) }.map { (_, id, text) -> Tip(id, text, link = "Get it free →" to site) }

    /** two Planner tips, then one OWO sibling, and so on */
    private fun tips(): List<Tip> {
        val t = listOfNotNull(
            if (Love.friends(this) >= 20) null else Tip("keepsakes", "Bring 5 friends with your invite code and you get the Silver Pin. Bring 20 for the Gold Crown and wax seals and gold-leaf paper. Bragging rights included.", stKeep()),
            Tip("repeat", "Make a goal repeat daily, weekly or monthly: its steps reset each time and it keeps a 🔥 streak.", stNew()),
            Tip("keeps", "There are ${Keep.all.size} keepsakes to collect. Tap a locked one in Keepsakes to see how close you are.", stTabs()),
            Tip("name", "Tap your name at the top to change what I call you.", stName()),
            Tip("undo", "Deleted or completed something by mistake? Tap UNDO on the bar at the bottom."),
            Tip("howto", "Every tab has a little  ?  link at the very bottom. Tap it and OWO shows you how that tab works.", stHow()),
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
    /** "Tell OWO what you think": anonymous, straight to STAR's inbox (kept and sent later when offline) */
    private fun feedbackCard(box: LinearLayout, dlg: android.app.Dialog) {
        box.addView(label("Tell OWO what you think", 22f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        fun field(h: String, lines: Int) = android.widget.EditText(this).apply {
            hint = h; setHintTextColor(alpha(Pal.muted, 0.85f)); setTextColor(Pal.ink); textSize = 15f; typeface = Fonts.sans
            background = shape(alpha(Pal.ink, 0.06f), dp(16f), dpi(1), alpha(Pal.ink, 0.14f))
            setPadding(dpi(14), dpi(12), dpi(14), dpi(12)); gravity = Gravity.TOP or Gravity.START
            if (lines == 1) isSingleLine = true else minLines = lines
            filters = arrayOf(android.text.InputFilter.LengthFilter(if (lines == 1) 120 else 1000))
        }
        val msg = field("An idea, a bug, a kind word…", 3)
        val reach = field("How can STAR reach you? (optional)", 1)
        box.addView(msg, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(reach, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        val note = label("Anonymous, unless you add a way to reach you.", 12.5f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER }
        var busy = false
        box.addView(pillButton("Send to OWO", true) {
            val m = msg.text.toString().trim()
            if (m.length < 2) { msg.requestFocus(); note.text = "Write a few words first." }
            else if (!busy) {
                busy = true; note.text = "Sending…"
                Love.feedback(this, m, reach.text.toString()) { ok ->
                    busy = false; dlg.dismiss(); owo.react("done")
                    owoSay(if (ok) "thank you! STAR will read this ♥" else "got it! it's saved and will reach STAR soon ♥", true)
                }
            }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(note, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        box.addView(label("Prefer email? starscientist.contact@gmail.com", 12.5f, Pal.muted, Fonts.sans).apply {
            gravity = Gravity.CENTER; setPadding(0, dpi(6), 0, dpi(6)); paintFlags = paintFlags or android.graphics.Paint.UNDERLINE_TEXT_FLAG
            setOnClickListener {
                val mail = "starscientist.contact@gmail.com"
                try { startActivity(android.content.Intent(android.content.Intent.ACTION_SENDTO,
                    android.net.Uri.parse("mailto:$mail?subject=" + android.net.Uri.encode("OWO Planner feedback")))) }
                catch (_: Exception) {
                    getSystemService(android.content.ClipboardManager::class.java).setPrimaryClip(android.content.ClipData.newPlainText("email", mail))
                    note.text = "No email app here, so the address is copied ✓"
                }
            }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(2) })
        box.addView(android.view.View(this).apply { setBackgroundColor(alpha(Pal.ink, 0.12f)) }, lin(MATCH, dpi(1)).apply { topMargin = dpi(20); bottomMargin = dpi(18) })
    }

    private val REQ_BACKUP = 4401
    private val REQ_RESTORE = 4402
    // ---- back up & restore (a .owo file the user keeps wherever they like) ----
    private fun backupSheet() {
        val (dlg, box) = openSheet()
        box.addView(label("Back up & restore", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("One small file with " + Backup.WHAT + ". Keep it somewhere safe (Downloads, Google Drive…) and restore it on a new phone.",
            14f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(pillButton("Back up now", true) { dlg.dismiss()
            try { startActivityForResult(android.content.Intent(android.content.Intent.ACTION_CREATE_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .setType("application/octet-stream").putExtra(android.content.Intent.EXTRA_TITLE, Backup.fileName()), REQ_BACKUP) }
            catch (_: Exception) { toastIt("This phone has no file picker") } }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(pillButton("Restore from a file", false) { dlg.dismiss()
            try { startActivityForResult(android.content.Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).addCategory(android.content.Intent.CATEGORY_OPENABLE)
                .setType("*/*"), REQ_RESTORE) }
            catch (_: Exception) { toastIt("This phone has no file picker") } }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        dlg.show()
    }

    private fun toastIt(t: String) = android.widget.Toast.makeText(this, t, android.widget.Toast.LENGTH_LONG).show()

    @Deprecated("simple and enough here")
    override fun onActivityResult(req: Int, res: Int, data: android.content.Intent?) {
        super.onActivityResult(req, res, data)
        val uri = data?.data
        if (res != RESULT_OK || uri == null || (req != REQ_BACKUP && req != REQ_RESTORE)) return
        if (req == REQ_BACKUP) {
            val ok = try { contentResolver.openOutputStream(uri, "wt")!!.use { it.write(Backup.export(this).toByteArray()) }; true } catch (_: Exception) { false }
            toastIt(if (ok) "Backed up ✓ Keep that file safe." else "Couldn't save there. Try another place?")
            if (ok) owo.react("done")
            return
        }
        val text = try { contentResolver.openInputStream(uri)!!.use { s -> s.readBytes().takeIf { it.size < 2_000_000 }?.toString(Charsets.UTF_8) } } catch (_: Exception) { null }
        if (text == null) { toastIt("Couldn't read that file."); return }
        val (dlg, box) = openSheet()
        box.addView(label("Back up & restore", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("This replaces " + Backup.WHAT + " on this phone with what's in the backup.", 14f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(pillButton("Restore it", true) { dlg.dismiss()
            val err = try { Backup.restore(this, text) } catch (_: Exception) { "Something in that backup didn't fit." }
            if (err != null) toastIt(err) else { toastIt("Restored ✓ Welcome back!"); recreate() } }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(pillButton("Cancel", false) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        dlg.show()
    }

    /** once after an update: what changed, in a short list */
    private fun whatsNewSheet() {
        val (dlg, box) = openSheet()
        box.addView(label("What's new ✨", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("You're on ${Updater.current(this)}. Here's what OWO has been up to:", 13.5f, Pal.muted, Fonts.sans), lin(MATCH, WRAP).apply { topMargin = dpi(6) })
        for ((t, l) in WhatsNew.ITEMS) {
            box.addView(label(t, 15.5f, Pal.clay, Fonts.sans).apply { paint.isFakeBoldText = true }, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
            box.addView(label(l, 14f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(2) })
        }
        box.addView(pillButton("Got it, OWO", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(22) })
        dlg.show(); owo.react("done")
    }

    /** a reply from STAR to this phone's feedback (shown once) */
    /** the app crashed last time: say sorry once, and offer to tell STAR what happened */
    /** Share: send the app itself (offline, no data for the friend) or just a link */
    private var wasWelcomed = false     // true from the second launch on: never ask for a code on top of the welcome

    private fun shareSheet() {
        Tour.used(this, "keepsakes")
        val (dlg, box) = openSheet()
        box.addView(label("Share OWO Planner", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        Love.myCode(this)?.let { code ->
            val n = Love.brought(this)
            box.addView(label(if (n > 0) "Your invite code: $code · you've brought $n friend${if (n == 1) "" else "s"} 🏆" else "Your invite code: $code. Friends type it once and you get the credit 🏆",
                14f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        }
        box.addView(android.widget.LinearLayout(this).apply { gravity = Gravity.CENTER
            for ((t, art, need) in listOf(Triple("Silver Pin", R.drawable.keepsake_pin, 5), Triple("Gold Crown", R.drawable.keepsake_crown, 20))) { val got = Love.friends(this@MainActivity) >= need
                addView(android.widget.ImageView(this@MainActivity).apply { setImageResource(art); alpha = if (got) 1f else 0.35f; if (!got) colorFilter = android.graphics.ColorMatrixColorFilter(android.graphics.ColorMatrix().apply { setSaturation(0f) }) }, android.widget.LinearLayout.LayoutParams(dpi(30), dpi(30)).apply { marginStart = dpi(8) })
                addView(label(t, 14f, Pal.ink, Fonts.sans).apply { alpha = if (got) 1f else 0.35f; setPadding(dpi(6), 0, dpi(8), 0) }) }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(label(Love.ladderLine(this), 13.5f, Pal.clay, Fonts.sans).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(6) })
        if (Love.canThankFriend(this)) box.addView(label("Got a friend's code? Type it here ›", 14.5f, Pal.clay, Fonts.sans).apply { setPadding(0, dpi(12), 0, dpi(2)); setOnClickListener { dlg.dismiss(); inviteAskSheet() } }, lin(MATCH, WRAP))
        box.addView(pillButton("Send the app itself", true) { dlg.dismiss(); if (!ShareApp.sendApk(this)) ShareApp.send(this) }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(label(ShareApp.offlineLine(this), 14f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(label("Send a link instead", 15f, Pal.ink, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(16), 0, dpi(6)); setOnClickListener { dlg.dismiss(); ShareApp.send(this@MainActivity) } }, lin(MATCH, WRAP))
        box.addView(label("Not now", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    /** asked once, on a new install's second launch: who sent you OWO? (credits the friend's code) */
    /** the tiny "why" before counts go off, in Planner's own sheet style */
    private fun countsOffSheet(off: () -> Unit) {
        val (dlg, box) = openSheet()
        box.addView(label("Before you switch off…", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(Love.WHY, 15f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(pillButton("Keep sharing ♥", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        box.addView(label("Switch off", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss(); off() } }, lin(MATCH, WRAP))
        dlg.show()
    }
    /** Play build: no alarm-clock right, so ask once for "Alarms & reminders" (without it a to-do can ring a few minutes late) */
    private fun onTimeDue(): Boolean = Build.VERSION.SDK_INT >= 31 &&
        !getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms() &&
        !getSharedPreferences("ui", MODE_PRIVATE).getBoolean("onTimeAsked", false)

    private fun onTimeSheet() {
        getSharedPreferences("ui", MODE_PRIVATE).edit().putBoolean("onTimeAsked", true).apply()
        val (dlg, box) = openSheet()
        box.addView(label("Ring right on time? ⏰", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        box.addView(label("Your phone lets OWO ring to-dos to the minute only if you say so. Tap below, then switch on " +
            "\"Allow setting alarms and reminders\". Without it, a reminder can arrive a few minutes late. OWO hates being late.",
            15f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(pillButton("Allow on-time alarms", true) {
            dlg.dismiss()
            val pkg = android.net.Uri.parse("package:$packageName")
            try { startActivity(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg)) }
            catch (_: Exception) { startActivity(android.content.Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, pkg)) }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        box.addView(label("A few minutes late is fine", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    private fun inviteAskSheet() {
        Love.askedInvite(this)
        val (dlg, box) = openSheet()
        box.addView(label("Did a friend send you OWO?", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("Type their invite code. They get a trophy, you get OWO's eternal gratitude.", 15f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        val code = android.widget.EditText(this).apply {
            hint = "Their code, like K7F2X"; setHintTextColor(alpha(Pal.muted, 0.85f)); setTextColor(Pal.ink); textSize = 17f; typeface = Fonts.sans
            background = shape(alpha(Pal.ink, 0.06f), dp(16f), dpi(1), alpha(Pal.ink, 0.14f)); setPadding(dpi(14), dpi(12), dpi(14), dpi(12))
            isSingleLine = true; inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS or android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            filters = arrayOf(android.text.InputFilter.LengthFilter(8), android.text.InputFilter.AllCaps()); letterSpacing = 0.12f
        }
        box.addView(code, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        val why = label("", 13.5f, Pal.muted, Fonts.sans).apply { visibility = View.GONE }
        box.addView(why, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        var busy = false
        box.addView(pillButton("Thank my friend", true) {
            if (busy) return@pillButton
            busy = true; why.visibility = View.GONE
            Love.redeem(this, code.text.toString()) { r ->
                busy = false
                if (r == null) { dlg.dismiss(); android.widget.Toast.makeText(this, "Done! Your friend just got a trophy 🏆", android.widget.Toast.LENGTH_LONG).show() }
                else { why.text = r; why.visibility = View.VISIBLE }
            }
        }, lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        box.addView(label("No, I found it myself", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    /** a finished goal, as a picture for socials (offered after "How did it go?") */
    private fun bragSheet(g: Goal) {
        Brag.offered(this)
        val days = maxOf(1, Math.ceil((g.doneAt - g.created) / 86_400_000.0).toInt())
        var hide = false
        fun card() = Brag.goal(this, g.title, days, g.steps.size, g.long, hide)
        val (dlg, box) = openSheet()
        box.addView(label("Show it off? ✨", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        box.addView(label("A card for your socials. Your friends see the win, OWO gets a tiny ad. Everyone wins.", 14.5f, Pal.muted, Fonts.sans)
            .apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP).apply { topMargin = dpi(8) })
        var bmp = card()
        val pic = android.widget.ImageView(this).apply {
            setImageBitmap(bmp); adjustViewBounds = true; scaleType = android.widget.ImageView.ScaleType.FIT_CENTER
            clipToOutline = true; outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(v: View, o: android.graphics.Outline) { o.setRoundRect(0, 0, v.width, v.height, dp(14f)) }
            }
        }
        box.addView(pic, lin(dpi(270), dpi(270)).apply { topMargin = dpi(16); gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(pillButton("Share it", true) { dlg.dismiss(); Brag.share(this, bmp) }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        val hideBtn = label("Hide the goal's name", 15f, Pal.ink, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(4)) }
        hideBtn.setOnClickListener { hide = !hide; bmp = card(); pic.setImageBitmap(bmp); hideBtn.text = if (hide) "Show the goal's name" else "Hide the goal's name" }
        box.addView(hideBtn, lin(MATCH, WRAP))
        box.addView(label("Not now", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(10), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    /** a friend used this phone's code: celebrate once, nudge another share */
    private fun cheerSheet() {
        val n = Love.brought(this)
        val (dlg, box) = openSheet()
        box.addView(label("You brought a friend! 🏆", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(if (n == 1) "Someone joined OWO with your invite code. OWO is proud of you." else "$n friends have joined OWO with your code. OWO is considering naming a sandwich after you.",
            16f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(pillButton("Send it to one more", true) { dlg.dismiss(); shareSheet() }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(label("Nice", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    /** a keepsake reached (5 friends = Silver Pin, 20 = Gold Crown): shown once, a proper moment */
    private fun keepsakeSheet(tier: Int) {
        val n = Love.friends(this)
        val (dlg, box) = openSheet()
        if (tier >= 20 && !Perk.on) dlg.setOnDismissListener { if (!isFinishing) recreate() }   // put the gold leaf on
        box.addView(android.widget.ImageView(this).apply { setImageResource(if (tier >= 20) R.drawable.keepsake_crown else R.drawable.keepsake_pin); scaleX = .5f; scaleY = .5f; alpha = 0f; animate().scaleX(1f).scaleY(1f).alpha(1f).setStartDelay(150).setDuration(650).setInterpolator(android.view.animation.OvershootInterpolator(2.2f)).start() }, lin(dpi(150), dpi(150)).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(Love.keepsakeTitle(tier), 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(Love.keepsakeLine(tier, n) + (if (tier >= 20) "\n\nPerk unlocked: gold-leaf paper, and every finished goal now gets your own wax seal. Very official. Very you." else ""),
            16f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) }, lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(pillButton("Show it off", true) { dlg.dismiss(); if (!Brag.shareKeepsake(this, tier)) shareSheet() }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(label("Wear it proudly", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    private fun crashSheet() {
        val (dlg, box) = openSheet()
        box.addView(label("Oops, OWO tripped 🙈", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("OWO tripped over a cable and the app closed. Sorry! A short note about what broke (nothing personal) is on its way to STAR, so the fix comes in the next update.", 16f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        box.addView(label("Remember what you tapped just before? Telling STAR gets it fixed twice as fast. (Fixing speed not scientifically measured.)", 14f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(pillButton("Tell STAR what happened", true) { dlg.dismiss(); supportSheet() }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        box.addView(label("Not now", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.show()
    }

    private fun replySheet(r: Love.Reply) {
        val (dlg, box) = openSheet()
        dlg.setOnDismissListener { Love.replyRead(this, r.id) }      // counted as read only once it was on screen
        box.addView(label("STAR replied ♥", 26f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        if (r.quote.isNotBlank()) box.addView(label("You wrote: “${r.quote}”", 13.5f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(12) })
        box.addView(label(r.message, 16.5f, Pal.ink, Fonts.sans).apply { setLineSpacing(0f, 1.3f); setTextIsSelectable(true) },
            lin(MATCH, WRAP).apply { topMargin = dpi(14) })
        box.addView(pillButton("Thanks, OWO", true) { dlg.dismiss() }, lin(MATCH, WRAP).apply { topMargin = dpi(20) })
        dlg.show(); owo.react("done")
    }

    /** right after a happy moment: a tip (or, where tipping can't work, a friend share). Once a month at most. */
    private fun tipSheet() {
        val (dlg, box) = openSheet()
        val tip = TipJar.canTip(this)
        box.addView(label("OWO did good today? ✨", 26f, Pal.ink, Fonts.serif).apply { gravity = Gravity.CENTER }, lin(MATCH, WRAP))
        box.addView(label(TipJar.line(this), 14.5f, Pal.muted, Fonts.sans).apply { setLineSpacing(0f, 1.25f) }, lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        val go: () -> Unit = if (tip) ({ supportSheet() }) else ({ shareSheet() })
        box.addView(pillButton(if (tip) "Tip STAR ☕" else "Tell a friend", true) { TipJar.answered(this, true); dlg.dismiss(); go() }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
        box.addView(label("Maybe later", 15f, Pal.muted, Fonts.sans).apply { gravity = Gravity.CENTER; setPadding(0, dpi(14), 0, dpi(6)); setOnClickListener { TipJar.answered(this@MainActivity, false); dlg.dismiss() } }, lin(MATCH, WRAP))
        dlg.setOnCancelListener { TipJar.answered(this, false) }
        dlg.show()
    }

    private fun supportSheet() {
        val (dlg, box) = openSheet()
        feedbackCard(box, dlg)
        box.addView(label("♥", 30f, Pal.clay, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label("Support OWO", 30f, Pal.ink, Fonts.serif), lin(WRAP, WRAP).apply { gravity = Gravity.CENTER_HORIZONTAL })
        box.addView(label(Support.NOTE, 15f, alpha(Pal.ink, 0.8f), Fonts.sans).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.3f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(10) })
        box.addView(label(Support.SOON, 14.5f, alpha(Pal.ink, 0.8f), Fonts.sans).apply { gravity = Gravity.CENTER; setLineSpacing(0f, 1.25f) },
            lin(MATCH, WRAP).apply { topMargin = dpi(16) })
        box.addView(pillButton("Tell a friend", true) { dlg.dismiss(); shareSheet() }, lin(MATCH, WRAP).apply { topMargin = dpi(18) })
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
