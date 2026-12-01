package uk.elvinea.player

import android.content.Intent
import android.net.Uri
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ALL = "__all"

/** Films or Series: categories across the top, a grid of posters below. */
@Composable
fun BrowseScreen(vm: AppVm, films: Boolean) {
    val type = if (films) "vod" else "series"
    val navFocus = remember { FocusRequester() }
    val gridFocus = remember { FocusRequester() }
    val cats = remember(vm.revision, vm.vodCats, vm.seriesCats) { vm.arranged(type) }
    var catId by remember(films) { mutableStateOf(ALL) }

    val items: List<Any> = remember(catId, vm.vod, vm.series, vm.revision, films) {
        if (films) {
            val l = vm.visibleVod()
            if (catId == ALL) l.sortedByDescending { it.added } else l.filter { it.categoryId == catId }
        } else {
            val l = vm.visibleSeries()
            if (catId == ALL) l.sortedByDescending { it.modified } else l.filter { it.categoryId == catId }
        }
    }
    AutoFocus(navFocus, films)

    Column(Modifier.fillMaxSize()) {
        TopNav(vm, if (films) Screen.Films else Screen.Series, navFocus)
        LazyRow(
            Modifier.padding(top = 22.dp),
            contentPadding = PaddingValues(horizontal = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item { Pill("All", catId == ALL) { catId = ALL } }
            items(cats, key = { it.id }) { c -> Pill(c.name, catId == c.id) { catId = c.id } }
        }
        Txt("${items.size} ${if (films) "films" else "series"}", size = 17, color = Pal.Muted,
            modifier = Modifier.padding(start = 52.dp, top = 14.dp))
        if (items.isEmpty()) {
            Message("Nothing here")
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(6),
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(start = 48.dp, end = 48.dp, top = 14.dp, bottom = 40.dp),
                horizontalArrangement = Arrangement.spacedBy(22.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp)
            ) {
                itemsIndexed(items, key = { _, x -> if (x is Vod) "m${x.id}" else "s${(x as SeriesItem).id}" }) { _, x ->
                    when (x) {
                        is Vod -> Poster(x.name, x.icon, width = 160) { vm.go(Screen.FilmDetail(x)) }
                        is SeriesItem -> Poster(x.name, x.cover, width = 160) { vm.go(Screen.SeriesDetail(x)) }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Film page

@Composable
fun FilmDetailScreen(vm: AppVm, v: Vod) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<VodInfo?>(null) }
    LaunchedEffect(v.id) {
        info = try { withContext(Dispatchers.IO) { vm.api!!.vodInfo(v.id) } } catch (e: Exception) { null }
    }
    val playFocus = remember { FocusRequester() }
    AutoFocus(playFocus)
    @Suppress("UNUSED_VARIABLE") val r = vm.revision
    val resumeAt = vm.store.resumePos("movie:${v.id}")
    val inList = vm.store.myList().contains("m:${v.id}")
    val i = info

    DetailLayout(
        image = i?.cover ?: v.icon, backdrop = i?.backdrop,
        title = v.name,
        tags = listOfNotNull(i?.genre?.split(",")?.firstOrNull()?.trim(), i?.year, i?.duration, (i?.rating ?: v.rating).takeIf { it.isNotBlank() }?.let { "★ $it" }),
        plot = i?.plot ?: "",
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            ActionButton(if (resumeAt > 0) "▶  Resume ${clockTime(resumeAt)}" else "▶  Play", primary = true, focusRequester = playFocus) {
                vm.go(Screen.Player(vm.movieItem(v)))
            }
            if (resumeAt > 0) ActionButton("From the start") {
                vm.store.saveResume("movie:${v.id}", 0, 1, v.name, "", v.icon, 0)
                vm.revision++
                vm.go(Screen.Player(vm.movieItem(v)))
            }
            i?.trailer?.let { t -> ActionButton("Trailer") { openTrailer(ctx, t) } }
            ActionButton(if (inList) "✓ My list" else "+ My list") { vm.store.toggleMyList("m:${v.id}"); vm.revision++ }
        }
        if (!i?.cast.isNullOrBlank()) {
            Spacer(Modifier.height(18.dp))
            Txt("Cast: ${i!!.cast}", size = 17, color = Pal.Muted, maxLines = 2)
        }
    }
}

// ------------------------------------------------------------------ Series page

@Composable
fun SeriesDetailScreen(vm: AppVm, s: SeriesItem) {
    val ctx = LocalContext.current
    var info by remember { mutableStateOf<SeriesInfo?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(s.id) {
        info = try { withContext(Dispatchers.IO) { vm.api!!.seriesInfo(s.id) } } catch (e: Exception) { failed = true; null }
    }
    @Suppress("UNUSED_VARIABLE") val r = vm.revision
    val i = info
    val seasons = i?.seasons?.keys?.toList() ?: emptyList()

    // Find where you got to: the most recently watched episode of this show.
    val resumeKeys = remember(vm.revision) { vm.store.resumeList().filter { it.seriesId == s.id }.map { it.key } }
    val lastEp = resumeKeys.firstOrNull()?.removePrefix("ep:")?.toIntOrNull()
    val startSeason = i?.seasons?.entries?.firstOrNull { e -> e.value.any { it.id == lastEp } }?.key ?: seasons.firstOrNull()
    var season by remember(i) { mutableStateOf(startSeason) }
    val eps = i?.seasons?.get(season) ?: emptyList()
    val playFocus = remember { FocusRequester() }
    AutoFocus(playFocus, i)
    val inList = vm.store.myList().contains("s:${s.id}")

    DetailLayout(
        image = i?.cover ?: s.cover, backdrop = i?.backdrop, title = s.name,
        tags = listOfNotNull(s.genre.split(",").firstOrNull()?.trim()?.takeIf { it.isNotBlank() }, s.year.takeIf { it.isNotBlank() },
            "${seasons.size} season${if (seasons.size == 1) "" else "s"}".takeIf { seasons.isNotEmpty() },
            s.rating.takeIf { it.isNotBlank() }?.let { "★ $it" }),
        plot = i?.plot?.ifBlank { s.plot } ?: s.plot,
    ) {
        if (i == null) {
            Txt(if (failed) "Couldn't load episodes." else "Loading episodes…", size = 19, color = Pal.Muted)
            return@DetailLayout
        }
        val all = i.seasons.values.flatten()
        val resumeIdx = all.indexOfFirst { it.id == lastEp }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (all.isNotEmpty()) {
                val label = if (resumeIdx >= 0) "▶  Resume S${all[resumeIdx].season} E${all[resumeIdx].num}" else "▶  Play S${all[0].season} E${all[0].num}"
                ActionButton(label, primary = true, focusRequester = playFocus) {
                    vm.go(Screen.Player(vm.episodeItem(s, all, resumeIdx.coerceAtLeast(0))))
                }
            }
            i.trailer?.let { t -> ActionButton("Trailer") { openTrailer(ctx, t) } }
            ActionButton(if (inList) "✓ My list" else "+ My list") { vm.store.toggleMyList("s:${s.id}"); vm.revision++ }
        }
        Spacer(Modifier.height(18.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(seasons) { n -> Pill("Season $n", season == n) { season = n } }
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(Modifier.fillMaxWidth().height(330.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            itemsIndexed(eps, key = { _, e -> e.id }) { _, e ->
                val pos = vm.store.resumePos("ep:${e.id}")
                FocusBox(modifier = Modifier.fillMaxWidth().height(110.dp), onClick = {
                    vm.go(Screen.Player(vm.episodeItem(s, all, all.indexOf(e))))
                }) { f ->
                    Row(Modifier.fillMaxSize().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.width(160.dp).height(90.dp).clip(RoundedCornerShape(12.dp))) {
                            Img(e.image ?: s.cover, Modifier.fillMaxSize())
                            if (pos > 0) ProgressBar(0.5f, Modifier.fillMaxWidth().align(Alignment.BottomStart), height = 5)
                        }
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Txt("${e.num} · ${e.title.ifBlank { "Episode ${e.num}" }}", size = 20, weight = FontWeight.ExtraBold, color = if (f) Pal.Dark else Pal.Text)
                            Txt(listOf(e.duration, if (pos > 0) "Stopped at ${clockTime(pos)}" else "").filter { it.isNotBlank() }.joinToString(" · "),
                                size = 16, color = if (f) Color(0xFF3F4F5C) else Pal.Muted)
                        }
                        if (pos > 0) Txt("▶ Resume", size = 18, weight = FontWeight.ExtraBold, color = if (f) Pal.Dark else Pal.Accent,
                            modifier = Modifier.padding(end = 14.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun DetailLayout(
    image: String?, backdrop: String?, title: String, tags: List<String>, plot: String,
    content: @Composable () -> Unit,
) {
    Box(Modifier.fillMaxSize().background(Color(0xFF1B2A2C))) {
        if (backdrop != null) {
            Img(backdrop, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize().background(Color(0xE61B2A2C)))
        }
        Row(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 40.dp), horizontalArrangement = Arrangement.spacedBy(44.dp)) {
            Column(Modifier.width(280.dp)) {
                Img(image, Modifier.width(280.dp).height(400.dp).clip(RoundedCornerShape(20.dp)))
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    tags.take(3).forEach {
                        Txt(it, size = 16, weight = FontWeight.Bold, color = Pal.Sub,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp)).background(Pal.Card2).padding(horizontal = 10.dp, vertical = 5.dp))
                    }
                }
            }
            Column(Modifier.weight(1f)) {
                Txt(title, size = 46, weight = FontWeight.ExtraBold, maxLines = 2)
                if (plot.isNotBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Txt(plot, size = 19, color = Pal.Sub, maxLines = 3)
                }
                Spacer(Modifier.height(20.dp))
                content()
            }
        }
    }
}

@Composable
fun ActionButton(label: String, primary: Boolean = false, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    FocusBox(
        shape = RoundedCornerShape(50), bg = if (primary) Pal.AccentBg else Pal.Card2,
        focusRequester = focusRequester, onClick = onClick
    ) { f ->
        Txt(label, size = 19, weight = FontWeight.ExtraBold,
            color = if (f) Pal.Dark else if (primary) Pal.Accent else Pal.Text,
            modifier = Modifier.padding(horizontal = 26.dp, vertical = 15.dp))
    }
}

private fun openTrailer(ctx: android.content.Context, id: String) {
    val url = if (id.startsWith("http")) id else "https://www.youtube.com/watch?v=$id"
    try { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) } catch (_: Exception) { }
}
