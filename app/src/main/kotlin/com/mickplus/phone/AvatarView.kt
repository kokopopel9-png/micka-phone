package com.mickplus.phone

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View

/**
 * Muse personal-assistant avatar: a drawn character (teal hoodie, like Micka's
 * Muse avatar) inside a dark circle with a green ring and a "Muse" name pill.
 * This is the always-present Personal Accessibility presence — not a mic button.
 */
class AvatarView(ctx: Context) : View(ctx) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG)

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat(); val h = height.toFloat()
        val cx = w / 2f
        val r = w * 0.46f
        val cy = r + h * 0.02f

        // soft shadow
        p.color = Color.argb(90, 0, 0, 0)
        canvas.drawCircle(cx, cy + h * 0.015f, r, p)
        // dark circle backdrop
        p.color = Color.rgb(18, 24, 22)
        canvas.drawCircle(cx, cy, r, p)

        canvas.save()
        val clip = Path().apply { addCircle(cx, cy, r * 0.97f, Path.Direction.CW) }
        canvas.clipPath(clip)

        // hoodie body (teal)
        p.color = Color.rgb(23, 122, 117)
        canvas.drawRoundRect(RectF(cx - r * 0.62f, cy + r * 0.28f, cx + r * 0.62f, cy + r * 1.25f), r * 0.45f, r * 0.45f, p)
        // hoodie pocket + zipper
        p.color = Color.rgb(17, 95, 91)
        canvas.drawRoundRect(RectF(cx - r * 0.34f, cy + r * 0.78f, cx + r * 0.34f, cy + r * 1.1f), r * 0.12f, r * 0.12f, p)
        p.color = Color.rgb(190, 220, 214); p.strokeWidth = r * 0.045f; p.style = Paint.Style.STROKE
        canvas.drawLine(cx, cy + r * 0.34f, cx, cy + r * 0.82f, p)
        p.style = Paint.Style.FILL
        // drawstrings
        p.color = Color.rgb(240, 240, 235); p.strokeWidth = r * 0.05f; p.style = Paint.Style.STROKE
        canvas.drawLine(cx - r * 0.14f, cy + r * 0.36f, cx - r * 0.18f, cy + r * 0.58f, p)
        canvas.drawLine(cx + r * 0.14f, cy + r * 0.36f, cx + r * 0.18f, cy + r * 0.58f, p)
        p.style = Paint.Style.FILL

        // neck + face
        p.color = Color.rgb(238, 183, 148)
        canvas.drawRoundRect(RectF(cx - r * 0.13f, cy + r * 0.12f, cx + r * 0.13f, cy + r * 0.4f), r * 0.1f, r * 0.1f, p)
        p.color = Color.rgb(248, 205, 172)
        canvas.drawOval(RectF(cx - r * 0.42f, cy - r * 0.72f, cx + r * 0.42f, cy + r * 0.28f), p)
        // ears
        canvas.drawCircle(cx - r * 0.42f, cy - r * 0.18f, r * 0.11f, p)
        canvas.drawCircle(cx + r * 0.42f, cy - r * 0.18f, r * 0.11f, p)

        // hair (dark brown, swept fringe)
        p.color = Color.rgb(74, 48, 36)
        val hair = Path().apply {
            moveTo(cx - r * 0.46f, cy - r * 0.28f)
            cubicTo(cx - r * 0.5f, cy - r * 0.95f, cx + r * 0.5f, cy - r * 0.95f, cx + r * 0.46f, cy - r * 0.28f)
            cubicTo(cx + r * 0.3f, cy - r * 0.55f, cx + r * 0.12f, cy - r * 0.42f, cx - r * 0.02f, cy - r * 0.52f)
            cubicTo(cx - r * 0.2f, cy - r * 0.62f, cx - r * 0.34f, cy - r * 0.45f, cx - r * 0.46f, cy - r * 0.28f)
            close()
        }
        canvas.drawPath(hair, p)

        // eyes
        p.color = Color.rgb(40, 28, 22)
        canvas.drawOval(RectF(cx - r * 0.24f, cy - r * 0.28f, cx - r * 0.11f, cy - r * 0.1f), p)
        canvas.drawOval(RectF(cx + r * 0.11f, cy - r * 0.28f, cx + r * 0.24f, cy - r * 0.1f), p)
        p.color = Color.WHITE
        canvas.drawCircle(cx - r * 0.155f, cy - r * 0.22f, r * 0.035f, p)
        canvas.drawCircle(cx + r * 0.195f, cy - r * 0.22f, r * 0.035f, p)
        // brows
        p.color = Color.rgb(74, 48, 36); p.strokeWidth = r * 0.05f; p.style = Paint.Style.STROKE
        p.strokeCap = Paint.Cap.ROUND
        canvas.drawLine(cx - r * 0.26f, cy - r * 0.36f, cx - r * 0.09f, cy - r * 0.38f, p)
        canvas.drawLine(cx + r * 0.09f, cy - r * 0.38f, cx + r * 0.26f, cy - r * 0.36f, p)
        // nose + smile
        p.color = Color.rgb(214, 150, 112); p.strokeWidth = r * 0.04f
        canvas.drawLine(cx, cy - r * 0.12f, cx - r * 0.03f, cy + r * 0.0f, p)
        p.color = Color.rgb(160, 90, 70); p.strokeWidth = r * 0.05f
        canvas.drawArc(RectF(cx - r * 0.16f, cy - r * 0.06f, cx + r * 0.16f, cy + r * 0.18f), 15f, 150f, false, p)
        p.style = Paint.Style.FILL
        // cheeks
        p.color = Color.argb(70, 245, 150, 130)
        canvas.drawCircle(cx - r * 0.3f, cy - r * 0.02f, r * 0.1f, p)
        canvas.drawCircle(cx + r * 0.3f, cy - r * 0.02f, r * 0.1f, p)

        canvas.restore()

        // green ring
        p.color = Color.rgb(46, 204, 143); p.style = Paint.Style.STROKE
        p.strokeWidth = w * 0.035f
        canvas.drawCircle(cx, cy, r * 0.98f, p)
        p.style = Paint.Style.FILL

        // online dot
        p.color = Color.rgb(24, 33, 29)
        canvas.drawCircle(cx + r * 0.72f, cy + r * 0.72f, r * 0.2f, p)
        p.color = if (Prefs.online) Color.rgb(46, 204, 143) else Color.rgb(255, 193, 87)
        canvas.drawCircle(cx + r * 0.72f, cy + r * 0.72f, r * 0.14f, p)

        // "Muse" name pill overlapping bottom of circle
        val pillW = w * 0.62f; val pillH = h * 0.17f
        val pillTop = cy + r - pillH * 0.55f
        p.color = Color.argb(235, 32, 38, 36)
        canvas.drawRoundRect(RectF(cx - pillW / 2, pillTop, cx + pillW / 2, pillTop + pillH), pillH / 2, pillH / 2, p)
        p.color = Color.WHITE
        p.textAlign = Paint.Align.CENTER
        p.textSize = pillH * 0.62f
        p.typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        val fm = p.fontMetrics
        canvas.drawText("Muse", cx, pillTop + pillH / 2 - (fm.ascent + fm.descent) / 2, p)
    }
}
