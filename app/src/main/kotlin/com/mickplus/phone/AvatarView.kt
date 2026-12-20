package com.mickplus.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import kotlin.math.sin

/**
 * Cute little creature popup button for Mick Plus.
 * Idle: gentle bob + blinking, calm smile.
 * Listening/speaking: ears perk up, eyes wide, mouth open, animated sound-wave
 * rings pulse with voice level. Returns to idle automatically when done.
 */
class AvatarView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    companion object {
        @Volatile var listening = false
        @Volatile var level = 0f // 0..1 voice level while listening
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val t = System.currentTimeMillis()
        val cx = w / 2f
        val listeningNow = listening
        // gentle idle bob; bigger bounce while listening
        val bob = if (listeningNow) sin(t / 140.0).toFloat() * h * 0.03f
                  else sin(t / 600.0).toFloat() * h * 0.015f
        val r = w * 0.34f
        val cy = h * 0.52f + bob

        // listening sound-wave rings
        if (listeningNow) {
            for (i in 0..2) {
                val phase = ((t / 700.0) + i / 3.0) % 1.0
                val rr = r * (1.15f + phase.toFloat() * 0.75f) * (1f + level * 0.25f)
                p.style = Paint.Style.STROKE
                p.strokeWidth = w * 0.03f
                p.color = Color.argb(((1 - phase) * 170).toInt(), 46, 204, 143)
                canvas.drawCircle(cx, cy, rr, p)
            }
            p.style = Paint.Style.FILL
        }

        // soft shadow
        p.color = Color.argb(70, 0, 0, 0)
        canvas.drawOval(RectF(cx - r * 0.8f, cy + r * 0.95f, cx + r * 0.8f, cy + r * 1.18f), p)

        // ears (perk up while listening)
        val earLift = if (listeningNow) r * 0.22f else 0f
        p.color = Color.rgb(38, 168, 132)
        for (side in intArrayOf(-1, 1)) {
            val ex = cx + side * r * 0.62f
            val ey = cy - r * 0.78f - earLift
            val ear = Path().apply {
                moveTo(ex - r * 0.28f, ey + r * 0.35f)
                quadraticBezierTo(ex, ey - r * 0.55f, ex + r * 0.28f, ey + r * 0.35f)
                close()
            }
            canvas.drawPath(ear, p)
            p.color = Color.rgb(255, 183, 197)
            canvas.drawCircle(ex, ey + r * 0.08f, r * 0.13f, p)
            p.color = Color.rgb(38, 168, 132)
        }

        // body: round mint blob
        p.color = Color.rgb(94, 234, 188)
        canvas.drawOval(RectF(cx - r, cy - r * 0.92f, cx + r, cy + r), p)
        // belly
        p.color = Color.rgb(220, 252, 240)
        canvas.drawOval(RectF(cx - r * 0.52f, cy + r * 0.18f, cx + r * 0.52f, cy + r * 0.92f), p)
        // tiny feet
        p.color = Color.rgb(38, 168, 132)
        canvas.drawOval(RectF(cx - r * 0.62f, cy + r * 0.82f, cx - r * 0.18f, cy + r * 1.05f), p)
        canvas.drawOval(RectF(cx + r * 0.18f, cy + r * 0.82f, cx + r * 0.62f, cy + r * 1.05f), p)
        // leaf sprout on head
        p.color = Color.rgb(46, 204, 143)
        val leaf = Path().apply {
            moveTo(cx, cy - r * 0.9f)
            quadraticBezierTo(cx + r * 0.42f, cy - r * 1.28f, cx + r * 0.5f, cy - r * 0.92f)
            quadraticBezierTo(cx + r * 0.22f, cy - r * 0.78f, cx, cy - r * 0.9f)
            close()
        }
        canvas.drawPath(leaf, p)

        // eyes: blink when idle, wide when listening
        val blink = !listeningNow && (t % 3400) < 140
        val eyeR = if (listeningNow) r * 0.17f else r * 0.145f
        for (side in intArrayOf(-1, 1)) {
            val ex = cx + side * r * 0.36f
            val ey = cy - r * 0.22f
            if (blink) {
                p.color = Color.rgb(24, 60, 48); p.style = Paint.Style.STROKE
                p.strokeWidth = r * 0.06f; p.strokeCap = Paint.Cap.ROUND
                canvas.drawLine(ex - eyeR, ey, ex + eyeR, ey, p)
                p.style = Paint.Style.FILL
            } else {
                p.color = Color.rgb(24, 60, 48)
                canvas.drawCircle(ex, ey, eyeR, p)
                p.color = Color.WHITE
                canvas.drawCircle(ex + eyeR * 0.35f, ey - eyeR * 0.35f, eyeR * 0.38f, p)
                canvas.drawCircle(ex - eyeR * 0.3f, ey + eyeR * 0.35f, eyeR * 0.18f, p)
            }
        }
        // rosy cheeks
        p.color = Color.argb(150, 255, 150, 160)
        canvas.drawCircle(cx - r * 0.62f, cy + r * 0.08f, r * 0.16f, p)
        canvas.drawCircle(cx + r * 0.62f, cy + r * 0.08f, r * 0.16f, p)
        // mouth: open "o" while listening (scales with level), smile when idle
        if (listeningNow) {
            val mr = r * (0.13f + level * 0.12f)
            p.color = Color.rgb(120, 50, 60)
            canvas.drawOval(RectF(cx - mr, cy + r * 0.08f, cx + mr, cy + r * 0.08f + mr * 1.5f), p)
            p.color = Color.rgb(255, 150, 160)
            canvas.drawOval(RectF(cx - mr * 0.6f, cy + r * 0.08f + mr * 0.8f, cx + mr * 0.6f, cy + r * 0.08f + mr * 1.45f), p)
        } else {
            p.color = Color.rgb(24, 60, 48); p.style = Paint.Style.STROKE
            p.strokeWidth = r * 0.06f; p.strokeCap = Paint.Cap.ROUND
            canvas.drawArc(RectF(cx - r * 0.18f, cy - r * 0.02f, cx + r * 0.18f, cy + r * 0.3f), 20f, 140f, false, p)
            p.style = Paint.Style.FILL
        }
        // online dot
        p.color = Color.rgb(18, 24, 22)
        canvas.drawCircle(cx + r * 0.82f, cy - r * 0.72f, r * 0.2f, p)
        p.color = if (Prefs.online) Color.rgb(46, 204, 143) else Color.rgb(255, 193, 87)
        canvas.drawCircle(cx + r * 0.82f, cy - r * 0.72f, r * 0.13f, p)

        // keep animating (idle bob/blink + listening waves)
        postInvalidateDelayed(if (listeningNow) 50 else 120)
    }
}
