package com.jeiel85.songi

import com.badlogic.gdx.ApplicationListener
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3Application
import com.badlogic.gdx.backends.lwjgl3.Lwjgl3ApplicationConfiguration
import com.badlogic.gdx.files.FileHandle
import com.badlogic.gdx.graphics.Pixmap
import com.badlogic.gdx.graphics.PixmapIO
import com.badlogic.gdx.graphics.glutils.FrameBuffer
import com.jeiel85.songi.core.Bot
import com.jeiel85.songi.core.NONE
import com.jeiel85.songi.core.Phase
import com.jeiel85.songi.core.Rules
import com.jeiel85.songi.core.Run
import com.jeiel85.songi.core.best
import com.jeiel85.songi.view.Bare
import com.jeiel85.songi.view.Game
import com.jeiel85.songi.view.Over
import java.util.zip.Deflater
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

private val SIZE = (System.getenv("SIZE") ?: "540x1200").split("x").map { it.toInt() }
private val WIDE = SIZE[0]
private val TALL = SIZE[1]

/**
 * No words: the game in a window. "film <folder> <seed> <from> <until> <every> [guest]": the game plays itself without a window,
 * and what is seen between two moments (in seconds) is saved every so many seconds, 540x1200 each (or as large as SIZE=1080x1920 in the environment says).
 * "monkey <seed> <minutes>": everything is pressed at random, to see whether something breaks (Monkey.kt).
 * "pages <folder>": every screen once, as after some runs.
 */
fun main(args: Array<String>) {
    val config = Lwjgl3ApplicationConfiguration(); config.setTitle("송이송이")
    if (args.isEmpty()) { config.setWindowedMode(486, 1080); config.setForegroundFPS(60); Lwjgl3Application(Game(Bare("desktop", false)), config); return }
    config.setInitialVisible(false); config.setWindowedMode(270, 600); config.disableAudio(true)
    if (args[0] == "monkey") monkey(args[1].toInt(), args[2].toFloat(), "2;128450;9;6;99999;2,1,3,1,0;2,1,1,0,3,0,1,0,0,1,0,0,0,0,0,0,0,0", WIDE, TALL, config) else if (args[0] == "pages") pages(args[1], config) else film(args[1], args[2].toInt(), args[3].toFloat(), args[4].toFloat(), args[5].toFloat(), args.getOrNull(6)?.toInt() ?: 1, config)
}

/** The hand that plays: looks, draws back, lets go. */
private class Hand(val game: Game, val rng: Random) {
    private var held = 0f; private var at = 0f; private var rest = 0f
    fun step(dt: Float) {
        val f = game.field ?: return; val run = f.run; if (run.phase != Phase.PLAY || run.air != NONE || game.over != Over.NONE) { held = 0f; rest = 0f; return }
        rest += dt; if (rest < .35f) return
        if (held == 0f) at = best(run, Bot.SKILLED.looks, rng)
        held += dt; val k = (held / .4f).coerceAtMost(1f); val a = at * k - at * .5f * (1 - k)
        if (held == dt) f.touch(Rules.SLING_X + sin(a) * 3f, Rules.SLING_Y + cos(a) * 3f + .2f)
        f.drag(Rules.SLING_X + sin(a) * 3f, Rules.SLING_Y + cos(a) * 3f); if (held > .6f) { f.lift(); held = 0f; rest = 0f }
    }
}
private fun shoot(buffer: FrameBuffer, path: String) { buffer.begin(); val p = Pixmap.createFromFrameBuffer(0, 0, WIDE, TALL); buffer.end(); PixmapIO.writePNG(FileHandle(path), p, Deflater.BEST_SPEED, true); p.dispose() }

private fun film(out: String, seed: Int, from: Float, until: Float, every: Float, guest: Int, config: Lwjgl3ApplicationConfiguration) {
    val game = Game(Bare()).also { it.seed = seed; it.tick = 1f / 60; it.wide = WIDE; it.tall = TALL }
    Lwjgl3Application(object : ApplicationListener by game {
        override fun render() {
            game.start(); val run = game.field!!.run; val hand = Hand(game, Random(seed)); val buffer = FrameBuffer(Pixmap.Format.RGBA8888, WIDE, TALL, false); var n = 0; var next = from; var t = 0f
            // (Up to the guest asked for the run is played without being seen.)
            while (run.stage < guest && run.phase != Phase.LOST) { com.jeiel85.songi.core.serve(run, Random(seed + run.stage)) }; run.events.clear(); game.field!!.welcome(run.stage % 12)
            while (t < until) { hand.step(1f / 60); buffer.begin(); game.render(); buffer.end(); if (game.over == Over.TOOLS) game.ui.places.split("|").map { it.substringBefore(":") }.firstOrNull { it !in listOf("멈춤", "다시 뽑기", "흔들기") }?.let { game.ui.tap(it) }; if (t >= next) { next += every; shoot(buffer, "$out/%03d.png".format(n++)) }; t += 1f / 60 }
            println("$n pictures, guest ${run.stage}, score ${run.score}, ${run.phase}, longest chain ${run.bestChain}"); buffer.dispose(); Gdx.app.exit()
        }
    }, config)
}

private fun pages(out: String, config: Lwjgl3ApplicationConfiguration) {
    val host = Bare("0.3.0").also { it.write("save", "2;128450;9;6;312;2,1,3,1,0;2,1,1,0,3,0,1,0,0,1,0,0,0,0,0,0,0,0"); it.write("goals", "1;1,1,1,1,0,1,1,0,0" + ",0".repeat(21) + ";4,7,8;3,29,2") }
    val game = Game(host).also { it.tick = 1f / 60; it.wide = WIDE; it.tall = TALL; it.seed = 11 }
    Lwjgl3Application(object : ApplicationListener by game {
        override fun render() {
            val buffer = FrameBuffer(Pixmap.Format.RGBA8888, WIDE, TALL, false); var n = 0; val hand = Hand(game, Random(3))
            fun wait(s: Float, play: Boolean = false) { var t = 0f; while (t < s) { if (play) hand.step(1f / 60); buffer.begin(); game.render(); buffer.end(); t += 1f / 60 } }
            fun shot(name: String, after: Float = 1f) { wait(after); shoot(buffer, "$out/%02d-$name.png".format(n++)) }
            shot("logo", .7f); wait(1.7f); shot("title")
            for (o in listOf(Over.SHED, Over.GOALS, Over.BOOK, Over.SETTINGS, Over.HOW, Over.CREDITS)) { game.show(o); shot(o.name.lowercase(), .3f) }
            game.show(Over.NONE); wait(.1f); game.ui.tap("게임 시작"); wait(.3f); var t = 0f; while (game.over != Over.TOOLS && t < 90f) { wait(.5f, true); t += .5f }; shot("tools", 1.2f)
            game.ui.tap(game.ui.places.split("|").map { it.substringBefore(":") }.first { it !in listOf("멈춤", "다시 뽑기", "흔들기") }); wait(1.4f); game.show(Over.PAUSE); shot("pause", .3f); game.show(Over.NONE)
            val run: Run = game.field!!.run; t = 0f; while (run.phase != Phase.LOST && t < 200f) { game.field!!.touch(if (run.shots % 2 == 0) 9.9f else .1f, 7.5f); game.field!!.lift(); wait(.8f); t += .8f; if (game.over == Over.TOOLS) { wait(.8f); game.ui.places.split("|").map { it.substringBefore(":") }.firstOrNull { it !in listOf("멈춤", "다시 뽑기", "흔들기") }?.let { game.ui.tap(it) }; wait(1f) } }
            shot("lost", 2.2f); game.ui.tap("끝내기"); shot("result", 1.4f); println("$n pages"); buffer.dispose(); Gdx.app.exit()
        }
    }, config)
}
