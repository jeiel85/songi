package com.jeiel85.songi.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jeiel85.songi.R
import com.jeiel85.songi.shop.Ads
import kotlinx.coroutines.delay

private val LEAF_DARK = Color(0xFF2F6E28)

/**
 * The title screen: the garden's picture, the game's name on four fruits that drop into place, the best run, and the menu.
 * `going` is whether a run was left unfinished: then it can be gone on with (`resume`), or a new one begun (`start`). `show` opens a page ("how", "settings", "credits").
 * The band of ads, if there are ads, lies at the foot. `frozen` draws everything where it comes to rest, for a picture.
 */
@Composable
fun Title(best: Record, going: Boolean, ads: Ads, frozen: Boolean = false, start: () -> Unit, resume: () -> Unit, show: (String) -> Unit) {
    val picture = ImageBitmap.imageResource(R.drawable.title)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > maxHeight
        // (Upright, the vine is at the top and the sling at the bottom of the picture. On its side there is room for a strip of it only: the foot of the vine and the sky under it,
        // and the name and the menu are laid on that sky.)
        Image(picture, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = if (wide) BiasAlignment(0f, -.74f) else Alignment.Center)
        val side = minOf(if (wide) maxHeight * .19f else maxWidth * .2f, 92.dp)
        val name: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Name(side, frozen)
                if (best.runs > 0) Text(
                    "최고 ${best.most}점 · 판 ${best.level}", Modifier.padding(top = 10.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xD9FFFFFF)).padding(horizontal = 12.dp, vertical = 6.dp),
                    fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK,
                )
            }
        }
        val menu: @Composable () -> Unit = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                if (going) { Big("이어 하기", Icons.Rounded.PlayArrow, resume); Spacer(Modifier.height(10.dp)); Plain("새로 하기", Icons.Rounded.Replay, start) }
                else Big("게임 시작", Icons.Rounded.PlayArrow, start)
                Row(Modifier.padding(top = 14.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Tile("놀이 방법", Icons.AutoMirrored.Outlined.HelpOutline) { show("how") }
                    Tile("설정", Icons.Outlined.Settings) { show("settings") }
                    Tile("만든 이들", Icons.Outlined.Groups) { show("credits") }
                }
            }
        }
        // The band of ads has the foot of the screen to itself: the name and the menu are laid out in what is left over it.
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                if (wide) Row(Modifier.fillMaxSize().padding(top = maxHeight * .22f), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { name() }
                    Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { menu() }
                } else Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    Spacer(Modifier.weight(.46f)); name(); Spacer(Modifier.weight(.2f)); menu(); Spacer(Modifier.weight(.6f))
                }
            }
            ads.Banner(Modifier)
        }
    }
}

/** The four fruits the name is written on: the colour at the light side and at the dark side of each (a plum, an apricot, a cherry, a blueberry). */
private val SKINS = listOf(Color(0xFF9A4DB8) to Color(0xFF5A2272), Color(0xFFFFB347) to Color(0xFFE5701C), Color(0xFFF4564A) to Color(0xFFB71E28), Color(0xFF7F9BE3) to Color(0xFF3E57A6))

/** The game's name: a letter on each of four fruits, which drop into place one after the other. (The fruits are drawn here, plain: the game's own have faces, where the letters would be.) */
@Composable
internal fun Name(side: Dp, frozen: Boolean) {
    val letter = with(LocalDensity.current) { (side * .46f).toSp() }
    Row(Modifier.clearAndSetSemantics { contentDescription = "송이송이"; heading() }) {
        "송이송이".forEachIndexed { i, c ->
            val drop = remember { Animatable(if (frozen) 1f else 0f) }
            if (!frozen) LaunchedEffect(Unit) { delay(110L * i); drop.animateTo(1f, spring(dampingRatio = .42f, stiffness = 170f)) }
            Box(
                Modifier.size(side).graphicsLayer { translationY = (drop.value - 1f) * side.toPx() * 1.8f; alpha = (drop.value * 3f).coerceIn(0f, 1f); rotationZ = if (i % 2 == 0) -5f else 4f }.drawBehind {
                    val r = size.width * .44f; val c = Offset(size.width / 2, size.height * .54f); val (light, dark) = SKINS[i]
                    drawCircle(Color(0x33000000), r, Offset(c.x, c.y + r * .09f))
                    drawCircle(Brush.radialGradient(listOf(light, dark), Offset(c.x - r * .35f, c.y - r * .4f), r * 1.5f), r, c)
                    drawOval(Color(0x59FFFFFF), Offset(c.x - r * .62f, c.y - r * .74f), Size(r * .62f, r * .34f))
                    // A stem and a leaf.
                    drawLine(Color(0xFF6B4A2B), Offset(c.x, c.y - r * .92f), Offset(c.x + r * .12f, c.y - r * 1.2f), r * .1f, StrokeCap.Round)
                    val leaf = Path().apply { moveTo(c.x + r * .1f, c.y - r * 1.1f); quadraticTo(c.x + r * .5f, c.y - r * 1.42f, c.x + r * .82f, c.y - r * 1.08f); quadraticTo(c.x + r * .42f, c.y - r * .9f, c.x + r * .1f, c.y - r * 1.1f) }
                    drawPath(leaf, LEAF)
                },
                contentAlignment = Alignment.Center,
            ) { Text("$c", Modifier.padding(top = side * .08f), fontSize = letter, fontWeight = FontWeight.Black, color = Color.White, style = TextStyle(shadow = Shadow(Color(0x8C000000), Offset(0f, 3f), 6f))) }
        }
    }
}

/** The one thing to press: a thick green button that goes down under the finger. */
@Composable
private fun Big(text: String, icon: ImageVector, onClick: () -> Unit) {
    val touch = remember { MutableInteractionSource() }; val pressed by touch.collectIsPressedAsState()
    Box(
        Modifier.width(240.dp).height(66.dp).clickable(touch, null, role = Role.Button, onClick = onClick).drawBehind {
            val edge = 6.dp.toPx(); val sunk = if (pressed) edge * .6f else 0f; val round = CornerRadius((size.height - edge) / 2)
            drawRoundRect(LEAF_DARK, Offset(0f, edge), size.copy(height = size.height - edge), round)
            drawRoundRect(LEAF, Offset(0f, sunk), size.copy(height = size.height - edge), round)
            drawRoundRect(Color(0x33FFFFFF), Offset(size.width * .06f, sunk + size.height * .08f), size.copy(width = size.width * .88f, height = size.height * .22f), CornerRadius(size.height * .11f))
        },
        contentAlignment = Alignment.Center,
    ) {
        Row(Modifier.padding(bottom = 6.dp).graphicsLayer { translationY = if (pressed) 3.6.dp.toPx() else 0f }, verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, Modifier.size(28.dp), tint = Color.White)
            Text(text, Modifier.padding(start = 6.dp, end = 8.dp), fontSize = 21.sp, fontWeight = FontWeight.Black, color = Color.White, maxLines = 1, softWrap = false)
        }
    }
}

/** A second thing to press, quieter. */
@Composable
private fun Plain(text: String, icon: ImageVector, onClick: () -> Unit) = Row(
    Modifier.width(240.dp).heightIn(min = 52.dp).clip(RoundedCornerShape(26.dp)).background(Color(0xEBFFFFFF)).clickable(role = Role.Button, onClick = onClick),
    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center,
) {
    Icon(icon, null, Modifier.size(22.dp), tint = INK)
    Text(text, Modifier.padding(start = 6.dp), fontSize = 17.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
}

/** One of the small things of the menu: a picture over a word. */
@Composable
private fun Tile(text: String, icon: ImageVector, onClick: () -> Unit) = Column(
    Modifier.width(88.dp).heightIn(min = 68.dp).clip(RoundedCornerShape(18.dp)).background(Color(0xEBFFFFFF)).clickable(role = Role.Button, onClick = onClick).padding(vertical = 9.dp),
    horizontalAlignment = Alignment.CenterHorizontally,
) {
    Icon(icon, null, Modifier.size(26.dp), tint = LEAF_DARK)
    Text(text, Modifier.padding(top = 3.dp), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = INK, maxLines = 1, softWrap = false)
}
