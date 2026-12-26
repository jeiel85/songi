package com.jeiel85.songi.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.core.content.edit
import com.jeiel85.songi.core.Best
import com.jeiel85.songi.core.Breaks
import com.jeiel85.songi.core.LIMIT
import com.jeiel85.songi.shop.NoAds
import com.jeiel85.songi.shop.PlayAds
import com.jeiel85.songi.shop.PlayShop

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private lateinit var shop: PlayShop
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    private var resumed = false
    private var focused = false
    private var asked = false
    /** Whether the game is in front: resumed, and its window the one that is touched (not under the notification shade, a system dialog or an ad). */
    private var awake by mutableStateOf(false)
    /** In a build that can be debugged, what happens is also written to the log (tag "songi"), for tools/play.py: the vine is a picture. */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("songi", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        shop = PlayShop(this, kept, tell)
        // (Dark marks over the pale sky at the top and over the pale grass at the bottom.)
        bars(false)
        // (A debug build can be started in the garden, on a vine of its own, for tools/play.py: --ei seed N, --ei level N, --ei down N for one that has come down N rows already;
        // and without ads, so that none comes between its touches: --ez ads false; or with a full-screen ad due after the very first game, to see one: --ez eager true.)
        val seed = if (tell != null) intent.getIntExtra("seed", 0) else 0
        val level = if (tell != null) intent.getIntExtra("level", 1).coerceIn(1, 99) else 1
        val down = if (tell != null) intent.getIntExtra("down", 0).coerceIn(0, LIMIT - 5) else 0
        val ads = if (tell != null && !intent.getBooleanExtra("ads", true)) NoAds else PlayAds(this, { shop.free }, if (tell != null && intent.getBooleanExtra("eager", false)) Breaks(1, 0) else Breaks(), tell)
        val taste = Taste(kept.getBoolean("sound", true), kept.getBoolean("feel", true)) { name, on -> kept.edit { putBoolean(name, on) } }
        val version = packageManager.getPackageInfo(packageName, 0).versionName.orEmpty()
        setContent {
            sound.on = taste.sound
            MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
                App(
                    best, sound, taste, shop, ads, save = { kept.edit { putString("best", best.log) } }, buy = { shop.buy(this) }, version = version, awake = awake,
                    first = if (seed != 0 || level != 1 || down != 0) Screen.Play else Screen.Logo, seed = seed, level = level, down = down, bars = ::bars, tell = tell,
                )
            }
        }
    }
    // (Coming back, Play is asked again what is owned: a purchase may have been made, or given back, meanwhile.)
    /** The marks of the system's bars: dark ones, or light ones over the dark. */
    private fun bars(dark: Boolean) = (if (dark) SystemBarStyle.light(0, 0) else SystemBarStyle.dark(0)).let { enableEdgeToEdge(it, it) }
    override fun onResume() { super.onResume(); resumed = true; awake = focused; if (asked) shop.ask(); asked = true }
    override fun onPause() { resumed = false; awake = false; super.onPause() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); focused = hasFocus; awake = resumed && focused }
    override fun onDestroy() { shop.close(); sound.release(); super.onDestroy() }
}
