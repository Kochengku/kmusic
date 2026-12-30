package com.kmusic.app.ui

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Artist
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import com.kmusic.app.data.formatDuration
import com.kmusic.app.player.PlayerState
import com.kmusic.app.studio.dominantColor
import kotlinx.coroutines.launch

private val Neutral = Color(0xFF2A2A2D)

/** The colour of the cover, once the cover is there. */
@Composable
private fun coverColor(url: String): Color {
    val context = LocalContext.current
    val color by produceState(Neutral, url) {
        value = Neutral
        if (url.isEmpty()) return@produceState
        val request = ImageRequest.Builder(context).data(url).size(64).allowHardware(false).build()
        val image = (SingletonImageLoader.get(context).execute(request) as? SuccessResult)?.image ?: return@produceState
        value = Color(dominantColor(image.toBitmap()))
    }
    return animateColorAsState(color, label = "cover").value
}

@Composable
fun NowPlaying(state: PlayerState, liked: Boolean, onClose: () -> Unit, onPlaylist: (Track) -> Unit) = KmusicTheme(dark = true) {
    val track = state.track ?: return@KmusicTheme
    var queue by remember { mutableStateOf(false) }
    val top = coverColor(track.artwork)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val art: @Composable (Modifier) -> Unit = { modifier ->
        // The cover steps back a little while paused.
        val scale by animateFloatAsState(if (state.playing) 1f else 0.94f, label = "art")
        Cover(track.artwork, track.key, modifier.graphicsLayer { scaleX = scale; scaleY = scale }, CardShape)
    }
    Box(
        Modifier.fillMaxSize().background(Color(0xFF141415)).background(Brush.verticalGradient(listOf(top, Color(0xFF141415))))
            .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, null) {}, // touches stop here
    ) {
        androidx.compose.runtime.CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides Color(0xFFEDEDED)) {
            if (landscape) Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                Tap(R.drawable.ic_keyboard_arrow_down, "Tutup pemutar", onClick = onClose)
                art(Modifier.fillMaxHeight(0.86f).aspectRatio(1f))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Controls(state, track, liked, { queue = true }, onPlaylist, onClose) }
            } else Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tap(R.drawable.ic_keyboard_arrow_down, "Tutup pemutar", onClick = onClose)
                    Text(
                        track.album.ifEmpty { track.source.label }, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    )
                    Tap(R.drawable.ic_queue_music, "Antrean") { queue = true }
                }
                Spacer(Modifier.height(16.dp))
                art(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.height(32.dp))
                Column(Modifier.widthIn(max = 480.dp)) { Controls(state, track, liked, { queue = true }, onPlaylist, onClose) }
                Spacer(Modifier.height(24.dp))
            }
        }
    }
    if (queue) QueueSheet(state) { queue = false }
}

@Composable
private fun ColumnScope.Controls(
    state: PlayerState, track: Track, liked: Boolean, onQueue: () -> Unit, onPlaylist: (Track) -> Unit, onClose: () -> Unit,
) {
    val app = LocalContext.current.app
    val actions = LocalActions.current
    val link = actions.link
    val colors = MaterialTheme.colorScheme
    val browser = LocalUriHandler.current
    val position by rememberPosition(link, track.key, state.playing)
    var drag by remember { mutableFloatStateOf(-1f) }
    val duration = state.durationMs.coerceAtLeast(1)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(track.title, style = MaterialTheme.typography.headlineSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                track.artist, style = MaterialTheme.typography.titleMedium, color = Color(0xFFC9C9CE), maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (track.source == Source.LOCAL) Modifier else Modifier.clickable(onClickLabel = "Buka halaman artis") {
                    onClose(); actions.artist(Artist(track.source, track.artistId, track.artist, ""))
                }.padding(vertical = 4.dp),
            )
        }
        Tap(if (liked) R.drawable.ic_favorite_fill else R.drawable.ic_favorite, if (liked) "Batal suka" else "Suka", if (liked) colors.primary else Color(0xFFEDEDED)) {
            app.scope.launch { app.library.toggleLike(track, liked) }
        }
    }
    Slider(
        if (drag >= 0) drag else (position.toFloat() / duration).coerceIn(0f, 1f), { drag = it },
        Modifier.fillMaxWidth().semantics { contentDescription = "Posisi lagu" },
        onValueChangeFinished = { link.seek((drag * duration).toLong()); drag = -1f },
        colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Color.White, inactiveTrackColor = Color(0x40FFFFFF)),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
        Text(formatDuration(if (drag >= 0) (drag * duration).toLong() else position), style = style, color = Color(0xFFC9C9CE))
        Text(formatDuration(state.durationMs), style = style, color = Color(0xFFC9C9CE))
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Tap(R.drawable.ic_shuffle, if (state.shuffle) "Matikan acak" else "Acak", if (state.shuffle) colors.primary else Color(0xFFC9C9CE), onClick = link::toggleShuffle)
        Tap(R.drawable.ic_skip_previous_fill, "Sebelumnya", size = 36.dp, onClick = link::previous)
        Box(
            Modifier.size(72.dp).clip(CircleShape).background(Color(0xFFEDEDED)).clickable(onClickLabel = if (state.playing) "Jeda" else "Putar", onClick = link::toggle),
            contentAlignment = Alignment.Center,
        ) {
            if (state.buffering) CircularProgressIndicator(Modifier.size(34.dp).semantics { contentDescription = "Memuat lagu" }, color = Color(0xFF19191B), strokeWidth = 3.dp)
            else Glyph(if (state.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill, if (state.playing) "Jeda" else "Putar", tint = Color(0xFF19191B), size = 38.dp)
        }
        Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 36.dp, onClick = link::next)
        Tap(
            if (state.repeat == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
            when (state.repeat) { Player.REPEAT_MODE_OFF -> "Ulangi semua"; Player.REPEAT_MODE_ALL -> "Ulangi satu lagu"; else -> "Matikan ulangi" },
            if (state.repeat == Player.REPEAT_MODE_OFF) Color(0xFFC9C9CE) else colors.primary, onClick = link::cycleRepeat,
        )
    }
    if (state.failed) Text("Lagu ini gagal dimuat. Tekan putar untuk mencoba lagi", color = colors.error, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        // Licence and origin stay visible: most of these licences ask for it.
        Column(Modifier.weight(1f).clickable(enabled = track.pageUrl.isNotEmpty(), onClickLabel = "Buka halaman sumber") { browser.openUri(track.pageUrl) }.padding(vertical = 8.dp)) {
            Text(track.source.label, style = MaterialTheme.typography.labelMedium)
            Text(track.license, style = MaterialTheme.typography.labelSmall, color = Color(0xFFC9C9CE))
        }
        Tap(R.drawable.ic_photo_camera, "Pakai di Studio") { onClose(); actions.go("studio") }
        Tap(R.drawable.ic_playlist_add, "Tambah ke playlist") { onPlaylist(track) }
        Tap(R.drawable.ic_queue_music, "Buka antrean", onClick = onQueue)
    }
    val lyrics by produceState("", track.key) { value = ""; value = attempt { app.library.lyrics(track) }.getOrDefault("") }
    if (lyrics.isNotEmpty()) {
        Spacer(Modifier.height(16.dp))
        Column(Modifier.fillMaxWidth().clip(CardShape).background(Color(0x26FFFFFF)).padding(20.dp)) {
            Text("Lirik", style = MaterialTheme.typography.titleLarge)
            Spacer(Modifier.height(8.dp))
            Text(lyrics, style = MaterialTheme.typography.bodyLarge)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun QueueSheet(state: PlayerState, onClose: () -> Unit) {
    val link = LocalActions.current.link
    val list = rememberLazyListState()
    LaunchedEffect(Unit) { list.scrollToItem(state.index.coerceAtLeast(0)) }
    ModalBottomSheet(onClose) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("Antrean", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
            TextButton({ link.clear(); onClose() }) { Text("Kosongkan") }
        }
        LazyColumn(state = list) {
            itemsIndexed(state.queue, { i, t -> "$i${t.key}" }) { i, t ->
                TrackRow(t, trailing = {
                    Tap(R.drawable.ic_keyboard_arrow_up, "Naikkan ${t.title}", size = 20.dp, enabled = i > 0) { link.move(i, i - 1) }
                    Tap(R.drawable.ic_keyboard_arrow_down, "Turunkan ${t.title}", size = 20.dp, enabled = i < state.queue.lastIndex) { link.move(i, i + 1) }
                    Tap(R.drawable.ic_close, "Keluarkan ${t.title}", size = 20.dp) { link.remove(i) }
                }) { link.jump(i) }
            }
            item { Spacer(Modifier.navigationBarsPadding().height(16.dp)) }
        }
    }
}
