package com.ukulele.chords

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.min

/** A compact, non-interactive visual guide for one picking or strumming exercise. */
class PatternGridView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val rect = RectF()
    private var pattern: PracticePattern? = null
    private var progress = 0
    private var failed = false
    private var activeSlot = -1
    private var stringNames = arrayOf("G", "C", "E", "A")

    fun setPattern(
        pattern: PracticePattern,
        progress: Int,
        failed: Boolean,
        stringNames: Array<String>
    ) {
        this.pattern = pattern
        this.progress = progress.coerceIn(0, pattern.eventCount)
        this.failed = failed
        this.stringNames = stringNames.clone()
        if (activeSlot !in pattern.symbols.indices) activeSlot = -1
        val count = pattern.symbols.mapIndexed { index, _ ->
            if (index % pattern.subdivisionsPerBeat == 0) {
                (index / pattern.subdivisionsPerBeat + 1).toString()
            } else if (pattern.subdivisionsPerBeat == 2) {
                "&"
            } else {
                "+"
            }
        }.joinToString(" ")
        contentDescription = if (pattern.kind == PracticeKind.PICKING) {
            "${pattern.title}. ${pattern.description}. Fingers: ${pattern.fingerSequence.joinToString(" ")}. " +
                "Strings: ${pattern.stringSequence.joinToString(" ")}. Count: $count"
        } else {
            "${pattern.title}. ${pattern.description}. Count: $count"
        }
        invalidate()
    }

    fun setActiveSlot(slot: Int) {
        activeSlot = slot
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val p = pattern ?: return
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 10f || h < 10f) return

        val count = p.symbols.size
        if (count == 0) return
        val horizontalPadding = w * 0.035f
        val gap = min(w * 0.018f, 10f)
        val cellW = (w - horizontalPadding * 2f - gap * (count - 1)) / count
        if (cellW <= 0f) return
        val cellH = min(h * 0.56f, cellW * 1.18f)
        val top = (h - cellH) / 2f
        val symbolSize = min(cellW * 0.46f, cellH * 0.43f)
        val smallSize = min(cellW * 0.22f, cellH * 0.19f)

        for (i in 0 until count) {
            val left = horizontalPadding + i * (cellW + gap)
            val right = left + cellW
            val eventIndex = p.eventSlots.indexOf(i)
            val done = eventIndex >= 0 && eventIndex < progress
            val current = eventIndex == progress && eventIndex >= 0 && progress < p.eventCount
            val bad = failed && current
            val rhythmActive = i == activeSlot

            rect.set(left, top, right, top + cellH)
            paint.style = Paint.Style.FILL
            paint.color = when {
                bad -> Pal.alpha(Pal.RED, 65)
                rhythmActive -> Pal.alpha(Pal.ACCENT, 100)
                done -> Pal.alpha(Pal.GREEN, 65)
                current -> Pal.alpha(Pal.ACCENT, 65)
                else -> Pal.PANEL2
            }
            canvas.drawRoundRect(rect, min(cellW * 0.15f, 14f), min(cellW * 0.15f, 14f), paint)

            paint.style = Paint.Style.STROKE
            paint.strokeWidth = if (current || bad || rhythmActive) 3f else 1.5f
            paint.color = when {
                bad -> Pal.RED
                rhythmActive -> Pal.ACCENT
                done -> Pal.GREEN
                current -> Pal.ACCENT
                else -> Pal.WOOD_EDGE
            }
            canvas.drawRoundRect(rect, min(cellW * 0.15f, 14f), min(cellW * 0.15f, 14f), paint)

            label.textSize = smallSize * 0.72f
            label.color = Pal.MUTED
            val subdivision = i % p.subdivisionsPerBeat
            val beatCount = if (subdivision == 0) {
                (i / p.subdivisionsPerBeat + 1).toString()
            } else if (p.subdivisionsPerBeat == 2) {
                "&"
            } else {
                "+"
            }
            val countMetrics = label.fontMetrics
            canvas.drawText(
                beatCount, (left + right) / 2f,
                top + cellH * 0.17f - (countMetrics.ascent + countMetrics.descent) / 2f,
                label
            )

            val symbol = p.symbols[i]
            val displaySymbol = if (p.kind == PracticeKind.PICKING && eventIndex >= 0) {
                p.fingerSequence[eventIndex]
            } else {
                symbol
            }
            text.textSize = symbolSize
            text.color = if (symbol == "·" && !rhythmActive) Pal.MUTED else Pal.TEXT
            val fm = text.fontMetrics
            val cy = top + cellH * 0.49f
            canvas.drawText(displaySymbol, (left + right) / 2f, cy - (fm.ascent + fm.descent) / 2f, text)

            if (p.kind == PracticeKind.PICKING) {
                val stringNo = if (eventIndex in p.stringSequence.indices) {
                    p.stringSequence[eventIndex]
                } else {
                    null
                }
                val stringIndex = if (stringNo == null) -1 else 4 - stringNo
                val noteName = if (stringIndex in 0..3) stringNames[stringIndex] else ""
                label.textSize = smallSize
                label.color = if (noteName.isEmpty()) Pal.MUTED else Pal.ACCENT
                val lfm = label.fontMetrics
                val stringLabel = if (stringNo == null || noteName.isEmpty()) "" else "$stringNo · $noteName"
                canvas.drawText(
                    stringLabel, (left + right) / 2f,
                    top + cellH * 0.82f - (lfm.ascent + lfm.descent) / 2f,
                    label
                )
            }
        }
    }
}
