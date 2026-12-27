package com.jeiel85.songi.view

import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.MathUtils
import kotlin.math.max
import kotlin.random.Random

/** Drops of juice, leaves, dust, bees and words: what flies about and is gone. */
class Bits(private val kit: Kit) {
    private class Bit(val p: TextureRegion, var x: Float, var y: Float, var vx: Float, var vy: Float, val size: Float, val life: Float, val color: Color, var turn: Float, val spin: Float, val pull: Float, val drag: Float, val grow: Float, val inked: Boolean, val long: Boolean) { var age = 0f }
    private class Word(val s: String, val x: Float, var y: Float, val high: Float, val color: Color, val life: Float) { var age = 0f }
    private val bits = ArrayList<Bit>()
    private val words = ArrayList<Word>()
    private val r = Random(1)
    private fun way(from: Float, to: Float) = from + r.nextFloat() * (to - from)
    private fun put(b: Bit) { if (bits.size < 800) bits += b }

    /** Drops that fly and fall. */
    fun drops(x: Float, y: Float, count: Int, force: Float, color: Color, size: Float = 1f, spread: Float = .25f) = repeat(count) {
        val a = way(0f, 360f); val v = force * way(.35f, 1f)
        put(Bit(kit.disc, x + way(-spread, spread), y + way(-spread, spread), MathUtils.cosDeg(a) * v, MathUtils.sinDeg(a) * v + force * .3f, size * way(.1f, .3f), way(.35f, .8f), if (r.nextInt(4) == 0) Ink.PAPER else color, 0f, 0f, -30f, .3f, 0f, true, true))
    }
    /** A blot that opens and dries. */
    fun splash(x: Float, y: Float, size: Float, color: Color) = put(Bit(kit.puff[r.nextInt(4)], x, y, 0f, 0f, size, .3f, color, way(0f, 360f), 0f, 0f, 0f, .7f, false, false))
    fun dust(x: Float, y: Float, count: Int, force: Float, size: Float = 1f, color: Color = Ink.SOIL) = repeat(count) {
        val a = way(0f, 360f); val v = force * way(.2f, 1f); put(Bit(kit.puff[r.nextInt(4)], x, y, MathUtils.cosDeg(a) * v, MathUtils.sinDeg(a) * v * .6f, size * way(.3f, .7f), way(.3f, .7f), color, way(0f, 360f), way(-60f, 60f), 1f, 3f, .9f, false, false))
    }
    fun leaves(x: Float, y: Float, count: Int, spread: Float = .4f) { if (!kit.ready("bit0")) return; repeat(count) { put(Bit(kit.picture("bit0"), x + way(-spread, spread), y + way(-.2f, .3f), way(-1.6f, 1.6f), way(-.5f, 2.2f), way(.4f, .75f), way(1f, 2f), Color.WHITE, way(0f, 360f), way(-160f, 160f), -3.2f, 1.1f, 0f, false, false)) } }
    fun bee(x: Float, y: Float) { if (kit.ready("bit3")) put(Bit(kit.picture("bit3"), x, y, way(-7f, -4f), way(3f, 7f), .8f, 1.4f, Color.WHITE, 0f, 0f, 2f, .2f, 0f, false, false)) }
    /** (A word never lands on another: it goes above.) */
    fun word(s: String, x: Float, y: Float, high: Float, color: Color, life: Float = 1f) {
        val at = x.coerceIn(1.6f, 8.4f); var up = y
        repeat(6) { val o = words.firstOrNull { kotlin.math.abs(it.x - at) < 3f && kotlin.math.abs(it.y - up) < (it.high + high) * .55f } ?: return@repeat; up = o.y + (o.high + high) * .56f }
        words += Word(s, at, up, high, color, life)
    }
    fun clear() { bits.clear(); words.clear() }

    fun step(dt: Float) {
        bits.removeAll { b -> b.age += dt; val k = max(0f, 1 - b.drag * dt); b.vx *= k; b.vy = b.vy * k + b.pull * dt; b.x += b.vx * dt; b.y += b.vy * dt; b.turn += b.spin * dt; b.age >= b.life }
        words.removeAll { it.age += dt; it.y += dt * 1.5f * (1 - it.age / it.life); it.age >= it.life }
    }
    fun draw() {
        for (b in bits) {
            val t = b.age / b.life; val s = b.size * (1 + b.grow * t); val a = if (b.inked) 1f else ((1 - t) * 2.4f).coerceAtMost(1f); val h = s * b.p.regionHeight / b.p.regionWidth
            if (b.long) { val v = kotlin.math.hypot(b.vx, b.vy); val l = s * (1 + v * .06f); val w = s * (1 - t * .6f); val d = MathUtils.atan2(b.vy, b.vx) * MathUtils.radiansToDegrees; kit.draw(b.p, b.x + .03f, b.y - .05f, l * 1.25f, w * 1.3f, d, Ink.NIGHT, .75f); kit.draw(b.p, b.x, b.y, l, w, d, b.color, a) }
            else kit.draw(b.p, b.x, b.y, s, h, b.turn, b.color, a)
        }
    }
    fun words(px: Float) {
        for (w in words) {
            val t = w.age / w.life; val pop = if (t < .12f) .5f + t / .12f * .75f else if (t < .22f) 1.25f - (t - .12f) * 2.5f else 1f
            kit.write(w.s, w.x, w.y, w.high * pop, px, w.color, alpha = (1 - t).coerceAtMost(.3f) / .3f, shade = Ink.NIGHT)
        }
    }
}
