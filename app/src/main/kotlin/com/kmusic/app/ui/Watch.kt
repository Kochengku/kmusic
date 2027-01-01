package com.kmusic.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.util.Log
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.annotation.Keep
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import com.kmusic.app.data.sharp
import coil3.compose.AsyncImage
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.Shape
import androidx.compose.runtime.produceState
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.size
import androidx.compose.ui.unit.width
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Track
import com.kmusic.app.data.Video
import com.kmusic.app.data.VideoAsk
import com.kmusic.app.data.YouTube
import com.kmusic.app.data.attempt
import com.kmusic.app.data.coverOnly
import com.kmusic.app.data.formatDuration
import com.kmusic.app.data.songName
import com.kmusic.app.data.toTrack
import com.kmusic.app.data.userMessage
import com.kmusic.app.player.HOLD
import com.kmusic.app.player.louder
import com.kmusic.app.player.Videos
import com.kmusic.app.player.videoError
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What our own buttons may ask of YouTube's player. */
private class Remote {
    var web: WebView? = null
    /** Whether the page for single videos is loaded; then a new video needs no new page. */
    var page = false
    private fun run(js: String) { web?.evaluateJavascript("if(window.y&&y.playVideo){$js}", null) }
    fun play() = run("y.playVideo()")
    fun pause() = run("y.pauseVideo()")
    fun seek(ms: Int) = run("y.seekTo(${ms / 1000},true)")
    /** Before the player is ready the page keeps the wish for later. */
    fun load(id: String) { web?.evaluateJavascript("if(y&&y.loadVideoById)y.loadVideoById('$id');else v='$id'", null) }
    fun next() = run("y.nextVideo()")
    fun previous() = run("y.previousVideo()")
}

/** The page tells what the player does. The frames can call it too, so it accepts nothing but numbers. */
@Keep
private class Reports(private val view: WebView, private val videos: Videos, private val remote: Remote) {
    @JavascriptInterface fun state(code: Int) { view.post { Log.i("Kmusic", "YouTube player state $code"); videos.onState(code) } }
    @JavascriptInterface fun time(at: Int, length: Int) { view.post { videos.report(at, length) } }
    @JavascriptInterface fun error(code: Int) {
        view.post {
            Log.w("Kmusic", "YouTube player error $code for ${videos.now?.id}")
            if (code == -1) remote.page = false // the player itself could not be fetched
            videos.onError(code)
        }
    }
}

private val Snow = Color(0xFFF6F0F4)
private val MiniSize = 200.dp // YouTube allows no smaller player
private val BarCover = 48.dp
fun miniVideoSpace(covered: Boolean) = (if (covered) BarCover + 20.dp else MiniSize + 16.dp) + 8.dp

/** Glass for a page that has its own light behind it. */
private fun Modifier.frost() = clip(RoundedCornerShape(28.dp))
    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.15f), Color.White.copy(alpha = 0.06f))))
    .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.34f), Color.White.copy(alpha = 0.05f))), RoundedCornerShape(28.dp))

/**
 * YouTube's own embedded player behind the cover of the song. The cover steps aside whenever the song does not move on,
 * so advertisements, questions and faults are seen and can be answered, and whenever the user wants to see the video.
 * The player lies above all pages at one fixed place in the tree, so moving between pages never interrupts it.
 */
@Composable
fun VideoHost(dock: Dp, native: Boolean, liked: Collection<String>, onPlaylist: (Track) -> Unit) {
    val app = LocalContext.current.app
    val videos = app.videos
    val now = videos.now ?: return
    val prefs = app.prefs.collectAsStateWithLifecycle().value ?: return
    BackHandler(videos.open) { videos.open = false }
    if (!prefs.youtubeAgreed) {
        if (videos.open) Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).still().safeDrawingPadding()) {
            ScreenTitle("Lagu populer", videos::close)
            YouTubeConsent()
        } else LaunchedEffect(Unit) { videos.close() }
        return
    }
    val remote = remember { Remote() }
    LaunchedEffect(now.id) {
        // A pasted link brings no title of its own.
        if (now.channel.isEmpty() && !now.playlist && prefs.hasYouTubeKey())
            attempt { app.library.youtube.byId(listOf(now.id)) }.getOrNull()?.firstOrNull()?.let(videos::describe)
    }
    val cover = recordCover(now)
    val covered = videos.covered
    val bars = WindowInsets.systemBars.union(WindowInsets.displayCutout).asPaddingValues()
    val direction = LocalLayoutDirection.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val left = bars.calculateLeftPadding(direction)
        val top = bars.calculateTopPadding()
        val room = maxWidth - left - bars.calculateRightPadding(direction)
        val wide = maxWidth > maxHeight
        val card = minOf(room - 24.dp, 560.dp)
        // Where the cover lies.
        val art = when {
            videos.floating -> DpRect(0.dp, 0.dp, maxWidth, maxHeight)
            !videos.open -> DpRect(DpOffset((maxWidth - card) / 2 + 12.dp, maxHeight - dock - BarCover - 18.dp), DpSize(BarCover, BarCover))
            wide -> minOf(maxHeight - top - bars.calculateBottomPadding() - 24.dp, room * 0.42f).let { DpRect(DpOffset(left + 64.dp, top + 12.dp), DpSize(it, it)) }
            else -> minOf(room - 48.dp, 420.dp, maxOf(maxHeight * 0.46f, MiniSize)).let { DpRect(DpOffset(left + (room - it) / 2, top + 64.dp), DpSize(it, it)) }
        }
        val place = when {
            videos.floating -> art
            // A little smaller than the cover, whose round corners would show it.
            covered && !videos.open -> DpRect(DpOffset(art.left + 4.dp, art.top + 4.dp), DpSize(MiniSize, MiniSize))
            covered -> DpRect(art.left + 12.dp, art.top + 12.dp, art.right - 12.dp, art.bottom - 12.dp)
            !videos.open -> DpRect(DpOffset((maxWidth - card) / 2 + 8.dp, maxHeight - dock - MiniSize - 8.dp), DpSize(MiniSize, MiniSize))
            wide -> {
                val h = minOf(maxHeight - top - bars.calculateBottomPadding() - 16.dp, (room - 144.dp) * 9f / 16f).coerceAtLeast(MiniSize)
                DpRect(DpOffset(left + 64.dp, top + 8.dp), DpSize(h * 16f / 9f, h))
            }
            else -> {
                // In the middle of the cover's place, so nothing below it moves when the cover steps aside.
                val w = room - 24.dp
                val h = (w * 9f / 16f).coerceIn(MiniSize, maxOf(art.height, MiniSize))
                DpRect(DpOffset(left + 12.dp, art.top + (art.height - h) / 2), DpSize(w, h))
            }
        }
        if (videos.floating) Box(Modifier.fillMaxSize().background(Color.Black))
        AnimatedVisibility(videos.open && !videos.floating, enter = fadeIn(tween(180)) + scaleIn(tween(220), 0.96f), exit = fadeOut(tween(160))) {
            WatchPage(now, cover, videos, remote, if (wide && !covered) place else art, wide, "YOUTUBE:${now.id}" in liked, onPlaylist)
        }
        if (!videos.open && !videos.floating) Modifier.offset((maxWidth - card) / 2, (if (covered) art.top - 10.dp else place.top - 8.dp)).width(card).let {
            if (covered) MiniBar(now, videos, remote, it) else MiniVideo(now, videos, remote, it)
        }
        val small = covered && !videos.open && !videos.floating
        // The page inside keeps the size YouTube asks for; only its picture shrinks with the bar.
        Player(videos, remote, native, Modifier.offset(place.left, place.top).size(place.width, place.height).graphicsLayer {
            transformOrigin = TransformOrigin(0f, 0f)
            if (small) { scaleX = (BarCover - 8.dp) / MiniSize; scaleY = scaleX }
        })
        AnimatedVisibility(covered, Modifier.offset(art.left, art.top).size(art.width, art.height), enter = fadeIn(tween(220)), exit = fadeOut(tween(160))) {
            val shape = RoundedCornerShape(if (videos.floating) 0.dp else if (small) 12.dp else 28.dp)
            CoverArt(
                now, cover, Modifier.fillMaxSize().shadow(if (small || videos.floating) 0.dp else 28.dp, shape)
                    .then(if (small) Modifier.clickable(onClickLabel = "Buka pemutar") { videos.open = true } else Modifier.still()), shape,
            )
        }
    }
}

/** Touches stop here instead of reaching the page below. */
private fun Modifier.still() = pointerInput(Unit) { detectTapGestures { } }

@Composable
private fun Play(videos: Videos, remote: Remote, size: Dp) =
    PlayButton(videos.playing, size, buffering = videos.loading) { if (videos.playing) remote.pause() else if (videos.error != 0) videos.retry() else remote.play() }

/** The cover of the record; until it is found, or when there is none, the picture of the video cut to a square. */
@Composable
private fun recordCover(now: Video): String {
    val library = LocalContext.current.app.library
    return produceState("", now.id, now.title) {
        value = ""
        if (!now.playlist && now.channel.isNotEmpty()) value = attempt { library.release(now.toTrack()) }.getOrNull()?.cover.orEmpty()
    }.value
}

@Composable
private fun CoverArt(now: Video, record: String, modifier: Modifier, shape: Shape) = Box(modifier.clip(shape)) {
    Cover(now.artwork, now.id, Modifier.fillMaxSize(), shape)
    // Both are larger pictures of the same song; whichever does not exist stays invisible.
    for (url in listOf(sharp(now.artwork), record)) if (url.isNotEmpty() && url != now.artwork)
        AsyncImage(picture(url), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
}

@Composable
private fun MiniBar(now: Video, videos: Videos, remote: Remote, modifier: Modifier) = Row(
    modifier.height(BarCover + 20.dp).glass(DockShape).clickable(onClickLabel = "Buka pemutar") { videos.open = true }.padding(start = BarCover + 24.dp, end = 4.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 8.dp)) {
        Text(now.title, Modifier.basicMarquee(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
        Text(now.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
    Play(videos, remote, 44.dp)
    Tap(R.drawable.ic_skip_next_fill, "Berikutnya", enabled = now.playlist || videos.hasNext) { videos.step(remote, true) }
    Tap(R.drawable.ic_close, "Tutup pemutar", size = 20.dp, onClick = videos::close)
}

private fun Videos.step(remote: Remote, forward: Boolean) =
    if (now?.playlist == true) { if (forward) remote.next() else remote.previous() } else if (forward) next() else previous()

@Composable
private fun MiniVideo(now: Video, videos: Videos, remote: Remote, modifier: Modifier) = Row(
    modifier.height(MiniSize + 16.dp).glass(DockShape).clickable(onClickLabel = "Buka pemutar") { videos.open = true }.padding(start = MiniSize + 16.dp),
) {
    Column(Modifier.fillMaxHeight().padding(vertical = 4.dp), verticalArrangement = Arrangement.SpaceBetween) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Spacer(Modifier.weight(1f))
            Tap(R.drawable.ic_close, "Tutup pemutar", size = 20.dp, onClick = videos::close)
        }
        Column(Modifier.padding(end = 12.dp)) {
            Text(now.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(now.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Play(videos, remote, 52.dp)
            Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 28.dp, enabled = now.playlist || videos.hasNext) { videos.step(remote, true) }
        }
    }
}

@Composable
private fun WatchPage(
    now: Video, cover: String, videos: Videos, remote: Remote, place: DpRect, wide: Boolean, liked: Boolean, onPlaylist: (Track) -> Unit,
) = KmusicTheme(dark = true) {
    Box(Modifier.fillMaxSize().background(Ink).still()) {
        Aurora(coverColor(cover.ifEmpty { now.artwork }).family(), Ink, Modifier.fillMaxSize(), 0.95f, videos.playing)
        CompositionLocalProvider(LocalContentColor provides Snow) {
            val lyrics = @Composable {
                LyricsCard(now.toTrack(), { videos.position }, videos.playing, { ms -> videos.at(ms.toInt()); remote.seek(ms.toInt()) }, Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp).frost())
            }
            if (wide && videos.covered) Row(Modifier.fillMaxSize().safeDrawingPadding()) {
                Tap(R.drawable.ic_keyboard_arrow_down, "Kecilkan pemutar") { videos.open = false }
                Spacer(Modifier.width(place.width + 28.dp))
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), contentPadding = PaddingValues(vertical = 12.dp)) {
                    item(key = "now") { NowPane(now, videos, remote, liked, onPlaylist) }
                    if (!now.playlist) item(key = "lyrics") { lyrics() }
                }
            } else if (wide) Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
                Tap(R.drawable.ic_keyboard_arrow_down, "Kecilkan pemutar") { videos.open = false }
                Spacer(Modifier.width(place.width + 32.dp))
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Tap(R.drawable.ic_skip_previous_fill, "Sebelumnya", size = 30.dp) { videos.step(remote, false) }
                    Play(videos, remote, 56.dp)
                    Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 30.dp, enabled = now.playlist || videos.hasNext) { videos.step(remote, true) }
                }
            } else Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tap(R.drawable.ic_keyboard_arrow_down, "Kecilkan pemutar") { videos.open = false }
                    Text("Sedang diputar", Modifier.weight(1f), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleSmall)
                    Spacer(Modifier.width(48.dp))
                }
                Spacer(Modifier.height(place.height + 28.dp))
                LazyColumn(Modifier.fillMaxWidth().weight(1f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "now") { NowPane(now, videos, remote, liked, onPlaylist) }
                    if (!now.playlist) item(key = "lyrics") { lyrics() }
                    if (videos.queue.size > 1) item(key = "next") { SectionTitle("Daftar putar", "Lanjut sendiri setelah lagu selesai") }
                    if (videos.queue.size > 1) itemsIndexed(videos.queue, { i, v -> "$i${v.id}" }) { i, v -> VideoRow(v, i == videos.index, videos.playing) { videos.to(i) } }
                    item(key = "note") {
                        Text(
                            "Saat kamu keluar dari Kmusic, lagu ini lanjut di jendela kecil. Saat layar mati ia berhenti, karena sumbernya melarang pemutaran yang tidak terlihat. Lagu dari sumber lain tetap berbunyi.",
                            Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = Quiet,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NowPane(now: Video, videos: Videos, remote: Remote, liked: Boolean, onPlaylist: (Track) -> Unit) {
    val app = LocalContext.current.app
    val actions = LocalActions.current
    val browser = LocalUriHandler.current
    val prefs = app.prefs.collectAsStateWithLifecycle().value
    var drag by remember { mutableFloatStateOf(-1f) }
    var looking by remember(now.id) { mutableStateOf(false) }
    fun leave(route: String) { videos.open = false; actions.go(route) }
    Column(Modifier.padding(horizontal = 12.dp).fillMaxWidth().frost().padding(horizontal = 16.dp, vertical = 16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AnimatedContent(now, Modifier.weight(1f), label = "title", transitionSpec = { (slideInVertically { it / 3 } + fadeIn()) togetherWith fadeOut(tween(90)) }) { v ->
                Column(Modifier.fillMaxWidth()) {
                    Text(v.title, Modifier.basicMarquee(), style = MaterialTheme.typography.titleLarge, maxLines = 1)
                    Text(v.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.bodyMedium, color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            if (!now.playlist) Heart(liked, Snow) { app.scope.launch { app.library.toggleLike(now.toTrack(), liked) } }
        }
        val length = videos.durationMs.coerceAtLeast(1)
        WaveSlider(
            if (drag >= 0) drag else (videos.positionMs.toFloat() / length).coerceIn(0f, 1f), videos.playing && drag < 0, { drag = it },
            { videos.at((drag * length).toInt()); remote.seek(videos.positionMs); drag = -1f }, Modifier.fillMaxWidth(),
        )
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
            val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
            Text(formatDuration(if (drag >= 0) (drag * length).toLong() else videos.positionMs.toLong()), style = style, color = Quiet)
            Text(formatDuration(videos.durationMs.toLong()), style = style, color = Quiet)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Tap(R.drawable.ic_shuffle, "Acak daftar", Quiet, enabled = videos.queue.size > 2) { videos.shuffle(); app.messages.tryEmit("Lagu berikutnya diacak") }
            Tap(R.drawable.ic_skip_previous_fill, "Sebelumnya", size = 36.dp, enabled = now.playlist || videos.index > 0) { videos.step(remote, false) }
            Play(videos, remote, 72.dp)
            Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 36.dp, enabled = now.playlist || videos.hasNext) { videos.step(remote, true) }
            RepeatButton(videos.repeat, videos::cycleRepeat)
        }
        if (videos.error != 0) {
            Text(videoError(videos.error), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.titleSmall)
            if (videos.error == 101 || videos.error == 150) Text(
                "Coba versi lain, atau buka di sumbernya lewat ikon di bawah.",
                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = Quiet,
            )
            Row {
                TextButton({ app.ask.value = songName(now.title); leave("search") }) { Text("Cari versi lain") }
                TextButton(videos::retry) { Text("Coba lagi") }
            }
        }
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            SleepButton()
            if (!now.playlist) {
                Tap(R.drawable.ic_playlist_add, "Tambah ke playlist") { onPlaylist(now.toTrack()) }
                Tap(R.drawable.ic_photo_camera, "Pakai di Studio") { app.forStudio.value = now.toTrack(); leave("studio") }
            }
            Tap(R.drawable.ic_open_in_new, "Buka di sumbernya") { browser.openUri("https://www.youtube.com/" + if (now.playlist) "playlist?list=${now.id}" else "watch?v=${now.id}") }
        }
        TextButton({ videos.bare = !videos.bare }) { Text(if (videos.bare) "Tampilkan sampul" else "Lihat videonya") }
        // Official recordings have no spoken intro, so their lyrics fit better.
        if (!now.coverOnly && !now.playlist && now.channel.isNotEmpty() && prefs?.hasYouTubeKey() == true) TextButton(
            {
                looking = true
                app.scope.launch {
                    val name = songName(now.title)
                    val found = attempt { app.library.youtube.load(VideoAsk.Search(name), "").videos }
                    val same = found.getOrNull()?.firstOrNull { it.coverOnly && name.contains(songName(it.title), ignoreCase = true) }
                    if (videos.now?.id == now.id) {
                        if (same != null) videos.swap(same)
                        else app.messages.tryEmit(found.exceptionOrNull()?.userMessage() ?: "Versi audio resmi lagu ini tidak ditemukan")
                    }
                    looking = false
                }
            }, enabled = !looking,
        ) { Text(if (looking) "Mencari versi audio resmi" else "Ganti ke versi audio resmi") }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Player(videos: Videos, remote: Remote, native: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val link = LocalActions.current.link
    var full by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    val web = remember {
        WebView(context).apply {
            // Without a fixed size WebView tells the page that its height is 0, and the player stays invisible.
            layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
            settings.javaScriptEnabled = true
            settings.domStorageEnabled = true
            settings.mediaPlaybackRequiresUserGesture = false // the tap on the video in our list was the gesture
            settings.allowFileAccess = false
            // YouTube recognises a returning player by its cookies; without them it takes every start for a robot.
            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
            addJavascriptInterface(Reports(this, videos, remote), "kmusic")
            setBackgroundColor(android.graphics.Color.BLACK)
            webChromeClient = object : WebChromeClient() {
                // YouTube's fullscreen button works only when the app offers a place for the video.
                override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                    val root = activity?.window?.decorView as? FrameLayout ?: return callback.onCustomViewHidden()
                    root.addView(view, ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    full = view to callback
                }

                override fun onHideCustomView() {
                    full?.first?.let { (it.parent as? ViewGroup)?.removeView(it) }
                    full = null
                }
            }
            webViewClient = object : WebViewClient() {
                // Without this, Android closes all of Kmusic, music included, when it reclaims the web page's memory.
                override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                    videos.close()
                    return true
                }

                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                    if (!request.isForMainFrame) return false
                    // Links out of the player open in the browser or the YouTube app.
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, request.url)) }
                    return true
                }
            }
            remote.web = this
        }
    }
    LaunchedEffect(videos.turn) {
        link.pause() // our own music and a video never sound together
        val video = videos.now ?: return@LaunchedEffect
        if (remote.page && !video.playlist) return@LaunchedEffect remote.load(video.id)
        val origin = "https://${context.packageName}"
        Log.i("Kmusic", "YouTube page")
        web.loadDataWithBaseURL(origin, page(video, origin), "text/html", "utf-8", null)
        remote.page = !video.playlist
    }
    LaunchedEffect(videos.wish) {
        val ms = videos.wish ?: return@LaunchedEffect
        if (ms == HOLD) remote.pause() else { videos.at(ms); remote.seek(ms); remote.play() }
        videos.wish = null
    }
    LaunchedEffect(Unit) { context.app.sleep.collect { remote.pause() } }
    // The web page plays in a session we cannot see, so the phone's whole sound is lifted, only while a song plays.
    val prefs by context.app.prefs.collectAsStateWithLifecycle()
    val lift = prefs?.louder == true && videos.playing
    DisposableEffect(lift) {
        val effect = if (lift) louder(0) else null
        onDispose { effect?.release() }
    }
    // Our own music starting again, for example from the notification, ends the video.
    val ours by rememberUpdatedState(native)
    LaunchedEffect(Unit) { snapshotFlow { ours }.drop(1).collect { if (it) videos.close() } }
    BackHandler(full != null) { full?.second?.onCustomViewHidden() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { remote.pause(); web.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { web.onResume() }
    // Closing the app ends the video; turning the phone or changing the theme does not.
    DisposableEffect(Unit) { onDispose { if (activity?.isFinishing == true) videos.close() } }
    AndroidView({ web }, modifier, onRelease = { view ->
        full?.first?.let { (it.parent as? ViewGroup)?.removeView(it) }
        remote.web = null
        view.destroy()
    })
}

private fun page(video: Video, origin: String) = """
<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000}</style><div id="p"></div>
<script>var y,v;function onYouTubeIframeAPIReady(){y=new YT.Player('p',{${if (video.playlist) "" else "videoId:'${video.id}',"}
playerVars:{playsinline:1,autoplay:1,rel:0,origin:'$origin'${if (video.playlist) ",listType:'playlist',list:'${video.id}'" else ""}},
events:{onReady:function(e){e.target.unMute();e.target.setVolume(100);if(v)e.target.loadVideoById(v);else e.target.playVideo()},onStateChange:function(e){kmusic.state(e.data);tell()},onError:function(e){kmusic.error(e.data)}}})}
function tell(){if(y&&y.getDuration)kmusic.time(Math.round(y.getCurrentTime()*1000),Math.round(y.getDuration()*1000))}
setInterval(tell,500)</script>
<script src="https://www.youtube.com/iframe_api" onerror="kmusic.error(-1)"></script>
""".trimIndent()
