package com.ukulele.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

/**
 * Deterministic acoustic fixtures for the live chord recognizer.
 * Synthetic plucks catch regressions but do not replace real-instrument validation.
 */
class LivePitchAnalyzerTest {
    private val sampleRate = 44100
    private val tuning = intArrayOf(67, 60, 64, 69) // GCEA, high G

    @Test
    fun recognizesCommonMajorAndMinorVoicings() {
        assertChord("C", intArrayOf(0, 0, 0, 3))
        assertChord("Am", intArrayOf(2, 0, 0, 0))
        assertChord("F", intArrayOf(2, 0, 1, 0))
        assertChord("G", intArrayOf(0, 2, 3, 2))
        assertChord("Dm", intArrayOf(2, 2, 1, 0))
    }

    @Test
    fun recognizesAlternateInversionAndLowGVoicings() {
        // C major with a different voicing/inversion.
        assertChord("C", intArrayOf(5, 4, 3, 3))

        val lowG = intArrayOf(55, 60, 64, 69)
        assertChord("C", intArrayOf(0, 0, 0, 3), lowG)
        assertChord("G", intArrayOf(0, 2, 3, 2), lowG)
        assertChord("Dm", intArrayOf(2, 2, 1, 0), lowG)
    }

    @Test
    fun recognizesSeventhFretBarreAsEm7() {
        val frame = analyzeVoicing(intArrayOf(7, 7, 7, 7))
        assertTrue("Expected Em7 for 7th-fret barre, got ${frame.chordName} (confidence=${frame.chordConfidence})",
            frame.chordName == "Em7")
        for (midi in listOf(74, 67, 71, 76)) {
            assertTrue("Expected barre note $midi in ${frame.detectedNotes}", midi in frame.detectedNotes)
        }
    }

    @Test
    fun recognizesChordWithUnequalStringLevelsAndStrongUpperHarmonics() {
        val frame = analyzeVoicing(
            intArrayOf(0, 0, 0, 3),
            gains = doubleArrayOf(0.18, 1.0, 0.42, 0.72),
            harmonics = doubleArrayOf(1.0, 0.72, 0.38, 0.22)
        )
        assertTrue("Unequal-level C voicing returned ${frame.chordName} (confidence=${frame.chordConfidence})", frame.chordName == "C")
    }

    @Test
    fun doesNotInventAChordFromOnePlayedString() {
        val frame = analyzeNotes(listOf(Notes.freq(67)), doubleArrayOf(1.0))
        assertNull("A single open G string must not be reported as a chord", frame.chordName)
    }

    @Test
    fun exposesIndividualNotesEvenWhenNoChordTemplateIsNeeded() {
        val played = listOf(Notes.freq(60), Notes.freq(62), Notes.freq(65), Notes.freq(68))
        val frame = analyzeNotes(played, doubleArrayOf(1.0, 0.9, 0.85, 0.8))
        assertTrue("Detected notes should not be empty", frame.detectedNotes.isNotEmpty())
        for (midi in listOf(60, 62, 65, 68)) {
            assertTrue("Expected note $midi in ${frame.detectedNotes}", midi in frame.detectedNotes)
        }
    }
    @Test
    fun rejectsSilence() {
        val frame = LivePitchAnalyzer(sampleRate, tuning).analyze(FloatArray(8192))
        assertNull(frame.chordName)
        assertEquals(0.0, frame.chordConfidence, 0.0)
    }

    @Test
    fun rejectsLowLevelNoiseWithoutAStableChord() {
        val noise = FloatArray(8192) { i ->
            val x = ((i * 1103515245L + 12345L) ushr 16).toInt() and 0x7fff
            ((x / 16384.0) - 1.0).toFloat() * 0.0005f
        }
        val frame = LivePitchAnalyzer(sampleRate, tuning).analyze(noise)
        assertNull(frame.chordName)
    }

    private fun assertChord(
        expected: String,
        frets: IntArray,
        tuningForFixture: IntArray = tuning
    ) {
        val frame = analyzeVoicing(frets, tuningForFixture = tuningForFixture)
        assertTrue("Expected $expected for fingering ${frets.joinToString()}, got ${frame.chordName} (confidence=${frame.chordConfidence})", expected == frame.chordName)
        assertTrue("Confidence should be meaningful for $expected", frame.chordConfidence >= 0.38)
    }

    private fun analyzeVoicing(
        frets: IntArray,
        gains: DoubleArray = doubleArrayOf(1.0, 1.0, 1.0, 1.0),
        harmonics: DoubleArray = doubleArrayOf(1.0, 0.34, 0.16, 0.08),
        tuningForFixture: IntArray = tuning
    ): PitchFrame {
        val notes = frets.indices.map { Notes.freq(tuningForFixture[it] + frets[it]) }
        return analyzeNotes(notes, gains, harmonics, tuningForFixture)
    }

    private fun analyzeNotes(
        frequencies: List<Double>,
        gains: DoubleArray,
        harmonics: DoubleArray = doubleArrayOf(1.0, 0.34, 0.16, 0.08),
        analyzerTuning: IntArray = tuning
    ): PitchFrame {
        require(gains.size == frequencies.size)
        val samples = FloatArray(8192)
        for (i in samples.indices) {
            val t = i.toDouble() / sampleRate
            var value = 0.0
            for (n in frequencies.indices) {
                for (h in harmonics.indices) {
                    value += 0.16 * gains[n] * harmonics[h] *
                        sin(2.0 * PI * frequencies[n] * (h + 1) * t)
                }
            }
            samples[i] = value.toFloat()
        }
        return LivePitchAnalyzer(sampleRate, analyzerTuning).analyze(samples)
    }
}
