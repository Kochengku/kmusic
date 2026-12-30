package com.kmusic.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmusic.app.R
import com.kmusic.app.data.Prefs
import com.kmusic.app.player.PlayerState
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow

private val MiniSize = 216.dp to 44.dp
private val FullSize = 340.dp to 152.dp

/** The pill over other apps: small by default, larger with controls after a tap. */
@Composable
fun IslandPill(
    states: StateFlow<PlayerState>, prefs: StateFlow<Prefs?>, position: () -> Long, shown: MutableTransitionState<Boolean>,
    expanded: Boolean, onExpand: (Boolean) -> Unit, onToggle: () -> Unit, onNext: () -> Unit, onPrevious: () -> Unit,
    onClose: () -> Unit, onOpen: () -> Unit,
) = KmusicTheme(dark = true) {
    val state by states.collectAsStateWithLifecycle()
    val calm = prefs.collectAsStateWithLifecycle().value?.calm == true
    val track = state.track
    // The window takes its final size before growing and after shrinking, so it is laid out twice and not on every frame.
    var roomy by remember { mutableStateOf(false) }
    var touches by remember { mutableIntStateOf(0) }
    LaunchedEffect(expanded) { if (expanded) roomy = true else { delay(320); roomy = false } }
    LaunchedEffect(expanded, touches) { if (expanded) { delay(6_000); onExpand(false) } }
    val progress = remember { mutableLongStateOf(0L) }
    LaunchedEffect(state.playing, track?.key, expanded) {
        do { progress.longValue = position(); delay(if (expanded) 500 else 1_000) } while (state.playing)
    }
    val room = if (roomy) FullSize else MiniSize
    val open = expanded && roomy
    val spec = if (calm) snap() else spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.82f, stiffness = 420f)
    val w by animateDpAsState(if (open) FullSize.first else MiniSize.first, spec, label = "w")
    val h by animateDpAsState(if (open) FullSize.second else MiniSize.second, spec, label = "h")
    val corner by animateDpAsState(if (open) 32.dp else 22.dp, spec, label = "corner")

    CompositionLocalProvider(LocalCalm provides calm, LocalContentColor provides Color(0xFFEDEDED)) {
        Box(Modifier.padding(4.dp).size(room.first, room.second), contentAlignment = Alignment.TopCenter) {
            AnimatedVisibility(
                shown,
                enter = fadeIn(tween(if (calm) 0 else 220)) + scaleIn(tween(if (calm) 0 else 260), 0.4f, TransformOrigin(0.5f, 0f)),
                exit = fadeOut(tween(if (calm) 0 else 180)) + scaleOut(tween(if (calm) 0 else 220), 0.4f, TransformOrigin(0.5f, 0f)),
            ) {
                val shape = RoundedCornerShape(corner)
                val fraction = { if (state.durationMs > 0) (progress.longValue.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f }
                Box(Modifier.size(w, h).clip(shape).background(Color(0xFF0B0B0C)).border(1.dp, Color(0x24FFFFFF), shape)) {
                    if (!open) Row(
                        Modifier.fillMaxWidth().height(44.dp).clickable(onClickLabel = "Perbesar") { onExpand(true) }
                            .drawWithContent {
                                drawContent()
                                val y = size.height - 2.dp.toPx()
                                val x = 22.dp.toPx()
                                drawRect(Color(0xFFF2B84B), Offset(x, y), Size((size.width - 2 * x) * fraction(), 2.dp.toPx()))
                            }.padding(start = 8.dp, end = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Cover(track?.artwork.orEmpty(), track?.key.orEmpty(), Modifier.size(28.dp), CircleShape)
                        Text(
                            track?.title.orEmpty(), Modifier.weight(1f).padding(horizontal = 10.dp), style = MaterialTheme.typography.labelMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        Equalizer(state.playing, Modifier.size(16.dp))
                    } else Column(Modifier.fillMaxHeight().padding(12.dp), verticalArrangement = Arrangement.SpaceBetween) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Row(Modifier.weight(1f).clip(CoverShape).clickable(onClickLabel = "Buka Kmusic", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
                                Cover(track?.artwork.orEmpty(), track?.key.orEmpty(), Modifier.size(52.dp))
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text(track?.title.orEmpty(), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(track?.artist.orEmpty(), style = MaterialTheme.typography.labelSmall, color = Color(0xFFA9A9AE), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                Equalizer(state.playing)
                            }
                            Spacer(Modifier.width(4.dp))
                            Tap(R.drawable.ic_close, "Sembunyikan sampai Kmusic dibuka lagi", Color(0xFFA9A9AE), 18.dp, onClick = onClose)
                        }
                        Box(
                            Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(3.dp).clip(CircleShape).background(Color(0x33FFFFFF))
                                .drawWithContent { drawRect(Color(0xFFF2B84B), size = Size(size.width * fraction(), size.height)) },
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                            Tap(R.drawable.ic_skip_previous_fill, "Sebelumnya", size = 28.dp) { touches++; onPrevious() }
                            Tap(if (state.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill, if (state.playing) "Jeda" else "Putar", size = 34.dp) { touches++; onToggle() }
                            Tap(R.drawable.ic_skip_next_fill, "Berikutnya", size = 28.dp) { touches++; onNext() }
                            Tap(R.drawable.ic_keyboard_arrow_up, "Kecilkan", Color(0xFFA9A9AE)) { onExpand(false) }
                        }
                    }
                }
            }
        }
    }
}
