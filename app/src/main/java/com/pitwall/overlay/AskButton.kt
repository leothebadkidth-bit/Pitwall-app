package com.pitwall.overlay

import android.content.Context
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.util.DisplayMetrics
import android.view.*
import android.widget.TextView
import kotlin.math.abs

/** ปุ่มกลมเล็กลอยบนเกม แตะเพื่อถามวิศวกร กดค้างเพื่อถามแผน ลากเพื่อย้าย จำตำแหน่งไว้ให้ */
class AskButton(private val ctx: Context, private val wm: WindowManager, private val prefs: Prefs, private val slot: Int = 0,
    private val label: String = "ถาม", onAsk: () -> Unit, onHold: () -> Unit) {
    private val d = ctx.resources.displayMetrics.density
    private val size = (46 * d).toInt()
    private val params = WindowManager.LayoutParams(
        size, size, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply { gravity = Gravity.TOP or Gravity.START }
    private var shown = false

    val view = TextView(ctx).apply {
        text = label; textSize = 12f; setTypeface(null, Typeface.BOLD); setTextColor(Color.WHITE)
        gravity = Gravity.CENTER; includeFontPadding = false; alpha = IDLE
        contentDescription = label
        background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL; setColor(Color.parseColor("#0D0E12")); setStroke((2 * d).toInt(), prefs.color)
        }
    }

    init {
        val slop = ViewConfiguration.get(ctx).scaledTouchSlop
        var x0 = 0; var y0 = 0; var tx = 0f; var ty = 0f; var dragging = false; var held = false
        val hold = Runnable { held = true; view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS); onHold() }
        view.setOnTouchListener { v, e ->
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> { x0 = params.x; y0 = params.y; tx = e.rawX; ty = e.rawY; dragging = false; held = false; v.alpha = 1f; v.postDelayed(hold, 550) }
                MotionEvent.ACTION_MOVE -> {
                    val mx = e.rawX - tx; val my = e.rawY - ty
                    if (!dragging && (abs(mx) > slop || abs(my) > slop)) { dragging = true; v.removeCallbacks(hold) }
                    if (dragging) { moveTo(x0 + mx.toInt(), y0 + my.toInt()); wm.updateViewLayout(v, params) }
                }
                MotionEvent.ACTION_UP -> {
                    v.alpha = IDLE; v.removeCallbacks(hold)
                    if (dragging) save() else if (!held) { v.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onAsk() }
                }
                MotionEvent.ACTION_CANCEL -> { v.alpha = IDLE; v.removeCallbacks(hold); if (dragging) save() }
            }
            true
        }
    }

    private fun screen() = DisplayMetrics().also { @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(it) }

    private fun moveTo(x: Int, y: Int) {
        val m = screen()
        params.x = x.coerceIn(0, (m.widthPixels - size).coerceAtLeast(0))
        params.y = y.coerceIn(0, (m.heightPixels - size).coerceAtLeast(0))
    }

    /** เก็บเป็นสัดส่วนของจอ แยกแนวตั้งกับแนวนอน */
    private fun save() {
        val m = screen()
        prefs.setAskPos(m.widthPixels > m.heightPixels, params.x / (m.widthPixels - size).toFloat(), params.y / (m.heightPixels - size).toFloat(), slot)
    }

    /** เรียกเมื่อหมุนจอด้วย ปุ่มจะได้ไม่หลุดขอบ */
    fun place() {
        val m = screen()
        val (fx, fy) = prefs.askPos(m.widthPixels > m.heightPixels, slot)
        moveTo((fx * (m.widthPixels - size)).toInt(), (fy * (m.heightPixels - size)).toInt())
        if (shown) wm.updateViewLayout(view, params)
    }

    fun setShown(on: Boolean) {
        if (on == shown) return
        if (on) { place(); wm.addView(view, params) } else wm.removeView(view)
        shown = on
    }

    companion object { private const val IDLE = 0.7f }
}
