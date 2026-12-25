package com.jeiel85.songi.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the game asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** A fruit leaves the sling. */
    fun shoot()
    /** It turns at a wall. */
    fun bounce()
    /** It comes to hang, and nothing is picked. */
    fun land()
    /** So many of a kind are picked. */
    fun pick(count: Int)
    /** So many fall. */
    fun fall(count: Int)
    /** The vine comes down a row. */
    fun lower()
    /** The fruits on the sling change places. */
    fun swap()
    /** The vine is cleared. */
    fun clear()
    /** The run is over. */
    fun end()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    private val later = Handler(Looper.getMainLooper())
    @Volatile private var twang: Int? = null
    @Volatile private var tick: Int? = null
    @Volatile private var tap: Int? = null
    @Volatile private var pop: Int? = null
    @Volatile private var whistle: Int? = null
    @Volatile private var creak: Int? = null
    @Volatile private var flip: Int? = null
    @Volatile private var tune: Int? = null
    @Volatile private var low: Int? = null

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double, dies: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-dies * d) * (d / .004).coerceAtMost(1.0) }
            // The sling: a string let go, sliding down a little.
            twang = load("twang-v1", .22) { t -> (sin(2 * PI * (330 * t - 420 * t * t)) + .4 * sin(2 * PI * (660 * t - 840 * t * t))) * exp(-16 * t) * (t / .003).coerceAtMost(1.0) * .3 }
            tick = load("tick-v1", .08) { t -> (sin(2 * PI * 620 * t) * exp(-60 * t) * .3 + hiss(t) * exp(-140 * t) * .12) * (t / .001).coerceAtMost(1.0) }
            tap = load("tap-v1", .12) { t -> (sin(2 * PI * 210 * t) * exp(-40 * t) * .4 + hiss(t) * exp(-120 * t) * .08) * (t / .002).coerceAtMost(1.0) }
            // A pick: a round little pop, its pitch rising quickly.
            pop = load("pop-v1", .13) { t -> sin(2 * PI * (480 * t + 2600 * t * t)) * exp(-30 * t) * (t / .003).coerceAtMost(1.0) * .36 }
            whistle = load("whistle-v1", .42) { t -> sin(2 * PI * (900 * t - 850 * t * t)) * exp(-5 * t) * (t / .01).coerceAtMost(1.0) * .2 + (if (t > .34) sin(2 * PI * 150 * (t - .34)) * exp(-40 * (t - .34)) * .4 else 0.0) }
            creak = load("creak-v1", .5) { t -> (sin(2 * PI * (120 * t + 30 * sin(2 * PI * 9 * t) / (2 * PI * 9))) * .35 + hiss(t) * .06) * exp(-5 * t) * (t / .02).coerceAtMost(1.0) }
            flip = load("flip-v1", .14) { t -> note(t, 0.0, 880.0, 30.0) * .16 + note(t, .05, 1108.7, 30.0) * .16 }
            tune = load("tune-v1", 1.0) { t -> (note(t, 0.0, 659.25, 8.0) + note(t, .1, 783.99, 8.0) + note(t, .2, 987.77, 8.0) + note(t, .3, 1318.5, 5.0)) * .17 }
            low = load("low-v1", .95) { t -> (note(t, 0.0, 523.25, 6.0) + note(t, .17, 392.0, 6.0) + note(t, .34, 329.63, 5.0)) * .24 }
        }
    }

    override fun shoot() = play(twang, .5f)
    override fun bounce() = play(tick, .45f)
    override fun land() = play(tap, .5f)
    /** (The picked fruits pop one after another, each a little higher: at most eight are heard.) */
    override fun pick(count: Int) { val id = pop ?: return; for (i in 0 until count.coerceAtMost(8)) later.postDelayed({ if (on) pool.play(id, .6f, .6f, 1, 0, 1f + i * .09f) }, i * 55L) }
    override fun fall(count: Int) { val id = whistle ?: return; for (i in 0 until count.coerceAtMost(4)) later.postDelayed({ if (on) pool.play(id, .45f, .45f, 1, 0, 1f + i * .08f) }, 120L + i * 90L) }
    override fun lower() = play(creak, .6f)
    override fun swap() = play(flip, .45f)
    override fun clear() = play(tune, .6f)
    override fun end() = play(low, .6f)
    /** (Nothing that was set to sound later sounds after this.) */
    fun release() { later.removeCallbacksAndMessages(null); pool.release() }

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Songi", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
