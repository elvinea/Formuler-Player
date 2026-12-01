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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// ------------------------------------------------------------------ Search

@Composable
fun SearchScreen(vm: AppVm) {
    var q by remember { mutableStateOf("") }
    val field = remember { FocusRequester() }
    AutoFocus(field)
    val query = q.trim().lowercase()
    val ch = remember(query) { if (query.length < 2) emptyList() else vm.visibleLive().filter { it.name.lowercase().contains(query) }.take(30) }
    val films = remember(query) { if (query.length < 2) emptyList() else vm.visibleVod().filter { it.name.lowercase().contains(query) }.take(30) }
    val shows = remember(query) { if (query.length < 2) emptyList() else vm.visibleSeries().filter { it.name.lowercase().contains(query) }.take(30) }

    Column(Modifier.fillMaxSize()) {
        TopNav(vm, Screen.Search)
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true,
            placeholder = { Txt("Search channels, films and series", size = 19, color = Pal.Muted) },
            modifier = Modifier.padding(horizontal = 48.dp, vertical = 22.dp).fillMaxWidth().focusRequester(field),
            shape = RoundedCornerShape(18.dp),
            textStyle = androidx.compose.ui.text.TextStyle(fontSize = 20.sp, color = Pal.Text),
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pal.Accent, unfocusedBorderColor = Pal.Card2, cursorColor = Pal.Accent)
        )
        if (query.length < 2) { Message("Type at least two letters"); return@Column }
        if (ch.isEmpty() && films.isEmpty() && shows.isEmpty()) { Message("Nothing found for “$q”"); return@Column }
        LazyColumn(contentPadding = PaddingValues(bottom = 40.dp), verticalArrangement = Arrangement.spacedBy(26.dp)) {
            if (ch.isNotEmpty()) item {
                Shelf("Channels") {
                    items(ch, key = { it.id }) { c ->
                        ChannelCard(vm, c, onFocused = {}) { vm.go(Screen.Player(vm.liveItem(ch, ch.indexOf(c)))) }
                    }
                }
            }
            if (films.isNotEmpty()) item {
                Shelf("Films") { items(films, key = { it.id }) { v -> Poster(v.name, v.icon) { vm.go(Screen.FilmDetail(v)) } } }
            }
            if (shows.isNotEmpty()) item {
                Shelf("Series") { items(shows, key = { it.id }) { s -> Poster(s.name, s.cover) { vm.go(Screen.SeriesDetail(s)) } } }
            }
        }
    }
}

// ------------------------------------------------------------------ Settings

@Composable
fun SettingsScreen(vm: AppVm) {
    val first = remember { FocusRequester() }
    AutoFocus(first)
    var hls by remember { mutableStateOf(vm.store.hls) }
    Column(Modifier.fillMaxSize()) {
        TopNav(vm, Screen.Settings)
        Column(Modifier.padding(horizontal = 48.dp, vertical = 28.dp).width(820.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Txt("Settings", size = 34, weight = FontWeight.ExtraBold)
            Txt("Signed in as ${vm.store.user} on ${vm.store.server}", size = 18, color = Pal.Muted, maxLines = 2)
            Spacer(Modifier.height(6.dp))
            SettingRow("Your categories", "Hide, rename and reorder categories", first) { vm.go(Screen.Categories) }
            SettingRow("Live stream type", if (hls) "HLS (.m3u8) — try this if channels won't play" else "MPEG-TS (.ts) — works with most servers") {
                hls = !hls; vm.store.hls = hls
            }
            SettingRow("Refresh lists", "Reload channels, films and series from the server") {
                vm.connect(vm.store.server, vm.store.user, vm.store.pass)
            }
            SettingRow("Sign out", "Use a different server or login") { vm.signOut() }
            Spacer(Modifier.height(6.dp))
            Txt("${vm.live.size} channels · ${vm.vod.size} films · ${vm.series.size} series", size = 17, color = Pal.Muted)
        }
    }
}

@Composable
private fun SettingRow(title: String, sub: String, focusRequester: FocusRequester? = null, onClick: () -> Unit) {
    FocusBox(modifier = Modifier.fillMaxWidth().height(86.dp), focusRequester = focusRequester, onClick = onClick) { f ->
        Column(Modifier.align(Alignment.CenterStart).padding(horizontal = 22.dp)) {
            Txt(title, size = 21, weight = FontWeight.ExtraBold, color = if (f) Pal.Dark else Pal.Text)
            Txt(sub, size = 17, color = if (f) Color(0xFF3F4F5C) else Pal.Muted)
        }
    }
}

// ------------------------------------------------------------------ Your categories

@Composable
fun CategoriesScreen(vm: AppVm) {
    var type by remember { mutableStateOf("live") }
    @Suppress("UNUSED_VARIABLE") val r = vm.revision
    val all = vm.arranged(type, includeHidden = true)
    val hidden = vm.store.hidden(type)
    val raw = vm.rawCats(type).associateBy { it.id }
    var renaming by remember { mutableStateOf<Category?>(null) }
    val first = remember { FocusRequester() }
    AutoFocus(first, type)

    // Groups like "US | News", "US | Sport" share a prefix; offer to hide or show them all at once.
    val prefixes = remember(type, vm.revision) {
        vm.rawCats(type).mapNotNull { c ->
            val m = Regex("^\\s*([A-Za-z]{2,4})\\s*[|:\\-]").find(c.name)
            m?.groupValues?.get(1)?.uppercase()
        }.groupingBy { it }.eachCount().filter { it.value >= 3 }.toList().sortedByDescending { it.second }.take(10)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 48.dp, vertical = 30.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Txt("Your categories", size = 34, weight = FontWeight.ExtraBold)
            Spacer(Modifier.weight(1f))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("Live TV", type == "live", focusRequester = first) { type = "live" }
                Pill("Films", type == "vod") { type = "vod" }
                Pill("Series", type == "series") { type = "series" }
            }
        }
        Spacer(Modifier.height(10.dp))
        Txt("${all.size - all.count { it.id in hidden }} shown · ${all.count { it.id in hidden }} hidden", size = 17, color = Pal.Muted)
        if (prefixes.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(prefixes, key = { it.first }) { (prefix, count) ->
                    val ids = vm.rawCats(type).filter { it.name.trim().uppercase().startsWith(prefix) }.map { it.id }
                    val allHidden = ids.all { it in hidden }
                    Pill("${if (allHidden) "Show" else "Hide"} all $prefix ($count)") {
                        vm.store.setHiddenMany(type, ids, !allHidden); vm.revision++
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        LazyColumn(Modifier.fillMaxWidth().weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items(all, key = { it.id }) { c ->
                val isHidden = c.id in hidden
                val original = raw[c.id]?.name ?: c.name
                Row(
                    Modifier.fillMaxWidth().height(74.dp).clip(RoundedCornerShape(18.dp)).background(if (isHidden) Color(0x08FFFFFF) else Pal.Card)
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Column(Modifier.weight(1f)) {
                        Txt(c.name, size = 20, weight = FontWeight.ExtraBold, color = if (isHidden) Pal.Muted else Pal.Text)
                        if (original != c.name) Txt("was “$original”", size = 15, color = Pal.Muted)
                    }
                    SmallButton("▲") { vm.move(type, c.id, -1) }
                    SmallButton("▼") { vm.move(type, c.id, 1) }
                    SmallButton(if (isHidden) "Show" else "Hide") { vm.store.setHidden(type, c.id, !isHidden); vm.revision++ }
                    SmallButton("Rename") { renaming = c }
                }
            }
        }
    }

    renaming?.let { c ->
        var text by remember(c.id) { mutableStateOf(c.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Txt("Rename category", size = 22, weight = FontWeight.ExtraBold) },
            text = {
                OutlinedTextField(value = text, onValueChange = { text = it }, singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = Pal.Accent, cursorColor = Pal.Accent))
            },
            confirmButton = {
                TextButton(onClick = { vm.store.rename(type, c.id, text); vm.revision++; renaming = null }) { Txt("Save", size = 18, color = Pal.Accent) }
            },
            dismissButton = {
                TextButton(onClick = { vm.store.rename(type, c.id, null); vm.revision++; renaming = null }) { Txt("Use original", size = 18, color = Pal.Sub) }
            },
            containerColor = Pal.Bg2
        )
    }
}

@Composable
private fun SmallButton(label: String, onClick: () -> Unit) {
    FocusBox(shape = RoundedCornerShape(50), bg = Pal.Card2, onClick = onClick) { f ->
        Txt(label, size = 17, weight = FontWeight.Bold, color = if (f) Pal.Dark else Pal.Text,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp))
    }
}
