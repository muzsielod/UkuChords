package com.ukulele.chords

enum class PracticeKind { PICKING, STRUMMING }

/**
 * A short, fixed-tempo exercise. Picking string numbers use ukulele notation:
 * 4 is the G string and 1 is the A string. Strumming symbols use D/U and rests.
 */
data class PracticePattern(
    val id: String,
    val kind: PracticeKind,
    val title: String,
    val level: Int,
    val bpm: Int,
    val symbols: List<String>,
    val eventSlots: List<Int>,
    val stringSequence: List<Int> = emptyList(),
    val subdivisionsPerBeat: Int,
    val description: String
) {
    val eventCount: Int get() = eventSlots.size
    val stepDurationMs: Double get() = 60000.0 / bpm / subdivisionsPerBeat
}

object PatternLibrary {
    // All picking exercises start on open strings. This makes the four notes distinguishable
    // without requiring a left-hand chord shape, which can create octave/unison ambiguities.
    private val PICKING = listOf(
        PracticePattern("pick-4-3-2-1", PracticeKind.PICKING, "String walk", 1, 70,
            listOf("4", "3", "2", "1"), listOf(0, 1, 2, 3), listOf(4, 3, 2, 1), 1,
            "Pluck each open string once, from string 4 down to string 1"),
        PracticePattern("pick-1-2-3-4", PracticeKind.PICKING, "Reverse walk", 1, 70,
            listOf("1", "2", "3", "4"), listOf(0, 1, 2, 3), listOf(1, 2, 3, 4), 1,
            "Pluck each open string once, from string 1 up to string 4"),
        PracticePattern("pick-4-3-2-3", PracticeKind.PICKING, "Forward and back", 2, 72,
            listOf("4", "3", "2", "3"), listOf(0, 1, 2, 3), listOf(4, 3, 2, 3), 1,
            "Keep an even pulse while moving down the strings and back"),
        PracticePattern("pick-4-2-3-1", PracticeKind.PICKING, "Alternating fingers", 3, 76,
            listOf("4", "2", "3", "1"), listOf(0, 1, 2, 3), listOf(4, 2, 3, 1), 1,
            "Move from the thumb string to the two middle strings, then the A string"),
        PracticePattern("pick-4-2-4-1", PracticeKind.PICKING, "Alternating bass", 4, 78,
            listOf("4", "2", "4", "1"), listOf(0, 1, 2, 3), listOf(4, 2, 4, 1), 1,
            "Return to string 4 before finishing on string 1"),
        PracticePattern("pick-4-2-3-1-repeat", PracticeKind.PICKING, "Eight-note roll", 5, 80,
            listOf("4", "2", "3", "1", "4", "2", "3", "1"), (0..7).toList(),
            listOf(4, 2, 3, 1, 4, 2, 3, 1), 1,
            "Repeat the four-string roll twice without losing the pulse")
    )

    // The D/U letters are teaching cues. The microphone can grade attack timing and count,
    // but cannot reliably distinguish the physical direction of a stroke from mono audio.
    private val STRUMMING = listOf(
        strum("strum-down-beats", "Down on the beat", 1, 72,
            listOf("D", "·", "D", "·", "D", "·", "D", "·"),
            "Four relaxed downstrokes, one on each beat"),
        strum("strum-down-up-eighths", "Steady down-up", 2, 72,
            listOf("D", "U", "D", "U", "D", "U", "D", "U"),
            "Alternate down and up on every eighth note"),
        strum("strum-island-basic", "Island rhythm", 3, 72,
            listOf("D", "·", "D", "U", "·", "U", "D", "U"),
            "Keep the gaps silent and land each offbeat stroke cleanly"),
        strum("strum-syncopated-one", "Syncopated groove", 4, 76,
            listOf("D", "U", "·", "U", "D", "U", "·", "U"),
            "Keep the upstroke syncopations even"),
        strum("strum-syncopated-two", "Advanced island groove", 5, 80,
            listOf("D", "·", "U", "·", "D", "U", "·", "U"),
            "Hold the pulse through the rests and syncopated strokes")
    )

    private fun strum(
        id: String, title: String, level: Int, bpm: Int,
        symbols: List<String>, description: String
    ): PracticePattern {
        val events = symbols.mapIndexedNotNull { i, symbol -> if (symbol == "D" || symbol == "U") i else null }
        return PracticePattern(id, PracticeKind.STRUMMING, title, level, bpm, symbols,
            events, emptyList(), 2, description)
    }

    fun forKind(kind: PracticeKind): List<PracticePattern> {
        val source = if (kind == PracticeKind.PICKING) PICKING else STRUMMING
        return source.sortedWith(compareBy<PracticePattern>({ it.level }, { it.bpm }, { it.id }))
    }
}

data class PatternFeedback(
    val patternId: String,
    val correct: Boolean,
    val complete: Boolean,
    val progress: Int,
    val total: Int,
    val message: String
)
