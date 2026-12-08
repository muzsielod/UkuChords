package com.ukulele.chords

const val TILE_PENDING = 0
const val TILE_OK = 1
const val TILE_BAD = 2

/** Where the player is in one progression: which chords are done (green), failed (red), and which one is next. */
class ProgressionSession(val progression: Progression) {
    enum class Result { ADVANCED, COMPLETED, FAILED, IGNORED }

    val states = IntArray(progression.chords.size)
    var cur = 0
        private set
    var complete = false
        private set

    fun chord(): Chord = progression.chords[cur]

    /** A strum of the current chord has been judged; [ok] = all four strings were right. */
    fun judged(ok: Boolean): Result {
        if (complete) return Result.IGNORED
        if (!ok) {
            states[cur] = TILE_BAD
            return Result.FAILED
        }
        states[cur] = TILE_OK
        var all = true
        for (s in states) if (s != TILE_OK) all = false
        if (all) {
            complete = true
            return Result.COMPLETED
        }
        val n = nextOpen(cur)
        if (n >= 0) cur = n
        return Result.ADVANCED
    }

    /** Move on to the next chord that is not green yet. False if there is none. */
    fun skip(): Boolean {
        if (complete) return false
        val n = nextOpen(cur)
        if (n < 0) return false
        cur = n
        return true
    }

    /** Jump to chord [i] and practise it again. */
    fun tap(i: Int) {
        if (i < 0 || i >= states.size) return
        complete = false
        states[i] = TILE_PENDING
        cur = i
    }

    fun restart() {
        java.util.Arrays.fill(states, TILE_PENDING)
        cur = 0
        complete = false
    }

    private fun nextOpen(from: Int): Int {
        val n = states.size
        for (k in 1 until n) {
            val i = (from + k) % n
            if (states[i] != TILE_OK) return i
        }
        return -1
    }
}
