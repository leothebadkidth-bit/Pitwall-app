package com.pitwall.overlay

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.view.*
import android.widget.*
import kotlin.math.abs
import kotlin.math.sin

/** กล่องวิทยุทีมที่เด้งขึ้นตอนวิศวกรพูด การแตะจะทะลุลงไปที่เกม */
class RadioBox(private val ctx: Context, private val wm: WindowManager, team: String, driver: String, color: Int) {
    private val d = ctx.resources.displayMetrics.density
    private fun dp(v: Int) = (v * d).toInt()

    private val wave = WaveView(ctx, color)
    private val driverName = driver
    private val who = TextView(ctx)
    private val msg = TextView(ctx).apply { textSize = 14f; setTextColor(Color.WHITE); setPadding(0, dp(6), 0, 0) }
    val view = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(14), dp(10), dp(14), dp(12))
        background = GradientDrawable().apply {
            setColor(Color.parseColor("#0D0E12")); cornerRadius = 10 * d; setStroke(dp(2), color)
        }
        addView(TextView(ctx).apply {
            text = team; textSize = 11f; setTextColor(color); setTypeface(null, Typeface.BOLD)
        })
        val row = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL }
        row.addView(who.apply {
            text = driver; textSize = 20f; setTextColor(Color.WHITE); setTypeface(null, Typeface.BOLD)
        })
        row.addView(wave, LinearLayout.LayoutParams(0, dp(28), 1f).apply { leftMargin = dp(12) })
        addView(row)
        addView(msg)
        visibility = View.GONE
    }

    init {
        val params = WindowManager.LayoutParams(
            dp(250), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(16); y = dp(72)
            // Android 12+ บล็อกการแตะทะลุ ถ้าหน้าต่างทึบเกิน 0.8
            alpha = 0.79f
        }
        wm.addView(view, params)
    }

    fun show(text: String, speaker: String? = null) { who.text = speaker ?: driverName; who.textSize = if (speaker == null) 20f else 14f; msg.text = text; view.visibility = View.VISIBLE; wave.start() }
    fun hide() { view.visibility = View.GONE; wave.stop() }
    fun remove() { wave.stop(); wm.removeView(view) }

    private class WaveView(ctx: Context, color: Int) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color; strokeCap = Paint.Cap.ROUND }
        private var running = false
        fun start() { running = true; invalidate() }
        fun stop() { running = false }
        override fun onDraw(c: Canvas) {
            val n = 18
            val gap = width / n.toFloat()
            paint.strokeWidth = gap * 0.5f
            val t = System.currentTimeMillis() % 100000 / 110.0
            for (i in 0 until n) {
                val a = abs(sin(t + i * 0.9) * sin(t * 0.37 + i * 1.7))
                val h = (0.12 + 0.75 * a).toFloat() * height / 2
                val x = gap * (i + 0.5f)
                c.drawLine(x, height / 2f - h, x, height / 2f + h, paint)
            }
            if (running) postInvalidateDelayed(50)
        }
    }
}
