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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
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

private data class Hero(val title: String, val meta: String, val image: String?, val label: String)

@Composable
fun HomeScreen(vm: AppVm) {
    @Suppress("UNUSED_VARIABLE") val r = vm.revision
    val navFocus = remember { FocusRequester() }
    AutoFocus(navFocus)

    val resume = remember(vm.revision) { vm.store.resumeList().take(12) }
    val channels = remember(vm.revision, vm.live) {
        (vm.favouriteChannels() + vm.recentChannels()).distinctBy { it.id }.take(16)
    }
    val newFilms = remember(vm.vod, vm.revision) { vm.visibleVod().sortedByDescending { it.added }.take(20) }
    val newSeries = remember(vm.series, vm.revision) { vm.visibleSeries().sortedByDescending { it.modified }.take(20) }
    val myList = remember(vm.revision) {
        val films = vm.vod.associateBy { "m:${it.id}" }
        val shows = vm.series.associateBy { "s:${it.id}" }
        vm.store.myList().mapNotNull { k -> films[k] ?: shows[k] }
    }

    var hero by remember {
        mutableStateOf(
            resume.firstOrNull()?.let { Hero(it.title, it.subtitle, it.image, "CONTINUE WATCHING") }
                ?: newFilms.firstOrNull()?.let { Hero(it.name, "Film", it.icon, "NEWLY ADDED") }
                ?: Hero("Welcome", "Pick something below", null, "")
        )
    }

    Box(Modifier.fillMaxSize().background(Pal.Bg2)) {
        // Artwork of whatever is highlighted, faded behind the top section.
        Img(hero.image, Modifier.align(Alignment.TopEnd).width(760.dp).height(400.dp))
        Box(Modifier.align(Alignment.TopStart).width(640.dp).height(400.dp).background(Color(0xF01A2233)))
        Box(Modifier.align(Alignment.TopEnd).width(760.dp).height(400.dp).background(Color(0x661A2233)))

        Column(Modifier.fillMaxSize()) {
            TopNav(vm, Screen.Home, navFocus)
            Column(Modifier.padding(start = 48.dp, top = 36.dp).width(620.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (hero.label.isNotEmpty()) Txt(hero.label, size = 16, weight = FontWeight.ExtraBold, color = Pal.Accent)
                Txt(hero.title, size = 44, weight = FontWeight.ExtraBold, maxLines = 2)
                Txt(hero.meta, size = 19, color = Pal.Sub)
            }
            Spacer(Modifier.height(20.dp))
            LazyColumn(
                Modifier.fillMaxWidth().weight(1f),
                contentPadding = PaddingValues(bottom = 40.dp),
                verticalArrangement = Arrangement.spacedBy(26.dp)
            ) {
                if (resume.isNotEmpty()) item {
                    Shelf("Continue watching") {
                        items(resume, key = { it.key }) { rr ->
                            WideCard(rr.title, rr.subtitle, rr.image, if (rr.dur > 0) rr.pos.toFloat() / rr.dur else 0f,
                                onFocused = { hero = Hero(rr.title, rr.subtitle, rr.image, "CONTINUE WATCHING") }) {
                                openResume(vm, rr)
                            }
                        }
                    }
                }
                if (channels.isNotEmpty()) item {
                    Shelf("Your channels") {
                        items(channels, key = { it.id }) { ch ->
                            ChannelCard(vm, ch, onFocused = {
                                val (now, _) = vm.nowNext(ch.id)
                                hero = Hero(ch.name, now?.title ?: "Live now", ch.icon, "LIVE")
                            }) {
                                vm.go(Screen.Player(vm.liveItem(channels, channels.indexOf(ch))))
                            }
                        }
                    }
                }
                if (myList.isNotEmpty()) item {
                    Shelf("My list") {
                        items(myList, key = { if (it is Vod) "m${it.id}" else "s${(it as SeriesItem).id}" }) { x ->
                            when (x) {
                                is Vod -> Poster(x.name, x.icon, onFocused = { hero = Hero(x.name, "Film", x.icon, "MY LIST") }) { vm.go(Screen.FilmDetail(x)) }
                                is SeriesItem -> Poster(x.name, x.cover, onFocused = { hero = Hero(x.name, "Series", x.cover, "MY LIST") }) { vm.go(Screen.SeriesDetail(x)) }
                            }
                        }
                    }
                }
                if (newFilms.isNotEmpty()) item {
                    Shelf("New films") {
                        items(newFilms, key = { it.id }) { v ->
                            Poster(v.name, v.icon, onFocused = { hero = Hero(v.name, listOf("Film", v.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }).filterNotNull().joinToString(" · "), v.icon, "NEWLY ADDED") }) {
                                vm.go(Screen.FilmDetail(v))
                            }
                        }
                    }
                }
                if (newSeries.isNotEmpty()) item {
                    Shelf("New series") {
                        items(newSeries, key = { it.id }) { s ->
                            Poster(s.name, s.cover, onFocused = { hero = Hero(s.name, listOf("Series", s.genre, s.year).filter { it.isNotBlank() }.joinToString(" · "), s.cover, "UPDATED") }) {
                                vm.go(Screen.SeriesDetail(s))
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun openResume(vm: AppVm, r: Store.Resume) {
    if (r.key.startsWith("movie:")) {
        val id = r.key.removePrefix("movie:").toIntOrNull()
        vm.vod.firstOrNull { it.id == id }?.let { vm.go(Screen.Player(vm.movieItem(it))) }
    } else {
        vm.series.firstOrNull { it.id == r.seriesId }?.let { vm.go(Screen.SeriesDetail(it)) }
    }
}

@Composable
fun Shelf(title: String, content: androidx.compose.foundation.lazy.LazyListScope.() -> Unit) {
    Column {
        Txt(title, size = 22, weight = FontWeight.ExtraBold, modifier = Modifier.padding(start = 48.dp, bottom = 12.dp))
        LazyRow(
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(18.dp),
            content = content
        )
    }
}

@Composable
fun WideCard(title: String, sub: String, image: String?, progress: Float, onFocused: () -> Unit, onClick: () -> Unit) {
    FocusBox(
        modifier = Modifier.width(280.dp).height(158.dp), bg = Pal.Placeholder, outline = true,
        onFocused = onFocused, onClick = onClick
    ) {
        Img(image, Modifier.fillMaxSize())
        Box(Modifier.fillMaxWidth().height(70.dp).align(Alignment.BottomStart).background(Color(0xB0141A26)))
        Column(Modifier.align(Alignment.BottomStart).padding(start = 14.dp, bottom = 16.dp, end = 14.dp)) {
            Txt(title, size = 18, weight = FontWeight.ExtraBold)
            if (sub.isNotBlank()) Txt(sub, size = 15, color = Pal.Sub)
        }
        if (progress > 0f) ProgressBar(progress, Modifier.fillMaxWidth().align(Alignment.BottomStart), height = 6)
    }
}

@Composable
fun ChannelCard(vm: AppVm, ch: LiveStream, onFocused: () -> Unit, onClick: () -> Unit) {
    androidx.compose.runtime.LaunchedEffect(ch.id) { vm.loadEpg(ch.id) }
    val (now, _) = vm.nowNext(ch.id)
    FocusBox(modifier = Modifier.width(280.dp).height(80.dp), onFocused = onFocused, onClick = onClick) { f ->
        Row(Modifier.fillMaxSize().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Img(ch.icon, Modifier.size(48.dp).clip(RoundedCornerShape(12.dp)), crop = false)
            Spacer(Modifier.width(14.dp))
            Column {
                Txt(ch.name, size = 19, weight = FontWeight.ExtraBold, color = if (f) Pal.Dark else Pal.Text)
                Txt(now?.title ?: "Live", size = 16, color = if (f) Color(0xFF3F4F5C) else Pal.Muted)
            }
        }
    }
}
