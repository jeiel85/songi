package com.jeiel85.songi

import com.jeiel85.songi.core.*
import com.jeiel85.songi.view.Words
import org.junit.Assert.*
import org.junit.Test

class SaveTest {
    @Test fun whatIsWrittenIsReadBack() {
        val s = Save(); s.earn(500); assertTrue(s.buy(Gear.APRON)); assertTrue(s.serve(3)); assertFalse(s.serve(3)); assertFalse("the first run beats nothing", s.note(1200, 4)); assertTrue(s.note(1500, 3))
        val again = Save(s.line)
        assertEquals(s.line, again.line); assertEquals(1500, again.best); assertEquals(4, again.stage); assertEquals(2, again.guests[3]); assertEquals(1, again[Gear.APRON]); assertEquals(500 - Gear.APRON.cost(0), again.coins)
    }
    @Test fun aLineThatMakesNoSenseStartsAnew() {
        val none = Save().line; val good = Save().also { it.earn(9) }.line
        for (bad in listOf("", "hello", "1;50;2;3", good.replace(";9;", ";-9;"), good.dropLast(2), "$good;1", good.replace("2;0", "3;0"), good.replaceFirst("0,0,0,0,0;", "0,0,99,0,0;"))) assertEquals("read: $bad", none, Save(bad).line)
    }
    @Test fun nothingIsBoughtWithoutCoinsOrPastTheLastLevel() {
        val s = Save(); assertFalse(s.buy(Gear.KEEPSAKE)); s.earn(9_999_999)
        for (g in Gear.entries) { repeat(g.most) { assertTrue(s.buy(g)) }; val left = s.coins; assertFalse(s.buy(g)); assertEquals(left, s.coins) }
    }
    @Test fun newGuestsComeFirstNoneTwiceInARowAndAllInTheEnd() {
        val s = Save(); assertEquals(0, s.next(5, 1)); s.serve(0); assertEquals(1, s.next(5, 1))
        val seen = (1..600).map { s.next(it, 7) }.toSet(); assertEquals((0 until GUESTS).toSet(), seen)
        for (seed in 1..300) for (last in listOf(0, 5, 17)) assertTrue(s.next(seed, 9, last) != last)
    }
    @Test fun theShedHelps() {
        val plain = Run(4); val gear = IntArray(Gear.entries.size); gear[Gear.APRON.ordinal] = 5; gear[Gear.ALMANAC.ordinal] = 6; gear[Gear.KEEPSAKE.ordinal] = 3; val geared = Run(4, gear = gear)
        assertEquals(plain.shakes + 5, geared.shakes); assertTrue(geared.patience > plain.patience); assertEquals(3, geared.tools.sum()); assertEquals(0, plain.tools.sum())
    }
    @Test fun everythingHasWords() {
        assertEquals(GUESTS, Words.guests.toSet().size)
        for (c in Tool.entries) for (l in 1..c.most) { assertTrue(Words.name(c).isNotEmpty()); assertTrue(Words.effect(c, l).isNotEmpty()) }; for (g in Gear.entries) for (l in 1..g.most) assertTrue(Words.effect(g, l).isNotEmpty())
    }
    @Test fun noAdBeforeTheSecondRunIsOverNorSoonAfterAnother() {
        val b = Breaks(); assertFalse(b.due(1000)); b.finished(); assertFalse(b.due(1000)); b.finished(); assertTrue(b.due(1000)); b.shown(1000); assertFalse(b.due(1179)); assertTrue(b.due(1180))
    }

    private fun settle(r: Run, long: Float) { var t = 0f; while (t < long || r.air != NONE && t < 20f) { r.step(1 / 60f); t += 1 / 60f }; r.events.clear() }

    @Test fun `a run goes on just as it stood`() {
        var served = 0; var lost = 0; var big = 0
        for (seed in 1..8) {
            val r = Run(seed, gear = IntArray(Gear.entries.size) { minOf(seed % 2, Gear.entries[it].most) }); val dice = kotlin.random.Random(seed); var n = 0
            fun same() { val q = Run.read(r.line!!)!!; assertEquals(r.line, q.line); assertEquals(r.phase, q.phase); assertEquals(r.patience, q.patience); assertEquals(r.canRevive, q.canRevive); assertEquals(r.vine.lowest, q.vine.lowest, r.vine.slide + .001f); for (t in Tool.entries) assertEquals(r[t], q[t]); assertEquals("the dice go on alike", r.copy().offer(), q.copy().offer()) }
            while (r.stage < 7 && r.phase != Phase.LOST && n++ < 90) {
                same(); if (n % 9 == 0) r.basket.fruit.firstOrNull { it.kind in Rules.HEAVY until HONEY }?.let { if (r.lift(it)) { big++; same() } }
                assertTrue(r.fire(dice.nextFloat() * 2.4f - 1.2f)); assertNull("nothing is written while one is in the air", r.line); settle(r, .4f + dice.nextFloat())
                if (r.phase == Phase.SERVED) { served++; same(); r.take(r.offer().firstOrNull()); r.serve() }
            }
            if (r.phase == Phase.LOST) { lost++; same(); val q = Run.read(r.line!!)!!; assertTrue(q.canRevive); q.revive(); assertFalse(Run.read(q.line!!)!!.canRevive) }
            // What was read plays on to its end like any other.
            val q = Run.read(r.line!!)!!; var m = 0; while (q.phase == Phase.PLAY && m++ < 25) { q.fire(dice.nextFloat() * 2 - 1); settle(q, .3f) }
        }
        assertTrue("served $served", served > 2); assertTrue("lost $lost", lost > 0); assertTrue("big $big", big > 0)
    }
    @Test fun `a line of a run that makes no sense is not believed`() {
        val good = Run(7).also { it.fire(0f); settle(it, 1f) }.line!!; assertNotNull(Run.read(good)); val p = good.split(";")
        fun with(i: Int, v: String) = p.toMutableList().also { it[i] = v }.joinToString(";")
        for (bad in listOf("", "x", "$good;1", with(0, "2"), with(2, "0"), with(2, "x"), with(3, "3"), with(4, "-1"), with(6, "-1"), with(6, "15"), with(8, "40"), with(17, "2"), with(18, "?"), with(19, "0,0"), with(19, p[19].replaceFirst("0", "99")), with(20, p[20] + ",0"), with(21, "1"), with(22, p[22] + ",0"), with(22, p[22] + "/0"), with(22, p[22].replaceFirst(",", ",77,")), with(23, "1,2"), with(23, "44,1000,1000,500"))) assertNull(bad, Run.read(bad))
    }

    @Test fun `goals are counted, paid once, and make room for the next`() {
        val g = Goals(); assertEquals(listOf(Goal.PICK_5, Goal.MERGE_30, Goal.GUESTS_2), (0 until Goals.OPEN).map { g[it] })
        g.top(Goal.PICK_5, 4); g.top(Goal.PICK_5, 2); assertEquals("the most at a time", 4, g.far(0)); g.add(Goal.MERGE_30, 29); g.top(Goal.GUESTS_2, 1); assertTrue(g.fresh.isEmpty()); g.add(Goal.CHAIN_4, 9); assertFalse("one that is not open does not count", g.has(Goal.CHAIN_4))
        g.add(Goal.MERGE_30); assertEquals(listOf(Goal.MERGE_30), g.fresh.toList()); g.add(Goal.MERGE_30, 50); assertEquals("only once", 1, g.fresh.size); assertEquals("stays until the run is over", Goal.MERGE_30, g[1])
        g.begin(); assertEquals(Goal.BANK_5, g[1]); assertEquals("over all runs", 4, g.far(0)); assertEquals("anew in every run", 0, g.far(2)); assertEquals(0, g.far(1)); assertTrue(g.turn().isEmpty())
    }
    @Test fun `what one gives away is only gone for this run`() {
        val g = Goals(); while ((0 until Goals.OPEN).none { g[it] == Goal.CALM_5 }) g.skip(0)
        assertTrue("skipping pays nothing", g.fresh.isEmpty()); val i = (0 until Goals.OPEN).first { g[it] == Goal.CALM_5 }; g.top(Goal.CALM_5, 4); g.fail(Goal.CALM_5); assertEquals(-1, g.far(i)); g.top(Goal.CALM_5, 5); assertFalse(g.has(Goal.CALM_5)); assertEquals(-1, Goals(g.line).far(i))
        g.begin(); assertEquals(0, g.far(i)); g.top(Goal.CALM_5, 5); assertTrue(g.has(Goal.CALM_5))
    }
    @Test fun `goals are kept, and a line of them that makes no sense is not believed`() {
        val g = Goals(); g.add(Goal.MERGE_30, 30); g.top(Goal.PICK_5, 3); val again = Goals(g.line); assertEquals(g.line, again.line); assertTrue(again.has(Goal.MERGE_30)); assertEquals(3, again.far(0)); assertEquals(1, again.finished)
        val none = Goals().line; val p = g.line.split(";"); for (bad in listOf("", "x", "2;" + p.drop(1).joinToString(";"), g.line + ";1", "1;1,1;${p[2]};${p[3]}", "1;${p[1]};0,0,1;${p[3]}", "1;${p[1]};0,1,99;${p[3]}", "1;${p[1]};${p[2]};0,-2,0", "1;${p[1]};${p[2]};0,0")) assertEquals("read: $bad", none, Goals(bad).line)
        while (!g.all) g.skip((0 until Goals.OPEN).first { g[it] != null }); val end = Goals(g.line); assertTrue(end.all); assertNull(end[0]); assertEquals(Goal.entries.size, end.finished); end.begin(); assertNull(end[0]); g.wipe(); assertEquals(none, g.line)
        assertEquals("each has words of its own", Goal.entries.size, Goal.entries.map(Words::goal).toSet().size)
    }
    @Test fun `the first goals come at once, the last ones only to who has learned to play`() {
        val new = (1..3).toList().parallelStream().map { w -> ArrayList<Int>().also { career(Bot.CASUAL, w, 4) { _, g, _ -> it += g.finished } } }.toList(); assertTrue("something in the first run: $new", new.all { it[0] >= 1 }); assertTrue("$new", new.sumOf { it[3] } >= 12); assertTrue("not all at once $new", new.all { it[3] < Goal.entries.size / 2 })
    }
}
