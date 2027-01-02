package com.kmusic.app.ui

import com.kmusic.app.data.enc
import androidx.compose.ui.platform.LocalUriHandler
import com.kmusic.app.data.Kind
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kmusic.app.App
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Found
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.VideoAsk
import com.kmusic.app.data.attempt
import com.kmusic.app.data.mergeResults
import com.kmusic.app.data.userMessage
import com.kmusic.app.data.youtubeLink
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class Answer(
    val tracks: List<Track> = emptyList(), val first: Found = Found(), val page: Int = 0,
    val loading: Boolean = true, val end: Boolean = false, val error: String? = null,
)

data class SearchState(val query: String = "", val answers: Map<Source, Answer> = emptyMap())

class SearchVm(private val app: App) : ViewModel() {
    val state = MutableStateFlow(SearchState())
    val videos = VideoFeed(viewModelScope, app.library.youtube)
    private var job: Job? = null

    fun search(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        job?.cancel()
        videos.clear()
        job = viewModelScope.launch {
            val prefs = app.prefs.value ?: return@launch
            if (youtubeLink(q) != null) { state.value = SearchState(q); return@launch }
            val sources = app.library.searchable(prefs)
            state.value = SearchState(q, sources.associateWith { Answer() } + (Source.LOCAL to Answer()))
            launch {
                val hits = app.library.dao.local().first().filter { it.title.contains(q, true) || it.artist.contains(q, true) }
                put(Source.LOCAL) { Answer(hits, loading = false, end = true) }
            }
            // Every source answers on its own: a slow or broken one never holds back the others.
            sources.forEach { launch { fetch(it, q, 0) } }
            // Songs people know are on YouTube, so it always searches along. Repeated searches come from the cache.
            if (prefs.youtubeAgreed && prefs.hasYouTubeKey() && Source.YOUTUBE.name !in prefs.disabled) videos.load(VideoAsk.Search(q))
        }
    }

    fun more(filter: Source?) {
        val now = state.value
        now.answers.filter { (s, a) -> (filter == null || s == filter) && !a.loading && !a.end && a.error == null }.forEach { (s, a) ->
            // Only a direct wish for more spends one of Openverse's few daily searches.
            if (s == Source.OPENVERSE && filter == null) return@forEach
            put(s) { a.copy(loading = true) }
            viewModelScope.launch { fetch(s, now.query, a.page + 1) }
        }
    }

    fun retry(source: Source) {
        put(source) { Answer() }
        viewModelScope.launch { fetch(source, state.value.query, 0) }
    }

    private suspend fun fetch(source: Source, query: String, page: Int) {
        val result = attempt { app.library.search(source, query, page) }
        if (state.value.query != query) return
        put(source) { old ->
            result.fold(
                { f ->
                    val all = (old.tracks + f.tracks).distinctBy { it.key }
                    Answer(all, if (page == 0) f else old.first, page, loading = false, end = f.tracks.isEmpty() || all.size == old.tracks.size)
                },
                { old.copy(loading = false, error = it.userMessage()) },
            )
        }
    }

    private fun put(source: Source, change: (Answer) -> Answer) =
        state.update { it.copy(answers = it.answers + (source to change(it.answers[source] ?: Answer()))) }
}

@Composable
fun SearchScreen() {
    val app = LocalContext.current.app
    val vm = viewModel { SearchVm(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val prefs by app.prefs.collectAsStateWithLifecycle()
    val actions = LocalActions.current
    val watch = rememberWatch()
    val focus = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    var text by rememberSaveable { mutableStateOf("") }
    var filter by rememberSaveable { mutableStateOf<Source?>(null) }
    fun submit(value: String) { text = value; focus.clearFocus(); keyboard?.hide(); vm.search(value) }

    val ask by app.ask.collectAsStateWithLifecycle()
    LaunchedEffect(ask) { if (ask.isNotEmpty()) { filter = null; submit(ask); app.ask.value = "" } }

    val shown = state.answers.filterKeys { filter == null || it == filter }
    val tracks = mergeResults(shown.values.map { it.tracks })
    val loading = shown.values.any { it.loading }
    val pasted = youtubeLink(state.query)
    val feed by vm.videos.state.collectAsStateWithLifecycle()
    val youtube = prefs?.disabled?.contains(Source.YOUTUBE.name) == false
    val ready = prefs?.run { youtubeAgreed && hasYouTubeKey() } == true
    val only = filter == Source.YOUTUBE
    // Choosing the YouTube filter is a clear wish to search there.
    LaunchedEffect(only, ready, state.query) {
        if (only && ready && pasted == null && state.query.isNotEmpty() && feed.ask == null) vm.videos.load(VideoAsk.Search(state.query))
    }

    // Without searches left, the other sources answer by themselves.
    val without = feed.spent && feed.videos.isEmpty()
    LaunchedEffect(only, without) { if (only && without) filter = null }

    Column(Modifier.fillMaxSize().padding(sideInsets())) {
        LazyColumn(Modifier.fillMaxSize(), contentPadding = screenPadding()) {
            item(key = "field") {
                ScreenTitle("Cari")
                OutlinedTextField(
                    text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp), singleLine = true, shape = CardShape,
                    label = { Text("Lagu, artis, album, atau tautan") },
                    leadingIcon = { Glyph(R.drawable.ic_search, null) },
                    trailingIcon = { if (text.isNotEmpty()) Tap(R.drawable.ic_close, "Hapus teks") { text = "" } },
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions { submit(text) },
                )
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item { FilterChip(filter == null, { filter = null }, { Text("Semua") }) }
                    items(Source.entries.filter { it.name !in prefs?.disabled.orEmpty() }) { s ->
                        FilterChip(filter == s, { filter = if (filter == s) null else s }, { Text(s.label) })
                    }
                }
            }
            if (state.query.isEmpty() && !only) item(key = "start") {
                SectionTitle("Mulai dari sini")
                LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(if (ready) listOf("dewa 19", "tulus", "denny caknan", "newjeans", "bruno mars", "lagu galau", "koplo terbaru") else listOf("akustik indonesia", "lofi", "piano", "folk", "jazz", "chopin")) { q -> AssistChip({ submit(q) }, { Text(q) }) }
                }
            }
            if (pasted != null) item(key = "pasted") {
                Notice(R.drawable.ic_play_arrow_fill, pasted.title, "Diputar di pemutar resminya.", "Putar") {
                    watch(listOf(pasted), pasted)
                }
            }
            if (only && pasted == null) {
                item(key = "yt-head") {
                    SectionTitle("Lagu populer")
                    if (prefs?.youtubeAgreed == false) YouTubeConsent()
                    else if (!ready) YouTubeKeyHint()
                    else if (state.query.isNotEmpty()) Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        val kind = (feed.ask as? VideoAsk.Search)?.kind
                        for ((k, name) in listOf(Kind.SONGS to "Lagu", Kind.VIDEOS to "Video", Kind.PLAYLISTS to "Playlist publik"))
                            FilterChip(kind == k, { vm.videos.load(VideoAsk.Search(state.query, k)) }, { Text(name) })
                    }
                    if (ready) TextButton({ actions.go("youtube") }, Modifier.padding(horizontal = 8.dp)) { Text("Trending dan jelajahi") }
                }
                videos(feed, vm.videos, state.query)
            }
            if (filter == null && without) item(key = "yt-spent") {
                val browser = LocalUriHandler.current
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Ini hasil dari sumber lain. Pencarian lagu populer kembali sekitar pukul 15.00 WIB.", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ browser.openUri("https://www.youtube.com/results?search_query=${enc(state.query)}") }) { Text("Cari di web") }
                }
            } else if (filter == null && youtube && state.query.isNotEmpty() && pasted == null) {
                item(key = "yt-head") {
                    SectionTitle("Lagu populer")
                    if (feed.ask == null) TextButton({ filter = Source.YOUTUBE }, Modifier.padding(horizontal = 8.dp)) { Text("Cari \"${state.query}\" di lagu populer") }
                }
                videos(feed, vm.videos, state.query, limit = 5)
                if (feed.videos.size > 5) item(key = "yt-all") {
                    TextButton({ filter = Source.YOUTUBE }, Modifier.padding(horizontal = 8.dp)) { Text("Semua lagu populer") }
                }
            }
            // A source that is down is no reason to alarm anyone while others have songs.
            val broken = shown.filterValues { it.error != null }.keys
            val enough = filter == null && (tracks.isNotEmpty() || feed.videos.isNotEmpty())
            if (!enough) shown.forEach { (source, answer) ->
                if (answer.error != null) item(key = "e$source") {
                    Row(
                        Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    ) {
                        Text("${source.label}: ${answer.error}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        TextButton({ vm.retry(source) }) { Text("Coba lagi") }
                    }
                }
            }
            val artists = shown.values.flatMap { it.first.artists }
            if (artists.isNotEmpty()) item(key = "artists") {
                SectionTitle("Artis")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(artists, { it.id }) { CoverCard(it.name, "", it.artwork, it.id, 96.dp, round = true) { actions.artist(it) } }
                }
            }
            val albums = shown.values.flatMap { it.first.albums }
            if (albums.isNotEmpty()) item(key = "albums") {
                SectionTitle("Album dan playlist")
                LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(albums, { "${it.source}${it.id}" }) { CoverCard(it.title, "${it.subtitle} · ${it.source.label}", it.artwork, it.id, 132.dp) { actions.album(it) } }
                }
            }
            if (tracks.isNotEmpty()) item(key = "songs") { SectionTitle("Lagu", "Tetap berbunyi saat layar mati") }
            itemsIndexed(tracks, { _, t -> t.key }) { i, t -> TrackRow(t) { actions.link.play(tracks, i) } }
            if (enough && broken.isNotEmpty()) item(key = "broken") {
                Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Text("Belum menjawab: ${broken.joinToString { it.label }}", Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ broken.forEach(vm::retry) }) { Text("Coba lagi") }
                }
            }
            if (loading) item(key = "loading") { LoadingRows(if (tracks.isEmpty()) 6 else 2) }
            else if (tracks.isNotEmpty()) item(key = "more") { LaunchedEffect(tracks.size, filter) { vm.more(filter) } }
            else if (!only && shown.isNotEmpty() && albums.isEmpty() && artists.isEmpty() && shown.values.all { it.error == null }) item(key = "none") {
                Notice(R.drawable.ic_search, "Tidak ada hasil untuk \"${state.query}\"", "Coba kata lain atau periksa ejaannya.")
            }
        }
    }
}
