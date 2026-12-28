package com.jeiel85.songi.view

import com.badlogic.gdx.ApplicationAdapter
import com.badlogic.gdx.Gdx
import com.badlogic.gdx.Input
import com.badlogic.gdx.InputAdapter
import com.badlogic.gdx.graphics.Color
import com.badlogic.gdx.graphics.GL20
import com.badlogic.gdx.graphics.g2d.TextureRegion
import com.badlogic.gdx.math.Interpolation
import com.badlogic.gdx.math.Vector3
import com.badlogic.gdx.utils.Align
import com.jeiel85.songi.core.GUESTS
import com.jeiel85.songi.core.Gear
import com.jeiel85.songi.core.Goal
import com.jeiel85.songi.core.Goals
import com.jeiel85.songi.core.Phase
import com.jeiel85.songi.core.Run
import com.jeiel85.songi.core.Save
import com.jeiel85.songi.core.Tool
import com.jeiel85.songi.core.Watch
import kotlin.math.max
import kotlin.math.min
import kotlin.random.Random

enum class Place { LOGO, TITLE, PLAY }
/** What lies over the place. */
enum class Over { NONE, PAUSE, TOOLS, LOST, RESULT, SHED, GOALS, BOOK, SETTINGS, HOW, CREDITS, WIPE }

/** The whole game: which screen is up, what its buttons do, and what is remembered. The same on a phone and in the window that its pictures are taken from. */
class Game(private val host: Host) : ApplicationAdapter() {
    lateinit var kit: Kit; private set
    lateinit var ui: Ui; private set
    private lateinit var ears: Ears
    private lateinit var save: Save
    private lateinit var goals: Goals
    private lateinit var tasks: Tasks
    var field: Field? = null; private set
    var place = Place.LOGO; private set
    var over = Over.NONE; private set
    private var since = 0f
    private var opened = 0f
    /** Set where time is given by hand (pictures): the length of a frame, and a size of its own. */
    var tick = 0f
    var wide = 0
    var tall = 0
    /** A seed for the next run (0: any). */
    var seed = 0
    private var offers = emptyList<Tool>()
    private var taken = -1
    private var takenFor = 0f
    private var rerolled = false
    private var revived = false
    private var fresh = false
    private var paid = 0
    private var beat = false
    private var doubled = false
    private var shownCoins = 0f
    private var looked = -1
    private var said = ""
    private var asked = 0
    private var still = 0f
    /** For so long a screen that came up by itself takes no touches: a finger still busy with the game would press what it never saw. */
    private var calm = 0f
    private var placed = ""
    /** Which moment of the run was last written down, and whether this guest has been counted. */
    private var put = -1; private var thanked = false
    private var told = ""
    /** Pictures still to be got ready while the studio's mark is up, so that nothing stutters later. */
    internal val waiting = ArrayDeque(listOf("title", "logo", "bar", "slab", "bubble", "back", "crate", "sling", "branch") + List(12) { "fruit$it" } + List(6) { "farmer$it" } + List(6) { "bit$it" } + List(12) { "tool$it" } + List(GUESTS) { "guest$it" })

    override fun create() {
        kit = Kit(); ears = Ears(host); ui = Ui(kit, ears); save = Save(host.read("save")); goals = Goals(host.read("goals")); tasks = Tasks(ui, goals)
        ears.sounds = host.read("sound") != "off"; ears.music = host.read("music") != "off"; ears.shakes = host.read("feel") != "off"
        recall(); fit(); Gdx.input.setCatchKey(Input.Keys.BACK, true)
        Gdx.input.inputProcessor = object : InputAdapter() {
            private val v = Vector3(); private var onField = false
            private fun at(x: Int, y: Int): Vector3 { v.set(x.toFloat(), y.toFloat(), 0f); return ui.cam.unproject(v) }
            private fun out(x: Int, y: Int): Vector3 { v.set(x.toFloat(), y.toFloat(), 0f); return field!!.cam.unproject(v) }
            override fun touchDown(x: Int, y: Int, pointer: Int, button: Int): Boolean {
                host.tell("touch $x,$y"); if (still > 0f || calm > 0f) return true
                if (pointer != 0) return true
                if (place == Place.LOGO) { if (waiting.isEmpty()) go(Place.TITLE); return true }
                onField = !at(x, y).let { ui.down(it.x, it.y) } && place == Place.PLAY && over == Over.NONE
                if (onField) out(x, y).let { field?.touch(it.x, it.y) }; return true
            }
            override fun touchDragged(x: Int, y: Int, pointer: Int): Boolean { if (pointer == 0 && onField) out(x, y).let { field?.drag(it.x, it.y) }; return true }
            override fun touchUp(x: Int, y: Int, pointer: Int, button: Int): Boolean { if (pointer == 0) { if (onField) { out(x, y).let { field?.drag(it.x, it.y) }; field?.lift() } else at(x, y).let { ui.up(it.x, it.y) }; onField = false }; return true }
            override fun keyDown(key: Int): Boolean { if (key == Input.Keys.BACK || key == Input.Keys.ESCAPE) { if (still <= 0f) back(); return true }; return false }
        }
    }
    private fun fit() { val w = if (wide > 0) wide else Gdx.graphics.width; val h = if (tall > 0) tall else Gdx.graphics.height; if (w == 0 || h == 0) return; ui.resize(w, h, if (wide > 0) h / 20 else Gdx.graphics.safeInsetTop, if (wide > 0) h / 40 else Gdx.graphics.safeInsetBottom); field?.resize(w, h, ui.h - ui.high, ui.w) }
    override fun resize(width: Int, height: Int) = fit()
    override fun pause() { if (place == Place.PLAY && over == Over.NONE) show(Over.PAUSE); keep(); jot() }
    private fun keep() { host.write("save", save.line); host.write("goals", goals.line) }
    private fun watch(f: Field) { val w = Watch(goals, f.run); f.seen = w::see }
    /** Writes down the run as it stands: when the system closes the game, it goes on from there. (Nothing once its result has been shown.) */
    private fun jot() { val f = field; if (f == null || over == Over.RESULT) { host.write("run", ""); return }; val l = f.run.line ?: return; host.write("run", "$l|${f.guest}|${if (thanked) 1 else 0}|${if (fresh) 1 else 0}"); host.write("goals", goals.line) }
    private fun recall() {
        val p = host.read("run").split("|"); if (p.size != 4) return; val run = Run.read(p[0]) ?: return; val who = p[1].toIntOrNull()?.takeIf { it in 0 until GUESTS } ?: return
        field = Field(kit, ears, run).also { it.taught = save.runs > 0; it.welcome(who); watch(it) }; revived = run.revived; thanked = p[2] == "1"; fresh = p[3] == "1"
    }
    private fun go(to: Place) { place = to; since = 0f; show(Over.NONE) }
    fun show(o: Over) { calm = if (place == Place.PLAY && over == Over.NONE && o != Over.NONE && o != Over.PAUSE) .45f else 0f; over = o; opened = 0f }
    /** The back key: closes what is open, stops the game, and from the title leaves. */
    fun back() { when {
        place == Place.LOGO -> go(Place.TITLE)
        over == Over.HOW && place == Place.PLAY -> show(Over.PAUSE)
        over == Over.WIPE -> show(Over.SETTINGS)
        over == Over.PAUSE -> show(Over.NONE)
        over == Over.TOOLS || over == Over.LOST -> Unit
        over == Over.RESULT -> home()
        over != Over.NONE -> show(Over.NONE)
        place == Place.PLAY -> show(Over.PAUSE)
        else -> host.leave()
    } }

    fun start() {
        val s = if (seed != 0) seed else Random.nextInt(1, 1 shl 30)
        val f = Field(kit, ears, Run(s, gear = save.gear.copyOf())); field = f; goals.begin(); tasks.hush(); watch(f); put = -1; thanked = false; f.taught = save.runs > 0; fit(); revived = false; doubled = false; beat = false; f.welcome(save.next(s, 1)); go(Place.PLAY); ears.sound("bell", .7f)
    }
    private fun home() { between { if (field?.run?.phase == Phase.LOST) field = null; go(Place.TITLE) } }

    override fun render() {
        val dt = if (tick > 0f) tick else Gdx.graphics.deltaTime.coerceAtMost(1f / 20)
        since += dt; opened += dt; if (still > 0f) still -= dt; if (calm > 0f) calm -= if (tick > 0f) tick else Gdx.graphics.deltaTime; if (place != Place.PLAY) kit.ahead(if (place == Place.LOGO) 20 else 6)
        val f = field
        ears.play(when { place == Place.LOGO -> ""; place == Place.PLAY && over != Over.RESULT -> "harvest"; else -> "porch" }, dt, over != Over.NONE && place == Place.PLAY)
        if (place == Place.PLAY && f != null) {
            if (over == Over.NONE || over == Over.TOOLS || over == Over.LOST) f.step(dt)
            f.draw(); val now = f.run.stage * 100_000 + f.run.shots * 4 + f.run.phase.ordinal; if (now != put && f.run.air == com.jeiel85.songi.core.NONE) { put = now; jot() }
            if (over == Over.NONE && f.run.phase == Phase.SERVED && f.since > 2.5f) { if (!thanked) { thanked = true; fresh = save.serve(f.guest); goals.top(Goal.MET_18, save.met); keep(); jot() }; paid = Run.pay(f.run.stage); offers = f.run.offer(); taken = -1; rerolled = false; show(Over.TOOLS); ears.sound("card") }
            while (goals.fresh.isNotEmpty()) { val g = goals.fresh.removeFirst(); save.earn(g.pay); tasks.tell(g); ears.sound("buy"); ears.knock(40, .6f); keep(); host.tell("goal $g") }
            if (over == Over.NONE && f.run.phase == Phase.LOST && f.since > 1.5f) { if (revived) finish() else show(Over.LOST) }
        } else { Gdx.gl.glClearColor(Ink.NIGHT.r, Ink.NIGHT.g, Ink.NIGHT.b, 1f); Gdx.gl.glClear(GL20.GL_COLOR_BUFFER_BIT) }
        ui.begin(dt); kit.batch.begin()
        when (place) { Place.LOGO -> logo(); Place.TITLE -> title(); Place.PLAY -> controls() }
        when (over) {
            Over.NONE -> Unit; Over.PAUSE -> paused(dt); Over.TOOLS -> tools(dt); Over.LOST -> lost(); Over.RESULT -> result(dt); Over.SHED -> shed(); Over.GOALS -> trying(dt); Over.BOOK -> book()
            Over.SETTINGS -> settings(); Over.HOW -> how(); Over.CREDITS -> credits(); Over.WIPE -> wipe()
        }
        if (place == Place.PLAY && (over == Over.NONE || over == Over.TOOLS)) tasks.note(dt)
        kit.batch.end()
        val now = "screen $place $over"; if (now != said) { said = now; host.tell(now) }
        if (host.heard) f?.run?.let { r -> val how = "run ${r.stage} ${r.shots} ${r.phase} ${if (r.air == com.jeiel85.songi.core.NONE) "ready" else "air"} ${r.shakes}"; if (how != told) { told = how; host.tell("$how score ${r.score} low ${r.vine.lowest}") } }
        if (host.heard) { val spots = ui.places; if (spots != placed) { placed = spots; host.tell("places $spots") } }
    }
    private fun finish() { val r = field!!.run; save.earn(r.purse); beat = save.note(r.score, r.stage - 1); shownCoins = 0f; host.trade.finished(); keep(); show(Over.RESULT); jot(); ears.sound("over") }
    /** What an ad gives; whoever bought the ads off gets it at once. */
    /** An ad was asked for: until the answer comes nothing can be pressed (for some seconds at most), and it counts once, on the screen that asked. */
    private fun answer(then: (Boolean) -> Unit): (Boolean) -> Unit { val mine = ++asked; val from = place to over; still = 6f; return { if (mine == asked) { asked++; still = 0f; if (from == place to over) then(it) } } }
    private fun between(then: () -> Unit) { val done = answer { then() }; host.trade.between { done(true) } }
    private fun reward(give: () -> Unit) { if (host.trade.free) give() else host.trade.watch(answer { if (it) give() }) }
    private fun gift(free: String, ad: String) = if (host.trade.free) free else if (host.trade.ready) ad else "지금은 광고가 없어요"
    private val gifts get() = host.trade.free || host.trade.ready

    private fun controls() {
        ui.round("멈춤", ui.w - .95f, ui.high - .8f, .52f, { show(Over.PAUSE) }) { x, y, r -> for (s in intArrayOf(-1, 1)) kit.box(x + s * r * .3f - r * .13f, y - r * .42f, r * .26f, r * .84f, Ink.PAPER) }
        val r = field!!.run; if (over != Over.NONE || r.phase != Phase.PLAY) return
        // Shaking the crate; when the shakes are used up, an ad gives two more.
        val y = max(ui.low + .3f, ui.h * .012f + .45f) + .3f; val x = ui.w - 1.6f
        if (r.shakes > 0) ui.button("흔들기", "흔들기 ${r.shakes}", x, y, 2.75f, 1.05f, Ink.RED) { if (field!!.shakeIt()) Unit else ears.sound("no", .5f) }
        else if (gifts) ui.button("흔들기", "흔들기", x, y, 2.75f, 1.05f, Ink.GREEN, small = gift("두 번 더", "광고 보고 +2")) { reward { r.moreShakes(2); ears.sound("take") } }
    }

    private fun logo() {
        val a = min(1f, since * 2.4f) * min(1f, max(0f, (1.9f - since) * 3f)); val y = ui.h * .54f
        kit.draw(kit.picture("bar"), ui.w / 2, y, 6.2f, 1.75f, 0f, Ink.RED, a); ui.title("EL STUDIO", ui.w / 2, y, .8f, Ink.PAPER, alpha = a)
        repeat(2) { waiting.removeFirstOrNull()?.let(kit::picture) }
        if (since > 1.95f && waiting.isEmpty()) go(Place.TITLE)
    }
    private fun cover(name: String, alpha: Float) { val p = kit.picture(name); val k = max(ui.w / p.regionWidth, ui.h / p.regionHeight); kit.draw(p, ui.w / 2, ui.h / 2, p.regionWidth * k, p.regionHeight * k, 0f, Color.WHITE, alpha) }

    private fun title() {
        val p = kit.picture("title"); val broad = ui.w > ui.h * .72f; val pw = if (broad) ui.w * 1.02f else ui.w * 1.24f; val ph = pw * p.regionHeight / p.regionWidth
        // The picture stands on the lower edge; above it, on tall screens, its foliage goes on, turned over. (On a screen nearly as wide as high its lower part is left out.)
        val foot = if (broad) (ui.h - ph) * .62f else 0f; val x = ui.w / 2 + if (broad) 0f else (pw - ui.w) * .22f
        kit.draw(p, x, foot + ph / 2, pw, ph); val gap = ui.h - foot - ph
        if (gap > 0) { val part = min(.25f, gap / ph); val leaves = TextureRegion(p, 0, 0, p.regionWidth, (p.regionHeight * part).toInt()); kit.draw(leaves, x, foot + ph + gap / 2 - .02f, -pw, -gap - .04f) }
        kit.batch.setColor(Ink.NIGHT.r, Ink.NIGHT.g, Ink.NIGHT.b, .8f); kit.batch.draw(kit.fade, 0f, ui.h - 5.2f, ui.w, 5.2f); kit.batch.draw(kit.fade, 0f, 6.4f, ui.w, -6.4f)
        val c = if (broad) ui.w * .72f else ui.w / 2; val drop = Interpolation.bounceOut.apply(min(1f, since / .7f)); val y = ui.high - 1.75f
        ui.fit("logo", ui.w / 2, y + (1 - drop) * 6f, 8.8f, 2.9f)
        if (save.runs > 0) { kit.draw(kit.picture("bar"), ui.w / 2, y - 2f, 6f, .85f, 0f, Ink.CREAM); ui.words("최고 ${commas(save.best)}점  ·  손님 ${save.stage}명", ui.w / 2, y - 2f, .4f, Ink.DARK, within = 5.4f) }
        val b = ui.low + .3f; val going = field != null
        if (going) { ui.button("이어 하기", "이어 하기", c, b + 3.75f, 6.4f, 1.55f, small = "${field!!.run.stage}번째 손님 · ${commas(field!!.run.score)}점") { go(Place.PLAY) }; ui.button("새로 하기", "새로 하기", c, b + 5.35f, 4.4f, 1.05f, Ink.GREEN) { start() } }
        else ui.button("게임 시작", "게임 시작", c, b + 3.75f, 6.4f, 1.65f) { start() }
        ui.button("창고", "창고", c - 2.62f, b + 2.1f, 2.5f, 1.2f, Ink.GREEN, icon = "bit4") { show(Over.SHED) }
        ui.button("과제", "과제", c, b + 2.1f, 2.5f, 1.2f, Ink.GREEN, icon = "tool11") { tasks.turn(); show(Over.GOALS) }
        ui.button("손님 장부", "장부", c + 2.62f, b + 2.1f, 2.5f, 1.2f, Ink.GREEN, icon = "guest0") { looked = -1; show(Over.BOOK) }
        if (Gear.entries.any { save[it] < it.most && save.coins >= it.cost(save[it]) }) kit.draw(kit.disc, c - 1.5f, b + 2.6f, .34f, .34f, 0f, Ink.SUN)
        for ((n, o) in listOf("놀이 방법" to Over.HOW, "설정" to Over.SETTINGS, "만든 이들" to Over.CREDITS).withIndex()) ui.link(o.first, o.first, c + (n - 1) * 2.7f, b + .75f, .4f, Ink.PAPER) { show(o.second) }
    }

    private fun paused(dt: Float) {
        ui.cover(); val c = ui.w / 2; val m = ui.h / 2; ui.panel(c, m, 8.2f, 12.2f); ui.title("잠깐 멈춤", c, m + 5f, .85f, Ink.DARK)
        ui.button("계속하기", "계속하기", c, m + 3.45f, 5.8f, 1.5f) { show(Over.NONE) }
        tasks.rows(c, m + 1.95f, 6.9f, .84f, dt)
        toggles(c, m - 1.2f)
        ui.button("놀이 방법", "놀이 방법", c, m - 2.95f, 5.8f, 1.15f, Ink.GREEN) { show(Over.HOW) }
        ui.button("처음 화면으로", "처음 화면으로", c, m - 4.4f, 5.8f, 1.15f, Ink.DARK) { go(Place.TITLE) }
    }
    private fun toggles(c: Float, y: Float) {
        fun one(n: Int, label: String, on: Boolean, flip: () -> Unit) = ui.button(label, label, c + (n - 1) * 1.98f, y, 1.85f, 1.15f, if (on) Ink.LEAF else Ink.MOSS, Ink.PAPER, small = if (on) "켜짐" else "꺼짐", act = flip)
        one(0, "소리", ears.sounds) { ears.sounds = !ears.sounds; host.write("sound", if (ears.sounds) "on" else "off") }
        one(1, "음악", ears.music) { ears.music = !ears.music; host.write("music", if (ears.music) "on" else "off") }
        one(2, "진동", ears.shakes) { ears.shakes = !ears.shakes; host.write("feel", if (ears.shakes) "on" else "off") }
    }

    private fun tools(dt: Float) {
        val f = field!!; ui.cover(min(.82f, opened * 4f)); val c = ui.w / 2; val top = min(ui.high - 1f, ui.h / 2 + 8.4f); val pop = Interpolation.swingOut.apply(min(1f, opened / .35f))
        kit.draw(kit.disc, c, top - 2f, 4.4f * pop, 4.4f * pop, 0f, Ink.GREEN, .9f); kit.draw(kit.disc, c, top - 2f, 4f * pop, 4f * pop, 0f, Ink.SUN, .95f); ui.fit("guest${f.guest}", c, top - 1.9f, 3.6f * pop, 3.7f * pop)
        ui.title("${Words.guests[f.guest]} 손님", c, top - 4.75f, .72f, Ink.PAPER, within = ui.w - 1f)
        ui.words((if (fresh) "처음 온 손님이에요" else "${save.guests[f.guest]}번째 다녀감") + "  ·  동전 +$paid", c, top - 5.5f, .38f, if (fresh) Ink.SUN else Ink.MOSS, within = ui.w - .6f)
        val y = top - 9.9f; val w = min(3.12f, (ui.w - .5f) / 3); val h = 5.7f
        ui.title(if (offers.isEmpty()) "더 배울 도구가 없어요" else "도구 하나를 두고 갔어요", c, y + h / 2 + .55f, .48f, Ink.PAPER)
        for ((n, t) in offers.withIndex()) {
            val s = Interpolation.swingOut.apply(((opened - .25f - n * .08f) / .3f).coerceIn(0f, 1f)); if (s <= 0f) continue
            val x = c + (n - (offers.size - 1) / 2f) * (w + .06f); val lift = if (taken == n) Interpolation.pow2Out.apply(min(1f, takenFor * 4)) * .5f else 0f; val a = if (taken >= 0 && taken != n) max(0f, 1 - takenFor * 4) else 1f; val name = Words.name(t); val have = f.run[t]
            val press = if (taken < 0 && opened > .5f) ui.spot(name, x - w / 2, y - h / 2, w, h) { taken = n; takenFor = 0f; ears.sound("take"); ears.knock(24, .6f) } else 0f; val k = s * (1 - press * .05f)
            kit.draw(kit.picture("slab"), x + .06f, y - .12f + lift, w * k, h * k, 0f, Ink.NIGHT, .7f * a); kit.draw(kit.picture("slab"), x, y + lift, w * k, h * k, 0f, if (have > 0) Ink.SUN else Ink.CREAM, a)
            ui.fit(Words.picture(t), x, y + lift + 1.1f * k, w * .7f * k, 2.2f * k, alpha = a); ui.title(name, x, y + lift - .6f, .52f, Ink.DARK, alpha = a, within = w - .45f)
            // (What it does is said in two lines when it is long.)
            val words = Words.effect(t, have + 1); val cut = if (words.length > 11) words.lastIndexOf(' ', words.length / 2 + 2).takeIf { it > 0 } else null
            if (cut == null) ui.words(words, x, y + lift - 1.3f, .35f, Ink.DARK, alpha = a, within = w - .4f) else { ui.words(words.substring(0, cut), x, y + lift - 1.15f, .35f, Ink.DARK, alpha = a, within = w - .4f); ui.words(words.substring(cut + 1), x, y + lift - 1.6f, .35f, Ink.DARK, alpha = a, within = w - .4f) }
            ui.pips(x, y + lift - 2.2f, have, t.most, 1, .22f, Ink.SOIL)
        }
        if (offers.isEmpty()) { ui.button("다음 손님", "다음 손님", c, y, 5.4f, 1.4f) { onward(null) } }
        else if (taken >= 0) { takenFor += dt; if (takenFor > .55f) onward(offers[taken]) }
        else if (!rerolled && opened > .5f) ui.button("다시 뽑기", "다른 도구 보기", c, y - h / 2 - 1.05f, 4.9f, 1.15f, Ink.GREEN, small = gift("손님마다 한 번", "광고 보기"), on = gifts) { reward { rerolled = true; offers = f.run.offer(); opened = .1f; ears.sound("card") } }
    }
    private fun onward(t: Tool?) { val f = field!!; val was = f.guest; f.run.take(t); f.run.serve(); thanked = false; f.welcome(save.next(f.run.seed, f.run.stage, was)); show(Over.NONE); ears.sound("bell", .7f) }

    private fun lost() {
        ui.cover(min(.72f, opened * 3f)); val f = field!!; val c = ui.w / 2; val m = ui.h / 2; ui.panel(c, m, 7.8f, 8.8f); ui.title("덩굴이 내려왔어요", c, m + 3.2f, .66f, Ink.DARK, within = 7f)
        ui.fit("farmer4", c, m + 1.35f, 3f, 2.5f); ui.words("${f.run.stage}번째 손님  ·  ${commas(f.run.score)}점", c, m - .5f, .42f, Ink.GREEN)
        ui.button("이어 하기", "이어 하기", c, m - 1.85f, 6.2f, 1.7f, small = gift("아래 여섯 줄을 상자로 떨어뜨려요", "광고 보고 아래 여섯 줄을 떨어뜨려요"), on = gifts) { reward { revived = true; f.run.revive(); show(Over.NONE); jot(); ears.sound("take") } }
        ui.link("끝내기", "끝내기", c, m - 3.4f, .46f, Ink.DARK) { finish() }
    }

    private fun result(dt: Float) {
        ui.cover(.6f); val r = field!!.run; val c = ui.w / 2; val m = ui.h / 2 + .2f; ui.panel(c, m, 8.4f, 13.7f); if (opened > 1.9f) tasks.turn()
        ui.title("손님 ${r.stage - 1}명", c, m + 5.75f, .62f, Ink.LEAF); val t = Interpolation.pow3Out.apply(min(1f, opened / .9f))
        ui.title(commas((r.score * t).toInt()), c, m + 4.65f, 1.3f, Ink.DARK, within = 7f)
        if (beat) { kit.draw(kit.picture("bar"), c, m + 3.6f, 3f, .85f, 0f, Ink.RED); ui.title("새 기록", c, m + 3.6f, .46f) } else ui.words("최고 ${commas(save.best)}", c, m + 3.6f, .4f, Ink.GREEN)
        ui.words("가장 긴 연쇄 ${r.bestChain}  ·  합친 열매 ${commas(r.merges)}", c, m + 2.8f, .34f, Ink.GREEN, within = 7f); tasks.rows(c, m + 1.95f, 6.9f, .84f, dt)
        val all = r.purse * (if (doubled) 2 else 1); shownCoins += (all - shownCoins) * min(1f, dt * 6f); ui.fit("bit4", c - 1f, m - .85f, .9f, .9f); ui.title("+${(shownCoins + .5f).toInt()}", c - .25f, m - .85f, .68f, Ink.RED, Align.left)
        if (!doubled && r.purse > 0) ui.button("두 배로 받기", "두 배로 받기", c, m - 2.05f, 5.6f, 1.15f, Ink.GREEN, small = gift("광고 없이", "광고 보기"), on = gifts) { reward { doubled = true; save.earn(r.purse); keep(); ears.sound("buy") } }
        ui.button("다시 하기", "다시 하기", c, m - 3.6f, 6.4f, 1.45f) { between { start() } }
        ui.button("창고", "창고", c - 1.65f, m - 5.2f, 3.1f, 1.1f, Ink.DARK) { between { field = null; go(Place.TITLE); show(Over.SHED) } }
        ui.button("처음으로", "처음으로", c + 1.65f, m - 5.2f, 3.1f, 1.1f, Ink.DARK) { home() }
    }

    /** A page over the title: its name, and a way out. */
    private fun page(name: String): Float { ui.cover(1f); cover("back", .9f); val y = ui.high - .95f; ui.title(name, ui.w / 2, y, .8f); ui.round("돌아가기", .95f, y, .55f, { back() }) { x, y0, r -> kit.line(x + r * .22f, y0 + r * .42f, x - r * .24f, y0, r * .2f, Ink.PAPER); kit.line(x - r * .24f, y0, x + r * .22f, y0 - r * .42f, r * .2f, Ink.PAPER) }; return y }
    private fun purse(y: Float) { ui.fit("bit4", ui.w - 2.3f, y, .8f, .8f); ui.title(commas(save.coins), ui.w - 1.75f, y, .5f, Ink.SUN, Align.left, within = 1.6f) }

    private fun shed() {
        val top = page("창고"); purse(top); val c = ui.w / 2; val w = min(9.4f, ui.w - .5f); val tall = min(2.75f, (top - ui.low - 1.2f) / Gear.entries.size)
        for ((n, g) in Gear.entries.withIndex()) {
            val y = top - 1.1f - tall * (n + .5f); val l = save[g]; ui.panel(c, y, w, tall - .22f); ui.fit(Words.picture(g), c - w / 2 + 1.2f, y, 1.55f, tall - .8f)
            val x = c - w / 2 + 2.2f; ui.title(Words.name(g), x, y + tall * .24f, .5f, Ink.DARK, Align.left); ui.words(Words.effect(g, max(1, l)), x, y - .02f, .37f, if (l == 0) Ink.MOSS else Ink.GREEN, Align.left, within = w - 4.8f)
            for (i in 0 until g.most) kit.draw(kit.disc, x + .1f + i * .3f, y - tall * .25f, .2f, .2f, 0f, if (i < l) Ink.RED else Ink.MOSS, if (i < l) 1f else .6f)
            if (l < g.most) ui.button("사기 ${Words.name(g)}", "${g.cost(l)}", c + w / 2 - 1.35f, y, 2.05f, 1.15f, if (save.coins >= g.cost(l)) Ink.RED else Ink.MOSS, icon = "bit4") { if (save.buy(g)) { ears.sound("buy"); keep() } else ears.sound("no") } else ui.title("다 갖춤", c + w / 2 - 1.35f, y, .4f, Ink.GREEN)
        }
    }
    /** What there is to try, and how much of it is done. */
    private fun trying(dt: Float) {
        val top = page("과제"); purse(top); val c = ui.w / 2; val w = min(9.4f, ui.w - .5f); val tall = min(3.2f, (top - ui.low - 4.6f) / Goals.OPEN)
        if (goals.all) { ui.panel(c, top - 3.4f, w, 3.4f); ui.title("과제를 모두 끝냈어요", c, top - 3.4f, .62f, Ink.DARK, within = w - 1f) }
        for (i in 0 until Goals.OPEN) {
            val g = goals[i] ?: continue; val y = top - 1.2f - tall * (i + .5f); val x = c - w / 2 + .75f; val far = max(0, goals.far(i)); val long = w - 4.2f; ui.panel(c, y, w, tall - .22f)
            ui.title(Words.goal(g), x, y + tall * .16f, .45f, Ink.DARK, Align.left, within = long); kit.box(x, y - tall * .12f, long, .16f, Ink.MOSS, .45f); if (far > 0) kit.box(x, y - tall * .12f, long * far / g.need, .16f, Ink.LEAF)
            if (g.need > 1) ui.words("${commas(far)} / ${commas(g.need)}", x, y - tall * .28f, .33f, Ink.GREEN, Align.left)
            ui.fit("bit4", c + w / 2 - 2.35f, y + tall * .2f, .62f, .62f); ui.title("+${g.pay}", c + w / 2 - 1.95f, y + tall * .2f, .44f, Ink.RED, Align.left)
            ui.button("넘기기 ${i + 1}", "넘기기", c + w / 2 - 1.75f, y - tall * .17f, 2.4f, .95f, Ink.GREEN, small = gift("동전 없이", "광고 보기"), on = gifts) { reward { goals.skip(i); keep(); ears.sound("take") } }
        }
        val y = top - 1.2f - tall * Goals.OPEN - .9f; val each = Goal.entries.size; val cols = 10; ui.words("끝낸 과제 ${goals.finished} / $each", c, y, .42f, Ink.CREAM)
        for (i in 0 until each) kit.draw(kit.disc, c + (i % cols - (cols - 1) / 2f) * .74f, y - .95f - (i / cols) * .74f, .5f, .5f, 0f, if (i < goals.finished) Ink.SUN else Ink.MOSS, if (i < goals.finished) 1f else .4f)
    }
    private val shade = Color(.10f, .16f, .14f, 1f)
    private fun book() {
        val top = page("손님 장부"); val c = ui.w / 2; val cols = if (ui.w > 13f) 6 else 3; val rows = (GUESTS + cols - 1) / cols; val w = (ui.w - .5f) / cols; val h = min(2.8f, (top - ui.low - 2.6f) / rows)
        ui.words("${save.met} / $GUESTS", ui.w - 1.1f, top, .42f, Ink.SUN)
        for (i in 0 until GUESTS) {
            val x = .25f + w * (i % cols + .5f); val y = top - 1.1f - h * (i / cols + .5f); val have = save.guests[i] > 0; ui.spot("손님 ${i + 1}", x - w / 2, y - h / 2, w, h) { looked = i }
            ui.panel(x, y, w - .16f, h - .16f, if (looked == i) Ink.SUN else if (have) Ink.CREAM else Ink.GREEN); ui.fit("guest$i", x, y, w * .74f, h * .76f, if (have) Color.WHITE else shade, if (have) 1f else .8f)
        }
        val y = ui.low + .95f; if (looked >= 0) { val n = save.guests[looked]; ui.title(if (n > 0) Words.guests[looked] else "아직 안 온 손님", c, y + .3f, .58f, within = ui.w - 1f); if (n > 0) ui.words("${n}번 다녀감", c, y - .4f, .36f, Ink.MOSS) } else ui.words("손님을 누르면 이름이 보여요", c, y, .36f, Ink.MOSS)
    }
    private fun settings() {
        val top = page("설정"); val c = ui.w / 2; ui.panel(c, top - 2.3f, 8.6f, 2.2f); toggles(c, top - 2.3f)
        ui.panel(c, top - 6.1f, 8.6f, 4.6f); ui.title("광고 없애기", c, top - 4.6f, .6f, Ink.DARK); ui.words("한 번 사면 광고가 나오지 않고, 이어 하기와", c, top - 5.25f, .37f, Ink.GREEN, within = 7.6f); ui.words("다른 도구 보기를 광고 없이 바로 쓸 수 있어요", c, top - 5.75f, .37f, Ink.GREEN, within = 7.6f)
        if (host.trade.free) ui.title("광고가 없는 상태예요", c, top - 6.8f, .5f, Ink.RED) else ui.button("광고 없애기", host.trade.offer, c, top - 6.8f, 6.4f, 1.2f, if (host.trade.open) Ink.RED else Ink.MOSS, on = host.trade.open) { host.trade.buy() }
        ui.link("구매 복원", "구매 복원", c, top - 7.85f, .38f, Ink.GREEN) { host.trade.restore() }
        ui.button("개인정보처리방침", "개인정보처리방침", c, top - 9.6f, 6.4f, 1.15f, Ink.GREEN) { host.open("https://jeiel85.github.io/songi/privacy.html") }
        ui.button("기록 지우기", "기록 지우기", c, top - 11f, 6.4f, 1.15f, Ink.DARK) { show(Over.WIPE) }
        ui.words("송이송이 ${host.version}", c, top - 12.2f, .34f, Ink.MOSS)
    }
    private fun wipe() {
        ui.cover(1f); cover("back", .9f); val c = ui.w / 2; val m = ui.h / 2; ui.panel(c, m, 8f, 6.4f); ui.title("기록을 지울까요?", c, m + 2f, .66f, Ink.DARK); ui.words("점수, 동전, 창고, 과제, 장부가 모두 처음으로 돌아가요", c, m + 1.15f, .36f, Ink.GREEN, within = 7f)
        ui.button("지우기", "지우기", c, m - .1f, 5.6f, 1.25f) { save.wipe(); goals.wipe(); tasks.hush(); field = null; keep(); jot(); show(Over.SETTINGS) }; ui.button("그만두기", "그만두기", c, m - 1.7f, 5.6f, 1.25f, Ink.GREEN) { show(Over.SETTINGS) }
    }
    private fun how() {
        val top = page("놀이 방법"); val c = ui.w / 2; val rows = listOf(
            Triple("sling", "쏘기", listOf("새총을 뒤로 당기거나, 쏠 곳을 눌러요", "같은 열매 셋이 붙으면 떨어져요")),
            Triple("fruit5", "키우기", listOf("상자에서 같은 열매 둘이 닿으면", "한 단계 큰 열매 하나가 돼요")),
            Triple("guest0", "주문", listOf("손님이 찾는 열매가 생기면 바로 건네요", "다 건네면 손님이 도구를 두고 가요")),
            Triple("fruit7", "터뜨리기", listOf("빛나는 큰 열매를 누르면 새총에 걸려요", "덩굴에서 터져 둘레를 다 떨어뜨려요")),
            Triple("farmer3", "덩굴", listOf("가지의 점이 다 꺼지면 한 줄 내려와요", "덩굴이 빨간 줄을 넘으면 끝나요")))
        val h = min(3.3f, (top - ui.low - 1.3f) / rows.size); val w = min(9.4f, ui.w - .5f)
        for ((n, r) in rows.withIndex()) { val y = top - 1.1f - h * (n + .5f); ui.panel(c, y, w, h - .24f); val x = c - w / 2; ui.fit(r.first, x + 1.45f, y, 1.9f, h - .9f); ui.title(r.second, x + 2.75f, y + h * .2f, .52f, Ink.DARK, Align.left); r.third.forEachIndexed { k, s -> ui.words(s, x + 2.75f, y - h * .05f - k * .54f, .36f, Ink.GREEN, Align.left, within = 6.2f) } }
    }
    private fun credits() {
        val top = page("만든 이들"); val c = ui.w / 2; ui.panel(c, top - 6.1f, min(9.2f, ui.w - .5f), 9.8f); var y = top - 2f
        for ((a, b) in listOf("만든 곳" to listOf("EL Studio"), "그림" to listOf("이미지 생성 도구로 그리고 손질함"), "소리와 음악" to listOf("게임을 위해 직접 합성함"), "글꼴" to listOf("Black Han Sans, Pretendard (SIL OFL 1.1)"), "만드는 데 쓴 것" to listOf("libGDX (Apache 2.0)", "Google Mobile Ads, Google Play Billing"))) { ui.title(a, c, y, .46f, Ink.DARK); y -= .62f; for (s in b) { ui.words(s, c, y, .34f, Ink.GREEN, within = 8.2f); y -= .52f }; y -= .5f }
    }
    override fun dispose() { ears.dispose(); kit.dispose() }
}
