package com.jeiel85.songi.view

import com.badlogic.gdx.Gdx
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.OrthographicCamera
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.MathUtils
import com.badlogic.gdx.utils.Align
import com.jeiel85.songi.core.Body
import com.jeiel85.songi.core.Event
import com.jeiel85.songi.core.Fruit
import com.jeiel85.songi.core.Gear
import com.jeiel85.songi.core.HONEY
import com.jeiel85.songi.core.KNOT
import com.jeiel85.songi.core.NONE
import com.jeiel85.songi.core.Phase
import com.jeiel85.songi.core.RAINBOW
import com.jeiel85.songi.core.Rules
import com.jeiel85.songi.core.Run
import com.jeiel85.songi.core.Tool
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

private const val TICK = 1f / 120
private const val MIDDLE = Rules.WIDE / 2
/** The beam along the front of the crate, on which the farmer, the sling and the guest stand. */
private const val BEAM = 5.05f

/** The play field: shows a run, gives it time, and turns what happens in it into something to see, hear and feel. */
class Field(private val kit: Kit, private val feel: Feel, val run: Run) {
    val cam = OrthographicCamera()
    val bits = Bits(kit)
    var px = 1f; private set
    var low = -2.3f; private set
    var high = 20.5f; private set
    var time = 0f; private set
    private var owed = 0f; private var stop = 0f; private var slow = 0f
    private var shake = 0f; private var punch = 0f; private var flash = 0f
    private var topGap = 0f
    private var shown = 0f; private var tally = 0f
    private val dice = Random(2)
    private class Later(var wait: Float, val name: String, val volume: Float, val pitch: Float)
    private val later = ArrayList<Later>()
    private class Ring(val x: Float, val y: Float, val r: Float, val color: Color, val life: Float) { var age = 0f }
    private val rings = ArrayList<Ring>()
    private class Spit(val x: Float, val y: Float, val tx: Float, val ty: Float) { var age = 0f }
    private val spits = ArrayList<Spit>()
    /** Fruit on its way to the guest. */
    private class Gift(val x: Float, val y: Float, val kind: Int) { var age = 0f }
    private val gifts = ArrayList<Gift>()
    /** The chain that is running, what it has earned, and how long it is still shown. */
    private var chain = 0; private var sum = 0; private var chained = 0f
    /** Where the thumb aims, or NaN. */
    var aim = Float.NaN; private set
    private var pulling = false; private var aiming = false
    private var way = FloatArray(0); private var end: FloatArray? = null
    /** A shot asked for while another is in the air. */
    private var queued = Float.NaN
    private var twang = 0f; private var twangTo = 0f
    private var cheer = 0f; private var hop = 0f
    /** Which guest stands there, and where: 0 in place, 1 out of the picture. */
    var guest = 0; private set
    private var away = 1f; private var leaving = false
    /** Whether the player has played before: then nothing is explained. */
    var taught = true
    /** Seconds since the order was filled or the run was lost; panels wait for it. */
    var since = 0f; private set
    var wobble = 0f; private set
    /** Whoever else wants to know what happens (the goals). */
    var seen: (Event) -> Unit = {}

    fun welcome(who: Int) { guest = who; away = 1f; leaving = false; since = 0f; slow = 0f; stop = 0f; gifts.clear() }
    fun resize(w: Int, h: Int, top: Float = 0f, of: Float = 10f) {
        val k = h.toFloat() / w; val need = 23f; cam.viewportWidth = max(11.35f, need / k); cam.viewportHeight = cam.viewportWidth * k
        px = w / cam.viewportWidth; topGap = top * cam.viewportWidth / of; low = -2.35f - (cam.viewportHeight - need) * .42f; high = low + cam.viewportHeight
    }

    // Touch: places are in fruits, y up from the bottom of the crate.
    fun touch(x: Float, y: Float) {
        aiming = false; pulling = false; if (run.phase != Phase.PLAY) return
        if (y < Rules.RIM + .1f) {
            val b = run.basket.fruit.filter { it.kind in Rules.HEAVY until HONEY && hypot(it.x - x, it.y - y) < it.r * 1.15f + .1f }.minByOrNull { hypot(it.x - x, it.y - y) } ?: return
            if (run.lift(b)) { feel.sound("lift", .8f); feel.knock(20, .5f); bits.splash(b.x, b.y, b.r * 2, Ink.JUICE[b.kind]); rings += Ring(MIDDLE, Rules.SLING_Y, 1.6f, Ink.SUN, .3f) } else feel.sound("no", .4f)
            return
        }
        if (hypot(x - NEXT_X, y - NEXT_Y) < .85f) { if (run.heavy == NONE) { run.swap(); feel.sound("swap", .6f); twang = .3f }; return }
        aiming = true; pulling = hypot(x - Rules.SLING_X, y - Rules.SLING_Y) < 1.35f; if (!pulling) drag(x, y)
    }
    fun drag(x: Float, y: Float) {
        if (!aiming || run.phase != Phase.PLAY) { aim = Float.NaN; return }
        val dx = x - Rules.SLING_X; val dy = y - Rules.SLING_Y; val was = aim
        // Pulled back from the sling the shot goes the other way; else it goes to the finger.
        aim = if (pulling) (if (hypot(dx, dy) < .4f || dy > .3f) Float.NaN else MathUtils.atan2(-dx, max(.05f, -dy))) else if (dy < .15f) Float.NaN else MathUtils.atan2(dx, dy)
        if (!aim.isNaN()) { aim = aim.coerceIn(-1.4f, 1.4f); trace(); if (was.isNaN() || abs(was - aim) > .04f) feel.sound("aim", .1f, 1f + abs(aim) * .2f) }
    }
    fun lift() {
        aiming = false; val a = aim; aim = Float.NaN; if (a.isNaN()) return
        if (!shoot(a)) queued = a
    }
    private fun shoot(a: Float): Boolean { if (!run.fire(a)) return false; twang = 1f; twangTo = a; return true }
    private fun trace() {
        val l = run.look(aim); val most = 17f + 5f * run[Gear.SPYGLASS]; val out = ArrayList<Float>(); var left = most; out += l.way[0]; out += l.way[1]; var whole = true
        for (k in 1 until l.way.size / 2) { val x0 = l.way[k * 2 - 2]; val y0 = l.way[k * 2 - 1]; val x1 = l.way[k * 2]; val y1 = l.way[k * 2 + 1]; val d = hypot(x1 - x0, y1 - y0); if (d > left) { out += x0 + (x1 - x0) * left / d; out += y0 + (y1 - y0) * left / d; whole = false; break }; left -= d; out += x1; out += y1 }
        way = out.toFloatArray(); end = if (!whole) null else l.end?.let { floatArrayOf(run.vine.x(it.row, it.col), run.vine.y(it.row)) } ?: floatArrayOf(l.x, l.y)
    }
    fun shakeIt(): Boolean { if (!run.shake()) return false; wobble = 1f; jolt(.5f); feel.sound("shake"); feel.knock(90, .8f); bits.dust(MIDDLE, 0f, 8, 5f); return true }

    fun step(dt: Float) {
        time += dt
        if (stop > 0f) stop -= dt else { val rate = if (slow > 0f) { slow -= dt; .35f } else 1f; owed = min(owed + dt * rate, .1f) }
        while (owed >= TICK) { owed -= TICK; run.step(TICK); hear() }
        if (!queued.isNaN() && run.air == NONE && run.phase == Phase.PLAY) { shoot(queued); queued = Float.NaN }; if (run.phase != Phase.PLAY) queued = Float.NaN
        bits.step(if (slow > 0f) dt * .5f else dt)
        later.removeAll { it.wait -= dt; if (it.wait <= 0f) { feel.sound(it.name, it.volume, it.pitch); true } else false }
        shake = max(0f, shake - dt * (1.2f + shake * 3f)); punch = max(0f, punch - dt * 4f); flash = max(0f, flash - dt * 3.5f); twang = max(0f, twang - dt * 3.4f); wobble = max(0f, wobble - dt * 2f)
        cheer = max(0f, cheer - dt); hop = max(0f, hop - dt); chained = max(0f, chained - dt)
        rings.removeAll { it.age += dt; it.age > it.life }; spits.removeAll { it.age += dt; it.age > .28f }
        gifts.removeAll { g -> g.age += dt; if (g.age >= .5f) { hop = .5f; bits.drops(GUEST_X - .7f, BEAM + 1f, 8, 5f, Ink.JUICE[g.kind]); feel.sound("give", .9f); feel.knock(24, .6f); true } else false }
        if (leaving) away = min(1f, away + dt * 1.1f) else away = max(0f, away - dt * 1.8f)
        if (run.phase == Phase.SERVED && since > .9f) leaving = true
        shown += (run.score - shown) * min(1f, dt * 9f); tally = max(0f, tally - dt * 3f)
        since = if (run.phase == Phase.PLAY) 0f else since + dt
        if (!aim.isNaN()) trace()
    }

    private fun jolt(by: Float) { shake = max(shake, by) }
    /** The steps of a merry scale, higher with every link. */
    private fun note(n: Int): Float { val steps = intArrayOf(0, 2, 4, 7, 9); val k = min(n, 13); return Math.pow(2.0, (steps[k % 5] + 12 * (k / 5)) / 12.0).toFloat() * .6f }
    private fun juice(kind: Int) = when (kind) { HONEY -> Ink.SUN; KNOT -> Ink.SOIL; RAINBOW -> Ink.PAPER; else -> Ink.JUICE[kind] }

    private fun hear() {
        if (run.events.isEmpty()) return
        val all = ArrayList(run.events); run.events.clear(); all.forEach(seen)
        for (e in all) when (e) {
            is Event.Shot -> { feel.sound("shot", .7f, if (run.big) .7f else .95f + dice.nextFloat() * .1f); feel.knock(14, .4f) }
            is Event.Bounce -> { feel.sound("bounce", .4f); bits.dust(e.x + if (e.x < MIDDLE) -.4f else .4f, e.y, 3, 2f, .6f, Ink.LEAF) }
            is Event.Stuck -> { feel.sound("stick", .5f); bits.leaves(e.x, e.y, 1) }
            is Event.Off -> { bits.splash(e.x, e.y, 1.2f, juice(e.kind)); if (e.n < 18) bits.drops(e.x, e.y, 3, 5f, juice(e.kind)); if (e.n % 3 == 0) bits.leaves(e.x, e.y + .3f, 1); if (e.n < 14) later += Later(e.n * .032f, "pick", .5f, note(e.n)) }
            is Event.Picked -> {
                tally = 1f; val big = e.all >= 9; bits.word("+" + commas(e.score), e.x, e.y - .3f, .6f + min(.7f, e.all * .035f), if (big) Ink.SUN else Ink.PAPER)
                if (e.all >= 6) { bits.word("${e.all}송이", e.x, e.y + .7f, .55f + min(.6f, e.all * .03f), Ink.ROSE); punch = max(punch, .6f); feel.sound("drop", min(1f, .4f + e.all * .03f)) }
                if (big) { slow = max(slow, .3f); cheer = 1f; feel.knock(60, .7f) } else feel.knock(12, .3f)
            }
            is Event.Merge -> merge(e)
            is Event.Given -> { gifts += Gift(e.x, e.y, e.kind); rings += Ring(e.x, e.y, 1.8f, Ink.PAPER, .3f) }
            is Event.Boom -> { val c = juice(e.kind); rings += Ring(e.x, e.y, e.reach * 1.2f, c, .4f); rings += Ring(e.x, e.y, e.reach * .8f, Ink.PAPER, .3f); bits.splash(e.x, e.y, e.reach * 1.7f, c); bits.drops(e.x, e.y, 40, 15f, c, 1.7f, 1f); jolt(.75f); stop = max(stop, .06f); flash = max(flash, .3f); punch = 1f; feel.sound("boom"); feel.knock(130, 1f); cheer = 1f }
            is Event.Bee -> { bits.bee(e.x, e.y); feel.sound("bee", .5f) }
            is Event.Seed -> { spits += Spit(e.x, e.y, e.tx, e.ty); feel.sound("spit", .6f) }
            is Event.Spill -> { bits.splash(e.x, e.y, 1.6f, juice(e.kind)); bits.drops(e.x, e.y, 6, 7f, juice(e.kind)); feel.sound("pop", .6f) }
            is Event.Dust -> { bits.dust(e.x, e.y, 6, 4f); feel.sound("knot", .5f) }
            is Event.Thud -> { feel.sound("thud", min(1f, e.force * .05f), 1.15f - min(.5f, e.force * .025f)); if (e.force > 9f) jolt(min(.3f, e.force * .015f)) }
            is Event.Shaken -> Unit
            is Event.Row -> { feel.sound("row", .6f); bits.leaves(1f + dice.nextFloat() * 8, Rules.TOP, 4, 2f) }
            is Event.Served -> { feel.sound("served"); feel.knock(80, .8f); cheer = 2.4f; slow = max(slow, .5f); punch = 1f; bits.word("고마워요", GUEST_X - 1.2f, BEAM + 3f, .62f, Ink.PAPER, 1.5f) }
            is Event.Lost -> { feel.sound("lost"); feel.knock(220, 1f); jolt(.9f) }
            is Event.Jackpot -> { flash = 1f; jolt(1f); stop = max(stop, .12f); slow = max(slow, .9f); rings += Ring(e.x, e.y, 9f, Ink.RED, .7f); bits.drops(e.x, e.y, 90, 20f, Ink.JUICE[8], 2.4f, 1.6f); bits.word("수박 폭발", MIDDLE, 10f, 1.4f, Ink.RED, 2f); feel.sound("jackpot"); feel.knock(260, 1f) }
        }
    }
    private fun merge(e: Event.Merge) {
        val c = juice(e.kind); val s = Rules.SIZE[e.kind]; bits.splash(e.x, e.y, s * 2.6f, c); bits.drops(e.x, e.y, 4 + e.kind * 2, 5f + e.kind, c, 1f + e.kind * .1f, s * .6f); rings += Ring(e.x, e.y, s * 1.7f, if (e.chain >= 5) Ink.SUN else Ink.PAPER, .28f)
        sum = if (chained <= 0f || e.chain == 1) e.score else sum + e.score; chain = e.chain; chained = 1.25f; feel.sound("merge", min(1f, .5f + e.kind * .05f), note(e.chain - 1)); if (e.kind >= 5) feel.sound("merge${min(e.kind, 8)}", .9f)
        // What a chain earns is counted up in one place, over the crate; only the big ones are called out where they come about.
        if (e.kind >= 7) bits.word(Words.fruit[e.kind], e.x, e.y + s + .5f, .8f + (e.kind - 7) * .25f, Ink.SUN, 1.1f)
        if (e.kind >= 5) { stop = max(stop, .02f + (e.kind - 5) * .025f); jolt(.12f + (e.kind - 5) * .14f); punch = max(punch, .4f) }
        if (e.kind >= 7) { slow = max(slow, .45f); flash = max(flash, .3f); cheer = 1.2f }
        feel.knock(8 + e.kind * 7, min(1f, .25f + e.kind * .09f))
    }

    // ---- What is seen
    fun draw() {
        val b = kit.batch; val t = time * 38f; val s = shake * shake * .5f
        cam.zoom = 1f - punch * .03f; cam.position.set(MIDDLE + sin(t * 1.1f) * s + sin(time * 40f) * wobble * .16f, (low + high) / 2 + sin(t * 1.7f + 1) * s, 0f); cam.update()
        Gdx.gl.glClearColor(Ink.NIGHT.r, Ink.NIGHT.g, Ink.NIGHT.b, 1f); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT)
        val vw = cam.viewportWidth; val left = MIDDLE - vw / 2
        b.projectionMatrix = cam.combined; b.begin()
        backdrop(vw); crate(false)
        val fruit = run.basket.fruit; for (f in fruit) kit.draw(kit.disc, f.x + .05f, f.y - .07f, f.r * 2.14f, f.r * 2.14f, 0f, Ink.NIGHT, .55f); for (f in fruit) body(f)
        crate(true); vine(); line(); actors(); guide(); shot(); gifted(); marks(); bits.draw(); bits.words(px); links()
        if (flash > 0f) kit.box(left - 1, low - 1, vw + 2, high - low + 2, Ink.CREAM, flash * .5f)
        b.end()
        // What is written on the screen does not shake.
        cam.zoom = 1f; cam.position.set(MIDDLE, (low + high) / 2, 0f); cam.update(); b.projectionMatrix = cam.combined; b.begin(); hud(left, vw); b.end()
    }
    private fun backdrop(vw: Float) {
        val p = kit.picture("back"); val vh = high - low; val k = max((vw + 1.2f) / p.regionWidth, (vh + 1.2f) / p.regionHeight); kit.draw(p, MIDDLE, (low + high) / 2, p.regionWidth * k, p.regionHeight * k)
        // Everything the vine hangs before is a little darker still.
        kit.box(MIDDLE - vw, low - 1, vw * 2, high - low + 2, Ink.NIGHT, .18f)
    }
    private var board: TextureRegion? = null; private var postL: TextureRegion? = null; private var postR: TextureRegion? = null
    /** The crate: its inside behind the fruit, then (`front`) its posts, its lowest board and the beam before it. */
    private fun crate(front: Boolean) {
        val p = kit.picture("crate"); val iw = IN_R - IN_L; val ih = IN_B - IN_T; val w = Rules.WIDE / iw; val h = (Rules.RIM + .25f) / ih; val x0 = -IN_L * w; val top = Rules.RIM + .25f + IN_T * h
        fun part(u0: Float, v0: Float, u1: Float, v1: Float) = TextureRegion(p, (u0 * p.regionWidth).toInt(), (v0 * p.regionHeight).toInt(), ((u1 - u0) * p.regionWidth).toInt(), ((v1 - v0) * p.regionHeight).toInt())
        fun lay(r: TextureRegion, u0: Float, v0: Float, u1: Float, v1: Float) = kit.draw(r, x0 + (u0 + u1) / 2 * w, top - (v0 + v1) / 2 * h, (u1 - u0) * w, (v1 - v0) * h)
        if (!front) { kit.draw(p, x0 + w / 2, top - h / 2, w, h); kit.batch.setColor(0f, 0f, 0f, .35f); kit.batch.draw(kit.fade, 0f, Rules.RIM - 1.6f, Rules.WIDE, 1.85f); return }
        if (board == null) { board = part(0f, IN_B, 1f, 1f); postL = part(0f, 0f, IN_L, 1f); postR = part(IN_R, 0f, 1f, 1f) }
        lay(postL!!, 0f, 0f, IN_L, 1f); lay(postR!!, IN_R, 0f, 1f, 1f); lay(board!!, 0f, IN_B, 1f, 1f)
        kit.box(-.2f, BEAM - .5f, Rules.WIDE + .4f, .12f, Ink.NIGHT, .4f); kit.draw(board!!, MIDDLE, BEAM - .2f, w * 1.02f, .42f)
    }
    private fun picture(kind: Int) = kit.picture("fruit" + when (kind) { HONEY -> 9; KNOT -> 10; RAINBOW -> 11; else -> kind })
    private fun fruit(kind: Int, x: Float, y: Float, d: Float, turn: Float = 0f, alpha: Float = 1f, wide: Float = 1f, high: Float = 1f, tint: Color = Color.WHITE) = kit.draw(picture(kind), x, y, d * wide, d * high, turn, tint, alpha)
    private fun body(f: Body) {
        val k = f.knock * .1f; fruit(f.kind, f.x, f.y, f.r * 2.06f, f.turn * MathUtils.radiansToDegrees, wide = 1 + k, high = 1 - k)
        // What can go into the sling says so: a slow ring of light.
        if (f.kind in Rules.HEAVY until HONEY && f.y < Rules.RIM && run.heavy == NONE && run.phase == Phase.PLAY) { val a = .5f + .5f * sin(time * 4f + f.id); circle(f.x, f.y, f.r + .06f + a * .05f, .07f, Ink.PAPER, .25f + a * .5f) }
    }
    private fun circle(x: Float, y: Float, r: Float, wide: Float, color: Color, alpha: Float) { val n = 30; for (i in 0 until n) { val a = i * 360f / n; val b = (i + 1.1f) * 360f / n; kit.line(x + MathUtils.cosDeg(a) * r, y + MathUtils.sinDeg(a) * r, x + MathUtils.cosDeg(b) * r, y + MathUtils.sinDeg(b) * r, wide, color, alpha) } }

    private fun vine() {
        val v = run.vine; val sway = sin(time * 1.1f) * .03f; val near = v.lowest < Rules.LINE + 1.8f && run.phase == Phase.PLAY
        fun x(r: Int, c: Int) = v.x(r, c) + sway * (r + 1) * .35f
        fun y(r: Int, c: Int) = v.y(r) + sin(time * 1.7f + c * .8f + r) * .012f
        // (A row that comes in grows out of the branch.)
        fun grown(r: Int) = ((Rules.TOP + .55f - v.y(r)) / 1.05f).coerceIn(0f, 1f)
        v.each { r, c, _ -> val g = grown(r); if (g > 0f) for (n in v.near(r, c)) if (n.row == r - 1 && v[n.row, n.col] != NONE && grown(n.row) > 0f) kit.line(x(n.row, n.col), y(n.row, n.col), x(r, c), y(r, c), .09f, Ink.GREEN); if (y(r, c) < Rules.TOP && (r == 0 || grown(r - 1) <= 0f)) kit.line(x(r, c), y(r, c), x(r, c), Rules.TOP + .3f, .1f, Ink.GREEN) }
        val leaf = kit.picture("bit1")
        v.each { r, c, k ->
            val g = grown(r); if (g <= 0f) return@each
            val quake = if (near && v.y(r) < Rules.LINE + 1.8f) sin(time * 34f + c) * .025f else 0f; val fx = x(r, c) + quake; val fy = y(r, c)
            kit.draw(kit.disc, fx + .04f, fy - .06f, 1.02f * g, 1.02f * g, 0f, Ink.NIGHT, .5f); fruit(k, fx, fy, .97f * g, if (k == RAINBOW) time * 30 else 0f); if (k != KNOT && (r * 7 + c * 5) % 3 != 1) kit.draw(leaf, fx + .02f, fy + .43f * g, .62f * g, .62f * g * leaf.regionHeight / leaf.regionWidth, sin(time * 1.3f + c + r * 2) * 7f + if ((r + c) % 2 == 0) 8f else -8f)
        }
        val p = kit.picture("branch"); val w = cam.viewportWidth + 1.4f; kit.draw(p, MIDDLE, Rules.TOP + .55f, w, w * p.regionHeight / p.regionWidth)
        // How many shots until the next row: leaves on the branch.
        for (k in 0 until run.patience) { val on = k < run.waits; kit.draw(kit.disc, MIDDLE + (k - (run.patience - 1) / 2f) * .5f, Rules.TOP + .5f, .34f, .34f, 0f, Ink.NIGHT, .8f); kit.draw(kit.disc, MIDDLE + (k - (run.patience - 1) / 2f) * .5f, Rules.TOP + .5f, .24f, .24f, 0f, if (!on) Ink.GREEN else if (run.waits == 1) Ink.RED else Ink.SUN) }
    }
    private fun line() {
        val near = Rules.LINE + 2.2f - run.vine.lowest; if (near <= 0f || run.phase != Phase.PLAY) return
        val a = min(1f, near) * (.5f + .4f * sin(time * 7f)); var x = .1f; while (x < Rules.WIDE) { kit.box(x, Rules.LINE - .54f, .42f, .08f, Ink.RED, a); x += .68f }
    }

    private fun figure(name: String, x: Float, y: Float, tall: Float, flip: Boolean = false, alpha: Float = 1f, lean: Float = 0f) { val p = kit.picture(name); val k = tall / 512f; kit.batch.setColor(1f, 1f, 1f, alpha); val w = p.regionWidth * k * if (flip) -1 else 1; val h = p.regionHeight * k; kit.batch.draw(p, x - w / 2, y, w / 2, 0f, w, h, 1f, 1f, lean) }
    private fun actors() {
        val breath = 1 + .01f * sin(time * 2.4f)
        // The farmer.
        val pose = when { run.phase == Phase.LOST -> 4; cheer > 0f -> 2; run.heavy != NONE -> 5; run.vine.lowest < Rules.LINE + 1.8f -> 3; !aim.isNaN() -> 1; else -> 0 }
        kit.draw(kit.disc, FARMER_X, BEAM + .02f, 1.9f, .2f, 0f, Ink.NIGHT, .5f); figure("farmer$pose", FARMER_X, BEAM - .04f + if (pose == 2) abs(sin(time * 9f)) * .22f else 0f, 2.75f * breath)
        // The guest, and what is wanted.
        val gx = GUEST_X + away * 4f; val walk = if (away in .01f..0.99f) abs(sin(time * 11f)) * .16f else 0f; val jump = if (hop > 0f) sin((1 - hop / .5f) * MathUtils.PI) * .45f else 0f
        kit.draw(kit.disc, gx, BEAM + .02f, 1.8f, .2f, 0f, Ink.NIGHT, .5f); figure("guest$guest", gx, BEAM - .04f + walk + jump, 2.7f * breath, flip = leaving, lean = if (walk > 0f) sin(time * 11f) * 4f else 0f)
        if (away < .05f && run.phase == Phase.PLAY) order()
        sling()
        // The next one, on the beam; pressed, it changes places with the one in the sling.
        kit.draw(kit.disc, NEXT_X, BEAM + .02f, .8f, .12f, 0f, Ink.NIGHT, .5f); if (run.next != NONE) fruit(run.next, NEXT_X, BEAM + .36f, .72f)
    }
    private fun order() {
        val kinds = run.wants.indices.filter { run.wants[it] > 0 }; if (kinds.isEmpty()) return
        val pop = Interpolation.swingOut.apply(min(1f, (time % 1000f))); val w = .5f + kinds.size.coerceAtMost(2) * .98f; val h = if (kinds.size > 2) 2.1f else 1.25f; val x = GUEST_X - 1.15f - w / 2; val y = BEAM + 1.55f + h / 2
        kit.line(x + w / 2 - .25f, y - h / 2 + .2f, GUEST_X - .75f, BEAM + 1.45f, .22f, Ink.CREAM); kit.draw(kit.picture("bubble"), x + .04f, y - .07f, w * pop, h * pop, 0f, Ink.NIGHT, .6f); kit.draw(kit.picture("bubble"), x, y, w * pop, h * pop, 0f, Ink.CREAM)
        for ((n, k) in kinds.withIndex()) { val cx = x + if (kinds.size == 1) 0f else (n % 2 - .5f) * .96f; val cy = y + if (kinds.size > 2) (if (n < 2) .48f else -.46f) else 0f; fruit(k, cx, cy, .86f); if (run.wants[k] > 1) { kit.draw(kit.disc, cx + .34f, cy - .3f, .46f, .46f, 0f, Ink.RED); kit.write("${run.wants[k]}", cx + .34f, cy - .3f, .34f, px, Ink.PAPER) } }
    }
    private fun sling() {
        val p = kit.picture("sling"); val h = 2.25f; val w = h * p.regionWidth / p.regionHeight; val x = Rules.SLING_X; val tipY = BEAM - .1f + h * .93f; val tip = w * .4f
        kit.draw(kit.disc, x, BEAM + .02f, 1.3f, .16f, 0f, Ink.NIGHT, .5f)
        // The pouch: drawn back against the aim, or still trembling after a shot.
        val a = if (!aim.isNaN()) aim else twangTo; val back = if (!aim.isNaN()) .62f else sin(twang * 26f) * twang * .3f; val bx = x - sin(a) * back; val by = Rules.SLING_Y + .1f - MathUtils.cos(a) * back
        kit.line(x - tip, tipY, bx, by, .13f, Ink.NIGHT); kit.draw(p, x, BEAM - .1f + h / 2, w, h); kit.line(x + tip, tipY, bx, by, .13f, Ink.RUST); kit.line(x - tip, tipY, bx, by, .09f, Ink.RUST)
        val k = if (run.heavy != NONE) run.heavy else run.load; if (k == NONE || run.phase == Phase.LOST) return
        val d = if (run.heavy != NONE) 1.7f + .05f * sin(time * 8f) else .97f; if (run.air != NONE && twang > .75f) return
        kit.draw(kit.disc, bx + .04f, by - .06f, d * 1.06f, d * 1.06f, 0f, Ink.NIGHT, .55f); fruit(k, bx, by, d, if (k == RAINBOW) time * 40 else 0f); kit.line(bx - .34f, by - d * .42f, bx + .34f, by - d * .42f, .16f, Ink.SOIL)
    }
    private fun guide() {
        if (aim.isNaN() || way.size < 4) return
        val color = Ink.PAPER; var carry = (time * 2.6f) % .62f; var n = 0
        for (k in 1 until way.size / 2) { val x0 = way[k * 2 - 2]; val y0 = way[k * 2 - 1]; val x1 = way[k * 2]; val y1 = way[k * 2 + 1]; val d = hypot(x1 - x0, y1 - y0); while (carry < d) { val f = carry / d; val x = x0 + (x1 - x0) * f; val y = y0 + (y1 - y0) * f; if (n > 0) { kit.draw(kit.disc, x + .02f, y - .03f, .24f, .24f, 0f, Ink.NIGHT, .5f); kit.draw(kit.disc, x, y, .18f, .18f, 0f, color, .95f) }; n++; carry += .62f }; carry -= d }
        val e = end ?: return
        if (run.heavy != NONE) { val r = (Rules.REACH + (run.heavy - Rules.HEAVY) * Rules.GROW) * (1 + .2f * run[Tool.BLAST] + .06f * run[Gear.STRAP]); circle(e[0], e[1], r + .35f, .09f, Ink.SUN, .6f + .3f * sin(time * 8f)) }
        else if (run.load != NONE) { fruit(run.load, e[0], e[1], .92f, alpha = .45f); circle(e[0], e[1], .5f, .05f, Ink.PAPER, .7f) }
    }
    private fun shot() { if (run.air == NONE) return; val d = if (run.big) 1.75f else .97f; kit.draw(kit.disc, run.ax + .05f, run.ay - .08f, d * 1.05f, d * 1.05f, 0f, Ink.NIGHT, .5f); fruit(run.air, run.ax, run.ay, d, time * 500f) }
    private fun gifted() { for (g in gifts) { val f = Interpolation.pow2.apply(g.age / .5f); val x = MathUtils.lerp(g.x, GUEST_X - .7f, f); val y = MathUtils.lerp(g.y, BEAM + 1f, f) + sin(f * MathUtils.PI) * 3f; val d = MathUtils.lerp(Rules.SIZE[g.kind] * 2, .9f, f); kit.draw(kit.disc, x + .05f, y - .08f, d * 1.05f, d * 1.05f, 0f, Ink.NIGHT, .5f); fruit(g.kind, x, y, d, f * 360f) } }
    private fun marks() {
        for (o in rings) { val f = o.age / o.life; circle(o.x, o.y, o.r * Interpolation.pow3Out.apply(f), .26f * (1 - f) + .02f, o.color, 1 - f * f) }
        for (s in spits) { val f = min(1f, s.age / .16f); val a = 1 - max(0f, (s.age - .16f) / .12f); val x = MathUtils.lerp(s.x, s.tx, f); val y = MathUtils.lerp(s.y, s.ty, f); val b = max(0f, f - .3f); kit.line(MathUtils.lerp(s.x, s.tx, b), MathUtils.lerp(s.y, s.ty, b), x, y, .14f, Ink.PAPER, a * .8f); kit.draw(kit.disc, x, y, .3f, .22f, 0f, Ink.NIGHT, a) }
    }
    /** The chain and what it has earned so far, over the crate: larger and warmer with every link. */
    private fun links() {
        if (chain < 3 || chained <= 0f) return
        val a = min(1f, chained * 3f); val pop = if (chained > 1.15f) 1f + (chained - 1.15f) * 3f else 1f; val size = (.75f + min(.85f, chain * .04f)) * pop
        kit.write("연쇄 $chain", MIDDLE, 4.05f, size, px, if (chain >= 12) Ink.RED else if (chain >= 6) Ink.SUN else Ink.PAPER, alpha = a, shade = Ink.NIGHT); kit.write("+" + commas(sum), MIDDLE, 4.05f - .55f - size * .5f, .62f, px, Ink.PAPER, alpha = a, shade = Ink.NIGHT)
    }
    private fun hud(left: Float, vw: Float) {
        val top = high - topGap - .1f; kit.batch.setColor(Ink.NIGHT.r, Ink.NIGHT.g, Ink.NIGHT.b, .85f); kit.batch.draw(kit.fade, left - 1, high - 3.6f, vw + 2, 3.6f)
        kit.write(commas((shown + .5f).toInt()), MIDDLE, top - .95f, 1.2f + tally * .06f, px, Ink.PAPER, shade = Ink.NIGHT)
        kit.write("${run.stage}번째 손님", max(left + .4f, -.2f), top - .9f, .56f, px, Ink.SUN, Align.left, shade = Ink.NIGHT)
        // The tools of this run, along the lower edge.
        var x = .1f; for (t in Tool.entries) if (run[t] > 0) { kit.draw(kit.picture(Words.picture(t)), x + .4f, low + 1f, .8f, .8f * kit.picture(Words.picture(t)).let { it.regionHeight.toFloat() / it.regionWidth }.coerceAtMost(1.2f)); for (k in 0 until run[t]) kit.draw(kit.disc, x + .4f + (k - (run[t] - 1) / 2f) * .16f, low + .42f, .12f, .12f, 0f, Ink.SUN); x += .92f }
        if (!taught && run.stage == 1 && run.phase == Phase.PLAY && run.shots < 4) {
            val s = when (run.shots) { 0 -> "끌어서 겨누고 놓으면 쏴요"; 1 -> "같은 열매 셋이 붙으면 떨어져요"; else -> "상자에서 같은 열매가 닿으면 커져요" }
            kit.plate(.8f, 8.35f, Rules.WIDE - 1.6f, 1.15f, .3f, Ink.NIGHT, .82f); kit.write(s, MIDDLE, 8.92f, .52f, px, Ink.PAPER, big = false, within = Rules.WIDE - 2.2f)
        } else if (!taught && run.phase == Phase.PLAY && run.heavy == NONE && run.stage in 2..4 && run.basket.fruit.any { it.kind in Rules.HEAVY until HONEY && it.y < Rules.RIM }) {
            kit.plate(.8f, 8.35f, Rules.WIDE - 1.6f, 1.15f, .3f, Ink.NIGHT, .82f); kit.write("빛나는 큰 열매를 누르면 새총에 걸려요", MIDDLE, 8.92f, .48f, px, Ink.PAPER, big = false, within = Rules.WIDE - 2.2f)
        }
    }
    private companion object {
        const val FARMER_X = 1.45f; const val GUEST_X = 8.75f; const val NEXT_X = 3.3f; const val NEXT_Y = BEAM + .4f
        /** The inside of the crate in its picture, in parts of it: left, right, top, bottom. */
        const val IN_L = .063f; const val IN_R = .937f; const val IN_T = .074f; const val IN_B = .866f
    }
}
