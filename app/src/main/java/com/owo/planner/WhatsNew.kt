package com.owo.planner

import android.content.Context
import android.content.pm.ApplicationInfo

/** Shown once after an update (never on a fresh install, where the welcome and tour do the job). */
object WhatsNew {
    /** the release these notes belong to: update both with every release.
     *  STAR's rule: at most 5 items and at most 2 jokes (share line + one more); the rest short and plain. */
    const val FOR = "2.1"
    val ITEMS = listOf(
        "To-dos" to "Quick tasks with alarms that ring like the real thing. No more \"I'll remember it later\" (you won't).",
        "Plans with steps" to "Break a goal into steps. It finishes itself when you tick the last one, and asks how it went.",
        "Show it off" to "Finish a goal and OWO makes you a card for your socials.",
        "Widgets" to "To-dos, your next goal and your streak on the home screen.",
        "Send the app itself" to "The paper plane now sends the whole app to the friend who keeps saying \"I'll start on Monday\". Your invite code rides along, and OWO tells you when a friend joins.")

    private fun p(c: Context) = c.getSharedPreferences("whatsnew", Context.MODE_PRIVATE)
    private fun ver(c: Context) = (c.packageManager.getPackageInfo(c.packageName, 0).versionName ?: "").removeSuffix("-test")
    /** fresh install: these notes are old news */
    fun mark(c: Context) { p(c).edit().putString("seen", ver(c)).apply() }
    /** true once per new version, if there are notes for it (test copies always have them) */
    fun due(c: Context): Boolean {
        val v = ver(c)
        if (p(c).getString("seen", null) == v) return false
        mark(c)
        val debug = c.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        return (ITEMS.isNotEmpty() && (v == FOR || debug)).also { if (it) shownNow = true }
    }
    /** What's new was shown in this run: other nudges (tips) wait for another day */
    @Volatile var shownNow = false
}
