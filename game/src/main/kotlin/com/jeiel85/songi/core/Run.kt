package com.jeiel85.songi.core

import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/** Things that guests leave as thanks. They last for the run. */
enum class Tool(val most: Int) {
    /** Bees fetch fruit from the vine every few shots. */ BEES(4), /** Fruits of a kind draw one another in the basket. */ MAGNET(3), /** More honey on the vine. */ HONEY(3),
    /** A big fruit from the sling bursts wider. */ BLAST(3), /** Picked fruit is now and then one kind bigger. */ RIPE(4), /** The vine waits a shot longer. */ PATIENCE(2),
    /** Long chains spit seeds at the vine. */ SEEDS(4), /** Now and then the sling gets a fruit of every kind. */ RAINBOW(3), /** What is shot falls into the basket as well. */ TWIN(3)
}

enum class Phase { PLAY, /** The order is filled: the harvest falls, a tool is chosen. */ SERVED, LOST }

/** What happened, for the eyes and the ears. */
sealed class Event {
    class Shot(val kind: Int) : Event(); class Bounce(val x: Float, val y: Float) : Event(); class Stuck(val x: Float, val y: Float, val kind: Int) : Event()
    /** One fruit of `of` comes off; `n` counts from 0. `held`: it was matched, not only hanging on those. */
    class Off(val x: Float, val y: Float, val kind: Int, val n: Int, val held: Boolean) : Event()
    class Picked(val x: Float, val y: Float, val all: Int, val score: Int) : Event()
    class Merge(val x: Float, val y: Float, val kind: Int, val chain: Int, val score: Int) : Event(); class Given(val x: Float, val y: Float, val kind: Int, val left: Int) : Event()
    class Boom(val x: Float, val y: Float, val reach: Float, val kind: Int) : Event(); class Bee(val x: Float, val y: Float) : Event(); class Seed(val x: Float, val y: Float, val tx: Float, val ty: Float) : Event()
    class Spill(val x: Float, val y: Float, val kind: Int, val score: Int) : Event(); class Dust(val x: Float, val y: Float) : Event(); class Thud(val force: Float) : Event()
    object Row : Event(); object Shaken : Event(); object Served : Event(); object Lost : Event(); class Jackpot(val x: Float, val y: Float) : Event()
}

/** Dice whose state can be copied, so that a run can be tried out ahead. */
class Dice(private var s: Long) : Random() { val state get() = s; override fun nextBits(bitCount: Int): Int { s += -7046029254386353131L; var z = s; z = (z xor (z ushr 30)) * -4658895280553007687L; z = (z xor (z ushr 27)) * -7723592293110705685L; z = z xor (z ushr 31); return if (bitCount == 0) 0 else (z ushr (64 - bitCount)).toInt() }; fun copy() = Dice(s) }

/** What a shot would do: its way in corners (x, y, x, y, …) and where it would come to hang (null: nowhere). */
class Look(val way: FloatArray, val end: Spot?, val x: Float, val y: Float)

/** A run: guest after guest, until the vine is down to the line. */
class Run(val seed: Int, val tools: IntArray = IntArray(Tool.entries.size), private val gear: IntArray = IntArray(Gear.entries.size)) {
    private var dice = Dice(seed * 1_000_003L)
    var stage = 1; private set
    var vine = Vine(); private set
    var basket = Basket(); private set
    var phase = Phase.PLAY; private set
    var score = 0; private set
    var shots = 0; private set
    /** What the guest still wants: how many of each kind. */
    var wants = IntArray(Fruit.entries.size); private set
    var load = 0; private set
    var next = 0; private set
    /** A big fruit from the basket is in the sling, before `load`. */
    var heavy = NONE; private set
    /** The fruit in the air. */
    var air = NONE; private set
    var ax = 0f; private set
    var ay = 0f; private set
    /** It came out of the basket and will burst. */
    var big = false; private set
    private var adx = 0f; private var ady = 0f; private var carry = 0f
    /** Shots until the next row. */
    var waits = 0; private set
    var chain = 0; private set
    private var link = 0f
    var bestChain = 0; private set
    var merges = 0; private set
    var given = 0; private set
    /** How often the basket can still be shaken. */
    var shakes = 0; private set
    /** Coins earned in this run. */
    var purse = 0; private set
    private var ids = 0
    private var bees = 0; private var bows = 0; private var spill = 0f
    /** Whether it was gone on with after an end already. */
    var revived = false; private set
    val events = ArrayList<Event>()
    val patience get() = Rules.patience(stage) + this[Tool.PATIENCE] + if (stage <= this[Gear.ALMANAC]) 1 else 0
    operator fun get(t: Tool) = tools[t.ordinal]
    operator fun get(g: Gear) = gear[g.ordinal]

    init { repeat(this[Gear.KEEPSAKE]) { take(offer().firstOrNull()) }; shakes = 1 + this[Gear.APRON]; repeat(Rules.rows(1)) { vine.grow(vine.sprout(1, dice, honey())) }; vine.slide = 0f; wants = order(1, dice); waits = patience; load = draw(); next = draw() }
    private fun honey() = .025f + this[Tool.HONEY] * .02f

    /** The run as it stands, as one line: what is left of it when the system closes the game. Null while a fruit is in the air (then the line before the shot serves). `1;seed;stage;phase;score;shots;in the sling;next;big one;shots until a row;longest chain;merges;given;shakes;coins;bees;bows;gone on with;dice;tools,…;gear,…;wants,…;vine;kind,x,y,size (in thousandths)/…`. */
    val line: String? get() = if (air != NONE) null else (listOf(1, seed, stage, phase.ordinal, score, shots, load, next, heavy, waits, bestChain, merges, given, shakes, purse, bees, bows, if (revived) 1 else 0, dice.state, tools.joinToString(","), gear.joinToString(","), wants.joinToString(","), vine.line) + basket.fruit.joinToString("/") { "${it.kind},${mil(it.x)},${mil(it.y)},${mil(it.r)}" }).joinToString(";")
    private fun mil(v: Float) = (v * 1000).roundToInt()

    fun copy(): Run { val o = Run(seed, IntArray(tools.size), gear); tools.copyInto(o.tools); o.dice = dice.copy(); o.stage = stage; o.vine = vine.copy(); o.basket = basket.copy(); o.phase = phase; o.score = score; o.shots = shots; o.wants = wants.copyOf(); o.load = load; o.next = next; o.heavy = heavy; o.air = air; o.ax = ax; o.ay = ay; o.big = big; o.adx = adx; o.ady = ady; o.carry = carry
        o.waits = waits; o.chain = chain; o.link = link; o.bestChain = bestChain; o.merges = merges; o.given = given; o.ids = ids; o.shakes = shakes; o.purse = purse; o.bees = bees; o.bows = bows; o.spill = spill; o.revived = revived; return o }

    /** The sling gets kinds that are still on the vine, mostly such as can be reached. */
    private fun draw(): Int {
        if (this[Tool.RAINBOW] > 0 && ++bows >= 11 - 2 * this[Tool.RAINBOW]) { bows = 0; return RAINBOW }
        val open = ArrayList<Int>(); vine.each { r, c, v -> if (v < HONEY && vine.near(r, c).any { it.row > r && vine[it.row, it.col] == NONE }) open += v }
        val all = vine.kinds.toList(); return if (open.isNotEmpty() && dice.nextFloat() < .8f) open[dice.nextInt(open.size)] else if (all.isNotEmpty()) all[dice.nextInt(all.size)] else dice.nextInt(Rules.kinds(stage))
    }
    fun swap() { if (heavy != NONE || phase != Phase.PLAY) return; val a = load; load = next; next = a }
    /** Puts a big fruit of the basket into the sling. */
    fun lift(b: Body): Boolean { if (phase != Phase.PLAY || heavy != NONE || b.kind !in Rules.HEAVY until HONEY || !basket.fruit.remove(b)) return false; heavy = b.kind; return true }
    /** Gives it back. */
    fun lower() { if (heavy == NONE) return; basket.fruit += Body(ids++, heavy, Rules.SLING_X, Rules.RIM, 0f, 0f, Rules.SIZE[heavy] * .8f); heavy = NONE }

    private fun reach(kind: Int) = (Rules.REACH + (kind - Rules.HEAVY) * Rules.GROW) * (1 + .2f * this[Tool.BLAST] + .06f * this[Gear.STRAP])
    /** Where a shot at `angle` (0 is straight up, right is positive) would go. */
    fun look(angle: Float): Look {
        val pts = ArrayList<Float>(); var x = Rules.SLING_X; var y = Rules.SLING_Y; pts += x; pts += y; val a = angle.coerceIn(-1.4f, 1.4f); var dx = sin(a); val dy = cos(a); val s = Rules.STEP; val wall = if (heavy != NONE) .7f else .45f
        repeat(1500) {
            x += dx * s; y += dy * s
            if (x < wall || x > Rules.WIDE - wall) { x = x.coerceIn(wall, Rules.WIDE - wall); dx = -dx; pts += x; pts += y }
            if (y > Rules.TOP - Rules.R || vine.touched(x, y, if (heavy != NONE) 1.1f else .9f) != null) { pts += x; pts += y; return Look(pts.toFloatArray(), if (heavy != NONE) null else vine.berth(x, y), x, y) }
        }
        return Look(pts.toFloatArray(), null, x, y)
    }
    fun fire(angle: Float): Boolean {
        if (phase != Phase.PLAY || air != NONE) return false
        val a = angle.coerceIn(-1.4f, 1.4f); big = heavy != NONE; if (big) { air = heavy; heavy = NONE } else { air = load; load = next; next = draw() }
        ax = Rules.SLING_X; ay = Rules.SLING_Y; adx = sin(a); ady = cos(a); carry = 0f; shots++; waits--; events += Event.Shot(air); return true
    }

    /** Shakes the basket: everything in it jumps and finds new neighbours. */
    fun shake(): Boolean {
        if (phase != Phase.PLAY || shakes <= 0 || basket.fruit.none { it.y < Rules.RIM }) return false
        shakes--; for (b in basket.fruit) if (b.y < Rules.RIM + 1) { b.vx += (dice.nextFloat() - .5f) * 15f; b.vy += 6f + dice.nextFloat() * 5f; b.y += .02f }; events += Event.Shaken; return true
    }
    fun moreShakes(n: Int) { shakes += n }

    private fun fall(x: Float, y: Float, kind: Int, push: Float = 1.6f) {
        if (kind == KNOT) { events += Event.Dust(x, y); score += 15; return }
        val k = if (kind < Fruit.PEACH.ordinal && dice.nextFloat() < .08f * this[Tool.RIPE]) kind + 1 else kind
        basket.fruit += Body(ids++, k, x, y, (dice.nextFloat() - .5f) * push * 2, dice.nextFloat() * push, Rules.R * .95f)
    }
    /** Takes these off the vine, and what hung on them. Returns how many. */
    private fun off(spots: Collection<Spot>): Int {
        var n = 0
        for (s in spots) { val v = vine[s.row, s.col]; if (v == NONE) continue; val x = vine.x(s.row, s.col); val y = vine.y(s.row); vine[s.row, s.col] = NONE; events += Event.Off(x, y, v, n++, true); fall(x, y, v) }
        for (s in vine.loose()) { val v = vine[s.row, s.col]; val x = vine.x(s.row, s.col); val y = vine.y(s.row); vine[s.row, s.col] = NONE; events += Event.Off(x, y, v, n++, false); fall(x, y, v, .6f) }
        vine.trim(); return n
    }
    private fun lowest(n: Int): List<Spot> { val l = ArrayList<Spot>(); vine.each { r, c, v -> if (v != KNOT && vine.near(r, c).any { it.row > r && vine[it.row, it.col] == NONE } || r == vine.size - 1) l += Spot(r, c) }; l.shuffle(dice); return l.sortedByDescending { it.row / 2 }.take(n) }

    private fun land() {
        val kind = air; air = NONE; val before = score
        val all = if (big) {
            val reach = reach(kind); events += Event.Boom(ax, ay, reach, kind); val hit = ArrayList<Spot>(); vine.each { r, c, _ -> if (hypot(vine.x(r, c) - ax, vine.y(r) - ay) < reach + .35f) hit += Spot(r, c) }; off(hit)
        } else {
            val s = vine.berth(ax, ay)!!; val hit = LinkedHashSet<Spot>()
            if (kind == RAINBOW) { vine[s.row, s.col] = RAINBOW; for (k in vine.near(s.row, s.col).map { vine[it.row, it.col] }.filter { it in 0 until HONEY }.toSet()) { val g = HashSet<Spot>(); for (n in vine.near(s.row, s.col)) if (vine[n.row, n.col] == k) g += vine.group(n, k); if (g.size >= 2) hit += g }; vine[s.row, s.col] = if (hit.isEmpty()) vine.near(s.row, s.col).map { vine[it.row, it.col] }.firstOrNull { it in 0 until HONEY } ?: 0 else NONE }
            else { vine[s.row, s.col] = kind; val g = vine.group(s, kind); if (g.size >= 3) hit += g }
            events += Event.Stuck(vine.x(s.row, s.col), vine.y(s.row), kind)
            if (hit.isNotEmpty()) { val honey = hit.flatMap { vine.near(it.row, it.col) }.filter { vine[it.row, it.col] == HONEY }; hit += honey; if (kind != RAINBOW && dice.nextFloat() < .34f * this[Tool.TWIN]) fall(ax, ay, kind) }
            off(hit)
        }
        if (all > 0) { val s = all * 10 * max(1, all / 3); score += s; events += Event.Picked(ax, ay, all, score - before) }
        if (all >= 10 && stage < 8) waits++
        if (this[Tool.BEES] > 0 && ++bees >= 7 - this[Tool.BEES] / 2) { bees = 0; val l = lowest(1 + this[Tool.BEES]); for (s in l) events += Event.Bee(vine.x(s.row, s.col), vine.y(s.row)); off(l) }
        if (waits <= 0) { repeat(Rules.drop(stage)) { grow() }; waits = patience }
        if (vine.size < Rules.rows(stage) - 2) grow()
    }
    private fun grow() { vine.grow(vine.sprout(stage, dice, honey())); events += Event.Row }

    fun step(dt: Float) {
        if (vine.slide > 0f) vine.slide = max(0f, vine.slide - dt * 3.2f)
        if (air != NONE) {
            val wall = if (big) .7f else .45f; carry += Rules.SPEED * dt
            while (carry >= Rules.STEP && air != NONE) {
                carry -= Rules.STEP; ax += adx * Rules.STEP; ay += ady * Rules.STEP
                if (ax < wall || ax > Rules.WIDE - wall) { ax = ax.coerceIn(wall, Rules.WIDE - wall); adx = -adx; events += Event.Bounce(ax, ay) }
                if (ay > Rules.TOP - Rules.R || vine.touched(ax, ay, if (big) 1.1f else .9f) != null) land()
            }
        }
        basket.step(dt, this[Tool.MAGNET] * 14f); if (basket.blow > 1.2f) events += Event.Thud(basket.blow)
        link -= dt; if (link <= 0f) chain = 0
        merge(); give(); overflow(dt)
        if (phase == Phase.PLAY && air == NONE && vine.slide <= 0f && vine.lowest < Rules.LINE) { phase = Phase.LOST; events += Event.Lost }
    }
    private fun merge() {
        val (a, b) = basket.pair() ?: return
        val honey = a.kind == HONEY || b.kind == HONEY; val from = if (a.kind == HONEY) b.kind else a.kind; if (a.kind == HONEY && b.kind == HONEY) { basket.fruit.remove(b); return }
        basket.fruit.remove(a); basket.fruit.remove(b); val x = if (honey) (if (a.kind == HONEY) b.x else a.x) else (a.x + b.x) / 2; val y = if (honey) (if (a.kind == HONEY) b.y else a.y) else (a.y + b.y) / 2
        chain++; link = Rules.LINKED; bestChain = max(bestChain, chain); merges++
        if (from == Fruit.WATERMELON.ordinal) { val s = 5000 * chain; score += s; purse += 50; events += Event.Jackpot(x, y); events += Event.Merge(x, y, from, chain, s); basket.shove(x, y, 5f, 14f); val l = ArrayList<Spot>(); vine.each { r, c, _ -> l += Spot(r, c) }; off(l); repeat(Rules.rows(stage) - 1) { grow() }; return }
        val k = from + 1; val s = Rules.WORTH[k] * chain; score += s
        basket.fruit += Body(ids++, k, x, y, (a.vx + b.vx) / 2, (a.vy + b.vy) / 2 + 3.4f, max(a.r, b.r)).also { it.knock = 1f; it.turn = a.turn }
        events += Event.Merge(x, y, k, chain, s); basket.shove(x, y, Rules.SIZE[k] + .6f, 1.5f + k * .35f)
        if (this[Tool.SEEDS] > 0 && (chain == 5 || chain == 10)) { val l = lowest(1 + this[Tool.SEEDS]); for (t in l) events += Event.Seed(x, y, vine.x(t.row, t.col), vine.y(t.row)); off(l) }
    }
    private fun give() {
        if (phase != Phase.PLAY) return
        val b = basket.fruit.firstOrNull { it.kind < HONEY && wants[it.kind] > 0 && it.age > .3f && it.y < Rules.RIM + .5f } ?: return
        basket.fruit.remove(b); wants[b.kind]--; given++; score += Rules.WORTH[b.kind]; events += Event.Given(b.x, b.y, b.kind, wants.sum())
        if (wants.sum() == 0) { purse += pay(stage); phase = Phase.SERVED; events += Event.Served; harvest() }
    }
    /** The guest helps: the lowest rows all come down at once. */
    private fun harvest() { val l = ArrayList<Spot>(); val from = vine.size - Rules.harvest(stage); vine.each { r, c, _ -> if (r >= from) l += Spot(r, c) }; off(l) }
    private fun overflow(dt: Float) {
        spill -= dt; for (b in basket.fruit) b.over = if (b.y + b.r > Rules.RIM + .25f && b.age > 1f && abs(b.vy) < 2.5f) b.over + dt else 0f
        if (spill > 0f) return; val b = basket.fruit.filter { it.over > .9f }.minByOrNull { it.kind } ?: return
        basket.fruit.remove(b); spill = .12f; val s = if (b.kind < HONEY) Rules.WORTH[b.kind] / 2 else 5; score += s; events += Event.Spill(b.x, b.y, b.kind, s)
    }

    /** Three tools to choose from (fewer when little is left to learn). */
    fun offer(): List<Tool> = Tool.entries.filter { this[it] < it.most }.shuffled(dice).take(3)
    fun take(t: Tool?) { if (t != null) tools[t.ordinal]++ }
    /** The next guest. */
    fun serve() { check(phase == Phase.SERVED); stage++; shakes = max(shakes, minOf(shakes + 1, 3 + this[Gear.APRON])); wants = order(stage, dice); phase = Phase.PLAY; waits = patience; while (vine.size < Rules.rows(stage)) grow(); val k = vine.kinds; if (load < HONEY && load !in k) load = draw(); if (next < HONEY && next !in k) next = draw() }
    val canRevive get() = phase == Phase.LOST && !revived
    /** Going on after the end: the lower half of the vine falls into the basket. */
    fun revive() { check(canRevive); revived = true; phase = Phase.PLAY; val l = ArrayList<Spot>(); val from = vine.size - 6; vine.each { r, c, _ -> if (r >= from) l += Spot(r, c) }; off(l); waits = patience + 1 }

    companion object {
        /** The run that wrote this line; null where the line makes no sense. */
        fun read(line: String): Run? {
            val p = line.split(";"); if (p.size != 24 || p[0] != "1") return null
            val n = p.subList(0, 18).map { it.toIntOrNull() ?: return null }; val kinds = Fruit.entries.indices; fun fits(k: Int) = k in kinds || k == RAINBOW
            if (n[2] !in 1..9999 || n[3] !in Phase.entries.indices || !fits(n[6]) || !fits(n[7]) || n[8] != NONE && n[8] !in kinds || listOf(4, 5, 10, 11, 12, 13, 14, 15, 16).any { n[it] < 0 } || n[17] !in 0..1) return null
            fun numbers(s: String, most: List<Int>) = s.split(",").map { it.toIntOrNull() ?: -1 }.takeIf { it.size == most.size && it.indices.all { i -> it[i] in 0..most[i] } }
            val dice = p[18].toLongOrNull() ?: return null; val tools = numbers(p[19], Tool.entries.map { it.most }) ?: return null; val gear = numbers(p[20], Gear.entries.map { it.most }) ?: return null
            val wants = numbers(p[21], Fruit.entries.map { 99 }) ?: return null; val vine = Vine.read(p[22]) ?: return null
            val fruit = if (p[23].isEmpty()) emptyList() else p[23].split("/").map { b -> b.split(",").map { it.toIntOrNull() ?: return null }.takeIf { it.size == 4 && (it[0] in kinds || it[0] == HONEY) && it[3] > 0 } ?: return null }; if (fruit.size > 400) return null
            val r = Run(n[1], IntArray(Tool.entries.size), gear.toIntArray()); tools.forEachIndexed { i, v -> r.tools[i] = v }; r.dice = Dice(dice); r.stage = n[2]; r.phase = Phase.entries[n[3]]; r.score = n[4]; r.shots = n[5]; r.load = n[6]; r.next = n[7]; r.heavy = n[8]; r.waits = n[9]
            r.bestChain = n[10]; r.merges = n[11]; r.given = n[12]; r.shakes = n[13]; r.purse = n[14]; r.bees = n[15]; r.bows = n[16]; r.revived = n[17] == 1; r.wants = wants.toIntArray(); r.vine = vine
            r.basket = Basket().also { b -> for (f in fruit) b.fruit += Body(r.ids++, f[0], (f[1] / 1000f).coerceIn(0f, Rules.WIDE), (f[2] / 1000f).coerceIn(0f, Rules.TOP + 9f), 0f, 0f, f[3] / 1000f).also { it.age = .5f } }
            return r
        }
        fun pay(stage: Int) = 5 + 2 * stage
        /** What the guest of a stage asks for. */
        fun order(stage: Int, dice: Random): IntArray {
            val w = IntArray(Fruit.entries.size); val p = Fruit.PEACH.ordinal
            when {
                stage == 1 -> w[p]++
                stage == 2 -> w[p + 1]++
                stage == 3 -> { w[p]++; w[p + 1]++ }
                stage == 4 -> w[p + 2]++
                stage == 5 -> { w[p + 1]++; w[p + 2]++ }
                // From then on: a big one, and more beside it every few guests.
                else -> { val more = (stage - 6) / 2; if (stage % 5 == 0) w[p + 3]++ else w[p + 2]++; repeat(1 + more) { w[p + dice.nextInt(if (stage > 10) 3 else 2)]++ } }
            }
            return w
        }
    }
}
