package uk.elvinea.player

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Colours from the Soft glass design. */
object Pal {
    val Bg = Color(0xFF141A26)
    val Bg2 = Color(0xFF1A2233)
    val Text = Color(0xFFEEF2F8)
    val Sub = Color(0xFFC3CCD8)
    val Muted = Color(0xFF8F9AAD)
    val Accent = Color(0xFF7FE3D2)
    val AccentBg = Color(0x2E7FE3D2)
    val Card = Color(0x12FFFFFF)
    val Card2 = Color(0x1FFFFFFF)
    val Placeholder = Color(0xFF2E3F57)
    val Dark = Color(0xFF141A26)
}

/**
 * Anything you can select. When the remote is on it, it turns solid white (the design's one
 * obvious highlight). Works with a tap too.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FocusBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    bg: Color = Pal.Card,
    focusBg: Color = Pal.Text,
    outline: Boolean = false,
    focusRequester: FocusRequester? = null,
    onFocused: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit,
    content: @Composable BoxScope.(focused: Boolean) -> Unit,
) {
    val src = remember { MutableInteractionSource() }
    val focused by src.collectIsFocusedAsState()
    LaunchedEffect(focused) { if (focused) onFocused?.invoke() }
    val base = if (focusRequester != null) modifier.focusRequester(focusRequester) else modifier
    val look = if (outline) {
        Modifier
            .clip(shape)
            .background(bg)
    } else {
        Modifier.clip(shape).background(if (focused) focusBg else bg)
    }
    Box(
        base
            .combinedClickable(
                interactionSource = src, indication = null,
                onLongClick = onLongClick, onClick = onClick
            )
            .then(look)
    ) {
        content(focused)
        if (outline && focused) {
            Box(Modifier.matchParentSize().border(4.dp, Pal.Text, shape))
        }
    }
}

@Composable
fun Txt(
    text: String, size: Int = 19, weight: FontWeight = FontWeight.SemiBold, color: Color = Pal.Text,
    maxLines: Int = 1, modifier: Modifier = Modifier,
) {
    Text(
        text, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, lineHeight = (size * 1.35).sp
    )
}

@Composable
fun Pill(
    label: String, selected: Boolean = false, modifier: Modifier = Modifier,
    focusRequester: FocusRequester? = null, onFocused: (() -> Unit)? = null, onClick: () -> Unit,
) {
    FocusBox(
        modifier = modifier, shape = RoundedCornerShape(50),
        bg = if (selected) Pal.AccentBg else Pal.Card,
        focusRequester = focusRequester, onFocused = onFocused, onClick = onClick
    ) { f ->
        Txt(
            label, size = 18, weight = if (selected || f) FontWeight.ExtraBold else FontWeight.Bold,
            color = when { f -> Pal.Dark; selected -> Pal.Accent; else -> Pal.Sub },
            modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
        )
    }
}

@Composable
fun Img(url: String?, modifier: Modifier, crop: Boolean = true) {
    Box(modifier.background(Pal.Placeholder)) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url, contentDescription = null,
                contentScale = if (crop) ContentScale.Crop else ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

@Composable
fun Clock() {
    var now by remember { mutableStateOf(Date()) }
    LaunchedEffect(Unit) { while (true) { now = Date(); delay(15_000) } }
    Txt(SimpleDateFormat("HH:mm", Locale.UK).format(now), size = 20, color = Pal.Sub)
}

/** The pill menu along the top: Home, Live TV, Films, Series, plus search and settings. */
@Composable
fun TopNav(vm: AppVm, current: Screen, firstFocus: FocusRequester? = null) {
    Row(
        Modifier.fillMaxWidth().padding(start = 48.dp, end = 48.dp, top = 24.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            Modifier.clip(RoundedCornerShape(50)).background(Pal.Card).padding(5.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            listOf(Screen.Home to "Home", Screen.Live to "Live TV", Screen.Films to "Films", Screen.Series to "Series")
                .forEachIndexed { i, (s, label) ->
                    val sel = s == current
                    FocusBox(
                        shape = RoundedCornerShape(50),
                        bg = if (sel) Pal.Card2 else Color.Transparent,
                        focusRequester = if (sel) firstFocus else null,
                        onClick = { if (!sel) vm.tab(s) }
                    ) { f ->
                        Txt(
                            label, size = 19,
                            weight = if (sel || f) FontWeight.ExtraBold else FontWeight.SemiBold,
                            color = if (f) Pal.Dark else if (sel) Pal.Text else Pal.Sub,
                            modifier = Modifier.padding(horizontal = 24.dp, vertical = 10.dp)
                        )
                    }
                }
        }
        Spacer(Modifier.weight(1f))
        RoundIcon("⌕", current == Screen.Search) { vm.tab(Screen.Search) }
        Spacer(Modifier.width(12.dp))
        RoundIcon("⚙", current == Screen.Settings) { vm.tab(Screen.Settings) }
        Spacer(Modifier.width(18.dp))
        Clock()
    }
}

@Composable
fun RoundIcon(symbol: String, selected: Boolean, onClick: () -> Unit) {
    FocusBox(
        modifier = Modifier.size(52.dp), shape = CircleShape,
        bg = if (selected) Pal.Card2 else Pal.Card, onClick = onClick
    ) { f ->
        Txt(symbol, size = 24, color = if (f) Pal.Dark else Pal.Sub, modifier = Modifier.align(Alignment.Center))
    }
}

/** A poster tile with its title underneath. */
@Composable
fun Poster(
    title: String, image: String?, modifier: Modifier = Modifier, width: Int = 150,
    onFocused: (() -> Unit)? = null, onClick: () -> Unit,
) {
    Column(modifier.width(width.dp)) {
        FocusBox(
            modifier = Modifier.width(width.dp).height((width * 1.5).dp),
            shape = RoundedCornerShape(14.dp), bg = Pal.Placeholder, outline = true,
            onFocused = onFocused, onClick = onClick
        ) {
            Img(image, Modifier.fillMaxSize())
        }
        Spacer(Modifier.height(8.dp))
        Txt(title, size = 16, weight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
fun ProgressBar(fraction: Float, modifier: Modifier = Modifier, height: Int = 6) {
    Box(modifier.height(height.dp).clip(RoundedCornerShape(50)).background(Color(0x33FFFFFF))) {
        Box(
            Modifier.fillMaxWidth(fraction.coerceIn(0f, 1f)).height(height.dp)
                .clip(RoundedCornerShape(50)).background(Pal.Accent)
        )
    }
}

@Composable
fun Message(text: String) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Txt(text, size = 22, color = Pal.Muted, maxLines = 3)
    }
}

fun hhmm(sec: Long): String = SimpleDateFormat("HH:mm", Locale.UK).format(Date(sec * 1000))

fun clockTime(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    val h = t / 3600; val m = (t % 3600) / 60; val s = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

/** Ask for focus once the screen has drawn. */
@Composable
fun AutoFocus(req: FocusRequester, key: Any? = Unit) {
    LaunchedEffect(key) {
        delay(80)
        try { req.requestFocus() } catch (_: Exception) { }
    }
}
