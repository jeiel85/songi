package com.jeiel85.songi.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.jeiel85.songi.core.Best
import com.jeiel85.songi.core.Vine
import com.jeiel85.songi.shop.Ads
import com.jeiel85.songi.shop.Shop

/** The screens of the game: the studio's mark, the title with its menu, and the garden. */
enum class Screen { Logo, Title, Play }

/** A little shake in the hand: a tick (a fruit came to hang), a good one (fruit was picked), a bad one (the run is over). */
enum class Shake { Tick, Good, Bad }
private fun View.shake(s: Shake) = performHapticFeedback(when (s) {
    Shake.Tick -> HapticFeedbackConstants.CLOCK_TICK
    Shake.Good -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.VIRTUAL_KEY
    Shake.Bad -> if (Build.VERSION.SDK_INT >= 30) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
})

/** The best so far as a screen shows it: plain numbers, so that a screen is drawn again when they change (the record itself is not something Compose watches). */
data class Record(val most: Int, val level: Int, val runs: Int)

/** What the player set: sound, and the shakes in the hand. `keep` writes a setting down under its name. */
class Taste(sound: Boolean, feel: Boolean, private val keep: (String, Boolean) -> Unit) {
    var sound by mutableStateOf(sound); private set
    var feel by mutableStateOf(feel); private set
    fun sound(on: Boolean) { sound = on; keep("sound", on) }
    fun feel(on: Boolean) { feel = on; keep("feel", on) }
}

/**
 * The whole game: which screen is up, and what goes from one to the next. Opened, it shows the studio's mark, then the title; from the title the garden, how to play, the settings and the credits;
 * from the garden back to the title (a run that is not over is kept, and can be gone on with from there).
 * `first` is the screen to begin on (the garden, with `seed`, `level` and `down` for its first vine, when tools/play.py asks for that). `page` is for drawing the title with a page open ("how", "settings", "credits").
 * `tell`, if given, is told which screen is up: "screen title -", "screen title settings", "screen play -".
 */
@Composable
fun App(best: Best, sound: Sounds, taste: Taste, shop: Shop, ads: Ads, save: () -> Unit, buy: () -> Unit, version: String, awake: Boolean = true, first: Screen = Screen.Logo,
        seed: Int = 0, level: Int = 1, down: Int = 0, page: String = "", frozen: Boolean = false, bars: (Boolean) -> Unit = {}, tell: ((String) -> Unit)? = null) {
    var screen by rememberSaveable { mutableStateOf(first) }
    var open by rememberSaveable { mutableStateOf(page) }
    // The run that is being played, or was left for the title; and whether the garden's first vine is still to come (the one tools/play.py may have asked for).
    var run by remember { mutableStateOf<Vine?>(null) }
    var asked by remember { mutableStateOf(first == Screen.Play) }
    // (Counted up when the best is wiped: it is not something Compose watches.)
    var wiped by remember { mutableIntStateOf(0) }
    val view = LocalView.current
    val feel = remember(view) { { s: Shake -> if (taste.feel) view.shake(s) } }

    // (Only the studio's mark lies on the dark: everywhere else the marks of the system's bars must be dark ones.)
    LaunchedEffect(screen) { bars(screen != Screen.Logo) }
    if (tell != null) LaunchedEffect(screen, open) { tell("screen ${screen.name.lowercase()} ${if (screen == Screen.Title && open != "") open else "-"}") }

    AnimatedContent(screen, Modifier.fillMaxSize(), transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(220)) }, label = "screen") { s ->
        when (s) {
            Screen.Logo -> Logo({ screen = Screen.Title }, frozen)
            Screen.Title -> Box(Modifier.fillMaxSize()) {
                val going = run?.let { !it.ended && it.shots > 0 } ?: false
                val record = wiped.let { Record(best.most, best.level, best.runs) }
                // (Under an open page the title is not there for a screen reader: only the page is read and touched.)
                Box(if (open != "") Modifier.fillMaxSize().clearAndSetSemantics { } else Modifier.fillMaxSize()) {
                    Title(
                        record, going, ads, frozen,
                        start = { run = null; screen = Screen.Play }, resume = { screen = Screen.Play }, show = { open = it },
                    )
                }
                // (The page that is going away is still drawn while it slides out.)
                var last by remember { mutableStateOf(open) }
                if (open != "") last = open
                BackHandler(open != "") { open = "" }
                AnimatedVisibility(open != "", enter = slideInVertically(tween(260)) { it / 5 } + fadeIn(tween(200)), exit = slideOutVertically(tween(200)) { it / 5 } + fadeOut(tween(160))) {
                    when (last) {
                        "how" -> How { open = "" }
                        "settings" -> Settings(taste, shop, record, version, buy, wipe = { best.wipe(); save(); wiped++ }) { open = "" }
                        else -> Credits(version) { open = "" }
                    }
                }
            }
            Screen.Play -> Garden(
                best, sound, taste.sound, setSound = { taste.sound(!taste.sound) }, save = save, awake = awake,
                seed = if (asked) seed else 0, level = if (asked) level else 1, down = if (asked) down else 0, at = run, ads = ads, feel = feel,
                leave = { screen = Screen.Title }, onRun = { run = it; asked = false }, tell = tell,
            )
        }
    }
}
