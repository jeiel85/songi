package com.jeiel85.songi.core

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** A fruit is 1 across and the board is nine of them wide; heights are counted downward from the vine. Times are in seconds; it goes in ticks. */
const val TICKS = 120
const val COLS = 9
const val WIDE = 9f
/** Fruits hang like a honeycomb: rows lie this far apart, and every other row is half a fruit to the side and one fruit shorter. */
const val ROW = .8660254f
/** A fruit hanging in this row or lower ends the run: the rows above it are in play. (Two more are kept, for what hangs too low.) */
const val LIMIT = 13
const val ROWS = LIMIT + 2
/** Where the fruit to be shot waits, and how fast it flies. */
const val FROM_X = WIDE / 2
const val FROM_Y = .5f + (LIMIT + 1.3f) * ROW
const val FLY = 17f
/** A flying fruit has met another when their middles are this near (a little less than a fruit, so that it slips through a gap one fruit wide). */
const val TOUCH = .86f
/** How far to the side a shot may lean, from straight up. */
const val LEAN = 1.36f
/** The kinds of fruit, how many of a kind have to hang together to be picked, and how long a cleared vine stays empty before the next comes. */
const val KINDS = 6
const val MATCH = 3
const val PAUSE = 1.1f

/** How many kinds of fruit a level has, how many rows hang at its start, and how many shots that pick nothing it takes for the vine to come down a row. */
fun kinds(level: Int) = min(3 + level / 2, KINDS)
fun rows(level: Int) = min(5 + (level - 1) / 2, 8)
fun allowed(level: Int) = max(4, 6 - (level - 1) / 3)

/** What a tick did. */
const val BOUNCED = 1
const val LANDED = 2
const val POPPED = 4
const val DROPPED = 8
const val PUSHED = 16
const val CLEARED = 32
const val FILLED = 64
const val OVER = 128

/** A fruit that was picked or fell: where it hung, and its kind. */
class Spot(val row: Int, val col: Int, val kind: Int, val x: Float, val y: Float)
/** The way a shot would go: the points of its path (the sling, where it turns at a wall, the place it comes to hang) and that place. */
class Guide { val xs = FloatArray(12); val ys = FloatArray(12); var points = 0; var row = -1; var col = -1 }

/**
 * A vine with fruit, and the sling below it. `shoot` sends the fruit on the sling off toward where a finger is (seen from the sling); it flies straight, turns at the side walls,
 * and comes to hang in the free place nearest to where it met the vine or a fruit. Three or more of a kind hanging together are picked, and whatever then hangs from nothing falls.
 * Shots that pick nothing are counted, and after so many the vine comes down a row. A cleared vine is followed by the next level's; a fruit as low as the limit ends the run.
 * `start` is the level to begin at.
 */
class Vine(seed: Int, start: Int = 1, down: Int = 0) {
    private val rng = Random(seed)
    /** What hangs where: the kind, or -1. (A short row's last place is never used.) */
    val cells = Array(ROWS) { IntArray(COLS) { -1 } }
    /** 0 if the top row is a long one, 1 if it is a short one. */
    var shift = 0; private set
    var level = start; private set
    var score = 0; private set
    /** The fruit on the sling and the one after it. */
    var now = 0; private set
    var next = 0; private set
    /** Shots since the vine last came down (or the level began) that picked nothing. */
    var misses = 0; private set
    var shots = 0; private set
    var ended = false; private set
    /** The kind of the fruit in the air (-1 if none), and where it is. */
    var flying = -1; private set
    var fx = FROM_X; private set
    var fy = FROM_Y; private set
    private var vx = 0f; private var vy = 0f
    /** Seconds until the next level's vine comes (0 unless this one was just cleared). */
    var wait = 0f; private set
    /** Where the last fruit came to hang, and what was picked and what fell because of it. */
    var row = -1; private set
    var col = -1; private set
    val popped = ArrayList<Spot>()
    val dropped = ArrayList<Spot>()
    private val mark = BooleanArray(ROWS * COLS); private val stack = IntArray(ROWS * COLS); private val flight = FloatArray(4)

    // (`down`: the vine has come down so many rows already. For trying out what happens low down, in the tests and the checking script.)
    init { fill(); repeat(down) { push() } }

    fun wide(r: Int) = (r + shift) and 1 == 0
    fun count(r: Int) = if (wide(r)) COLS else COLS - 1
    /** Where the middle of a place is. */
    fun x(r: Int, c: Int) = c + if (wide(r)) .5f else 1f
    fun y(r: Int) = .5f + r * ROW
    /** How many more shots may pick nothing before the vine comes down a row. */
    val left get() = allowed(level) - misses

    /** The places a place touches: beside it, and two in the row above and two in the row below. */
    inline fun around(r: Int, c: Int, visit: (Int, Int) -> Unit) {
        if (c > 0) visit(r, c - 1)
        if (c < count(r) - 1) visit(r, c + 1)
        val lo = if (wide(r)) c - 1 else c
        var rr = r - 1
        while (rr <= r + 1) {
            if (rr in 0 until ROWS) { val n = count(rr); if (lo in 0 until n) visit(rr, lo); if (lo + 1 in 0 until n) visit(rr, lo + 1) }
            rr += 2
        }
    }

    /** The vine of the level: so many rows of its kinds. Like hangs with like more often than not. */
    private fun fill() {
        for (r in cells) r.fill(-1)
        shift = 0; misses = 0; val k = kinds(level)
        for (r in 0 until rows(level)) for (c in 0 until count(r)) {
            var from = -1; var seen = 0
            around(r, c) { rr, cc -> val v = cells[rr][cc]; if (v >= 0) { seen++; if (rng.nextInt(seen) == 0) from = v } }
            cells[r][c] = if (from >= 0 && rng.nextFloat() < .45f) from else rng.nextInt(k)
        }
        now = roll(); next = roll()
    }

    /** The kinds that hang on the vine, as bits. */
    private fun have(): Int { var bits = 0; for (r in cells) for (v in r) if (v >= 0) bits = bits or (1 shl v); return bits }
    /** A fruit for the sling: of a kind that hangs on the vine. */
    private fun roll(): Int {
        val bits = have(); if (bits == 0) return rng.nextInt(kinds(level))
        var n = rng.nextInt(Integer.bitCount(bits))
        for (k in 0 until KINDS) if (bits and (1 shl k) != 0) { if (n == 0) return k; n-- }
        return 0
    }

    /** Which way and how fast a shot goes for a finger at (dx, dy) from the sling: no way at all if the finger is not above it. It leans no further than `LEAN`. */
    private fun way(dx: Float, dy: Float, to: FloatArray): Boolean {
        if (dy >= 0f) return false
        val a = atan2(dx, -dy).coerceIn(-LEAN, LEAN); to[2] = sin(a) * FLY; to[3] = -cos(a) * FLY; return true
    }

    /** A tick of a flight (`p`: where, and how fast). Gives BOUNCED if it turned at a wall, -1 if it has met the vine or a fruit, else 0. */
    private fun advance(p: FloatArray): Int {
        val dt = 1f / TICKS; var did = 0
        p[0] += p[2] * dt; p[1] += p[3] * dt
        if (p[0] < .5f) { p[0] = 1f - p[0]; p[2] = -p[2]; did = BOUNCED } else if (p[0] > WIDE - .5f) { p[0] = 2 * WIDE - 1f - p[0]; p[2] = -p[2]; did = BOUNCED }
        if (p[1] <= .5f) return -1
        val near = ((p[1] - .5f) / ROW).roundToInt()
        for (r in max(0, near - 1)..min(ROWS - 1, near + 1)) for (c in 0 until count(r)) if (cells[r][c] >= 0) { val ex = x(r, c) - p[0]; val ey = y(r) - p[1]; if (ex * ex + ey * ey <= TOUCH * TOUCH) return -1 }
        return did
    }

    /** The free place nearest to a point, of those a fruit can hang in (in the top row, or touching a fruit): row * COLS + column, or -1 if there is none. */
    private fun seat(px: Float, py: Float): Int {
        var best = -1; var least = Float.MAX_VALUE
        for (r in 0 until ROWS) for (c in 0 until count(r)) {
            if (cells[r][c] >= 0) continue
            var held = r == 0
            if (!held) around(r, c) { rr, cc -> if (cells[rr][cc] >= 0) held = true }
            if (!held) continue
            val ex = x(r, c) - px; val ey = y(r) - py; val d = ex * ex + ey * ey
            if (d < least) { least = d; best = r * COLS + c }
        }
        return best
    }

    /** Where a shot toward a finger at (dx, dy) from the sling would go, written into `g`. False if there is no such shot. (It goes exactly as the fruit then flies.) */
    fun guide(dx: Float, dy: Float, g: Guide): Boolean {
        val p = FloatArray(4); if (!way(dx, dy, p)) return false
        p[0] = FROM_X; p[1] = FROM_Y; g.xs[0] = FROM_X; g.ys[0] = FROM_Y; g.points = 1; var n = 0
        while (n++ < 60 * TICKS) { val d = advance(p); if (d == -1) break; if (d == BOUNCED && g.points < g.xs.size - 1) { g.xs[g.points] = p[0]; g.ys[g.points] = p[1]; g.points++ } }
        val s = seat(p[0], p[1]); if (s < 0) return false
        g.row = s / COLS; g.col = s % COLS; g.xs[g.points] = x(g.row, g.col); g.ys[g.points] = y(g.row); g.points++
        return true
    }

    /** The fruit on the sling is shot toward a finger at (dx, dy) from the sling. False if it is not (one is in the air, the vine is being changed, the run is over, or the finger is not above the sling). */
    fun shoot(dx: Float, dy: Float): Boolean {
        if (flying >= 0 || ended || wait > 0f || !way(dx, dy, flight)) return false
        vx = flight[2]; vy = flight[3]; fx = FROM_X; fy = FROM_Y; flying = now; now = next; next = roll(); shots++
        return true
    }

    /** The fruit on the sling and the one after it change places. */
    fun swap(): Boolean { if (ended || wait > 0f) return false; val t = now; now = next; next = t; return true }

    /** How many of a kind would hang together if a fruit of that kind hung in a (free) place: itself and all it would join. */
    fun bunch(r: Int, c: Int, kind: Int): Int { val was = cells[r][c]; cells[r][c] = kind; val n = same(r, c); cells[r][c] = was; return n }

    /** Marks the fruits of one kind that hang together with the one in a place, and counts them. */
    private fun same(r: Int, c: Int): Int {
        mark.fill(false); val kind = cells[r][c]; var top = 0; var n = 0
        stack[top++] = r * COLS + c; mark[r * COLS + c] = true
        while (top > 0) { val i = stack[--top]; n++; around(i / COLS, i % COLS) { rr, cc -> val j = rr * COLS + cc; if (!mark[j] && cells[rr][cc] == kind) { mark[j] = true; stack[top++] = j } } }
        return n
    }

    /** Marks every fruit that hangs from the vine: those of the top row, and all that hang on them. */
    private fun hung() {
        mark.fill(false); var top = 0
        for (c in 0 until count(0)) if (cells[0][c] >= 0) { mark[c] = true; stack[top++] = c }
        while (top > 0) { val i = stack[--top]; around(i / COLS, i % COLS) { rr, cc -> val j = rr * COLS + cc; if (!mark[j] && cells[rr][cc] >= 0) { mark[j] = true; stack[top++] = j } } }
    }

    /** The vine comes down a row: a new row of fruit at the top, everything else a row lower. */
    private fun push() {
        for (r in ROWS - 1 downTo 1) cells[r - 1].copyInto(cells[r])
        shift = shift xor 1; cells[0].fill(-1); val k = kinds(level)
        for (c in 0 until count(0)) cells[0][c] = rng.nextInt(k)
    }

    /** The fruit in the air comes to hang, and what follows from that. */
    private fun land(): Int {
        val s = seat(fx, fy); val kind = flying; flying = -1; popped.clear(); dropped.clear()
        if (s < 0) { ended = true; return LANDED or OVER }
        row = s / COLS; col = s % COLS; cells[row][col] = kind; var did = LANDED
        val n = same(row, col)
        if (n >= MATCH) {
            for (i in 0 until ROWS * COLS) if (mark[i]) { val r = i / COLS; val c = i % COLS; popped += Spot(r, c, cells[r][c], x(r, c), y(r)); cells[r][c] = -1 }
            score += 10 * n; did = did or POPPED; hung()
            for (r in 0 until ROWS) for (c in 0 until count(r)) if (cells[r][c] >= 0 && !mark[r * COLS + c]) { dropped += Spot(r, c, cells[r][c], x(r, c), y(r)); cells[r][c] = -1 }
            if (dropped.isNotEmpty()) { score += 20 * dropped.size; did = did or DROPPED }
        } else if (++misses >= allowed(level)) { misses = 0; push(); did = did or PUSHED }
        val bits = have()
        if (bits == 0) { score += 100 * level; wait = PAUSE; did = did or CLEARED }
        else if ((LIMIT until ROWS).any { r -> cells[r].any { it >= 0 } }) { ended = true; did = did or OVER }
        else {
            // (The sling never holds a kind that no longer hangs on the vine.)
            if (bits and (1 shl now) == 0) now = roll()
            if (bits and (1 shl next) == 0) next = roll()
        }
        return did
    }

    /** A tick. Says what happened, added up. */
    fun tick(): Int {
        if (wait > 0f) { wait -= 1f / TICKS; if (wait > 0f) return 0; wait = 0f; level++; fill(); return FILLED }
        if (flying < 0) return 0
        val p = flight; p[0] = fx; p[1] = fy; p[2] = vx; p[3] = vy
        val d = advance(p); fx = p[0]; fy = p[1]; vx = p[2]; vy = p[3]
        return if (d == -1) land() else d
    }
}

/** What is remembered between runs: the highest score, the highest level reached, and the runs ended. */
class Best(saved: String = "") {
    var most = 0; private set
    var level = 0; private set
    var runs = 0; private set

    init {
        val p = saved.split(";"); val v = p.drop(1).map { it.toIntOrNull() }
        if (p.size == 4 && p[0] == "1" && v.all { it != null && it >= 0 } && v[0]!! <= 99_999_999 && v[1]!! <= 9999 && v[2]!! <= 999_999 && (v[2]!! > 0) == (v[1]!! > 0) && (v[0]!! == 0 || v[2]!! > 0)) {
            most = v[0]!!; level = v[1]!!; runs = v[2]!!
        }
    }

    /** Forgets everything. */
    fun wipe() { most = 0; level = 0; runs = 0 }

    /** A run ended with a score, at a level. Says whether the score beat the highest there was. */
    fun note(score: Int, at: Int): Boolean { val beat = runs > 0 && score > most; runs++; most = max(most, score); level = max(level, at); return beat }

    val log get() = "1;$most;$level;$runs"
}
