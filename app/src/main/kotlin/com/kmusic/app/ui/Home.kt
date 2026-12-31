package com.kmusic.app.ui

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.unit.Density
import androidx.compose.foundation.pager.PageSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyHorizontalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Album
import com.kmusic.app.data.Artist
import com.kmusic.app.data.Library
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import com.kmusic.app.data.HttpError
import com.kmusic.app.data.YouTubeError
import com.kmusic.app.data.Video
import com.kmusic.app.data.VideoAsk
import kotlin.math.abs
import kotlin.math.sin
import java.util.Calendar

val Genres = listOf("Electronic", "Hip-Hop/Rap", "Lo-Fi", "House", "R&B/Soul", "Pop", "Rock", "Jazz", "Ambient", "Acoustic")

/** Null means still loading, an empty list means the source had nothing or did not answer. */
data class HomeState(
    val indonesia: List<Album>? = null,
    val global: List<Track>? = null,
    val fresh: List<Track>? = null,
    val artists: List<Artist>? = null,
    val playlists: List<Album>? = null,
    val discover: List<Track>? = null,
    val newIndonesia: List<Album>? = null,
    /** Charts of YouTube by country. Empty without a key or without the user's consent. */
    val charts: Map<String, List<Video>> = emptyMap(),
) {
    /** No source of songs answered; [charts] may still come from the cache. */
    val empty get() = listOf(indonesia, global, fresh, artists, playlists, discover, newIndonesia).all { it != null && it.isEmpty() }
    val offline get() = empty && charts.isEmpty()
}

class HomeVm(private val library: Library, private val prefs: StateFlow<Prefs?>) : ViewModel() {
    val state = MutableStateFlow(HomeState())
    /** The most played genre and songs from it. */
    val recommended = MutableStateFlow("" to emptyList<Track>())
    private val tries = MutableStateFlow(0)
    val recent = library.dao.recent(8)

    init {
        val disabled = prefs.filterNotNull().map { it.disabled }.distinctUntilChanged()
        viewModelScope.launch {
            // Saying yes to YouTube on the first page fills the charts at once.
            val videos = prefs.filterNotNull().map { it.youtubeAgreed && it.hasYouTubeKey() && Source.YOUTUBE.name !in it.disabled }.distinctUntilChanged()
            combine(videos, tries) { on, _ -> on }.collectLatest { on ->
                state.update { it.copy(charts = emptyMap()) }
                // One unit of 10,000 a day each, and the answers are kept for a day.
                if (on) coroutineScope {
                    listOf("ID", "KR", "US").forEach { region ->
                        launch {
                            untilOnline {
                                val answer = attempt { library.youtube.load(VideoAsk.Trending(region), "").videos }
                                val list = answer.getOrDefault(emptyList())
                                if (list.isNotEmpty()) state.update { it.copy(charts = it.charts + (region to list)) }
                                // Asking again helps against a lost connection, not against a refusal.
                                answer.exceptionOrNull().let { it == null || it is HttpError || it is YouTubeError }
                            }
                        }
                    }
                }
            }
        }
        viewModelScope.launch {
            combine(disabled, tries) { off, _ -> off }.collectLatest { off ->
                state.update { HomeState(charts = it.charts) }
                untilOnline { load(off); !state.value.empty }
            }
        }
        viewModelScope.launch {
            combine(disabled, library.dao.topGenre().distinctUntilChanged()) { off, genre -> genre.takeIf { Source.AUDIUS.name !in off } }
                .distinctUntilChanged().collectLatest { genre ->
                    val list = if (genre == null) emptyList() else attempt { library.audius.trending(genre) }.getOrDefault(emptyList())
                    recommended.value = genre.orEmpty() to list
                }
        }
    }

    /** The network may only be a moment away. Keeps trying, but never while the page is out of sight. */
    private suspend fun untilOnline(done: suspend () -> Boolean) {
        var wait = 1_000L
        while (!done()) {
            delay(wait)
            wait = (wait * 3).coerceAtMost(30_000)
            state.subscriptionCount.first { it > 0 }
        }
    }

    fun retry() = tries.update { it + 1 }

    private suspend fun load(disabled: Set<String>) = coroutineScope {
        fun <T> part(source: Source, fetch: suspend () -> List<T>, put: HomeState.(List<T>) -> HomeState) = launch {
            val list = if (source.name in disabled) emptyList() else attempt { fetch() }.getOrDefault(emptyList())
            state.update { it.put(list) }
        }
        part(Source.ARCHIVE, { library.archive.trendingIndonesia() }) { copy(indonesia = it) }
        part(Source.AUDIUS, { library.audius.songs() }) { copy(global = it) }
        part(Source.AUDIUS, { library.audius.latest() }) { copy(fresh = it) }
        part(Source.AUDIUS, { library.audius.topArtists() }) { copy(artists = it) }
        part(Source.AUDIUS, { library.audius.trendingPlaylists() }) { copy(playlists = it) }
        part(Source.AUDIUS, { library.audius.underground() }) { copy(discover = it) }
        part(Source.ARCHIVE, { library.archive.newIndonesia() }) { copy(newIndonesia = it) }
    }
}

private fun greeting() = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

private val Edge = PaddingValues(horizontal = 16.dp)

@Composable
fun HomeScreen() {
    val app = LocalContext.current.app
    val vm = viewModel { HomeVm(app.library, app.prefs) }
    val state by vm.state.collectAsStateWithLifecycle()
    val (genre, forYou) = vm.recommended.collectAsStateWithLifecycle().value
    val recent by vm.recent.collectAsStateWithLifecycle(emptyList())
    val actions = LocalActions.current
    val youtube = Source.YOUTUBE.name !in app.prefs.collectAsStateWithLifecycle().value?.disabled.orEmpty()
    val list = rememberLazyListState()
    val playing = LocalIsPlaying.current
    // Without music the light moves only just after the page opens; drawing for nobody drains the battery.
    var arrived by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) { delay(5_000); arrived = false }
    val top by remember { derivedStateOf { list.firstVisibleItemIndex == 0 } }
    val light = MaterialTheme.colorScheme.background.luminance() > 0.5f
    val art = recent.firstOrNull()?.artwork.orEmpty()
    val cover = coverColor(art)

    Box(Modifier.fillMaxSize()) {
        // The light at the top takes the colours of the last song and scrolls away with the page.
        Aurora(
            if (art.isEmpty()) Sunset else cover.family(), MaterialTheme.colorScheme.background,
            Modifier.fillMaxWidth().height(440.dp).graphicsLayer {
                translationY = if (list.firstVisibleItemIndex == 0) -list.firstVisibleItemScrollOffset * 0.6f else -size.height
            },
            if (light) 0.55f else 0.85f, running = top && (playing || arrived),
        )
        LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), list, contentPadding = screenPadding()) {
            item(key = "top") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(remember { greeting() }, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text("Mau dengar apa?", Modifier.semantics { heading() }, style = MaterialTheme.typography.headlineLarge)
                    }
                    Logo(Modifier.size(34.dp), dancing = playing, brush = SolidColor(MaterialTheme.colorScheme.onBackground))
                }
                val source = remember { MutableInteractionSource() }
                Row(
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp).fillMaxWidth().press(source, 0.97f).heightIn(min = 56.dp).clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.72f))
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, CircleShape)
                        .clickable(source, LocalIndication.current, onClickLabel = "Buka pencarian") { actions.go("search") }.padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Glyph(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text("Cari lagu, artis, atau album", maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
                }
            }
            state.charts["ID"]?.let { item(key = "chart") { Chart(it) } }
            if (recent.isNotEmpty()) item(key = "recent") {
                SectionTitle("Baru diputar") { if (recent.any { it.source == Source.YOUTUBE }) YouTubeMark(Modifier.padding(end = 12.dp)) }
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    recent.chunked(2).forEach { pair ->
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            pair.forEach { track -> RecentTile(track, Modifier.weight(1f)) { actions.link.play(recent, recent.indexOf(track)) } }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            clips("Hits dunia", state.charts["US"])
            clips("Trending Korea", state.charts["KR"])
            if (state.offline) {
                item(key = "offline") {
                    Notice(
                        R.drawable.ic_cloud_off, "Musik belum bisa dimuat",
                        "Sumber musik tidak menjawab atau dimatikan di Pengaturan. Lagu lokal tetap bisa diputar dari Koleksi.", "Coba lagi", vm::retry,
                    )
                }
            } else ranking(state.global)
            if (youtube) item(key = "youtube") {
                val source = remember { MutableInteractionSource() }
                Row(
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 32.dp).fillMaxWidth().press(source, 0.97f).heightIn(min = 76.dp).clip(CardShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable(source, LocalIndication.current) { actions.go("youtube") }
                        .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    YouTubeMark()
                    Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                        Text("Jelajahi lagu populer", style = MaterialTheme.typography.titleMedium)
                        Text("Trending, dangdut, K-pop, dan playlist", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline, size = 20.dp)
                }
            }
            if (forYou.isNotEmpty()) tracks("Untukmu", "Karena kamu sering memutar $genre", forYou)
            if (!state.offline) {
                albums("Indie Indonesia", "Rilisan bebas yang paling banyak diunduh minggu ini", state.indonesia, 192.dp)
                tracks("Rilisan baru", "Baru diunggah artis di Audius", state.fresh)
            }
            item(key = "studio") { StudioCard { actions.go("studio") } }
            if (!state.offline) {
                artists(state.artists)
                albums("Playlist populer", "", state.playlists, 156.dp)
            }
            item(key = "genres") {
                SectionTitle("Jelajahi musik")
                LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    itemsIndexed(Genres) { i, g -> GenreCard(g, i) { actions.go("genre?name=${android.net.Uri.encode(g)}") } }
                }
            }
            if (!state.offline) {
                tracks("Belum banyak didengar", "Artis yang sedang naik", state.discover)
                albums("Rilisan netlabel Indonesia", "Terbaru di Internet Archive", state.newIndonesia, 156.dp)
            }
        }
    }
}

/** As wide as a phone held upright, also when it lies on its side. */
private val CardPage = object : PageSize {
    override fun Density.calculateMainAxisPageSize(availableSpace: Int, pageSpacing: Int) = minOf(availableSpace, 400.dp.roundToPx())
}

/** The chart as large cards; the ones beside the middle step back. */
@Composable
private fun Chart(list: List<Video>) {
    val watch = rememberWatch()
    val pager = rememberPagerState { minOf(list.size, 10) }
    SectionTitle("Trending Indonesia", "Yang paling ramai hari ini") { YouTubeMark(Modifier.padding(end = 12.dp)) }
    HorizontalPager(pager, contentPadding = PaddingValues(start = 16.dp, end = 48.dp), pageSize = CardPage, pageSpacing = 4.dp, key = { list[it].id }) { page ->
        val video = list[page]
        VideoCard(
            video,
            Modifier.graphicsLayer {
                val away = abs(pager.currentPage - page + pager.currentPageOffsetFraction).coerceIn(0f, 1f)
                scaleX = 1f - 0.07f * away; scaleY = scaleX; alpha = 1f - 0.35f * away
            },
            large = true, rank = page + 1,
        ) { watch(list, video) }
    }
}

private fun LazyListScope.clips(title: String, list: List<Video>?) {
    if (list == null) return
    item(key = title) {
        val watch = rememberWatch()
        SectionTitle(title) { YouTubeMark(Modifier.padding(end = 12.dp)) }
        LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            itemsIndexed(list, { _, v -> v.id }) { i, v -> VideoCard(v, Modifier.rise(i).width(232.dp)) { watch(list, v) } }
        }
    }
}

@Composable
private fun GenreCard(name: String, index: Int, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val hue = index * 41f % 360f
    Box(
        Modifier.rise(index).size(132.dp, 84.dp).press(source).clip(CardShape)
            .background(Brush.linearGradient(listOf(Color.hsl(hue, 0.62f, 0.42f), Color.hsl((hue + 40f) % 360f, 0.60f, 0.26f))))
            .clickable(source, LocalIndication.current, onClick = onClick).padding(14.dp),
        contentAlignment = Alignment.BottomStart,
    ) { Text(name, color = Color.White, style = MaterialTheme.typography.titleSmall) }
}

private fun LazyListScope.albums(title: String, note: String, list: List<Album>?, width: androidx.compose.ui.unit.Dp) {
    if (list?.isEmpty() == true) return
    item(key = title) {
        val actions = LocalActions.current
        SectionTitle(title, note)
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, { _, a -> a.id }) { i, a -> Box(Modifier.rise(i)) { CoverCard(a.title, a.subtitle, a.artwork, a.id, width) { actions.album(a) } } }
        }
    }
}

private fun LazyListScope.tracks(title: String, note: String, list: List<Track>?) {
    if (list?.isEmpty() == true) return
    item(key = title) {
        val actions = LocalActions.current
        SectionTitle(title, note)
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, { _, t -> t.key }) { i, t -> Box(Modifier.rise(i)) { CoverCard(t.title, t.artist, t.artwork, t.key) { actions.link.play(list, i) } } }
        }
    }
}

private fun LazyListScope.artists(list: List<Artist>?) {
    if (list?.isEmpty() == true) return
    item(key = "artists") {
        val actions = LocalActions.current
        SectionTitle("Artis populer")
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, { _, a -> a.id }) { i, a -> Box(Modifier.rise(i)) { CoverCard(a.name, "", a.artwork, a.id, 116.dp, round = true) { actions.artist(a) } } }
        }
    }
}

private fun LazyListScope.ranking(list: List<Track>?) {
    if (list?.isEmpty() == true) return
    item(key = "global") {
        val actions = LocalActions.current
        SectionTitle("Trending global", "Lagu utuh dari Audius, bisa diputar saat layar mati")
        if (list == null) LoadingRows(4) else LazyHorizontalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().height(272.dp)) {
            itemsIndexed(list, { _, t -> t.key }) { i, t ->
                TrackRow(t, Modifier.width(332.dp), number = i + 1, showSource = false) { actions.link.play(list, i) }
            }
        }
    }
}

@Composable
private fun RecentTile(track: Track, modifier: Modifier, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    Row(
        modifier.press(source).height(60.dp).clip(CoverShape).background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.8f))
            .clickable(source, LocalIndication.current, onClickLabel = "Putar", onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artwork, track.key, Modifier.size(60.dp))
        Text(
            track.title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium,
            maxLines = 2, overflow = TextOverflow.Ellipsis,
        )
        if (LocalPlayingKey.current == track.key) Equalizer(LocalIsPlaying.current, Modifier.padding(end = 10.dp))
    }
}

@Composable
private fun StudioCard(onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val time by rememberClock(LocalIsPlaying.current)
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 32.dp).fillMaxWidth().press(source, 0.97f).heightIn(min = 128.dp).height(IntrinsicSize.Min).clip(CardShape)
            .background(Brush.linearGradient(listOf(Color(0xFF8E1562), Color(0xFFB9203B)))).clickable(source, LocalIndication.current, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(20.dp)) {
            Text("Buat foto musik", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text("Fotomu, lagumu, delapan bingkai", style = MaterialTheme.typography.bodyMedium, color = Color.White)
        }
        // A small framed picture with moving bars, the thing the Studio makes.
        Canvas(Modifier.width(108.dp).fillMaxHeight().padding(end = 20.dp, top = 14.dp, bottom = 14.dp).graphicsLayer { rotationZ = 5f }) {
            drawRoundRect(Color.White.copy(alpha = 0.94f), cornerRadius = CornerRadius(12.dp.toPx()))
            val p = 7.dp.toPx()
            drawRoundRect(Brush.linearGradient(Sunset), Offset(p, p), Size(size.width - 2 * p, size.height * 0.60f), CornerRadius(7.dp.toPx()))
            val w = (size.width - 2 * p) / 13
            for (i in 0..6) {
                val bar = size.height * 0.2f * (0.55f + 0.4f * sin(time * 4f + i * 1.1f))
                drawRoundRect(Color(0xFFB9203B), Offset(p + i * 2 * w, size.height - p - bar), Size(w, bar), CornerRadius(w / 2))
            }
        }
    }
}
