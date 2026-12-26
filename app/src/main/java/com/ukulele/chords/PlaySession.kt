package com.ukulele.chords

import java.util.Random

enum class PlayDifficulty(val label: String, val startSeconds: Double, val minimumSeconds: Double, val rampPerHit: Double) {
    BEGINNER("Beginner", 6.0, 3.8, 0.10),
    EASY("Easy", 4.8, 2.8, 0.12),
    NORMAL("Normal", 3.8, 2.0, 0.14),
    HARD("Hard", 3.0, 1.4, 0.16),
    EXPERT("Expert", 2.4, 1.0, 0.18)
}

data class PlaySnapshot(
    val target: Chord?,
    val progress: Double,
    val score: Int,
    val streak: Int,
    val bestStreak: Int,
    val attempts: Int,
    val hits: Int,
    val accuracy: Int,
    val speedSeconds: Double,
    val finished: Boolean
)

/**
 * Time-based state machine for the Play lane. UI animation can call tick() with elapsed
 * seconds; microphone recognition calls submit() with the detected chord title.
 * It deliberately has no Android dependencies and is straightforward to unit test.
 */
class PlaySession(
    private val cards: List<Chord>,
    selectedTitles: Set<String>,
    private val randomSequence: Boolean,
    private val difficulty: PlayDifficulty,
    seed: Long = System.nanoTime()
) {
    private val random = Random(seed)
    private val pool = cards.filter { selectedTitles.isEmpty() || selectedTitles.contains(it.title) }
    private var targetIndex = 0
    private var elapsed = 0.0
    private var score = 0
    private var streak = 0
    private var bestStreak = 0
    private var attempts = 0
    private var hits = 0
    private var finished = false
    private var order = makeOrder()

    private fun makeOrder(): List<Int> {
        if (pool.isEmpty()) return emptyList()
        val indexes = pool.indices.toMutableList()
        if (randomSequence) {
            // Avoid immediate repeats where possible.
            val shuffled = ArrayList<Int>(indexes.size)
            var previous = -1
            while (indexes.isNotEmpty()) {
                val candidates = indexes.filter { it != previous }
                val next = (if (candidates.isEmpty()) indexes else candidates)[random.nextInt(if (candidates.isEmpty()) indexes.size else candidates.size)]
                indexes.remove(next)
                shuffled.add(next)
                previous = next
            }
            return shuffled
        }
        if (randomSequence) java.util.Collections.shuffle(indexes, random)
        return indexes
    }

    private fun target(): Chord? = if (finished || pool.isEmpty() || targetIndex >= order.size) null else pool[order[targetIndex]]

    private fun speed(): Double = (difficulty.startSeconds - hits * difficulty.rampPerHit)
        .coerceAtLeast(difficulty.minimumSeconds)

    fun snapshot(): PlaySnapshot {
        val accuracy = if (attempts == 0) 100 else (hits * 100.0 / attempts).toInt()
        return PlaySnapshot(target(), (elapsed / speed()).coerceIn(0.0, 1.0), score, streak,
            bestStreak, attempts, hits, accuracy, speed(), finished)
    }

    /** Advance the moving target. Returns true when the current target timed out. */
    fun tick(deltaSeconds: Double): Boolean {
        if (finished || target() == null || deltaSeconds <= 0.0) return false
        elapsed += deltaSeconds.coerceAtMost(0.25)
        if (elapsed >= speed()) {
            attempts++
            streak = 0
            targetIndex++
            elapsed = 0.0
            if (targetIndex >= order.size) finished = true
            return true
        }
        return false
    }

    /** A recognised chord only counts when it matches the active target. */
    fun submit(chordTitle: String): Boolean {
        if (finished) return false
        val current = target() ?: return false
        attempts++
        if (current.title != chordTitle) {
            streak = 0
            return false
        }
        hits++
        streak++
        bestStreak = maxOf(bestStreak, streak)
        val timeLeft = (1.0 - elapsed / speed()).coerceIn(0.0, 1.0)
        score += 100 + (streak.coerceAtMost(20) * 5) + (timeLeft * 50).toInt()
        targetIndex++
        elapsed = 0.0
        if (targetIndex >= order.size) finished = true
        return true
    }

    fun restart(): PlaySession = PlaySession(cards, pool.map { it.title }.toSet(), randomSequence, difficulty)
}
