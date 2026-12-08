package com.ukulele.chords

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

class PatternLibraryTest {
    @Test
    fun patternsAreOrderedByLevelThenIncreasingDifficulty() {
        for (kind in PracticeKind.values()) {
            val patterns = PatternLibrary.forKind(kind)
            for (i in 1 until patterns.size) {
                val previous = patterns[i - 1]
                val current = patterns[i]
                assertTrue(previous.level <= current.level)
                if (previous.level == current.level) {
                    assertTrue(previous.difficultyScore <= current.difficultyScore)
                }
            }
        }
    }

    @Test
    fun pickingLadderIncludesQuarterAndEighthNoteRolls() {
        val patterns = PatternLibrary.forKind(PracticeKind.PICKING)
        val regularRoll = patterns.single { it.id == "pick-4-2-3-1-repeat" }
        val quickRoll = patterns.single { it.id == "pick-4-2-3-1-eighths" }

        assertEquals(16, patterns.size)
        assertEquals(1, regularRoll.subdivisionsPerBeat)
        assertEquals(2, quickRoll.subdivisionsPerBeat)
        assertEquals(8, quickRoll.eventCount)
        assertTrue(quickRoll.stepDurationMs < regularRoll.stepDurationMs)
    }

    @Test
    fun pickingPatternsUseStandardPimaFingerAssignments() {
        val patterns = PatternLibrary.forKind(PracticeKind.PICKING)
        val forward = patterns.single { it.id == "pick-4-3-2-1" }
        val arpeggio = patterns.single { it.id == "pick-4-2-3-1" }
        assertEquals(patterns.size, patterns.map { it.id }.distinct().size)

        assertEquals(listOf("P", "I", "M", "A"), forward.fingerSequence)
        assertEquals(listOf(4, 3, 2, 1), forward.stringSequence)
        assertEquals(listOf("P", "M", "I", "A"), arpeggio.fingerSequence)
    }

    @Test
    fun strummingEventsMatchOnlyDAndUSlots() {
        val patterns = PatternLibrary.forKind(PracticeKind.STRUMMING)
        val pattern = patterns.single { it.id == "strum-down-up-pauses" }

        assertEquals(6, pattern.eventCount)
        assertEquals(listOf(0, 1, 2, 4, 5, 6), pattern.eventSlots)
        assertEquals(15, patterns.size)
        assertEquals(patterns.size, patterns.map { it.id }.distinct().size)
    }

    @Test
    fun waltzAndIslandStrumsUseRecognizableRhythms() {
        val patterns = PatternLibrary.forKind(PracticeKind.STRUMMING)
        val waltz = patterns.single { it.id == "strum-waltz-down-up-up" }
        val island = patterns.single { it.id == "strum-island-basic" }

        assertEquals("3/4", waltz.timeSignature)
        assertEquals(listOf("D", "·", "U", "·", "U", "·"), waltz.symbols)
        assertEquals(listOf("D", "·", "D", "U", "·", "U", "D", "U"), island.symbols)
    }

    @Test
    fun pickingTrackerCompletesCorrectOpenStringSequence() {
        val pattern = PatternLibrary.forKind(PracticeKind.PICKING)
            .single { it.id == "pick-1-2-3-4" }
        val feedback = playPickingSequence(pattern, pattern.stringSequence)

        assertTrue(feedback.any { it.patternId == pattern.id && it.correct && it.complete })
    }

    @Test
    fun pickingTrackerCompletesEighthNoteFingerRoll() {
        val pattern = PatternLibrary.forKind(PracticeKind.PICKING)
            .single { it.id == "pick-4-3-2-3-repeat" }
        val feedback = playPickingSequence(pattern, pattern.stringSequence)

        assertTrue(feedback.any { it.patternId == pattern.id && it.correct && it.complete })
    }

    @Test
    fun pickingTrackerRejectsWrongOpenString() {
        val pattern = PatternLibrary.forKind(PracticeKind.PICKING)
            .single { it.id == "pick-1-2-3-4" }
        val wrongSequence = listOf(4) + pattern.stringSequence.drop(1)
        val feedback = playPickingSequence(pattern, wrongSequence)

        assertTrue(feedback.any { it.patternId == pattern.id && !it.correct })
        assertTrue(feedback.none { it.patternId == pattern.id && it.complete })
    }

    @Test
    fun pickingTrackerReportsAMissedNote() {
        val pattern = PatternLibrary.forKind(PracticeKind.PICKING)
            .single { it.id == "pick-1-2-3-4" }
        val feedback = playPickingSequence(pattern, pattern.stringSequence.take(1))

        assertTrue(feedback.any { it.patternId == pattern.id && it.message.contains("missed") })
    }

    @Test
    fun strummingTrackerCompletesCorrectlyTimedStrokes() {
        val pattern = PatternLibrary.forKind(PracticeKind.STRUMMING)
            .single { it.id == "strum-down-beats" }
        val feedback = playPattern(pattern, pattern.eventSlots, List(pattern.eventCount) { 4 })

        assertTrue(feedback.any { it.patternId == pattern.id && it.correct && it.complete })
    }

    @Test
    fun strummingTrackerCompletesThreeFourWaltz() {
        val pattern = PatternLibrary.forKind(PracticeKind.STRUMMING)
            .single { it.id == "strum-waltz-downbeats" }
        val feedback = playPattern(pattern, pattern.eventSlots, List(pattern.eventCount) { 4 })

        assertEquals(3, pattern.beatsPerMeasure)
        assertTrue(feedback.any { it.patternId == pattern.id && it.correct && it.complete })
    }

    @Test
    fun strummingTrackerRejectsAnAttackInARestSlot() {
        val pattern = PatternLibrary.forKind(PracticeKind.STRUMMING)
            .single { it.id == "strum-down-beats" }
        val feedback = playPattern(pattern, listOf(0, 1), listOf(4, 4))

        assertTrue(feedback.any { it.patternId == pattern.id && !it.correct })
        assertTrue(feedback.none { it.patternId == pattern.id && it.complete })
    }

    private fun playPickingSequence(pattern: PracticePattern, strings: List<Int>): List<PatternFeedback> {
        return playPattern(pattern, pattern.eventSlots, strings)
    }

    private fun playPattern(
        pattern: PracticePattern,
        playedSlots: List<Int>,
        strings: List<Int>
    ): List<PatternFeedback> {
        val sampleRate = 44100
        val tuning = intArrayOf(67, 60, 64, 69)
        val startAt = sampleRate / 2
        val lastEvent = playedSlots.last() * pattern.stepDurationMs * sampleRate / 1000.0
        val samples = ShortArray(startAt + lastEvent.toInt() + sampleRate / 2)
        for (i in samples.indices) {
            var value = 0.0
            for (event in strings.indices) {
                val onset = startAt + (playedSlots[event] * pattern.stepDurationMs * sampleRate / 1000.0).toInt()
                val elapsed = i - onset
                if (elapsed in 0 until sampleRate / 4) {
                    val seconds = elapsed.toDouble() / sampleRate
                    val frequency = Notes.freq(tuning[4 - strings[event]])
                    value += 0.2 * exp(-seconds * 7.0) * sin(2.0 * PI * frequency * seconds)
                }
            }
            samples[i] = (value.coerceIn(-1.0, 1.0) * Short.MAX_VALUE).toInt().toShort()
        }

        val tracker = PatternAudioTracker(tuning, sampleRate)
        tracker.setPattern(pattern)
        val feedback = ArrayList<PatternFeedback>()
        var offset = 0
        while (offset < samples.size) {
            val count = minOf(1024, samples.size - offset)
            feedback.addAll(tracker.feed(samples.copyOfRange(offset, offset + count), count))
            offset += count
        }
        return feedback
    }
}
