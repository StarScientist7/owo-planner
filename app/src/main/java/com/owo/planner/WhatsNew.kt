package com.owo.planner

import android.content.Context
import android.content.pm.ApplicationInfo

/** Shown once after an update (never on a fresh install, where the welcome and tour do the job). */
object WhatsNew {
    /** the release these notes belong to: update both with every release.
     *  STAR's rule: at most 5 items and at most 2 jokes (share line + one more); the rest short and plain. */
    const val FOR = "2.3.0"
    val ITEMS = listOf(
        "3 times a week" to "Weekly goals can now be any number of days. Pick 3, do any 3.",
        "Strength score" to "A % that grows as you keep going. One bad day won't wipe it out like a streak.",
        "History calendar" to "Open a repeating goal to see every day you showed up.",
        "Streak shield 🛡" to "Keep a streak going for 14 days and earn a shield. Miss one day, keep the streak. OWO's treat.",
        "Streak savers" to "A reminder on the last day before a streak breaks. Longer streaks get more reminders.")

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
