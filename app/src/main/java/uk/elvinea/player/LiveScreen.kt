package uk.elvinea.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import kotlinx.coroutines.delay

private const val FAV = "__fav"
private const val RECENT = "__recent"

@Composable
fun LiveScreen(vm: AppVm) {
    @Suppress("UNUSED_VARIABLE") val r = vm.revision
    val navFocus = remember { FocusRequester() }
    val listFocus = remember { FocusRequester() }

    val cats = remember(vm.liveCats, vm.revision) { vm.arranged("live") }
    val hasFav = vm.store.favourites().isNotEmpty()
    var catId by remember { mutableStateOf(if (hasFav) FAV else cats.firstOrNull()?.id ?: "") }

    val channels = remember(catId, vm.live, vm.revision) {
        when (catId) {
            FAV -> vm.favouriteChannels()
            RECENT -> vm.recentChannels()
            else -> vm.live.filter { it.categoryId == catId }.sortedBy { it.num }
        }
    }
    var focused by remember { mutableStateOf<LiveStream?>(null) }
    var previewing by remember { mutableStateOf<LiveStream?>(null) }

    AutoFocus(if (channels.isNotEmpty()) listFocus else navFocus, catId)

    // Picture-in-guide: play the highlighted channel in the corner after a short pause.
    LaunchedEffect(focused) {
        val ch = focused ?: return@LaunchedEffect
        delay(700)
        if (previewing?.id != ch.id) {
            previewing = ch
            vm.player.setMediaItem(MediaItem.fromUri(vm.api!!.liveUrl(ch.id, vm.store.hls)))
            vm.player.prepare()
            vm.player.playWhenReady = true
        }
    }
    DisposableEffect(Unit) { onDispose { vm.player.stop() } }

    Column(Modifier.fillMaxSize()) {
        TopNav(vm, Screen.Live, navFocus)
        Row(Modifier.padding(start = 48.dp, end = 48.dp, top = 22.dp), horizontalArrangement = Arrangement.spacedBy(30.dp)) {
            Box(Modifier.width(384.dp).height(216.dp).clip(RoundedCornerShape(22.dp)).background(Pal.Placeholder)) {
                if (previewing != null) VideoSurface(vm.player, Modifier.fillMaxSize())
                previewing?.let {
                    Txt("● ${it.name}", size = 16, weight = FontWeight.ExtraBold, color = Pal.Accent,
                        modifier = Modifier.padding(14.dp).clip(RoundedCornerShape(50))
                            .background(Color(0xCC141A26)).padding(horizontal = 12.dp, vertical = 5.dp))
                }
            }
            val ch = focused
            Column(Modifier.weight(1f).height(216.dp), verticalArrangement = Arrangement.Center) {
                if (ch != null) {
                    val (now, next) = vm.nowNext(ch.id)
                    if (now != null) Txt("${ch.name.uppercase()} · ${hhmm(now.start)}–${hhmm(now.end)}", size = 16, weight = FontWeight.ExtraBold, color = Pal.Accent)
                    Spacer(Modifier.height(8.dp))
                    Txt(now?.title ?: ch.name, size = 36, weight = FontWeight.ExtraBold, maxLines = 2)
                    Spacer(Modifier.height(6.dp))
                    if (next != null) Txt("Next: ${next.title} · ${hhmm(next.start)}", size = 19, color = Pal.Sub)
                    Spacer(Modifier.height(10.dp))
                    Txt("OK to watch · hold OK to favourite", size = 16, color = Pal.Muted)
                } else {
                    Txt("Pick a channel", size = 30, weight = FontWeight.ExtraBold)
                }
            }
        }
        LazyRow(
            Modifier.padding(top = 18.dp),
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (hasFav) item { Pill("♡ Favourites", catId == FAV) { catId = FAV } }
            if (vm.store.recent().isNotEmpty()) item { Pill("Recent", catId == RECENT) { catId = RECENT } }
            items(cats, key = { it.id }) { c -> Pill(c.name, catId == c.id) { catId = c.id } }
        }
        if (channels.isEmpty()) {
            Message("No channels in this category")
        } else {
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f).padding(top = 14.dp),
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, bottom = 30.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                itemsIndexed(channels, key = { _, c -> c.id }) { i, c ->
                    ChannelRow(
                        vm, c, isFav = vm.store.favourites().contains(c.id),
                        focusRequester = if (i == 0) listFocus else null,
                        onFocused = { focused = c },
                        onLong = { vm.toggleFavourite(c.id) }
                    ) { vm.go(Screen.Player(vm.liveItem(channels, i))) }
                }
            }
        }
    }
}

@Composable
private fun ChannelRow(
    vm: AppVm, c: LiveStream, isFav: Boolean, focusRequester: FocusRequester?,
    onFocused: () -> Unit, onLong: () -> Unit, onClick: () -> Unit,
) {
    LaunchedEffect(c.id) { vm.loadEpg(c.id) }
    val (now, next) = vm.nowNext(c.id)
    FocusBox(
        modifier = Modifier.fillMaxWidth().height(74.dp), focusRequester = focusRequester,
        onFocused = onFocused, onLongClick = onLong, onClick = onClick
    ) { f ->
        val main = if (f) Pal.Dark else Pal.Text
        val sub = if (f) Color(0xFF3F4F5C) else Pal.Muted
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Txt(if (c.num > 0) c.num.toString() else "", size = 17, color = sub, modifier = Modifier.width(56.dp))
            Img(c.icon, Modifier.size(46.dp).clip(RoundedCornerShape(11.dp)), crop = false)
            Spacer(Modifier.width(16.dp))
            Txt(c.name, size = 20, weight = FontWeight.ExtraBold, color = main, modifier = Modifier.width(300.dp))
            Column(Modifier.weight(1f)) {
                Txt(now?.title ?: "", size = 19, weight = FontWeight.Bold, color = main)
                if (now != null) {
                    val nowSec = System.currentTimeMillis() / 1000
                    val frac = if (now.end > now.start) (nowSec - now.start).toFloat() / (now.end - now.start) else 0f
                    ProgressBar(frac, Modifier.width(220.dp).padding(top = 6.dp), height = 4)
                }
            }
            Txt(next?.let { "${hhmm(it.start)}  ${it.title}" } ?: "", size = 17, color = sub, modifier = Modifier.width(300.dp))
            if (isFav) Txt("♥", size = 20, color = if (f) Pal.Dark else Pal.Accent, modifier = Modifier.padding(start = 10.dp))
        }
    }
}
