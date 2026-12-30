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

fun watchRoute(v: Video) = "watch?id=${v.id}&list=${v.playlist}&title=${Uri.encode(v.title)}"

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

@Composable
fun VideoRow(video: Video, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Tonton di pemutar YouTube", onClick = onClick).heightIn(min = 80.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AsyncImage(
            // YouTube pictures stay in memory only; its rules limit how long they may be stored.
            ImageRequest.Builder(LocalContext.current).data(video.artwork).diskCachePolicy(CachePolicy.DISABLED).build(), null,
            Modifier.size(120.dp, 68.dp).clip(CoverShape), contentScale = ContentScale.Crop,
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(video.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.channel, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kind = if (video.playlist) "Playlist" else if (video.durationMs > 0) formatDuration(video.durationMs) else "Langsung"
            Text("$kind · YouTube", style = MaterialTheme.typography.labelSmall, color = colors.outline)
        }
    }
}

/** Shows a feed inside any list, under its own YouTube logo. */
fun LazyListScope.videos(feed: Feed, source: VideoFeed, query: String? = null, limit: Int = Int.MAX_VALUE) {
    items(feed.videos.take(limit), { "yt" + it.id }) { v ->
        val actions = LocalActions.current
        VideoRow(v) { actions.go(watchRoute(v)) }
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
fun YouTubeKeyHint() {
    val actions = LocalActions.current
    Notice(
        R.drawable.ic_search, "Pencarian perlu API key",
        "Buat API key YouTube gratis lalu isi di Pengaturan. Tanpa itu, kamu tetap bisa menempel tautan YouTube di kolom cari.", "Buka Pengaturan",
    ) { actions.go("settings") }
}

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
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    if (landscape) Row(Modifier.fillMaxSize().safeDrawingPadding(), verticalAlignment = Alignment.CenterVertically) {
        Tap(R.drawable.ic_arrow_back, "Kembali", onClick = onBack)
        Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) { Player(id, playlist, Modifier.aspectRatio(16f / 9), onBack) }
        Spacer(Modifier.width(48.dp))
    } else Column(Modifier.fillMaxSize().safeDrawingPadding()) {
        ScreenTitle("YouTube", onBack) { YouTubeMark(Modifier.padding(end = 12.dp)) }
        Player(id, playlist, Modifier.fillMaxWidth().aspectRatio(16f / 9), onBack)
        Text(title, Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp), style = MaterialTheme.typography.titleLarge)
        Text(
            "Video berhenti saat kamu keluar dari Kmusic, sesuai aturan YouTube. Untuk musik di latar belakang, pilih lagu dari sumber lain.",
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton({ browser.openUri("https://www.youtube.com/" + if (playlist) "playlist?list=$id" else "watch?v=$id") }, Modifier.padding(horizontal = 8.dp)) { Text("Buka di YouTube") }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun Player(id: String, playlist: Boolean, modifier: Modifier, onBack: () -> Unit) {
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
            loadDataWithBaseURL("https://${context.packageName}", page(id, playlist), "text/html", "utf-8", null)
        }
    }
    fun stop() = web.evaluateJavascript("if(window.y&&y.pauseVideo)y.pauseVideo()", null)
    BackHandler(full != null) { full?.second?.onCustomViewHidden() }
    LaunchedEffect(Unit) { link.pause() }
    // Our own music and a video never sound together.
    val native = LocalIsPlaying.current
    LaunchedEffect(native) { if (native) stop() }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { stop(); web.onPause() }
    LifecycleEventEffect(Lifecycle.Event.ON_START) { web.onResume() }
    AndroidView({ web }, modifier, onRelease = { view ->
        full?.first?.let { (it.parent as? ViewGroup)?.removeView(it) }
        view.destroy()
    })
}

private fun page(id: String, playlist: Boolean) = """
<!doctype html><meta name="viewport" content="width=device-width,initial-scale=1"><meta name="referrer" content="strict-origin-when-cross-origin">
<style>html,body,#p{margin:0;width:100%;height:100%;background:#000}</style><div id="p"></div>
<script src="https://www.youtube.com/iframe_api"></script>
<script>var y;function onYouTubeIframeAPIReady(){y=new YT.Player('p',{${if (playlist) "" else "videoId:'$id',"}
playerVars:{playsinline:1,autoplay:1${if (playlist) ",listType:'playlist',list:'$id'" else ""}}})}</script>
""".trimIndent()
