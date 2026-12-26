package com.jeiel85.songi.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import com.jeiel85.songi.R
import com.jeiel85.songi.shop.Offer
import com.jeiel85.songi.shop.Shop
import com.jeiel85.songi.shop.Why

private const val POLICY = "https://jeiel85.github.io/songi/privacy.html"
private val PAPER = Color(0xFFF4F1DE)
private val SKY = Color(0xFFDDEFFA)
private val FAINT = Color(0xFF5F6B58)

/** A page over the title: a bar with the way back and the page's name, and under it what the page holds, which can be scrolled. */
@Composable
private fun Page(name: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Column(
    // (A touch on the page goes no further: the title's menu is under it.)
    Modifier.fillMaxSize().background(PAPER).pointerInput(Unit) { detectTapGestures { } }.safeDrawingPadding().semantics { paneTitle = name },
) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(close, Modifier.size(48.dp)) { Icon(Icons.AutoMirrored.Outlined.ArrowBack, "돌아가기", tint = INK) }
        Text(name, Modifier.padding(start = 4.dp).semantics { heading() }, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK)
    }
    Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 520.dp).fillMaxWidth(), content = content)
    }
}

/** A white card of a page. */
@Composable
private fun Card(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(horizontal = 16.dp, vertical = 6.dp), content = content)
/** A few words over a card, saying what it is about. */
@Composable
private fun Head(text: String) = Text(text, Modifier.padding(start = 6.dp, top = 18.dp, bottom = 6.dp).semantics { heading() }, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = FAINT)

// ---------------------------------------------------------------- how to play

/** A fruit's picture about a middle, `r` being half its side. */
private fun DrawScope.fruit(im: ImageBitmap, x: Float, y: Float, r: Float, faint: Float = 1f) =
    drawImage(im, IntOffset.Zero, IntSize(im.width, im.height), IntOffset((x - r).toInt(), (y - r).toInt()), IntSize((2 * r).toInt(), (2 * r).toInt()), alpha = faint)

/** How to play, a step at a time, each with a small picture drawn from the game's own fruit. */
@Composable
fun How(close: () -> Unit) = Page("놀이 방법", close) {
    val f = listOf(R.drawable.grape, R.drawable.plum, R.drawable.cherry, R.drawable.apricot, R.drawable.blueberry, R.drawable.citron).map { ImageBitmap.imageResource(it) }
    Step(1, "겨냥하고 쏘기", "화면을 누른 채 움직여 겨냥하고, 손을 떼면 열매가 날아가요. 옆 기둥에 맞으면 튕겨요.") {
        val u = size.width / 10
        drawLine(Color(0xFFB98A52), Offset(u * .7f, u), Offset(u * .7f, u * 9), u * .5f, StrokeCap.Round)
        // The way of the shot: up to the post, and on from it.
        for (i in 1..5) drawCircle(LEAF, u * .22f, Offset(u * 6.4f - i * u * 1.02f, u * 8f - i * u * .86f))
        for (i in 1..3) drawCircle(LEAF, u * .22f, Offset(u * 1.3f + i * u * 1.02f, u * 3.7f - i * u * .86f))
        fruit(f[2], u * 6.4f, u * 8f, u * 1.5f)
    }
    Step(2, "셋이 모이면 따요", "같은 열매가 셋 이상 붙으면 따요. 하나에 10점이에요.") {
        val u = size.width / 10
        for (i in 0..2) fruit(f[3], u * (2.4f + i * 2.6f), u * 5.2f, u * 1.5f)
        for (a in 0 until 8) rotate(a * 45f, Offset(u * 5f, u * 5.2f)) { drawLine(Color(0xFFFFC857), Offset(u * 5f, u * .9f), Offset(u * 5f, u * 1.7f), u * .28f, StrokeCap.Round) }
    }
    Step(3, "매달린 열매는 함께", "딴 열매에만 매달려 있던 열매는 함께 떨어져요. 하나에 20점이에요.") {
        val u = size.width / 10
        for (i in 0..2) fruit(f[1], u * (2.4f + i * 2.6f), u * 2.6f, u * 1.5f, .3f)
        fruit(f[4], u * 3.7f, u * 6f, u * 1.5f); fruit(f[5], u * 6.4f, u * 7f, u * 1.5f)
        for (x in listOf(3.7f, 6.4f)) drawLine(FAINT.copy(alpha = .5f), Offset(u * x, u * 3.6f), Offset(u * x, u * 4.4f), u * .2f, StrokeCap.Round)
    }
    Step(4, "덩굴이 내려와요", "아무것도 못 딴 것이 몇 번 쌓이면 덩굴이 한 줄 내려와요. 남은 횟수는 오른쪽 아래 점으로 보여요.") {
        val u = size.width / 10
        for (i in 0..4) drawCircle(if (i < 2) LEAF else INK.copy(alpha = .18f), u * .62f, Offset(u * (1.8f + i * 1.6f), u * 3.2f))
        drawLine(INK, Offset(u * 5f, u * 5.2f), Offset(u * 5f, u * 8f), u * .4f, StrokeCap.Round)
        drawLine(INK, Offset(u * 3.9f, u * 6.9f), Offset(u * 5f, u * 8f), u * .4f, StrokeCap.Round); drawLine(INK, Offset(u * 6.1f, u * 6.9f), Offset(u * 5f, u * 8f), u * .4f, StrokeCap.Round)
    }
    Step(5, "열매 바꾸기", "왼쪽 아래 열매를 누르면 지금 열매와 다음 열매가 바뀌어요.") {
        val u = size.width / 10
        fruit(f[0], u * 2.7f, u * 5f, u * 1.7f); fruit(f[4], u * 7.3f, u * 5f, u * 1.7f)
        drawLine(INK, Offset(u * 4.3f, u * 4.3f), Offset(u * 5.7f, u * 4.3f), u * .3f, StrokeCap.Round); drawLine(INK, Offset(u * 5.2f, u * 3.8f), Offset(u * 5.7f, u * 4.3f), u * .3f, StrokeCap.Round)
        drawLine(INK, Offset(u * 4.3f, u * 5.7f), Offset(u * 5.7f, u * 5.7f), u * .3f, StrokeCap.Round); drawLine(INK, Offset(u * 4.8f, u * 6.2f), Offset(u * 4.3f, u * 5.7f), u * .3f, StrokeCap.Round)
    }
    Step(6, "다음 판, 그리고 끝", "덩굴을 다 비우면 다음 판으로 넘어가요(판 번호 × 100점). 열매가 점선까지 내려오면 끝나요.") {
        val u = size.width / 10
        fruit(f[5], u * 3.4f, u * 4.2f, u * 1.5f); fruit(f[2], u * 6f, u * 5.4f, u * 1.5f)
        drawLine(RED, Offset(u, u * 7f), Offset(u * 9, u * 7f), u * .26f, StrokeCap.Round, PathEffect.dashPathEffect(floatArrayOf(u * .7f, u * .7f)))
    }
}

@Composable
private fun Step(number: Int, name: String, text: String, picture: DrawScope.() -> Unit) = Row(
    Modifier.padding(bottom = 10.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Color.White).padding(12.dp).semantics(mergeDescendants = true) {}, verticalAlignment = Alignment.CenterVertically,
) {
    Canvas(Modifier.size(88.dp).clip(RoundedCornerShape(16.dp)).background(SKY), picture)
    Column(Modifier.padding(start = 14.dp).weight(1f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(LEAF), contentAlignment = Alignment.Center) { Text("$number", fontSize = 12.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold, color = Color.White) }
            Text(name, Modifier.padding(start = 8.dp), fontSize = 16.sp, fontWeight = FontWeight.Bold, color = INK)
        }
        Text(text, Modifier.padding(top = 5.dp), fontSize = 14.sp, lineHeight = 20.sp, color = INK)
    }
}

// ---------------------------------------------------------------- settings

/**
 * The settings: sound and the shakes in the hand, taking the ads away for good (`buy` opens Play's sheet), and the best so far, which can be wiped (`wipe`).
 * What is shown about the ads is what the shop knows: a price to buy at only when Play named one.
 */
@Composable
fun Settings(taste: Taste, shop: Shop, best: Record, version: String, buy: () -> Unit, wipe: () -> Unit, close: () -> Unit) = Page("설정", close) {
    var asking by remember { mutableStateOf(false) }
    Card { Toggle("소리", taste.sound) { taste.sound(it) }; HorizontalDivider(color = PAPER); Toggle("진동", taste.feel) { taste.feel(it) } }

    Head("광고")
    Card(Modifier.padding(bottom = 0.dp)) {
        val offer = shop.offer
        Text("광고 영구 제거", Modifier.padding(top = 10.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK)
        Text("한 번 사면 이 게임의 광고가 모두 사라져요.", Modifier.padding(top = 3.dp), fontSize = 14.sp, lineHeight = 20.sp, color = FAINT)
        when (offer) {
            Offer.Owned -> Row(Modifier.padding(top = 12.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.CheckCircle, null, Modifier.size(22.dp), tint = LEAF); Text("광고를 지웠어요", Modifier.padding(start = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK)
            }
            is Offer.Open -> Button(buy, Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 52.dp)) { Text("${offer.price}에 사기", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            else -> Text(
                when (offer) {
                    Offer.Waiting -> "결제가 끝나기를 기다리고 있어요."
                    is Offer.Closed -> when (offer.why) { Why.NoPlay -> "이 기기에서는 Play 결제를 쓸 수 없어요."; Why.NotOnSale -> "아직 판매를 시작하지 않았어요."; Why.NoAnswer -> "Play 스토어에 닿지 못했어요." }
                    else -> "Play 스토어에 물어보는 중이에요."
                },
                Modifier.padding(top = 12.dp).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(PAPER).padding(horizontal = 12.dp, vertical = 10.dp), fontSize = 14.sp, color = INK,
            )
        }
        // (Asked again, Play also finds a purchase that was made on another device.)
        if (offer != Offer.Owned) TextButton({ shop.ask() }, Modifier.heightIn(min = 48.dp)) { Text("구매 복원", fontSize = 15.sp, color = INK) } else Spacer(Modifier.height(2.dp))
    }

    Head("기록")
    Card {
        Text(if (best.runs > 0) "최고 ${best.most}점 · 판 ${best.level}까지 · ${best.runs}번 놀았어요" else "아직 기록이 없어요", Modifier.padding(top = 12.dp), fontSize = 15.sp, color = INK)
        TextButton({ asking = true }, Modifier.heightIn(min = 48.dp), enabled = best.runs > 0) { Text("기록 지우기", fontSize = 15.sp, color = if (best.runs > 0) RED else FAINT.copy(alpha = .5f)) }
    }
    Policy()
    Text("버전 $version", Modifier.fillMaxWidth(), fontSize = 13.sp, color = FAINT, textAlign = TextAlign.Center)

    if (asking) AlertDialog(
        onDismissRequest = { asking = false }, title = { Text("기록을 지울까요?") }, text = { Text("최고 점수와 놀이 횟수가 지워져요.") },
        confirmButton = { TextButton({ asking = false; wipe() }) { Text("지우기", color = RED) } }, dismissButton = { TextButton({ asking = false }) { Text("닫기", color = INK) } }, containerColor = PANEL,
    )
}

/** The way to the privacy policy, which is a page on the web. Where nothing can open it, its address is written out to be read. */
@Composable
private fun Policy() {
    val context = LocalContext.current; var bare by remember { mutableStateOf(false) }
    TextButton({ try { context.startActivity(Intent(Intent.ACTION_VIEW, POLICY.toUri())) } catch (_: ActivityNotFoundException) { bare = true } }, Modifier.padding(top = 12.dp).fillMaxWidth().heightIn(min = 48.dp)) { Text("개인정보처리방침", fontSize = 15.sp, color = INK) }
    if (bare) Text(POLICY, Modifier.padding(bottom = 10.dp).fillMaxWidth(), fontSize = 14.sp, color = INK, textAlign = TextAlign.Center)
}
@Composable
private fun Toggle(name: String, on: Boolean, set: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).toggleable(on, role = Role.Switch, onValueChange = set), verticalAlignment = Alignment.CenterVertically,
) { Text(name, Modifier.weight(1f), fontSize = 16.sp, color = INK); Switch(on, null) }

// ---------------------------------------------------------------- credits

/** Who made the game, and what it is made with. */
@Composable
fun Credits(version: String, close: () -> Unit) = Page("만든 이들", close) {
    Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Text("송이송이", fontSize = 26.sp, fontWeight = FontWeight.Black, color = INK)
        Text("버전 $version", Modifier.padding(top = 2.dp), fontSize = 13.sp, color = FAINT)
    }
    Head("만든 곳")
    Card { Line("기획 · 개발", "EL Studio"); HorizontalDivider(color = PAPER); Line("그림", "이미지 생성 AI로 그렸어요"); HorizontalDivider(color = PAPER); Line("소리", "게임 안에서 만들어 내는 소리예요") }
    Head("쓰인 것들")
    Card {
        Line("Jetpack Compose · AndroidX", "Apache License 2.0"); HorizontalDivider(color = PAPER); Line("Kotlin · kotlinx.coroutines", "Apache License 2.0"); HorizontalDivider(color = PAPER)
        Line("Google Mobile Ads SDK", "Google"); HorizontalDivider(color = PAPER); Line("Google Play Billing Library", "Google")
    }
    Text("© 2026 EL Studio", Modifier.padding(top = 20.dp).fillMaxWidth(), fontSize = 13.sp, color = FAINT, textAlign = TextAlign.Center)
}

@Composable
private fun Line(what: String, who: String) = Column(Modifier.fillMaxWidth().padding(vertical = 10.dp).semantics(mergeDescendants = true) {}) {
    Text(what, fontSize = 13.sp, color = FAINT); Text(who, Modifier.padding(top = 2.dp), fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = INK)
}
