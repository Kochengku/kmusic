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

// Warm ink and the sunset of the app icon. The other colours on screen come from the covers.
private val Dark = darkColorScheme(
    primary = Color(0xFFFF8274), onPrimary = Color(0xFF3A0509),
    primaryContainer = Color(0xFF4A1722), onPrimaryContainer = Color(0xFFFFDAD5),
    secondary = Color(0xFFFFB37A), onSecondary = Color(0xFF3B1C02),
    secondaryContainer = Color(0xFF382A38), onSecondaryContainer = Color(0xFFF6EAF1),
    tertiary = Color(0xFFF58AC2), onTertiary = Color(0xFF3F0628),
    background = Color(0xFF100D13), onBackground = Color(0xFFF6F0F4),
    surface = Color(0xFF100D13), onSurface = Color(0xFFF6F0F4),
    surfaceVariant = Color(0xFF27212C), onSurfaceVariant = Color(0xFFB9AFBB),
    surfaceContainerLowest = Color(0xFF0B090D), surfaceContainerLow = Color(0xFF17131B),
    surfaceContainer = Color(0xFF1C1721), surfaceContainerHigh = Color(0xFF241E2A), surfaceContainerHighest = Color(0xFF302838),
    outline = Color(0xFF978C9A), outlineVariant = Color(0x24F6F0F4),
    inverseSurface = Color(0xFFF6F0F4), inverseOnSurface = Color(0xFF1C1721), inversePrimary = Color(0xFFB9203B),
    error = Color(0xFFFFB4AB), onError = Color(0xFF450A08), surfaceTint = Color.Transparent,
)
private val Light = lightColorScheme(
    primary = Color(0xFFB9203B), onPrimary = Color.White,
    primaryContainer = Color(0xFFFFDAD6), onPrimaryContainer = Color(0xFF41000B),
    secondary = Color(0xFF8A4A12), onSecondary = Color.White,
    secondaryContainer = Color(0xFFFBE3E0), onSecondaryContainer = Color(0xFF2B1518),
    tertiary = Color(0xFF9A1C68), onTertiary = Color.White,
    background = Color(0xFFFFF8F6), onBackground = Color(0xFF211A1C),
    surface = Color(0xFFFFF8F6), onSurface = Color(0xFF211A1C),
    surfaceVariant = Color(0xFFF7EBEA), onSurfaceVariant = Color(0xFF5E5054),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color.White,
    surfaceContainer = Color.White, surfaceContainerHigh = Color(0xFFF7EBEA), surfaceContainerHighest = Color(0xFFEFDFDE),
    outline = Color(0xFF7B6B6F), outlineVariant = Color(0x24211A1C),
    inverseSurface = Color(0xFF241E2A), inverseOnSurface = Color(0xFFF6F0F4), inversePrimary = Color(0xFFFF8274),
    error = Color(0xFFA8150F), onError = Color.White, surfaceTint = Color.Transparent,
)

/** The three colours of the icon. */
val Sunset = listOf(Color(0xFFFF9A4D), Color(0xFFFF4F64), Color(0xFFB3177C))

@OptIn(ExperimentalTextApi::class)
private fun jakarta(weight: FontWeight) =
    Font(R.font.jakarta, weight, variationSettings = FontVariation.Settings(FontVariation.weight(weight.weight)))

private val Jakarta = FontFamily(jakarta(FontWeight.Normal), jakarta(FontWeight.Medium), jakarta(FontWeight.SemiBold), jakarta(FontWeight.Bold), jakarta(FontWeight.ExtraBold))

private fun style(size: Int, line: Int, weight: FontWeight = FontWeight.Normal, tracking: Float = 0f) =
    TextStyle(fontFamily = Jakarta, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = tracking.sp)

private val Type = Typography(
    displayLarge = style(42, 48, FontWeight.ExtraBold, -1.2f), displayMedium = style(36, 42, FontWeight.ExtraBold, -1f),
    displaySmall = style(32, 38, FontWeight.ExtraBold, -0.8f), headlineLarge = style(30, 36, FontWeight.ExtraBold, -0.7f),
    headlineMedium = style(28, 34, FontWeight.ExtraBold, -0.6f), headlineSmall = style(24, 30, FontWeight.Bold, -0.4f),
    titleLarge = style(20, 26, FontWeight.Bold, -0.3f), titleMedium = style(16, 22, FontWeight.SemiBold),
    titleSmall = style(14, 20, FontWeight.SemiBold), bodyLarge = style(16, 24), bodyMedium = style(14, 21),
    bodySmall = style(13, 18), labelLarge = style(14, 20, FontWeight.Medium), labelMedium = style(12, 16, FontWeight.Medium),
    labelSmall = style(12, 16),
)

val CardShape = RoundedCornerShape(20.dp)
val CoverShape = RoundedCornerShape(12.dp)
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
    val tint = colors.surfaceContainer.copy(alpha = if (source != null) (if (dark) 0.55f else 0.62f) else 0.97f)
    val rim = if (dark) listOf(Color.White.copy(alpha = 0.30f), Color.White.copy(alpha = 0.06f))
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
