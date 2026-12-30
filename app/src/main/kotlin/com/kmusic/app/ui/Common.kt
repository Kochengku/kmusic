package com.kmusic.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import coil3.compose.AsyncImage
import com.kmusic.app.R
import com.kmusic.app.data.Album
import com.kmusic.app.data.Artist
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.data.formatDuration
import com.kmusic.app.player.PlayerLink
import kotlinx.coroutines.delay
import kotlin.random.Random

/** What any row or card may ask for; made once in the shell. */
class Actions(
    val link: PlayerLink,
    val album: (Album) -> Unit,
    val artist: (Artist) -> Unit,
    val menu: (Track) -> Unit,
    val go: (String) -> Unit,
)

val LocalActions = staticCompositionLocalOf<Actions> { error("Actions belum ada") }
val LocalPlayingKey = compositionLocalOf<String?> { null }
val LocalIsPlaying = compositionLocalOf { false }

/** Space the floating dock takes at the bottom, so lists can scroll clear of it. */
val LocalDockSpace = compositionLocalOf { 0.dp }

@Composable
fun screenPadding(): PaddingValues {
    val insets = WindowInsets.statusBars.union(WindowInsets.displayCutout).asPaddingValues()
    return PaddingValues(top = insets.calculateTopPadding() + 8.dp, bottom = LocalDockSpace.current + 24.dp)
}

@Composable
fun sideInsets(): PaddingValues {
    val insets = WindowInsets.displayCutout.asPaddingValues()
    val direction = LocalLayoutDirection.current
    return PaddingValues(start = insets.calculateLeftPadding(direction), end = insets.calculateRightPadding(direction))
}

@Composable
fun Glyph(@DrawableRes icon: Int, label: String?, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, size: Dp = 24.dp) =
    Icon(painterResource(icon), label, modifier.size(size), tint)

@Composable
fun Tap(@DrawableRes icon: Int, label: String, tint: Color = LocalContentColor.current, size: Dp = 24.dp, enabled: Boolean = true, onClick: () -> Unit) =
    IconButton(onClick, Modifier.size(48.dp), enabled = enabled) {
        Glyph(icon, label, tint = if (enabled) tint else tint.copy(alpha = 0.38f), size = size)
    }

/** A cover. While it loads, or when there is none, the gong shows: rings whose spacing differs per song. */
@Composable
fun Cover(url: String, seed: String, modifier: Modifier = Modifier, shape: Shape = CoverShape) {
    val colors = MaterialTheme.colorScheme
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier.clip(shape).background(colors.surfaceContainerHighest)) {
        if (!loaded) {
            val hash = remember(seed) { seed.hashCode() and 0xFFFF }
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val rings = 3 + hash % 3
                for (i in 1..rings) drawCircle(
                    colors.primary.copy(alpha = 0.16f + 0.12f * i / rings), r * (0.86f - i * (0.42f + hash % 7 * 0.02f) / rings),
                    style = Stroke(r * 0.035f),
                )
                drawCircle(colors.primary.copy(alpha = 0.5f), r * 0.16f)
            }
        }
        if (url.isNotEmpty()) AsyncImage(
            url, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, onSuccess = { loaded = true },
        )
    }
}

/** Three small bars next to the song that is playing. Eight steps a second is plenty and saves battery. */
@Composable
fun Equalizer(playing: Boolean, modifier: Modifier = Modifier, color: Color = MaterialTheme.colorScheme.primary) {
    val calm = LocalCalm.current
    val tick = remember { mutableIntStateOf(0) }
    val lifecycle = LocalLifecycleOwner.current
    if (playing && !calm) LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { while (true) { delay(125); tick.intValue++ } }
    }
    Canvas(modifier.size(18.dp)) {
        val random = Random(tick.intValue)
        val w = size.width / 5
        for (i in 0..2) {
            val v = if (!playing) 0.18f else if (calm) floatArrayOf(0.5f, 0.9f, 0.65f)[i] else 0.25f + random.nextFloat() * 0.75f
            drawRoundRect(color, Offset(i * 2 * w, size.height * (1 - v)), Size(w, size.height * v), CornerRadius(w / 2))
        }
    }
}

/** Follows the play position, but only while something plays and the screen is on display. */
@Composable
fun rememberPosition(link: PlayerLink, key: Any?, playing: Boolean): State<Long> {
    val state = remember { mutableLongStateOf(link.position) }
    val lifecycle = LocalLifecycleOwner.current
    LaunchedEffect(key, playing, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            do { state.longValue = link.position; delay(500) } while (playing)
        }
    }
    return state
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TrackRow(
    track: Track, modifier: Modifier = Modifier, number: Int? = null, showSource: Boolean = true,
    trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit,
) {
    val actions = LocalActions.current
    val colors = MaterialTheme.colorScheme
    val current = LocalPlayingKey.current == track.key
    Row(
        modifier.fillMaxWidth()
            .combinedClickable(onClickLabel = "Putar", onLongClickLabel = "Pilihan lagu", // Videos only play in the YouTube screen, so they get no player menu.
                onLongClick = if (track.source == Source.YOUTUBE) null else ({ actions.menu(track) }), onClick = onClick)
            .heightIn(min = 64.dp).padding(start = 20.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (number != null) Text(
            "$number", Modifier.width(28.dp), style = MaterialTheme.typography.titleSmall,
            color = if (number <= 3) colors.primary else colors.outline,
        )
        Cover(track.artwork, track.key, Modifier.size(48.dp))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                color = if (current) colors.primary else colors.onSurface,
            )
            Text(
                if (showSource) "${track.artist} · ${track.source.label}" else track.artist,
                style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Spacer(Modifier.width(8.dp))
        if (current) Equalizer(LocalIsPlaying.current)
        else if (track.durationMs > 0) Text(
            formatDuration(track.durationMs), style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"), color = colors.outline,
        )
        if (trailing != null) trailing()
        else Tap(R.drawable.ic_more_vert, "Pilihan untuk ${track.title}", colors.onSurfaceVariant, 20.dp) { actions.menu(track) }
    }
}

@Composable
fun CoverCard(title: String, subtitle: String, art: String, seed: String, width: Dp = 148.dp, round: Boolean = false, onClick: () -> Unit) {
    Column(
        Modifier.width(width).clip(CardShape).clickable(onClick = onClick).padding(4.dp),
        horizontalAlignment = if (round) Alignment.CenterHorizontally else Alignment.Start,
    ) {
        Cover(art, seed, Modifier.fillMaxWidth().aspectRatio(1f), if (round) CircleShape else CardShape)
        Spacer(Modifier.height(8.dp))
        Text(
            title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textAlign = if (round) TextAlign.Center else TextAlign.Start,
        )
        if (subtitle.isNotEmpty()) Text(
            subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun SectionTitle(title: String, note: String = "", modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) =
    Row(modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 32.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, Modifier.semantics { heading() }, style = MaterialTheme.typography.titleLarge)
            if (note.isNotEmpty()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        action?.invoke()
    }

@Composable
fun ScreenTitle(title: String, onBack: (() -> Unit)? = null, action: (@Composable () -> Unit)? = null) =
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) 20.dp else 4.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) { Tap(R.drawable.ic_arrow_back, "Kembali", onClick = onBack); Spacer(Modifier.width(4.dp)) }
        Text(
            title, Modifier.weight(1f).semantics { heading() }, maxLines = 1, overflow = TextOverflow.Ellipsis,
            style = if (onBack == null) MaterialTheme.typography.headlineMedium else MaterialTheme.typography.titleLarge,
        )
        action?.invoke()
    }

/** Empty and error states: what happened and the one thing to do about it. */
@Composable
fun Notice(@DrawableRes icon: Int, title: String, body: String, button: String? = null, onClick: () -> Unit = {}) =
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 40.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Glyph(icon, null, tint = MaterialTheme.colorScheme.outline, size = 36.dp)
        Spacer(Modifier.height(16.dp))
        Text(title, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        Spacer(Modifier.height(4.dp))
        Text(
            body, Modifier.widthIn(max = 360.dp), style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center,
        )
        if (button != null) { Spacer(Modifier.height(20.dp)); Button(onClick) { Text(button) } }
    }

/** Placeholder rows of the real size, so nothing jumps when the list arrives. */
@Composable
fun LoadingRows(count: Int = 6) = Column(Modifier.semantics { contentDescription = "Memuat" }) {
    val tone = MaterialTheme.colorScheme.surfaceContainerHigh
    repeat(count) {
        Row(Modifier.height(64.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(48.dp).clip(CoverShape).background(tone))
            Column(Modifier.padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(180.dp, 12.dp).clip(CircleShape).background(tone))
                Box(Modifier.size(110.dp, 10.dp).clip(CircleShape).background(tone))
            }
        }
    }
}

@Composable
fun LoadingCards() = Row(
    Modifier.padding(horizontal = 20.dp).semantics { contentDescription = "Memuat" }, horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    val tone = MaterialTheme.colorScheme.surfaceContainerHigh
    repeat(2) { Column { Box(Modifier.size(140.dp).clip(CardShape).background(tone)); Spacer(Modifier.height(52.dp)) } }
}

@Composable
fun PlayButtons(tracks: List<Track>) {
    val link = LocalActions.current.link
    Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button({ link.play(tracks) }, enabled = tracks.isNotEmpty()) {
            Glyph(R.drawable.ic_play_arrow_fill, null, size = 20.dp); Spacer(Modifier.width(6.dp)); Text("Putar semua")
        }
        TextButton({ link.shuffle(tracks) }, enabled = tracks.isNotEmpty()) {
            Glyph(R.drawable.ic_shuffle, null, size = 20.dp); Spacer(Modifier.width(6.dp)); Text("Acak")
        }
    }
}
