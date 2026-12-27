package com.jeiel85.songi.core

import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/** A fruit that has left the vine. It swells to its own size as it falls. `turn` is in radians. */
class Body(val id: Int, var kind: Int, var x: Float, var y: Float, var vx: Float, var vy: Float, var r: Float) {
    var age = 0f; var turn = 0f; var px = x; var py = y; var was = 0f
    /** How long it has stuck out of the basket. */
    var over = 0f
    /** Just been hit: 1 → 0, for the look. */
    var knock = 0f
    val full get() = if (kind < HONEY) Rules.SIZE[kind] else .45f
    fun copy() = Body(id, kind, x, y, vx, vy, r).also { it.age = age; it.turn = turn; it.over = over }
}

/** The basket: round fruits that fall, roll and push one another. Places first, speeds after (position-based), which stays calm however full it is. */
class Basket {
    val fruit = ArrayList<Body>()
    /** Heaviest blow of this step, for the sound. */
    var blow = 0f; private set
    fun copy() = Basket().also { b -> fruit.mapTo(b.fruit) { it.copy() } }

    fun step(dt: Float, pull: Float) {
        blow = 0f
        for (b in fruit) {
            b.age += dt; b.knock = max(0f, b.knock - dt * 5f); if (b.r != b.full) b.r = if (b.r < b.full) min(b.full, b.r + dt * 2.6f) else max(b.full, b.r - dt * 2.6f)
            b.vy += Rules.GRAVITY * dt; b.px = b.x; b.py = b.y; b.was = hypot(b.vx, b.vy); b.x += b.vx * dt; b.y += b.vy * dt
        }
        if (pull > 0f) for (i in fruit.indices) for (j in 0 until i) { val a = fruit[i]; val b = fruit[j]; if (a.kind == b.kind && a.kind < HONEY && a.y < Rules.RIM + 1 && b.y < Rules.RIM + 1) { val dx = b.x - a.x; val dy = b.y - a.y; val d = hypot(dx, dy); if (d < a.r + b.r + 1.6f && d > .01f) { val f = pull * dt; a.vx += dx / d * f; b.vx -= dx / d * f; a.x += dx / d * f * dt; b.x -= dx / d * f * dt } } }
        repeat(5) { round ->
            for (i in fruit.indices) for (j in 0 until i) {
                val a = fruit[i]; val b = fruit[j]; val sum = a.r + b.r; val dx = b.x - a.x; if (abs(dx) >= sum) continue; val dy = b.y - a.y; if (abs(dy) >= sum) continue
                val d = hypot(dx, dy); if (d >= sum) continue
                val nx = if (d > .0001f) dx / d else .0f; val ny = if (d > .0001f) dy / d else 1f; val push = (sum - d) * .9f; val ma = a.r * a.r; val mb = b.r * b.r; val wa = mb / (ma + mb)
                a.x -= nx * push * wa; a.y -= ny * push * wa; b.x += nx * push * (1 - wa); b.y += ny * push * (1 - wa)
                if (round == 0) { val hit = (a.vx - b.vx) * nx + (a.vy - b.vy) * ny; if (hit > 3f) { blow = max(blow, hit * min(a.r, b.r)); if (hit > 6f) { a.knock = 1f; b.knock = 1f } }
                    // Rubbing: what slides along another fruit is slowed and sets it turning.
                    val slip = (a.vx - b.vx) * -ny + (a.vy - b.vy) * nx; val rub = slip * .035f; a.x += ny * rub * dt; a.y -= nx * rub * dt; a.turn -= slip * dt * .25f / a.r; b.turn -= slip * dt * .25f / b.r }
            }
            for (b in fruit) { if (b.y < b.r) { if (round == 0 && -b.vy > 3f) { blow = max(blow, -b.vy * b.r); if (b.vy < -7f) b.knock = 1f }; b.y = b.r }; if (b.x < b.r) b.x = b.r; if (b.x > Rules.WIDE - b.r) b.x = Rules.WIDE - b.r }
        }
        for (b in fruit) {
            val vx = (b.x - b.px) / dt; val vy = (b.y - b.py) / dt; val floor = b.y < b.r + .02f
            b.vx = vx * if (floor) .985f else .997f; b.vy = if (vy > 0f && b.vy < 0f) min(vy * .3f, 5f) else vy
            // (Being pushed out of one another turns fruits aside, but must not fire them off.)
            val v = hypot(b.vx, b.vy); val most = min(24f, b.was + 2f); if (v > most) { b.vx *= most / v; b.vy *= most / v }
            if (floor) b.turn -= b.vx * dt / b.r
        }
    }
    /** Two of a kind that touch and have been here long enough, or null. The lowest first. */
    fun pair(): Pair<Body, Body>? {
        var best: Pair<Body, Body>? = null; var low = 1e9f
        for (i in fruit.indices) for (j in 0 until i) {
            val a = fruit[i]; val b = fruit[j]; if (a.age < Rules.RIPENS || b.age < Rules.RIPENS || a.y > Rules.RIM + .6f || b.y > Rules.RIM + .6f) continue
            if (a.kind != b.kind && a.kind != HONEY && b.kind != HONEY) continue
            if (hypot(a.x - b.x, a.y - b.y) > a.r + b.r + .05f) continue
            if (a.y + b.y < low) { low = a.y + b.y; best = a to b }
        }
        return best
    }
    /** Something bursts at x, y: everything near is thrown away from it. */
    fun shove(x: Float, y: Float, reach: Float, force: Float) { for (b in fruit) { val dx = b.x - x; val dy = b.y - y; val d = max(.2f, hypot(dx, dy)); if (d < reach + b.r) { val f = force * (1 - d / (reach + b.r)) / (.4f + b.r * b.r); b.vx += dx / d * f; b.vy += dy / d * f + f * .35f } } }
}
