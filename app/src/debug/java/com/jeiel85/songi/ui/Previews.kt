package com.jeiel85.songi.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jeiel85.songi.R
import com.jeiel85.songi.core.*
import com.jeiel85.songi.shop.NoAds
import com.jeiel85.songi.shop.Offer
import com.jeiel85.songi.shop.Shop
import com.jeiel85.songi.shop.Why
import kotlin.math.cos
import kotlin.math.sin

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds and nothing moves by itself in any of them. */
@Composable
private fun Screen(at: () -> Vine, best: (Vine) -> String = { "" }, open: String = "", aim: Offset? = null, going: (Vine) -> List<Gone> = { emptyList() }, record: Boolean = false) {
    val sound = remember { object : Sounds { override fun shoot() {}; override fun bounce() {}; override fun land() {}; override fun pick(count: Int) {}; override fun fall(count: Int) {}; override fun lower() {}; override fun swap() {}; override fun clear() {}; override fun end() {} } }
    MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
        val v = remember { at() }
        Garden(remember { Best(best(v)) }, sound, true, {}, {}, open = open, at = v, aim = aim, going = remember { going(v) }, record = record, frozen = true, leave = {})
    }
}

private fun fly(v: Vine): Int { var did = 0; var n = 0; while (v.flying >= 0 && n++ < 60 * TICKS) did = did or v.tick(); return did }
/** The shot a careful player would make, as the rule test chooses it: where most of the kind hang together (the fruits on the sling changed about, if that is better). Gives the way it leans. */
private fun choose(v: Vine): Float {
    val g = Guide(); var best = 0f; var worth = -1f; var other = false
    for (swapped in 0..1) {
        for (i in -68..68) { val a = i * .02f; if (!v.guide(sin(a), -cos(a), g)) continue; val n = v.bunch(g.row, g.col, v.now); val w = (if (n >= MATCH) 100f + n else n.toFloat()) - g.row * .01f - swapped * .001f; if (w > worth) { worth = w; best = a; other = swapped == 1 } }
        v.swap()
    }
    if (other) v.swap()
    return best
}
/** A run played with care for so many shots (or until something is so). */
private fun played(seed: Int, shots: Int, level: Int = 1, down: Int = 0, until: (Vine, Int) -> Boolean = { _, _ -> false }): Vine {
    val v = Vine(seed, level, down); var n = 0
    while (n++ < shots && !v.ended && v.wait == 0f) { val a = choose(v); v.shoot(sin(a), -cos(a)); if (until(v, fly(v))) break }
    return v
}
/** A run played anywhere until it is over. */
private fun lost(seed: Int, level: Int): Vine { val v = played(seed, 12, level, 4); var n = 0; while (!v.ended && n++ < 400) { if (v.wait > 0f) v.tick() else { val a = ((n * 37) % 100 - 50) * .02f; v.shoot(sin(a), -cos(a)); fly(v) } }; return v }

@Preview(widthDp = 411, heightDp = 914) @Composable fun First() = Screen({ Vine(7) })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Aiming() = Screen({ played(7, 2) }, best = { "1;1240;3;4" }, aim = Offset(-2.6f, -4f))
@Preview(widthDp = 411, heightDp = 914) @Composable fun Turning() = Screen({ played(7, 5, 3) }, best = { "1;1240;3;4" }, aim = Offset(4.4f, -3.1f))
@Preview(widthDp = 411, heightDp = 914) @Composable fun Flying() = Screen({ played(7, 9, 2).also { v -> val a = choose(v); v.shoot(sin(a), -cos(a)); repeat(34) { v.tick() } } }, best = { "1;1240;3;4" })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Picked() = Screen({ played(11, 40, 4) { v, did -> did and DROPPED != 0 && v.dropped.size >= 2 } }, best = { "1;1240;3;4" },
    going = { v -> v.popped.map { Gone(it.x, it.y, it.kind, 10f - .1f, false, 0f) } + v.dropped.mapIndexed { i, it -> Gone(it.x, it.y, it.kind, 10f - .22f - i * .03f, true, chance(it.col, it.row) - .5f) } })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Low() = Screen({ played(5, 10, 6, 5) }, best = { "1;1240;3;4" })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Over() = Screen({ lost(5, 4) }, best = { "1;${it.score};${it.level};5" }, record = true)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Rules() = Screen({ Vine(7) }, open = "rules")
@Preview(widthDp = 914, heightDp = 411) @Composable fun Wide() = Screen({ played(7, 6, 2) }, best = { "1;1240;3;4" }, aim = Offset(2.2f, -4f))
@Preview(widthDp = 320, heightDp = 480) @Composable fun Small() = Screen({ played(3, 8) }, aim = Offset(-1.5f, -4f))

/** The screens around the garden. A shop that says what it is told to, and no ads: neither can be had where the pictures are drawn. */
@Composable
private fun Shell(first: Screen, page: String = "", best: String = "", offer: Offer = Offer.Closed(Why.NotOnSale)) {
    val sound = remember { object : Sounds { override fun shoot() {}; override fun bounce() {}; override fun land() {}; override fun pick(count: Int) {}; override fun fall(count: Int) {}; override fun lower() {}; override fun swap() {}; override fun clear() {}; override fun end() {} } }
    val shop = remember { object : Shop { override val offer = offer; override fun buy(activity: android.app.Activity) {}; override fun ask() {} } }
    MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
        App(remember { Best(best) }, sound, remember { Taste(true, true) { _, _ -> } }, shop, NoAds, {}, {}, "0.2.1", first = first, page = page, frozen = true)
    }
}

@Preview(widthDp = 411, heightDp = 914) @Composable fun Mark() = Shell(Screen.Logo)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Menu() = Shell(Screen.Title)
@Preview(widthDp = 411, heightDp = 914) @Composable fun MenuBest() = Shell(Screen.Title, best = "1;1240;3;4")
@Preview(widthDp = 411, heightDp = 914) @Composable fun HowTo() = Shell(Screen.Title, "how")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Setting() = Shell(Screen.Title, "settings", best = "1;1240;3;4")
@Preview(widthDp = 411, heightDp = 914) @Composable fun SettingSale() = Shell(Screen.Title, "settings", best = "1;1240;3;4", offer = Offer.Open("₩2,500"))
@Preview(widthDp = 411, heightDp = 914) @Composable fun SettingOwned() = Shell(Screen.Title, "settings", offer = Offer.Owned)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Credit() = Shell(Screen.Title, "credits")
@Preview(widthDp = 914, heightDp = 411) @Composable fun MenuWide() = Shell(Screen.Title, best = "1;1240;3;4")
@Preview(widthDp = 320, heightDp = 480) @Composable fun MenuSmall() = Shell(Screen.Title, best = "1;1240;3;4")
@Preview(widthDp = 411, heightDp = 914, fontScale = 1.5f) @Composable fun MenuLarge() = Shell(Screen.Title, best = "1;1240;3;4")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Paused() = Screen({ played(7, 5, 3) }, best = { "1;1240;3;4" }, open = "pause")

/** The title with a run left unfinished, and a band where the ad would be (drawn grey here: there are no ads where the pictures are made). */
@Composable
private fun Going() {
    val ads = remember { object : com.jeiel85.songi.shop.Ads {
        override val on = true
        @Composable override fun Banner(modifier: Modifier) = Box(modifier.fillMaxWidth().height(60.dp).background(Color(0x66000000)), contentAlignment = Alignment.Center) { Text("광고 자리", color = Color.White, fontSize = 13.sp) }
        override fun finished() {}; override fun between(then: () -> Unit) = then()
    } }
    MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = Color.White, surface = PANEL, onSurface = INK)) { Title(Record(1240, 3, 4), true, ads, true, {}, {}, {}) }
}
@Preview(widthDp = 411, heightDp = 914) @Composable fun MenuGoing() = Going()
@Preview(widthDp = 914, heightDp = 411) @Composable fun MenuGoingWide() = Going()
@Preview(widthDp = 320, heightDp = 480) @Composable fun MenuGoingSmall() = Going()

// ---------------------------------------------------------------- the pictures of the store page (tools/store.sh)

private const val PHONE = "spec:width=1080px,height=1920px,dpi=420"
private const val COVER = "spec:width=1024px,height=500px,dpi=160"
/** The wide picture at the head of the store page: the title's vine, and the name under it. */
@Preview(device = COVER) @Composable fun StoreCover() = Box(Modifier.fillMaxSize()) {
    Image(ImageBitmap.imageResource(R.drawable.title), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = BiasAlignment(0f, -.96f)); Box(Modifier.align(BiasAlignment(0f, .9f))) { Name(150.dp, true) }
}
@Preview(device = PHONE) @Composable fun Store1() = Shell(Screen.Title)
@Preview(device = PHONE) @Composable fun Store2() = Screen({ played(7, 2) }, best = { "1;1240;3;4" }, aim = Offset(-2.6f, -4f))
@Preview(device = PHONE) @Composable fun Store3() = Picked()
@Preview(device = PHONE) @Composable fun Store4() = Screen({ played(5, 10, 6, 3) }, best = { "1;1240;3;4" }, aim = Offset(2.2f, -4f))
@Preview(device = PHONE) @Composable fun Store5() = Shell(Screen.Title, "how")
