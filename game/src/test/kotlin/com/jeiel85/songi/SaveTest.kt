package com.jeiel85.songi

import com.jeiel85.songi.core.Breaks
import com.jeiel85.songi.core.GUESTS
import com.jeiel85.songi.core.Gear
import com.jeiel85.songi.core.Run
import com.jeiel85.songi.core.Save
import com.jeiel85.songi.core.Tool
import com.jeiel85.songi.view.Words
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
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
}
