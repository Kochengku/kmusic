package com.kmusic.app.ui

import android.os.Build
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kmusic.app.R
import com.kmusic.app.data.ThemeMode

// Graphite neutrals and one turmeric accent. The colour on screen comes from the covers.
private val Dark = darkColorScheme(
    primary = Color(0xFFF2B84B), onPrimary = Color(0xFF241800),
    primaryContainer = Color(0xFF3A2E14), onPrimaryContainer = Color(0xFFF7D28C),
    secondary = Color(0xFFA1A1A6), onSecondary = Color(0xFF141415),
    secondaryContainer = Color(0xFF2C2C2F), onSecondaryContainer = Color(0xFFEDEDED),
    tertiary = Color(0xFFF2B84B), onTertiary = Color(0xFF241800),
    background = Color(0xFF141415), onBackground = Color(0xFFEDEDED),
    surface = Color(0xFF141415), onSurface = Color(0xFFEDEDED),
    surfaceVariant = Color(0xFF232325), onSurfaceVariant = Color(0xFFA9A9AE),
    surfaceContainerLowest = Color(0xFF0F0F10), surfaceContainerLow = Color(0xFF19191B),
    surfaceContainer = Color(0xFF1C1C1E), surfaceContainerHigh = Color(0xFF232325), surfaceContainerHighest = Color(0xFF2C2C2F),
    outline = Color(0xFF8E8E94), outlineVariant = Color(0x1FEDEDED),
    inverseSurface = Color(0xFFEDEDED), inverseOnSurface = Color(0xFF19191B), inversePrimary = Color(0xFF805300),
    error = Color(0xFFF2777A), onError = Color(0xFF2B0A0B), surfaceTint = Color.Transparent,
)
private val Light = lightColorScheme(
    primary = Color(0xFF805300), onPrimary = Color.White,
    primaryContainer = Color(0xFFFBE6BD), onPrimaryContainer = Color(0xFF3D2800),
    secondary = Color(0xFF525252), onSecondary = Color.White,
    secondaryContainer = Color(0xFFE9E9EB), onSecondaryContainer = Color(0xFF171717),
    tertiary = Color(0xFF805300), onTertiary = Color.White,
    background = Color(0xFFFAFAFA), onBackground = Color(0xFF171717),
    surface = Color(0xFFFAFAFA), onSurface = Color(0xFF171717),
    surfaceVariant = Color(0xFFF0F0F1), onSurfaceVariant = Color(0xFF525252),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF0F0F1), surfaceContainerHighest = Color(0xFFE6E6E8),
    outline = Color(0xFF6E6E73), outlineVariant = Color(0x1F171717),
    inverseSurface = Color(0xFF232325), inverseOnSurface = Color(0xFFEDEDED), inversePrimary = Color(0xFFF2B84B),
    error = Color(0xFFC62828), onError = Color.White, surfaceTint = Color.Transparent,
)

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: FontWeight) =
    Font(R.font.jakarta, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Jakarta = FontFamily(jakarta(FontWeight.Normal), jakarta(FontWeight.Medium), jakarta(FontWeight.SemiBold))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    TextStyle(fontFamily = Jakarta, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

private val Type = Typography(
    displayLarge = style(40, 48, FontWeight.SemiBold, -0.8f), displayMedium = style(34, 42, FontWeight.SemiBold, -0.6f),
    displaySmall = style(30, 38, FontWeight.SemiBold, -0.5f), headlineLarge = style(28, 36, FontWeight.SemiBold, -0.4f),
    headlineMedium = style(24, 32, FontWeight.SemiBold, -0.3f), headlineSmall = style(22, 28, FontWeight.SemiBold, -0.2f),
    titleLarge = style(18, 26, FontWeight.SemiBold), titleMedium = style(16, 24, FontWeight.Medium),
    titleSmall = style(14, 20, FontWeight.Medium), bodyLarge = style(16, 24), bodyMedium = style(14, 21),
    bodySmall = style(13, 18), labelLarge = style(14, 20, FontWeight.Medium), labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(12, 16),
)

val CardShape = RoundedCornerShape(16.dp)
val CoverShape = RoundedCornerShape(10.dp)
val DockShape = RoundedCornerShape(28.dp)

/** True when the user asked for less motion or for battery saving. */
val LocalCalm = compositionLocalOf { false }

@Composable
fun ThemeMode.isDark() = when (this) {
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}

@Composable
fun KmusicTheme(dark: Boolean, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (dark) Dark else Light, typography = Type, content = content)

// Glass. The screen is recorded once into a layer; the dock draws that layer again, blurred, behind itself.
// Only the dock does this, so the cost stays small. Without a layer the surface is simply almost opaque.

val LocalGlass = compositionLocalOf<GraphicsLayer?> { null }

fun blurSupported() = Build.VERSION.SDK_INT >= 31

fun Modifier.glassSource(layer: GraphicsLayer?): Modifier = if (layer == null) this else drawWithContent {
    layer.record { this@drawWithContent.drawContent() }
    drawLayer(layer)
}

fun Modifier.glass(shape: Shape): Modifier = composed {
    val source = LocalGlass.current
    val colors = MaterialTheme.colorScheme
    val dark = colors.background.luminance() < 0.5f
    val blurred = rememberGraphicsLayer()
    var at by remember { mutableStateOf(Offset.Zero) }
    val tint = colors.surfaceContainer.copy(alpha = if (source != null) (if (dark) 0.62f else 0.68f) else 0.97f)
    val rim = if (dark) listOf(Color.White.copy(alpha = 0.22f), Color.White.copy(alpha = 0.05f))
    else listOf(Color.White, Color.Black.copy(alpha = 0.10f))
    onGloballyPositioned { at = it.positionInRoot() }
        .clip(shape)
        .drawBehind {
            if (source != null) {
                val radius = 22.dp.toPx()
                blurred.renderEffect = BlurEffect(radius, radius, TileMode.Clamp)
                blurred.record { translate(-at.x, -at.y) { drawLayer(source) } }
                drawLayer(blurred)
            }
            drawRect(tint)
        }
        .border(1.dp, Brush.verticalGradient(rim), shape)
}
