package com.owo.planner

// STREAK SAVERS (STAR's planner, 2026-12-23): "a user can't just lose their streaks without knowing.
// The longer the streak, the more constant the notifications."
// A repeating goal whose streak is alive but isn't done this day/week/month gets nudged on the period's last day;
// the longer the streak, the more nudges. Ticking the goal stops them. One notification for all of them.
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

object Streaks {
    private const val CH = "streak_saver"
    private const val NOTE_ID = 707070

    /** at-risk goals: streak alive, this period not done yet */
    fun atRisk(c: Context) = Store(c).also { s -> if (s.goals.map { it.rollover() }.any { it }) s.save() }.goals.filter { it.repeat > 0 && !it.done && !it.failed && it.streakNow > 0 && !it.doneNow }

    /** minutes after midnight on the danger day: more (and earlier) the longer the streak */
    private fun slots(n: Int) = when {
        n >= 30 -> listOf(12 * 60, 16 * 60, 19 * 60, 21 * 60, 22 * 60 + 30)
        n >= 7 -> listOf(15 * 60, 19 * 60, 21 * 60 + 30)
        n >= 3 -> listOf(17 * 60, 20 * 60 + 30)
        else -> listOf(19 * 60 + 30)
    }

    /** every nudge time for this goal in its current period */
    private fun times(g: Goal, today: LocalDate): List<LocalDateTime> {
        val n = g.streakNow
        val last = when (g.repeat) {
            1 -> today
            2 -> LocalDate.ofEpochDay(Rec.cur(2)).plusDays(6)                 // weeks run Monday..Sunday
            else -> today.withDayOfMonth(today.lengthOfMonth())
        }
        val out = slots(n).map { last.atStartOfDay().plusMinutes(it.toLong()) }.toMutableList()
        // a long weekly / monthly streak also gets an early warning
        if (g.repeat == 2 && n >= 4) out += last.minusDays(1).atTime(19, 0)
        if (g.repeat == 3 && n >= 3) out += last.minusDays(2).atTime(19, 0)
        return out
    }

    private fun pi(c: Context) = PendingIntent.getBroadcast(c, NOTE_ID, Intent(c, StreakReceiver::class.java).setAction("check"),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** sets the next wake-up: the next nudge, or just after midnight (a new day can put a streak at risk) */
    fun schedule(c: Context) {
        try {
            val now = LocalDateTime.now(); val today = now.toLocalDate()
            val next = atRisk(c).flatMap { times(it, today) }.filter { it.isAfter(now.plusSeconds(30)) }.minOrNull()
            val midnight = today.plusDays(1).atTime(0, 5)
            val at = listOfNotNull(next, midnight).min().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi(c))   // a few minutes late is fine
        } catch (_: Exception) {}
    }

    /** the wake-up: nudge if a slot just passed (within 20 min), then set the next one */
    fun check(c: Context) {
        val now = LocalDateTime.now(); val today = now.toLocalDate()
        val due = atRisk(c).filter { g -> times(g, today).any { !it.isAfter(now) && it.isAfter(now.minusMinutes(20)) } }
        if (due.isNotEmpty()) notify(c, due)
        schedule(c)
    }

    private val jokes = listOf("OWO is guarding the ember 🔥 but he can't do it for you.",
        "Streaks are like plants. Water it 🌱", "Future you will brag about this one.", "Tiny tick, big streak.")

    private fun notify(c: Context, due: List<Goal>) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(
            NotificationChannel(CH, "Streak savers", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "A nudge before a streak breaks" })
        val top = due.maxBy { it.streakNow }
        fun ends(g: Goal) = when (g.repeat) { 1 -> "ends at midnight"; 2 -> "ends Sunday night"; else -> "ends with the month" }
        val title = if (due.size == 1) "🔥 ${top.streakNow} ${Rec.unit[top.repeat]}${if (top.streakNow == 1) "" else "s"} in a row: don't drop it"
                    else "🔥 ${due.size} streaks need you"
        val text = if (due.size == 1) "\"${top.title}\" isn't done ${Rec.now[top.repeat]}. The streak ${ends(top)}."
                   else due.sortedByDescending { it.streakNow }.joinToString(" · ") { "${it.title.take(28)} (${it.streakNow})" }
        val open = PendingIntent.getActivity(c, 2, Intent(c, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        val joke = if (top.streakNow >= 7 && Math.random() < 0.5) "\n" + jokes.random() else ""
        nm.notify(NOTE_ID, Notification.Builder(c, CH)
            .setSmallIcon(android.R.drawable.ic_popup_reminder)
            .setContentTitle(title).setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text + joke))
            .setContentIntent(open).setAutoCancel(true).build())
    }

    /** the goal got ticked: take the nudge down */
    fun clear(c: Context) { if (atRisk(c).isEmpty()) c.getSystemService(NotificationManager::class.java).cancel(NOTE_ID) }
}

class StreakReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { try { Streaks.check(c) } catch (_: Exception) {} }
}
