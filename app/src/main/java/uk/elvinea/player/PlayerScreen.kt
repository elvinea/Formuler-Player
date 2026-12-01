package uk.elvinea.player

import android.view.KeyEvent as AKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

@androidx.annotation.OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: ExoPlayer, modifier: Modifier = Modifier) {
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                useController = false
                resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                setShutterBackgroundColor(android.graphics.Color.BLACK)
                isFocusable = false
                this.player = player
            }
        },
        update = { it.player = player },
        modifier = modifier
    )
}

@Composable
fun PlayerScreen(vm: AppVm, start: PlayItem) {
    val player = vm.player
    var item by remember { mutableStateOf(start) }
    var showUi by remember { mutableStateOf(true) }
    var lastInput by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var pos by remember { mutableLongStateOf(0L) }
    var dur by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(true) }
    var buffering by remember { mutableStateOf(true) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var toast by remember { mutableStateOf<String?>(null) }
    val rootFocus = remember { FocusRequester() }
    val playFocus = remember { FocusRequester() }
    val isLive = item.kind == Kind.LIVE

    fun save() {
        val key = item.key ?: return
        val d = player.duration
        if (d > 0) {
            vm.store.saveResume(key, player.currentPosition, d, item.title, item.subtitle, item.image, item.seriesId)
            vm.revision++
        }
    }
    fun touch() { lastInput = System.currentTimeMillis() }
    fun seekBy(ms: Long) {
        if (isLive) return
        val d = player.duration
        val target = (player.currentPosition + ms).coerceAtLeast(0)
        player.seekTo(if (d > 0) target.coerceAtMost(d - 1000) else target)
        toast = if (ms > 0) "+${ms / 1000} s" else "−${-ms / 1000} s"
        touch()
    }
    fun changeChannel(delta: Int) {
        if (!isLive || item.channels.isEmpty()) return
        val n = item.channels.size
        val i = ((item.index + delta) % n + n) % n
        item = vm.liveItem(item.channels, i)
        showUi = true; touch()
    }
    fun playNext() {
        val nx = item.next ?: return
        save(); item = nx; showUi = true; touch()
    }

    // Load whatever we're meant to be playing.
    LaunchedEffect(item.url) {
        errorText = null; buffering = true
        player.setMediaItem(MediaItem.fromUri(item.url))
        player.prepare()
        val resumeAt = item.key?.let { vm.store.resumePos(it) } ?: 0L
        if (resumeAt > 0) player.seekTo(resumeAt)
        player.playWhenReady = true
        if (isLive) {
            vm.store.addRecent(item.channels[item.index].id)
            vm.loadEpg(item.channels[item.index].id)
        }
    }

    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                if (state == Player.STATE_ENDED && item.kind == Kind.EPISODE) playNext()
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { playing = isPlaying }
            override fun onPlayerError(error: PlaybackException) {
                errorText = "Can't play this right now (${error.errorCodeName}). " +
                    if (isLive) "Try switching stream type in Settings." else ""
            }
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            save()
            player.stop()
            vm.revision++
        }
    }

    // Clock for the progress bar, auto-hide and saving the resume point.
    LaunchedEffect(Unit) {
        var tick = 0
        while (true) {
            pos = player.currentPosition
            dur = player.duration.coerceAtLeast(0)
            if (showUi && System.currentTimeMillis() - lastInput > 5000) showUi = false
            if (++tick % 20 == 0 && !isLive && playing) save()
            delay(500)
        }
    }
    LaunchedEffect(toast) { if (toast != null) { delay(1200); toast = null } }

    LaunchedEffect(showUi) {
        delay(60)
        try { if (showUi) playFocus.requestFocus() else rootFocus.requestFocus() } catch (_: Exception) { }
    }

    BackHandler {
        if (showUi) showUi = false else vm.back()
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                if (showUi) { touch(); return@onKeyEvent false }
                when (e.nativeKeyEvent.keyCode) {
                    AKeyEvent.KEYCODE_DPAD_LEFT, AKeyEvent.KEYCODE_MEDIA_REWIND -> { seekBy(-10_000); true }
                    AKeyEvent.KEYCODE_DPAD_RIGHT, AKeyEvent.KEYCODE_MEDIA_FAST_FORWARD -> { seekBy(30_000); true }
                    AKeyEvent.KEYCODE_DPAD_UP, AKeyEvent.KEYCODE_CHANNEL_UP -> { if (isLive) changeChannel(-1) else showUi = true; true }
                    AKeyEvent.KEYCODE_DPAD_DOWN, AKeyEvent.KEYCODE_CHANNEL_DOWN -> { if (isLive) changeChannel(1) else showUi = true; true }
                    AKeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> { player.playWhenReady = !player.playWhenReady; true }
                    AKeyEvent.KEYCODE_DPAD_CENTER, AKeyEvent.KEYCODE_ENTER, AKeyEvent.KEYCODE_MENU, AKeyEvent.KEYCODE_INFO -> { showUi = true; touch(); true }
                    else -> false
                }
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onTap = { showUi = !showUi; touch() },
                    onDoubleTap = { o -> if (o.x < size.width / 2) seekBy(-10_000) else seekBy(30_000) }
                )
            }
    ) {
        VideoSurface(player, Modifier.fillMaxSize())

        if (buffering && errorText == null) {
            Txt("Loading…", size = 22, color = Pal.Sub, modifier = Modifier.align(Alignment.Center))
        }
        errorText?.let {
            Txt(it, size = 20, color = Pal.Text, maxLines = 3,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(16.dp))
                    .background(Color(0xE6141A26)).padding(24.dp))
        }
        toast?.let {
            Txt(it, size = 26, weight = FontWeight.ExtraBold,
                modifier = Modifier.align(Alignment.Center).clip(RoundedCornerShape(50))
                    .background(Color(0xCC141A26)).padding(horizontal = 26.dp, vertical = 12.dp))
        }

        if (showUi) {
            // Top: what's playing
            Box(Modifier.fillMaxWidth().height(130.dp).background(Color(0x99000000)).align(Alignment.TopStart))
            Row(Modifier.fillMaxWidth().padding(horizontal = 48.dp, vertical = 30.dp).align(Alignment.TopStart),
                verticalAlignment = Alignment.Top) {
                Column(Modifier.weight(1f)) {
                    if (isLive) {
                        val ch = item.channels[item.index]
                        val (now, next) = vm.nowNext(ch.id)
                        Txt("${if (ch.num > 0) "${ch.num}  " else ""}${ch.name}", size = 32, weight = FontWeight.ExtraBold)
                        Txt(listOfNotNull(now?.let { "Now: ${it.title}" }, next?.let { "Next: ${it.title} ${hhmm(it.start)}" }).joinToString("   ·   "),
                            size = 19, color = Pal.Sub)
                    } else {
                        Txt(item.title, size = 32, weight = FontWeight.ExtraBold)
                        if (item.subtitle.isNotBlank()) Txt(item.subtitle, size = 19, color = Pal.Sub)
                    }
                }
                if (!isLive && dur > 0) {
                    val endAt = System.currentTimeMillis() + (dur - pos)
                    Txt("Ends ${java.text.SimpleDateFormat("HH:mm", java.util.Locale.UK).format(java.util.Date(endAt))}", size = 19, color = Pal.Sub)
                }
            }

            // Bottom: progress and buttons
            Box(Modifier.fillMaxWidth().height(200.dp).background(Color(0xB3000000)).align(Alignment.BottomStart))
            Column(Modifier.fillMaxWidth().align(Alignment.BottomStart).padding(horizontal = 48.dp, vertical = 34.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp)) {
                if (!isLive) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Txt(clockTime(pos), size = 19, color = Pal.Sub, modifier = Modifier.width(90.dp))
                        ProgressBar(if (dur > 0) pos.toFloat() / dur else 0f, Modifier.weight(1f), height = 8)
                        Txt(clockTime(dur), size = 19, color = Pal.Sub, modifier = Modifier.width(90.dp).padding(start = 16.dp))
                    }
                } else {
                    Txt("▲ ▼  change channel     OK  show this bar     Back  close", size = 17, color = Pal.Muted)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FocusBox(modifier = Modifier.size(62.dp), shape = CircleShape, bg = Pal.Text, focusBg = Pal.Accent,
                        focusRequester = playFocus, onClick = { player.playWhenReady = !player.playWhenReady; touch() }) {
                        Txt(if (playing) "❚❚" else "▶", size = 22, weight = FontWeight.ExtraBold, color = Pal.Dark,
                            modifier = Modifier.align(Alignment.Center))
                    }
                    if (isLive) {
                        PlayerButton("Channel ▲") { changeChannel(-1) }
                        PlayerButton("Channel ▼") { changeChannel(1) }
                        PlayerButton(if (vm.store.favourites().contains(item.channels[item.index].id)) "♥ Favourite" else "♡ Favourite") {
                            vm.toggleFavourite(item.channels[item.index].id); touch()
                        }
                    } else {
                        PlayerButton("−10 s") { seekBy(-10_000) }
                        PlayerButton("+30 s") { seekBy(30_000) }
                    }
                    Spacer(Modifier.weight(1f))
                    PlayerButton("Audio") { toast = cycleTrack(player, C.TRACK_TYPE_AUDIO); touch() }
                    PlayerButton("Subtitles") { toast = cycleTrack(player, C.TRACK_TYPE_TEXT); touch() }
                    if (item.next != null) PlayerButton("Next episode ▸", accent = true) { playNext() }
                }
            }
        }
    }
}

@Composable
private fun PlayerButton(label: String, accent: Boolean = false, onClick: () -> Unit) {
    FocusBox(shape = RoundedCornerShape(50), bg = if (accent) Pal.AccentBg else Color(0x24FFFFFF), onClick = onClick) { f ->
        Txt(label, size = 19, weight = FontWeight.Bold,
            color = if (f) Pal.Dark else if (accent) Pal.Accent else Pal.Text,
            modifier = Modifier.padding(horizontal = 22.dp, vertical = 16.dp))
    }
}

/** Step to the next audio or subtitle track. Subtitles cycle through "off" as well. */
private fun cycleTrack(player: ExoPlayer, type: Int): String {
    val groups = player.currentTracks.groups.filter { it.type == type && it.isSupported }
    val label = if (type == C.TRACK_TYPE_AUDIO) "Audio" else "Subtitles"
    if (groups.isEmpty()) return "No ${label.lowercase()} options"
    val current = groups.indexOfFirst { it.isSelected }
    val params = player.trackSelectionParameters.buildUpon()
    if (type == C.TRACK_TYPE_TEXT && current == groups.lastIndex) {
        player.trackSelectionParameters = params.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true).build()
        return "Subtitles off"
    }
    val next = groups[(current + 1) % groups.size]
    player.trackSelectionParameters = params
        .setTrackTypeDisabled(type, false)
        .setOverrideForType(TrackSelectionOverride(next.mediaTrackGroup, 0))
        .build()
    val fmt = next.getTrackFormat(0)
    val name = fmt.label ?: fmt.language?.let { java.util.Locale(it).displayLanguage } ?: "Track ${(current + 1) % groups.size + 1}"
    return "$label: $name"
}
