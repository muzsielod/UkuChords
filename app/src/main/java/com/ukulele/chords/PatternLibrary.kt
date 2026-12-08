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
        if (kind == PracticeKind.STRUMMING) require(symbols.size % subdivisionsPerBeat == 0)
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
    val beatsPerMeasure: Int get() = symbols.size / subdivisionsPerBeat
    val timeSignature: String get() = "$beatsPerMeasure/4"
    val fingerSequence: List<String>
        get() = if (kind == PracticeKind.PICKING) stringSequence.map(::fingerForString) else emptyList()

    private fun fingerForString(stringNumber: Int): String = when (stringNumber) {
        4 -> "P"
        3 -> "I"
        2 -> "M"
        1 -> "A"
        else -> error("Invalid ukulele string number: $stringNumber")
    }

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
    // P-I-M-A means thumb, index, middle, ring; these drills keep recognition on open strings.
    private val PICKING = listOf(
        pick("pick-4-3-2-1", "P-I-M-A forward roll", 1, 70, listOf(4, 3, 2, 1),
            "One open string per beat: thumb on 4, then index 3, middle 2, ring 1"),
        pick("pick-1-2-3-4", "A-M-I-P reverse roll", 1, 70, listOf(1, 2, 3, 4),
            "Reverse the roll one open string per beat: ring, middle, index, thumb"),
        pick("pick-4-3-2-3", "P-I-M-I return", 2, 72, listOf(4, 3, 2, 3),
            "A common four-note roll: thumb, index, middle, then index back"),
        pick("pick-4-2-3-2", "P-M-I-M return", 2, 72, listOf(4, 2, 3, 2),
            "Use thumb on string 4 and alternate middle/index across strings 2 and 3"),
        pick("pick-4-3-2-3-repeat", "P-I-M-I eighth-note roll", 2, 68,
            listOf(4, 3, 2, 3, 4, 3, 2, 3),
            "Repeat the four-finger roll twice, evenly on eighth notes", subdivisionsPerBeat = 2),
        pick("pick-4-2-3-1", "P-M-I-A arpeggio", 3, 76, listOf(4, 2, 3, 1),
            "Pick thumb, middle, index, ring across the open strings"),
        pick("pick-4-1-2-3", "P-A-M-I reverse arpeggio", 3, 74, listOf(4, 1, 2, 3),
            "Leap from the thumb to the ring finger, then return through middle and index"),
        pick("pick-4-2-3-2-repeat", "P-M-I-M eighth-note roll", 3, 72,
            listOf(4, 2, 3, 2, 4, 2, 3, 2),
            "Repeat the thumb-middle-index-middle roll twice", subdivisionsPerBeat = 2),
        pick("pick-4-3-2-1-2-3-2-1", "P-I-M-A wave", 3, 72,
            listOf(4, 3, 2, 1, 2, 3, 2, 1),
            "Roll from thumb to ring, then back toward the thumb on eighth notes",
            subdivisionsPerBeat = 2),
        pick("pick-4-2-4-1", "P-M-P-A bass return", 4, 78, listOf(4, 2, 4, 1),
            "Return to the thumb string between middle and ring-finger notes"),
        pick("pick-4-3-4-2", "Alternating-thumb bass", 4, 74, listOf(4, 3, 4, 2),
            "Alternate the thumb between the two low ukulele strings, then play the middle string"),
        pick("pick-4-3-4-2-4-3-4-1", "Alternating-thumb eighths", 4, 68,
            listOf(4, 3, 4, 2, 4, 3, 4, 1),
            "Keep the thumb pulse steady while the upper note changes", subdivisionsPerBeat = 2),
        pick("pick-4-3-2-3-2-3", "Three-quarter waltz roll", 4, 72,
            listOf(4, 3, 2, 3, 2, 3),
            "A 3/4 fingerstyle roll: thumb on beat one, then index and middle on eighth notes",
            subdivisionsPerBeat = 2),
        pick("pick-4-3-2-1-2-3", "Six-note arpeggio return", 5, 78,
            listOf(4, 3, 2, 1, 2, 3),
            "Play a longer arpeggio down the strings and back up"),
        pick("pick-4-2-3-1-repeat", "P-M-I-A two-bar roll", 5, 80,
            listOf(4, 2, 3, 1, 4, 2, 3, 1),
            "Repeat the four-finger roll for eight steady quarter-note beats"),
        pick("pick-4-2-3-1-eighths", "P-M-I-A quick roll", 5, 72,
            listOf(4, 2, 3, 1, 4, 2, 3, 1),
            "Repeat the roll twice on eighth notes without losing the pulse", subdivisionsPerBeat = 2)
    )

    // D/U describe standard right-hand rhythm; mono audio grades attacks and timing, not stroke direction.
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
        strum("strum-all-down-eighths", "All-down eighth notes", 2, 68,
            listOf("D", "D", "D", "D", "D", "D", "D", "D"),
            "Play a relaxed downstroke on each eighth-note subdivision"),
        strum("strum-waltz-downbeats", "Waltz downbeats", 2, 84,
            listOf("D", "·", "D", "·", "D", "·"),
            "Three steady downstrokes in a 3/4 waltz"),
        strum("strum-pop-pair", "Pop down-up pairs", 3, 76,
            listOf("D", "·", "D", "U", "D", "·", "D", "U"),
            "Repeat a downbeat downstroke and upbeat upstroke on beats 1–2 and 3–4"),
        strum("strum-offbeat-lift", "Offbeat upstroke lift", 3, 72,
            listOf("D", "·", "U", "·", "D", "·", "U", "·"),
            "Alternate downstrokes on beats 1 and 3 with upstrokes on 2 and 4"),
        strum("strum-waltz-down-up-up", "Waltz down-up-up", 3, 84,
            listOf("D", "·", "U", "·", "U", "·"),
            "A familiar 3/4 waltz motion: down on one, up on two and three"),
        strum("strum-island-basic", "Calypso / island", 3, 72,
            listOf("D", "·", "D", "U", "·", "U", "D", "U"),
            "The common D–D-U–U-D-U groove; keep the rests and upbeats even"),
        strum("strum-waltz-eighths", "Waltz eighth-note flow", 4, 80,
            listOf("D", "U", "D", "U", "D", "U"),
            "Keep alternating eighth notes through all three beats of 3/4"),
        strum("strum-held-upbeat", "Held-beat upstroke", 4, 76,
            listOf("D", "U", "D", "U", "·", "U", "D", "U"),
            "Keep the upstroke flowing after a held third beat"),
        strum("strum-syncopated-one", "Syncopated groove", 4, 76,
            listOf("D", "U", "·", "U", "D", "U", "·", "U"),
            "Accent the offbeat upstrokes while keeping the pulse moving"),
        strum("strum-down-down-up", "Down-down-up variation", 4, 76,
            listOf("D", "·", "D", "U", "U", "·", "D", "U"),
            "Practise the D-D-U-U-D-U stroke sequence with its rests"),
        strum("strum-syncopated-two", "Advanced island groove", 5, 80,
            listOf("D", "·", "U", "·", "D", "U", "·", "U"),
            "Hold the pulse through the rests and syncopated strokes"),
        strum("strum-upbeat-anticipation", "Interrupted D-U groove", 5, 76,
            listOf("D", "U", "·", "D", "U", "·", "D", "U"),
            "Keep a D-U motion, dropping beat two and the upbeat after beat three")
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
        symbols: List<String>, description: String, subdivisionsPerBeat: Int = 2
    ): PracticePattern {
        val events = symbols.mapIndexedNotNull { i, symbol -> if (symbol == "D" || symbol == "U") i else null }
        return PracticePattern(id, PracticeKind.STRUMMING, title, level, bpm, symbols,
            events, emptyList(), subdivisionsPerBeat, description)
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
