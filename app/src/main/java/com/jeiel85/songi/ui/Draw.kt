package com.jeiel85.songi.ui

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.songi.core.*
import kotlin.math.PI
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

val INK = Color(0xFF2F3B2A)
val PANEL = Color(0xFFFFFBF0)
val LEAF = Color(0xFF4E9A3F)
val RED = Color(0xFFD9472F)
private val SKY = Color(0xFFD9F1F6)
private val SKY_LOW = Color(0xFFF8F4DC)
private val BOARD = Color(0xFFFFFDF2)
private val WOOD = Color(0xFFB98557)
private val WOOD_LOW = Color(0xFF8E5F38)
private val GREEN = Color(0xFF7CC663)
private val GREEN_LOW = Color(0xFF4E9A3F)
private val GREEN_PALE = Color(0xFFA6DC8B)

/** The names of the kinds of fruit, and how big the ball of each is in its picture: its radius as a part of half the picture's side (tools/art.py prints these). */
val NAMES = listOf("청포도", "자두", "앵두", "살구", "블루베리", "유자")
val BALL = floatArrayOf(0.904f, 0.785f, 0.777f, 0.815f, 0.832f, 0.918f)

/** Room over the vine for the beam it hangs from, and under the sling for its handle, in fruits. */
const val ABOVE = 1.5f
const val BELOW = 1.5f
/** How long a picked fruit takes to go, how long the vine takes to come down a row, and how long a fruit that came to hang swells. */
const val GOING = .22f
const val LOWERING = .25f
const val SWELL = .18f

class Art(val fruits: List<ImageBitmap>)
/** A fruit that was picked or falls: where it hung, its kind, when it begins to go, whether it falls, and how it turns as it does. */
class Gone(val x: Float, val y: Float, val kind: Int, val born: Float, val falls: Boolean, val spin: Float)
/** Points just won, written where the fruit came to hang. */
class Won(val x: Float, val y: Float, val text: TextLayoutResult, val born: Float)
/** What moves besides the vine itself: the time in seconds, where the finger is from the sling (in fruits; null if there is none), when the last fruit came to hang and when the vine last came down, and what is going. */
class Look(val time: Float, val finger: Offset?, val landed: Float, val lowered: Float, val gone: List<Gone>, val won: List<Won>)

/** A number between 0 and 1 that is always the same for the same two numbers. */
fun chance(a: Int, b: Int): Float { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xFFFF) / 65536f }

/** How the board lies in a space, from `top` (under what is written at the top) to `bottom`: it stands on the bottom, in the middle. */
class Lay(val size: Size, top: Float, val bottom: Float) {
    /** A fruit on the screen. */
    val u = min(size.width / (WIDE + .3f), (bottom - top) / (ABOVE + FROM_Y + BELOW))
    val left = (size.width - WIDE * u) / 2
    /** Where the top of the vine (height 0) is. */
    val zero = bottom - (FROM_Y + BELOW) * u
    fun x(at: Float) = left + at * u
    fun y(at: Float) = zero + at * u
    /** Where a point of the screen is on the board. */
    fun across(px: Float) = (px - left) / u
    fun down(py: Float) = (py - zero) / u
}

private fun DrawScope.picture(im: ImageBitmap, left: Float, top: Float, wide: Float, high: Float, alpha: Float = 1f) =
    drawImage(im, IntOffset.Zero, IntSize(im.width, im.height), IntOffset(left.toInt(), top.toInt()), IntSize(wide.toInt().coerceAtLeast(1), high.toInt().coerceAtLeast(1)), alpha = alpha)

/** A fruit with its ball's middle at a place of the screen, the ball `r` in radius. */
private fun DrawScope.fruit(art: Art, kind: Int, cx: Float, cy: Float, r: Float, alpha: Float = 1f, turned: Float = 0f) {
    val half = r / BALL[kind]
    if (turned == 0f) picture(art.fruits[kind], cx - half, cy - half, half * 2, half * 2, alpha) else rotate(turned, Offset(cx, cy)) { picture(art.fruits[kind], cx - half, cy - half, half * 2, half * 2, alpha) }
}

/** A leaf: its stalk end at a place, so long, pointing some way. */
private fun DrawScope.leaf(at: Offset, long: Float, turned: Float, colour: Color) = rotate(turned, at) {
    val p = Path(); p.moveTo(at.x, at.y); p.cubicTo(at.x + long * .45f, at.y - long * .5f, at.x + long * .9f, at.y - long * .3f, at.x + long, at.y)
    p.cubicTo(at.x + long * .9f, at.y + long * .3f, at.x + long * .45f, at.y + long * .5f, at.x, at.y); p.close()
    drawPath(p, colour); drawLine(Color.White.copy(alpha = .3f), at, Offset(at.x + long * .8f, at.y), long * .05f)
}

/** The garden: the trellis between its posts, the vine's fruit under the beam, the line they must not reach, the way a shot would go, the sling, and what is in the air or going. */
fun DrawScope.garden(art: Art, v: Vine, look: Look, top: Float, bottom: Float): Lay {
    val lay = Lay(size, top, bottom); val u = lay.u; val w = size.width; val h = size.height; val t = look.time
    drawRect(Brush.verticalGradient(listOf(SKY, SKY_LOW), 0f, h))
    for (n in 0 until 4) { val cx = w * (.12f + .27f * n + .05f * chance(n, 1)); val cy = h * (.05f + .1f * chance(n, 2)); val r = u * (.5f + .4f * chance(n, 3)); for (k in -1..1) drawOval(Color.White.copy(alpha = .6f), Offset(cx + k * r * .9f - r, cy - r * (if (k == 0) .7f else .45f)), Size(2 * r, r * (if (k == 0) 1.4f else .9f))) }

    // The trellis: a pale board with a lattice, between two posts (a shot turns at them).
    val bl = lay.x(0f); val bt = lay.y(-.6f); val bw = WIDE * u; val bh = h - bt
    drawRect(BOARD, Offset(bl, bt), Size(bw, bh))
    clipRect(bl, bt, bl + bw, h) {
        var d = -bh
        while (d < bw + bh) { drawLine(WOOD.copy(alpha = .1f), Offset(bl + d, bt), Offset(bl + d + bh, bt + bh), u * .06f); drawLine(WOOD.copy(alpha = .1f), Offset(bl + d + bh, bt), Offset(bl + d, bt + bh), u * .06f); d += u * 1.5f }
    }
    // The line the fruit must not reach: it turns red when they hang near it.
    val lowest = (ROWS - 1 downTo 0).firstOrNull { r -> v.cells[r].any { it >= 0 } } ?: -1
    val line = lay.y(.5f + (LIMIT - .5f) * ROW)
    drawLine(if (lowest >= LIMIT - 3) RED.copy(alpha = .75f) else WOOD.copy(alpha = .45f), Offset(bl + u * .15f, line), Offset(bl + bw - u * .15f, line), u * .06f, pathEffect = PathEffect.dashPathEffect(floatArrayOf(u * .3f, u * .22f)))

    // The fruit. (Just after the vine came down it is still on its way: everything hangs a little higher, the new row behind the beam.)
    val coming = ((t - look.lowered) / LOWERING).coerceIn(0f, 1f); val lift = -(1f - coming * coming * (3f - 2f * coming)) * ROW * u
    val r0 = u * .49f
    // (The fruit that just came to hang swells for a moment. If the vine came down with it, it hangs a row lower than where it came to.)
    val hung = if (look.lowered == look.landed) v.row + 1 else v.row
    clipRect(0f, lay.y(-.3f), w, h) {
        for (r in 0 until ROWS) for (c in 0 until v.count(r)) {
            val kind = v.cells[r][c]; if (kind < 0) continue
            val age = t - look.landed; val swell = if (r == hung && c == v.col && age >= 0f && age < SWELL) 1f + .16f * sin(PI.toFloat() * age / SWELL) else 1f
            fruit(art, kind, lay.x(v.x(r, c)), lay.y(v.y(r)) + lift, r0 * swell)
        }
    }
    // Picked fruit swell and fade, one after another outward from where the shot came to hang; fallen fruit fall.
    for (g in look.gone) {
        val age = t - g.born
        if (!g.falls) {
            if (age < 0f) fruit(art, g.kind, lay.x(g.x), lay.y(g.y), r0)
            else if (age < GOING) { val k = age / GOING; fruit(art, g.kind, lay.x(g.x), lay.y(g.y), r0 * (1f + .3f * k), 1f - k); drawCircle(Color.White.copy(alpha = .8f * (1f - k)), r0 * (.7f + .7f * k), Offset(lay.x(g.x), lay.y(g.y)), style = Stroke(u * .07f)) }
        } else {
            if (age < 0f) fruit(art, g.kind, lay.x(g.x), lay.y(g.y), r0)
            else { val fy = lay.y(g.y) + .5f * 34f * age * age * u; if (fy < h + u) fruit(art, g.kind, lay.x(g.x) + g.spin * age * u * .6f, fy, r0, turned = g.spin * age * 220f) }
        }
    }

    // The posts and the beam, with the vine's leaves along it.
    drawRect(WOOD_LOW, Offset(bl - u * .18f, lay.y(-.9f)), Size(u * .18f, h)); drawRect(WOOD_LOW, Offset(bl + bw, lay.y(-.9f)), Size(u * .18f, h))
    drawRoundRect(WOOD_LOW, Offset(bl - u * .4f, lay.y(-1.02f)), Size(bw + u * .8f, u * .78f), CornerRadius(u * .22f)); drawRoundRect(WOOD, Offset(bl - u * .4f, lay.y(-1.02f)), Size(bw + u * .8f, u * .56f), CornerRadius(u * .22f))
    val stem = Path(); stem.moveTo(bl - u * .3f, lay.y(-.5f)); var sx = 0f
    while (sx <= WIDE + .3f) { stem.quadraticTo(lay.x(sx + .25f), lay.y(-.5f + (if ((sx * 2).toInt() % 2 == 0) -.22f else .22f)), lay.x(sx + .5f), lay.y(-.5f)); sx += .5f }
    drawPath(stem, GREEN_LOW, style = Stroke(u * .09f, cap = StrokeCap.Round))
    for (n in 0 until 19) {
        val at = Offset(lay.x(-.1f + n * .5f + .2f * chance(n, 4)), lay.y(-.5f + .1f * (chance(n, 5) - .5f)))
        leaf(at, u * (.5f + .28f * chance(n, 6)), (if (n and 1 == 0) -1f else 1f) * (35f + 70f * chance(n, 7)) + (if (chance(n, 8) > .5f) 180f else 0f), when (n % 3) { 0 -> GREEN; 1 -> GREEN_LOW; else -> GREEN_PALE })
    }

    // The way a shot would go, in dots, and the place where it would come to hang.
    val sling = Offset(lay.x(FROM_X), lay.y(FROM_Y)); var pull = Offset.Zero
    val finger = look.finger; val guide = Guide()
    if (finger != null && !v.ended && v.wait == 0f && v.guide(finger.x, finger.y, guide)) {
        var ahead = .55f
        for (i in 0 until guide.points - 1) {
            val ax = guide.xs[i]; val ay = guide.ys[i]; val ex = guide.xs[i + 1] - ax; val ey = guide.ys[i + 1] - ay; val long = sqrt(ex * ex + ey * ey); if (long < .001f) continue
            if (i == 0) pull = Offset(-ex / long, -ey / long) * (u * .2f)
            while (ahead < long - (if (i == guide.points - 2) .5f else 0f)) { drawCircle(GREEN_LOW.copy(alpha = .8f), u * .075f, Offset(lay.x(ax + ex * ahead / long), lay.y(ay + ey * ahead / long))); ahead += .4f }
            ahead -= long
        }
        val at = Offset(lay.x(v.x(guide.row, guide.col)), lay.y(v.y(guide.row)))
        if (v.flying < 0) fruit(art, v.now, at.x, at.y, r0, .4f)
        drawCircle(GREEN_LOW.copy(alpha = .8f), r0, at, style = Stroke(u * .06f))
    }

    // The sling: a forked stick, its band, and the fruit on it (drawn back a little while it is aimed).
    val fork = Path(); fork.moveTo(sling.x - u * .82f, sling.y - u * .5f); fork.quadraticTo(sling.x - u * .7f, sling.y + u * .55f, sling.x, sling.y + u * .7f); fork.quadraticTo(sling.x + u * .7f, sling.y + u * .55f, sling.x + u * .82f, sling.y - u * .5f)
    drawLine(WOOD_LOW, Offset(sling.x, sling.y + u * .7f), Offset(sling.x, lay.bottom + u), u * .34f, cap = StrokeCap.Round)
    drawPath(fork, WOOD_LOW, style = Stroke(u * .3f, cap = StrokeCap.Round, join = StrokeJoin.Round)); drawPath(fork, WOOD, style = Stroke(u * .16f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    val seat = sling + pull
    for (side in -1..1 step 2) drawLine(Color(0xFF5B4030), Offset(sling.x + side * u * .82f, sling.y - u * .5f), Offset(seat.x + side * u * .38f, seat.y + u * .1f), u * .07f, cap = StrokeCap.Round)
    if (!v.ended && v.wait == 0f) fruit(art, v.now, seat.x, seat.y, r0)
    if (v.flying >= 0) fruit(art, v.flying, lay.x(v.fx), lay.y(v.fy), r0)

    for (p in look.won) {
        val age = t - p.born; if (age < 0f || age > .8f) continue
        val at = Offset(lay.x(p.x) - p.text.size.width / 2f, lay.y(p.y) - p.text.size.height / 2f - age * u * 1.1f); val alpha = (1f - age / .8f).coerceIn(0f, 1f)
        drawText(p.text, Color.White, at + Offset(u * .03f, u * .03f), alpha); drawText(p.text, INK, at, alpha)
    }
    return lay
}
