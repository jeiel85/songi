package com.jeiel85.songi.core

import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.random.Random

const val NONE = -1
/** Honey: comes off with any group it touches, and makes the first fruit it meets in the basket one kind bigger. */
const val HONEY = 20
/** A dry knot: matches nothing; comes off only when nothing holds it. */
const val KNOT = 21
/** A fruit in the sling that is of every kind. */
const val RAINBOW = 22

/** A place on the vine. */
data class Spot(val row: Int, val col: Int)

/** The vine: rows of fruit in a honeycomb, row 0 on the branch. `slide` is how far the rows still have to come down after a new one grew above. */
class Vine private constructor(private val rows: ArrayList<Line>) {
    private class Line(val odd: Boolean, val cells: IntArray) { fun copy() = Line(odd, cells.copyOf()) }
    constructor() : this(ArrayList())
    var slide = 0f
    val size get() = rows.size
    /** All rows in words: for each whether it is set in by half (1), and what hangs there. */
    val line get() = rows.joinToString("/") { "${if (it.odd) 1 else 0},${it.cells.joinToString(",")}" }
    companion object {
        fun read(line: String): Vine? {
            val rows = ArrayList<Line>(); if (line.isEmpty()) return Vine()
            for (l in line.split("/")) {
                val n = l.split(",").map { it.toIntOrNull() ?: return null }; val odd = n[0] == 1; if (n[0] !in 0..1 || n.size != 1 + if (odd) Rules.COLS - 1 else Rules.COLS) return null
                if (rows.size > 60 || rows.lastOrNull()?.odd == odd || n.drop(1).any { it != NONE && it !in Fruit.entries.indices && it != HONEY && it != KNOT }) return null
                rows += Line(odd, n.drop(1).toIntArray())
            }
            return Vine(rows)
        }
    }
    fun copy() = Vine(ArrayList(rows.map { it.copy() })).also { it.slide = slide }
    fun odd(r: Int) = if (r < rows.size) rows[r].odd else if (rows.isEmpty()) r % 2 == 1 else rows.last().odd != ((r - rows.size + 1) % 2 == 1)
    fun wide(r: Int) = if (odd(r)) Rules.COLS - 1 else Rules.COLS
    operator fun get(r: Int, c: Int) = if (r in rows.indices && c in rows[r].cells.indices) rows[r].cells[c] else NONE
    operator fun set(r: Int, c: Int, v: Int) { while (rows.size <= r) { val o = odd(rows.size); rows += Line(o, IntArray(if (o) Rules.COLS - 1 else Rules.COLS) { NONE }) }; rows[r].cells[c] = v }
    fun x(r: Int, c: Int) = Rules.R + c + if (odd(r)) .5f else 0f
    fun y(r: Int) = Rules.TOP - Rules.R - r * Rules.ROW + slide
    inline fun each(f: (Int, Int, Int) -> Unit) { for (r in 0 until size) for (c in 0 until wide(r)) { val v = this[r, c]; if (v != NONE) f(r, c, v) } }
    val count: Int get() { var n = 0; each { _, _, _ -> n++ }; return n }
    val lowest: Float get() { for (r in size - 1 downTo 0) if (rows[r].cells.any { it != NONE }) return y(r); return Rules.TOP }
    val kinds: Set<Int> get() = HashSet<Int>().also { s -> each { _, _, v -> if (v < HONEY) s += v } }

    fun near(r: Int, c: Int): List<Spot> {
        val o = if (odd(r)) 0 else -1
        return listOf(Spot(r, c - 1), Spot(r, c + 1), Spot(r - 1, c + o), Spot(r - 1, c + o + 1), Spot(r + 1, c + o), Spot(r + 1, c + o + 1)).filter { it.row >= 0 && it.col in 0 until wide(it.row) }
    }
    /** All fruit of kind `v` that hang together with this place. */
    fun group(from: Spot, v: Int): Set<Spot> {
        val seen = LinkedHashSet<Spot>().also { it += from }; val todo = ArrayDeque(listOf(from))
        while (todo.isNotEmpty()) { val s = todo.removeFirst(); for (n in near(s.row, s.col)) if (this[n.row, n.col] == v && seen.add(n)) todo += n }
        return seen
    }
    /** What nothing holds any more. */
    fun loose(): List<Spot> {
        val held = HashSet<Spot>(); val todo = ArrayDeque<Spot>()
        if (size > 0) for (c in 0 until wide(0)) if (this[0, c] != NONE) { val s = Spot(0, c); held += s; todo += s }
        while (todo.isNotEmpty()) { val s = todo.removeFirst(); for (n in near(s.row, s.col)) if (this[n.row, n.col] != NONE && held.add(n)) todo += n }
        return ArrayList<Spot>().also { l -> each { r, c, _ -> if (Spot(r, c) !in held) l += Spot(r, c) } }
    }
    /** The fruit that a ball at x, y touches, or null. */
    fun touched(x: Float, y: Float, reach: Float): Spot? {
        var best: Spot? = null; var d = reach
        val r0 = ((Rules.TOP - Rules.R + slide - y) / Rules.ROW).roundToInt()
        for (r in maxOf(0, r0 - 1)..minOf(size - 1, r0 + 1)) for (c in 0 until wide(r)) if (this[r, c] != NONE) { val e = hypot(x(r, c) - x, y(r) - y); if (e < d) { d = e; best = Spot(r, c) } }
        return best
    }
    /** The free place nearest to x, y that hangs on something. */
    fun berth(x: Float, y: Float): Spot? {
        var best: Spot? = null; var d = 1e9f
        for (r in 0..size) for (c in 0 until wide(r)) if (this[r, c] == NONE && (r == 0 || near(r, c).any { this[it.row, it.col] != NONE })) { val e = hypot(x(r, c) - x, y(r) - y); if (e < d) { d = e; best = Spot(r, c) } }
        return best
    }
    /** A new row grows on the branch and pushes the others down. */
    fun grow(line: IntArray) { rows.add(0, Line(!(rows.firstOrNull()?.odd ?: true), line)); slide += Rules.ROW; while (rows.isNotEmpty() && rows.last().cells.all { it == NONE }) rows.removeAt(rows.size - 1) }
    fun nextWide() = if (!(rows.firstOrNull()?.odd ?: true)) Rules.COLS - 1 else Rules.COLS
    fun trim() { while (rows.isNotEmpty() && rows.last().cells.all { it == NONE }) rows.removeAt(rows.size - 1) }

    /** A row to come: fruits like to grow beside their own kind, so that there is something to match. */
    fun sprout(stage: Int, rng: Random, honey: Float): IntArray {
        val wide = nextWide(); val odd = wide < Rules.COLS; val line = IntArray(wide); val kinds = Rules.kinds(stage)
        for (c in 0 until wide) {
            val below = if (size > 0) listOf(c + if (odd) 0 else -1, c + if (odd) 1 else 0).map { this[0, it] }.filter { it in 0 until HONEY } else emptyList(); val left = if (c > 0) line[c - 1] else NONE
            val roll = rng.nextFloat()
            line[c] = when {
                roll < honey -> HONEY
                stage >= 4 && roll < honey + Rules.knots(stage) -> KNOT
                left in 0 until HONEY && rng.nextFloat() < .32f -> left
                below.isNotEmpty() && rng.nextFloat() < .22f -> below[rng.nextInt(below.size)]
                // (Small kinds are commoner.)
                else -> minOf(rng.nextInt(kinds), rng.nextInt(kinds + 1)).coerceAtMost(kinds - 1)
            }
        }
        return line
    }
}
