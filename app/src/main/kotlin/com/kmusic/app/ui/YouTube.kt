package com.kmusic.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.view.View
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import androidx.annotation.Keep
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.SolidColor
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.kmusic.app.BuildConfig
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Settings
import com.kmusic.app.data.Video
import com.kmusic.app.data.VideoAsk
import com.kmusic.app.data.YouTube
import com.kmusic.app.data.attempt
import com.kmusic.app.data.enc
import com.kmusic.app.data.formatDuration
import com.kmusic.app.data.userMessage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Feed(
    val ask: VideoAsk? = null, val videos: List<Video> = emptyList(), val next: String = "", val loading: Boolean = false, val error: String? = null,
)

/** One list of videos: a search or a chart. More pages load only on request, because each search page counts against the daily quota. */
class VideoFeed(private val scope: CoroutineScope, private val youtube: YouTube) {
    val state = MutableStateFlow(Feed())
    private var job: Job? = null

    fun load(ask: VideoAsk) {
        if (state.value.ask == ask && state.value.error == null) return
        state.value = Feed(ask, loading = true)
        fetch(ask, "")
    }

    fun more() {
        val now = state.value
        if (now.ask == null || now.loading || now.next.isEmpty()) return
        state.value = now.copy(loading = true, error = null)
        fetch(now.ask, now.next)
    }

    fun clear() { job?.cancel(); state.value = Feed() }

    private fun fetch(ask: VideoAsk, page: String) {
        job?.cancel()
        job = scope.launch {
            val result = attempt { youtube.load(ask, page) }
            state.update { old ->
                result.fold(
                    { old.copy(videos = (old.videos + it.videos).distinctBy { v -> v.id }, next = it.next, loading = false) },
                    { old.copy(loading = false, error = it.userMessage()) },
                )
            }
        }
    }
}

fun Prefs.hasYouTubeKey() = youtubeKey.isNotEmpty() || BuildConfig.YOUTUBE_KEY.isNotEmpty()

/** Opens a video; the rest of its list plays after it. */
@Composable
fun rememberWatch(): (List<Video>, Video) -> Unit {
    val app = LocalContext.current.app
    val actions = LocalActions.current
    return remember(actions) { { list, video -> app.videos = list; actions.go(watchRoute(video)) } }
}

private fun watchRoute(v: Video) = "watch?id=${v.id}&list=${v.playlist}&title=${Uri.encode(v.title)}"

@Composable
fun YouTubeMark(modifier: Modifier = Modifier) = Image(painterResource(R.drawable.youtube), "YouTube", modifier.size(28.55.dp, 20.dp))

/** The same words everywhere: what is agreed to, before anything is sent to YouTube. */
@Composable
fun YouTubeConsent() {
    val app = LocalContext.current.app
    val browser = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        YouTubeMark()
        Text("Video musik dari YouTube", style = MaterialTheme.typography.titleLarge)
        Text(
            "Kmusic memakai YouTube API Services. Video diputar di pemutar resmi YouTube, lengkap dengan iklannya, dan berhenti saat kamu keluar dari Kmusic. " +
                "Dengan melanjutkan, kamu menyetujui Ketentuan Layanan YouTube serta kebijakan privasi Kmusic dan Google.",
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button({ app.scope.launch { app.settings.set(Settings.YOUTUBE_AGREED, true) } }) { Text("Setuju dan lanjutkan") }
        Column {
            val actions = LocalActions.current
            TextButton({ browser.openUri("https://www.youtube.com/t/terms") }) { Text("Ketentuan Layanan YouTube") }
            TextButton({ browser.openUri("https://policies.google.com/privacy") }) { Text("Kebijakan Privasi Google") }
            TextButton({ actions.go("page?name=privacy") }) { Text("Kebijakan privasi Kmusic") }
        }
    }
}

/** YouTube pictures stay in memory only; its rules limit how long they may be stored. */
@Composable
fun Thumbnail(video: Video, modifier: Modifier = Modifier) = AsyncImage(
    ImageRequest.Builder(LocalContext.current).data(video.artwork).diskCachePolicy(CachePolicy.DISABLED).build(), null,
    modifier.clip(CoverShape).background(MaterialTheme.colorScheme.surfaceContainerHighest), contentScale = ContentScale.Crop,
)

@Composable
fun VideoCard(video: Video, modifier: Modifier = Modifier, large: Boolean = false, rank: Int? = null, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Column(modifier.press(source).clip(CardShape).clickable(source, LocalIndication.current, onClickLabel = "Putar di pemutar YouTube", onClick = onClick).padding(4.dp)) {
        Thumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9))
        Row(Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp)) {
            if (rank != null) Text("$rank", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Column {
                Text(video.title, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = 2, minLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                Text(video.channel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun VideoRow(video: Video, current: Boolean = false, playing: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().press(source, 0.97f).clickable(source, LocalIndication.current, onClickLabel = "Putar di pemutar YouTube", onClick = onClick)
            .heightIn(min = 80.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Thumbnail(video, Modifier.size(120.dp, 68.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.title, color = if (current) colors.primary else colors.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.channel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kind = if (video.playlist) "Playlist" else if (video.durationMs > 0) formatDuration(video.durationMs) else "Langsung"
            Text("$kind · YouTube", style = MaterialTheme.typography.labelSmall, color = colors.outline)
        }
        if (current) Equalizer(playing, Modifier.padding(start = 12.dp))
    }
}

/** Shows a feed inside any list, under its own YouTube logo. */
fun LazyListScope.videos(feed: Feed, source: VideoFeed, query: String? = null, limit: Int = Int.MAX_VALUE) {
    items(feed.videos.take(limit), { "yt" + it.id }) { v ->
        val watch = rememberWatch()
        VideoRow(v) { watch(feed.videos, v) }
    }
    if (feed.loading) item(key = "yt-loading") { LoadingRows(3) }
    if (feed.error != null) item(key = "yt-error") {
        val browser = LocalUriHandler.current
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(feed.error, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error)
            Row {
                TextButton({ if (feed.videos.isEmpty()) feed.ask?.let(source::load) else source.more() }) { Text("Coba lagi YouTube") }
                if (query != null) TextButton({ browser.openUri("https://www.youtube.com/results?search_query=${enc(query)}") }) { Text("Cari di YouTube") }
            }
        }
    }
    if (!feed.loading && feed.error == null && feed.ask != null && feed.videos.isEmpty()) item(key = "yt-none") {
        Text("YouTube tidak punya hasil untuk ini", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!feed.loading && feed.next.isNotEmpty() && limit == Int.MAX_VALUE && feed.error == null) item(key = "yt-more") {
        TextButton(source::more, Modifier.padding(horizontal = 12.dp)) { Text("Muat lagi dari YouTube") }
    }
}

@Composable
fun YouTubeKeyHint() = Notice(
    R.drawable.ic_search, "Pencarian YouTube belum aktif",
    "Versi Kmusic ini dibuat tanpa kunci YouTube. Kamu tetap bisa menempel tautan YouTube di kolom cari.",
)

private enum class Topic(val label: String, val ask: VideoAsk) {
    ID("Trending Indonesia", VideoAsk.Trending("ID")), KR("Trending Korea", VideoAsk.Trending("KR")), US("Trending Amerika", VideoAsk.Trending("US")),
    POP_ID("Pop Indonesia", VideoAsk.Search("lagu pop indonesia terbaru")), DANGDUT("Dangdut", VideoAsk.Search("dangdut koplo terbaru")),
    KPOP("K-pop", VideoAsk.Search("kpop official mv")), WEST("Lagu Barat", VideoAsk.Search("pop hits official music video")),
    VIRAL("Viral", VideoAsk.Search("lagu viral")), LISTS("Playlist", VideoAsk.Search("playlist lagu indonesia", playlists = true)),
}

class YouTubeVm(youtube: YouTube) : ViewModel() {
    val feed = VideoFeed(viewModelScope, youtube)
}

/** Trending music and discovery. */
@Composable
fun YouTubeScreen(onBack: () -> Unit) {
    val app = LocalContext.current.app
    val prefs = app.prefs.collectAsStateWithLifecycle().value ?: return
    val vm = viewModel { YouTubeVm(app.library.youtube) }
    val feed by vm.feed.state.collectAsStateWithLifecycle()
    var topic by rememberSaveable { mutableStateOf(Topic.ID) }
    val ready = prefs.youtubeAgreed && prefs.hasYouTubeKey()
    LaunchedEffect(topic, ready) { if (ready) vm.feed.load(topic.ask) }
    LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), contentPadding = screenPadding()) {
        item(key = "head") { ScreenTitle("Musik di YouTube", onBack) { YouTubeMark(Modifier.padding(end = 12.dp)) } }
        if (!prefs.youtubeAgreed) item { YouTubeConsent() }
        else if (!prefs.hasYouTubeKey()) item { YouTubeKeyHint() }
        else {
            item(key = "topics") {
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(Topic.entries) { FilterChip(topic == it, { topic = it }, { Text(it.label) }) }
                }
            }
            videos(feed, vm.feed)
        }
    }
}

/** Codes of YouTube's player: 2 and 5 are faults, 100 is gone, 101 and 150 are refused outside YouTube (by the owner, or because YouTube wants a sign-in), 153 means it does not know the app. */
private fun playerError(code: Int) = when (code) {
    100 -> "Video ini sudah dihapus atau dibuat privat"
    101, 150 -> "YouTube menolak memutar video ini di luar aplikasinya"
    else -> "YouTube gagal memutar video ini (kode $code)"
}

private const val ENDED = 0
private const val PLAYING = 1

/**
 * YouTube's own embedded player, untouched: its controls, branding and ads stay, and nothing is drawn over it.
 * Its terms forbid background playback, so the video stops as soon as Kmusic leaves the screen.
 */
@Composable
fun WatchScreen(id: String, playlist: Boolean, title: String, onBack: () -> Unit) {
    if (!Regex("[A-Za-z0-9_-]{11,64}").matches(id)) return
    val app = LocalContext.current.app
    val prefs = app.prefs.collectAsStateWithLifecycle().value ?: return
    if (!prefs.youtubeAgreed) return Column(Modifier.fillMaxSize().safeDrawingPadding()) { ScreenTitle("YouTube", onBack); YouTubeConsent() }
    val browser = LocalUriHandler.current
    val actions = LocalActions.current
    val asked = remember { Video(id, title, "", "", playlist = playlist) }
    val queue = remember { app.videos.filter { !it.playlist }.takeIf { !playlist && it.any { v -> v.id == id } } ?: listOf(asked) }
    var at by rememberSaveable { mutableStateOf(id) }
    val index = queue.indexOfFirst { it.id == at }.coerceAtLeast(0)
    val now = queue[index]
    var state by remember { mutableIntStateOf(-1) }
    var error by remember { mutableIntStateOf(0) }
    var skipped by remember { mutableIntStateOf(0) }
    val remote = remember { Remote() }
    fun to(i: Int) { queue.getOrNull(i)?.let { at = it.id; error = 0; state = -1 } }
    val onState: (Int) -> Unit = {
        android.util.Log.i("Kmusic", "YouTube player state $it")
        state = it
        if (it == PLAYING) { error = 0; skipped = 0 }
        if (it == ENDED) to(index + 1)
    }
    val onError: (Int) -> Unit = {
        android.util.Log.w("Kmusic", "YouTube player error $it for ${now.id}")
        // A song that may not play here does not stop the music: the next one takes over.
        if (it in setOf(100, 101, 150) && index < queue.lastIndex && skipped < 3) {
            skipped++
            app.messages.tryEmit("${playerError(it)}. Memutar berikutnya")
            to(index + 1)
        } else error = it
    }
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val player: @Composable (Modifier) -> Unit = { Player(now.id, playlist, it, remote, onState, onError, onBack) }
    if (landscape) Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
        Tap(R.drawable.ic_arrow_back, "Kembali", onClick = onBack)
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { player(Modifier.aspectRatio(16f / 9)) }
        Spacer(Modifier.width(48.dp))
    } else Box(Modifier.fillMaxSize()) {
        Aurora(coverColor(now.artwork).family(), MaterialTheme.colorScheme.background, Modifier.fillMaxSize(), 0.7f, state == PLAYING)
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            ScreenTitle("YouTube", onBack) { YouTubeMark(Modifier.padding(end = 12.dp)) }
            player(Modifier.fillMaxWidth().aspectRatio(16f / 9))
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                item(key = "now") {
                    Column(Modifier.padding(horizontal = 20.dp, vertical = 16.dp)) {
                        AnimatedContent(now, label = "title", transitionSpec = { (slideInVertically { it / 3 } + fadeIn()) togetherWith fadeOut(tween(90)) }) { v ->
                            Column(Modifier.fillMaxWidth()) {
                                Text(v.title, style = MaterialTheme.typography.titleLarge, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (v.channel.isNotEmpty()) Text(v.channel, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        if (error != 0) Column(
                            Modifier.padding(top = 16.dp).fillMaxWidth().clip(CardShape).background(MaterialTheme.colorScheme.surfaceContainerHigh).padding(16.dp),
                        ) {
                            Text(playerError(error), style = MaterialTheme.typography.titleSmall)
                            if (error == 101 || error == 150) Text(
                                "Pemiliknya melarang, atau YouTube meminta kamu masuk. Video ini tetap bisa ditonton lewat Buka di YouTube.",
                                Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Row {
                                TextButton({ actions.go("search"); app.ask.value = now.title }) { Text("Cari versi lain") }
                                TextButton({ error = 0; remote.reload() }) { Text("Coba lagi") }
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), Arrangement.SpaceEvenly, Alignment.CenterVertically) {
                            Tap(R.drawable.ic_skip_previous_fill, "Video sebelumnya", size = 34.dp, enabled = playlist || index > 0) { if (playlist) remote.previous() else to(index - 1) }
                            PlayButton(state == PLAYING, 64.dp, buffering = false) { if (state == PLAYING) remote.pause() else remote.play() }
                            Tap(R.drawable.ic_skip_next_fill, "Video berikutnya", size = 34.dp, enabled = playlist || index < queue.lastIndex) { if (playlist) remote.next() else to(index + 1) }
                        }
                        TextButton({ browser.openUri("https://www.youtube.com/" + if (playlist) "playlist?list=$id" else "watch?v=${now.id}") }) { Text("Buka di YouTube") }
                    }
                }
                if (queue.size > 1) item(key = "next") { SectionTitle("Daftar putar", "Lanjut sendiri setelah lagu selesai") }
                if (queue.size > 1) items(queue, { it.id }) { v -> VideoRow(v, v.id == now.id, state == PLAYING) { to(queue.indexOf(v)) } }
                item(key = "note") {
                    Text(
                        "Video berhenti saat kamu keluar dari Kmusic, sesuai aturan YouTube. Untuk musik di latar belakang, pilih lagu dari sumber lain.",
                        Modifier.padding(20.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}

/** What our own buttons below the player may ask of it. */
private class Remote {
    var web: WebView? = null
    private fun run(js: String) { web?.evaluateJavascript("if(window.y&&y.playVideo){$js}", null) }
    fun play() = run("y.playVideo()")
    fun pause() = run("y.pauseVideo()")
    /** Before the player is ready the page keeps the wish for later. */
    fun load(id: String) { web?.evaluateJavascript("if(window.y&&y.loadVideoById)y.loadVideoById('$id');else window.v='$id'", null) }
    fun next() = run("y.nextVideo()")
    fun previous() = run("y.previousVideo()")
    var again: () -> Unit = {}
    fun reload() = again()
}

/** The page tells what the player does. The frames can call it too, so it accepts nothing but a number. */
@Keep
private class Reports(private val view: WebView, private val onState: (Int) -> Unit, private val onError: (Int) -> Unit) {
    @JavascriptInterface fun state(code: Int) { view.post { onState(code) } }
    @JavascriptInterface fun error(code: Int) { view.post { onError(code) } }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Player(
    id: String, playlist: Boolean, modifier: Modifier, remote: Remote, onState: (Int) -> Unit, onError: (Int) -> Unit, onBack: () -> Unit,
) {
    val context = LocalContext.current
    val activity = LocalActivity.current
    val link = LocalActions.current.link
    val report by rememberUpdatedState(onState)
    val complain by rememberUpdatedState(onError)
    var full by remember { mutableStateOf<Pair<View, WebChromeClient.CustomViewCallback>?>(null) }
    var loaded by remember { mutableStateOf(id) }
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
            addJavascriptInterface(Reports(this, { report(it) }, { complain(it) }), "kmusic")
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
                    onBack()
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
    fun open(video: String) = "https://${context.packageName}".let { web.loadDataWithBaseURL(it, page(video, playlist, it), "text/html", "utf-8", null) }
    LaunchedEffect(web) { open(id) }
    LaunchedEffect(id) { if (id != loaded) { loaded = id; remote.load(id) } }
    LaunchedEffect(remote) { remote.again = { open(loaded) } }
    BackHandler(full != null) { full?.second?.onCustomViewHidden() }
    LaunchedEffect(Unit) { link.pause() }
    // Our own music and a video never sound together.
    val native = LocalIsPlaying.current
    LaunchedEffect(native) { if (native) remote.pause() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { remote.pause(); web.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { web.onResume() }
    AndroidView({ web }, modifier, onRelease = { view ->
        full?.first?.let { (it.parent as? ViewGroup)?.removeView(it) }
        remote.web = null
        view.destroy()
    })
}

private fun page(id: String, playlist: Boolean, origin: String) = """
<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000}</style><div id="p"></div>
<script>var y;function onYouTubeIframeAPIReady(){y=new YT.Player('p',{${if (playlist) "" else "videoId:'$id',"}
playerVars:{playsinline:1,autoplay:1,rel:0,origin:'$origin'${if (playlist) ",listType:'playlist',list:'$id'" else ""}},
events:{onReady:function(e){if(window.v)e.target.loadVideoById(v);else e.target.playVideo()},onStateChange:function(e){kmusic.state(e.data)},onError:function(e){kmusic.error(e.data)}}})}</script>
<script src="https://www.youtube.com/iframe_api" onerror="kmusic.error(-1)"></script>
""".trimIndent()

/** The first thing a new user sees. One tap answers it, and nothing goes to YouTube before that. */
@Composable
fun Welcome() {
    val app = LocalContext.current.app
    val browser = LocalUriHandler.current
    var privacy by rememberSaveable { mutableStateOf(false) }
    fun enter(agreed: Boolean) { app.scope.launch { if (agreed) app.settings.set(Settings.YOUTUBE_AGREED, true); app.settings.set(Settings.WELCOMED, true) } }
    if (privacy) { BackHandler { privacy = false }; return TextPage("privacy") { privacy = false } }
    Box(Modifier.fillMaxSize()) {
        Aurora(Sunset, MaterialTheme.colorScheme.background, Modifier.fillMaxSize())
        Column(Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(28.dp), Arrangement.Bottom) {
            Logo(Modifier.size(104.dp), brush = SolidColor(MaterialTheme.colorScheme.onBackground))
            Spacer(Modifier.height(36.dp))
            Text("Musikmu,\nlangsung bunyi.", Modifier.rise(1), style = MaterialTheme.typography.displayLarge)
            Text(
                "Lagu populer dari YouTube dan musik bebas dari seluruh dunia. Tanpa akun.",
                Modifier.rise(2).padding(top = 12.dp, bottom = 28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button({ enter(true) }, Modifier.rise(3).fillMaxWidth().height(56.dp)) { Text("Mulai dengarkan", style = MaterialTheme.typography.titleMedium) }
            TextButton({ enter(false) }, Modifier.rise(4).fillMaxWidth().height(48.dp)) { Text("Lanjut tanpa YouTube") }
            Text(
                "Kmusic memakai YouTube API Services. Dengan menekan Mulai dengarkan, kamu menyetujui Ketentuan Layanan YouTube serta kebijakan privasi Google dan Kmusic.",
                Modifier.rise(5).padding(top = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(Modifier.rise(5).horizontalScroll(rememberScrollState())) {
                TextButton({ browser.openUri("https://www.youtube.com/t/terms") }) { Text("Ketentuan") }
                TextButton({ browser.openUri("https://policies.google.com/privacy") }) { Text("Privasi Google") }
                TextButton({ privacy = true }) { Text("Privasi Kmusic") }
            }
        }
    }
}
