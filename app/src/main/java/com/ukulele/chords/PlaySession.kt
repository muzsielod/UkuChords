package com.ukulele.chords

import java.util.Random

enum class PlayDifficulty(val label: String, val startSeconds: Double, val minimumSeconds: Double, val rampPerHit: Double) {
    BEGINNER("Beginner", 6.0, 3.8, 0.10),
    EASY("Easy", 4.8, 2.8, 0.12),
    NORMAL("Normal", 3.8, 2.0, 0.14),
    HARD("Hard", 3.0, 1.4, 0.16),
    EXPERT("Expert", 2.4, 1.0, 0.18)
}

data class PlayTarget(val title: String, val midi: Int? = null, val chord: Chord? = null)

data class PlaySnapshot(
    val target: PlayTarget?,
    val progress: Double,
    val score: Int,
    val streak: Int,
    val bestStreak: Int,
    val attempts: Int,
    val hits: Int,
    val accuracy: Int,
    val speedSeconds: Double,
    val comboMultiplier: Int,
    val lastHitPoints: Int,
    val finished: Boolean
)

/** Time-based game engine; UI advances it with tick() and submits microphone detections. */
class PlaySession(
    private val cards: List<Chord>,
    selectedTitles: Set<String>,
    private val randomSequence: Boolean,
    private val difficulty: PlayDifficulty,
    private val noteMode: Boolean = false,
    tuning: IntArray = Tunings.PRESETS[0].midi,
    seed: Long = System.nanoTime(),
    learnedTitles: Set<String> = emptySet(),
    learnedOnly: Boolean = false
) {
    private val random = Random(seed)
    private val pool = cards.filter {
        (selectedTitles.isEmpty() || selectedTitles.contains(it.title)) &&
            (!learnedOnly || learnedTitles.contains(it.title))
    }
    private val openStrings = tuning.clone()
    private val noteTargets: List<PlayTarget> = if (!noteMode) emptyList() else {
        val notes = sortedSetOf<Int>()
        for (open in openStrings) for (fret in 0..5) notes.add(open + fret)
        notes.map { PlayTarget(Notes.withOctave(it), it, null) }
    }
    private val targetCount = if (noteMode) noteTargets.size else pool.size
    private var targetIndex = 0
    private var elapsed = 0.0
    private var score = 0
    private var streak = 0
    private var bestStreak = 0
    private var attempts = 0
    private var hits = 0
    private var lastHitPoints = 0
    private var finished = false
    private val order = makeOrder()

    private fun makeOrder(): List<Int> {
        val indexes = (0 until targetCount).toMutableList()
        if (!randomSequence) return indexes
        val shuffled = ArrayList<Int>(indexes.size)
        var previous = -1
        while (indexes.isNotEmpty()) {
            val candidates = indexes.filter { it != previous }
            val source = if (candidates.isEmpty()) indexes else candidates
            val next = source[random.nextInt(source.size)]
            indexes.remove(next)
            shuffled.add(next)
            previous = next
        }
        return shuffled
    }

    private fun target(): PlayTarget? {
        if (finished || targetIndex >= order.size) return null
        val index = order[targetIndex]
        return if (noteMode) noteTargets[index] else pool[index].let { PlayTarget(it.title, null, it) }
    }

    private fun speed(): Double = (difficulty.startSeconds - hits * difficulty.rampPerHit)
        .coerceAtLeast(difficulty.minimumSeconds)

    fun snapshot(): PlaySnapshot {
        val accuracy = if (attempts == 0) 100 else (hits * 100.0 / attempts).toInt()
        return PlaySnapshot(target(), (elapsed / speed()).coerceIn(0.0, 1.0), score, streak,
            bestStreak, attempts, hits, accuracy, speed(),
            (1 + (streak / 5)).coerceAtMost(5), lastHitPoints, finished)
    }

    /** Advance the moving target. Returns true when the current target timed out. */
    fun tick(deltaSeconds: Double): Boolean {
        if (finished || target() == null || deltaSeconds <= 0.0) return false
        elapsed += deltaSeconds.coerceAtMost(0.25)
        if (elapsed >= speed()) {
            attempts++
            streak = 0
            lastHitPoints = 0
            advance()
            return true
        }
        return false
    }

    fun submit(chordTitle: String): Boolean {
        if (noteMode || finished) return false
        val current = target() ?: return false
        attempts++
        val expected = current.chord
        if (expected == null || (expected.title != chordTitle && !expected.aliases.contains(chordTitle))) {
            streak = 0
            lastHitPoints = 0
            return false
        }
        return acceptHit()
    }

    fun submitNote(midi: Int): Boolean {
        if (!noteMode || finished) return false
        val current = target() ?: return false
        attempts++
        if (current.midi != midi) {
            streak = 0
            return false
        }
        return acceptHit()
    }

    private fun acceptHit(): Boolean {
        hits++
        streak++
        bestStreak = maxOf(bestStreak, streak)
        val timeLeft = (1.0 - elapsed / speed()).coerceIn(0.0, 1.0)
        val speedBonus = when {
            timeLeft >= 0.70 -> 75
            timeLeft >= 0.35 -> 35
            else -> 0
        }
        val streakBonus = streak.coerceAtMost(20) * 5
        val multiplier = (1 + (streak / 5)).coerceAtMost(5)
        lastHitPoints = (100 + speedBonus + streakBonus) * multiplier
        score += lastHitPoints
        advance()
        return true
    }

    private fun advance() {
        targetIndex++
        elapsed = 0.0
        if (targetIndex >= order.size) finished = true
    }

    fun restart(): PlaySession = PlaySession(
        cards, pool.map { it.title }.toSet(), randomSequence, difficulty, noteMode, openStrings,
        learnedTitles = pool.map { it.title }.toSet(), learnedOnly = false
    )
}
