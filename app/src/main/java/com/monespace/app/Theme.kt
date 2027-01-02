package com.monespace.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

private val zen = FontFamily(
    // Le dessin « Regular » est trop fin sur fond sombre.
    Font(R.font.zen_medium, FontWeight.Normal),
    Font(R.font.zen_medium, FontWeight.Medium),
    Font(R.font.zen_bold, FontWeight.Bold),
)

private fun TextStyle.zen(weight: FontWeight? = fontWeight) = copy(fontFamily = zen, fontWeight = weight)

private val typography = Typography().run {
    Typography(
        displayLarge = displayLarge.zen(FontWeight.Medium),
        displayMedium = displayMedium.zen(),
        displaySmall = displaySmall.zen(),
        headlineLarge = headlineLarge.zen(FontWeight.Bold),
        headlineMedium = headlineMedium.zen(FontWeight.Bold),
        headlineSmall = headlineSmall.zen(FontWeight.Bold),
        titleLarge = titleLarge.zen(FontWeight.Bold),
        titleMedium = titleMedium.zen(FontWeight.Bold),
        titleSmall = titleSmall.zen(FontWeight.Bold),
        bodyLarge = bodyLarge.zen(),
        bodyMedium = bodyMedium.zen(),
        bodySmall = bodySmall.zen(),
        labelLarge = labelLarge.zen(FontWeight.Bold),
        labelMedium = labelMedium.zen(),
        labelSmall = labelSmall.zen(),
    )
}

/** Couleurs de l'icône : encre bleu nuit, vert du cercle, or de la plume. */
private val colors = darkColorScheme(
    primary = Color(0xFF7FD1AE),
    onPrimary = Color(0xFF08281C),
    primaryContainer = Color(0xFF1D4A3A),
    onPrimaryContainer = Color(0xFFE3F5EC),
    secondaryContainer = Color(0xFF2F4250),
    onSecondaryContainer = Color(0xFFE1E9EF),
    tertiary = Color(0xFFF4C95D),
    onTertiary = Color(0xFF3A2C00),
    background = Color(0xFF101820),
    onBackground = Color(0xFFE8EEF2),
    surface = Color(0xFF101820),
    onSurface = Color(0xFFE8EEF2),
    surfaceVariant = Color(0xFF1F2D39),
    onSurfaceVariant = Color(0xFFA9B8C3),
    surfaceContainerLow = Color(0xFF15202A),
    surfaceContainer = Color(0xFF1A2631),
    surfaceContainerHigh = Color(0xFF1F2D39),
    surfaceContainerHighest = Color(0xFF1F2D39),
    outline = Color(0xFF6A7E8C),
    outlineVariant = Color(0xFF2F4250),
)

private val shapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(20.dp),
    large = RoundedCornerShape(24.dp),
)

@Composable
fun SpaceTheme(content: @Composable () -> Unit) {
    MaterialTheme(colors, shapes, typography) {
        Surface(Modifier.fillMaxSize(), content = content)
    }
}

/** Écran peu haut, comme une tablette de 8 pouces en paysage : tout est un peu plus serré. */
@Composable
fun isShort(): Boolean {
    // Selon la version d'Android, la hauteur annoncée compte ou non les barres : on les retire toujours.
    val bars = WindowInsets.systemBars.asPaddingValues()
    val free = LocalConfiguration.current.screenHeightDp.dp - bars.calculateTopPadding() - bars.calculateBottomPadding()
    return free < 640.dp
}

/** Apparition douce d'un écran à chaque changement de [key]. */
@Composable
fun Modifier.appear(key: Any?): Modifier {
    val shown = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { shown.animateTo(1f, tween(260)) }
    return graphicsLayer {
        alpha = shown.value
        translationY = (1 - shown.value) * 14.dp.toPx()
    }
}

/** Fond d'une ligne de liste. */
@Composable
fun Modifier.panel(): Modifier =
    clip(MaterialTheme.shapes.medium)
        .background(MaterialTheme.colorScheme.surfaceContainer)
        .padding(horizontal = 16.dp, vertical = 12.dp)

/**
 * Le cercle de l'icône, tracé au pinceau. Il avance avec les minutes dessinées et ne se
 * referme que lorsque le jour est réussi.
 */
@Composable
fun DayCircle(seconds: Long, complete: Boolean, modifier: Modifier = Modifier) {
    val target = if (complete) 1f else (seconds.toFloat() / Journal.GOAL_SECONDS).coerceIn(0f, 1f) * 0.9f
    val progress by animateFloatAsState(target, tween(900), label = "cercle")
    val brush = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.surfaceVariant
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val thick = size.minDimension * 0.11f
            val area = Size(size.width - thick, size.height - thick)
            val corner = Offset(thick / 2, thick / 2)
            drawArc(track, 0f, 360f, false, corner, area, style = Stroke(thick * 0.35f))
            val steps = (progress * 60).toInt()
            for (i in 0 until steps) {
                // Le trait s'affine comme un pinceau qui se vide.
                val width = thick * (1f - 0.7f * i / 60)
                drawArc(brush, -60f + i * 6f, 6.6f, false, corner, area, style = Stroke(width, cap = StrokeCap.Round))
            }
        }
        if (complete) {
            Icon(Icons.Default.Check, "Jour réussi", Modifier.size(36.dp), tint = brush)
        } else {
            Text("${seconds / 60}", style = MaterialTheme.typography.headlineMedium)
        }
    }
}
