package com.owo.planner

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** A quick to-do, optionally with an alarm (at = epoch ms, -1 = none). */
class Todo(val id: Long, var text: String, var at: Long = -1, var done: Boolean = false, var doneAt: Long = 0, var counted: Boolean = false)

/** To-dos live in files/todos.json (written atomically, read fresh by the alarm receiver too). */
object Todos {
    private fun file(c: Context) = File(c.filesDir, "todos.json")

    fun load(c: Context): MutableList<Todo> {
        val f = file(c)
        if (!f.exists()) return mutableListOf()
        return try {
            val a = JSONArray(f.readText())
            MutableList(a.length()) { i -> a.getJSONObject(i).let { o ->
                Todo(o.getLong("id"), o.getString("t"), o.optLong("at", -1), o.optBoolean("d"), o.optLong("da"), o.optBoolean("c")) } }
        } catch (e: Exception) {
            f.copyTo(File(c.filesDir, "todos.broken-${System.currentTimeMillis()}.json"), true); mutableListOf()
        }
    }

    fun save(c: Context, list: List<Todo>) {
        val a = JSONArray()
        list.forEach { a.put(JSONObject().put("id", it.id).put("t", it.text).put("at", it.at).put("d", it.done).put("da", it.doneAt).put("c", it.counted)) }
        val tmp = File(c.filesDir, "todos.json.tmp")
        tmp.writeText(a.toString()); tmp.renameTo(file(c))
    }

    /** a to-do was ticked: count it once for keepsakes (not if ticked within a minute of adding it) */
    fun credit(t: Todo, st: Stats): Boolean {
        val now = System.currentTimeMillis()
        if (t.counted || now - t.id < 60_000L) return false
        t.counted = true; st.inc("todos")
        if (t.at > 0 && now >= t.at) st.inc("todoAlarm")
        val day = Fmt.today.toInt()
        if (st["todoDay"] != day) { st.set("todoDay", day); st.set("todoDayN", 0) }
        st.inc("todoDayN"); st.max("todoDayBest", st["todoDayN"])
        return true
    }

    // ---------------------------------------------------------------- alarms
    private const val CH = "todo_alarm"

    private fun pi(c: Context, id: Long, action: String = "ring") = PendingIntent.getBroadcast(c, (id % Int.MAX_VALUE).toInt(),
        Intent(c, TodoReceiver::class.java).setAction(action).putExtra("id", id),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)

    /** an exact, Doze-proof alarm (shows as the next alarm in the status bar, like a clock app) */
    fun arm(c: Context, t: Todo) {
        val am = c.getSystemService(AlarmManager::class.java)
        am.cancel(pi(c, t.id))
        if (t.done || t.at <= System.currentTimeMillis()) return
        val show = PendingIntent.getActivity(c, 0, Intent(c, MainActivity::class.java).putExtra("tab", 4), PendingIntent.FLAG_IMMUTABLE)
        try { am.setAlarmClock(AlarmManager.AlarmClockInfo(t.at, show), pi(c, t.id)) }
        catch (e: SecurityException) { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, t.at, pi(c, t.id)) }   // no exact-alarm access
    }

    fun disarm(c: Context, id: Long) {
        c.getSystemService(AlarmManager::class.java).cancel(pi(c, id))
        c.getSystemService(NotificationManager::class.java).cancel((id % Int.MAX_VALUE).toInt())
    }

    fun armAll(c: Context) = load(c).forEach { arm(c, it) }

    fun ring(c: Context, t: Todo) {
        val nm = c.getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CH) == null) nm.createNotificationChannel(
            NotificationChannel(CH, "To-do alarms", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                enableVibration(true); vibrationPattern = longArrayOf(0, 600, 300, 600, 300, 600)
            })
        val open = PendingIntent.getActivity(c, 1, Intent(c, MainActivity::class.java).putExtra("tab", 4)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP), PendingIntent.FLAG_IMMUTABLE)
        nm.notify((t.id % Int.MAX_VALUE).toInt(), Notification.Builder(c, CH)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle(t.text).setContentText("OWO Planner · to-do")
            .setCategory(Notification.CATEGORY_ALARM).setContentIntent(open).setAutoCancel(true)
            .addAction(Notification.Action.Builder(null, "Done ✓", pi(c, t.id, "done")).build())
            .addAction(Notification.Action.Builder(null, "In 10 min", pi(c, t.id, "snooze")).build())
            .build())
    }
}

/** the alarm went off, or a notification button was tapped */
class TodoReceiver : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) {
        val id = i.getLongExtra("id", -1)
        val list = Todos.load(c)
        val t = list.firstOrNull { it.id == id } ?: return
        when (i.action) {
            "ring" -> if (!t.done) Todos.ring(c, t)
            "done" -> { t.done = true; t.doneAt = System.currentTimeMillis()
                        val st = Stats(c); if (Todos.credit(t, st)) st.save()      // keepsake shows next time the app is open
                        Todos.save(c, list); Todos.disarm(c, id); Widgets.refresh(c) }
            "snooze" -> { t.at = System.currentTimeMillis() + 10 * 60_000L; Todos.save(c, list); Todos.disarm(c, id); Todos.arm(c, t) }
        }
    }
}

/** alarms are forgotten when the phone restarts (or the app updates): set them again */
class TodoBoot : BroadcastReceiver() {
    override fun onReceive(c: Context, i: Intent) { Todos.armAll(c); Streaks.schedule(c) }
}
