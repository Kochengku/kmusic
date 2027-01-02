package com.kmusic.app.ui

import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.kmusic.app.app
import com.kmusic.app.data.LyricLine
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import com.kmusic.app.data.enc
import com.kmusic.app.data.parseLyrics
import com.kmusic.app.data.songName
import com.kmusic.app.data.timed
import com.kmusic.app.data.toLrc
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The words of a song: what the user pasted, otherwise what the artist or LRCLIB published.
 * Timed words follow the music; plain ones can be timed by tapping along once.
 */
@Composable
fun LyricsCard(track: Track, position: () -> Long, playing: Boolean, seek: (Long) -> Unit, modifier: Modifier = Modifier) {
    val library = LocalContext.current.app.library
    val app = LocalContext.current.app
    var version by remember { mutableIntStateOf(0) }
    // Null while looking.
    var found by remember(track.key, track.durationMs) { mutableStateOf<Result<String>?>(null) }
    // The old words stay until the new ones are read, so the page does not jump after saving.
    LaunchedEffect(track.key, track.durationMs, version) { found = attempt { library.lyrics(track) } }
    val text = found?.getOrNull().orEmpty()
    val lines = remember(text) { parseLyrics(text) }
    // The song being written about. The next one may start meanwhile; the words still belong to this one and must not get lost.
    var editing by rememberSaveable(stateSaver = TrackSaver) { mutableStateOf<Track?>(null) }
    // Times tapped so far, or null when nobody is tapping.
    var taps by remember(track.key) { mutableStateOf<List<Long>?>(null) }
    val view = remember { BringIntoViewRequester() }
    fun save(of: Track, value: String) { app.scope.launch { library.saveLyrics(of, value); version++ } }

    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Lirik", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (lines.isNotEmpty() && !lines.timed && taps == null) TextButton({ taps = emptyList(); seek(0) }) { Text("Cocokkan waktu") }
            if (found != null) TextButton({ taps = null; editing = track }) { Text(if (lines.isEmpty()) "Tambah lirik" else "Ubah") }
        }
        val done = taps
        // The button has to be under the thumb at once; the card usually starts below the edge.
        if (done != null) LaunchedEffect(Unit) { delay(150); view.bringIntoView() }
        when {
            found == null -> Text("Mencari lirik", style = MaterialTheme.typography.bodyMedium, color = Quiet)
            found?.isFailure == true -> {
                Text("Lirik belum bisa dimuat. Periksa internetmu.", style = MaterialTheme.typography.bodyMedium, color = Quiet)
                TextButton({ found = null; version++ }) { Text("Coba lagi") }
            }
            lines.isEmpty() -> Text("Lirik lagu ini belum ada di koleksi. Tempel sekali, lalu tersimpan di HP ini.", style = MaterialTheme.typography.bodyMedium, color = Quiet)
            done != null -> {
                Text("Tekan tombol tepat saat baris ini mulai dinyanyikan (${done.size + 1} dari ${lines.size})", style = MaterialTheme.typography.bodySmall, color = Quiet)
                Text(lines[done.size].text, Modifier.padding(vertical = 12.dp), style = MaterialTheme.typography.headlineSmall)
                lines.getOrNull(done.size + 1)?.let { Text(it.text, style = MaterialTheme.typography.bodyLarge, color = Quiet) }
                Row(Modifier.bringIntoViewRequester(view).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button({
                        val all = done + position()
                        if (all.size < lines.size) taps = all
                        else { taps = null; save(track, lines.mapIndexed { i, l -> LyricLine(all[i], l.text) }.toLrc()) }
                    }) { Text("Baris ini mulai") }
                    TextButton({ taps = done.dropLast(1) }, enabled = done.isNotEmpty()) { Text("Ulang satu") }
                    TextButton({ taps = null }) { Text("Batal") }
                }
            }
            lines.timed -> Follow(lines, position, playing, seek)
            else -> Text(lines.joinToString("\n") { it.text }, style = MaterialTheme.typography.bodyLarge)
        }
    }
    editing?.let { song -> LyricsEditor(song, text, { editing = null }) { save(song, it) } }
}

private val TrackSaver = Saver<Track?, String>({ it?.toJson() }, { Track.fromJson(it) })

/** The line being sung with its neighbours. */
@Composable
private fun Follow(lines: List<LyricLine>, position: () -> Long, playing: Boolean, seek: (Long) -> Unit) {
    var now by remember(lines) { mutableIntStateOf(-1) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(lines, playing, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do { val at = position(); now = lines.indexOfLast { it.at <= at }; delay(200) } while (playing)
        }
    }
    val first = (now - 1).coerceIn(0, (lines.size - 6).coerceAtLeast(0))
    lines.subList(first, minOf(first + 6, lines.size)).forEachIndexed { i, line ->
        val on = first + i == now
        val color by animateColorAsState(if (on) LocalContentColor.current else Quiet.copy(alpha = 0.72f), label = "line")
        Text(
            line.text.ifEmpty { "..." }, Modifier.fillMaxWidth().clickable(onClickLabel = "Putar dari baris ini") { seek(line.at) }.heightIn(min = 48.dp).padding(vertical = 8.dp),
            style = if (on) MaterialTheme.typography.titleLarge else MaterialTheme.typography.titleMedium, color = color,
        )
    }
}

@Composable
fun LyricsEditor(track: Track, start: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(start) }
    val browser = LocalUriHandler.current
    AlertDialog(
        onClose, title = { Text("Lirik lagu") },
        text = {
            Column {
                Text("Baris dengan waktu seperti [01:23.40] langsung mengikuti lagu. Tanpa waktu, cocokkan sendiri dengan mengetuk sambil mendengarkan.", style = MaterialTheme.typography.bodyMedium)
                TextButton({ browser.openUri("https://www.google.com/search?q=${enc("lirik ${songName(track.title)} ${track.artist}")}") }) { Text("Cari lirik di web") }
                OutlinedTextField(value, { value = it }, Modifier.fillMaxWidth(), label = { Text("Tempel lirik di sini") }, minLines = 5, maxLines = 10)
            }
        },
        confirmButton = { TextButton({ onSave(value); onClose() }) { Text("Simpan") } },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}
