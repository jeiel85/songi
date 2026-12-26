package com.jeiel85.songi

import com.jeiel85.songi.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

class CoreTest {
    private fun Vine.clear() { for (r in cells) r.fill(-1) }
    /** Lets the fruit in the air fly until it hangs. Gives what happened, added up. */
    private fun Vine.fly(): Int { var did = 0; var n = 0; while (flying >= 0 && n++ < 60 * TICKS) did = did or tick(); return did }
    /** Shoots at the middle of a place and lets it fly. */
    private fun Vine.at(r: Int, c: Int): Int { assertTrue("a shot at $r, $c", shoot(x(r, c) - FROM_X, y(r) - FROM_Y)); return fly() }
    private fun Vine.fruits(): Int = cells.sumOf { r -> r.count { it >= 0 } }
    /** Every place there is, as (row, column). */
    private fun Vine.places() = (0 until ROWS).flatMap { r -> (0 until count(r)).map { c -> r to c } }
    private fun Vine.touching(r: Int, c: Int): Set<Pair<Int, Int>> { val out = HashSet<Pair<Int, Int>>(); around(r, c) { rr, cc -> out += rr to cc }; return out }
    /** Whether every fruit hangs from the vine, by way of fruits that touch. */
    private fun Vine.allHang(): Boolean {
        val seen = HashSet<Pair<Int, Int>>(); val todo = ArrayDeque((0 until count(0)).filter { cells[0][it] >= 0 }.map { 0 to it }); seen += todo
        while (todo.isNotEmpty()) { val (r, c) = todo.removeFirst(); for (p in touching(r, c)) if (cells[p.first][p.second] >= 0 && seen.add(p)) todo += p }
        return seen.size == fruits()
    }
    /** The two kinds of the first three that the fruit on the sling is not. */
    private fun Vine.others() = (now + 1) % 3 to (now + 2) % 3
    /** A level-seven vine (four shots that pick nothing bring it down) with nothing on it. */
    private fun bare(seed: Int = 1) = Vine(seed, 7).also { it.clear() }

    @Test fun `the vine of a level hangs full rows of its kinds like a honeycomb, and the sling holds kinds that hang on it`() {
        assertEquals(listOf(3, 4, 4, 5, 5, 6, 6, 6), (1..8).map { kinds(it) }); assertEquals(6, kinds(40))
        assertEquals(listOf(5, 5, 6, 6, 7, 7, 8, 8, 8), (1..9).map { rows(it) }); assertEquals(8, rows(40))
        assertEquals(listOf(6, 6, 6, 5, 5, 5, 4, 4), (1..8).map { allowed(it) }); assertEquals(4, allowed(40))
        var alike = 0; var pairs = 0
        for (seed in 1..20) for (level in 1..8) {
            val v = Vine(seed, level); assertEquals(0, v.shift); assertEquals(level, v.level); assertEquals(0, v.score); assertEquals(0, v.misses); assertEquals(allowed(level), v.left); assertEquals(-1, v.flying); assertFalse(v.ended)
            for (r in 0 until ROWS) {
                assertEquals(if (r % 2 == 0) COLS else COLS - 1, v.count(r))
                for (c in 0 until COLS) if (r < rows(level) && c < v.count(r)) assertTrue(v.cells[r][c] in 0 until kinds(level)) else assertEquals(-1, v.cells[r][c])
            }
            val hang = v.cells.flatMap { it.toList() }.filter { it >= 0 }.toSet(); assertTrue(v.now in hang && v.next in hang)
            if (level == 6) for ((r, c) in v.places()) if (v.cells[r][c] >= 0) for ((rr, cc) in v.touching(r, c)) if (v.cells[rr][cc] >= 0) { pairs++; if (v.cells[rr][cc] == v.cells[r][c]) alike++ }
        }
        // Like hangs with like more often than chance would have it (one in six).
        assertTrue("$alike of $pairs", alike.toFloat() / pairs > 1f / 6 + .1f)
        assertEquals(Vine(5).cells.map { it.toList() }, Vine(5).cells.map { it.toList() }); assertNotEquals(Vine(5).cells.map { it.toList() }, Vine(6).cells.map { it.toList() })
    }

    @Test fun `a place touches just the places one fruit away, whether the top row is a long one or a short one - and a vine come down keeps its shape`() {
        val v = bare()
        fun check() {
            for ((r, c) in v.places()) {
                assertTrue(v.x(r, c) >= .5f && v.x(r, c) <= WIDE - .5f)
                val near = v.places().filter { (rr, cc) -> val d = sqrt((v.x(rr, cc) - v.x(r, c)).let { it * it } + (v.y(rr) - v.y(r)).let { it * it }); d > .5f && d < 1.01f }.toSet()
                assertEquals("around $r, $c with the top row ${if (v.shift == 0) "long" else "short"}", near, v.touching(r, c))
            }
        }
        check()
        // Four shots at places of the top row that touch nothing pick nothing: at the fourth the vine comes down.
        var did = 0; for (c in listOf(0, 2, 4, 6)) { assertEquals(4 - c / 2, v.left); did = v.at(0, c); assertEquals(0, v.row); assertEquals(c, v.col) }
        assertEquals(LANDED or PUSHED, did); assertEquals(1, v.shift); assertEquals(0, v.misses); assertEquals(4, v.left); assertEquals(COLS - 1, v.count(0)); assertEquals(COLS, v.count(1))
        // What hung in the top row hangs in the second now, straight below where it was; the new top row is full, of the level's kinds.
        for (c in 0 until COLS) assertEquals(c in listOf(0, 2, 4, 6), v.cells[1][c] >= 0)
        assertEquals(.5f, v.x(1, 0), 0f); assertEquals(.5f + ROW, v.y(1), 1e-5f); assertEquals(1f, v.x(0, 0), 0f)
        for (c in 0 until COLS - 1) assertTrue(v.cells[0][c] in 0 until kinds(7)); assertEquals(-1, v.cells[0][COLS - 1]); assertEquals(8 + 4, v.fruits()); assertTrue(v.allHang())
        check()
    }

    @Test fun `a shot goes straight, no further to the side than it may, and not at all for a finger that is not above the sling`() {
        val v = bare(); val g = Guide()
        assertTrue(v.shoot(0f, -1f)); assertEquals(0, v.tick()); assertEquals(FROM_X, v.fx, 0f); assertEquals(FROM_Y - FLY / TICKS, v.fy, 1e-4f); assertFalse("one at a time", v.shoot(0f, -1f))
        assertEquals(LANDED, v.fly()); assertEquals(0, v.row); assertEquals(4, v.col); assertEquals(1, v.misses); assertEquals(1, v.shots)
        for ((dx, dy) in listOf(0f to 0f, 1f to 0f, -3f to 0f, 0f to 2f, 5f to .01f)) { assertFalse(v.guide(dx, dy, g)); assertFalse(v.shoot(dx, dy)) }
        assertEquals(1, v.shots)
        // Far to the side is as far to the side as a shot may lean.
        for (side in listOf(-1f, 1f)) {
            val far = Guide(); val most = Guide(); assertTrue(v.guide(side * 100f, -1f, far)); assertTrue(v.guide(side * sin(LEAN), -cos(LEAN), most))
            assertEquals(most.row, far.row); assertEquals(most.col, far.col); assertEquals(most.points, far.points); assertTrue("it turns at a wall on the way", far.points >= 3)
            for (i in 1 until far.points - 1) assertTrue(abs(far.xs[i] - if (i % 2 == 1 == (side > 0)) WIDE - .5f else .5f) < FLY / TICKS)
        }
    }

    @Test fun `a fruit comes to hang where the guide said it would - in a free place that touches the vine or a fruit - and nothing ever hangs from nothing`() {
        val g = Guide(); var turned = 0; var shots = 0
        for (seed in 1..12) {
            val v = Vine(seed, 1 + seed % 6); val chance = Random(seed); var score = 0
            repeat(150) {
                if (v.ended) return@repeat
                if (v.wait > 0f) { var n = 0; while (v.wait > 0f && n++ < 3 * TICKS) v.tick(); return@repeat }
                val a = (chance.nextFloat() * 2 - 1) * 1.5f; val dx = sin(a); val dy = -cos(a)
                assertTrue(v.guide(dx, dy, g)); assertEquals(-1, v.cells[g.row][g.col]); assertTrue(g.row == 0 || v.touching(g.row, g.col).any { v.cells[it.first][it.second] >= 0 })
                val kind = v.now; val before = v.fruits(); val missed = v.misses; val shift = v.shift; if (g.points > 2) turned++
                assertTrue(v.shoot(dx, dy)); val did = v.fly(); shots++
                assertTrue(did and LANDED != 0); assertEquals("seed $seed", g.row to g.col, v.row to v.col)
                if (did and POPPED != 0) {
                    assertTrue(v.popped.size >= MATCH && v.popped.all { it.kind == kind }); assertEquals(before + 1 - v.popped.size - v.dropped.size, v.fruits()); assertEquals(did and DROPPED != 0, v.dropped.isNotEmpty())
                    assertEquals(score + 10 * v.popped.size + 20 * v.dropped.size + if (did and CLEARED != 0) 100 * v.level else 0, v.score); assertEquals(missed, v.misses); assertEquals(0, did and PUSHED)
                } else {
                    assertTrue(v.popped.isEmpty() && v.dropped.isEmpty()); assertEquals(score, v.score); assertEquals(0, did and (DROPPED or CLEARED))
                    assertEquals(did and PUSHED != 0, missed + 1 == allowed(v.level)); assertEquals(if (did and PUSHED != 0) 0 else missed + 1, v.misses); assertEquals(shift xor (if (did and PUSHED != 0) 1 else 0), v.shift)
                    assertEquals(before + 1 + if (did and PUSHED != 0) v.count(0) else 0, v.fruits())
                    // (What it joined was fewer than three of its kind.)
                    val at = if (did and PUSHED != 0) v.row + 1 else v.row; v.cells[at][v.col] = -1; assertTrue(v.bunch(at, v.col, kind) < MATCH); v.cells[at][v.col] = kind
                }
                score = v.score; assertTrue("seed $seed: something hangs from nothing", v.allHang()); assertTrue(v.misses < allowed(v.level))
                assertEquals(did and CLEARED != 0, v.fruits() == 0); assertEquals(did and OVER != 0, v.ended); assertEquals(v.ended, (LIMIT until ROWS).any { r -> v.cells[r].any { it >= 0 } })
                // The sling never holds a kind that no longer hangs on the vine.
                if (v.fruits() > 0 && !v.ended) { val hang = v.cells.flatMap { it.toList() }.filter { it >= 0 }.toSet(); assertTrue("seed $seed: ${v.now} and ${v.next} of $hang", v.now in hang && v.next in hang) }
            }
        }
        assertTrue("$turned of $shots turned at a wall", turned > shots / 8 && shots > 200)
    }

    @Test fun `three of a kind hanging together are picked, two are not`() {
        val v = bare(); val k = v.now; val (a, b) = v.others()
        v.cells[0][3] = k; v.cells[0][4] = k; v.cells[0][0] = a; v.cells[0][8] = b
        assertEquals(3, v.bunch(1, 3, k)); assertEquals(1, v.bunch(1, 3, a)); assertEquals(2, v.bunch(0, 1, a))
        assertEquals(LANDED or POPPED, v.at(1, 3)); assertEquals(1 to 3, v.row to v.col); assertEquals(30, v.score); assertEquals(0, v.misses)
        assertEquals(setOf(0 to 3, 0 to 4, 1 to 3), v.popped.map { it.row to it.col }.toSet()); assertTrue(v.popped.all { it.kind == k }); assertTrue(v.dropped.isEmpty())
        assertEquals(2, v.fruits()); assertEquals(a, v.cells[0][0]); assertEquals(b, v.cells[0][8]); assertTrue("the sling holds what still hangs", v.now in setOf(a, b) && v.next in setOf(a, b))

        val w = bare(); val k2 = w.now; val (a2, b2) = w.others(); w.cells[0][3] = k2; w.cells[0][0] = a2; w.cells[0][8] = b2
        assertEquals(LANDED, w.at(1, 3)); assertEquals(k2, w.cells[1][3]); assertEquals(k2, w.cells[0][3]); assertEquals(0, w.score); assertEquals(1, w.misses); assertEquals(4, w.fruits()); assertTrue(w.popped.isEmpty())
    }

    @Test fun `what then hangs from nothing falls and counts double - what still hangs by another way stays`() {
        val v = bare(); val k = v.now; val (a, b) = v.others()
        // Two of the kind at the top left, and two others hanging below them from nothing else; further right two that hang by themselves.
        v.cells[0][0] = k; v.cells[0][1] = k; v.cells[1][0] = a; v.cells[2][0] = a; v.cells[0][6] = a; v.cells[1][6] = b
        assertEquals(LANDED or POPPED or DROPPED, v.at(0, 2)); assertEquals(0 to 2, v.row to v.col)
        assertEquals(setOf(0 to 0, 0 to 1, 0 to 2), v.popped.map { it.row to it.col }.toSet()); assertEquals(setOf(1 to 0, 2 to 0), v.dropped.map { it.row to it.col }.toSet()); assertTrue(v.dropped.all { it.kind == a })
        assertEquals(1f, v.dropped.first { it.row == 1 }.x, 0f); assertEquals(.5f + ROW, v.dropped.first { it.row == 1 }.y, 1e-5f)
        assertEquals(3 * 10 + 2 * 20, v.score); assertEquals(2, v.fruits()); assertEquals(a, v.cells[0][6]); assertEquals(b, v.cells[1][6])
        // One that hangs on another that still hangs stays, though what it hung on first is gone.
        val w = bare(); val k2 = w.now; val (a2, b2) = w.others()
        // (To the left of where the shot comes up: one in the top row, one that hangs on it and on the pair, and one that hangs on the pair and on that one.)
        w.cells[0][1] = k2; w.cells[0][2] = k2; w.cells[0][0] = a2; w.cells[1][0] = b2; w.cells[1][1] = a2
        assertEquals(LANDED or POPPED, w.at(0, 3).also { assertEquals(0 to 3, w.row to w.col) }); assertEquals(30, w.score); assertTrue(w.dropped.isEmpty())
        assertEquals(a2, w.cells[0][0]); assertEquals(b2, w.cells[1][0]); assertEquals(a2, w.cells[1][1]); assertEquals(3, w.fruits()); assertTrue(w.allHang())
    }

    @Test fun `a pick is not counted as a shot that picked nothing, and does not set the count back`() {
        val v = bare(); v.at(0, 0); v.at(0, 8); assertEquals(2, v.misses); val k = v.now
        // (Two of the kind now on the sling, away from what hangs already.)
        v.cells[0][3] = k; v.cells[0][4] = k
        assertTrue(v.at(1, 3) and POPPED != 0); assertEquals(2, v.misses); assertEquals(2, v.left)
    }

    @Test fun `a fruit as low as the limit ends the run - whether it came to hang there or the vine came down`() {
        /** A string of fruit down the right wall to the last row in play, of the two kinds the sling does not hold, never two alike in a row. */
        fun strung(v: Vine) { val (a, b) = v.others(); for (r in 0 until LIMIT) v.cells[r][if (r % 2 == 0) 8 else 7] = if (r % 2 == 0) a else b }
        val v = bare(); strung(v); assertTrue(v.allHang())
        val did = v.at(LIMIT, 7); assertEquals(LANDED or OVER, did); assertEquals(LIMIT, v.row); assertTrue(v.ended)
        assertFalse(v.shoot(0f, -1f)); assertFalse(v.swap()); assertEquals(0, v.tick()); assertFalse(v.guide(0f, 1f, Guide()))

        val w = bare(); strung(w)
        for (c in listOf(0, 2, 4)) assertEquals(LANDED, w.at(0, c))
        assertFalse(w.ended); assertEquals(LANDED or PUSHED or OVER, w.at(0, 6)); assertTrue(w.ended); assertTrue(w.cells[LIMIT].any { it >= 0 })
    }

    @Test fun `a cleared vine brings a bonus, a short wait, and then the next level's vine`() {
        val v = Vine(3, 2); v.clear(); val k = v.now; v.cells[0][3] = k; v.cells[0][4] = k
        assertEquals(LANDED or POPPED or CLEARED, v.at(1, 3)); assertEquals(30 + 100 * 2, v.score); assertEquals(0, v.fruits()); assertEquals(PAUSE, v.wait, 0f); assertFalse(v.ended)
        assertFalse(v.shoot(0f, -1f)); assertFalse(v.swap())
        var ticks = 0; var did = 0; while (did == 0 && ticks++ < 5 * TICKS) did = v.tick()
        assertEquals(FILLED, did); assertEquals((PAUSE * TICKS).toInt().toFloat(), ticks.toFloat(), 2f); assertEquals(3, v.level); assertEquals(0f, v.wait, 0f); assertEquals(230, v.score); assertEquals(0, v.misses); assertEquals(0, v.shift)
        assertEquals((0 until rows(3)).sumOf { v.count(it) }, v.fruits()); assertTrue(v.shoot(0f, -1f))
    }

    @Test fun `the fruit on the sling and the one after it change places`() {
        val v = (1..50).map { Vine(it) }.first { it.now != it.next }; val a = v.now; val b = v.next
        assertTrue(v.swap()); assertEquals(b to a, v.now to v.next); assertTrue(v.swap()); assertEquals(a to b, v.now to v.next)
        // Shot, the one after it is on the sling.
        assertTrue(v.shoot(0f, -1f)); assertEquals(a, v.flying); assertEquals(b, v.now); assertTrue("also while one is in the air", v.swap()); assertEquals(b, v.next)
    }

    @Test fun `one who shoots where most hang together clears the first vine - one who shoots anywhere hardly ever does`() {
        fun play(seed: Int, care: Boolean): Triple<Boolean, Int, Int> {
            val v = Vine(seed); val chance = Random(seed * 77); val g = Guide(); var shots = 0
            while (!v.ended && v.level == 1 && v.wait == 0f && shots < 200) {
                var best = 0f; var worth = -1f
                if (care) for (swapped in 0..1) {
                    for (i in -68..68) {
                        val a = i * .02f; if (!v.guide(sin(a), -cos(a), g)) continue
                        val n = v.bunch(g.row, g.col, v.now); val w = (if (n >= MATCH) 100f + n else n.toFloat()) - g.row * .01f - swapped * .001f
                        if (w > worth) { worth = w; best = a + swapped * 10f }
                    }
                    v.swap()
                }
                val a = if (care) { if (best > 5f) { v.swap(); best - 10f } else best } else (chance.nextFloat() * 2 - 1) * LEAN
                assertTrue(v.shoot(sin(a), -cos(a))); v.fly(); shots++
            }
            return Triple(v.wait > 0f || v.level > 1, shots, v.score)
        }
        val careful = (1..12).map { play(it, true) }; val anyhow = (1..12).map { play(it, false) }
        assertTrue("with care: $careful", careful.count { it.first } >= 10); assertTrue("anywhere: $anyhow", anyhow.count { it.first } <= 2)
        assertTrue(careful.filter { it.first }.map { it.second }.average() < 60.0)
    }

    @Test fun `the highest score and level and the runs are kept, and a wrong save is not read`() {
        val best = Best(); assertEquals("1;0;0;0", best.log)
        assertFalse("a first run beats nothing", best.note(230, 2)); assertEquals("1;230;2;1", best.log)
        val again = Best(best.log); assertEquals(best.log, again.log); assertFalse(again.note(230, 3)); assertEquals("1;230;3;2", again.log); assertTrue(again.note(240, 1)); assertEquals("1;240;3;3", again.log)
        assertFalse(Best("1;0;1;1").note(0, 1))
        for (wrong in listOf("", "2;230;2;1", "1;230;2", "1;230;2;1;0", "1;x;2;1", "1;-1;2;1", "1;230;0;1", "1;230;2;0", "1;0;1;0", "1;230;0;0", "1;999999999;2;1")) assertEquals(wrong, "1;0;0;0", Best(wrong).log)
    }

    @Test fun `a full-screen ad comes only after two games, and not again for a while`() {
        val b = Breaks(first = 2, apart = 150)
        assertFalse("not when the game is opened", b.due(0)); b.finished(); assertFalse("not after the first game", b.due(60))
        b.finished(); assertTrue("after the second", b.due(120)); assertTrue("asking does not use it up", b.due(121))
        b.shown(121); assertFalse(b.due(122)); b.finished(); assertFalse("not sooner than two and a half minutes after the last", b.due(270)); assertTrue(b.due(271))
        b.shown(271); assertFalse(b.due(300)); assertTrue(b.due(500))
        assertTrue("games count, not asking", Breaks(1, 0).also { it.finished() }.due(0)); assertFalse(Breaks(1, 0).due(999))
    }

    @Test fun `the best can be wiped`() {
        val b = Best("1;1240;3;4"); assertEquals(1240, b.most); b.wipe(); assertEquals("1;0;0;0", b.log); assertEquals(0, b.runs); assertFalse("a first run after it beats nothing", b.note(50, 1)); assertEquals("1;50;1;1", b.log)
    }
}
