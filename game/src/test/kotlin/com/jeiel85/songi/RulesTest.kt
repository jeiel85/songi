package com.jeiel85.songi

import com.jeiel85.songi.core.Basket
import com.jeiel85.songi.core.Body
import com.jeiel85.songi.core.Bot
import com.jeiel85.songi.core.Event
import com.jeiel85.songi.core.Fruit
import com.jeiel85.songi.core.HONEY
import com.jeiel85.songi.core.NONE
import com.jeiel85.songi.core.Phase
import com.jeiel85.songi.core.Rules
import com.jeiel85.songi.core.Run
import com.jeiel85.songi.core.Spot
import com.jeiel85.songi.core.Tool
import com.jeiel85.songi.core.Vine
import com.jeiel85.songi.core.play
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.hypot

class RulesTest {
    private val dt = 1f / 60
    private fun Run.wait(s: Float) { repeat((s / dt).toInt()) { step(dt) } }
    private fun vine(vararg rows: String) = Vine().also { v -> rows.reversed().forEach { r -> v.grow(IntArray(v.nextWide()) { c -> r.getOrNull(c)?.digitToIntOrNull() ?: NONE }) }; v.slide = 0f }

    @Test fun neighboursKnowEachOther() {
        val v = vine("0000000000", "000000000", "0000000000", "000000000")
        for (r in 0 until 4) for (c in 0 until v.wide(r)) for (n in v.near(r, c)) {
            assertTrue("$r,$c and $n", Spot(r, c) in v.near(n.row, n.col))
            assertEquals("$r,$c is one fruit away from $n", 1f, hypot(v.x(r, c) - v.x(n.row, n.col), v.y(r) - v.y(n.row)), .01f)
        }
    }
    @Test fun whatNothingHoldsIsLoose() {
        val v = vine("0         ", "1        ", "2         ", "         ")
        assertTrue(v.loose().isEmpty()); v[1, 0] = NONE; assertEquals(listOf(Spot(2, 0)), v.loose())
    }
    @Test fun aNewRowKeepsTheHoneycomb() {
        val v = vine("0123401234", "012340123"); val x = v.x(1, 3); val was = v[1, 3]; v.grow(IntArray(v.nextWide()) { 2 })
        assertEquals("the row went down by one and stayed in its place across", was, v[2, 3]); assertEquals(x, v.x(2, 3), 0f); assertTrue(v.slide > 0f)
    }
    @Test fun lookingAheadIsWhatHappens() {
        for (n in 0 until 60) {
            val run = Run(100 + n); val a = -1.25f + n * .042f; val end = run.look(a).end!!; val kind = run.load; run.fire(a); var t = 0f; var stuck: Event.Stuck? = null
            while (stuck == null && t < 4f) { run.step(dt / 2); t += dt / 2; stuck = run.events.filterIsInstance<Event.Stuck>().firstOrNull() }
            assertNotNull("shot $n lands", stuck); val v = Run(100 + n).vine
            assertEquals("shot $n, across", v.x(end.row, end.col), stuck!!.x, .01f); assertEquals("shot $n, up", v.y(end.row), stuck.y, .01f); assertEquals(kind, stuck.kind)
        }
    }
    @Test fun twoOfAKindBecomeOneBigger() {
        val b = Basket(); b.fruit += Body(1, 0, 4f, .34f, 0f, 0f, .34f); b.fruit += Body(2, 0, 4.1f, 1.02f, 0f, 0f, .34f); assertNull("not before they are ripe", b.pair()); var n = 0; while (b.pair() == null && n < 60) { b.step(dt, 0f); n++ }; assertTrue("after $n steps", n in (Rules.RIPENS / dt).toInt()..20)
        b.fruit[1].kind = 1; assertNull("different kinds stay apart", b.pair()); b.fruit[1].kind = HONEY; assertNotNull("honey goes with any", b.pair())
    }
    @Test fun fruitsPutIntoOneAnotherDoNotFlyOff() {
        val b = Basket(); b.fruit += Body(1, 7, 5f, 1.3f, 0f, 0f, 1.33f); repeat(6) { b.fruit += Body(2 + it, 0, 4.4f + it * .2f, 1.6f, 0f, 0f, .34f) }
        repeat(90) { b.step(dt, 0f); for (f in b.fruit) assertTrue("${f.y} ${f.vy}", f.y < Rules.RIM && f.vy < 8f) }
    }
    @Test fun aFullBasketComesToRestInside() {
        val b = Basket(); repeat(40) { b.fruit += Body(it, it % 5, 1f + it % 9, 2f + it * .5f, 0f, 0f, .4f) }; repeat(600) { b.step(dt, 0f) }
        for (f in b.fruit) { assertTrue("inside: ${f.x} ${f.y} ${f.r}", f.x >= f.r - .01f && f.x <= Rules.WIDE - f.r + .01f && f.y >= f.r - .01f); assertTrue("at rest: ${f.vx} ${f.vy}", hypot(f.vx, f.vy) < 1.2f) }
        for (i in b.fruit.indices) for (j in 0 until i) { val p = b.fruit[i]; val q = b.fruit[j]; assertTrue("$i and $j do not lie in one another", hypot(p.x - q.x, p.y - q.y) > (p.r + q.r) * .9f) }
    }
    @Test fun theWantedFruitIsGivenAndTheNextGuestComes() {
        val run = Run(5); run.basket.fruit += Body(900, Fruit.PEACH.ordinal, 5f, 1f, 0f, 0f, .9f); run.wait(.6f)
        assertEquals(Phase.SERVED, run.phase); assertTrue(run.events.any { it is Event.Given }); assertTrue("the harvest falls", run.events.any { it is Event.Off }); assertFalse(run.fire(0f))
        val o = run.offer(); assertEquals(3, o.toSet().size); run.take(o[0]); run.serve(); assertEquals(2, run.stage); assertEquals(1, run[o[0]]); assertTrue(run.fire(0f))
    }
    @Test fun aBigFruitBurstsOnTheVine() {
        val run = Run(8); val b = Body(900, Fruit.PEAR.ordinal, 5f, 1.2f, 0f, 0f, 1.1f); run.basket.fruit += b; assertTrue(run.lift(b)); assertTrue(b !in run.basket.fruit)
        run.lower(); assertEquals("it can be given back", 1, run.basket.fruit.count { it.kind == Fruit.PEAR.ordinal }); assertTrue(run.lift(run.basket.fruit.first { it.kind == Fruit.PEAR.ordinal }))
        val load = run.load; val before = run.vine.count; run.fire(.1f); run.wait(1.2f); assertTrue(run.events.any { it is Event.Boom }); assertTrue("much comes off", run.vine.count < before - 8 || run.events.count { it is Event.Off } >= 8); assertEquals("the fruit of the sling is still there", load, run.load)
        assertFalse("a small one stays in the basket", run.lift(Body(1, 1, 1f, 1f, 0f, 0f, .4f)))
    }
    @Test fun goingOnOnceClearsTheWay() {
        var run = Run(3); var n = 0; while (run.phase != Phase.LOST && n < 400) { run.fire(if (n % 2 == 0) 1.3f else -1.3f); run.wait(1f); n++; if (run.phase == Phase.SERVED) { run.take(null); run.serve() } }
        assertEquals(Phase.LOST, run.phase); assertTrue(run.canRevive); run.revive(); assertEquals(Phase.PLAY, run.phase); run.wait(2f); assertTrue("not lost again (what fell may well fill the order)", run.phase != Phase.LOST); assertTrue("room again: ${run.vine.lowest}", run.vine.lowest > Rules.LINE + 3f)
        n = 0; while (run.phase != Phase.LOST && n < 400) { run.fire(if (n % 2 == 0) 1.3f else -1.3f); run.wait(1f); n++; if (run.phase == Phase.SERVED) { run.take(null); run.serve() } }; assertFalse("only once", run.canRevive)
    }
    @Test fun aCopyGoesItsOwnWay() {
        val a = Run(77); repeat(6) { a.fire(.3f * it - .8f); a.wait(1f) }; val b = a.copy(); repeat(4) { a.fire(.2f * it); b.fire(.2f * it); a.wait(1f); b.wait(1f) }
        assertEquals("the same shots, the same run", a.score, b.score); assertEquals(a.vine.count, b.vine.count); val s = a.score; b.fire(0f); b.wait(1f); assertEquals(s, a.score)
    }
    @Test fun ordersNeverAskForSmallFruitAndGrow() {
        for (stage in 1..60) { val w = Run.order(stage, kotlin.random.Random(stage)); assertTrue(w.sum() > 0); assertTrue((0 until Fruit.PEACH.ordinal).all { w[it] == 0 }) }
        fun weight(s: Int): Int { val w = Run.order(s, kotlin.random.Random(1)); return w.indices.sumOf { w[it] * (1 shl it) } }
        val grows = listOf(1, 3, 5, 12, 24).map { weight(it) }; assertEquals("$grows", grows.sorted(), grows); assertEquals(5, grows.toSet().size)
    }
    @Test fun toolsStopAtTheirMost() { val run = Run(4); repeat(200) { run.take(run.offer().firstOrNull()) }; for (t in Tool.entries) assertEquals(t.most, run[t]); assertTrue(run.offer().isEmpty()) }
    @Test fun aimingMatters() {
        fun middle(b: Bot) = (1..24).map { play(b, it * 7919).guests }.sorted()[12]
        val mash = middle(Bot.MASH); val casual = middle(Bot.CASUAL); val skilled = middle(Bot.SKILLED)
        assertTrue("$mash, $casual, $skilled", mash in 1..4 && casual >= mash * 2 + 1 && casual in 6..13 && skilled >= casual + 5 && skilled < 35)
    }
}
