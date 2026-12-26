package com.ukulele.chords

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View

/** Compact result shared by the tuner, chord recognizer and Play mode. */
data class PitchFrame(
    val midi: Int?,
    val frequencyHz: Double,
    val cents: Int,
    val rms: Double,
    val chordName: String?,
    val chordConfidence: Double,
    /** Individual detected fundamentals (MIDI notes), including octave. */
    val detectedNotes: List<Int> = emptyList()
)

/**
 * Real-time ukulele pitch/chord estimator. The tuner uses a parabolic-interpolated
 * autocorrelation peak; chord recognition uses harmonic-weighted FFT energy so it can
 * distinguish fundamentals from the strong overtones common on small string instruments.
 */
class LivePitchAnalyzer(private val sampleRate: Int, tuning: IntArray = Tunings.PRESETS[0].midi) {
    private val openStrings = tuning.clone()
    private val size = 8192
    private val fft = Fft(size)
    private val re = DoubleArray(size)
    private val im = DoubleArray(size)
    private val hann = DoubleArray(size)
    private val mag = DoubleArray(size / 2 + 1)
    private val energyPrefix = DoubleArray(size + 1)
    private val lagMin = (sampleRate / 1000.0).toInt().coerceAtLeast(2)
    private val lagMax = (sampleRate / 100.0).toInt().coerceAtMost(size / 2)

    init {
        for (i in 0 until size) hann[i] = 0.5 - 0.5 * kotlin.math.cos(2.0 * Math.PI * i / (size - 1))
    }

    fun analyze(input: FloatArray, tunerOnly: Boolean = false): PitchFrame {
        require(input.size == size)
        var mean = 0.0
        for (v in input) mean += v
        mean /= size
        var energy = 0.0
        energyPrefix[0] = 0.0
        for (i in 0 until size) {
            val centered = input[i] - mean
            val x = centered * hann[i]
            energy += centered * centered
            re[i] = x
            im[i] = 0.0
            energyPrefix[i + 1] = energyPrefix[i] + x * x
        }
        val rms = sqrt(energy / size)
        if (rms < 0.0025) return PitchFrame(null, 0.0, 0, rms, null, 0.0)

        // Autocorrelation via Wiener-Khinchin. Keep the low ukulele fundamentals in range.
        fft.transform(re, im)
        for (k in 0..size / 2) {
            val p = re[k] * re[k] + im[k] * im[k]
            re[k] = p
            im[k] = 0.0
        }
        for (k in size / 2 + 1 until size) {
            val mirror = size - k
            re[k] = re[mirror]
            im[k] = 0.0
        }
        fft.transform(re, im)
        // Compare normalized correlation, not raw amplitude, to reduce low-frequency bias.
        var bestLag = -1
        var best = 0.0
        val fromLag = max(lagMin, sampleRate / 900)
        val toLag = min(lagMax, sampleRate / 75)
        val correlations = DoubleArray(toLag + 2)
        for (lag in fromLag..toLag) {
            val e0 = energyPrefix[size - lag]
            val e1 = energyPrefix[size] - energyPrefix[lag]
            if (e0 > 1e-12 && e1 > 1e-12) correlations[lag] = re[lag] / (size * sqrt(e0 * e1))
        }
        for (lag in fromLag + 1 until toLag) {
            val value = correlations[lag]
            if (value >= correlations[lag - 1] && value >= correlations[lag + 1] && value > best) {
                best = value
                bestLag = lag
            }
        }
        // Prefer the shortest strong period: this avoids octave-down errors when a
        // bright pluck has a stronger second harmonic than its fundamental.
        if (bestLag > 0) {
            for (lag in fromLag + 1 until bestLag) {
                val localPeak = correlations[lag] >= correlations[lag - 1] &&
                    correlations[lag] >= correlations[lag + 1]
                if (localPeak && correlations[lag] >= best * 0.92) {
                    bestLag = lag
                    break
                }
            }
        }
        var frequency = 0.0
        if (bestLag > 0 && best >= 0.18) {
            val y0 = re[bestLag - 1]
            val y1 = re[bestLag]
            val y2 = re[bestLag + 1]
            val denom = y0 - 2.0 * y1 + y2
            val shift = if (abs(denom) > 1e-12) (0.5 * (y0 - y2) / denom).coerceIn(-0.5, 0.5) else 0.0
            frequency = sampleRate / (bestLag + shift)
        }

        // Recompute a conventional magnitude spectrum for chord pitch-class scoring.
        for (i in 0 until size) {
            re[i] = (input[i] - mean) * hann[i]
            im[i] = 0.0
        }
        fft.transform(re, im)
        for (k in mag.indices) mag[k] = kotlin.math.hypot(re[k], im[k])

        // In tuner mode, anchor octave/harmonic ambiguities to the four selected open
        // strings. This prevents a strong second harmonic being reported as the wrong octave.
        val anchored = if (tunerOnly && frequency > 0.0) correctToOpenString(frequency) else null
        if (anchored != null) frequency = anchored.first

        val midi = anchored?.second ?: if (frequency in 70.0..1200.0) {
            (69.0 + 12.0 * (kotlin.math.ln(frequency / 440.0) / kotlin.math.ln(2.0))).let { kotlin.math.round(it).toInt() }
        } else null
        val cents = if (midi != null) {
            kotlin.math.round(1200.0 * (kotlin.math.ln(frequency / Notes.freq(midi)) / kotlin.math.ln(2.0))).toInt()
        } else 0
        val detectedNotes = detectNotes()
        val (chord, confidence) = identifyChord()
        return PitchFrame(midi, frequency, cents, rms, chord, confidence, detectedNotes)
    }

    private fun correctToOpenString(measured: Double): Pair<Double, Int>? {
        var corrected = measured
        var matchedMidi: Int? = null
        var bestOffset = 180.0
        val ln2 = kotlin.math.ln(2.0)
        for (openMidi in openStrings) {
            val fundamental = Notes.freq(openMidi)
            for (harmonic in 1..4) {
                val high = fundamental * harmonic
                val highOffset = abs(1200.0 * kotlin.math.ln(measured / high) / ln2)
                if (highOffset < bestOffset) {
                    bestOffset = highOffset
                    corrected = measured / harmonic
                    matchedMidi = openMidi
                }
                if (harmonic > 1) {
                    val low = fundamental / harmonic
                    val lowOffset = abs(1200.0 * kotlin.math.ln(measured / low) / ln2)
                    if (lowOffset < bestOffset) {
                        bestOffset = lowOffset
                        corrected = measured * harmonic
                        matchedMidi = openMidi
                    }
                }
            }
        }
        return matchedMidi?.let { Pair(corrected, it) }
    }

    /**
     * Return likely played fundamentals with octave preserved. This is deliberately
     * independent of chord-template matching, so unusual/unsupported voicings still
     * produce useful note feedback.
     */
    private fun detectNotes(): List<Int> {
        val candidates = ArrayList<Pair<Int, Double>>()
        for (midi in 40..81) {
            val bin = kotlin.math.round(Notes.freq(midi) * size / sampleRate).toInt()
            if (bin !in 2 until mag.lastIndex) continue
            val raw = mag[bin]
            // Discount octave energy already explained by a lower fundamental.
            val lowerBin = kotlin.math.round(Notes.freq(midi - 12) * size / sampleRate).toInt()
            val lower = if (midi >= 52 && lowerBin in 2 until mag.lastIndex) mag[lowerBin] else 0.0
            val strength = (raw - lower * 0.42).coerceAtLeast(0.0)
            if (strength > 0.0) candidates.add(Pair(midi, strength))
        }
        val peak = candidates.maxOfOrNull { it.second } ?: return emptyList()
        if (peak <= 1e-9) return emptyList()
        return candidates
            .filter { it.second >= peak * 0.20 }
            .sortedByDescending { it.second }
            .take(4)
            .sortedBy { it.first }
            .map { it.first }
    }

    private fun identifyChord(): Pair<String?, Double> {
        val pcEnergy = DoubleArray(12)
        val maxBin = min(mag.lastIndex, (sampleRate * 0.48 / (sampleRate.toDouble() / size)).toInt())
        // Ukulele chord fundamentals are within this practical range for the
        // supported tunings and first-position voicings. Extending to E6/B5
        // lets the 3rd harmonic of ordinary A4/E4 strings masquerade as extra
        // chord tones (e.g. falsely turning F into Fmaj7).
        for (midi in 40..81) {
            // Score only energy at the candidate note's own fundamental.
            // Adding its harmonic series here makes a single bright string look like
            // a triad (e.g. G4's 3rd harmonic contributes a B pitch class).
            // Harmonics remain useful for tuner octave correction, but must not be
            // counted as independent chord tones.
            // Use the nearest FFT bin rather than a +/-1-bin maximum. At low
            // ukulele fundamentals adjacent semitones are only ~2.4 bins apart;
            // a wide local maximum lets one string leak into its neighbour.
            val bin = kotlin.math.round(Notes.freq(midi) * size / sampleRate).toInt()
            if (bin !in 2 until maxBin) continue
            pcEnergy[midi % 12] += mag[bin]
        }
        val total = pcEnergy.sum()
        if (total <= 1e-9) return Pair(null, 0.0)
        val topPcs = pcEnergy.indices.sortedByDescending { pcEnergy[it] }.take(5)
        var bestName: String? = null
        var bestScore = 0.0
        for (root in 0 until 12) for (quality in Chords.QUALITIES) {
            val required = quality.required.map { (root + it) % 12 }.toSet()
            val optional = quality.optional.map { (root + it) % 12 }.toSet()
            val requiredEnergy = required.sumOf { pcEnergy[it] }
            val foreignEnergy = pcEnergy.indices.filter { it !in required && it !in optional }.sumOf { pcEnergy[it] }
            val score = requiredEnergy / total - 0.55 * foreignEnergy / total
            // An extension must have real spectral support, not a tiny leakage bin.
            // A light complexity penalty makes a simpler chord win when an added
            // 7th/9th/13th is only weakly suggested by the spectrum.
            val supported = required.all { pcEnergy[it] >= total * 0.06 }
            val adjustedScore = score - quality.complexity * 0.012
            if (supported && adjustedScore > bestScore) {
                bestScore = adjustedScore
                bestName = Chords.ROOTS[root] + quality.symbol
            }
        }
        val topCoverage = topPcs.take(3).sumOf { pcEnergy[it] } / total
        val confidence = (bestScore * topCoverage).coerceIn(0.0, 1.0)
        return if (confidence >= 0.38) Pair(bestName, confidence) else Pair(null, confidence)
    }
}


/** Clear cent-offset gauge for the live tuner. */
class TunerGaugeView(context: Context) : View(context) {
    private val arc = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND }
    private val needle = Paint(Paint.ANTI_ALIAS_FLAG).apply { strokeCap = Paint.Cap.ROUND }
    private val label = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER; typeface = android.graphics.Typeface.DEFAULT_BOLD }
    private var cents = 0
    private var active = false
    private var note = "—"
    private val bounds = RectF()

    private fun dp(v: Float) = v * resources.displayMetrics.density

    fun setReading(noteName: String?, offsetCents: Int?, hasSignal: Boolean) {
        note = noteName ?: "—"
        active = hasSignal && offsetCents != null
        cents = (offsetCents ?: 0).coerceIn(-50, 50)
        contentDescription = if (active) "$note, $cents cents" else "Waiting for a clear note"
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height * 0.78f
        val radius = min(width * 0.39f, height * 0.68f)
        bounds.set(cx - radius, cy - radius, cx + radius, cy + radius)
        arc.strokeWidth = dp(12f)
        arc.color = Pal.PANEL2
        canvas.drawArc(bounds, 180f, 180f, false, arc)
        arc.color = Pal.GREEN
        canvas.drawArc(bounds, 264f, 12f, false, arc)
        arc.color = Pal.MUTED
        for (mark in -50..50 step 10) {
            val angle = Math.toRadians((180 + (mark + 50) * 1.8).toDouble())
            val inner = radius - dp(if (mark % 20 == 0) 16f else 10f)
            val outer = radius - dp(2f)
            canvas.drawLine(
                cx + kotlin.math.cos(angle).toFloat() * inner,
                cy + kotlin.math.sin(angle).toFloat() * inner,
                cx + kotlin.math.cos(angle).toFloat() * outer,
                cy + kotlin.math.sin(angle).toFloat() * outer,
                arc
            )
        }
        val angle = Math.toRadians((180 + (cents + 50) * 1.8).toDouble())
        needle.color = if (!active) Pal.MUTED else if (kotlin.math.abs(cents) <= 5) Pal.GREEN else Pal.ACCENT
        needle.strokeWidth = dp(3f)
        val endX = cx + kotlin.math.cos(angle).toFloat() * (radius - dp(20f))
        val endY = cy + kotlin.math.sin(angle).toFloat() * (radius - dp(20f))
        canvas.drawLine(cx, cy, endX, endY, needle)
        needle.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, dp(7f), needle)
        needle.style = Paint.Style.STROKE
        label.textSize = dp(15f)
        label.color = Pal.TEXT
        canvas.drawText(note, cx, dp(26f), label)
        label.textSize = dp(11f)
        label.color = Pal.MUTED
        canvas.drawText("FLAT", cx - radius * 0.72f, cy + dp(22f), label)
        canvas.drawText("SHARP", cx + radius * 0.72f, cy + dp(22f), label)
        label.textSize = dp(13f)
        label.color = if (!active) Pal.MUTED else if (kotlin.math.abs(cents) <= 5) Pal.GREEN else Pal.TEXT
        val status = if (!active) "Play a single string" else if (kotlin.math.abs(cents) <= 5) "IN TUNE" else (if (cents < 0) "FLAT " else "SHARP ") + kotlin.math.abs(cents) + " cents"
        canvas.drawText(status, cx, height - dp(4f), label)
    }
}
