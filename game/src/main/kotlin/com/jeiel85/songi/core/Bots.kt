package com.jeiel85.songi.core

import kotlin.math.hypot
import kotlin.random.Random

/** Plays by itself, to see how hard the game is and whether aiming matters. */
enum class Bot(val looks: Int, val pause: Float) { /** Shoots anywhere. */ MASH(1, .7f), /** Looks at a few shots and takes the best. */ CASUAL(4, 1.2f), /** Looks at many, and uses the big fruits. */ SKILLED(26, 1.5f) }

class Played(val guests: Int, val shots: Double, val seconds: Double, val each: Double, val merges: Double, val chain: Int, val score: Int, val chains: Double, val full: Double)

/** How much would come off, small fruits counting little, and hanging lower counting against it. */
private fun worth(run: Run, angle: Float): Float {
    val l = run.look(angle); val v = run.vine.copy(); val hit = LinkedHashSet<Spot>()
    if (run.heavy != NONE) { val reach = Rules.REACH + (run.heavy - Rules.HEAVY) * Rules.GROW; v.each { r, c, _ -> if (hypot(v.x(r, c) - l.x, v.y(r) - l.y) < reach + .35f) hit += Spot(r, c) } }
    else { val s = l.end ?: return -9f; if (run.load == RAINBOW) return 6f + s.row * .1f; v[s.row, s.col] = run.load; val g = v.group(s, run.load); if (g.size >= 3) hit += g else return -(18f - v.y(s.row)) * .25f + if (g.size == 2) 1f else 0f }
    var w = 0f; for (s in hit) { w += weight(v[s.row, s.col]); v[s.row, s.col] = NONE }; for (s in v.loose()) w += weight(v[s.row, s.col]) + .4f
    return w
}
private fun weight(k: Int) = if (k >= HONEY) 1.5f else .6f + (1 shl k) * .12f

/** The best of so many shots at random. */
fun best(run: Run, looks: Int, rng: Random): Float { var top = -1e9f; var at = 0f; repeat(looks) { val a = rng.nextFloat() * 2.6f - 1.3f; val w = worth(run, a); if (w > top) { top = w; at = a } }; return at }
/** Plays quickly until the guest is served (or the run is lost) and lets the next one in: for pictures of later guests. */
fun serve(run: Run, rng: Random) {
    var rest = 0f; while (run.phase == Phase.PLAY) { run.step(1f / 60); rest += 1f / 60; run.events.clear(); if (run.air == NONE && rest > 1.3f) { rest = 0f; run.fire(best(run, 30, rng)) } }
    if (run.phase == Phase.SERVED) { repeat(120) { run.step(1f / 60); run.events.clear() }; run.take(run.offer().firstOrNull()); run.serve() }
}
/** `goals`: what this player also tries for; whoever wants to shoot a big fruit does so, whatever else they know. */
fun play(bot: Bot, seed: Int, most: Int = 40, goals: Goals? = null, save: Save? = null): Played {
    val rng = Random(seed); val run = Run(seed); val watch = goals?.let { it.begin(); Watch(it, run) }; fun asks(g: Goal) = goals != null && (0 until Goals.OPEN).any { goals[it] == g && !goals.has(g) }
    var t = 0f; val dt = 1f / 60; var fruits = 0; var guests = 0; val chains = ArrayList<Int>(); var last = 0; var full = 0.0; var ticks = 0
    fun tick() { run.step(dt); t += dt; ticks++; full += run.basket.fruit.sumOf { (it.r * it.r * 3.14f).toDouble() }; for (e in run.events) { if (e is Event.Off) fruits++; watch?.see(e) }; run.events.clear(); if (run.chain < last && last > 1) chains += last; last = run.chain }
    while (guests < most) {
        var rest = 0f
        while (run.phase == Phase.PLAY) {
            tick(); rest += dt; if (run.air != NONE || rest < bot.pause || t > 7200f) { if (t > 7200f) error("a run without end: seed $seed"); continue }; rest = 0f
            if ((bot == Bot.SKILLED || asks(Goal.BIG_5) || asks(Goal.BLAST_18) || asks(Goal.BIG_20) || asks(Goal.BLAST_35)) && run.heavy == NONE && (run.vine.lowest < Rules.LINE + 2.6f || rng.nextInt(4) == 0)) run.basket.fruit.filter { it.kind in Rules.HEAVY until HONEY }.minByOrNull { it.kind }?.let { run.lift(it) }
            var at = rng.nextFloat() * 2.4f - 1.2f
            if (bot != Bot.MASH) { var top = -1e9f; repeat(bot.looks) { val a = rng.nextFloat() * 2.6f - 1.3f; val w = worth(run, a); if (w > top) { top = w; at = a } }
                if (bot == Bot.SKILLED && run.heavy == NONE && top < 1.5f) { run.swap(); var two = -1e9f; var b = at; repeat(bot.looks) { val a = rng.nextFloat() * 2.6f - 1.3f; val w = worth(run, a); if (w > two) { two = w; b = a } }; if (two > top) at = b else run.swap() } }
            run.fire(at)
        }
        if (run.phase == Phase.LOST) break
        guests++; var w = 0f; while (w < 2.6f) { tick(); w += dt }
        save?.let { it.serve(it.next(seed, run.stage)); goals?.top(Goal.MET_18, it.met) }; run.take(run.offer().firstOrNull()); run.serve(); t += 2f
    }
    return Played(guests, run.shots.toDouble() / (guests + 1), t.toDouble(), fruits.toDouble() / run.shots, run.merges.toDouble() / run.shots, run.bestChain, run.score, chains.average().takeIf { !it.isNaN() } ?: 0.0, full / ticks / (Rules.WIDE * Rules.RIM))
}

/** One who plays run after run and tries for the goals. `then` is told after each: the run, the goals and the minutes gone by. */
fun career(bot: Bot, seed: Int, runs: Int, then: (Int, Goals, Double) -> Unit) { val goals = Goals(); val save = Save(); var t = 0.0; repeat(runs) { t += play(bot, seed * 1009 + it, 25, goals, save).seconds / 60; goals.fresh.clear(); then(it, goals, t) } }

fun main(args: Array<String>) {
    if (args.firstOrNull() == "goals") {
        val runs = args.getOrNull(1)?.toInt() ?: 30; val who = 5
        for ((bot, many) in listOf(Bot.MASH to runs, Bot.CASUAL to runs, Bot.SKILLED to runs / 3)) {
            // How many are done after each run, the minutes, and for how many runs each goal stood open.
            val done = Array(many) { IntArray(who) }; val min = DoubleArray(many); val open = IntArray(Goal.entries.size)
            (0 until who).toList().parallelStream().forEach { w -> val before = IntArray(Goals.OPEN); val seen = IntArray(Goal.entries.size); career(bot, w + 1, many) { n, g, t -> done[n][w] = g.finished; synchronized(min) { min[n] += t / who }; for (i in before.indices) g[i]?.let { seen[it.ordinal]++ } }; synchronized(open) { seen.forEachIndexed { i, v -> open[i] += v } } }
            println("$bot, goals done after a run: " + done.indices.filter { it < 5 || it % 5 == 4 }.joinToString("  ") { "${it + 1}: ${done[it].sorted()[who / 2]} (%.0f min)".format(min[it]) }); println("   runs each stood open: " + Goal.entries.joinToString(" ") { "$it %.1f".format(open[it.ordinal].toFloat() / who) })
        }
        return
    }
    val runs = args.firstOrNull()?.toInt() ?: 24
    for (bot in Bot.entries) {
        val began = System.nanoTime(); val all = (1..runs).toList().parallelStream().map { play(bot, it * 7919) }.toList(); val s = all.map { it.guests }.sorted()
        println("%-8s guests %d %d %d (quarters), best %d | shots a guest %.1f | a run %.0f s, a guest %.0f s | off a shot %.1f, merges a shot %.1f | chains %.1f, longest %d | basket %.0f%% full | score %d | %.1f s".format(
            bot, s[s.size / 4], s[s.size / 2], s[s.size * 3 / 4], s.last(), all.map { it.shots }.average(), all.map { it.seconds }.average(), all.map { it.seconds / (it.guests + 1) }.average(), all.map { it.each }.average(), all.map { it.merges }.average(), all.map { it.chains }.average(), all.maxOf { it.chain }, all.map { it.full }.average() * 100, all.map { it.score }.average().toInt(), (System.nanoTime() - began) / 1e9))
    }
}
