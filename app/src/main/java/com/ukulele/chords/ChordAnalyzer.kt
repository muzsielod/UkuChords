package com.ukulele.chords

import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.log2
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

const val ST_UNKNOWN = 0   // could not tell
const val ST_OK = 1        // string sounds at the expected pitch
const val ST_WRONG = 2     // string sounds, but at another fret
const val ST_MISSING = 3   // expected note not heard (muted / not pressed / not strummed)

/** Result of listening to one strum. Arrays are indexed by string (0 = leftmost string in the diagram). */
class Verdict(
    val status: IntArray,
    val foundFret: IntArray,   // for ST_WRONG: the fret that seems to be sounding; otherwise -1 / expected fret
    val residual: Double,
    val coverage: Double,
    val frets: IntArray = IntArray(4)   // the chord (frets per string) this verdict was judged against
) {
    fun allOk(): Boolean {
        for (s in status) if (s != ST_OK) return false
        return true
    }

    fun unclear(): Boolean {
        for (s in status) if (s != ST_UNKNOWN) return false
        return true
    }
}

/** Plain radix-2 FFT. */
class Fft(private val n: Int) {
    private val cosT = DoubleArray(n / 2)
    private val sinT = DoubleArray(n / 2)
    private val rev = IntArray(n)

    init {
        for (i in 0 until n / 2) {
            val a = -2.0 * PI * i / n
            cosT[i] = cos(a)
            sinT[i] = sin(a)
        }
        var bits = 0
        while ((1 shl bits) < n) bits++
        for (i in 0 until n) {
            var r = 0
            var x = i
            for (b in 0 until bits) {
                r = (r shl 1) or (x and 1)
                x = x shr 1
            }
            rev[i] = r
        }
    }

    fun transform(re: DoubleArray, im: DoubleArray) {
        for (i in 0 until n) {
            val j = rev[i]
            if (j > i) {
                val tr = re[i]; re[i] = re[j]; re[j] = tr
                val ti = im[i]; im[i] = im[j]; im[j] = ti
            }
        }
        var size = 2
        while (size <= n) {
            val half = size / 2
            val step = n / size
            var start = 0
            while (start < n) {
                var k = 0
                for (j in start until start + half) {
                    val wr = cosT[k]
                    val wi = sinT[k]
                    val xr = re[j + half] * wr - im[j + half] * wi
                    val xi = re[j + half] * wi + im[j + half] * wr
                    re[j + half] = re[j] - xr
                    im[j + half] = im[j] - xi
                    re[j] += xr
                    im[j] += xi
                    k += step
                }
                start += size
            }
            size *= 2
        }
    }
}

/**
 * Works out, for a known chord, which strings are sounding the right note.
 *
 * Method: windowed FFT -> spectrum on a quarter-semitone-ish lattice -> non-negative fit of "note templates"
 * (fundamental + harmonics) to the spectrum -> per string, compare the amplitude of the expected note with the
 * strongest note (and look for foreign notes in that string's range, to tell "wrong fret" from "not ringing").
 */
class ChordAnalyzer(val tuning: IntArray, val sampleRate: Int) {

    companion object {
        const val TP = 0.16            // expected note must reach this share of the strongest expected note
        const val TF = 0.30            // a foreign note this strong (same share) means "wrong fret"
        const val TF2 = 0.25           // same, but for strings whose note can hide in another string's sound
        const val MIN_COVERAGE = 0.25  // share of the fitted energy that belongs to the chord's notes
        const val MAX_RESIDUAL = 0.80  // fit quality limit
        private const val SWEEPS = 60
        private const val CELLS = 5    // lattice cells per semitone
        private const val SIGMA = 0.9
        private val W = doubleArrayOf(1.0, 0.65, 0.45, 0.30, 0.20, 0.14)   // harmonic weights of a note template
        private val HARM = intArrayOf(12, 19, 24, 28, 31)                  // semitone offsets of harmonics 2..6
    }

    val windowSize: Int = if (Notes.freq(tuning.min()) < 180.0) 32768 else 16384

    private val lo = tuning.min() - 1
    private val hi = tuning.max() + 13
    private val pCount = hi - lo + 1
    private val f0 = Notes.freq(lo - 1)
    private val fmax = min(4500.0, sampleRate * 0.45)
    private val bCount = ceil(12.0 * CELLS * log2(fmax / f0)).toInt() + 1
    private val binHz = sampleRate.toDouble() / windowSize

    private val kLo = IntArray(bCount)
    private val kHi = IntArray(bCount)
    private val hann = DoubleArray(windowSize)
    private val tpl = Array(pCount) { DoubleArray(bCount) }
    private val gram = Array(pCount) { DoubleArray(pCount) }
    private val fft = Fft(windowSize)
    private val re = DoubleArray(windowSize)
    private val im = DoubleArray(windowSize)

    private val mag = DoubleArray(windowSize / 2 + 1)
    private val y = DoubleArray(bCount)
    private val sortedY = DoubleArray(bCount)
    private val xs = DoubleArray(pCount)
    private val bv = DoubleArray(pCount)
    private val gx = DoubleArray(pCount)
    private var residual = 0.0

    init {
        val cell = 2.0.pow(0.5 / (12.0 * CELLS))
        for (b in 0 until bCount) {
            val fb = f0 * 2.0.pow(b.toDouble() / (12.0 * CELLS))
            var a = ceil(fb / cell / binHz).toInt()
            var z = floor(fb * cell / binHz).toInt()
            if (z < a) {
                a = Math.round(fb / binHz).toInt()
                z = a
            }
            kLo[b] = a
            kHi[b] = z
        }
        for (i in 0 until windowSize) hann[i] = 0.5 - 0.5 * cos(2.0 * PI * i / (windowSize - 1))
        for (p in 0 until pCount) {
            val f1 = Notes.freq(lo + p)
            for (h in 1..W.size) {
                val f = f1 * h
                if (f > fmax) break
                val pos = 12.0 * CELLS * log2(f / f0)
                val c0 = Math.round(pos).toInt()
                for (c in (c0 - 2)..(c0 + 2)) {
                    if (c < 0 || c >= bCount) continue
                    val d = (c - pos) / SIGMA
                    tpl[p][c] += W[h - 1] * exp(-0.5 * d * d)
                }
            }
        }
        for (p in 0 until pCount) for (q in 0 until pCount) {
            var s = 0.0
            for (b in 0 until bCount) s += tpl[p][b] * tpl[q][b]
            gram[p][q] = s
        }
    }

    /** Fits note amplitudes (xs) to the window. Returns false if there is nothing to analyse. */
    private fun solve(x: FloatArray): Boolean {
        var mean = 0.0
        for (i in 0 until windowSize) mean += x[i]
        mean /= windowSize
        for (i in 0 until windowSize) {
            re[i] = (x[i] - mean) * hann[i]
            im[i] = 0.0
        }
        fft.transform(re, im)
        val kMax = kHi[bCount - 1]
        for (k in 0..kMax) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
        for (b in 0 until bCount) {
            var m = 0.0
            for (k in kLo[b]..kHi[b]) if (mag[k] > m) m = mag[k]
            y[b] = m
        }
        System.arraycopy(y, 0, sortedY, 0, bCount)
        java.util.Arrays.sort(sortedY)
        val med = if (bCount % 2 == 1) sortedY[bCount / 2] else 0.5 * (sortedY[bCount / 2 - 1] + sortedY[bCount / 2])
        var ymax = 0.0
        for (b in 0 until bCount) {
            val v = max(0.0, y[b] - 1.5 * med)
            y[b] = v
            if (v > ymax) ymax = v
        }
        if (ymax <= 0.0) return false
        for (b in 0 until bCount) y[b] /= ymax

        for (p in 0 until pCount) {
            var s = 0.0
            val t = tpl[p]
            for (b in 0 until bCount) s += t[b] * y[b]
            bv[p] = s
        }
        java.util.Arrays.fill(xs, 0.0)
        java.util.Arrays.fill(gx, 0.0)
        for (sweep in 0 until SWEEPS) {
            for (i in 0 until pCount) {
                val gi = gram[i][i]
                if (gi <= 0.0) continue
                val nx = max(0.0, xs[i] + (bv[i] - gx[i]) / gi)
                val d = nx - xs[i]
                if (d != 0.0) {
                    for (j in 0 until pCount) gx[j] += gram[j][i] * d
                    xs[i] = nx
                }
            }
        }
        var num = 0.0
        var den = 0.0
        for (b in 0 until bCount) {
            var r = 0.0
            for (p in 0 until pCount) r += xs[p] * tpl[p][b]
            val e = y[b] - r
            num += e * e
            den += y[b] * y[b]
        }
        residual = if (den > 0.0) num / den else 1.0
        return true
    }

    /** [window] = the latest [windowSize] samples (oldest first), [frets] = the chord's fret per string. */
    fun judge(window: FloatArray, frets: IntArray): Verdict? {
        if (!solve(window)) return null
        val em = IntArray(4) { tuning[it] + frets[it] }
        val mult = IntArray(pCount)
        for (m in em) if (m in lo..hi) mult[m - lo]++
        var top = 0.0
        for (k in 0 until pCount) {
            val v = xs[k] / max(1, mult[k])
            if (v > top) top = v
        }
        if (top <= 0.0) return null
        var total = 0.0
        for (v in xs) total += v
        var expl = 0.0
        for (k in 0 until pCount) if (mult[k] > 0) expl += xs[k]
        val coverage = if (total > 0.0) expl / total else 0.0

        val status = IntArray(4)
        val found = IntArray(4) { -1 }
        if (coverage < MIN_COVERAGE || residual > MAX_RESIDUAL) return Verdict(status, found, residual, coverage, frets.clone())

        val harm = BooleanArray(pCount)
        for (k in 0 until pCount) if (mult[k] > 0) {
            for (d in HARM) {
                val h = k + d
                if (h < pCount) harm[h] = true
            }
        }
        // A string is "ambiguous" when another string can sound the same note (unison) or its octave / twelfth:
        // then the expected note hides inside the other string's sound and can't be checked directly.
        val amb = BooleanArray(4)
        val fail = BooleanArray(4)
        for (i in 0 until 4) {
            val m = em[i]
            var a = mult[m - lo] >= 2
            for (j in 0 until 4) {
                val d = m - em[j]
                if (d == 12 || d == 19 || d == 24) a = true
            }
            amb[i] = a
            if (!a && xs[m - lo] / mult[m - lo] < TP * top) fail[i] = true
        }
        // Strong notes that nobody expects: blame the string that failed (closest fret first); if none failed,
        // blame an ambiguous string that could be sounding that note.
        val foreign = ArrayList<Int>()
        for (k in 0 until pCount) if (mult[k] == 0 && !harm[k] && xs[k] >= TF2 * top) foreign.add(k)
        foreign.sortByDescending { xs[it] }
        val sounding = IntArray(4) { -1 }
        for (k in foreign) {
            val mm = lo + k
            var pick = -1
            var pickDist = 0
            if (xs[k] >= TF * top) {
                for (i in 0 until 4) {
                    if (!fail[i] || sounding[i] >= 0 || mm < tuning[i] || mm > tuning[i] + 12) continue
                    val d = Math.abs(mm - em[i])
                    if (pick < 0 || d < pickDist) {
                        pick = i
                        pickDist = d
                    }
                }
            }
            if (pick < 0) {
                for (i in 0 until 4) {
                    if (!amb[i] || fail[i] || sounding[i] >= 0 || mm < tuning[i] || mm > tuning[i] + 12) continue
                    val d = Math.abs(mm - em[i])
                    if (pick < 0 || d < pickDist) {
                        pick = i
                        pickDist = d
                    }
                }
            }
            if (pick >= 0) sounding[pick] = mm
        }
        for (i in 0 until 4) {
            if (sounding[i] >= 0) {
                status[i] = ST_WRONG
                found[i] = sounding[i] - tuning[i]
            } else if (fail[i]) {
                status[i] = ST_MISSING
            } else {
                status[i] = ST_OK
                found[i] = frets[i]
            }
        }
        return Verdict(status, found, residual, coverage, frets.clone())
    }
}

/**
 * Turns a continuous microphone stream into "attempts": waits for a strum, then analyses the sound while it
 * rings and reports a (majority-voted) verdict. Pure Kotlin so it can be unit-tested on a PC.
 */
class StrumTracker(private val an: ChordAnalyzer, private val sampleRate: Int) {
    private val n = an.windowSize
    private val ring = FloatArray(n)
    private val snap = FloatArray(n)
    private var wpos = 0
    private var total = 0L

    @Volatile private var pending: IntArray? = null
    private var expected = IntArray(4)

    private val blockLen = 512
    private var accSq = 0.0
    private var accN = 0
    private val hist = DoubleArray(16)
    private var histPos = 0
    private var histCount = 0
    private var noise = 0.002
    private var active = false
    private var startAt = 0L
    private var peak = 0.0
    private var lastAnalysis = 0L
    private val recent = ArrayList<Verdict>()

    @Volatile var level = 0f
        private set

    /** Call from any thread when the chord on screen changes. */
    fun setChord(frets: IntArray) {
        pending = frets.clone()
    }

    /** Feed PCM samples; returns a new verdict when a fresh analysis was made. */
    fun feed(buf: ShortArray, count: Int): Verdict? {
        val p = pending
        if (p != null) {
            pending = null
            expected = p
            recent.clear()
            active = false
        }
        var result: Verdict? = null
        for (i in 0 until count) {
            val s = buf[i] / 32768f
            ring[wpos] = s
            wpos++
            if (wpos == n) wpos = 0
            total++
            accSq += (s * s).toDouble()
            accN++
            if (accN == blockLen) {
                val v = onBlock(sqrt(accSq / accN))
                if (v != null) result = v
                accSq = 0.0
                accN = 0
            }
        }
        return result
    }

    private fun ago(k: Int): Double = hist[Math.floorMod(histPos - 1 - k, 16)]

    private fun onBlock(rms: Double): Verdict? {
        level = min(1.0, sqrt(rms * 6.0)).toFloat()
        noise = if (rms < noise) rms else noise + (rms - noise) * 0.002
        if (noise < 0.0003) noise = 0.0003
        val gate = max(0.006, noise * 4.0)

        var prev = 0.0
        val havePrev = histCount >= 9
        if (havePrev) for (k in 3..8) prev = max(prev, ago(k))
        val onset = havePrev && rms > gate && rms > 2.2 * prev
        hist[histPos] = rms
        histPos = (histPos + 1) % 16
        if (histCount < 16) histCount++

        if (onset && (!active || total - startAt > (0.35 * sampleRate).toLong())) {
            active = true
            startAt = total
            peak = rms
            lastAnalysis = total
            recent.clear()
        }
        if (!active) return null
        if (rms > peak) peak = rms
        val age = total - startAt
        if (age > 3L * sampleRate || (age > sampleRate / 2 && rms < 0.08 * peak)) {
            active = false
            return null
        }
        if (age >= (0.25 * sampleRate).toLong() && total - lastAnalysis >= (0.12 * sampleRate).toLong()) {
            var sum = 0.0
            for (k in 0 until 8) {
                val v = ago(k)
                sum += v * v
            }
            val recentRms = sqrt(sum / 8)
            if (recentRms >= 0.3 * peak && recentRms >= gate) {
                lastAnalysis = total
                for (i in 0 until n) snap[i] = ring[(wpos + i) % n]
                val v = an.judge(snap, expected)
                if (v != null) {
                    recent.add(v)
                    if (recent.size > 3) recent.removeAt(0)
                    return combine()
                }
            }
        }
        return null
    }

    private fun combine(): Verdict {
        val last = recent[recent.size - 1]
        val st = IntArray(4)
        val fo = IntArray(4) { -1 }
        for (i in 0 until 4) {
            val counts = IntArray(4)
            for (v in recent) counts[v.status[i]]++
            var bestS = last.status[i]
            var bestC = counts[bestS]
            for (s in 0..3) if (counts[s] > bestC) {
                bestS = s
                bestC = counts[s]
            }
            st[i] = bestS
            for (k in recent.indices.reversed()) {
                if (recent[k].status[i] == bestS) {
                    fo[i] = recent[k].foundFret[i]
                    break
                }
            }
        }
        return Verdict(st, fo, last.residual, last.coverage, last.frets)
    }
}
