package com.kmusic.app.ui

import com.kmusic.app.studio.stillAt
import com.kmusic.app.studio.LyricStyle
import com.kmusic.app.studio.Look
import com.kmusic.app.studio.Lengths
import com.kmusic.app.player.HOLD
import com.kmusic.app.player.PlayerLink
import com.kmusic.app.data.toTrack
import com.kmusic.app.data.toLrc
import com.kmusic.app.data.timed
import com.kmusic.app.data.spread
import com.kmusic.app.data.sharp
import com.kmusic.app.data.songName
import com.kmusic.app.data.soundAllowed
import com.kmusic.app.data.parseLyrics
import com.kmusic.app.data.formatDuration
import com.kmusic.app.data.clipLines
import com.kmusic.app.data.Source
import com.kmusic.app.data.LyricLine
import androidx.compose.ui.semantics.Role
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.material3.Checkbox
import androidx.compose.foundation.selection.toggleable
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.DocumentsContract
import android.provider.Settings.Global
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickMultipleVisualMedia
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.kmusic.app.App
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import com.kmusic.app.data.userMessage
import com.kmusic.app.studio.Effect
import com.kmusic.app.studio.Format
import com.kmusic.app.studio.Shape
import com.kmusic.app.studio.StudioFont
import com.kmusic.app.studio.StudioRenderer
import com.kmusic.app.studio.StudioSpec
import com.kmusic.app.studio.Template
import com.kmusic.app.studio.Theme
import com.kmusic.app.studio.blankCover
import com.kmusic.app.studio.exportImage
import com.kmusic.app.studio.exportVideo
import com.kmusic.app.studio.envelope
import com.kmusic.app.studio.loadPart
import com.kmusic.app.studio.toAac
import com.kmusic.app.studio.Pcm
import com.kmusic.app.studio.saveToGallery
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File

/** Where the movement of the design comes from. */
enum class Beat(val label: String) {
    NONE(""), LISTENING("Menganalisis lagu"), REAL("Bergerak mengikuti lagu asli"), TEMPO("Bergerak mengikuti tempo lagu"),
    SAMPLE("Lagu dikenali, bergerak mengikuti cuplikan resminya"),
    SOFT("Lagu tidak bisa dianalisis, gerakannya memakai irama umum"),
}

data class StudioState(
    val spec: StudioSpec = StudioSpec(), val photo: Bitmap? = null, val track: Track? = null, val beat: Beat = Beat.NONE,
    /** The whole song's lyrics, and the ones shown in this clip as the user sees and edits them. */
    val song: List<LyricLine> = emptyList(), val words: String = "", val seeking: Boolean = false,
    /** Pictures the user chose for the frame with albums around the photo. */
    val albums: List<Bitmap> = emptyList(),
    /** A file of the user that gives the song its sound, and whether the video will have sound at all. */
    val sound: Uri? = null, val voiced: Boolean = false,
    val renderer: StudioRenderer? = null, val opening: Boolean = false, val exporting: Float? = null,
)

class StudioVm(private val app: App) : ViewModel() {
    val state = MutableStateFlow(StudioState())
    private var cover: Bitmap? = null
    private var envelope: FloatArray? = null
    private var voice: Pcm? = null
    private var listening: Job? = null
    private var export: Job? = null

    /** Without a photo of the user the cover of the song is the picture. */
    private val picture get() = state.value.photo ?: cover ?: if (state.value.track == null) null else blankCover(0xFF6A4A7A.toInt())

    fun edit(change: (StudioSpec) -> StudioSpec) = state.update { it.copy(spec = change(it.spec)) }

    private suspend fun bitmap(data: Any, size: Int): Bitmap? {
        val request = ImageRequest.Builder(app).data(data).size(size).allowHardware(false)
            .diskCachePolicy(if ("ytimg.com" in data.toString()) CachePolicy.DISABLED else CachePolicy.ENABLED).build()
        return (SingletonImageLoader.get(app).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
    }

    private suspend fun artwork(track: Track): Bitmap? {
        val record = attempt { app.library.release(track) }.getOrNull()?.cover.orEmpty()
        return listOf(record, sharp(track.artwork), track.artwork).filter { it.isNotEmpty() }.distinct().firstNotNullOfOrNull { bitmap(it, 720) }
    }

    /** Fewer than four chosen pictures are shown more than once. */
    private suspend fun renderer(photo: Bitmap): StudioRenderer {
        val all = state.value.albums
        return withContext(Dispatchers.Default) { StudioRenderer(app, photo, cover, envelope, if (all.isEmpty()) all else List(4) { all[it % all.size] }) }
    }

    fun albums(uris: List<Uri>) {
        viewModelScope.launch {
            val found = uris.take(4).mapNotNull { bitmap(it, 720) }
            if (found.size < uris.size) app.messages.emit("Sebagian foto tidak bisa dibuka")
            state.update { it.copy(albums = found) }
            refresh()
        }
    }

    private suspend fun refresh() {
        val photo = picture ?: return
        val renderer = renderer(photo)
        state.update { it.copy(renderer = renderer) }
    }

    fun open(uri: Uri) {
        viewModelScope.launch {
            state.update { it.copy(opening = true) }
            // 1440 px is enough for the 1080 px output and keeps memory near 8 MB.
            val photo = bitmap(uri, 1440)
            state.update {
                // The lyric video shows only the cover, so a first photo asks for a frame that shows it.
                val spec = if (photo != null && it.photo == null && it.spec.template == Template.LYRIC_VIDEO) it.spec.with(Template.DARK_GLASS) else it.spec
                it.copy(opening = false, photo = photo ?: it.photo, spec = spec.copy(zoom = 1f, photoX = 0f, photoY = 0f))
            }
            if (photo == null) app.messages.emit("Foto ini tidak bisa dibuka") else refresh()
        }
    }

    fun choose(track: Track) {
        cover = null
        state.update {
            it.copy(
                track = track, song = emptyList(), words = "", sound = null,
                // Intros are often quiet; half a minute in, the song has usually started.
                spec = it.spec.copy(
                    title = if (track.source == Source.YOUTUBE) songName(track.title) else track.title, artist = track.artist, durationMs = track.durationMs, bpm = track.bpm,
                    startMs = if (track.durationMs > 60_000) 30_000 else 0, lyrics = emptyList(),
                ),
            )
        }
        viewModelScope.launch {
            artwork(track).let { if (state.value.track == track) cover = it }
            refresh()
        }
        listen()
        loadLyrics(fresh = true)
    }

    /** Measures the loudness of the chosen part. */
    fun listen() {
        val track = state.value.track ?: return
        listening?.cancel()
        envelope = null
        voice = null
        state.update { it.copy(beat = Beat.LISTENING, voiced = false) }
        listening = viewModelScope.launch {
            val spec = state.value.spec
            val file = state.value.sound
            suspend fun part(from: Track, startMs: Long) = withTimeoutOrNull(25_000) { attempt { loadPart(app, from, startMs, spec.seconds) }.getOrNull() }
            fun at(url: String) = track.copy(streamUrl = url, lowUrl = "")
            val real = part(if (file != null) at(file.toString()) else track, spec.startMs)
            if (file != null && real == null) app.messages.emit("Bagian ini tidak terbaca dari file itu. Pilih file atau bagian lain")
            envelope = real?.envelope()
            var beat = if (envelope != null) Beat.REAL else if (track.bpm > 0) Beat.TEMPO else Beat.SOFT
            if (real == null) attempt { app.library.release(track) }.getOrNull()?.preview?.let { url ->
                envelope = part(at(url), 5_000)?.envelope()
                if (envelope != null) beat = Beat.SAMPLE
            }
            voice = real.takeIf { file != null || track.soundAllowed }
            state.update { it.copy(beat = beat, voiced = voice != null) }
            refresh()
        }
    }

    /** The user's own file of this song, for songs whose source keeps its sound to itself. */
    fun hear(file: Uri?) {
        state.update { it.copy(sound = file) }
        listen()
    }

    /** For a [fresh] song the clip starts where somebody sings. */
    fun loadLyrics(fresh: Boolean = false) {
        val track = state.value.track ?: return
        state.update { it.copy(seeking = true) }
        viewModelScope.launch {
            val song = parseLyrics(attempt { app.library.lyrics(track) }.getOrDefault(""))
            if (state.value.track != track) return@launch
            state.update { it.copy(song = song, seeking = false) }
            val spec = state.value.spec
            val sung = if (fresh && song.timed) song.firstOrNull { it.at >= spec.startMs && it.text.isNotEmpty() } else null
            if (sung != null) { part(startMs = sung.at - 700); listen() }
            else if (song.isNotEmpty() && !song.timed && state.value.words.isEmpty()) write(song.take(spec.seconds / 3).joinToString("\n") { it.text })
            else part()
        }
    }

    /** Moves the clip through the song; timed lyrics move along. */
    fun part(startMs: Long = state.value.spec.startMs, seconds: Int = state.value.spec.seconds) = state.update { old ->
        val start = startMs.coerceIn(0, (old.spec.durationMs - seconds * 1000L).coerceAtLeast(0))
        val lines = if (old.song.timed) clipLines(old.song, start, seconds * 1000L) else spread(old.words.sung(), seconds * 1000L)
        old.copy(words = if (old.song.timed) lines.joinToString("\n") { it.text } else old.words, spec = old.spec.copy(startMs = start, seconds = seconds, lyrics = lines))
    }

    fun write(value: String) = state.update { old ->
        val words = value.take(400)
        val lines = words.sung()
        val before = old.spec.lyrics.filter { it.text.isNotEmpty() }
        // Correcting a word keeps the times; another number of lines needs new ones.
        val timed = if (lines.size == before.size) before.zip(lines) { l, t -> l.copy(text = t) } else spread(lines, old.spec.seconds * 1000L)
        old.copy(words = words, spec = old.spec.copy(lyrics = timed))
    }

    private fun String.sung() = lines().map { it.trim() }.filter { it.isNotEmpty() }

    /** Makes the file, then hands it to [done] on the main thread. */
    fun export(format: Format, done: suspend (File) -> Unit) {
        val now = state.value
        val photo = picture ?: return
        if (now.exporting != null) return
        export = viewModelScope.launch {
            state.update { it.copy(exporting = 0f) }
            val file = File(app.cacheDir, "studio").apply { mkdirs() }.resolve("Kmusic_${System.currentTimeMillis()}.${format.ext}")
            attempt {
                val renderer = renderer(photo)
                if (format == Format.MP4) exportVideo(renderer, now.spec, withContext(Dispatchers.Default) { voice?.toAac() }, file) { p -> state.update { it.copy(exporting = p) } }
                else exportImage(renderer, now.spec, now.spec.stillAt(), format, file)
                done(file)
            }.onFailure {
                file.delete()
                app.messages.emit("Ekspor gagal: ${it.userMessage()}")
            }
        }.also { job -> job.invokeOnCompletion { state.update { it.copy(exporting = null) } } }
    }

    fun cancel() { export?.cancel() }

    /** Android 8 and 9: the place is chosen first, so leaving the screen or a restart cannot lose a finished file. */
    fun saveTo(uri: Uri, format: Format) {
        if (picture == null || state.value.exporting != null) {
            runCatching { DocumentsContract.deleteDocument(app.contentResolver, uri) }
            app.messages.tryEmit("Belum tersimpan. Pilih lagunya lagi lalu ulangi")
            return
        }
        export(format) { file ->
            withContext(Dispatchers.IO) { app.contentResolver.openOutputStream(uri)!!.use { o -> file.inputStream().use { it.copyTo(o) } } }
            app.messages.emit("Tersimpan")
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun StudioScreen(native: Track?, link: PlayerLink) {
    val context = LocalContext.current
    val app = context.app
    val vm = viewModel { StudioVm(app) }
    val state by vm.state.collectAsStateWithLifecycle()
    val spec = state.spec
    val calm = LocalCalm.current
    var choosing by remember { mutableStateOf(false) }
    val video = app.videos.now?.takeIf { !it.playlist }
    val playing = video?.toTrack() ?: native
    val sent by app.forStudio.collectAsStateWithLifecycle()
    LaunchedEffect(sent) { sent?.let { vm.choose(it); app.forStudio.value = null } }
    var moving by remember(calm) { mutableStateOf(!calm && Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) > 0f) }
    // The design and the real song run together: the song repeats the chosen part and the picture follows its position.
    var together by remember(state.track?.key) { mutableStateOf(false) }
    val heard = playing != null && playing.key == state.track?.key
    val position = { if (video != null) app.videos.position.toLong() else link.position }
    fun goTo(ms: Long) { if (video != null) app.videos.wish = ms.toInt() else link.seek(ms) }
    LaunchedEffect(together && heard, spec.startMs, spec.seconds) {
        if (!together || !heard) return@LaunchedEffect
        delay(400) // the slider may still be moving
        while (true) {
            // YouTube's player jumps to whole seconds, so a little before the start is good enough.
            if ((video == null || app.videos.playing) && position() !in spec.startMs - 1_500 until spec.startMs + spec.seconds * 1000L) { goTo(spec.startMs); delay(1_500) }
            delay(100)
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::open) }
    val albums = rememberLauncherForActivityResult(PickMultipleVisualMedia(4)) { uris -> if (uris.isNotEmpty()) vm.albums(uris) }
    val sounds = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::hear) }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    Column(Modifier.fillMaxSize().padding(sideInsets()).verticalScroll(rememberScrollState()).padding(screenPadding())) {
        ScreenTitle("Studio") {
            TextButton(pick) { Text(if (state.photo == null) "Pilih foto" else "Ganti foto") }
        }
        val renderer = state.renderer
        if (renderer == null) {
            if (state.opening) Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else Notice(R.drawable.ic_lyrics, "Mulai dari satu lagu", "Sampul album dan liriknya langsung menjadi video. Mau memakai fotomu sendiri? Tekan Pilih foto di atas.", "Pilih lagu") { choosing = true }
        } else {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Preview(renderer, spec, moving, if (together && heard) position else null, vm) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center) {
                TextButton({ moving = !moving }) { Text(if (moving) "Jeda animasi" else "Putar animasi") }
                Shape.entries.forEach { s -> FilterChip(spec.shape == s, { vm.edit { it.copy(shape = s) } }, { Text(s.label) }, Modifier.padding(start = 8.dp)) }
            }
        }

        val song = state.track
        if (renderer != null && song != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OutlinedButton({
                if (together) { if (video != null) app.videos.wish = HOLD else link.pause() }
                else {
                    moving = true
                    if (!heard) { link.play(listOf(song)); app.videos.open = false }
                    else { goTo(spec.startMs); if (video == null && !link.state.value.playing) link.toggle() }
                }
                together = !together
            }) { Text(if (together) "Hentikan lagu" else "Dengarkan dengan lagunya") }
        }

        SectionTitle("Lagu", state.beat.label)
        Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (renderer != null) OutlinedButton({ choosing = true }) { Text(if (state.track == null) "Pilih lagu" else "Ganti lagu") }
            if (playing != null && playing.key != state.track?.key) TextButton({ vm.choose(playing) }) { Text("Pakai yang sedang diputar") }
        }
        if (state.track != null && state.beat != Beat.LISTENING && (!state.voiced || state.sound != null)) Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            Text(
                if (state.voiced) "Video memakai suara dari file pilihanmu, mulai dari bagian lagu yang sama."
                else "Sumber lagu ini tidak mengizinkan suaranya disalin, jadi videonya tersimpan tanpa suara. Pilih file lagunya dari HP, atau tambahkan lagu resminya di TikTok atau Instagram mulai ${formatDuration(spec.startMs)}.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row {
                TextButton({ sounds.launch(arrayOf("audio/*", "application/ogg")) }) { Text(if (state.sound == null) "Pilih file suara" else "Ganti file suara") }
                if (state.sound != null) TextButton({ vm.hear(null) }) { Text("Lepas file suara") }
            }
        }
        OutlinedTextField(
            spec.title, { v -> vm.edit { it.copy(title = v.take(80)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
            label = { Text("Judul lagu") }, singleLine = true,
        )
        OutlinedTextField(
            spec.artist, { v -> vm.edit { it.copy(artist = v.take(80)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
            label = { Text("Nama artis") }, singleLine = true,
        )

        PartSection(state, vm, if (heard) position else null)
        LyricsSection(state, vm)

        SectionTitle("Bingkai")
        Chips(Template.entries, spec.template, { it.label }) { t -> vm.edit { it.with(t) } }
        if (spec.template == Template.LYRIC_VIDEO) {
            SectionTitle("Tema")
            LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(Theme.entries) { t ->
                    FilterChip(spec.theme == t, { vm.edit { it.with(t) } }, { Text(t.label) }, leadingIcon = {
                        // The dot shows card and light, which a name alone cannot.
                        val card = Color((if (t.panel == 0L) 0xFF7A8C6E else t.panel).toInt()).compositeOver(Color(t.shade.toInt())).copy(alpha = 1f)
                        Box(Modifier.size(20.dp).clip(CircleShape).background(card).border(3.dp, Color((if (t.warm == 0L) 0xFF6E6E72 else t.warm).toInt()), CircleShape))
                    })
                }
            }
            OutlinedTextField(
                spec.maker, { v -> vm.edit { it.copy(maker = v.take(40)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
                label = { Text("Nama pembuat, boleh kosong") }, singleLine = true,
            )
        }
        if (spec.template == Template.AROUND) {
            FlowRow(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ albums.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }) { Text("Ganti dengan foto lain") }
                if (state.albums.isNotEmpty()) TextButton({ vm.albums(emptyList()) }) { Text("Kembali ke sampul lagu") }
            }
            Text(
                if (state.albums.isNotEmpty()) "${state.albums.size} foto pilihanmu mengelilingi foto utama."
                else if (state.track == null) "Pilih lagunya dulu, lalu sampul albumnya mengelilingi fotomu." else "Sampul album lagu ini mengelilingi fotomu.",
                Modifier.padding(horizontal = 20.dp, vertical = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        SectionTitle("Nuansa foto")
        Chips(Look.entries, spec.look, { it.label }) { l -> vm.edit { it.copy(look = l) } }
        SectionTitle("Huruf dan warna")
        Chips(StudioFont.entries, spec.font, { it.label }) { f -> vm.edit { it.copy(font = f) } }
        LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
            items(Swatches) { (name, argb) ->
                val on = spec.accent == argb
                Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Pilih warna") { vm.edit { it.copy(accent = argb) } }.semantics { contentDescription = if (on) "$name, dipilih" else name }, contentAlignment = Alignment.Center) {
                    Box(Modifier.size(if (on) 36.dp else 30.dp).clip(CircleShape).background(Color(argb)).border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline, CircleShape))
                }
            }
        }
        SectionTitle("Efek")
        FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // The card has no reflection to switch on.
            (if (spec.template == Template.LYRIC_VIDEO) Effect.entries - Effect.REFLECTION else Effect.entries).forEach { e ->
                FilterChip(e in spec.effects, { vm.edit { it.copy(effects = if (e in it.effects) it.effects - e else it.effects + e) } }, { Text(e.label) })
            }
        }
        if (spec.template != Template.LYRIC_VIDEO) {
            SectionTitle("Posisi", "Foto juga bisa digeser langsung di pratinjau")
            Adjust("Perbesar foto", spec.zoom, 1f..3f) { v -> vm.edit { it.copy(zoom = v) } }
            Adjust("Foto kiri dan kanan", spec.photoX, -1f..1f) { v -> vm.edit { it.copy(photoX = v) } }
            Adjust("Foto atas dan bawah", spec.photoY, -1f..1f) { v -> vm.edit { it.copy(photoY = v) } }
            Adjust("Tinggi teks", spec.textY, -1f..1f) { v -> vm.edit { it.copy(textY = v) } }
        }

        if (renderer != null) ExportSection(state, vm)
    }
    if (choosing) ModalBottomSheet({ choosing = false }, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        val finder = viewModel { SearchVm(app) }
        val found by finder.state.collectAsStateWithLifecycle()
        val videos by finder.videos.state.collectAsStateWithLifecycle()
        var text by rememberSaveable { mutableStateOf("") }
        val recent by app.library.dao.recent(50).collectAsStateWithLifecycle(emptyList())
        val liked by app.library.dao.liked().collectAsStateWithLifecycle(emptyList())
        val local by app.library.dao.local().collectAsStateWithLifecycle(emptyList())
        val all = (recent + liked + local).distinctBy { it.key }
        Text("Pilih lagu", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), label = { Text("Cari judul atau artis") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { defaultKeyboardAction(ImeAction.Done); finder.search(text) }),
        )
        // Popular songs first; an emptied field brings the user's own songs back.
        val hits = (videos.videos.filter { !it.playlist }.map { it.toTrack() } + found.answers.values.flatMap { it.tracks }).distinctBy { it.key }
        val searching = text.isNotBlank() && found.query.isNotEmpty()
        val busy = videos.loading || found.answers.values.any { it.loading }
        if (searching && busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(horizontal = 20.dp).semantics { contentDescription = "Mencari lagu" })
        if (searching && !busy && hits.isEmpty()) Notice(R.drawable.ic_search, "Lagu tidak ditemukan", videos.error ?: "Coba judul dan nama artisnya saja.")
        if (!searching && all.isEmpty()) Notice(R.drawable.ic_search, "Cari lagunya", "Lagu yang pernah kamu putar atau sukai juga muncul di sini.")
        LazyColumn {
            items(if (searching) hits else all, { it.key }) { t -> TrackRow(t, trailing = {}) { vm.choose(t); choosing = false } }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}

@Composable
private fun PartSection(state: StudioState, vm: StudioVm, position: (() -> Long)?) {
    val spec = state.spec
    val end = spec.startMs + spec.seconds * 1000L
    SectionTitle("Bagian lagu", if (spec.durationMs > 0) "${formatDuration(spec.startMs)} sampai ${formatDuration(end)}" else "Panjang klip dalam detik")
    Chips(Lengths, spec.seconds, { "$it detik" }) { vm.part(seconds = it); vm.listen() }
    val room = spec.durationMs - spec.seconds * 1000L
    if (room > 0) Slider(
        spec.startMs.toFloat().coerceIn(0f, room.toFloat()), { vm.part(startMs = it.toLong()) }, Modifier.padding(horizontal = 20.dp).semantics { contentDescription = "Mulai bagian lagu" },
        valueRange = 0f..room.toFloat(), onValueChangeFinished = vm::listen,
    )
    if (position != null) TextButton({ vm.part(startMs = position()); vm.listen() }, Modifier.padding(horizontal = 8.dp)) { Text("Mulai dari yang sedang terdengar") }
}

@Composable
private fun LyricsSection(state: StudioState, vm: StudioVm) {
    val app = LocalContext.current.app
    val spec = state.spec
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    SectionTitle("Lirik di foto")
    OutlinedTextField(
        state.words, vm::write, Modifier.fillMaxWidth().padding(horizontal = 20.dp), label = { Text("Lirik bagian ini") }, maxLines = 6,
        supportingText = { Text(
            if (state.seeking) "Mencari lirik"
            else if (state.track != null && state.song.isEmpty() && state.words.isEmpty()) "Lirik lagu ini belum ditemukan. Ketik atau tempel sendiri"
            else if (state.song.isNotEmpty() && !state.song.timed) "Lirik ini belum punya waktu. Pilih baris yang dinyanyikan di bagian ini"
            else if (state.song.timed) "Mengikuti waktu lagu. Geser bagian lagu untuk baris lain" else "Satu baris per kalimat, tampil bergantian selama ${spec.seconds} detik",
        ) },
    )
    FlowRow(Modifier.padding(horizontal = 8.dp)) {
        if (state.song.isNotEmpty() && !state.song.timed) TextButton({ picking = true }) { Text("Pilih baris dari lirik") }
        if (state.track != null) TextButton({ editing = true }) { Text(if (state.song.isEmpty()) "Tempel lirik lengkap" else "Ubah lirik lengkap") }
    }
    if (spec.lyrics.isNotEmpty()) {
        Chips(LyricStyle.entries, spec.lyricStyle, { it.label }) { l -> vm.edit { it.copy(lyricStyle = l) } }
        Adjust("Tinggi lirik", spec.lyricY, 0.1f..0.9f) { v -> vm.edit { it.copy(lyricY = v) } }
    }
    val track = state.track
    if (editing && track != null) {
        val text = if (state.song.timed) state.song.toLrc() else state.song.joinToString("\n") { it.text }
        LyricsEditor(track, text, { editing = false }) { v -> app.scope.launch { app.library.saveLyrics(track, v); vm.loadLyrics() } }
    }
    if (picking) LinePicker(state.song.map { it.text }, { picking = false }) { vm.write(it.joinToString("\n")) }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LinePicker(lines: List<String>, onClose: () -> Unit, onDone: (List<String>) -> Unit) {
    var on by remember { mutableStateOf(emptySet<Int>()) }
    ModalBottomSheet(onClose) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Pilih baris", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            Button({ onDone(on.sorted().map { lines[it] }); onClose() }, enabled = on.isNotEmpty()) { Text("Pakai ${on.size} baris") }
        }
        LazyColumn {
            items(lines.size) { i ->
                Row(
                    Modifier.fillMaxWidth().toggleable(i in on, enabled = i in on || on.size < 6, role = Role.Checkbox) { on = if (it) on + i else on - i }.heightIn(min = 52.dp).padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) { Checkbox(i in on, null, enabled = i in on || on.size < 6); Text(lines[i], Modifier.padding(start = 12.dp), style = MaterialTheme.typography.bodyLarge) }
            }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}

private val Swatches = listOf(
    "Kunyit" to 0xFFF2B84B, "Putih" to 0xFFFFFFFF, "Krem" to 0xFFE8D9B5, "Bata" to 0xFFD9542B, "Merah muda" to 0xFFFF5C8A,
    "Hijau" to 0xFF5BD68A, "Toska" to 0xFF38E1D6, "Biru" to 0xFF4DA3FF, "Hitam" to 0xFF171717,
).map { (n, c) -> n to c.toInt() }

@Composable
private fun <T> Chips(all: List<T>, selected: T, label: (T) -> String, onPick: (T) -> Unit) =
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(all) { FilterChip(it == selected, { onPick(it) }, { Text(label(it)) }) }
    }

@Composable
private fun Adjust(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onChange: (Float) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(140.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = range)
    }

@Composable
private fun Preview(renderer: StudioRenderer, spec: StudioSpec, moving: Boolean, song: (() -> Long)?, vm: StudioVm) {
    var seconds by remember { mutableFloatStateOf(1.6f) }
    val heard by rememberUpdatedState(song)
    val start by rememberUpdatedState(spec.startMs)
    val length by rememberUpdatedState(spec.seconds)
    val lifecycle = LocalLifecycleOwner.current
    if (moving) LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) withFrameNanos { now ->
                // 30 pictures a second look the same as the export and cost half of 60.
                if (now - last >= 32_000_000) {
                    val at = heard?.invoke()
                    // While the song is still loading the design moves on its own.
                    if (at != null && at in start - 1_500..start + length * 1000L + 500) seconds = ((at - start) / 1000f).coerceIn(0f, length - 0.01f)
                    else if (last != 0L) seconds = (seconds + ((now - last) / 1e9f).coerceAtMost(0.1f)) % length
                    last = now
                }
            }
        }
    }
    Canvas(
        Modifier.heightIn(max = 460.dp).aspectRatio(spec.shape.width.toFloat() / spec.shape.height, matchHeightConstraintsFirst = spec.shape == Shape.STORY)
            .clip(CardShape).semantics { contentDescription = "Pratinjau desain ${spec.template.label}" }
            .pointerInput(Unit) {
                detectDragGestures { change, by ->
                    change.consume()
                    vm.edit { it.copy(photoX = (it.photoX + by.x / size.width * 2).coerceIn(-1f, 1f), photoY = (it.photoY + by.y / size.height * 2).coerceIn(-1f, 1f)) }
                }
            },
    ) {
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), seconds, spec) }
    }
}

@Composable
private fun ExportSection(state: StudioState, vm: StudioVm) {
    val context = LocalContext.current
    val app = context.app
    var format by rememberSaveable { mutableStateOf(Format.PNG) }
    // Android 8 and 9 have no permission-free gallery; there the user picks the place.
    val place = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.saveTo(uri, format)
    }
    SectionTitle("Simpan", if (format == Format.MP4) if (state.voiced) "Video ${state.spec.seconds} detik dengan suara lagunya" else "Video ${state.spec.seconds} detik tanpa suara" else "Gambar ${state.spec.shape.width} x ${state.spec.shape.height}")
    Chips(Format.entries, format, { it.label }) { format = it }
    val progress = state.exporting
    if (progress != null) Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator({ progress }, Modifier.weight(1f).semantics { contentDescription = "Mengekspor" })
        TextButton(vm::cancel) { Text("Batal") }
    } else Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            if (Build.VERSION.SDK_INT >= 29) vm.export(format) { file ->
                saveToGallery(app, file, format)
                app.messages.emit("Tersimpan di galeri, folder Kmusic")
            } else place.launch("Kmusic.${format.ext}")
        }) { Text("Simpan ke galeri") }
        OutlinedButton({
            vm.export(format) { file ->
                if (!app.visible.value) return@export app.messages.emit("File siap. Tekan Bagikan sekali lagi")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(send, "Bagikan ke"))
            }
        }) { Glyph(R.drawable.ic_share, null, size = 18.dp); Spacer(Modifier.width(8.dp)); Text("Bagikan") }
    }
}
