package com.jeiel85.songi.core

import kotlin.math.max

/** How a goal is counted: over all runs, anew in every run, or as the most there was at a time. */
enum class Sort { ALL, RUN, ONCE }

/** Things to try, the easy ones first. Later ones ask for what one would not do by oneself. */
enum class Goal(val sort: Sort, val need: Int, val pay: Int) {
    /** Off the vine with one shot. */ PICK_5(Sort.ONCE, 5, 30), /** Fruits merged. */ MERGE_30(Sort.ALL, 30, 30), /** Guests served. */ GUESTS_2(Sort.RUN, 2, 30),
    /** Matched after a bounce off the wall. */ BANK_5(Sort.ALL, 5, 30), /** Merges in a row. */ CHAIN_4(Sort.ONCE, 4, 40), /** Big fruits shot. */ BIG_5(Sort.ALL, 5, 40),
    PICK_12(Sort.ONCE, 12, 40), /** Honey taken. */ HONEY_40(Sort.ALL, 40, 40), GUESTS_4(Sort.RUN, 4, 40), /** Pears made. */ PEAR_20(Sort.ALL, 20, 50),
    /** Off with one big fruit. */ BLAST_18(Sort.ONCE, 18, 50), /** A guest served in so few shots. */ QUICK_5(Sort.ALL, 5, 50), CHAIN_7(Sort.ONCE, 7, 60), /** Guests served without shaking the crate. */ CALM_5(Sort.RUN, 5, 60),
    /** Dry knots brought down. */ KNOT_150(Sort.ALL, 150, 60), BANK_12(Sort.RUN, 12, 70), GUESTS_8(Sort.RUN, 8, 70), /** Melons made. */ MELON_15(Sort.ALL, 15, 70),
    PICK_25(Sort.ONCE, 25, 80), /** Points. */ SCORE_60(Sort.RUN, 60_000, 80), CHAIN_10(Sort.ONCE, 10, 90), /** Different guests met. */ MET_18(Sort.ONCE, GUESTS, 100),
    /** Watermelons made. */ WATER_2(Sort.ALL, 2, 100), BIG_20(Sort.RUN, 20, 100), GUESTS_12(Sort.RUN, 12, 110), /** Two watermelons brought together. */ BURST_1(Sort.ALL, 1, 120),
    BLAST_35(Sort.ONCE, 35, 130), CHAIN_14(Sort.ONCE, 14, 140), SCORE_150(Sort.RUN, 150_000, 160), GUESTS_18(Sort.RUN, 18, 200)
}

/** Three goals at a time. What is done stays in its place until the next run begins (or `turn`). It is written as one line: `1;done (0 or 1),…;the open ones (-1: none left);how far each is (-1: no more in this run)`. */
class Goals(line: String = "") {
    private val done = IntArray(Goal.entries.size)
    private val open = IntArray(OPEN) { it }
    private val count = IntArray(OPEN)
    /** Done since this was last looked at. */
    val fresh = ArrayDeque<Goal>()

    init {
        val p = line.split(";")
        fun numbers(s: String, n: Int, within: IntRange) = s.split(",").map { it.toIntOrNull() ?: -9 }.takeIf { it.size == n && it.all { v -> v in within } }
        if (p.size == 4 && p[0] == "1") {
            val d = numbers(p[1], done.size, 0..1); val o = numbers(p[2], OPEN, -1 until done.size); val c = numbers(p[3], OPEN, -1..Int.MAX_VALUE)
            // (All or nothing: a line that makes no sense is not half believed.)
            if (d != null && o != null && c != null && o.filter { it >= 0 }.let { it.toSet().size == it.size }) { d.forEachIndexed { i, v -> done[i] = v }; o.forEachIndexed { i, v -> open[i] = v }; c.forEachIndexed { i, v -> count[i] = v }; if (o.any { it < 0 }) turn() }
        }
    }
    val line get() = "1;${done.joinToString(",")};${open.joinToString(",")};${count.joinToString(",")}"
    operator fun get(slot: Int): Goal? = open[slot].takeIf { it >= 0 }?.let { Goal.entries[it] }
    /** How far the one in this place is; -1: no more in this run. */
    fun far(slot: Int) = count[slot]
    fun has(g: Goal) = done[g.ordinal] == 1
    val finished get() = done.sum()
    val all get() = finished == done.size

    private fun set(g: Goal, to: (Int) -> Int) {
        val i = open.indexOf(g.ordinal); if (i < 0 || has(g) || count[i] < 0) return
        count[i] = to(count[i]).coerceAtMost(g.need); if (count[i] >= g.need) { done[g.ordinal] = 1; fresh += g }
    }
    fun add(g: Goal, n: Int = 1) = set(g) { it + n }
    fun top(g: Goal, n: Int) = set(g) { max(it, n) }
    /** It cannot be done in this run any more. */
    fun fail(g: Goal) { val i = open.indexOf(g.ordinal); if (i >= 0 && !has(g)) count[i] = -1 }
    /** A run begins. */
    fun begin() { turn(); for (i in open.indices) if (this[i]?.sort == Sort.RUN) count[i] = 0 }
    /** The next ones take the place of those that are done. Says which places changed. */
    fun turn(): List<Int> = open.indices.filter { i -> open[i] < 0 || done[open[i]] == 1 }.filter { i -> val was = open[i]; open[i] = done.indices.firstOrNull { done[it] == 0 && it !in open } ?: -1; count[i] = 0; open[i] != was }
    /** Lets one be, without its coins. */
    fun skip(slot: Int) { val g = this[slot] ?: return; done[g.ordinal] = 1; turn() }
    fun wipe() { done.fill(0); count.fill(0); for (i in open.indices) open[i] = i; fresh.clear() }
    companion object { const val OPEN = 3 }
}

/** Looks on while a run is played, and counts what the goals ask for. */
class Watch(private val goals: Goals, private val run: Run) {
    private var bounced = false; private var burst = false
    /** Shots made when this guest came (-1: not known, the run was read from its line). */
    private var from = if (run.shots == 0) 0 else -1
    fun see(e: Event) {
        when (e) {
            is Event.Shot -> { bounced = false; burst = false; if (run.big) { goals.add(Goal.BIG_5); goals.add(Goal.BIG_20) } }
            is Event.Bounce -> bounced = true
            is Event.Boom -> burst = true
            is Event.Off -> if (e.kind == HONEY) goals.add(Goal.HONEY_40) else if (e.kind == KNOT) goals.add(Goal.KNOT_150)
            is Event.Picked -> { for (g in listOf(Goal.PICK_5, Goal.PICK_12, Goal.PICK_25)) goals.top(g, e.all); if (burst) { goals.top(Goal.BLAST_18, e.all); goals.top(Goal.BLAST_35, e.all) }; if (bounced) { goals.add(Goal.BANK_5); goals.add(Goal.BANK_12) } }
            is Event.Merge -> {
                goals.add(Goal.MERGE_30); for (g in listOf(Goal.CHAIN_4, Goal.CHAIN_7, Goal.CHAIN_10, Goal.CHAIN_14)) goals.top(g, e.chain)
                when (e.kind) { Fruit.PEAR.ordinal -> goals.add(Goal.PEAR_20); Fruit.MELON.ordinal -> goals.add(Goal.MELON_15); Fruit.WATERMELON.ordinal -> goals.add(Goal.WATER_2) }
            }
            is Event.Jackpot -> goals.add(Goal.BURST_1)
            is Event.Shaken -> goals.fail(Goal.CALM_5)
            is Event.Served -> { for (g in listOf(Goal.GUESTS_2, Goal.GUESTS_4, Goal.GUESTS_8, Goal.GUESTS_12, Goal.GUESTS_18, Goal.CALM_5)) goals.top(g, run.stage); if (from >= 0 && run.shots - from <= QUICK) goals.add(Goal.QUICK_5); from = run.shots }
            else -> Unit
        }
        goals.top(Goal.SCORE_60, run.score); goals.top(Goal.SCORE_150, run.score)
    }
    companion object { const val QUICK = 6 }
}
