package com.ukulele.chords

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.MotionEvent
import android.view.View
import kotlin.math.min

/**
 * Shows a progression as a grid of chord tiles (name + small diagram). A tile is outlined while it is the chord
 * to play, and turns green / red depending on how the last strum of that chord sounded. Tap a tile to jump to it.
 */
class ProgressionView(context: Context) : View(context) {
    interface Listener {
        fun onTileTapped(index: Int)
    }

    var listener: Listener? = null
    private var chords: List<Chord> = emptyList()
    private var states = IntArray(0)
    private var cur = -1
    private val painter = ChordPainter()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val text = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }
    private val rect = RectF()
    private var tx = FloatArray(0)
    private var ty = FloatArray(0)
    private var tw = 0f
    private var th = 0f
    private val noNames = arrayOf("", "", "", "")
    private val none = IntArray(4)
    private val allOk = intArrayOf(ST_OK, ST_OK, ST_OK, ST_OK)
    private val allBad = intArrayOf(ST_WRONG, ST_WRONG, ST_WRONG, ST_WRONG)

    fun setProgression(chords: List<Chord>, states: IntArray, current: Int) {
        this.chords = chords
        this.states = states.clone()
        this.cur = current
        invalidate()
    }

    private fun layoutTiles(w: Float, h: Float) {
        val n = chords.size
        tx = FloatArray(n)
        ty = FloatArray(n)
        if (n == 0) return
        var bestCols = 1
        var best = -1f
        for (cols in 1..n) {
            val rows = (n + cols - 1) / cols
            val s = min(w / cols, h / rows / 1.3f)
            if (s > best + 0.001f) {
                best = s
                bestCols = cols
            }
        }
        val cols = bestCols
        val rows = (n + cols - 1) / cols
        tw = w / cols
        th = h / rows
        for (i in 0 until n) {
            val r = i / cols
            val c = i % cols
            val inRow = if (r == rows - 1) n - r * cols else cols
            tx[i] = (cols - inRow) * tw / 2f + c * tw
            ty[i] = r * th
        }
    }

    override fun onDraw(canvas: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        if (w < 10f || h < 10f || chords.isEmpty() || states.size != chords.size) return
        layoutTiles(w, h)
        val gap = min(tw, th) * 0.05f
        for (i in chords.indices) {
            val st = states[i]
            val isCur = i == cur
            val l = tx[i] + gap
            val t = ty[i] + gap
            val r = tx[i] + tw - gap
            val b = ty[i] + th - gap
            val tileW = r - l
            val tileH = b - t
            val rad = min(tileW, tileH) * 0.12f

            rect.set(l, t, r, b)
            paint.style = Paint.Style.FILL
            paint.color = Pal.PANEL2
            canvas.drawRoundRect(rect, rad, rad, paint)
            if (st == TILE_OK || st == TILE_BAD) {
                paint.color = Pal.alpha(if (st == TILE_OK) Pal.GREEN else Pal.RED, 70)
                canvas.drawRoundRect(rect, rad, rad, paint)
            }
            if (st != TILE_PENDING || isCur) {
                paint.style = Paint.Style.STROKE
                paint.strokeWidth = min(tileW, tileH) * (if (isCur) 0.045f else 0.03f)
                paint.color = if (st == TILE_OK) Pal.GREEN else if (st == TILE_BAD) Pal.RED else Pal.ACCENT
                canvas.drawRoundRect(rect, rad, rad, paint)
            }

            // chord name
            val c = chords[i]
            val titleH = tileH * 0.24f
            var size = min(titleH * 0.95f, tileW * 0.30f)
            text.textSize = size
            while (text.measureText(c.title) > tileW * 0.72f && size > 8f) {
                size *= 0.92f
                text.textSize = size
            }
            text.color = if (st == TILE_OK) Pal.GREEN else if (st == TILE_BAD) Pal.RED else Pal.TEXT
            val fm = text.fontMetrics
            canvas.drawText(c.title, (l + r) / 2f, t + titleH * 0.55f - (fm.ascent + fm.descent) / 2f, text)

            // position in the progression
            text.textSize = titleH * 0.40f
            text.color = Pal.MUTED
            val fm2 = text.fontMetrics
            canvas.drawText((i + 1).toString(), l + tileW * 0.11f, t + titleH * 0.40f - (fm2.ascent + fm2.descent) / 2f, text)

            // small chord diagram
            canvas.save()
            canvas.translate(l + tileW * 0.08f, t + titleH)
            painter.draw(
                canvas, tileW * 0.84f, tileH - titleH - tileH * 0.04f, c.frets, c.fingers, c.baseFret, c.fretCount,
                noNames, if (st == TILE_OK) allOk else if (st == TILE_BAD) allBad else none, true
            )
            canvas.restore()
        }
    }

    private fun tileAt(x: Float, y: Float): Int {
        if (tx.size != chords.size) return -1
        for (i in chords.indices) {
            if (x >= tx[i] && x < tx[i] + tw && y >= ty[i] && y < ty[i] + th) return i
        }
        return -1
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        if (e.action == MotionEvent.ACTION_DOWN) return true
        if (e.action == MotionEvent.ACTION_UP) {
            val i = tileAt(e.x, e.y)
            if (i >= 0) listener?.onTileTapped(i)
            return true
        }
        return super.onTouchEvent(e)
    }
}
