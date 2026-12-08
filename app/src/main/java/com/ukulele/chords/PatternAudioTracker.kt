package com.ukulele.chords

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt
import kotlin.math.PI

/**
 * Detects note onsets for both pattern types. Picking additionally compares the short-time
 * spectrum before and after each onset to identify which open string was freshly plucked.
 * Strumming checks the timing and count of strokes; direction is not inferable reliably from
 * a single mono microphone channel.
 */
class PatternAudioTracker(
    private val tuning: IntArray,
    private val sampleRate: Int
) {
    private data class PendingPick(val at: Long, val before: FloatArray)

    private val fftSize = 8192
    private val historySize = 32768
    private val samples = FloatArray(historySize)
    private var writePos = 0
    private var totalSamples = 0L
    private val blockSize = 256
    private var blockEnergy = 0.0
    private var blockCount = 0
    private val rmsHistory = DoubleArray(16)
    private var rmsPos = 0
    private var rmsCount = 0
    private var noise = 0.0007
    private var lastOnset = Long.MIN_VALUE / 4
    private var pendingPick: PendingPick? = null

    private val fft = Fft(fftSize)
    private val re = DoubleArray(fftSize)
    private val im = DoubleArray(fftSize)
    private val hann = DoubleArray(fftSize)
    private val binHz = sampleRate.toDouble() / fftSize

    @Volatile private var pendingPattern: PracticePattern? = null
    @Volatile private var patternChanged = false
    @Volatile var level: Float = 0f
        private set

    private var activePattern: PracticePattern? = null
    private var progress = 0
    private var lastHit = 0L

    init {
        for (i in hann.indices) {
            hann[i] = 0.5 - 0.5 * cos(2.0 * PI * i / (fftSize - 1))
        }
    }

    fun setPattern(pattern: PracticePattern?) {
        pendingPattern = pattern
        patternChanged = true
    }

    fun feed(buf: ShortArray, count: Int): List<PatternFeedback> {
        if (patternChanged) {
            activePattern = pendingPattern
            patternChanged = false
            progress = 0
            lastHit = 0L
            pendingPick = null
            lastOnset = totalSamples
        }
        val output = ArrayList<PatternFeedback>(2)
        for (i in 0 until count) {
            val sample = buf[i] / 32768f
            samples[writePos] = sample
            writePos++
            if (writePos == historySize) writePos = 0
            totalSamples++
            blockEnergy += sample.toDouble() * sample.toDouble()
            blockCount++
            if (blockCount == blockSize) {
                val rms = sqrt(blockEnergy / blockCount)
                blockEnergy = 0.0
                blockCount = 0

                val feedback = processBlock(rms)
                if (feedback != null) output.add(feedback)

                val pending = pendingPick
                if (pending != null && totalSamples - pending.at >= fftSize) {
                    val after = copyWindow(pending.at)
                    val pickedString = detectString(pending.before, after)
                    pendingPick = null
                    val result = acceptHit(pending.at, pickedString)
                    if (result != null) output.add(result)
                } else {
                    val p = activePattern
                    if (p != null && progress > 0 && lastHit > 0L && pendingPick == null) {
                        val expected = expectedGapSamples(p, progress)
                        val tolerance = toleranceSamples(expected)
                        if (totalSamples - lastHit > expected + tolerance) {
                            val missed = if (p.kind == PracticeKind.PICKING) "note" else "stroke"
                            output.add(fail(p, "A $missed was missed or late. Start again from the first $missed."))
                        }
                    }
                }
            }
        }
        return output
    }

    private fun ago(k: Int): Double =
        rmsHistory[Math.floorMod(rmsPos - 1 - k, rmsHistory.size)]

    private fun processBlock(rms: Double): PatternFeedback? {
        level = sqrt(rms * 6.0).coerceAtMost(1.0).toFloat()
        val p = activePattern ?: return null
        noise = if (rms < noise) rms else noise + (rms - noise) * 0.004
        if (noise < 0.0002) noise = 0.0002
        val gate = max(0.0018, noise * 3.2)

        var previousPeak = 0.0
        if (rmsCount >= 8) {
            for (k in 3..8) previousPeak = max(previousPeak, ago(k))
        }
        val minGap = (0.10 * sampleRate).toLong()
        val onset = rmsCount >= 8 && rms > gate && rms > previousPeak * 1.65 &&
            totalSamples - lastOnset >= minGap

        rmsHistory[rmsPos] = rms
        rmsPos = (rmsPos + 1) % rmsHistory.size
        if (rmsCount < rmsHistory.size) rmsCount++

        if (!onset) return null
        lastOnset = totalSamples

        if (p.kind == PracticeKind.STRUMMING) {
            return acceptHit(totalSamples, -1)
        }

        // Snapshot the signal before the fresh pluck; analyse the post-onset window after
        // enough samples have arrived. This delay is internal and does not change hit timing.
        if (pendingPick == null && totalSamples >= fftSize) {
            pendingPick = PendingPick(totalSamples, copyWindow(totalSamples - fftSize))
        }
        return null
    }

    private fun copyWindow(start: Long): FloatArray {
        val out = FloatArray(fftSize)
        for (i in 0 until fftSize) {
            val index = ((start + i) % historySize).toInt()
            out[i] = samples[index]
        }
        return out
    }

    private fun spectrum(frame: FloatArray): DoubleArray {
        var mean = 0.0
        for (v in frame) mean += v
        mean /= fftSize
        for (i in 0 until fftSize) {
            re[i] = ((frame[i] - mean) * hann[i]).toDouble()
            im[i] = 0.0
        }
        fft.transform(re, im)
        val mag = DoubleArray(fftSize / 2 + 1)
        for (k in mag.indices) mag[k] = sqrt(re[k] * re[k] + im[k] * im[k])
        return mag
    }

    private fun peakAround(mag: DoubleArray, frequency: Double): Double {
        if (frequency <= 0.0 || frequency >= sampleRate * 0.45) return 0.0
        val center = (frequency / binHz).roundToInt()
        var best = 0.0
        for (k in (center - 1).coerceAtLeast(1)..(center + 1).coerceAtMost(mag.lastIndex)) {
            if (mag[k] > best) best = mag[k]
        }
        return best
    }

    private fun noteScore(mag: DoubleArray, midi: Int): Double {
        val f = Notes.freq(midi)
        return peakAround(mag, f) +
            0.35 * peakAround(mag, f * 2.0) +
            0.16 * peakAround(mag, f * 3.0) +
            0.08 * peakAround(mag, f * 4.0)
    }

    private fun detectString(before: FloatArray, after: FloatArray): Int {
        val beforeMag = spectrum(before)
        val afterMag = spectrum(after)
        val scores = DoubleArray(4)
        var bestIndex = -1
        var best = 0.0
        var second = 0.0
        var strongestAfter = 0.0
        for (s in 0 until 4) {
            val beforeScore = noteScore(beforeMag, tuning[s])
            val afterScore = noteScore(afterMag, tuning[s])
            strongestAfter = max(strongestAfter, afterScore)
            val delta = max(0.0, afterScore - beforeScore * 0.78)
            scores[s] = delta
            if (delta > best) {
                second = best
                best = delta
                bestIndex = s
            } else if (delta > second) {
                second = delta
            }
        }
        // Reject chords/noisy frames where one freshly plucked string is not dominant enough.
        if (bestIndex < 0 || best < max(0.18, strongestAfter * 0.018)) return -1
        if (second > 0.0 && best < second * 1.10) return -1
        return bestIndex
    }

    private fun expectedGapSamples(p: PracticePattern, nextIndex: Int): Long {
        val tickGap = p.eventSlots[nextIndex] - p.eventSlots[nextIndex - 1]
        return (sampleRate * p.stepDurationMs * tickGap / 1000.0).toLong()
    }

    private fun toleranceSamples(expected: Long): Long =
        max((0.08 * sampleRate).toLong(), (expected * 0.18).toLong())

    private fun acceptHit(at: Long, pickedStringIndex: Int): PatternFeedback? {
        val p = activePattern ?: return null
        if (progress == 0) {
            if (p.kind == PracticeKind.PICKING) {
                val expectedString = p.stringSequence[0]
                val heardString = if (pickedStringIndex in 0..3) 4 - pickedStringIndex else -1
                if (heardString != expectedString) {
                    val detail = if (heardString < 0) "I couldn't isolate one open string. Pluck one string at a time."
                    else "I heard string $heardString; start with string $expectedString."
                    return PatternFeedback(p.id, false, false, 0, p.eventCount, detail)
                }
            }
            progress = 1
            lastHit = at
            if (p.eventCount == 1) return complete(p)
            return PatternFeedback(
                p.id, true, false, progress, p.eventCount,
                if (p.kind == PracticeKind.PICKING) "Good first note. Continue with string ${p.stringSequence[1]}."
                else "Good first stroke. Keep the pulse steady."
            )
        }

        val expectedGap = expectedGapSamples(p, progress)
        val tolerance = toleranceSamples(expectedGap)
        val elapsed = at - lastHit
        val timingOk = abs(elapsed - expectedGap) <= tolerance
        var pitchOk = true
        var expectedString = -1
        var heardString = -1
        if (p.kind == PracticeKind.PICKING) {
            expectedString = p.stringSequence[progress]
            heardString = if (pickedStringIndex in 0..3) 4 - pickedStringIndex else -1
            pitchOk = heardString == expectedString
        }
        if (!timingOk || !pitchOk) {
            val message = when {
                !pitchOk && heardString < 0 ->
                    "I couldn't isolate the note. Pluck only string $expectedString, then try again."
                !pitchOk ->
                    "Wrong string: I heard $heardString; the pattern expects string $expectedString. Start again."
                elapsed < expectedGap - tolerance ->
                    "That note or stroke was too early. Leave the gap and restart the pattern."
                else ->
                    "That note or stroke was late. Keep the pulse steady and restart the pattern."
            }
            return fail(p, message)
        }

        progress++
        lastHit = at
        if (progress >= p.eventCount) return complete(p)
        val next = if (p.kind == PracticeKind.PICKING) {
            "Next: string ${p.stringSequence[progress]}."
        } else {
            "Stroke ${progress + 1} of ${p.eventCount} is on time. Continue the pattern."
        }
        return PatternFeedback(p.id, true, false, progress, p.eventCount, next)
    }

    private fun fail(p: PracticePattern, message: String): PatternFeedback {
        progress = 0
        lastHit = 0L
        return PatternFeedback(p.id, false, false, 0, p.eventCount, message)
    }

    private fun complete(p: PracticePattern): PatternFeedback {
        progress = 0
        lastHit = 0L
        val message = if (p.kind == PracticeKind.PICKING) {
            "Excellent! All ${p.eventCount} notes were picked in the right order and time."
        } else {
            "Good rhythm! All ${p.eventCount} stroke attacks matched the pattern timing. Check D/U direction as you play."
        }
        return PatternFeedback(p.id, true, true, p.eventCount, p.eventCount, message)
    }
}
