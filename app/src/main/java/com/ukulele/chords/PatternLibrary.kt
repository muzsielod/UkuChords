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
    init {
        require(level > 0 && bpm > 0 && subdivisionsPerBeat > 0)
        require(symbols.isNotEmpty() && eventSlots.isNotEmpty())
        require(eventSlots == eventSlots.distinct().sorted())
        require(eventSlots.all { it in symbols.indices })
        when (kind) {
            PracticeKind.PICKING -> {
                require(stringSequence.size == eventSlots.size)
                require(stringSequence.all { it in 1..4 })
                require(eventSlots.indices.all { symbols[eventSlots[it]] == stringSequence[it].toString() })
            }
            PracticeKind.STRUMMING -> {
                require(stringSequence.isEmpty())
                require(eventSlots == symbols.indices.filter { symbols[it] == "D" || symbols[it] == "U" })
            }
        }
    }

    val eventCount: Int get() = eventSlots.size
    val stepDurationMs: Double get() = 60000.0 / bpm / subdivisionsPerBeat
    val difficultyScore: Double
        get() {
            val offbeats = eventSlots.count { it % subdivisionsPerBeat != 0 }
            val rests = symbols.count { it == "·" }
            val directionChanges = if (kind == PracticeKind.PICKING) {
                var previousDirection = 0
                var changes = 0
                for (i in 1 until stringSequence.size) {
                    val direction = (stringSequence[i] - stringSequence[i - 1]).compareTo(0)
                    if (direction != 0 && previousDirection != 0 && direction != previousDirection) changes++
                    if (direction != 0) previousDirection = direction
                }
                changes
            } else {
                0
            }
            return eventCount + offbeats * 1.5 + rests * 0.5 + directionChanges * 0.25
        }
}

object PatternLibrary {
    // Open strings keep the picked notes distinguishable without requiring a left-hand chord shape.
    private val PICKING = listOf(
        pick("pick-4-3-2-1", "String walk", 1, 70, listOf(4, 3, 2, 1),
            "Pluck each open string once, from string 4 down to string 1"),
        pick("pick-1-2-3-4", "Reverse walk", 1, 70, listOf(1, 2, 3, 4),
            "Pluck each open string once, from string 1 up to string 4"),
        pick("pick-4-3-2-3", "Forward and back", 2, 72, listOf(4, 3, 2, 3),
            "Keep an even pulse while moving down the strings and back"),
        pick("pick-4-2-3-2", "Thumb and fingers", 2, 72, listOf(4, 2, 3, 2),
            "Use your thumb on string 4, then alternate strings 2 and 3"),
        pick("pick-4-2-3-1", "Alternating fingers", 3, 76, listOf(4, 2, 3, 1),
            "Move from the thumb string to the two middle strings, then the A string"),
        pick("pick-4-2-4-1", "Alternating bass", 4, 78, listOf(4, 2, 4, 1),
            "Return to string 4 before finishing on string 1"),
        pick("pick-4-3-2-1-2-3", "Arpeggio return", 5, 78, listOf(4, 3, 2, 1, 2, 3),
            "Play a six-note arpeggio down the strings and back up"),
        pick("pick-4-2-3-1-repeat", "Eight-note roll", 5, 80,
            listOf(4, 2, 3, 1, 4, 2, 3, 1),
            "Repeat the four-string roll twice, one note per beat"),
        pick("pick-4-2-3-1-eighths", "Quick eight-note roll", 5, 72,
            listOf(4, 2, 3, 1, 4, 2, 3, 1),
            "Repeat the roll twice on eighth notes without losing the pulse", subdivisionsPerBeat = 2)
    )

    // D/U are teaching cues; mono phone audio can grade attack timing and count, not stroke direction.
    private val STRUMMING = listOf(
        strum("strum-down-beats", "Down on the beat", 1, 72,
            listOf("D", "·", "D", "·", "D", "·", "D", "·"),
            "Four relaxed downstrokes, one on each beat"),
        strum("strum-down-up-eighths", "Steady down-up", 2, 72,
            listOf("D", "U", "D", "U", "D", "U", "D", "U"),
            "Alternate down and up on every eighth note"),
        strum("strum-down-up-pauses", "Down-up with pauses", 2, 72,
            listOf("D", "U", "D", "·", "D", "U", "D", "·"),
            "Keep the beat through two short rests"),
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

    private fun pick(
        id: String,
        title: String,
        level: Int,
        bpm: Int,
        strings: List<Int>,
        description: String,
        subdivisionsPerBeat: Int = 1
    ): PracticePattern {
        val symbols = strings.map { it.toString() }
        return PracticePattern(
            id, PracticeKind.PICKING, title, level, bpm, symbols, symbols.indices.toList(),
            strings, subdivisionsPerBeat, description
        )
    }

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
        return source.sortedWith(
            compareBy<PracticePattern>({ it.level }, { it.difficultyScore }, { it.bpm }, { it.id })
        )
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
