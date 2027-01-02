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
import com.kmusic.app.data.Release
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
import android.util.Log
import android.provider.DocumentsContract
import android.provider.Settings.Global
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.text.input.InputTransformation
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.maxLength
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.platform.LocalView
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
import com.kmusic.app.studio.AlbumCard
import com.kmusic.app.studio.CardStyle
import com.kmusic.app.studio.LIVE_SECONDS
import com.kmusic.app.studio.Layout
import com.kmusic.app.studio.MAX_SEATS
import com.kmusic.app.studio.Motion
import com.kmusic.app.studio.People
import com.kmusic.app.studio.exportLive
import com.kmusic.app.studio.findPeople
import com.kmusic.app.studio.videoBits
import com.kmusic.app.studio.Kind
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
import kotlinx.coroutines.flow.first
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
    /** The album box being edited, and the people cut out of the photo; [cutting] while that is being done. */
    val picked: Int? = null, val front: Bitmap? = null, val cutting: Boolean = false,
    /** A file of the user that gives the song its sound, and whether the video will have sound at all. */
    val sound: Uri? = null, val voiced: Boolean = false,
    /** Where that sound comes from when it is not [track] itself. The preview plays it too, so both are alike. */
    val from: Track? = null,
    val renderer: StudioRenderer? = null, val opening: Boolean = false, val exporting: Float? = null,
)

class StudioVm(private val app: App) : ViewModel() {
    val state = MutableStateFlow(StudioState())
    val lyricInput = TextFieldState()

    init {
        // The IME owns the edit buffer. Rendering can lag behind without feeding stale text back.
        viewModelScope.launch {
            snapshotFlow { lyricInput.text.toString() }.collect { value ->
                if (value == lyricInput.text.toString() && value != state.value.words) updateLines(value)
            }
        }
    }

    private fun replaceInput() {
        val words = state.value.words
        if (words != lyricInput.text.toString()) lyricInput.setTextAndPlaceCursorAtEnd(words)
    }

    private var cover: Bitmap? = null
    private var envelope: FloatArray? = null
    private var voice: Pcm? = null
    private var people: People? = null
    /** Cache only a successful match. A failed lookup may succeed on retry. */
    private var twin: Pair<Track, Track>? = null
    private var listening: Job? = null
    private var export: Job? = null
    private var drawn = 0

    /** Without a photo of the user the cover of the song is the picture. */
    private val picture get() = state.value.photo ?: cover ?: if (state.value.track == null) null else blankCover(0xFF6A4A7A.toInt())

    fun edit(change: (StudioSpec) -> StudioSpec) = state.update { it.copy(spec = change(it.spec)) }

    private suspend fun bitmap(data: Any, size: Int): Bitmap? {
        val request = ImageRequest.Builder(app).data(data).size(size).allowHardware(false)
            .diskCachePolicy(if ("ytimg.com" in data.toString()) CachePolicy.DISABLED else CachePolicy.ENABLED).build()
        return (SingletonImageLoader.get(app).execute(request) as? SuccessResult)?.image?.toBitmap()
            ?.let { if (it.config == Bitmap.Config.ARGB_8888) it else it.copy(Bitmap.Config.ARGB_8888, false) }
    }

    private suspend fun artwork(track: Track, record: Release?): Bitmap? =
        listOf(record?.cover.orEmpty(), sharp(track.artwork), track.artwork).filter { it.isNotEmpty() }.distinct().firstNotNullOfOrNull { bitmap(it, 720) }

    private suspend fun renderer(photo: Bitmap): StudioRenderer {
        val now = state.value
        return withContext(Dispatchers.Default) { StudioRenderer(app, photo, cover, envelope, now.front) }
    }

    /** Fills or empties a box. An emptied one does not fall back to the song either. */
    fun place(slot: Int, card: AlbumCard?) = edit { spec -> spec.withSeat(slot) { it.copy(card = card, song = false) } }

    fun pick(slot: Int?) = state.update { it.copy(picked = slot) }

    fun addSeat() {
        edit { it.withNewSeat() }
        pick(state.value.spec.seats.lastIndex)
    }

    fun removeSeat(slot: Int) = state.update { it.copy(picked = null, spec = it.spec.copy(seats = it.spec.seats.filterIndexed { i, _ -> i != slot })) }

    /** Cuts the people out again with the edge the user chose. */
    fun recut() = viewModelScope.launch {
        val photo = state.value.photo ?: return@launch
        val spec = state.value.spec
        val front = withContext(Dispatchers.Default) { people?.cut(photo, spec.cutEdge, spec.cutSoft) }
        if (state.value.photo !== photo) return@launch
        state.update { it.copy(front = front) }
        refresh()
    }

    fun place(slot: Int, found: Release) = viewModelScope.launch {
        val picture = bitmap(found.cover, 720)
        if (picture == null) app.messages.emit("Sampulnya belum bisa diunduh. Coba lagi") else place(slot, AlbumCard(found.title, found.artist, picture, found.durationMs))
    }

    fun place(slot: Int, uri: Uri) = viewModelScope.launch {
        val picture = bitmap(uri, 720)
        if (picture == null) app.messages.emit("Foto ini tidak bisa dibuka") else place(slot, AlbumCard("Judul lagu", "Artis", picture))
    }

    private suspend fun refresh() {
        val photo = picture ?: return
        val turn = ++drawn
        val renderer = renderer(photo)
        if (turn == drawn) state.update { it.copy(renderer = renderer) } // a newer one may have been quicker
    }

    fun open(uri: Uri) {
        viewModelScope.launch {
            state.update { it.copy(opening = true) }
            // 1440 px is enough for the 1080 px output and keeps memory near 8 MB.
            val photo = bitmap(uri, 1440)
            state.update { it.copy(opening = false, photo = photo ?: it.photo, spec = it.spec.copy(zoom = 1f, photoX = 0f, photoY = 0f)) }
            if (photo == null) return@launch app.messages.emit("Foto ini tidak bisa dibuka")
            state.update { it.copy(front = null, cutting = true) }
            refresh()
            val found = withContext(Dispatchers.Default) { runCatching { findPeople(app, photo) }.onFailure { Log.w("Kmusic", "cut out", it) }.getOrNull() }
            if (state.value.photo !== photo) return@launch
            people = found
            recut().join()
            state.update { it.copy(cutting = false) }
        }
    }

    fun choose(track: Track) {
        twin = null
        cover = null
        state.update {
            it.copy(
                track = track, song = emptyList(), words = "", sound = null,
                // Intros are often quiet; half a minute in, the song has usually started.
                spec = it.spec.copy(
                    title = if (track.source == Source.YOUTUBE) songName(track.title) else track.title, artist = track.artist, durationMs = track.durationMs, bpm = track.bpm,
                    startMs = if (track.durationMs > 60_000) 30_000 else 0, lyrics = emptyList(),
                    seconds = if (it.spec.toEnd) 15 else it.spec.seconds, toEnd = false,
                ),
            )
        }
        replaceInput()
        viewModelScope.launch {
            // A video is named after its channel; the record knows the real title and artist.
            val named = state.value.spec
            val record = attempt { app.library.release(track) }.getOrNull()
            if (record != null && state.value.track == track) edit { if (it.title == named.title && it.artist == named.artist) it.copy(title = record.title, artist = record.artist) else it }
            artwork(track, record).let { if (state.value.track == track) cover = it }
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
        state.update { it.copy(beat = Beat.LISTENING, voiced = false, from = null) }
        listening = viewModelScope.launch {
            val spec = state.value.spec
            val file = state.value.sound
            suspend fun part(from: Track, startMs: Long, seconds: Int = spec.seconds) = withTimeoutOrNull(25_000L + seconds * 200L) { attempt { loadPart(app, from, startMs, seconds) }.getOrNull() }
            fun at(url: String) = track.copy(streamUrl = url, lowUrl = "")
            var decoded: Pcm? = null
            suspend fun usable(candidate: Track): Boolean {
                if (!candidate.soundAllowed) return false
                decoded = part(candidate.copy(lowUrl = ""), spec.startMs)
                if (decoded == null && candidate.lowUrl.isNotEmpty()) decoded = part(candidate, spec.startMs)
                return decoded != null
            }
            val cached = twin?.takeIf { it.first == track }?.second
            val from = when {
                file != null -> at(file.toString()).copy(key = "LOCAL:$file", source = Source.LOCAL).takeIf { usable(it) }
                usable(track) -> track
                cached != null && usable(cached) -> cached
                else -> attempt { app.library.soundFor(track, ::usable) }.getOrNull()?.also { twin = track to it }
            }
            val real = decoded.takeIf { from != null }
            if (file != null && real == null) app.messages.emit("Bagian ini tidak terbaca dari file itu. Pilih file atau bagian lain")
            envelope = real?.envelope()
            var beat = if (envelope != null) Beat.REAL else if (track.bpm > 0) Beat.TEMPO else Beat.SOFT
            if (real == null && file == null) attempt { app.library.release(track) }.getOrNull()?.preview?.let { url ->
                envelope = part(at(url), 5_000, minOf(spec.seconds, 25))?.envelope()
                if (envelope != null) beat = Beat.SAMPLE
            }
            voice = real.takeIf { from != null }
            state.update { it.copy(beat = beat, voiced = voice != null, from = from.takeIf { voice != null && it != track }) }
            refresh()
        }
    }

    /** The user's own file of this song, for songs whose source keeps its sound to itself. */
    fun hear(file: Uri?) {
        // The preview plays the file as well, and it stays in the history.
        file?.let { runCatching { app.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) } }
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
            else if (song.isNotEmpty() && !song.timed && state.value.words.isEmpty()) write(song.fitting(spec.seconds))
            else part()
        }
    }

    /** Moves the clip through the song; timed lyrics move along. */
    fun part(startMs: Long = state.value.spec.startMs, seconds: Int = state.value.spec.seconds, toEnd: Boolean = state.value.spec.toEnd) {
        state.update { old ->
            val spec = old.spec.clip(startMs, seconds, toEnd)
            if (old.song.timed) {
                val lines = clipLines(old.song, spec.startMs, spec.seconds * 1000L)
                return@update old.copy(words = lines.joinToString("\n") { it.text }, spec = spec.copy(lyrics = lines))
            }
            // Lines nobody chose by hand grow and shrink with the clip.
            val words = if (old.song.isNotEmpty() && old.words == old.song.fitting(old.spec.seconds)) old.song.fitting(spec.seconds) else old.words
            old.copy(words = words, spec = spec.copy(lyrics = spread(words.sung(), spec.seconds * 1000L)))
        }
        replaceInput()
    }

    private fun List<LyricLine>.fitting(seconds: Int) = take(seconds / 3).joinToString("\n") { it.text }

    fun write(value: String) {
        updateLines(value)
        replaceInput()
    }

    private fun updateLines(value: String) = state.update { old ->
        val words = value.take(8_000)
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
        val audio = voice
        if (format.moves && now.track != null && audio == null) {
            app.messages.tryEmit("Tunggu suara siap atau pilih file lagu")
            return
        }
        export = viewModelScope.launch {
            state.update { it.copy(exporting = 0f) }
            val file = File(app.cacheDir, "studio").apply { mkdirs() }.resolve("Kmusic_${System.currentTimeMillis()}.${format.ext}")
            attempt {
                val renderer = renderer(photo)
                if (format == Format.MP4) exportVideo(renderer, now.spec, withContext(Dispatchers.Default) { audio?.toAac() }, file) { p -> state.update { it.copy(exporting = p) } }
                else if (format == Format.LIVE) exportLive(renderer, now.spec, audio, file) { p -> state.update { it.copy(exporting = p) } }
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
    var moving by rememberSaveable(calm) { mutableStateOf(!calm && Global.getFloat(context.contentResolver, Global.ANIMATOR_DURATION_SCALE, 1f) > 0f) }
    // The design and the real song run together: the song repeats the chosen part and the picture follows its position.
    val playerReady by link.ready.collectAsStateWithLifecycle()
    var previewSelection by rememberSaveable { mutableStateOf(false) }
    val heardSong = state.from ?: state.track
    // Navigation saves the active recording, never its old playback position.
    var previewKey by rememberSaveable { mutableStateOf<String?>(null) }
    val together = previewKey != null && previewKey == heardSong?.key
    val heard = playing != null && playing.key == heardSong?.key
    val position = { if (video != null) app.videos.position.toLong() else link.position }
    var previousStart by remember(heardSong?.key) { mutableStateOf(spec.startMs) }
    fun goTo(ms: Long) { if (video != null) app.videos.wish = ms.toInt() else link.seek(ms) }
    fun startPreview(song: Track) {
        moving = true
        if (!heard) {
            if (song.source != Source.YOUTUBE) app.videos.close()
            link.play(listOf(song))
            if (song.source != Source.YOUTUBE) link.seek(spec.startMs)
            app.videos.open = false
        } else {
            goTo(spec.startMs)
            if (video == null && !link.state.value.playing) link.toggle()
        }
        previewKey = song.key
    }
    LaunchedEffect(previewSelection, state.beat, heardSong, state.sound, playerReady) {
        // The document picker can return before MediaController reconnects.
        if (!playerReady || !link.ready.value) return@LaunchedEffect
        if (previewSelection && state.beat != Beat.LISTENING && state.track == vm.state.value.track && state.sound == vm.state.value.sound && vm.state.value.beat != Beat.LISTENING && heardSong != null) {
            previewSelection = false
            if (state.voiced) startPreview(heardSong)
        }
    }
    LaunchedEffect(previewKey, heard, heardSong?.key, state.beat, playerReady) {
        if (!playerReady) return@LaunchedEffect
        if (previewKey != null && (!together || !heard) && state.beat != Beat.LISTENING) {
            delay(1500)
            previewKey = null
        }
    }
    LaunchedEffect(together && heard, heardSong?.key, spec.startMs, spec.seconds, playerReady) {
        if (!together || !heard || !playerReady) return@LaunchedEffect
        delay(400) // the slider may still be moving
        if (previousStart != spec.startMs) {
            previousStart = spec.startMs
            goTo(spec.startMs)
        }
        while (true) {
            // YouTube's player jumps to whole seconds, so a little before the start is good enough.
            if ((video == null || app.videos.playing) && position() !in spec.startMs - 1_500 until spec.startMs + spec.seconds * 1000L) { goTo(spec.startMs); delay(1_500) }
            delay(100)
        }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let(vm::open) }
    val studioScope = rememberCoroutineScope()
    val importSong = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) studioScope.launch {
            val track = attempt {
                app.library.importFiles(listOf(uri))
                app.library.dao.local().first().firstOrNull { it.streamUrl == uri.toString() }
            }.getOrNull()
            if (track == null) app.messages.emit("File tidak bisa dibuka. Pilih MP3 atau file audio lain.")
            else {
                choosing = false
                vm.choose(track)
                previewSelection = true
            }
        }
    }
    val sounds = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let { vm.hear(it); previewSelection = true } }
    val pick = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }

    Column(Modifier.fillMaxSize().padding(sideInsets()).verticalScroll(rememberScrollState()).padding(screenPadding())) {
        ScreenTitle("Studio") {
            if (spec.template.kind != Kind.LYRIC || state.photo != null) TextButton(pick) { Text(if (state.photo == null) "Pilih foto" else "Ganti foto") }
        }
        // What to make comes first; every kind has its own frames and starts with the step that matters most for it.
        var part by rememberSaveable { mutableStateOf(Step.SONG) }
        Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp).selectableGroup().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Kind.entries.forEach { kind ->
                val on = spec.template.kind == kind
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(CardShape).background(if (on) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer)
                        .border(1.dp, if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, CardShape)
                        .selectable(on, role = Role.Tab) {
                            if (!on) vm.edit { it.with(Template.entries.first { t -> t.kind == kind }) }
                            part = if (kind == Kind.LYRIC) Step.SONG else Step.STYLE
                        }.heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp), contentAlignment = Alignment.Center,
                ) { Text(kind.label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center) }
            }
        }
        Spacer(Modifier.height(16.dp))
        val renderer = state.renderer
        if (renderer == null) {
            if (state.opening) Box(Modifier.fillMaxWidth().height(240.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            else if (spec.template.kind == Kind.LYRIC) Notice(R.drawable.ic_lyrics, "Mulai dari satu lagu", "Sampul album dan liriknya langsung menjadi video.", "Pilih lagu") { choosing = true }
            else Notice(R.drawable.ic_photo_camera, "Mulai dari satu foto", "Kmusic hanya melihat foto yang kamu pilih. Semuanya dikerjakan di HP ini.", "Pilih fotomu") { pick() }
            if (playing != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { TextButton({ vm.choose(playing) }) { Text("Pakai yang sedang diputar") } }
        } else {
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp), contentAlignment = Alignment.Center) { Preview(renderer, spec, moving, if (together && heard) position else null, vm) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.Center) {
                TextButton({ moving = !moving }) { Text(if (moving) "Jeda animasi" else "Putar animasi") }
                Shape.entries.forEach { s -> FilterChip(spec.shape == s, { vm.edit { it.copy(shape = s) } }, { Text(s.label) }, Modifier.padding(start = 8.dp)) }
            }
        }

        val song = heardSong
        if (renderer != null && song != null) Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
            OutlinedButton({
                if (together) {
                    if (video != null) app.videos.wish = HOLD else link.pause()
                    previewKey = null
                } else startPreview(song)
            }) { Text(if (together) "Hentikan lagu" else "Dengarkan dengan lagunya") }
        }

        if (renderer != null) PrimaryTabRow(part.ordinal, Modifier.padding(top = 16.dp), containerColor = Color.Transparent) {
            // Without the usual side padding all five fit, so the way to save is never out of sight.
            Step.entries.forEach { Tab(part == it, { part = it }, Modifier.heightIn(min = 48.dp)) { Text(it.label, maxLines = 1, softWrap = false) } }
        }
        if (renderer != null && part == Step.SONG) {
            SectionTitle(if (song == null) "Pilih lagunya" else "Lagu", state.beat.label)
            Row(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ choosing = true }) { Text(if (state.track == null) "Pilih lagu" else "Ganti lagu") }
                if (playing != null && playing.key != state.track?.key) TextButton({ vm.choose(playing) }) { Text("Pakai yang sedang diputar") }
            }
            if (state.track != null) Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    if (state.beat == Beat.LISTENING) "Menyiapkan suara. Kamu bisa memilih MP3 milikmu sekarang."
                    else if (state.sound != null && state.voiced) "Pratinjau dan video memakai suara dari file pilihanmu, mulai dari bagian lagu yang sama."
                    else if (state.from != null) "Pratinjau dan video memakai rekaman dari ${state.from?.source?.label}."
                    else if (state.voiced) "Audio siap untuk pratinjau dan ekspor."
                    else "Audio untuk bagian ini belum ditemukan. Coba cari lagi atau pilih file lagu dari HP.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Row {
                    TextButton({ sounds.launch(arrayOf("audio/*", "application/ogg")) }) { Text(if (state.sound == null) "Pakai MP3 dari HP" else "Ganti file suara") }
                    if (state.sound != null) TextButton({ vm.hear(null) }) { Text("Lepas file suara") }
                    else if (!state.voiced && state.beat != Beat.LISTENING) TextButton({ vm.listen(); previewSelection = true }) { Text("Cari lagi") }
                }
            }
            PartSection(state, vm, if (heard) position else null)
            SectionTitle("Teks di video", "Mengubah judul dan artis tidak mengganti lagu")
            OutlinedTextField(
                spec.title, { v -> vm.edit { it.copy(title = v.take(80)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp),
                label = { Text("Judul lagu") }, singleLine = true,
            )
            OutlinedTextField(
                spec.artist, { v -> vm.edit { it.copy(artist = v.take(80)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
                label = { Text("Nama artis") }, singleLine = true,
            )

        }
        if (renderer != null && part == Step.WORDS) LyricsSection(state, vm)
        if (renderer != null && part == Step.STYLE) {
            SectionTitle("Bingkai")
            Chips(Template.entries.filter { it.kind == spec.template.kind }, spec.template, { it.label }) { t -> vm.edit { it.with(t) } }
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
                MakerField(spec.maker, vm)
            }
            if (spec.template.kind == Kind.ALBUMS) AlbumsSection(state, vm)
            SectionTitle("Huruf judul dan warna aksen", "Atur huruf lirik di tab Lirik")
            Chips(StudioFont.entries, spec.font, { it.label }) { f -> vm.edit { it.copy(font = f) } }
            ColorChoices("Aksen", spec.accent) { color -> vm.edit { it.copy(accent = color) } }
        }
        if (renderer != null && part == Step.LOOK) {
            SectionTitle("Filter foto")
            Chips(Look.entries, spec.look, { it.label }) { l -> vm.edit { it.copy(look = l) } }
            SectionTitle("Gerakan dan cahaya")
            FlowRow(Modifier.padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                // The card has no reflection to switch on; with albums, the beat has its own switch beside them.
                (if (spec.template == Template.LYRIC_VIDEO) Effect.entries - Effect.REFLECTION else if (spec.template.kind == Kind.ALBUMS) Effect.entries - Effect.PULSE else Effect.entries).forEach { e ->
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

        }
        if (renderer != null && part == Step.SAVE) ExportSection(state, vm) { sounds.launch(arrayOf("audio/*", "application/ogg")) }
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
        OutlinedButton({ importSong.launch(arrayOf("audio/*", "application/ogg")) }, Modifier.padding(horizontal = 20.dp)) {
            Text("Impor MP3 atau audio dari HP")
        }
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
            items(if (searching) hits else all, { it.key }) { t -> TrackRow(t, trailing = {}) { vm.choose(t); previewSelection = true; choosing = false } }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}

private val SeatSizes = 0.25f..1.5f

/** The steps of the editor, one on the page at a time. */
private enum class Step(val label: String) { SONG("Lagu"), WORDS("Lirik"), STYLE("Desain"), LOOK("Efek"), SAVE("Simpan") }

/** Boxes for albums: found by name, or a picture of the user's own, at any place. */
@Composable
private fun AlbumsSection(state: StudioState, vm: StudioVm) {
    var open by rememberSaveable { mutableStateOf<Int?>(null) }
    val spec = state.spec
    SectionTitle("Album", "Geser kotaknya di pratinjau. Cubit untuk mengubah ukuran dan kemiringannya")
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        itemsIndexed(spec.seats) { i, seat ->
            val card = seat.card
            val on = state.picked == i
            Column(Modifier.width(68.dp).clip(CoverShape).selectable(on) { vm.pick(i); if (card == null) open = i }) {
                Box(
                    Modifier.fillMaxWidth().aspectRatio(1f).clip(CoverShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                        .then(if (on) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CoverShape) else Modifier), contentAlignment = Alignment.Center,
                ) {
                    if (card != null) Image(card.picture.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                    else Glyph(R.drawable.ic_search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                val first = spec.template == Template.FLOATING && seat.song && state.track != null
                Text(card?.title ?: if (first) spec.title else "Album ${i + 1}", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall)
            }
        }
        if (spec.seats.size < MAX_SEATS) item {
            Column(Modifier.width(68.dp).clip(CoverShape).clickable { vm.addSeat() }) {
                Box(Modifier.fillMaxWidth().aspectRatio(1f).clip(CoverShape).border(1.dp, MaterialTheme.colorScheme.outline, CoverShape), contentAlignment = Alignment.Center) { Glyph(R.drawable.ic_add, null) }
                Text("Tambah", Modifier.padding(horizontal = 4.dp, vertical = 4.dp), maxLines = 1, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
    val picked = state.picked?.takeIf { it < spec.seats.size }
    if (picked != null) {
        val seat = spec.seats[picked]
        Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ open = picked }) { Text(if (seat.card == null) "Pilih sampul" else "Ganti sampul") }
            TextButton({ vm.removeSeat(picked) }, colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)) { Text("Hapus kotak") }
        }
        if (spec.drawn(picked)) {
            Adjust("Kiri dan kanan", seat.x, -100f..1180f) { v -> vm.edit { it.withSeat(picked) { s -> s.copy(x = v) } } }
            Adjust("Atas dan bawah", seat.y, -100f..2020f) { v -> vm.edit { it.withSeat(picked) { s -> s.copy(y = v) } } }
            Adjust("Ukuran kotak", seat.size, SeatSizes) { v -> vm.edit { it.withSeat(picked) { s -> s.copy(size = v) } } }
            Adjust("Hadap kiri kanan", seat.turn, -60f..60f) { v -> vm.edit { it.withSeat(picked) { s -> s.copy(turn = v) } } }
            Adjust("Kemiringan", seat.lean, -90f..90f) { v -> vm.edit { it.withSeat(picked) { s -> s.copy(lean = v) } } }
        }
    }
    SectionTitle("Gaya kotak")
    Chips(CardStyle.entries, spec.cardStyle, { it.label }) { c -> vm.edit { it.copy(cardStyle = c) } }
    SectionTitle("Gerakan")
    Chips(Motion.entries, spec.motion, { it.label }) { m -> vm.edit { it.copy(motion = m) } }
    SectionTitle("Susunan", "Menata ulang semua kotak sekaligus")
    LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(Layout.entries) { l -> AssistChip({ vm.edit { it.arranged(l) } }, { Text(l.label) }) }
    }
    val beat = Effect.PULSE in state.spec.effects
    Toggle("Ikut ketukan lagu", if (beat) "Album berdenyut di tiap ketukan" else "Album hanya memakai gerakan pilihanmu, tanpa ketukan", beat) { on ->
        vm.edit { it.copy(effects = if (on) it.effects + Effect.PULSE else it.effects - Effect.PULSE) }
    }
    if (spec.template == Template.FLOATING) {
        Toggle(
            "Orang di depan album",
            if (state.cutting) "Memisahkan orang dari latarnya" else if (state.photo == null) "Pilih foto yang ada orangnya" else if (state.front == null) "Tidak ada orang yang terlihat di foto ini" else "Orang di fotomu berdiri di depan kartu dan tetap berwarna",
            state.spec.front && state.front != null,
        ) { on -> if (state.front != null) vm.edit { it.copy(front = on) } }
        if (spec.front && state.front != null) {
            Adjust("Rapatkan potongan", spec.cutEdge, -1f..1f, { vm.recut() }) { v -> vm.edit { it.copy(cutEdge = v) } }
            Adjust("Haluskan tepi", spec.cutSoft, 0f..1f, { vm.recut() }) { v -> vm.edit { it.copy(cutSoft = v) } }
        }
        MakerField(state.spec.maker, vm)
    }
    open?.takeIf { it < spec.seats.size }?.let { AlbumSheet(it, spec.seats[it].card, spec.drawn(it), vm) { open = null } }
}

@Composable
private fun MakerField(maker: String, vm: StudioVm) = OutlinedTextField(
    maker, { v -> vm.edit { it.copy(maker = v.take(40)) } }, Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 8.dp),
    label = { Text("Nama pembuat, boleh kosong") }, singleLine = true,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AlbumSheet(slot: Int, card: AlbumCard?, shown: Boolean, vm: StudioVm, onClose: () -> Unit) {
    val app = LocalContext.current.app
    val scope = rememberCoroutineScope()
    val own = rememberLauncherForActivityResult(PickVisualMedia()) { uri -> uri?.let { vm.place(slot, it) } }
    var text by rememberSaveable { mutableStateOf("") }
    var found by remember { mutableStateOf<List<Release>?>(null) }
    var note by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    ModalBottomSheet(onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Album ${slot + 1}", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            if (shown) TextButton({ vm.place(slot, null as AlbumCard?); onClose() }) { Text("Kosongkan") }
            TextButton(onClose) { Text("Selesai") }
        }
        if (card != null) Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(card.title, { vm.place(slot, card.copy(title = it.take(80))) }, Modifier.weight(1f), label = { Text("Judul di kartu") }, singleLine = true)
            OutlinedTextField(card.artist, { vm.place(slot, card.copy(artist = it.take(80))) }, Modifier.weight(1f), label = { Text("Artis di kartu") }, singleLine = true)
        }
        OutlinedTextField(
            text, { text = it }, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp), label = { Text("Cari lagu atau album") }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                defaultKeyboardAction(ImeAction.Done)
                if (text.isNotBlank() && !busy) scope.launch {
                    busy = true
                    val answer = attempt { app.library.albums(text.trim()) }
                    found = answer.getOrNull()
                    note = answer.exceptionOrNull()?.userMessage() ?: if (found.isNullOrEmpty()) "Tidak ditemukan. Coba judul lain, atau unggah sampulnya dari HP." else ""
                    busy = false
                }
            }),
        )
        OutlinedButton({ own.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) }, Modifier.padding(horizontal = 20.dp)) { Text("Unggah foto dari HP") }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth().padding(20.dp).semantics { contentDescription = "Mencari album" })
        if (note.isNotEmpty()) Text(note, Modifier.padding(horizontal = 20.dp, vertical = 12.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn(Modifier.padding(top = 8.dp)) {
            items(found.orEmpty()) { r ->
                Row(Modifier.fillMaxWidth().clickable { vm.place(slot, r); onClose() }.padding(horizontal = 20.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(r.cover, r.title, Modifier.size(52.dp))
                    Column(Modifier.padding(start = 12.dp)) {
                        Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyLarge)
                        Text(r.artist, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}

@Composable
private fun PartSection(state: StudioState, vm: StudioVm, position: (() -> Long)?) {
    val spec = state.spec
    val end = spec.startMs + spec.seconds * 1000L
    SectionTitle("Bagian lagu", if (spec.durationMs > 0) "${formatDuration(spec.startMs)} sampai ${formatDuration(end)}" else "Panjang klip dalam detik")
    Chips(if (spec.durationMs > 0) Lengths + null else Lengths, if (spec.toEnd) null else spec.seconds, { if (it == null) "Sampai lagu selesai" else "$it detik" }) {
        if (it == null) vm.part(toEnd = true) else vm.part(seconds = it, toEnd = false)
        vm.listen()
    }
    val room = spec.durationMs - if (spec.toEnd) 5_000L else spec.seconds * 1000L
    if (room > 0) Slider(
        spec.startMs.toFloat().coerceIn(0f, room.toFloat()), { vm.part(startMs = it.toLong()) }, Modifier.padding(horizontal = 20.dp).semantics { contentDescription = "Mulai bagian lagu" },
        valueRange = 0f..room.toFloat(), onValueChangeFinished = vm::listen,
    )
    if (position != null) TextButton({ vm.part(startMs = position()); vm.listen() }, Modifier.padding(horizontal = 8.dp)) { Text("Mulai dari yang sedang terdengar") }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LyricsSection(state: StudioState, vm: StudioVm) {
    val app = LocalContext.current.app
    val spec = state.spec
    var picking by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf(false) }
    Spacer(Modifier.height(12.dp))
    Toggle("Tampilkan lirik", if (spec.showLyrics) "Lirik ikut muncul di desain" else "Desain tampil tanpa lirik", spec.showLyrics) { on -> vm.edit { it.copy(showLyrics = on) } }
    if (!spec.showLyrics) return
    OutlinedTextField(
        state = vm.lyricInput,
        inputTransformation = InputTransformation.maxLength(8_000),
        lineLimits = TextFieldLineLimits.MultiLine(maxHeightInLines = 6),
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
        label = { Text("Lirik bagian ini") },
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
        SectionTitle("Cara lirik muncul")
        Chips(LyricStyle.entries, spec.lyricStyle, { it.label }) { l -> vm.edit { it.copy(lyricStyle = l) } }
        SectionTitle("Huruf lirik", "Ukuran ${(spec.lyricScale * 100 + 0.5f).toInt()}%")
        Chips(StudioFont.entries, spec.lyricFont, { it.label }) { font -> vm.edit { it.copy(lyricFont = font) } }
        Adjust("Ukuran huruf", spec.lyricScale, 0.65f..1.5f) { v -> vm.edit { it.copy(lyricScale = v) } }
        SectionTitle("Warna lirik")
        ColorChoices("Lirik", spec.lyricColor) { color -> vm.edit { it.copy(lyricColor = color) } }
        Adjust("Posisi vertikal", spec.lyricY, 0.1f..0.9f) { v -> vm.edit { it.copy(lyricY = v) } }
        TextButton({
            val defaults = StudioSpec()
            vm.edit { it.copy(lyricFont = defaults.lyricFont, lyricScale = defaults.lyricScale, lyricColor = defaults.lyricColor, lyricY = defaults.lyricY, lyricStyle = defaults.lyricStyle) }
        }, Modifier.padding(horizontal = 12.dp)) { Text("Atur ulang gaya lirik") }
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

@Composable
private fun ColorChoices(label: String, selected: Int, onColor: (Int) -> Unit) {
    LazyRow(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)) {
        items(Swatches) { (name, argb) ->
            val on = selected == argb
            Box(Modifier.size(48.dp).clip(CircleShape).clickable(onClickLabel = "Pilih warna") { onColor(argb) }.semantics { contentDescription = if (on) "$label $name, dipilih" else "$label $name" }, contentAlignment = Alignment.Center) {
                Box(Modifier.size(if (on) 36.dp else 30.dp).clip(CircleShape).background(Color(argb)).border(if (on) 3.dp else 1.dp, if (on) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.outline, CircleShape))
            }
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
private fun Adjust(label: String, value: Float, range: ClosedFloatingPointRange<Float>, onDone: (() -> Unit)? = null, onChange: (Float) -> Unit) =
    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(140.dp), style = MaterialTheme.typography.bodyMedium)
        Slider(value, onChange, Modifier.weight(1f).semantics { contentDescription = label }, valueRange = range, onValueChangeFinished = onDone)
    }

@Composable
private fun Preview(renderer: StudioRenderer, spec: StudioSpec, moving: Boolean, song: (() -> Long)?, vm: StudioVm) {
    var seconds by remember { mutableFloatStateOf(song?.invoke()?.let { spec.previewSeconds(it) } ?: 1.6f) }
    val heard by rememberUpdatedState(song)
    val clip by rememberUpdatedState(spec)
    /** What the fingers are on: a box for an album, or the photo. */
    var held by remember { mutableStateOf<Int?>(null) }
    val lifecycle = LocalLifecycleOwner.current
    if (moving) LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var last = 0L
            while (true) withFrameNanos { now ->
                // 30 pictures a second look the same as the export and cost half of 60.
                if (now - last >= 32_000_000) {
                    val at = heard?.invoke()
                    // While seeking, hold at the clip boundary instead of drifting on a second clock.
                    if (at != null) seconds = clip.previewSeconds(at)
                    else if (last != 0L) seconds = (seconds + ((now - last) / 1e9f).coerceAtMost(0.1f)) % clip.seconds
                    last = now
                }
            }
        }
    }
    Canvas(
        Modifier.heightIn(max = 360.dp).aspectRatio(spec.shape.width.toFloat() / spec.shape.height, matchHeightConstraintsFirst = spec.shape == Shape.STORY)
            .clip(CardShape).semantics { contentDescription = "Pratinjau desain ${spec.template.label}" }
            .pointerInput(spec.template.kind) {
                if (vm.state.value.spec.template.kind == Kind.ALBUMS) awaitEachGesture {
                    val at = awaitFirstDown(requireUnconsumed = false).position
                    held = vm.state.value.spec.seatAt(at.x / size.width, at.y / size.height)
                } else held = null
            }
            .pointerInput(spec.template == Template.LYRIC_VIDEO) {
                // There is no photo to move in the lyric video, so a swipe scrolls the page.
                if (vm.state.value.spec.template != Template.LYRIC_VIDEO) detectTransformGestures { _, by, zoom, turn ->
                    val box = held
                    if (box != null) vm.pick(box)
                    vm.edit { spec ->
                        if (box == null) spec.copy(
                            photoX = (spec.photoX + by.x / size.width * 2).coerceIn(-1f, 1f), photoY = (spec.photoY + by.y / size.height * 2).coerceIn(-1f, 1f), zoom = (spec.zoom * zoom).coerceIn(1f, 3f),
                        ) else spec.withSeat(box) {
                            it.copy(
                                x = (it.x + by.x / size.width * 1080f).coerceIn(-100f, 1180f), y = (it.y + by.y / size.height * 1920f).coerceIn(-100f, 2020f),
                                size = (it.size * zoom).coerceIn(SeatSizes), lean = (it.lean + turn).coerceIn(-90f, 90f),
                            )
                        }
                    }
                }
            },
    ) {
        drawIntoCanvas { renderer.draw(it.nativeCanvas, size.width.toInt(), size.height.toInt(), seconds, spec) }
    }
}

@Composable
private fun ExportSection(state: StudioState, vm: StudioVm, onSound: () -> Unit) {
    val context = LocalContext.current
    val app = context.app
    var format by rememberSaveable { mutableStateOf(Format.MP4) }
    val needsAudio = format.moves && state.track != null && !state.voiced
    // Android 8 and 9 have no permission-free gallery; there the user picks the place.
    val place = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) vm.saveTo(uri, format)
    }
    SectionTitle(
        "Simpan",
        if (format.moves) (if (format == Format.LIVE) "Foto bergerak $LIVE_SECONDS detik" else "Video ${state.spec.shape.width} × ${state.spec.shape.height} • ${if (state.spec.seconds < 60) "${state.spec.seconds} detik" else formatDuration(state.spec.seconds * 1000L)}") + when {
            state.voiced -> " dengan suara lagunya"
            state.beat == Beat.LISTENING -> " • Mencari audio"
            needsAudio -> " • Pilih audio"
            else -> " tanpa suara"
        }
        else "Gambar ${state.spec.shape.width} x ${state.spec.shape.height}",
    )
    Chips(Format.entries, format, { it.label }) { format = it }
    // Nobody should find out only afterwards that the video is silent.
    if (format == Format.LIVE) Text(
        "Tersimpan sebagai satu foto yang bergerak saat ditekan, dalam format foto bergerak Android. Untuk iPhone, kirim lewat Google Foto lalu simpan dari sana.",
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (needsAudio) Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
        Text(if (state.beat == Beat.LISTENING) "Mencari rekaman yang bisa dipakai. Kamu juga bisa langsung memilih file lagu." else "Audio belum tersedia. Pilih file lagu atau cari lagi sebelum menyimpan.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row {
            TextButton(onSound) { Text("Pilih file lagu") }
            if (state.beat != Beat.LISTENING) TextButton({ vm.hear(null) }) { Text("Cari lagi") }
        }
    }
    if (format == Format.MP4 && state.spec.seconds > 60) Text(
        "Video sepanjang ini sekitar ${(videoBits(state.spec.seconds) / 8 + 20_000L) * state.spec.seconds / 1_000_000} MB dan butuh beberapa menit. Biarkan Kmusic terbuka sampai selesai.",
        Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    val progress = state.exporting
    // With the screen off Android may freeze the app in the middle of a video.
    val view = LocalView.current
    DisposableEffect(progress != null) {
        view.keepScreenOn = progress != null
        onDispose { view.keepScreenOn = false }
    }
    if (progress != null) Row(Modifier.padding(start = 20.dp, end = 8.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        LinearProgressIndicator({ progress }, Modifier.weight(1f).semantics { contentDescription = "Mengekspor" })
        TextButton(vm::cancel) { Text("Batal") }
    } else Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({
            if (Build.VERSION.SDK_INT >= 29) vm.export(format) { file ->
                saveToGallery(app, file, format)
                app.messages.emit("Tersimpan di galeri, folder Kmusic")
            } else place.launch("Kmusic.${format.ext}")
        }, enabled = !needsAudio) { Text("Simpan ke galeri") }
        OutlinedButton({
            vm.export(format) { file ->
                if (!app.visible.value) return@export app.messages.emit("File siap. Tekan Bagikan sekali lagi")
                val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
                val send = Intent(Intent.ACTION_SEND).setType(format.mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                send.clipData = android.content.ClipData.newRawUri(null, uri)
                context.startActivity(Intent.createChooser(send, "Bagikan ke"))
            }
        }, enabled = !needsAudio) { Glyph(R.drawable.ic_share, null, size = 18.dp); Spacer(Modifier.width(8.dp)); Text("Bagikan") }
    }
}
