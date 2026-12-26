package com.ukulele.chords

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Small animated lane: the chord target travels toward the finish marker as time runs out. */
class RunnerLaneView(context: Context) : View(context) {
    private val lanePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF3B4652.toInt(); strokeWidth = dp(5f) }
    private val finishPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFFFF6B6B.toInt(); strokeWidth = dp(3f) }
    private val targetPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2878D0.toInt() }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFFFFF.toInt()
        textSize = dp(18f)
        textAlign = Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF9BA8B7.toInt()
        textSize = dp(10f)
        textAlign = Paint.Align.CENTER
    }
    private var target = "C"
    private var progress = 0f
    private var combo = 0
    private var multiplier = 1

    private fun dp(value: Float): Float = value * resources.displayMetrics.density

    fun setTarget(chord: String, fraction: Double, streak: Int = combo, comboMultiplier: Int = multiplier) {
        target = chord
        progress = fraction.toFloat().coerceIn(0f, 1f)
        combo = streak
        multiplier = comboMultiplier
        contentDescription = "Target chord $target is ${(progress * 100).toInt()} percent of the way to the finish line. Streak $combo, multiplier x$multiplier."
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val left = dp(24f)
        val right = width - dp(24f)
        val centerY = height * 0.55f
        canvas.drawLine(left, centerY, right, centerY, lanePaint)
        val dangerX = left + dp(48f)
        val dangerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0x22FF6B6B }
        canvas.drawRect(left, dp(18f), dangerX, height - dp(18f), dangerPaint)
        canvas.drawLine(left, dp(8f), left, height - dp(8f), finishPaint)
        canvas.drawText("FINISH", left + dp(22f), dp(12f), labelPaint)
        val boxW = dp(66f)
        val boxH = dp(42f)
        val x = right - boxW / 2f - progress * (right - left - boxW)
        val rect = RectF(x - boxW / 2f, centerY - boxH / 2f, x + boxW / 2f, centerY + boxH / 2f)
        val glow = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = if (progress >= 0.78f) 0x44FF6B6B else 0x443D8BFD
            style = Paint.Style.FILL
        }
        canvas.drawRoundRect(RectF(rect.left - dp(5f), rect.top - dp(5f), rect.right + dp(5f), rect.bottom + dp(5f)), dp(14f), dp(14f), glow)
        targetPaint.color = if (progress >= 0.78f) 0xFFB94A55.toInt() else 0xFF2878D0.toInt()
        canvas.drawRoundRect(rect, dp(10f), dp(10f), targetPaint)
        canvas.drawText(target, x, centerY + textPaint.textSize * 0.34f, textPaint)
        labelPaint.textSize = dp(10f)
        labelPaint.color = 0xFF9BA8B7.toInt()
        canvas.drawText(if (combo >= 2) "STREAK $combo  ·  x$multiplier COMBO" else "PLAY THIS TARGET BEFORE IT REACHES FINISH", width / 2f, height - dp(2f), labelPaint)
    }
}
