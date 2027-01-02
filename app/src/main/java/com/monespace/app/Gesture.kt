package com.monespace.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp

/** Déroulement d'une série de poses. */
data class GestureRun(
    val count: Int,
    val seconds: Int,
    val index: Int = 0,
    val leftMs: Long = seconds * 1000L,
    val paused: Boolean = false,
) {
    val done: Boolean get() = index >= count

    fun next() = copy(index = minOf(index + 1, count), leftMs = seconds * 1000L)
    fun toggle() = copy(paused = !paused)
    fun tick(ms: Long) = when {
        paused || done -> this
        leftMs > ms -> copy(leftMs = leftMs - ms)
        else -> next()
    }
}

/** Série choisie. [images] vide : le mannequin de Kansei. */
data class GestureSeries(
    val count: Int,
    val seconds: Int,
    val images: List<String> = emptyList(),
    val figure: Figure = Figure.MAN,
    val theme: Theme? = null,
)

fun shortTime(seconds: Int) = if (seconds < 60) "$seconds s" else "${seconds / 60} min"

/** Dessin de gestes : le choix de la série. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GestureScreen(
    images: List<Reference>,
    drawing: DrawingApp,
    onImages: () -> Unit,
    onStart: (GestureSeries, onTablet: Boolean) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var mine by rememberSaveable { mutableStateOf(false) }
    var seconds by rememberSaveable { mutableIntStateOf(60) }
    var count by rememberSaveable { mutableIntStateOf(10) }
    var figure by rememberSaveable { mutableStateOf(Figure.MAN) }
    var theme by rememberSaveable { mutableStateOf<Theme?>(null) }
    val useMine = mine && images.isNotEmpty()
    val series = GestureSeries(count, seconds, if (useMine) images.map { it.id } else emptyList(), figure, theme)
    val wide = LocalConfiguration.current.screenWidthDp >= 840

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Poses rapides", "Accueil", onBack)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
            Column(
                Modifier.weight(1.6f).fillMaxHeight().verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Choice("Modèle") {
                    Figure.entries.forEach {
                        FilterChip(
                            !useMine && figure == it,
                            onClick = {
                                mine = false
                                figure = it
                            },
                            label = { Text(it.label) },
                        )
                    }
                    FilterChip(
                        useMine, onClick = { mine = true }, enabled = images.isNotEmpty(),
                        label = { Text("Mes images (${images.size})") },
                    )
                    TextButton(onClick = onImages) { Text("Gérer mes images") }
                }
                if (!useMine) Choice("Poses") {
                    FilterChip(theme == null, onClick = { theme = null }, label = { Text("Toutes") })
                    Theme.entries.forEach { FilterChip(theme == it, onClick = { theme = it }, label = { Text(it.label) }) }
                }
                Choice("Temps par pose") {
                    listOf(30, 60, 120, 300).forEach {
                        FilterChip(seconds == it, onClick = { seconds = it }, label = { Text(shortTime(it)) })
                    }
                }
                Choice("Nombre de poses") {
                    listOf(5, 10, 20).forEach {
                        FilterChip(count == it, onClick = { count = it }, label = { Text("$it") })
                    }
                }
                Column(Modifier.fillMaxWidth().panel(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Pour chaque pose", style = MaterialTheme.typography.titleMedium)
                    Text("1. Une seule courbe, de la tête au pied qui porte le poids")
                    Text("2. L'inclinaison des épaules et du bassin")
                    Text("3. Les bras et les jambes, en traits simples")
                    Text("4. Les volumes, s'il reste du temps")
                }
                drawing.hint?.let { Text(it) }
            }
            if (wide) {
                val seed = remember { System.nanoTime() }
                var turn by remember { mutableIntStateOf(0) }
                val shot = remember(figure, theme, turn) { Shot.series(seed + turn, 1, figure, theme)[0] }
                Column(Modifier.weight(1f).fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                    MannequinView(shot, Modifier.weight(1f).fillMaxWidth(), turn = true)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Fais glisser pour tourner.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        TextButton(onClick = { turn++ }) { Text("Autre pose") }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Série de ${duration(count * seconds.toLong())}", Modifier.weight(1f))
            OutlinedButton(onClick = { onStart(series, false) }) { Text("Sur papier") }
            Button(onClick = { onStart(series, true) }, enabled = drawing.ready) {
                Text("Sur tablette")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Choice(label: String, chips: @Composable FlowRowScope.() -> Unit) {
    Text(label, style = MaterialTheme.typography.titleMedium)
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), content = chips)
}

@Composable
fun GestureCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    HomeCard("Poses rapides", "Dessin de gestes", "Séries de 30 s à 5 min", modifier) {
        FilledTonalButton(onClick = onOpen) { Text("Choisir") }
    }
}
