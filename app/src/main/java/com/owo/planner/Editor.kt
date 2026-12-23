package com.owo.planner

import android.animation.ObjectAnimator
import android.app.DatePickerDialog
import android.app.Dialog
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.Window
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.widget.*
import java.time.LocalDate

/** Bottom sheet to create or edit a goal. */
class Editor(
    private val a: MainActivity,
    private val orig: Goal?,
    startLong: Boolean,
    private val onSave: (Goal) -> Unit,
) {
    private var long = orig?.long ?: startLong
    private var due = orig?.due ?: -1L
    private var repeat = orig?.repeat ?: 0
    private var times = orig?.times ?: 1
    private val timesChips by lazy { LinearLayout(a) }
    private lateinit var repeatChips: LinearLayout
    private lateinit var dateBox: LinearLayout
    private val steps = orig?.steps?.map { Step(it.text, it.done, it.counted, it.added, it.failed) }?.toMutableList() ?: mutableListOf()
    private var plan = orig?.plan ?: false
    private lateinit var planChips: LinearLayout
    private val dlg = Dialog(a)
    private lateinit var title: EditText
    private lateinit var note: EditText
    private lateinit var termShort: LinearLayout
    private lateinit var termLong: LinearLayout
    private lateinit var chips: LinearLayout
    private lateinit var dueLbl: TextView
    private lateinit var dueClear: TextView
    private lateinit var stepsBox: LinearLayout
    private lateinit var stepIn: EditText

    fun show() {
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE)
        dlg.setContentView(build())
        dlg.setCanceledOnTouchOutside(false)
        dlg.window!!.apply {
            setBackgroundDrawable(ColorDrawable(0))
            setLayout(MATCH, WRAP)
            setGravity(Gravity.BOTTOM)
        if (android.os.Build.VERSION.SDK_INT >= 35) { val t0 = (dlg.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)); val pb0 = t0.paddingBottom   // Android 15+ (edge to edge): keep the sheet clear of the nav bar and keyboard
            decorView.setOnApplyWindowInsetsListener { v, ins -> t0.setPadding(t0.paddingLeft, t0.paddingTop, t0.paddingRight, pb0 + ins.getInsets(android.view.WindowInsets.Type.navigationBars() or android.view.WindowInsets.Type.ime()).bottom); v.onApplyWindowInsets(ins) } }
            setWindowAnimations(android.R.style.Animation_InputMethod)
            setDimAmount(0.35f)
            setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                (if (orig == null) WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
                 else WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN))
        }
        dlg.show()
        if (orig == null) title.requestFocus()
    }

    private fun field(hint: String, multi: Boolean) = EditText(a).apply {
        this.hint = hint
        setHintTextColor(alpha(Pal.muted, 0.8f)); setTextColor(Pal.ink)
        textSize = 16f; typeface = Fonts.sans
        background = shape(Pal.field, a.dp(16f))
        setPadding(a.dpi(16), a.dpi(14), a.dpi(16), a.dpi(14))
        highlightColor = alpha(Pal.sage, 0.3f)
        textCursorDrawable = GradientDrawable().apply { setColor(Pal.ink); setSize(a.dpi(2), a.dpi(20)) }
        inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
            (if (multi) InputType.TYPE_TEXT_FLAG_MULTI_LINE else 0)
        if (multi) { minLines = 2; gravity = Gravity.TOP or Gravity.START }
    }

    private fun section(box: LinearLayout, t: String) =
        box.addView(a.caps(t), lin(MATCH, WRAP).apply { topMargin = a.dpi(20); bottomMargin = a.dpi(8) })

    private fun build(): View {
        val r = a.dp(28f)
        val scroll = ScrollView(a).apply {
            isVerticalScrollBarEnabled = false
            background = GradientDrawable().apply {
                setColor(Pal.card); cornerRadii = floatArrayOf(r, r, r, r, 0f, 0f, 0f, 0f)
            }
        }
        val box = LinearLayout(a).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(a.dpi(22), a.dpi(10), a.dpi(22), a.dpi(26))
        }
        scroll.addView(box)

        box.addView(View(a).apply { background = shape(Pal.line, a.dp(2f)) },
            lin(a.dpi(38), a.dpi(4)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = a.dpi(16) })

        val head = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        head.addView(a.label(if (orig == null) "New goal" else "Edit goal", 28f, Pal.ink, Fonts.serif), lin(0, WRAP, 1f))
        head.addView(a.label("Cancel", 14.5f, Pal.muted, Fonts.sansMed).apply {
            setPadding(a.dpi(10), a.dpi(8), a.dpi(4), a.dpi(8)); setOnClickListener { dlg.dismiss() }
        })
        box.addView(head)
        box.addView(a.label("Small steps, steady hands.", 15f, Pal.muted, Fonts.serifIt))

        section(box, "KIND")
        val terms = LinearLayout(a)
        termShort = termPill("Short-term", "Days to weeks", false)
        termLong = termPill("Long-term", "Months to years", true)
        terms.addView(termShort, lin(0, WRAP, 1f).apply { rightMargin = a.dpi(6) })
        terms.addView(termLong, lin(0, WRAP, 1f).apply { leftMargin = a.dpi(6) })
        box.addView(terms)

        section(box, "GOAL")
        title = field("What do you want to achieve?", false).apply {
            setText(orig?.title ?: ""); textSize = 17f; typeface = Fonts.serif
            imeOptions = EditorInfo.IME_ACTION_NEXT
        }
        box.addView(title, lin(MATCH, WRAP))

        section(box, "WHY IT MATTERS  ·  OPTIONAL")
        note = field("A line to remind future you", true).apply { setText(orig?.note ?: "") }
        box.addView(note, lin(MATCH, WRAP))

        section(box, "REPEAT")
        repeatChips = LinearLayout(a)
        box.addView(HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false; addView(repeatChips)
        }, lin(MATCH, WRAP))
        box.addView(HorizontalScrollView(a).apply { isHorizontalScrollBarEnabled = false; addView(timesChips) }, lin(MATCH, WRAP).apply { topMargin = a.dpi(6) })

        dateBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        box.addView(dateBox, lin(MATCH, WRAP))
        val dh = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        dh.addView(a.caps("TARGET DATE"), lin(0, WRAP, 1f))
        dueClear = a.label("Clear", 13f, Pal.muted, Fonts.sansMed).apply {
            setPadding(a.dpi(8), a.dpi(2), a.dpi(2), a.dpi(2)); setOnClickListener { due = -1; refreshDue() }
        }
        dh.addView(dueClear)
        dateBox.addView(dh, lin(MATCH, WRAP).apply { topMargin = a.dpi(20); bottomMargin = a.dpi(6) })
        dueLbl = a.label("", 17f, Pal.ink, Fonts.serif)
        dateBox.addView(dueLbl, lin(MATCH, WRAP).apply { bottomMargin = a.dpi(10) })
        chips = LinearLayout(a)
        dateBox.addView(HorizontalScrollView(a).apply {
            isHorizontalScrollBarEnabled = false; addView(chips)
        }, lin(MATCH, WRAP))

        section(box, "HOW THE STEPS WORK")
        planChips = LinearLayout(a)
        box.addView(planChips, lin(MATCH, WRAP))
        section(box, "STEPS")
        stepsBox = LinearLayout(a).apply { orientation = LinearLayout.VERTICAL }
        box.addView(stepsBox, lin(MATCH, WRAP))
        val addRow = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL }
        stepIn = field("Break it into a step", false).apply {
            imeOptions = EditorInfo.IME_ACTION_DONE
            setOnEditorActionListener { _, _, _ -> addStep(); true }
        }
        addRow.addView(stepIn, lin(0, WRAP, 1f))
        addRow.addView(a.label("+", 24f, Pal.onInk, Fonts.sans).apply {
            gravity = Gravity.CENTER
            background = ripple(shape(Pal.ink, a.dp(23f)), a.dp(23f))
            setOnClickListener { addStep() }
        }, lin(a.dpi(46), a.dpi(46)).apply { leftMargin = a.dpi(10) })
        box.addView(addRow, lin(MATCH, WRAP).apply { topMargin = a.dpi(4) })

        box.addView(a.label(if (orig == null) "Save goal" else "Save changes", 16f, Pal.onInk, Fonts.sansMed).apply {
            gravity = Gravity.CENTER
            setPadding(0, a.dpi(16), 0, a.dpi(16))
            background = ripple(shape(Pal.ink, a.dp(18f)), a.dp(18f))
            setOnClickListener { save() }
        }, lin(MATCH, WRAP).apply { topMargin = a.dpi(28) })

        refreshTerm(); refreshDue(); refreshSteps(); refreshRepeat(); refreshPlan()
        return scroll
    }

    private fun termPill(name: String, sub: String, isLong: Boolean) = LinearLayout(a).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(a.dpi(16), a.dpi(12), a.dpi(16), a.dpi(12))
        addView(a.label(name, 15f, Pal.ink, Fonts.sansMed))
        addView(a.label(sub, 12f, Pal.muted, Fonts.sans), lin(WRAP, WRAP).apply { topMargin = a.dpi(2) })
        setOnClickListener { long = isLong; a.haptic(this); refreshTerm(); refreshDue(); refreshRepeat() }
    }

    private fun refreshTerm() {
        for ((pill, isLong) in listOf(termShort to false, termLong to true)) {
            val on = long == isLong
            val acc = Pal.accent(isLong)
            pill.background = if (on) shape(alpha(acc, 0.14f), a.dp(16f), a.dpi(1.5f), acc)
                              else shape(Pal.field, a.dp(16f))
            (pill.getChildAt(0) as TextView).setTextColor(if (on) acc else Pal.ink)
        }
    }

    private fun refreshDue() {
        dueLbl.text = if (due < 0) "No date — that's okay" else "${Fmt.date(due)}  ·  ${Fmt.left(due).first.lowercase()}"
        dueLbl.setTextColor(if (due < 0) Pal.muted else Pal.ink)
        dueClear.visibility = if (due < 0) View.INVISIBLE else View.VISIBLE
        chips.removeAllViews()
        val now = LocalDate.now()
        val presets = if (!long)
            listOf("1 week" to now.plusWeeks(1), "2 weeks" to now.plusWeeks(2), "1 month" to now.plusMonths(1))
        else listOf("3 months" to now.plusMonths(3), "6 months" to now.plusMonths(6), "1 year" to now.plusYears(1))
        val acc = Pal.accent(long)
        for ((t, d) in presets) {
            val day = d.toEpochDay()
            chips.addView(chip(t, due == day, acc) { due = day; refreshDue() })
        }
        chips.addView(chip("Pick a date…", false, acc) { pickDate() })
    }

    private fun refreshRepeat() {
        repeatChips.removeAllViews()
        val acc = Pal.accent(long)
        Rec.names.forEachIndexed { i, n ->
            repeatChips.addView(chip(n, repeat == i, acc) { repeat = i; a.haptic(repeatChips); refreshRepeat() })
        }
        // "3 times a week": weekly goals pick how many days
        timesChips.removeAllViews()
        if (repeat == 2) for (n in 1..6) timesChips.addView(chip(if (n == 1) "Once a week" else "$n× a week", times == n, acc) { times = n; a.haptic(timesChips); refreshRepeat() })
        timesChips.visibility = if (repeat == 2) View.VISIBLE else View.GONE
        // a repeating goal has no finish line, so no target date
        dateBox.visibility = if (repeat > 0) View.GONE else View.VISIBLE
    }

    private fun refreshPlan() {
        planChips.removeAllViews()
        val acc = Pal.accent(long)
        planChips.addView(chip("Any order", !plan, acc) { plan = false; a.haptic(planChips); refreshPlan() })
        planChips.addView(chip("Step-by-step plan", plan, acc) { plan = true; a.haptic(planChips); refreshPlan() })
        (planChips.parent as? LinearLayout)?.let { box ->
            val i = box.indexOfChild(planChips)
            val hint = box.getChildAt(i + 1) as? TextView
            val text = if (plan) "One step at a time, in order. Each step is done ✓ or didn't happen ✗. A ✗ ends the plan." else
                "Tick steps in any order."
            if (hint != null && hint.tag == "planHint") hint.text = text
            else box.addView(a.label(text, 13f, Pal.muted, Fonts.sans).apply { tag = "planHint" }, i + 1, lin(MATCH, WRAP).apply { topMargin = a.dpi(6) })
        }
    }

    private fun chip(t: String, on: Boolean, acc: Int, click: () -> Unit) =
        a.label(t, 13.5f, if (on) Pal.card else Pal.ink, Fonts.sansMed).apply {
            setPadding(a.dpi(14), a.dpi(8), a.dpi(14), a.dpi(8))
            background = ripple(if (on) shape(acc, a.dp(16f)) else shape(0, a.dp(16f), a.dpi(1), Pal.line), a.dp(16f))
            setOnClickListener { click() }
            layoutParams = lin(WRAP, WRAP).apply { rightMargin = a.dpi(8) }
        }

    private fun pickDate() {
        val d = if (due >= 0) LocalDate.ofEpochDay(due) else LocalDate.now().plusDays(7)
        DatePickerDialog(a, if (Pal.dark) R.style.DateDark else R.style.DateLight, { _, y, m, day ->
            due = LocalDate.of(y, m + 1, day).toEpochDay(); refreshDue()
        }, d.year, d.monthValue - 1, d.dayOfMonth).show()
    }

    private fun addStep() {
        val t = stepIn.text.toString().trim()
        if (t.isEmpty()) return
        steps += Step(t, added = System.currentTimeMillis()); stepIn.setText(""); refreshSteps()
    }

    private fun refreshSteps() {
        stepsBox.removeAllViews()
        steps.forEachIndexed { i, s ->
            val row = LinearLayout(a).apply { gravity = Gravity.CENTER_VERTICAL; setPadding(a.dpi(4), 0, 0, 0) }
            row.addView(View(a).apply { background = shape(Pal.accent(long), a.dp(4f)) }, lin(a.dpi(7), a.dpi(7)))
            row.addView(a.label(s.text, 15f, if (s.done) Pal.muted else Pal.ink, Fonts.sans),
                lin(0, WRAP, 1f).apply { leftMargin = a.dpi(12) })
            row.addView(a.label("✕", 14f, Pal.muted, Fonts.sans).apply {
                setPadding(a.dpi(12), a.dpi(10), a.dpi(6), a.dpi(10))
                setOnClickListener { steps.removeAt(i); refreshSteps() }
            })
            stepsBox.addView(row)
        }
    }

    private fun save() {
        if (stepIn.text.isNotBlank()) addStep()
        val t = title.text.toString().trim()
        if (t.isEmpty()) {
            title.hint = "Give it a name first"
            title.setHintTextColor(Pal.clay)
            ObjectAnimator.ofFloat(title, "translationX", 0f, 18f, -16f, 12f, -8f, 4f, 0f).setDuration(420).start()
            a.haptic(title)
            return
        }
        val n = note.text.toString().trim()
        val d = if (repeat > 0) -1L else due
        val g = if (orig == null) Goal(System.currentTimeMillis(), t, n, long, d, steps)
        else orig.apply {
            title = t; note = n; long = this@Editor.long; due = d
            if (this.repeat != this@Editor.repeat || this.times != this@Editor.times) { lastDone = -1; streak = 0; prevLastDone = -1; prevStreak = 0; sess.clear() }
            this.steps.clear(); this.steps += this@Editor.steps
        }
        g.repeat = repeat
        g.times = if (repeat == 2) times else 1
        g.period = Rec.cur(repeat)
        g.plan = plan
        dlg.dismiss()
        onSave(g)
    }
}
