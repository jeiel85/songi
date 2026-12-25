package com.jeiel85.songi.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.songi.R
import com.jeiel85.songi.core.*
import java.util.Locale
import kotlin.math.sqrt

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    private var resumed = false
    private var focused = false
    /** Whether the game is in front: resumed, and its window the one that is touched (not under the notification shade or a system dialog). */
    private var awake by mutableStateOf(false)
    /** In a build that can be debugged, what happens on the vine is also written to the log (tag "songi"), for tools/play.py: the vine is a picture. */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("songi", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        // (Dark marks over the pale sky at the top and over the pale trellis at the bottom.)
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        // (A debug build can be started with a vine of its own, for tools/play.py: --ei seed N, --ei level N, --ei down N for one that has come down N rows already.)
        val seed = if (tell != null) intent.getIntExtra("seed", 0) else 0
        val level = if (tell != null) intent.getIntExtra("level", 1).coerceIn(1, 99) else 1
        val down = if (tell != null) intent.getIntExtra("down", 0).coerceIn(0, LIMIT - 5) else 0
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = LEAF, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
                Garden(best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = { kept.edit { putString("best", best.log) } }, awake = awake, seed = seed, level = level, down = down, tell = tell)
            }
        }
    }
    override fun onResume() { super.onResume(); resumed = true; awake = focused }
    override fun onPause() { resumed = false; awake = false; super.onPause() }
    override fun onWindowFocusChanged(hasFocus: Boolean) { super.onWindowFocusChanged(hasFocus); focused = hasFocus; awake = resumed && focused }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "화면을 누른 채 움직여 겨냥하고, 손을 떼면 열매가 날아가요. 옆 기둥에 맞으면 튕겨요. 새총보다 아래로 손가락을 내리고 떼면 쏘지 않아요.\n\n" +
    "같은 열매가 셋 이상 붙으면 따요(하나에 10점). 그 열매에만 매달려 있던 열매는 함께 떨어져요(하나에 20점).\n\n" +
    "아무것도 못 딴 것이 몇 번 쌓이면 덩굴이 한 줄 내려와요. 남은 횟수는 오른쪽 아래 점으로 보여요.\n\n" +
    "왼쪽 아래 열매를 누르면 지금 열매와 다음 열매가 바뀌어요.\n\n" +
    "덩굴을 다 비우면 다음 판으로 넘어가고(판 번호 × 100점), 열매가 점선까지 내려오면 끝나요."
/** How long after the last fruit came to hang the end panel comes, in seconds. */
private const val END = .7f

/** The vine as the log has it: "cells 0 0120.../.2..": whether the top row is a short one (1) or a long one (0), then the rows from the top, a figure for each kind and a dot for a free place. */
private fun hang(v: Vine): String {
    val last = (ROWS - 1 downTo 0).firstOrNull { r -> v.cells[r].any { it >= 0 } } ?: -1
    return "cells ${v.shift} " + (0..last).joinToString("/") { r -> (0 until v.count(r)).joinToString("") { c -> if (v.cells[r][c] < 0) "." else "${v.cells[r][c]}" } }
}

/**
 * The whole screen: the level and the score on top, and the garden, where a finger held down aims and letting go shoots.
 * `awake` is whether it is in front. `seed` (if not 0), `level` and `down` are the vine to begin with. `open`, `at`, `aim`, `going`, `record` and `frozen` are for drawing it as a picture:
 * a panel that is open ("rules" or none), a vine as it hangs, where a finger aims (in fruits, from the sling), fruit that is going, whether the run beat the best, and nothing moving by itself.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "lay 12.0 340.5 114.2" (where the board's left edge and the vine's top are on the screen, and how many pixels a fruit is),
 * "cells …" and "sling 2 0 6 130 1" (the fruit on the sling, the one after it, shots left before the vine comes down, score, level) at the start and after every fruit that came to hang,
 * "shot", "land 5 3 2" (row, column, kind), "pick 4", "fall 2", "lower", "clear", "fill 2" (the level), "over 130 1" (score, level), "swap", "again".
 */
@Composable
fun Garden(best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, awake: Boolean = true, seed: Int = 0, level: Int = 1, down: Int = 0, open: String = "", at: Vine? = null,
           aim: Offset? = null, going: List<Gone> = emptyList(), record: Boolean = false, frozen: Boolean = false, tell: ((String) -> Unit)? = null) {
    var game by remember { mutableStateOf(at ?: Vine(if (seed != 0) seed else (System.nanoTime() % 100000).toInt() + 1, level, down)) }
    var beat by remember { mutableIntStateOf(0) }
    // What moves, read only where things are drawn: the time in seconds (it stands still while nothing moves), and where the finger is.
    var clock by remember { mutableFloatStateOf(10f) }
    var finger by remember { mutableStateOf<Offset?>(null) }
    // (Whether a finger aims, for what is shown as words: it changes only when the finger comes or goes, not as it moves.)
    val aiming by remember { derivedStateOf { finger != null } }
    val gone = remember { ArrayList<Gone>(going) }
    val won = remember { ArrayList<Won>() }
    // When the last fruit came to hang, when the vine last came down, when the run ended.
    val marks = remember { floatArrayOf(-9f, -9f, -9f) }
    val seen = remember { arrayOfNulls<Lay>(1) }
    var started by remember { mutableStateOf(at != null && at.shots > 0) }
    var shown by remember { mutableStateOf(game.ended) }
    var fresh by remember { mutableStateOf(record) }
    var sheet by rememberSaveable { mutableStateOf(open) }
    val art = Art(listOf(R.drawable.grape, R.drawable.plum, R.drawable.cherry, R.drawable.apricot, R.drawable.blueberry, R.drawable.citron).map { ImageBitmap.imageResource(it) })
    val measurer = rememberTextMeasurer(); val density = LocalDensity.current
    val points = remember(density) { TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Black) }

    // (The vine is not something Compose watches: whatever changes what is shown as words counts `beat` up, and it is read here, after it.)
    val g = beat.let { game }
    // (What is said of the run is taken out here, as numbers: a description that only held the vine itself would be taken for unchanged, and what is read out would stay as it was.)
    val score = g.score; val stage = g.level; val now = g.now; val next = g.next; val left = g.left; val most = allowed(g.level); val over = g.ended; val between = g.wait > 0f
    val still = sheet != "" || !awake || frozen || (over && shown)

    fun say(v: Vine) { if (tell != null) { tell(hang(v)); tell("sling ${v.now} ${v.next} ${v.left} ${v.score} ${v.level}") } }
    LaunchedEffect(game) { say(game) }
    // (Put aside, no finger aims any more.)
    LaunchedEffect(awake, sheet) { if (!awake || sheet != "") finger = null }

    LaunchedEffect(still, game) {
        if (still) return@LaunchedEffect
        var last = 0L; var owed = 0f
        while (true) {
            val frame = withFrameNanos { it }; val passed = if (last == 0L) 0f else ((frame - last) / 1e9f).coerceAtMost(.05f); last = frame
            val q = game
            if (q.ended) { if (!shown) { clock += passed; if (clock - marks[2] >= END) shown = true }; continue }
            owed += passed * TICKS
            while (owed >= 1f) {
                owed -= 1f; val kind = q.flying; val before = q.score; val d = q.tick(); if (d == 0) continue
                if (d and BOUNCED != 0) sound.bounce()
                if (d and FILLED != 0) { tell?.invoke("fill ${q.level}"); say(q); beat++ }
                if (d and LANDED == 0) continue
                marks[0] = clock; tell?.invoke("land ${q.row} ${q.col} $kind")
                // Picked fruit go one after another, outward from where the shot came to hang; then what falls, falls.
                val hx = q.x(q.row, q.col); val hy = q.y(q.row)
                for (s in q.popped) gone += Gone(s.x, s.y, s.kind, clock + sqrt((s.x - hx) * (s.x - hx) + (s.y - hy) * (s.y - hy)) * .045f, false, 0f)
                for (s in q.dropped) gone += Gone(s.x, s.y, s.kind, clock + .16f + chance(s.row, s.col) * .12f, true, chance(s.col, s.row) - .5f)
                if (q.score > before) won += Won(hx, hy, measurer.measure("+${q.score - before}", points), clock)
                if (d and POPPED != 0) { sound.pick(q.popped.size); tell?.invoke("pick ${q.popped.size}") } else sound.land()
                if (d and DROPPED != 0) { sound.fall(q.dropped.size); tell?.invoke("fall ${q.dropped.size}") }
                if (d and PUSHED != 0) { marks[1] = clock; sound.lower(); tell?.invoke("lower") }
                if (d and CLEARED != 0) { sound.clear(); tell?.invoke("clear") }
                if (d and OVER != 0) { marks[2] = clock; sound.end(); fresh = best.note(q.score, q.level); save(); tell?.invoke("over ${q.score} ${q.level}") }
                say(q); beat++
            }
            if (gone.isNotEmpty()) gone.removeAll { clock - it.born > if (it.falls) 1.4f else GOING }
            if (won.isNotEmpty()) won.removeAll { clock - it.born > .8f }
            // (The picture is drawn anew only while something in it moves.)
            if (q.flying >= 0 || q.wait > 0f || gone.isNotEmpty() || won.isNotEmpty() || clock - marks[0] < SWELL + .05f || clock - marks[1] < LOWERING + .05f) clock += passed
        }
    }

    /** Where a point of the screen is from the sling, in fruits; null before anything was drawn. */
    fun from(p: Offset): Offset? = seen[0]?.let { Offset(it.across(p.x) - FROM_X, it.down(p.y) - FROM_Y) }
    /** A finger on the garden aims. (While a panel is up, a touch beside the panel is none.) */
    val point by rememberUpdatedState { p: Offset? -> finger = if (p != null && sheet == "" && !game.ended) from(p) else null }
    /** Let go, it shoots toward where it was let go. */
    val loose by rememberUpdatedState { p: Offset ->
        val to = from(p); finger = null
        if (to != null && sheet == "" && game.shoot(to.x, to.y)) { started = true; sound.shoot(); tell?.invoke("shot"); beat++ }
    }
    fun trade() { if (game.swap()) { sound.swap(); tell?.invoke("swap"); beat++ } }
    fun again() {
        game = Vine((System.nanoTime() % 100000).toInt() + 1); gone.clear(); won.clear(); marks.fill(-9f)
        shown = false; fresh = false; started = false; finger = null; tell?.invoke("again"); beat++
    }

    BackHandler(sheet != "") { sheet = "" }

    Box(Modifier.fillMaxSize()) {
        val inset = with(density) { WindowInsets.safeDrawing.getTop(this).toFloat() }; val bar = with(density) { 58.dp.toPx() }; val foot = with(density) { WindowInsets.safeDrawing.getBottom(this).toFloat() }
        Canvas(
            Modifier.fillMaxSize()
                .semantics { contentDescription = "열매 덩굴. 지금 쏠 열매는 ${NAMES[now]}" }
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val first = awaitFirstDown(requireUnconsumed = false); point(first.position); first.consume()
                        while (true) {
                            val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id }
                            if (c == null) { point(null); break }
                            // (A touch that is taken away, by the system for a gesture of its own, comes as a lifting that was already used up: that is no letting go.)
                            if (!c.pressed) { if (c.isConsumed) point(null) else loose(c.position); break }
                            point(c.position); c.consume()
                        }
                    }
                },
        ) {
            // (On a screen lying on its side the board stands between what is written at the top's two ends, and may be as high as the screen.)
            val lay = garden(art, game, Look(clock, finger ?: aim, marks[0], marks[1], gone, won), inset + if (size.width > size.height * 1.3f) bar * .1f else bar, size.height - foot)
            val was = seen[0]; seen[0] = lay
            if (tell != null && (was == null || was.u != lay.u || was.left != lay.left || was.zero != lay.zero)) tell(String.format(Locale.US, "lay %.1f %.1f %.2f", lay.left, lay.zero, lay.u))
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("판 $stage", Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0xB3FFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
                Text("${score}점", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(12.dp)).background(Color(0xB3FFFFFF)).padding(horizontal = 10.dp, vertical = 6.dp).clearAndSetSemantics { contentDescription = "점수 ${score}점" }, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
                Spacer(Modifier.weight(1f))
                Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
            }
            if (!over) {
                // The fruit after the one on the sling: touched, the two change places.
                Row(
                    Modifier.align(Alignment.BottomStart).padding(start = 10.dp, bottom = 10.dp).clip(RoundedCornerShape(28.dp)).background(Color(0xCCFFFFFF)).border(1.dp, INK.copy(alpha = .15f), RoundedCornerShape(28.dp))
                        .clickable(enabled = !between, onClickLabel = "지금 열매와 바꾸기", role = Role.Button) { trade() }.padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 6.dp)
                        .clearAndSetSemantics { contentDescription = "다음 열매는 ${NAMES[next]}" },
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Image(art.fruits[next], null, Modifier.size(44.dp))
                    Icon(Icons.Outlined.SwapHoriz, null, Modifier.padding(start = 2.dp).size(20.dp), tint = INK.copy(alpha = .7f))
                }
                // How many more shots may pick nothing before the vine comes down: a dot for each.
                Row(
                    Modifier.align(Alignment.BottomEnd).padding(end = 10.dp, bottom = 16.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xCCFFFFFF)).padding(horizontal = 9.dp, vertical = 8.dp)
                        .clearAndSetSemantics { contentDescription = "덩굴이 내려오기까지 ${left}번" },
                    verticalAlignment = Alignment.CenterVertically,
                ) { for (i in 0 until most) Box(Modifier.padding(horizontal = 2.dp).size(11.dp).clip(CircleShape).background(if (i < left) LEAF else INK.copy(alpha = .15f))) }
            }
            // (How to play, to one who never played: under the first vine, in the free space the fruit flies through, and out of the way while a finger aims.)
            if (!started && !over && sheet == "" && best.runs == 0 && !aiming) Text(
                "누른 채 겨냥하고, 손을 떼면 열매가 날아가요\n같은 열매 셋이 붙으면 따요",
                Modifier.align(BiasAlignment(0f, .35f)).padding(horizontal = 16.dp).clip(RoundedCornerShape(14.dp)).background(PANEL.copy(alpha = .95f)).padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 14.sp, lineHeight = 21.sp, fontWeight = FontWeight.SemiBold, color = INK, textAlign = TextAlign.Center,
            )
            if (between && sheet == "") Text(
                "판 ${stage + 1}", Modifier.align(Alignment.Center).clip(RoundedCornerShape(18.dp)).background(PANEL.copy(alpha = .95f)).padding(horizontal = 26.dp, vertical = 12.dp),
                fontSize = 26.sp, fontWeight = FontWeight.Black, color = INK,
            )
        }

        if (over && shown && sheet == "") Panel("${score}점", null) {
            Text("판 ${stage}까지", fontSize = 15.sp, color = INK)
            Row(Modifier.padding(top = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("최고 ${best.most}점", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
                if (fresh) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(RED).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
            Button({ again() }, Modifier.padding(top = 16.dp).heightIn(min = 52.dp).widthIn(min = 180.dp)) { Text("다시 하기", fontSize = 17.sp, fontWeight = FontWeight.Bold) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the garden. A touch beside it closes it, if it can be closed. */
@Composable
private fun Panel(title: String, close: (() -> Unit)?, content: @Composable ColumnScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0x99263A22)).then(if (close != null) Modifier.pointerInput(close) { detectTapGestures { close() } } else Modifier).safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
