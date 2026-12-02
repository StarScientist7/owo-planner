package com.owo.planner

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.SoundPool

/** Soft UI sounds. Quiet when the phone is on silent/vibrate, or when switched off in About. */
object Sound {
    private var pool: SoundPool? = null
    private val ids = HashMap<String, Int>()
    private lateinit var am: AudioManager
    private lateinit var app: Context

    fun init(c: Context) {
        if (pool != null) return
        app = c.applicationContext
        am = app.getSystemService(AudioManager::class.java)
        pool = SoundPool.Builder().setMaxStreams(4).setAudioAttributes(AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()).build()
        for ((k, r) in listOf("tick" to R.raw.tick, "untick" to R.raw.untick, "add" to R.raw.add,
                "complete" to R.raw.complete, "daily" to R.raw.daily, "keepsake" to R.raw.keepsake,
                "delete" to R.raw.delete, "undo" to R.raw.undo))
            ids[k] = pool!!.load(app, r, 1)
    }

    var on: Boolean
        get() = app.getSharedPreferences("planner", Context.MODE_PRIVATE).getBoolean("sounds", true)
        set(v) { app.getSharedPreferences("planner", Context.MODE_PRIVATE).edit().putBoolean("sounds", v).apply() }

    fun play(name: String, vol: Float = 1f) {
        if (!on || am.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        ids[name]?.let { pool?.play(it, vol, vol, 1, 0, 1f) }
    }
}
