package com.ukulele.chords

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.View
import kotlin.math.max
import kotlin.math.min

object Pal {
    val BG = 0xFF0F1318.toInt()
    val PANEL = 0xFF1A2027.toInt()
    val PANEL2 = 0xFF28313B.toInt()
    val TEXT = 0xFFEAF0F7.toInt()
    val MUTED = 0xFF8F9BAA.toInt()
    val GREEN = 0xFF2ECC71.toInt()
    val RED = 0xFFFF4D4D.toInt()
    val ACCENT = 0xFF3D8BFD.toInt()
    val WHITE = 0xFFFFFFFF.toInt()
    val DOT = 0xFFE6EDF7.toInt()
    val DOT_TEXT = 0xFF1B2430.toInt()
    val WOOD = 0xFF3A2B22.toInt()
    val WOOD_EDGE = 0xFF5B4637.toInt()
    val FRET = 0xFFB8C0CA.toInt()
    val NUT = 0xFFEDE8DA.toInt()
    val STRING = 0xFFD8D2C4.toInt()
    val INLAY = 0xFF55453A.toInt()

    fun alpha(color: Int, a: Int): Int = (color and 0x00FFFFFF) or (a shl 24)
}

/**
 * Draws one ukulele chord. Tall box: chord diagram (nut on top, strings G C E A left to right). Wide box:
 * horizontal neck (nut on the left, A string on top) like tablature. [mini] = small tile version (always vertical,
 * no labels or finger numbers). Dots turn green when that string is played correctly, red when wrong / not heard.
 */
class ChordPainter {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val fretNumberPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
    }
    private val rect = RectF()

    private fun isBad(st: Int) = st == ST_WRONG || st == ST_MISSING

    private fun drawCentered(c: Canvas, text: String, cx: Float, cy: Float, size: Float, color: Int) {
        textPaint.textSize = size
        textPaint.color = color
        val fm = textPaint.fontMetrics
        c.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private fun drawFretNumber(
        canvas: Canvas, text: String, cx: Float, cy: Float, size: Float, color: Int, highlighted: Boolean
    ) {
        fretNumberPaint.textSize = size
        fretNumberPaint.color = color
        fretNumberPaint.typeface = if (highlighted) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        val fm = fretNumberPaint.fontMetrics
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, fretNumberPaint)
    }

    fun draw(
        canvas: Canvas, w: Float, h: Float, frets: IntArray, fingers: IntArray, baseFret: Int, fretCount: Int,
        names: Array<String>, status: IntArray, mini: Boolean
    ) {
        if (w < 10f || h < 10f) return
        val fc = fretCount
        val horizontal = !mini && w > h * 1.15f
        val g: Float
        val x0: Float
        val y0: Float
        if (mini) {
            g = min(w / 5.4f, h / (fc + 1.3f))
            x0 = (w - 3f * g) / 2f
            y0 = (h - (fc + 0.85f) * g) / 2f + 0.85f * g
        } else if (!horizontal) {
            g = min(w / 5.2f, h / (fc + 2.0f))
            x0 = (w - 3f * g) / 2f
            y0 = (h - fc * g) / 2f
        } else {
            g = min(w / (fc + 2.5f), h / 4.6f)
            x0 = (w - (fc + 2.3f) * g) / 2f + 1.9f * g
            y0 = (h - 3f * g) / 2f
        }
        // string index (0..3, may be fractional) and fret coordinate t (0 = nut) -> pixel position
        fun px(si: Float, t: Float): Float = if (!horizontal) x0 + si * g else x0 + t * g
        fun py(si: Float, t: Float): Float = if (!horizontal) y0 + t * g else y0 + (3f - si) * g
        val pad = 0.45f * g
        val fcf = fc.toFloat()

        // neck
        if (!horizontal) rect.set(x0 - pad, y0, x0 + 3f * g + pad, y0 + fcf * g)
        else rect.set(x0, y0 - pad, x0 + fcf * g, y0 + 3f * g + pad)
        paint.style = Paint.Style.FILL
        paint.color = Pal.WOOD
        canvas.drawRoundRect(rect, 0.18f * g, 0.18f * g, paint)
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = max(2f, 0.04f * g)
        paint.color = Pal.WOOD_EDGE
        canvas.drawRoundRect(rect, 0.18f * g, 0.18f * g, paint)

        // frets
        paint.style = Paint.Style.STROKE
        paint.color = Pal.FRET
        paint.strokeWidth = max(2f, 0.05f * g)
        for (t in 1..fc) {
            val tf = t.toFloat()
            if (!horizontal) canvas.drawLine(x0 - pad, y0 + tf * g, x0 + 3f * g + pad, y0 + tf * g, paint)
            else canvas.drawLine(x0 + tf * g, y0 - pad, x0 + tf * g, y0 + 3f * g + pad, paint)
        }
        // nut (or a thin line + fret number when the diagram starts higher up the neck)
        if (baseFret == 1) {
            paint.color = Pal.NUT
            paint.strokeWidth = max(4f, 0.16f * g)
        }
        if (!horizontal) canvas.drawLine(x0 - pad, y0, x0 + 3f * g + pad, y0, paint)
        else canvas.drawLine(x0, y0 - pad, x0, y0 + 3f * g + pad, paint)

        // inlay dots
        paint.style = Paint.Style.FILL
        paint.color = Pal.INLAY
        for (k in 0 until fc) {
            val fretNo = baseFret + k
            val t = k + 0.5f
            if (fretNo == 3 || fretNo == 5 || fretNo == 7 || fretNo == 9) {
                canvas.drawCircle(px(1.5f, t), py(1.5f, t), 0.16f * g, paint)
            } else if (fretNo == 12) {
                canvas.drawCircle(px(0.5f, t), py(0.5f, t), 0.16f * g, paint)
                canvas.drawCircle(px(2.5f, t), py(2.5f, t), 0.16f * g, paint)
            }
        }

        // strings
        paint.style = Paint.Style.STROKE
        paint.color = Pal.STRING
        paint.strokeWidth = max(2f, 0.055f * g)
        for (s in 0 until 4) {
            val sf = s.toFloat()
            canvas.drawLine(px(sf, 0f), py(sf, 0f), px(sf, fcf), py(sf, fcf), paint)
        }

        // barre bars
        var i = 0
        while (i < 4) {
            if (frets[i] > 0) {
                var j = i
                while (j + 1 < 4 && frets[j + 1] == frets[i]) j++
                if (j > i) {
                    val t = (frets[i] - baseFret) + 0.5f
                    var anyBad = false
                    var allOk = true
                    for (s in i..j) {
                        if (isBad(status[s])) anyBad = true
                        if (status[s] != ST_OK) allOk = false
                    }
                    val col = if (anyBad) Pal.RED else if (allOk) Pal.GREEN else Pal.ACCENT
                    val r = 0.34f * g
                    val ax = px(i.toFloat(), t)
                    val ay = py(i.toFloat(), t)
                    val bx = px(j.toFloat(), t)
                    val by = py(j.toFloat(), t)
                    rect.set(min(ax, bx) - r, min(ay, by) - r, max(ax, bx) + r, max(ay, by) + r)
                    paint.style = Paint.Style.FILL
                    paint.color = Pal.alpha(col, 110)
                    canvas.drawRoundRect(rect, r, r, paint)
                }
                i = j + 1
            } else {
                i++
            }
        }

        // dots and open-string markers
        for (s in 0 until 4) {
            val sf = s.toFloat()
            val st = status[s]
            val bad = isBad(st)
            if (frets[s] > 0) {
                val t = (frets[s] - baseFret) + 0.5f
                val cx = px(sf, t)
                val cy = py(sf, t)
                paint.style = Paint.Style.FILL
                paint.color = if (st == ST_OK) Pal.GREEN else if (bad) Pal.RED else Pal.DOT
                // Feedback changes only the dot colour. Keep its radius identical in
                // neutral, correct and wrong states so strumming cannot change the diagram's
                // visible geometry.
                canvas.drawCircle(cx, cy, 0.37f * g, paint)
                if (!mini && fingers[s] > 0) {
                    drawCentered(canvas, fingers[s].toString(), cx, cy, 0.42f * g, if (st == ST_OK || bad) Pal.WHITE else Pal.DOT_TEXT)
                }
            } else {
                val cx = px(sf, -0.5f)
                val cy = py(sf, -0.5f)
                val r = 0.24f * g
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = max(2.5f, 0.07f * g)
                paint.color = if (st == ST_OK) Pal.GREEN else if (bad) Pal.RED else Pal.DOT
                canvas.drawCircle(cx, cy, r, paint)
                if (st == ST_OK || bad) {
                    paint.style = Paint.Style.FILL
                    paint.color = Pal.alpha(if (bad) Pal.RED else Pal.GREEN, 150)
                    canvas.drawCircle(cx, cy, r, paint)
                }
            }
        }

        if (!mini) {
            // string names
            val lt = if (!horizontal) fcf + 0.7f else -1.5f
            for (s in 0 until 4) {
                val sf = s.toFloat()
                drawCentered(canvas, names[s], px(sf, lt), py(sf, lt), 0.40f * g, Pal.MUTED)
            }
        }
        // Small fret numbers stay visible in both orientations. Highlight the 7th fret,
        // but keep it smaller than the old single-position marker so it fits landscape.
        if (!mini) {
            for (k in 0 until fc) {
                val fretNo = baseFret + k
                val highlighted = fretNo == 7
                val size = g * if (highlighted) 0.28f else 0.17f
                val color = if (highlighted) Pal.TEXT else Pal.MUTED
                val t = k + 0.5f
                if (horizontal) {
                    drawFretNumber(
                        canvas, fretNo.toString(), px(0f, t),
                        y0 + 3f * g + pad + 0.20f * g, size, color, highlighted
                    )
                } else {
                    drawFretNumber(
                        canvas, fretNo.toString(), x0 - pad - 0.25f * g,
                        py(0f, t), size, color, highlighted
                    )
                }
            }
        }
    }
}

/** The big neck diagram on the Chords tab. */
class FretboardView(context: Context) : View(context) {
    private val visibleFretCount = 5
    private var frets = IntArray(4)
    private var fingers = IntArray(4)
    private var baseFret = 1
    private var names = arrayOf("G", "C", "E", "A")
    private var status = IntArray(4)
    private val painter = ChordPainter()

    fun setChord(frets: IntArray, fingers: IntArray, baseFret: Int, names: Array<String>) {
        this.frets = frets.clone()
        this.fingers = fingers.clone()
        this.baseFret = baseFret
        this.names = names.clone()
        this.status = IntArray(4)
        invalidate()
    }

    /**
     * Draw the detected pitches at their possible physical string/fret positions.
     * Each detected MIDI note is assigned to at most one string. The assignment
     * prefers a compact fret span, which resolves common octave/inversion ambiguity
     * and correctly places a full barre when all four notes share one fret.
     */
    fun setDetectedNotes(notes: List<Int>, tuning: IntArray, names: Array<String>): Boolean {
        if (tuning.size != 4 || notes.isEmpty()) return false
        val uniqueNotes = notes.distinct()
        val options = Array(4) { string ->
            uniqueNotes.mapNotNull { note ->
                val fret = note - tuning[string]
                if (fret in 0..12) Pair(note, fret) else null
            }
        }
        var bestAssignment = arrayOfNulls<Pair<Int, Int>>(4)
        var bestCount = -1
        var bestSpan = Int.MAX_VALUE
        var bestTotal = Int.MAX_VALUE
        val current = arrayOfNulls<Pair<Int, Int>>(4)

        fun search(string: Int, used: MutableSet<Int>, count: Int) {
            if (string == 4) {
                val fretted = current.filterNotNull().map { it.second }.filter { it > 0 }
                val span = if (fretted.isEmpty()) 0 else fretted.maxOrNull()!! - fretted.minOrNull()!!
                val total = fretted.sum()
                if (count > bestCount ||
                    (count == bestCount && span < bestSpan) ||
                    (count == bestCount && span == bestSpan && total < bestTotal)) {
                    bestCount = count
                    bestSpan = span
                    bestTotal = total
                    bestAssignment = current.clone()
                }
                return
            }
            current[string] = null
            search(string + 1, used, count)
            for (option in options[string]) {
                if (option.first in used) continue
                current[string] = option
                used.add(option.first)
                search(string + 1, used, count + 1)
                used.remove(option.first)
            }
            current[string] = null
        }
        search(0, HashSet(), 0)
        if (bestCount < 3) return false

        val mappedFrets = IntArray(4) { bestAssignment[it]?.second ?: 0 }
        val actualFrets = mappedFrets.filter { it > 0 }
        val base = if (actualFrets.isNotEmpty() &&
            actualFrets.maxOrNull()!! - actualFrets.minOrNull()!! <= 4) {
            actualFrets.minOrNull()!!.coerceAtLeast(1)
        } else 1
        this.frets = mappedFrets
        this.fingers = IntArray(4)
        this.baseFret = base
        this.names = names.clone()
        this.status = IntArray(4)
        contentDescription = "Detected notes: " + bestAssignment.filterNotNull()
            .joinToString(", ") { Notes.withOctave(it.first) }
        invalidate()
        return true
    }

    fun setStatus(s: IntArray) {
        status = s.clone()
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        // Keep the original five-fret diagram size for every chord. Only the starting
        // fret changes for higher-position shapes; the drawing scale stays constant.
        painter.draw(
            canvas, width.toFloat(), height.toFloat(), frets, fingers,
            baseFret, visibleFretCount, names, status, false
        )
    }
}

/** Little microphone level bar. */
class MeterView(context: Context) : View(context) {
    private var level = 0f
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val rect = RectF()

    fun setLevel(l: Float) {
        level = if (l > level) l else level * 0.85f + l * 0.15f
        invalidate()
    }

    fun clear() {
        level = 0f
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        paint.style = Paint.Style.FILL
        paint.color = Pal.PANEL2
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, paint)
        val fill = w * min(1f, level)
        if (fill > h) {
            paint.color = if (level > 0.85f) 0xFFFFB020.toInt() else Pal.GREEN
            rect.set(0f, 0f, fill, h)
            canvas.drawRoundRect(rect, h / 2f, h / 2f, paint)
        }
    }
}
