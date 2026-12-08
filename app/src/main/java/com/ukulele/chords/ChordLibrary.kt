package com.ukulele.chords

import java.util.Random

/** Note helpers. MIDI numbers: C4 = 60, A4 = 69. */
object Notes {
    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    fun name(midi: Int): String = NAMES[((midi % 12) + 12) % 12]
    fun withOctave(midi: Int): String = name(midi) + (midi / 12 - 1)
    fun freq(midi: Int): Double = 440.0 * Math.pow(2.0, (midi - 69) / 12.0)
}

/** A tuning = open-string MIDI notes, ordered like a chord diagram: 4th string (G) ... 1st string (A). */
class Tuning(val label: String, val midi: IntArray)

object Tunings {
    val PRESETS: List<Tuning> = listOf(
        Tuning("Standard GCEA (high G)", intArrayOf(67, 60, 64, 69)),
        Tuning("Standard, low G (G3 C4 E4 A4)", intArrayOf(55, 60, 64, 69)),
        Tuning("Baritone DGBE", intArrayOf(50, 55, 59, 64)),
        Tuning("D tuning ADF#B", intArrayOf(69, 62, 66, 71))
    )

    fun key(m: IntArray): String = m.joinToString(",")

    fun parse(s: String?): IntArray? {
        if (s == null) return null
        val parts = s.split(",")
        if (parts.size != 4) return null
        val out = IntArray(4)
        for (i in 0 until 4) {
            val v = parts[i].trim().toIntOrNull() ?: return null
            if (v < 36 || v > 96) return null
            out[i] = v
        }
        return out
    }

    fun label(m: IntArray): String {
        for (p in PRESETS) if (p.midi.contentEquals(m)) return p.label
        return "Custom (" + m.joinToString(" ") { Notes.withOctave(it) } + ")"
    }
}

class Quality(
    val id: String,
    val symbol: String,
    val longName: String,
    val required: IntArray,
    val optional: IntArray,
    val complexity: Int,
    val extended: Boolean = false,
    val need: Int = 0
)

class Chord(
    val rootPc: Int,
    val quality: Quality,
    val frets: IntArray,
    val cost: Double,
    val score: Double,
    val aliases: List<String>,
    val fingers: IntArray,
    val baseFret: Int,
    val fretCount: Int
) {
    val key: String = frets.joinToString("")
    val title: String = Chords.ROOTS[rootPc] + quality.symbol
    val level: Int = Chords.levelFor(score)

    val longName: String
        get() {
            var s = Chords.ROOTS[rootPc] + " " + quality.longName
            val alt = Chords.ALT_ROOTS[rootPc]
            if (alt.isNotEmpty()) s += "  (" + alt + " " + quality.longName + ")"
            return s
        }
}

private class Entry(val root: Int, val qi: Int, val frets: IntArray, val cost: Double)
private class Run(val from: Int, val to: Int, val fret: Int)

object Chords {
    const val MAX_FRET = 9
    private const val W_FINGER = 10.0
    private const val W_SPAN = 2.5
    private const val W_POS = 3.0
    private const val W_CPLX = 1.5
    private val BARRE = doubleArrayOf(0.0, 0.0, 4.0, 10.0, 12.0)

    val ROOTS = arrayOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
    val ALT_ROOTS = arrayOf("", "Db", "", "D#", "", "", "Gb", "", "G#", "", "A#", "")

    private val LEVEL_NAMES = arrayOf("", "Beginner", "Easy", "Intermediate", "Advanced", "Expert")
    fun levelName(level: Int): String = LEVEL_NAMES[level]
    fun levelFor(score: Double): Int = when {
        score < 20.0 -> 1
        score < 30.0 -> 2
        score < 40.0 -> 3
        score < 50.0 -> 4
        else -> 5
    }

    // Keep this order: it is used as a tie-breaker when several names share one fingering.
    val QUALITIES: List<Quality> = listOf(
        Quality("maj", "", "major", intArrayOf(0, 4, 7), intArrayOf(), 0),
        Quality("m", "m", "minor", intArrayOf(0, 3, 7), intArrayOf(), 0),
        Quality("7", "7", "dominant 7th", intArrayOf(4, 10), intArrayOf(0, 7), 2, false, 3),
        Quality("m7", "m7", "minor 7th", intArrayOf(0, 3, 7, 10), intArrayOf(), 2),
        Quality("maj7", "maj7", "major 7th", intArrayOf(0, 4, 7, 11), intArrayOf(), 3),
        Quality("6", "6", "major 6th", intArrayOf(0, 4, 7, 9), intArrayOf(), 3),
        Quality("m6", "m6", "minor 6th", intArrayOf(0, 3, 7, 9), intArrayOf(), 4),
        Quality("sus2", "sus2", "suspended 2nd", intArrayOf(0, 2, 7), intArrayOf(), 2),
        Quality("sus4", "sus4", "suspended 4th", intArrayOf(0, 5, 7), intArrayOf(), 2),
        Quality("add9", "add9", "added 9th", intArrayOf(0, 2, 4, 7), intArrayOf(), 3),
        Quality("dim", "dim", "diminished", intArrayOf(0, 3, 6), intArrayOf(), 4),
        Quality("aug", "aug", "augmented", intArrayOf(0, 4, 8), intArrayOf(), 4),
        Quality("7sus4", "7sus4", "7th suspended 4th", intArrayOf(0, 5, 7, 10), intArrayOf(), 4),
        Quality("madd9", "m(add9)", "minor added 9th", intArrayOf(0, 2, 3, 7), intArrayOf(), 4),
        Quality("mMaj7", "m(maj7)", "minor-major 7th", intArrayOf(0, 3, 7, 11), intArrayOf(), 6),
        Quality("dim7", "dim7", "diminished 7th", intArrayOf(0, 3, 6, 9), intArrayOf(), 5),
        Quality("m7b5", "m7b5", "half-diminished", intArrayOf(0, 3, 6, 10), intArrayOf(), 5),
        Quality("9", "9", "dominant 9th", intArrayOf(0, 4, 10, 2), intArrayOf(7), 5, true),
        Quality("m9", "m9", "minor 9th", intArrayOf(0, 3, 10, 2), intArrayOf(7), 6, true),
        Quality("maj9", "maj9", "major 9th", intArrayOf(0, 4, 11, 2), intArrayOf(7), 6, true),
        Quality("6/9", "6/9", "6th add 9", intArrayOf(0, 4, 9, 2), intArrayOf(7), 6, true),
        Quality("7#5", "7#5", "augmented 7th", intArrayOf(0, 4, 8, 10), intArrayOf(), 6),
        Quality("7b5", "7b5", "7th flat 5", intArrayOf(0, 4, 6, 10), intArrayOf(), 6),
        Quality("7b9", "7b9", "7th flat 9", intArrayOf(0, 4, 10, 1), intArrayOf(7), 7, true),
        Quality("7#9", "7#9", "7th sharp 9", intArrayOf(0, 4, 10, 3), intArrayOf(7), 7, true),
        Quality("11", "11", "dominant 11th", intArrayOf(0, 10, 2, 5), intArrayOf(7), 7, true),
        Quality("13", "13", "dominant 13th", intArrayOf(0, 4, 10, 9), intArrayOf(2, 7), 7, true)
    )

    // ---------------------------------------------------------------- difficulty

    private fun span(f: IntArray): Int {
        var mn = 99
        var mx = 0
        var any = false
        for (x in f) if (x > 0) {
            any = true
            if (x < mn) mn = x
            if (x > mx) mx = x
        }
        return if (any) mx - mn else 0
    }

    /** Fingering cost: fingers, barres, stretch and position up the neck. Lower = easier. */
    fun cost(f: IntArray): Double {
        var mn = 99
        var mx = 0
        var any = false
        for (x in f) if (x > 0) {
            any = true
            if (x < mn) mn = x
            if (x > mx) mx = x
        }
        if (!any) return 0.0
        var c = 0.0
        var i = 0
        while (i < 4) {
            if (f[i] > 0) {
                var j = i
                while (j + 1 < 4 && f[j + 1] == f[i]) j++
                c += W_FINGER
                val len = j - i + 1
                if (len >= 2) c += BARRE[len]
                i = j + 1
            } else {
                i++
            }
        }
        c += W_SPAN * (mx - mn)
        if (mn > 3) c += W_POS * (mn - 3)
        if (mx > 7) c += W_POS * (mx - 7)
        return c
    }

    private fun code(f: IntArray): Int = ((f[0] * 10 + f[1]) * 10 + f[2]) * 10 + f[3]

    private fun bit(midi: Int): Int = 1 shl (midi % 12)

    private fun search(
        tuning: IntArray, reqMask: Int, allowedMask: Int, need: Int,
        banned: Set<Int>, maxSpan: Int
    ): IntArray? {
        val lists = Array(4) { s ->
            val l = ArrayList<Int>()
            for (f in 0..MAX_FRET) if (((allowedMask shr ((tuning[s] + f) % 12)) and 1) == 1) l.add(f)
            l.toIntArray()
        }
        var best: IntArray? = null
        var bestCost = 0.0
        var bestSum = 0
        val fr = IntArray(4)
        for (a in lists[0]) for (b in lists[1]) for (c in lists[2]) for (d in lists[3]) {
            fr[0] = a; fr[1] = b; fr[2] = c; fr[3] = d
            val mask = bit(tuning[0] + a) or bit(tuning[1] + b) or bit(tuning[2] + c) or bit(tuning[3] + d)
            if ((mask and reqMask) != reqMask) continue
            if (Integer.bitCount(mask) < need) continue
            if (banned.contains(code(fr))) continue
            if (span(fr) > maxSpan) continue
            val cst = cost(fr)
            val sum = a + b + c + d
            if (best == null || cst < bestCost || (cst == bestCost && sum < bestSum)) {
                best = fr.clone(); bestCost = cst; bestSum = sum
            }
        }
        return best
    }

    private fun voicing(tuning: IntArray, root: Int, q: Quality, banned: Set<Int>): IntArray? {
        var reqMask = 0
        for (i in q.required) reqMask = reqMask or (1 shl ((root + i) % 12))
        var allowed = reqMask
        for (i in q.optional) allowed = allowed or (1 shl ((root + i) % 12))
        val need = if (q.need > 0) q.need else Integer.bitCount(reqMask)
        for (maxSpan in intArrayOf(3, 4, 12)) {
            val r = search(tuning, reqMask, allowed, need, banned, maxSpan)
            if (r != null) return r
        }
        return null
    }

    // ---------------------------------------------------------------- fingers

    private fun assignFingers(f: IntArray, baseFret: Int): IntArray {
        val out = IntArray(4)
        val runs = ArrayList<Run>()
        var i = 0
        while (i < 4) {
            if (f[i] > 0) {
                var j = i
                while (j + 1 < 4 && f[j + 1] == f[i]) j++
                runs.add(Run(i, j, f[i]))
                i = j + 1
            } else {
                i++
            }
        }
        val sorted = runs.sortedWith(compareBy<Run>({ it.fret }, { it.from }))
        for (rank in sorted.indices) {
            val run = sorted[rank]
            var finger = rank + 1
            if (sorted.size == 1) finger = if (run.to > run.from) 1 else (run.fret - baseFret + 1).coerceIn(1, 4)
            for (s in run.from..run.to) out[s] = finger
        }
        return out
    }

    // ---------------------------------------------------------------- library

    /** Builds every chord (as its easiest practical fingering) for the given tuning, easiest first. */
    fun build(tuning: IntArray): List<Chord> {
        val entries = ArrayList<Entry>()
        val strictShapes = HashSet<Int>()
        for (r in 0 until 12) for (qi in QUALITIES.indices) {
            val q = QUALITIES[qi]
            if (q.extended) continue
            val f = voicing(tuning, r, q, emptySet()) ?: continue
            entries.add(Entry(r, qi, f, cost(f)))
            strictShapes.add(code(f))
        }
        for (r in 0 until 12) for (qi in QUALITIES.indices) {
            val q = QUALITIES[qi]
            if (!q.extended) continue
            val f = voicing(tuning, r, q, strictShapes) ?: continue
            entries.add(Entry(r, qi, f, cost(f)))
        }
        val groups = LinkedHashMap<Int, ArrayList<Entry>>()
        for (e in entries) groups.getOrPut(code(e.frets)) { ArrayList() }.add(e)

        val cards = ArrayList<Chord>()
        for ((_, list) in groups) {
            val sorted = list.sortedWith(compareBy<Entry>({ QUALITIES[it.qi].complexity }, { it.qi }, { it.root }))
            val p = sorted[0]
            val pq = QUALITIES[p.qi]
            val aliases = ArrayList<String>()
            for (k in 1 until sorted.size) aliases.add(ROOTS[sorted[k].root] + QUALITIES[sorted[k].qi].symbol)
            var mn = 99
            var mx = 0
            for (x in p.frets) if (x > 0) {
                if (x < mn) mn = x
                if (x > mx) mx = x
            }
            val baseFret = if (mx <= 5) 1 else mn
            val fretCount = maxOf(5, mx - baseFret + 1)
            cards.add(
                Chord(
                    p.root, pq, p.frets, p.cost, p.cost + W_CPLX * pq.complexity, aliases,
                    assignFingers(p.frets, baseFret), baseFret, fretCount
                )
            )
        }
        return cards.sortedWith(Comparator { a, b ->
            if (a.score != b.score) return@Comparator a.score.compareTo(b.score)
            val sa = a.frets.sum()
            val sb = b.frets.sum()
            if (sa != sb) return@Comparator sa.compareTo(sb)
            for (i in 0 until 4) if (a.frets[i] != b.frets[i]) return@Comparator a.frets[i].compareTo(b.frets[i])
            0
        })
    }

    /**
     * Session order: difficulty blocks of [block] chords (easiest first); inside a block the order is random,
     * but neighbours avoid sharing a root or quality (so not C -> C7 -> Cmaj7, more like C -> Am -> F).
     * Returns indices into [cards].
     */
    fun buildOrder(cards: List<Chord>, rnd: Random, block: Int = 8): IntArray {
        val out = ArrayList<Int>(cards.size)
        var last: Chord? = null
        var start = 0
        while (start < cards.size) {
            val end = minOf(cards.size, start + block)
            val pool = ArrayList<Int>()
            for (i in start until end) pool.add(i)
            java.util.Collections.shuffle(pool, rnd)
            while (pool.isNotEmpty()) {
                var pick = -1
                val l = last
                if (l != null) {
                    for (k in pool.indices) {
                        val c = cards[pool[k]]
                        if (c.rootPc != l.rootPc && c.quality.id != l.quality.id) { pick = k; break }
                    }
                    if (pick < 0) for (k in pool.indices) {
                        if (cards[pool[k]].rootPc != l.rootPc) { pick = k; break }
                    }
                }
                if (pick < 0) pick = 0
                val idx = pool.removeAt(pick)
                out.add(idx)
                last = cards[idx]
            }
            start = end
        }
        return out.toIntArray()
    }
}
