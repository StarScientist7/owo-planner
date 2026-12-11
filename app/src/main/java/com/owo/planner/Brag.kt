package com.owo.planner

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import java.io.File

/**
 * Brag cards: a square picture (1080x1080, survives every Status crop) when something good happens.
 * Planner edition: a cream paper page, serif type, a gold ring. Every card carries the download page and this phone's invite code.
 */
object Brag {
    private const val W = 1080; private const val H = 1080
    private val PAPER = Color.rgb(0xF4, 0xEE, 0xE5); private val INK = Color.rgb(0x2B, 0x27, 0x24)
    private val MUTED = Color.rgb(0x8C, 0x82, 0x79); private val GOLD = Color.rgb(0xB8, 0x95, 0x4C)
    private val SAGE = Color.rgb(0x6B, 0x8C, 0x77); private val CLAY = Color.rgb(0xB8, 0x75, 0x5C)

    private val QUIPS = listOf("Proof that “I'll start on Monday” can actually work.", "Plot twist: it actually got done.",
        "Future me says thank you.", "Small steps. Big smug face.")

    private fun text(c: Canvas, s: String, x: Float, y: Float, size: Float, color: Int, font: android.graphics.Typeface,
                     width: Int, align: Layout.Alignment = Layout.Alignment.ALIGN_CENTER, maxLines: Int = 6, spacing: Float = 1.15f, letter: Float = 0f): Float {
        val p = TextPaint(Paint.ANTI_ALIAS_FLAG).apply { textSize = size; this.color = color; typeface = font; letterSpacing = letter }
        val l = StaticLayout.Builder.obtain(s, 0, s.length, p, width).setAlignment(align).setLineSpacing(0f, spacing)
            .setMaxLines(maxLines).setEllipsize(android.text.TextUtils.TruncateAt.END).build()
        c.save(); c.translate(x, y); l.draw(c); c.restore()
        return l.height.toFloat()
    }

    /** a finished goal: title (or "A goal" when hidden), how long it took, how many steps */
    fun goal(ctx: Context, title: String, days: Int, steps: Int, long: Boolean, hide: Boolean): Bitmap {
        Fonts.load(ctx)
        val b = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(PAPER)
        val accent = if (long) CLAY else SAGE
        val m = 110f; val tw = (W - 2 * m).toInt()
        // a thin gold double frame, like a certificate
        val frame = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; color = GOLD; strokeWidth = 4f }
        c.drawRoundRect(RectF(40f, 40f, W - 40f, H - 40f), 26f, 26f, frame)
        c.drawRoundRect(RectF(56f, 56f, W - 56f, H - 56f), 18f, 18f, Paint(frame).apply { strokeWidth = 1.5f })
        // header
        text(c, if (long) "LONG-TERM GOAL · DONE" else "GOAL · DONE", m, 104f, 34f, GOLD, Fonts.sansMed, tw, letter = 0.2f)
        // the gold ring with a tick
        val cx = W / 2f; val cy = 285f; val r = 105f
        val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 14f; color = GOLD; strokeCap = Paint.Cap.ROUND }
        c.drawCircle(cx, cy, r, ring)
        val tick = android.graphics.Path().apply { moveTo(cx - 44, cy + 3); lineTo(cx - 11, cy + 37); lineTo(cx + 49, cy - 36) }
        c.drawPath(tick, Paint(ring).apply { color = accent; strokeWidth = 17f; strokeJoin = Paint.Join.ROUND })
        // the goal
        val t = if (hide) "A goal I set for myself" else "“${title.trim()}”"
        val size = when { t.length <= 24 -> 72f; t.length <= 48 -> 60f; else -> 50f }
        var y = 432f
        y += text(c, t, m, y, size, INK, Fonts.serifIt, tw, maxLines = 3, spacing = 1.06f) + 26f
        // numbers, then the joke
        val facts = listOf(if (days <= 1) "done in a day" else "done in $days days", if (steps > 0) "$steps step${if (steps == 1) "" else "s"}" else null)
            .filterNotNull().joinToString("  ·  ")
        y += text(c, facts, m, y, 36f, MUTED, Fonts.sans, tw) + 40f
        text(c, QUIPS[((title.hashCode() % QUIPS.size) + QUIPS.size) % QUIPS.size], m + 20, y, 40f, INK, Fonts.serif, tw - 40, maxLines = 2, spacing = 1.15f)
        // footer: where to get it + this phone's invite code
        c.drawLine(m + 160, H - 196f, W - m - 160, H - 196f, Paint().apply { color = GOLD; strokeWidth = 3f })
        text(c, "Made with OWO Planner", m, H - 172f, 38f, INK, Fonts.serif, tw)
        text(c, "Free at starscientist7.github.io/owo" + (Love.myCode(ctx)?.let { "  ·  code $it" } ?: ""), m, H - 118f, 28f, MUTED, Fonts.sans, tw)
        return b
    }

    /** share the card as a picture (any app: WhatsApp, Instagram, Facebook, X...) */
    fun share(a: Activity, b: Bitmap): Boolean = try {
        val dir = File(a.cacheDir, "card").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "OWO-Planner-win.png"); f.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = android.net.Uri.parse("content://${a.packageName}.apkshare/${f.name}")
        val code = Love.myCode(a)?.let { " (my invite code: $it)" } ?: ""
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "Got it done with OWO Planner. Free, no ads: https://starscientist7.github.io/owo/#planner$code")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(f.name, uri)
        TipJar.happy(a, strong = true)
        a.startActivity(Intent.createChooser(i, "Share your win").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); true
    } catch (_: Exception) { false }

    // offered for long-term goals always, others at most every 3 days (a win shouldn't feel like an ad break)
    fun shouldOffer(c: Context, long: Boolean): Boolean {
        val p = c.getSharedPreferences("brag", Context.MODE_PRIVATE)
        return long || System.currentTimeMillis() - p.getLong("offered", 0) > 3 * 86_400_000L
    }
    fun offered(c: Context) = c.getSharedPreferences("brag", Context.MODE_PRIVATE).edit().putLong("offered", System.currentTimeMillis()).apply()

    /** keepsake brag card: Silver Pin (5 friends) or Gold Crown (20), the invite code is the way in for whoever sees it */
    private const val S = 1080
    fun keepsakeCard(ctx: Context, tier: Int): Bitmap {
        Fonts.load(ctx); val b = Bitmap.createBitmap(S, S, Bitmap.Config.ARGB_8888); val c = Canvas(b)
        c.drawColor(PAPER)
        val crown = tier >= 20; val m = 90f; val w = (S - 2 * m).toInt()
        text(c, "OWO PLANNER · KEEPSAKE", m, 70f, 32f, MUTED, Fonts.sans, w, letter = 0.25f)
        ctx.getDrawable(if (crown) R.drawable.keepsake_crown else R.drawable.keepsake_pin)?.apply { setBounds(300, 130, 780, 610); draw(c) }
        text(c, if (crown) "Gold Crown" else "Silver Pin", m, 615f, 100f, CLAY, Fonts.serif, w, maxLines = 1, spacing = 1f)
        text(c, "${maxOf(Love.friends(ctx), tier)} friends joined OWO with my code", m, 745f, 42f, INK, Fonts.sans, w)
        text(c, if (crown) "OWO royalty. Bow politely." else "Only the well-connected wear this.", m, 810f, 48f, GOLD, Fonts.serif, w, maxLines = 2)
        text(c, Love.myCode(ctx)?.let { "Get OWO free · use my code $it" } ?: "Get OWO free", m, S - 175f, 40f, INK, Fonts.serif, w)
        text(c, "starscientist7.github.io/owo", m, S - 112f, 30f, MUTED, Fonts.sans, w)
        return b
    }
    fun shareKeepsake(a: Activity, tier: Int): Boolean = try {
        val dir = File(a.cacheDir, "card").apply { mkdirs(); listFiles()?.forEach { it.delete() } }
        val f = File(dir, "OWO-Planner-keepsake.png"); f.outputStream().use { keepsakeCard(a, tier).compress(Bitmap.CompressFormat.PNG, 100, it) }
        val uri = android.net.Uri.parse("content://${a.packageName}.apkshare/${f.name}")
        val what = if (tier >= 20) "the Gold Crown 👑" else "the Silver Pin 🥈"
        val code = Love.myCode(a)?.let { " Use my code $it when OWO asks." } ?: ""
        val i = Intent(Intent.ACTION_SEND).setType("image/png").putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TEXT, "I earned $what in OWO Planner: ${maxOf(Love.friends(a), tier)} friends joined with my code. Free, no ads: https://starscientist7.github.io/owo/#planner$code")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        i.clipData = android.content.ClipData.newRawUri(f.name, uri)
        TipJar.happy(a, strong = true)
        a.startActivity(Intent.createChooser(i, "Show it off").addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)); true
    } catch (_: Exception) { false }
}
