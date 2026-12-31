package com.kmusic.app.ui

import androidx.compose.ui.unit.Dp
import com.kmusic.app.data.coverOnly
import com.kmusic.app.data.Kind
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
    return remember { { list, video -> app.videos.play(list, video) } }
}

@Composable
fun YouTubeMark(modifier: Modifier = Modifier, height: Dp = 20.dp) =
    Image(painterResource(R.drawable.youtube), "Sumber: YouTube", modifier.size(height * 1.4275f, height))

/** The same words everywhere: what is agreed to, before anything is sent to YouTube. */
@Composable
fun YouTubeConsent() {
    val app = LocalContext.current.app
    val browser = LocalUriHandler.current
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        YouTubeMark()
        Text("Lagu populer", style = MaterialTheme.typography.titleLarge)
        Text(
            "Kmusic memakai YouTube API Services. Video diputar di pemutar resmi YouTube, lengkap dengan iklannya, dan lanjut di jendela kecil saat kamu keluar dari Kmusic. " +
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
    Column(modifier.press(source).clip(CardShape).clickable(source, LocalIndication.current, onClickLabel = "Putar", onClick = onClick).padding(4.dp)) {
        Thumbnail(video, Modifier.fillMaxWidth().aspectRatio(16f / 9))
        Row(Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp)) {
            if (rank != null) Text("$rank", Modifier.padding(end = 12.dp), style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
            Column {
                Text(video.title, style = if (large) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall, maxLines = 2, minLines = if (large) 2 else 1, overflow = TextOverflow.Ellipsis)
                Text(video.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun VideoRow(video: Video, current: Boolean = false, playing: Boolean = false, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val source = remember { MutableInteractionSource() }
    Row(
        Modifier.fillMaxWidth().press(source, 0.97f).clickable(source, LocalIndication.current, onClickLabel = "Putar", onClick = onClick)
            .heightIn(min = 80.dp).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Cover-only recordings look like songs, everything else like a video.
        Thumbnail(video, if (video.coverOnly) Modifier.size(68.dp) else Modifier.size(120.dp, 68.dp))
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(video.title, color = if (current) colors.primary else colors.onSurface, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.channel.removeSuffix(" - Topic"), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val kind = if (video.playlist) "Playlist" else if (video.durationMs > 0) (if (video.coverOnly) "Lagu " else "Video ") + formatDuration(video.durationMs) else "Langsung"
            Text(kind, style = MaterialTheme.typography.labelSmall, color = colors.outline)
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
                TextButton({ if (feed.videos.isEmpty()) feed.ask?.let(source::load) else source.more() }) { Text("Coba lagi") }
                if (query != null) TextButton({ browser.openUri("https://www.youtube.com/results?search_query=${enc(query)}") }) { Text("Cari di web") }
            }
        }
    }
    if (!feed.loading && feed.error == null && feed.ask != null && feed.videos.isEmpty()) item(key = "yt-none") {
        Text("Tidak ada lagu populer untuk ini", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (!feed.loading && feed.next.isNotEmpty() && limit == Int.MAX_VALUE && feed.error == null) item(key = "yt-more") {
        TextButton(source::more, Modifier.padding(horizontal = 12.dp)) { Text("Muat lebih banyak") }
    }
}

@Composable
fun YouTubeKeyHint() = Notice(
    R.drawable.ic_search, "Pencarian lagu populer belum aktif",
    "Versi Kmusic ini dibuat tanpa kunci pencariannya. Kamu tetap bisa menempel tautan video di kolom cari.",
)

private enum class Topic(val label: String, val ask: VideoAsk) {
    ID("Trending Indonesia", VideoAsk.Trending("ID")), KR("Trending Korea", VideoAsk.Trending("KR")), US("Trending Amerika", VideoAsk.Trending("US")),
    POP_ID("Pop Indonesia", VideoAsk.Search("lagu pop indonesia terbaru")), DANGDUT("Dangdut", VideoAsk.Search("dangdut koplo terbaru")),
    KPOP("K-pop", VideoAsk.Search("kpop")), WEST("Lagu Barat", VideoAsk.Search("pop hits")),
    VIRAL("Viral", VideoAsk.Search("lagu viral")), LISTS("Playlist", VideoAsk.Search("playlist lagu indonesia", Kind.PLAYLISTS)),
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
        item(key = "head") { ScreenTitle("Lagu populer", onBack) { YouTubeMark(Modifier.padding(end = 12.dp)) } }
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
                "Lagu populer dan musik bebas dari seluruh dunia. Tanpa akun.",
                Modifier.rise(2).padding(top = 12.dp, bottom = 28.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button({ enter(true) }, Modifier.rise(3).fillMaxWidth().height(56.dp)) { Text("Mulai dengarkan", style = MaterialTheme.typography.titleMedium) }
            TextButton({ enter(false) }, Modifier.rise(4).fillMaxWidth().height(48.dp)) { Text("Lanjut tanpa lagu populer") }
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
