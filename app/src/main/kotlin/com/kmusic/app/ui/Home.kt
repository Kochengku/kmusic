package com.kmusic.app.ui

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AssistChip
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
) {
    val offline get() = listOf(indonesia, global, fresh, artists, playlists, discover, newIndonesia).all { it != null && it.isEmpty() }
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
            combine(disabled, tries) { off, _ -> off }.collectLatest { off ->
                state.value = HomeState()
                var wait = 1_000L
                while (true) {
                    load(off)
                    if (!state.value.offline) break
                    // The network may only be a moment away. Keep trying, but never while the page is out of sight.
                    delay(wait)
                    wait = (wait * 3).coerceAtMost(30_000)
                    state.subscriptionCount.first { it > 0 }
                }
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

    fun retry() = tries.update { it + 1 }

    private suspend fun load(disabled: Set<String>) = coroutineScope {
        fun <T> part(source: Source, fetch: suspend () -> List<T>, put: HomeState.(List<T>) -> HomeState) = launch {
            val list = if (source.name in disabled) emptyList() else attempt { fetch() }.getOrDefault(emptyList())
            state.update { it.put(list) }
        }
        part(Source.ARCHIVE, { library.archive.trendingIndonesia() }) { copy(indonesia = it) }
        part(Source.AUDIUS, { library.audius.trending() }) { copy(global = it) }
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

    LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), contentPadding = screenPadding()) {
        item(key = "top") {
            ScreenTitle(remember { greeting() })
            Row(
                Modifier.padding(horizontal = 20.dp, vertical = 8.dp).fillMaxWidth().height(52.dp).clip(CardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    .clickable(onClickLabel = "Buka pencarian") { actions.go("search") }.padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Glyph(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.width(12.dp))
                Text("Cari lagu, artis, atau album", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyLarge)
            }
        }
        if (recent.isNotEmpty()) item(key = "recent") {
            SectionTitle("Baru diputar")
            Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                recent.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        pair.forEach { track -> RecentTile(track, Modifier.weight(1f)) { actions.link.play(recent, recent.indexOf(track)) } }
                        if (pair.size == 1) Spacer(Modifier.weight(1f))
                    }
                }
            }
        }
        if (state.offline) {
            item(key = "offline") {
                Notice(
                    R.drawable.ic_cloud_off, "Musik belum bisa dimuat",
                    "Sumber musik tidak menjawab atau dimatikan di Pengaturan. Lagu lokal tetap bisa diputar dari Koleksi.", "Coba lagi", vm::retry,
                )
            }
        } else {
            albums("Trending Indonesia", "Netlabel yang paling banyak diunduh minggu ini", state.indonesia, 184.dp)
            ranking(state.global)
        }
        item(key = "studio") { StudioCard { actions.go("studio") } }
        if (youtube) item(key = "youtube") {
            Row(
                Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp).fillMaxWidth().heightIn(min = 72.dp).clip(CardShape)
                    .background(MaterialTheme.colorScheme.surfaceContainerHigh).clickable { actions.go("youtube") }.padding(horizontal = 20.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                YouTubeMark()
                Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
                    Text("Musik di YouTube", style = MaterialTheme.typography.titleMedium)
                    Text("Video musik yang sedang trending", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline, size = 20.dp)
            }
        }
        if (forYou.isNotEmpty()) tracks("Untukmu", "Karena kamu sering memutar $genre", forYou)
        if (!state.offline) {
            tracks("Rilisan baru", "Baru diunggah artis di Audius", state.fresh)
            artists(state.artists)
            albums("Playlist populer", "", state.playlists, 148.dp)
        }
        item(key = "genres") {
            SectionTitle("Jelajahi musik")
            LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Genres) { g -> AssistChip({ actions.go("genre?name=${android.net.Uri.encode(g)}") }, { Text(g) }) }
            }
        }
        if (!state.offline) {
            tracks("Belum banyak didengar", "Artis yang sedang naik", state.discover)
            albums("Rilisan netlabel Indonesia", "Terbaru di Internet Archive", state.newIndonesia, 148.dp)
        }
    }
}

private fun LazyListScope.albums(title: String, note: String, list: List<Album>?, width: androidx.compose.ui.unit.Dp) {
    if (list?.isEmpty() == true) return
    item(key = title) {
        val actions = LocalActions.current
        SectionTitle(title, note)
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.id }) { CoverCard(it.title, it.subtitle, it.artwork, it.id, width) { actions.album(it) } }
        }
    }
}

private fun LazyListScope.tracks(title: String, note: String, list: List<Track>?) {
    if (list?.isEmpty() == true) return
    item(key = title) {
        val actions = LocalActions.current
        SectionTitle(title, note)
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            itemsIndexed(list, { _, t -> t.key }) { i, t -> CoverCard(t.title, t.artist, t.artwork, t.key) { actions.link.play(list, i) } }
        }
    }
}

private fun LazyListScope.artists(list: List<Artist>?) {
    if (list?.isEmpty() == true) return
    item(key = "artists") {
        val actions = LocalActions.current
        SectionTitle("Artis populer")
        if (list == null) LoadingCards() else LazyRow(contentPadding = Edge, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(list, { it.id }) { CoverCard(it.name, "", it.artwork, it.id, 108.dp, round = true) { actions.artist(it) } }
        }
    }
}

private fun LazyListScope.ranking(list: List<Track>?) {
    if (list?.isEmpty() == true) return
    item(key = "global") {
        val actions = LocalActions.current
        SectionTitle("Trending global", "Paling banyak diputar di Audius minggu ini")
        if (list == null) LoadingRows(4) else LazyHorizontalGrid(GridCells.Fixed(4), Modifier.fillMaxWidth().height(256.dp)) {
            itemsIndexed(list, { _, t -> t.key }) { i, t ->
                TrackRow(t, Modifier.width(332.dp), number = i + 1, showSource = false) { actions.link.play(list, i) }
            }
        }
    }
}

@Composable
private fun RecentTile(track: Track, modifier: Modifier, onClick: () -> Unit) = Row(
    modifier.height(56.dp).clip(CoverShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
        .clickable(onClickLabel = "Putar", onClick = onClick),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(track.artwork, track.key, Modifier.size(56.dp))
    Text(
        track.title, Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium,
        maxLines = 2, overflow = TextOverflow.Ellipsis,
    )
    if (LocalPlayingKey.current == track.key) Equalizer(LocalIsPlaying.current, Modifier.padding(end = 10.dp))
}

@Composable
private fun StudioCard(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Row(
        Modifier.padding(start = 20.dp, end = 20.dp, top = 32.dp).fillMaxWidth().heightIn(min = 116.dp).height(IntrinsicSize.Min).clip(CardShape)
            .background(colors.primaryContainer).clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(20.dp)) {
            Text("Buat foto musik", style = MaterialTheme.typography.titleLarge, color = colors.onPrimaryContainer)
            Text("Fotomu, lagumu, delapan bingkai", style = MaterialTheme.typography.bodyMedium, color = colors.onPrimaryContainer)
        }
        // A small framed picture with bars, the thing the Studio makes.
        Canvas(Modifier.width(96.dp).fillMaxHeight().padding(end = 20.dp, top = 14.dp, bottom = 14.dp)) {
            drawRoundRect(colors.onPrimaryContainer.copy(alpha = 0.16f), cornerRadius = CornerRadius(10.dp.toPx()))
            val p = 8.dp.toPx()
            drawRoundRect(colors.primary.copy(alpha = 0.55f), Offset(p, p), Size(size.width - 2 * p, size.height * 0.56f), CornerRadius(6.dp.toPx()))
            val w = (size.width - 2 * p) / 13
            floatArrayOf(0.4f, 0.8f, 0.55f, 1f, 0.7f, 0.45f, 0.25f).forEachIndexed { i, v ->
                val bar = size.height * 0.2f * v
                drawRoundRect(colors.primary, Offset(p + i * 2 * w, size.height - p - bar), Size(w, bar), CornerRadius(w / 2))
            }
        }
    }
}
