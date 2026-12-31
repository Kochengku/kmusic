package com.kmusic.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.kmusic.app.R
import com.kmusic.app.player.PlayerLink
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Every movement in Kmusic comes from here, so all of it stops together when the user asks for calm.
// What moves all the time is read only while drawing: nothing is laid out or composed again for it.

/** Seconds since the start, at most 30 times a second, and only while [running] and on display. */
@Composable
fun rememberClock(running: Boolean = true): State<Float> {
    val time = remember { mutableFloatStateOf(0f) }
    val calm = LocalCalm.current
    LaunchedEffect(running, calm) {
        if (!running || calm) return@LaunchedEffect
        var last = withFrameNanos { it }
        while (true) withFrameNanos {
            val step = it - last
            if (step >= 30_000_000L) {
                time.floatValue += minOf(step / 1e9f, 0.1f)
                last = it
            }
        }
    }
    return time
}

/** Shrinks a little under the finger and springs back. */
fun Modifier.press(source: InteractionSource, to: Float = 0.95f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed && !LocalCalm.current) to else 1f, spring(0.45f, 700f), label = "press")
    graphicsLayer { scaleX = scale; scaleY = scale }
}

/** Fades and rises into place, once. Neighbours follow each other by [index]. */
fun Modifier.rise(index: Int = 0): Modifier = composed {
    val calm = LocalCalm.current
    var done by rememberSaveable { mutableStateOf(false) }
    val at = remember { Animatable(if (done || calm) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (at.value < 1f) {
            delay(minOf(index, 6) * 45L)
            done = true
            at.animateTo(1f, spring(0.78f, 260f))
        }
    }
    graphicsLayer {
        alpha = at.value.coerceIn(0f, 1f)
        translationY = (1f - at.value) * 36.dp.toPx()
    }
}

/** A band of light that passes over a placeholder. */
fun Modifier.shimmer(): Modifier = composed {
    val time by rememberClock()
    val light = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)
    drawBehind {
        val x = (time * 0.7f % 1f) * 3f * size.width - size.width
        drawRect(Brush.horizontalGradient(listOf(Color.Transparent, light, Color.Transparent), x, x + size.width))
    }
}

/** Slow light in the colours of the music. [bottom] is the colour it fades into. */
@Composable
fun Aurora(colors: List<Color>, bottom: Color, modifier: Modifier = Modifier, strength: Float = 1f, running: Boolean = true) {
    val time by rememberClock(running)
    Canvas(modifier) {
        val t = time * 0.35f
        colors.forEachIndexed { i, color ->
            val turn = t * (1f + i * 0.3f) + i * 2.1f
            val center = Offset(
                size.width * (0.5f + 0.42f * cos(turn)),
                size.height * (0.28f + 0.22f * sin(turn * 1.3f + i)),
            )
            val radius = size.maxDimension * (0.46f + 0.06f * sin(turn * 0.8f))
            drawCircle(Brush.radialGradient(listOf(color.copy(alpha = 0.60f * strength), Color.Transparent), center, radius), radius, center)
        }
        drawRect(Brush.verticalGradient(listOf(Color.Transparent, bottom.copy(alpha = 0.72f), bottom)))
    }
}

private val Letter = listOf(listOf(0f to 1f), listOf(0.36f to 0.64f), listOf(0.10f to 0.33f, 0.67f to 0.90f), listOf(-0.06f to 0.08f, 0.92f to 1.06f))

/** The K of the icon. While [dancing] its bars move like an equaliser. */
@Composable
fun Logo(modifier: Modifier = Modifier, dancing: Boolean = true, brush: Brush = Brush.linearGradient(Sunset)) {
    val time by rememberClock(dancing)
    val grown = remember { Animatable(0f) }
    val calm = LocalCalm.current
    LaunchedEffect(Unit) { if (calm) grown.snapTo(1f) else grown.animateTo(1f, spring(0.5f, 90f)) }
    Canvas(modifier) {
        val w = size.width * 0.17f
        val gap = (size.width - w) / 3
        val top = size.height * 0.08f + w / 2
        val tall = size.height * 0.84f - w
        Letter.forEachIndexed { i, parts ->
            val swing = if (dancing && !calm) 0.07f * sin(time * (5f + i) + i * 1.7f) else 0f
            parts.forEach { (from, to) ->
                val middle = (from + to) / 2
                val half = ((to - from) / 2 * grown.value + swing).coerceAtLeast(0.001f)
                val x = w / 2 + i * gap
                drawLine(brush, Offset(x, top + tall * (middle - half)), Offset(x, top + tall * (middle + half)), w, StrokeCap.Round)
            }
        }
    }
}

/** Play and pause turn into each other. */
@Composable
fun PlayGlyph(playing: Boolean, tint: Color, size: Dp) = AnimatedContent(
    playing, contentAlignment = Alignment.Center, label = "play",
    transitionSpec = { (scaleIn(spring(0.5f, 500f), 0.4f) + fadeIn(tween(120))) togetherWith (scaleOut(tween(110), 0.4f) + fadeOut(tween(90))) },
) { on -> Glyph(if (on) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill, if (on) "Jeda" else "Putar", tint = tint, size = size) }

/** The one large button of a player: round while paused, squarer while it plays. */
@Composable
fun PlayButton(playing: Boolean, size: Dp, buffering: Boolean, onClick: () -> Unit) {
    val source = remember { MutableInteractionSource() }
    val corner by animateFloatAsState(if (playing) 34f else 50f, spring(0.5f, 300f), label = "corner")
    val shape = RoundedCornerShape(corner.coerceIn(0f, 50f).toInt())
    Box(
        Modifier.size(size).press(source, 0.88f).clip(shape).background(Brush.linearGradient(Sunset))
            .clickable(source, LocalIndication.current, onClickLabel = if (playing) "Jeda" else "Putar", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        if (buffering) CircularProgressIndicator(Modifier.size(size * 0.46f).semantics { contentDescription = "Memuat lagu" }, color = Color.White, strokeWidth = 3.dp)
        else PlayGlyph(playing, Color.White, size * 0.52f)
    }
}

/** The heart jumps and throws sparks when a song becomes a favourite. */
@Composable
fun Heart(liked: Boolean, idle: Color, onClick: () -> Unit) {
    val scope = rememberCoroutineScope()
    val calm = LocalCalm.current
    val pop = remember { Animatable(1f) }
    val sparks = remember { Animatable(1f) }
    val color = MaterialTheme.colorScheme.primary
    IconButton({
        if (!liked && !calm) {
            scope.launch { pop.snapTo(0.6f); pop.animateTo(1f, spring(0.32f, 420f)) }
            scope.launch { sparks.snapTo(0f); sparks.animateTo(1f, tween(520)) }
        }
        onClick()
    }, Modifier.size(48.dp).drawBehind {
        val u = sparks.value
        if (u < 1f) for (i in 0 until 8) {
            val angle = i * PI.toFloat() / 4 + 0.3f
            val far = size.minDimension * (0.22f + 0.34f * u)
            drawCircle(Sunset[i % 3].copy(alpha = 1f - u), 3.dp.toPx() * (1f - u * 0.5f), center + Offset(cos(angle) * far, sin(angle) * far))
        }
    }) {
        Glyph(
            if (liked) R.drawable.ic_favorite_fill else R.drawable.ic_favorite, if (liked) "Batal suka" else "Suka",
            Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value }, if (liked) color else idle, 26.dp,
        )
    }
}

/** The part already played is a wave that runs while the music does and lies flat when it pauses. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WaveSlider(value: Float, playing: Boolean, onChange: (Float) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val time by rememberClock(playing)
    val calm = LocalCalm.current
    val height by animateFloatAsState(if (playing && !calm) 1f else 0f, spring(0.7f, 120f), label = "wave")
    val path = remember { Path() }
    Slider(
        value = value, onValueChange = onChange, modifier = modifier.semantics { contentDescription = "Posisi lagu" }, onValueChangeFinished = onDone,
        thumb = {
            Canvas(Modifier.size(20.dp)) { drawCircle(Color.White, size.minDimension * 0.42f) }
        },
        track = { state ->
            Canvas(Modifier.fillMaxWidth().height(24.dp)) {
                val y = size.height / 2
                val line = 4.dp.toPx()
                val at = size.width * state.value.coerceIn(0f, 1f)
                drawLine(Color.White.copy(alpha = 0.25f), Offset(at, y), Offset(size.width, y), line, StrokeCap.Round)
                val lift = 5.dp.toPx() * height
                val length = 34.dp.toPx()
                path.rewind()
                path.moveTo(0f, y)
                var x = 0f
                while (x < at) {
                    // The wave calms down close to the thumb and at the start.
                    val edge = minOf(1f, x / length, (at - x) / length)
                    path.lineTo(x, y + sin(x / length * 2 * PI.toFloat() - time * 5f) * lift * edge)
                    x += 3f
                }
                path.lineTo(at, y)
                drawPath(path, Color.White, style = Stroke(line, cap = StrokeCap.Round))
            }
        },
    )
}

/** Sideways: next or previous song. The content follows the finger and comes in from the other side. */
fun Modifier.swipeSongs(link: PlayerLink): Modifier = composed {
    val scope = rememberCoroutineScope()
    val shift = remember { Animatable(0f) }
    var width by remember { mutableFloatStateOf(1f) }
    draggable(
        rememberDraggableState { d -> scope.launch { shift.snapTo(shift.value + d) } }, Orientation.Horizontal,
        onDragStopped = { speed ->
            if (abs(shift.value) > width * 0.25f || abs(speed) > 1_400f) {
                val side = if ((if (abs(speed) > 1_400f) speed else shift.value) < 0) -1f else 1f
                shift.animateTo(side * width * 1.1f, tween(140))
                if (side < 0) link.next() else link.previous()
                shift.snapTo(-side * width * 0.6f)
            }
            shift.animateTo(0f, spring(0.72f, 320f))
        },
    ).graphicsLayer {
        width = size.width.coerceAtLeast(1f)
        translationX = shift.value
        rotationZ = shift.value / width * 5f
        alpha = 1f - (abs(shift.value) / width * 0.7f).coerceIn(0f, 0.9f)
    }
}
