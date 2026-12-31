package com.kmusic.app.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import android.content.res.Configuration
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.data.Artist
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.attempt
import com.kmusic.app.data.formatDuration
import com.kmusic.app.player.PlayerState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.launch

internal val Ink = Color(0xFF100D13)
internal val Quiet = Color(0xFFD5CBD5)

@Composable
fun NowPlaying(state: PlayerState, liked: Boolean, cover: Modifier, onClose: () -> Unit, onPlaylist: (Track) -> Unit) = KmusicTheme(dark = true) {
    val track = state.track ?: return@KmusicTheme
    val link = LocalActions.current.link
    var queue by remember { mutableStateOf(false) }
    val tint = coverColor(track.artwork)
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val scope = rememberCoroutineScope()
    val pull = remember { Animatable(0f) }
    // Pulling the cover or the top row down closes the player; the page follows the finger.
    val pullable = Modifier.draggable(
        rememberDraggableState { d -> scope.launch { pull.snapTo((pull.value + d).coerceAtLeast(0f)) } }, Orientation.Vertical,
        onDragStopped = { speed -> if (pull.value > 260f || speed > 1_600f) onClose() else pull.animateTo(0f, spring(0.7f, 380f)) },
    )
    val art: @Composable (Modifier) -> Unit = { modifier ->
        // The cover breathes in with the music and steps back while paused.
        val scale by animateFloatAsState(if (state.playing) 1f else 0.88f, spring(0.55f, 180f), label = "art")
        Box(modifier.then(pullable).swipeSongs(link).graphicsLayer { scaleX = scale; scaleY = scale }) {
            Cover(
                track.artwork, track.key,
                cover.fillMaxSize().shadow(28.dp, RoundedCornerShape(28.dp), ambientColor = tint, spotColor = tint), RoundedCornerShape(28.dp),
            )
        }
    }
    Box(
        Modifier.fillMaxSize().graphicsLayer {
            translationY = pull.value
            val u = (pull.value / size.height * 1.6f).coerceIn(0f, 1f)
            scaleX = 1f - 0.08f * u; scaleY = scaleX
            clip = u > 0f
            shape = RoundedCornerShape(36.dp)
        }.background(Ink)
            .clickable(remember { MutableInteractionSource() }, null) {}, // touches stop here
    ) {
        Aurora(tint.family(), Ink, Modifier.fillMaxSize(), 0.95f, state.playing)
        CompositionLocalProvider(LocalContentColor provides Color(0xFFF6F0F4)) {
            if (landscape) Row(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 24.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(32.dp), verticalAlignment = Alignment.CenterVertically) {
                Tap(R.drawable.ic_keyboard_arrow_down, "Tutup pemutar", onClick = onClose)
                art(Modifier.fillMaxHeight(0.86f).aspectRatio(1f))
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) { Controls(state, track, liked, { queue = true }, onPlaylist, onClose) }
            } else Column(
                Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(Modifier.fillMaxWidth().then(pullable).height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                    Tap(R.drawable.ic_keyboard_arrow_down, "Tutup pemutar", onClick = onClose)
                    Text(
                        track.album.ifEmpty { track.source.label }, Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center,
                    )
                    Tap(R.drawable.ic_queue_music, "Antrean") { queue = true }
                }
                Spacer(Modifier.height(16.dp))
                art(Modifier.widthIn(max = 420.dp).fillMaxWidth().aspectRatio(1f))
                Spacer(Modifier.height(36.dp))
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
            Text(track.title, Modifier.basicMarquee(), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
            Text(
                track.artist, style = MaterialTheme.typography.titleMedium, color = Quiet, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = if (track.source == Source.LOCAL) Modifier else Modifier.clickable(onClickLabel = "Buka halaman artis") {
                    onClose(); actions.artist(Artist(track.source, track.artistId, track.artist, ""))
                }.padding(vertical = 4.dp),
            )
        }
        Heart(liked, Color(0xFFF6F0F4)) { app.scope.launch { app.library.toggleLike(track, liked) } }
    }
    Spacer(Modifier.height(8.dp))
    WaveSlider(
        if (drag >= 0) drag else (position.toFloat() / duration).coerceIn(0f, 1f), state.playing && drag < 0, { drag = it },
        { link.seek((drag * duration).toLong()); drag = -1f }, Modifier.fillMaxWidth(),
    )
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        val style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum")
        Text(formatDuration(if (drag >= 0) (drag * duration).toLong() else position), style = style, color = Quiet)
        Text(formatDuration(state.durationMs), style = style, color = Quiet)
    }
    Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        Tap(R.drawable.ic_shuffle, if (state.shuffle) "Matikan acak" else "Acak", if (state.shuffle) colors.primary else Quiet, onClick = link::toggleShuffle)
        Tap(R.drawable.ic_skip_previous_fill, "Sebelumnya", size = 36.dp, onClick = link::previous)
        PlayButton(state.playing, 76.dp, state.buffering, link::toggle)
        Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 36.dp, onClick = link::next)
        RepeatButton(state.repeat, link::cycleRepeat)
    }
    if (state.failed) Text("Lagu ini gagal dimuat. Tekan putar untuk mencoba lagi", color = colors.error, style = MaterialTheme.typography.bodyMedium)
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
        // Licence and origin stay visible: most of these licences ask for it.
        Column(Modifier.weight(1f).clickable(enabled = track.pageUrl.isNotEmpty(), onClickLabel = "Buka halaman sumber") { browser.openUri(track.pageUrl) }.padding(vertical = 8.dp)) {
            Text(track.source.label, style = MaterialTheme.typography.labelMedium)
            Text(track.license, style = MaterialTheme.typography.labelSmall, color = Quiet)
        }
        SleepButton()
        Tap(R.drawable.ic_photo_camera, "Pakai di Studio") { app.forStudio.value = track; onClose(); actions.go("studio") }
        Tap(R.drawable.ic_playlist_add, "Tambah ke playlist") { onPlaylist(track) }
        Tap(R.drawable.ic_queue_music, "Buka antrean", onClick = onQueue)
    }
    Spacer(Modifier.height(16.dp))
    LyricsCard(track, { link.position }, state.playing, link::seek, Modifier.clip(CardShape).background(Color(0x26FFFFFF)))
}

@Composable
internal fun RepeatButton(mode: Int, onClick: () -> Unit) = Tap(
    if (mode == Player.REPEAT_MODE_ONE) R.drawable.ic_repeat_one else R.drawable.ic_repeat,
    when (mode) { Player.REPEAT_MODE_OFF -> "Ulangi semua"; Player.REPEAT_MODE_ALL -> "Ulangi satu lagu"; else -> "Matikan ulangi" },
    if (mode == Player.REPEAT_MODE_OFF) Quiet else MaterialTheme.colorScheme.primary, onClick = onClick,
)

@Composable
internal fun SleepButton() {
    val app = LocalContext.current.app
    val at by app.sleepAt.collectAsStateWithLifecycle()
    var open by remember { mutableStateOf(false) }
    fun set(minutes: Int?) {
        open = false
        app.sleepIn(minutes)
        app.messages.tryEmit(if (minutes == null) "Timer tidur dimatikan" else "Musik berhenti $minutes menit lagi")
    }
    Box {
        Tap(R.drawable.ic_bedtime, if (at == null) "Timer tidur" else "Timer tidur menyala", if (at == null) LocalContentColor.current else MaterialTheme.colorScheme.primary) { open = true }
        DropdownMenu(open, { open = false }) {
            for (m in listOf(15, 30, 60)) DropdownMenuItem({ Text("$m menit") }, { set(m) })
            if (at != null) DropdownMenuItem({ Text("Matikan timer") }, { set(null) })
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
