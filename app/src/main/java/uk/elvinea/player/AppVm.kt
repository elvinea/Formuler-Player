package uk.elvinea.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext

sealed class Screen {
    data object Loading : Screen()
    data object Login : Screen()
    data object Home : Screen()
    data object Live : Screen()
    data object Films : Screen()
    data object Series : Screen()
    data object Search : Screen()
    data object Settings : Screen()
    data object Categories : Screen()
    data class FilmDetail(val vod: Vod) : Screen()
    data class SeriesDetail(val series: SeriesItem, val resumeEpisode: Int = 0) : Screen()
    data class Player(val item: PlayItem) : Screen()
}

enum class Kind { LIVE, MOVIE, EPISODE }

private class Loaded(
    val liveCats: List<Category>, val vodCats: List<Category>, val seriesCats: List<Category>,
    val live: List<LiveStream>, val vod: List<Vod>, val series: List<SeriesItem>,
)

data class PlayItem(
    val url: String,
    val title: String,
    val subtitle: String,
    val kind: Kind,
    val key: String? = null,
    val image: String? = null,
    val channels: List<LiveStream> = emptyList(),
    val index: Int = 0,
    val seriesId: Int = 0,
    val next: PlayItem? = null,
)

@androidx.annotation.OptIn(UnstableApi::class)
class AppVm(app: Application) : AndroidViewModel(app) {
    val store = Store(app)
    var api: Xtream? = null
        private set

    val stack = mutableStateListOf<Screen>()
    var error by mutableStateOf<String?>(null)
    var loadingText by mutableStateOf("Connecting…")

    var liveCats by mutableStateOf(listOf<Category>())
    var vodCats by mutableStateOf(listOf<Category>())
    var seriesCats by mutableStateOf(listOf<Category>())
    var live by mutableStateOf(listOf<LiveStream>())
    var vod by mutableStateOf(listOf<Vod>())
    var series by mutableStateOf(listOf<SeriesItem>())

    /** Bumped whenever favourites / categories / resume points change, so screens refresh. */
    var revision by mutableStateOf(0)

    val epg = mutableStateMapOf<Int, List<Epg>>()
    private val epgLoading = HashSet<Int>()
    private val epgGate = Semaphore(4)

    val player: ExoPlayer by lazy {
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(USER_AGENT)
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
        ExoPlayer.Builder(app)
            .setMediaSourceFactory(DefaultMediaSourceFactory(app).setDataSourceFactory(http))
            .build()
    }

    init {
        if (store.hasLogin) {
            stack.add(Screen.Loading)
            connect(store.server, store.user, store.pass)
        } else {
            stack.add(Screen.Login)
        }
    }

    fun connect(server: String, user: String, pass: String) {
        viewModelScope.launch {
            error = null
            if (stack.lastOrNull() != Screen.Loading) { stack.clear(); stack.add(Screen.Loading) }
            try {
                val a = Xtream(Xtream.normaliseServer(server), user.trim(), pass.trim())
                loadingText = "Signing in…"
                withContext(Dispatchers.IO) { a.auth() }
                loadingText = "Loading channels, films and series…"
                val loaded = withContext(Dispatchers.IO) {
                    val lc = async { a.categories("get_live_categories") }
                    val vc = async { a.categories("get_vod_categories") }
                    val sc = async { a.categories("get_series_categories") }
                    val ls = async { a.liveStreams() }
                    val vs = async { a.vodStreams() }
                    val ss = async { a.series() }
                    Loaded(lc.await(), vc.await(), sc.await(), ls.await(), vs.await(), ss.await())
                }
                liveCats = loaded.liveCats; vodCats = loaded.vodCats; seriesCats = loaded.seriesCats
                live = loaded.live; vod = loaded.vod; series = loaded.series
                store.server = a.base; store.user = a.user; store.pass = a.pass
                api = a
                stack.clear(); stack.add(Screen.Home)
            } catch (e: Exception) {
                error = e.message ?: "Couldn't connect to the server"
                stack.clear(); stack.add(Screen.Login)
            }
        }
    }

    fun signOut() {
        player.stop()
        store.signOut()
        api = null
        stack.clear(); stack.add(Screen.Login)
    }

    // ---- Navigation
    fun go(s: Screen) { stack.add(s) }
    fun tab(s: Screen) {
        // Tabs replace everything above Home so Back always returns to Home.
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (s != Screen.Home) stack.add(s)
    }
    fun back() { if (stack.size > 1) stack.removeAt(stack.lastIndex) }

    // ---- Categories as you've arranged them
    fun rawCats(type: String) = when (type) { "live" -> liveCats; "vod" -> vodCats; else -> seriesCats }

    fun arranged(type: String, includeHidden: Boolean = false): List<Category> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val raw = rawCats(type)
        val order = store.order(type)
        val names = store.renames(type)
        val hidden = store.hidden(type)
        val pos = order.withIndex().associate { it.value to it.index }
        return raw.sortedWith(compareBy({ pos[it.id] ?: Int.MAX_VALUE }, { raw.indexOf(it) }))
            .filter { includeHidden || it.id !in hidden }
            .map { Category(it.id, names[it.id] ?: it.name) }
    }

    fun move(type: String, id: String, delta: Int) {
        val list = arranged(type, includeHidden = true).map { it.id }.toMutableList()
        val i = list.indexOf(id); val j = i + delta
        if (i < 0 || j < 0 || j >= list.size) return
        list[i] = list[j].also { list[j] = list[i] }
        store.setOrder(type, list); revision++
    }

    fun visibleLive(): List<LiveStream> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val hidden = store.hidden("live")
        return live.filter { it.categoryId !in hidden }
    }
    fun visibleVod(): List<Vod> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val hidden = store.hidden("vod")
        return vod.filter { it.categoryId !in hidden }
    }
    fun visibleSeries(): List<SeriesItem> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val hidden = store.hidden("series")
        return series.filter { it.categoryId !in hidden }
    }

    fun favouriteChannels(): List<LiveStream> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val byId = live.associateBy { it.id }
        return store.favourites().mapNotNull { byId[it] }
    }
    fun recentChannels(): List<LiveStream> {
        @Suppress("UNUSED_VARIABLE") val r = revision
        val byId = live.associateBy { it.id }
        return store.recent().mapNotNull { byId[it] }
    }
    fun toggleFavourite(id: Int) { store.toggleFavourite(id); revision++ }

    // ---- EPG, fetched a few channels at a time as they appear on screen
    fun loadEpg(id: Int) {
        val a = api ?: return
        if (epg.containsKey(id) || !epgLoading.add(id)) return
        viewModelScope.launch(Dispatchers.IO) {
            epgGate.withPermit {
                val l = try { a.shortEpg(id) } catch (e: Exception) { emptyList() }
                withContext(Dispatchers.Main) { epg[id] = l; epgLoading.remove(id) }
            }
        }
    }
    fun nowNext(id: Int): Pair<Epg?, Epg?> {
        val now = System.currentTimeMillis() / 1000
        val l = epg[id] ?: return null to null
        val cur = l.firstOrNull { it.start <= now && it.end > now }
        val nxt = l.firstOrNull { it.start > now }
        return cur to nxt
    }

    // ---- Building things to play
    fun liveItem(channels: List<LiveStream>, index: Int): PlayItem {
        val ch = channels[index]
        return PlayItem(api!!.liveUrl(ch.id, store.hls), ch.name, "", Kind.LIVE,
            image = ch.icon, channels = channels, index = index)
    }

    fun movieItem(v: Vod) = PlayItem(api!!.movieUrl(v), v.name, "Film", Kind.MOVIE,
        key = "movie:${v.id}", image = v.icon)

    fun episodeItem(s: SeriesItem, eps: List<Episode>, index: Int): PlayItem {
        val e = eps[index]
        val next = if (index + 1 < eps.size) episodeItem(s, eps, index + 1) else null
        return PlayItem(api!!.episodeUrl(e), s.name, "S${e.season} E${e.num} · ${e.title}", Kind.EPISODE,
            key = "ep:${e.id}", image = e.image ?: s.cover, seriesId = s.id, next = next)
    }

    override fun onCleared() {
        player.release()
        super.onCleared()
    }
}
