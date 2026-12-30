package com.kmusic.app.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Found
import com.kmusic.app.data.Playlist
import com.kmusic.app.data.PlaylistInfo
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import com.kmusic.app.data.formatDuration
import com.kmusic.app.data.userMessage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

/** Loads once and keeps the answer while the screen is on the back stack. */
class LoadVm(private val fetch: suspend () -> Found) : ViewModel() {
    val state = MutableStateFlow<Result<Found>?>(null)
    init { load() }
    fun load() {
        state.value = null
        viewModelScope.launch { state.value = attempt { fetch() } }
    }
}

/** Album, playlist of a source, artist and genre pages share this one layout. */
@Composable
fun RemoteList(title: String, subtitle: String, art: String, round: Boolean, numbered: Boolean, onBack: () -> Unit, fetch: suspend () -> Found) {
    val vm = viewModel { LoadVm(fetch) }
    val result by vm.state.collectAsStateWithLifecycle()
    val actions = LocalActions.current
    val browser = LocalUriHandler.current
    val found = result?.getOrNull()
    LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), contentPadding = screenPadding()) {
        item(key = "head") {
            ScreenTitle("", onBack)
            Row(Modifier.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(art, title, Modifier.size(if (round) 104.dp else 132.dp), if (round) androidx.compose.foundation.shape.CircleShape else CardShape)
                Column(Modifier.padding(start = 16.dp)) {
                    Text(title, style = MaterialTheme.typography.headlineSmall, maxLines = 4, overflow = TextOverflow.Ellipsis)
                    if (subtitle.isNotEmpty()) Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    val first = found?.tracks?.firstOrNull()
                    if (first != null) Text(
                        "${found.tracks.size} lagu · ${formatDuration(found.tracks.sumOf { it.durationMs })}",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.outline,
                    )
                    if (first != null && !round && first.source == Source.ARCHIVE) Text(
                        first.license, Modifier.clickable(onClickLabel = "Buka halaman sumber") { browser.openUri(first.pageUrl) }.padding(vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            PlayButtons(found?.tracks.orEmpty())
        }
        when {
            result == null -> item { LoadingRows() }
            found == null -> item {
                Notice(R.drawable.ic_cloud_off, "Belum bisa dimuat", result?.exceptionOrNull()?.userMessage().orEmpty(), "Coba lagi", vm::load)
            }
            found.tracks.isEmpty() && found.albums.isEmpty() -> item {
                Notice(R.drawable.ic_album, "Tidak ada lagu yang bisa diputar", "Sumbernya tidak menyediakan audio bebas untuk halaman ini.")
            }
            else -> {
                if (found.albums.isNotEmpty()) item(key = "albums") {
                    SectionTitle("Album")
                    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(found.albums, { it.id }) { CoverCard(it.title, "", it.artwork, it.id, 132.dp) { actions.album(it) } }
                    }
                    if (found.tracks.isNotEmpty()) SectionTitle("Lagu")
                }
                itemsIndexed(found.tracks, { i, t -> "$i${t.key}" }) { i, t ->
                    TrackRow(t, number = if (numbered) i + 1 else null, showSource = false) { actions.link.play(found.tracks, i) }
                }
            }
        }
    }
}

private enum class Shelf(val label: String) { LIKED("Disukai"), PLAYLISTS("Playlist"), RECENT("Riwayat"), LOCAL("File lokal") }

@Composable
fun LibraryScreen() {
    val app = LocalContext.current.app
    val dao = app.library.dao
    val actions = LocalActions.current
    var shelf by rememberSaveable { mutableStateOf(Shelf.LIKED) }
    val tracks by remember(shelf) {
        when (shelf) { Shelf.LIKED -> dao.liked(); Shelf.LOCAL -> dao.local(); else -> dao.recent(100) }
    }.collectAsStateWithLifecycle(null)
    val playlists by dao.playlists().collectAsStateWithLifecycle(emptyList())
    var naming by remember { mutableStateOf(false) }
    var clearing by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty()) app.scope.launch {
            val n = app.library.importFiles(uris)
            app.messages.emit(if (n == uris.size) "$n lagu ditambahkan" else "$n dari ${uris.size} file ditambahkan. Sisanya tidak terbaca atau melewati batas Android")
        }
    }

    LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), contentPadding = screenPadding()) {
        item(key = "head") {
            ScreenTitle("Koleksi") {
                when (shelf) {
                    Shelf.PLAYLISTS -> Tap(R.drawable.ic_add, "Buat playlist") { naming = true }
                    Shelf.LOCAL -> Tap(R.drawable.ic_add, "Tambah file musik") { picker.launch(arrayOf("audio/*")) }
                    Shelf.RECENT -> if (!tracks.isNullOrEmpty()) Tap(R.drawable.ic_delete, "Hapus riwayat") { clearing = true }
                    Shelf.LIKED -> {}
                }
            }
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Shelf.entries) { FilterChip(shelf == it, { shelf = it }, { Text(it.label) }) }
            }
        }
        if (shelf == Shelf.PLAYLISTS) {
            if (playlists.isEmpty()) item {
                Notice(R.drawable.ic_playlist_play, "Belum ada playlist", "Kumpulkan lagu dari sumber mana pun dalam satu daftar.", "Buat playlist") { naming = true }
            }
            items(playlists, { it.id }) { p -> PlaylistRow(p) { actions.go("playlist?id=${p.id}") } }
            return@LazyColumn
        }
        val list = tracks ?: return@LazyColumn
        if (list.isEmpty()) item {
            when (shelf) {
                Shelf.LIKED -> Notice(R.drawable.ic_favorite, "Belum ada lagu yang disukai", "Tekan ikon hati saat memutar lagu, lagunya akan muncul di sini.")
                Shelf.LOCAL -> Notice(R.drawable.ic_folder_open, "Putar lagu dari HP-mu", "Kmusic hanya membuka file yang kamu pilih.", "Pilih file") { picker.launch(arrayOf("audio/*")) }
                else -> Notice(R.drawable.ic_history, "Belum ada riwayat", "Lagu yang kamu putar lebih dari lima detik tercatat di sini, hanya di HP ini.")
            }
        } else item(key = "play") { PlayButtons(list) }
        itemsIndexed(list, { _, t -> t.key }) { i, t ->
            TrackRow(t, trailing = if (shelf != Shelf.LOCAL) null else ({
                Tap(R.drawable.ic_delete, "Hapus ${t.title} dari daftar", MaterialTheme.colorScheme.onSurfaceVariant, 20.dp) {
                    app.scope.launch { app.library.removeLocal(t) }
                }
            })) { actions.link.play(list, i) }
        }
    }
    if (naming) NameDialog("Playlist baru", "", { naming = false }) { name ->
        app.scope.launch { dao.savePlaylist(Playlist(name = name, createdAt = System.currentTimeMillis())) }
    }
    if (clearing) Confirm("Hapus riwayat?", "Daftar putar dan rekomendasi dimulai dari awal.", "Hapus", { clearing = false }) {
        app.scope.launch { dao.clearPlays() }
    }
}

@Composable
fun PlaylistRow(p: PlaylistInfo, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 72.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Cover(p.artwork.orEmpty(), p.name, Modifier.size(56.dp))
    Spacer(Modifier.width(12.dp))
    Column(Modifier.weight(1f)) {
        Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${p.count} lagu", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun PlaylistScreen(id: Long, onBack: () -> Unit) {
    val app = LocalContext.current.app
    val dao = app.library.dao
    val link = LocalActions.current.link
    val info = dao.playlists().collectAsStateWithLifecycle(emptyList()).value.find { it.id == id }
    val tracks by remember(id) { dao.playlistTracks(id) }.collectAsStateWithLifecycle(emptyList())
    var dialog by remember { mutableIntStateOf(0) }
    LazyColumn(Modifier.fillMaxSize().padding(sideInsets()), contentPadding = screenPadding()) {
        item(key = "head") {
            ScreenTitle(info?.name.orEmpty(), onBack) {
                Tap(R.drawable.ic_edit, "Ganti nama") { dialog = 1 }
                Tap(R.drawable.ic_delete, "Hapus playlist") { dialog = 2 }
            }
            if (tracks.isEmpty()) Notice(R.drawable.ic_playlist_add, "Playlist ini masih kosong", "Buka pilihan lagu lalu tekan Tambah ke playlist.") else PlayButtons(tracks)
        }
        itemsIndexed(tracks, { _, t -> t.key }) { i, t ->
            TrackRow(t, trailing = {
                Tap(R.drawable.ic_close, "Keluarkan ${t.title}", MaterialTheme.colorScheme.onSurfaceVariant, 20.dp) { app.scope.launch { dao.removeFromPlaylist(id, t.key) } }
            }) { link.play(tracks, i) }
        }
    }
    when (dialog) {
        1 -> NameDialog("Ganti nama", info?.name.orEmpty(), { dialog = 0 }) { app.scope.launch { dao.renamePlaylist(id, it) } }
        2 -> Confirm("Hapus playlist ini?", "Lagunya tetap ada di tempat lain di Koleksi.", "Hapus", { dialog = 0 }) {
            onBack()
            app.scope.launch { dao.deletePlaylist(id) }
        }
    }
}

@Composable
fun NameDialog(title: String, start: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var name by rememberSaveable { mutableStateOf(start) }
    AlertDialog(
        onClose, title = { Text(title) },
        text = { OutlinedTextField(name, { name = it.take(60) }, label = { Text("Nama") }, singleLine = true) },
        confirmButton = { TextButton({ onSave(name.trim()); onClose() }, enabled = name.isNotBlank()) { Text("Simpan") } },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}

@Composable
fun Confirm(title: String, body: String, action: String, onClose: () -> Unit, onYes: () -> Unit) = AlertDialog(
    onClose, title = { Text(title) }, text = { Text(body) },
    confirmButton = { TextButton({ onClose(); onYes() }) { Text(action, color = MaterialTheme.colorScheme.error) } },
    dismissButton = { TextButton(onClose) { Text("Batal") } },
)

fun albumRoute(a: com.kmusic.app.data.Album) =
    "album?source=${a.source}&id=${Uri.encode(a.id)}&title=${Uri.encode(a.title)}&sub=${Uri.encode(a.subtitle)}&art=${Uri.encode(a.artwork)}"

fun artistRoute(a: com.kmusic.app.data.Artist) =
    "artist?source=${a.source}&id=${Uri.encode(a.id)}&title=${Uri.encode(a.name)}&art=${Uri.encode(a.artwork)}"
