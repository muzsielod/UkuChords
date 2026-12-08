package com.ukulele.chords

import java.util.Random

/** A practice progression of 5-6 chords (built from the chord library, so the fingerings match the Chords tab). */
class Progression(
    val chords: List<Chord>,
    val numerals: List<String>,
    val keyRoot: Int,
    val minor: Boolean,
    val template: Int,
    val score: Double
) {
    val level: Int = Progressions.levelFor(score)
    val keyName: String = Chords.ROOTS[keyRoot] + (if (minor) " minor" else " major")
    val numeralText: String = numerals.joinToString("  \u2013  ")
    val chordText: String = chords.joinToString(" \u2013 ") { it.title }

    /** Stable id (per tuning) used to remember completed progressions. */
    fun id(tuningKey: String): String = tuningKey + "/" + chords.joinToString("-") { it.key }
}

object Progressions {
    private val MAJOR: Map<String, Pair<Int, String>> = mapOf(
        "I" to Pair(0, "maj"), "ii" to Pair(2, "m"), "iii" to Pair(4, "m"), "IV" to Pair(5, "maj"),
        "V" to Pair(7, "maj"), "V7" to Pair(7, "7"), "vi" to Pair(9, "m"), "bVII" to Pair(10, "maj"),
        "I7" to Pair(0, "7"), "IV7" to Pair(5, "7")
    )
    private val MINOR: Map<String, Pair<Int, String>> = mapOf(
        "i" to Pair(0, "m"), "iv" to Pair(5, "m"), "v" to Pair(7, "m"), "V" to Pair(7, "maj"),
        "V7" to Pair(7, "7"), "bIII" to Pair(3, "maj"), "bVI" to Pair(8, "maj"), "bVII" to Pair(10, "maj")
    )

    // Every template has 5 or 6 chords. Keep this order: it is a tie-breaker.
    private val MAJOR_T = arrayOf(
        "I vi IV V I", "I V vi IV I", "I IV V IV I", "I vi ii V I", "I IV I V I", "vi IV I V vi",
        "I vi IV V7 I", "I IV V7 IV I", "ii V7 I vi ii V7", "I V vi IV I V", "I IV V I IV V",
        "I vi IV V I IV", "I iii vi IV V I", "I IV vi V I", "I bVII IV I bVII IV", "I I7 IV IV7 I V7",
        "I vi I vi IV V", "IV I V vi IV", "I vi IV I vi V", "I IV V7 I IV V7",
        "I vi IV I vi IV", "I IV vi IV I", "I I7 IV I I7 IV", "I IV I vi IV I"
    )
    private val MINOR_T = arrayOf(
        "i bVI bIII bVII i", "i iv v i bVI", "i bVII bVI bVII i", "i iv bVII bIII bVI", "i bVI iv V i",
        "i iv i V7 i", "i iv bVI V7 i", "i bVI bIII bVII i bVI", "i iv v i iv V", "i bVII bVI V bVI V",
        "i bVI iv i bVI iv"
    )

    fun levelFor(score: Double): Int = when {
        score < 40.0 -> 1
        score < 50.0 -> 2
        score < 60.0 -> 3
        score < 70.0 -> 4
        else -> 5
    }

    /** Effort to change from one shape to the next: every string that has to move costs 2 + its distance in frets. */
    fun transition(a: IntArray, b: IntArray): Int {
        var c = 0
        for (i in 0 until 4) if (a[i] != b[i]) c += 2 + Math.abs(a[i] - b[i])
        return c
    }

    private fun scoreOf(chords: List<Chord>): Double {
        var sum = 0.0
        var mx = 0.0
        for (c in chords) {
            sum += c.cost
            if (c.cost > mx) mx = c.cost
        }
        var tr = 0
        for (i in 0 until chords.size - 1) tr += transition(chords[i].frets, chords[i + 1].frets)
        return sum / chords.size + 0.5 * mx + tr.toDouble() / (chords.size - 1)
    }

    private fun symbol(q: String): String = if (q == "maj") "" else q

    /** All progressions (every key, major and minor), easiest first. [cards] comes from [Chords.build]. */
    fun build(cards: List<Chord>): List<Progression> {
        val byName = HashMap<String, Chord>()
        for (c in cards) {
            byName[c.title] = c
            for (a in c.aliases) byName[a] = c
        }
        val out = ArrayList<Progression>()
        val seen = HashSet<String>()
        for (pass in 0 until 2) {
            val minor = pass == 1
            val templates = if (minor) MINOR_T else MAJOR_T
            val table = if (minor) MINOR else MAJOR
            for (key in 0 until 12) {
                for (ti in templates.indices) {
                    val nums = templates[ti].split(" ")
                    val chords = ArrayList<Chord>()
                    var ok = true
                    for (n in nums) {
                        val st = table[n]
                        if (st == null) {
                            ok = false
                            break
                        }
                        val c = byName[Chords.ROOTS[(key + st.first) % 12] + symbol(st.second)]
                        if (c == null) {
                            ok = false
                            break
                        }
                        chords.add(c)
                    }
                    if (!ok) continue
                    val sig = chords.joinToString("-") { it.key }
                    if (!seen.add(sig)) continue
                    out.add(Progression(chords, nums, key, minor, ti, scoreOf(chords)))
                }
            }
        }
        return out.sortedWith(Comparator { a, b ->
            if (a.score != b.score) return@Comparator a.score.compareTo(b.score)
            if (a.keyRoot != b.keyRoot) return@Comparator a.keyRoot.compareTo(b.keyRoot)
            if (a.minor != b.minor) return@Comparator if (a.minor) 1 else -1
            a.template.compareTo(b.template)
        })
    }

    /**
     * Practice order: blocks of [block] progressions of similar difficulty (easiest block first), shuffled inside
     * each block so neighbours differ in key and pattern. Returns indices into [progs].
     */
    fun buildOrder(progs: List<Progression>, rnd: Random, block: Int = 6): IntArray {
        val out = ArrayList<Int>(progs.size)
        var last: Progression? = null
        var start = 0
        while (start < progs.size) {
            val end = minOf(progs.size, start + block)
            val pool = ArrayList<Int>()
            for (i in start until end) pool.add(i)
            java.util.Collections.shuffle(pool, rnd)
            while (pool.isNotEmpty()) {
                var pick = -1
                val l = last
                if (l != null) {
                    for (k in pool.indices) {
                        val p = progs[pool[k]]
                        if ((p.keyRoot != l.keyRoot || p.minor != l.minor) && p.template != l.template) { pick = k; break }
                    }
                    if (pick < 0) for (k in pool.indices) {
                        if (progs[pool[k]].keyRoot != l.keyRoot) { pick = k; break }
                    }
                }
                if (pick < 0) pick = 0
                val idx = pool.removeAt(pick)
                out.add(idx)
                last = progs[idx]
            }
            start = end
        }
        return out.toIntArray()
    }
}
