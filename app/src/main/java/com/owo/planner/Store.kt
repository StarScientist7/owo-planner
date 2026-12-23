package com.owo.planner

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate

object Rec {
    val names = listOf("Doesn't repeat", "Daily", "Weekly", "Monthly")
    val adverb = listOf("", "daily", "weekly", "monthly")
    val unit = listOf("", "day", "week", "month")
    val now = listOf("", "today", "this week", "this month")
    fun cur(r: Int): Long {
        val d = LocalDate.now()
        return when (r) {
            1 -> d.toEpochDay()
            2 -> d.with(DayOfWeek.MONDAY).toEpochDay()
            3 -> d.year * 12L + d.monthValue - 1
            else -> -1
        }
    }
    fun prev(r: Int, p: Long) = if (r == 2) p - 7 else p - 1
}

class Step(var text: String, var done: Boolean = false, var counted: Boolean = false,
           var added: Long = 0,                 // when it was added (anti-speedrun); 0 = before this was tracked
           var failed: Boolean = false)         // step-by-step plans: this step didn't happen

class Goal(
    val id: Long,
    var title: String,
    var note: String,
    var long: Boolean,
    var due: Long,                       // LocalDate epochDay, -1 = no target date
    val steps: MutableList<Step>,
    var done: Boolean = false,
    var doneAt: Long = 0,
    val created: Long = System.currentTimeMillis(),
    var repeat: Int = 0,                 // 0 none, 1 daily, 2 weekly, 3 monthly
    var period: Long = -1,               // period the step ticks belong to
    var lastDone: Long = -1,             // last period marked done
    var streak: Int = 0,
    var prevLastDone: Long = -1,         // for "Not done yet"
    var prevStreak: Int = 0,
    var scored: Boolean = false,         // completion already counted for keepsakes
    var scoredPeriod: Long = -1,
) {
    var plan = false                     // step-by-step plan: steps in order; a failed step fails the rest and the goal
    var failed = false
    var failReason = ""
    var reflection = ""                  // "how did it go?" note after finishing or failing
    // PLANNER 10x (2026-12-23): "3 times a week", history, strength, streak shield
    var times = 1                        // weekly goals: how many days a week (1 = once)
    var stepDay = -1L                    // times > 1: steps reset every day
    val sess = mutableListOf<Long>()     // times > 1: days it was done (epochDay)
    val hist = mutableListOf<Long>()     // periods done (day / week-Monday / month ids)
    val shieldedP = mutableListOf<Long>()// periods saved by a shield
    var shields = 0                      // 0 or 1 held
    var shieldUsedDay = -1L              // one shield a month at most
    var shieldNews = false               // OWO should announce a used shield
    val multi get() = repeat == 2 && times > 1
    val todayDone get() = multi && LocalDate.now().toEpochDay() in sess
    val sessWeek get() = LocalDate.now().with(DayOfWeek.MONDAY).toEpochDay().let { m -> sess.count { it in m..m + 6 } }
    /** strength 0-100: recent periods count most, one miss doesn't wipe it (like Loop's habit score) */
    val strength: Int get() {
        if (repeat == 0) return 0
        val c = Rec.cur(repeat)
        val first = (hist + shieldedP).minOrNull() ?: return 0
        val a = when (repeat) { 1 -> 0.052; 2 -> 0.15; else -> 0.3 }
        var s = 0.0; var p = first
        while (p < c) { s = s * (1 - a) + a * (if (p in hist || p in shieldedP) 1.0 else 0.0); p = next(p) }
        if (c in hist) s = s * (1 - a) + a
        return (s * 100).toInt().coerceIn(0, 100)
    }
    private fun next(p: Long) = if (repeat == 2) p + 7 else p + 1
    private val shieldAt get() = when (repeat) { 1 -> 14; 2 -> 4; else -> 3 }
    val activeStep: Int get() = if (!plan || failed) -1 else steps.indexOfFirst { !it.done }
    val doneNow: Boolean get() = repeat > 0 && lastDone == Rec.cur(repeat)
    val streakNow: Int get() {
        if (repeat == 0) return 0
        val c = Rec.cur(repeat)
        return if (lastDone == c || lastDone == Rec.prev(repeat, c)) streak else 0
    }
    /** new day/week/month: untick the steps. true if something changed */
    fun rollover(): Boolean {
        if (repeat == 0) return false
        val c = Rec.cur(repeat)
        var changed = false
        if (multi) { val d = LocalDate.now().toEpochDay(); if (stepDay != d) { stepDay = d; steps.forEach { it.done = false; it.counted = false }; changed = true } }
        if (period == c) return changed
        // STREAK SHIELD: exactly one period missed, a shield held, none used in the last 30 days -> the streak lives
        val missed = Rec.prev(repeat, c)
        if (streak > 0 && lastDone == Rec.prev(repeat, missed) && shields > 0 && LocalDate.now().toEpochDay() - shieldUsedDay >= 30) {
            shields = 0; shieldUsedDay = LocalDate.now().toEpochDay(); lastDone = missed; shieldedP += missed; shieldNews = true
        }
        period = c; if (!multi) steps.forEach { it.done = false; it.counted = false }
        return true
    }
    fun markDone() {
        prevLastDone = lastDone; prevStreak = streak
        val c = Rec.cur(repeat)
        streak = if (lastDone == Rec.prev(repeat, c)) streak + 1 else 1
        lastDone = c
        if (c !in hist) hist += c; while (hist.size > 400) hist.removeAt(0)
        if (streak > 0 && streak % shieldAt == 0 && shields == 0) shields = 1      // a shield is earned
    }
    fun unmarkDone() { hist.remove(lastDone); lastDone = prevLastDone; streak = prevStreak }

    val progress: Float
        get() = when {
            done || doneNow || todayDone -> 1f
            steps.isEmpty() -> 0f
            else -> steps.count { it.done }.toFloat() / steps.size
        }
}

/** Goals live in files/goals.json (written atomically). */
class Store(ctx: Context) {
    private val dir = ctx.filesDir
    private val file = File(dir, "goals.json")
    val goals = mutableListOf<Goal>()

    init { load() }

    private fun load() {
        if (!file.exists()) return
        try {
            val arr = JSONArray(file.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val sa = o.optJSONArray("steps") ?: JSONArray()
                val steps = MutableList(sa.length()) {
                    val s = sa.getJSONObject(it); Step(s.getString("t"), s.optBoolean("d"), s.optBoolean("c"), s.optLong("a"), s.optBoolean("f"))
                }
                goals += Goal(
                    o.getLong("id"), o.getString("title"), o.optString("note"),
                    o.optBoolean("long"), o.optLong("due", -1), steps,
                    o.optBoolean("done"), o.optLong("doneAt"), o.optLong("created"),
                    o.optInt("repeat"), o.optLong("period", -1), o.optLong("lastDone", -1),
                    o.optInt("streak"), o.optLong("prevLastDone", -1), o.optInt("prevStreak"),
                    o.optBoolean("scored"), o.optLong("scoredPeriod", -1),
                ).apply {
                    plan = o.optBoolean("plan"); failed = o.optBoolean("failed")
                    failReason = o.optString("failReason"); reflection = o.optString("reflection")
                    times = o.optInt("times", 1).coerceIn(1, 6); stepDay = o.optLong("stepDay", -1)
                    fun longs(k: String, to: MutableList<Long>) { o.optJSONArray(k)?.let { a -> for (j in 0 until a.length()) to += a.getLong(j) } }
                    longs("sess", sess); longs("hist", hist); longs("shP", shieldedP)
                    if (hist.isEmpty() && lastDone >= 0) hist += lastDone           // goals from before history was kept
                    shields = o.optInt("shields"); shieldUsedDay = o.optLong("shDay", -1); shieldNews = o.optBoolean("shNews")
                }
            }
        } catch (e: Exception) {
            // never lose data: keep the unreadable file aside
            file.copyTo(File(dir, "goals.broken-${System.currentTimeMillis()}.json"), true)
        }
    }

    fun save() {
        val arr = JSONArray()
        for (g in goals) arr.put(JSONObject().apply {
            put("id", g.id); put("title", g.title); put("note", g.note); put("long", g.long)
            put("due", g.due); put("done", g.done); put("doneAt", g.doneAt); put("created", g.created)
            put("repeat", g.repeat); put("period", g.period); put("lastDone", g.lastDone)
            put("streak", g.streak); put("prevLastDone", g.prevLastDone); put("prevStreak", g.prevStreak)
            put("scored", g.scored); put("scoredPeriod", g.scoredPeriod)
            put("plan", g.plan); put("failed", g.failed); put("failReason", g.failReason); put("reflection", g.reflection)
            put("times", g.times); put("stepDay", g.stepDay); put("sess", JSONArray(g.sess.takeLast(120))); put("hist", JSONArray(g.hist)); put("shP", JSONArray(g.shieldedP))
            put("shields", g.shields); put("shDay", g.shieldUsedDay); put("shNews", g.shieldNews)
            put("steps", JSONArray().apply {
                g.steps.forEach { put(JSONObject().put("t", it.text).put("d", it.done).put("c", it.counted).put("a", it.added).put("f", it.failed)) }
            })
        })
        val tmp = File(dir, "goals.json.tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(file)
    }
}
