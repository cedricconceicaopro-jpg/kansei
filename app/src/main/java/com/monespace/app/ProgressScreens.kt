package com.monespace.app

import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID

private val monthName = DateTimeFormatter.ofPattern("LLLL yyyy", Locale.FRENCH)
private val shortDate = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH)

/** Section « Mes progrès » : bilan, journal de dessins, comparaison avant / après. */
@Composable
fun ProgressSection(
    journal: Journal,
    onChange: (Journal) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val files = remember { DrawingFiles(context) }
    val scope = rememberCoroutineScope()
    val latest by rememberUpdatedState(journal)
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var comparing by rememberSaveable { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val open = journal[openId]

    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val id = UUID.randomUUID().toString()
            // Une image illisible ou trop lourde ne doit pas faire planter l'écran d'accueil.
            val result = withContext(Dispatchers.IO) { runCatching { files.import(uri, id) } }
            if (result.isSuccess) {
                val day = LocalDate.now()
                error = null
                onChange(latest.add(Drawing(id, day, "Dessin du ${day.format(shortDate)}")))
                openId = id
            } else {
                error = "Cette image n'a pas pu être ouverte. Essaie de l'exporter en PNG ou en JPEG."
            }
        }
    }

    BackHandler {
        when {
            open != null -> openId = null
            comparing -> comparing = false
            else -> onBack()
        }
    }

    when {
        open != null -> DrawingDetail(
            open, files,
            onChange = { onChange(journal.update(it)) },
            onDelete = {
                openId = null
                files.delete(open.id)
                onChange(journal.delete(open.id))
            },
            onBack = { openId = null },
            modifier = modifier.appear(open.id),
        )
        comparing && journal.drawings.size >= 2 ->
            Compare(journal.drawings, files, onBack = { comparing = false }, modifier = modifier.appear("comparer"))
        else -> Overview(
            journal, files, error,
            onOpen = { openId = it.id },
            onAdd = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            onCompare = { comparing = true },
            onBack = onBack,
            modifier = modifier.appear("calendrier"),
        )
    }
}

@Composable
private fun Overview(
    journal: Journal,
    files: DrawingFiles,
    error: String?,
    onOpen: (Drawing) -> Unit,
    onAdd: () -> Unit,
    onCompare: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    val today = LocalDate.now()
    var month by rememberSaveable { mutableStateOf(YearMonth.from(today)) }
    var selected by rememberSaveable { mutableStateOf(today) }
    val calendar = @Composable { m: Modifier ->
        Calendar(journal, today, month, selected, onMonth = { month = it }, onDay = { selected = it }, modifier = m)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Heading("Mes progrès", "Accueil", onBack)
        if (LocalConfiguration.current.screenWidthDp >= 840) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                calendar(Modifier.width(380.dp).verticalScroll(rememberScrollState()))
                DrawingGrid(Modifier.weight(1f)) { details(journal, today, selected, files, error, onOpen) }
            }
        } else {
            DrawingGrid(Modifier.weight(1f)) {
                wide("calendrier") { calendar(Modifier.fillMaxWidth().padding(bottom = 12.dp)) }
                details(journal, today, selected, files, error, onOpen)
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
            OutlinedButton(onClick = onCompare, enabled = journal.drawings.size >= 2) { Text("Avant / après") }
            Button(onClick = onAdd) { Text("Ajouter une photo") }
        }
    }
}

/** Ce qu'il manque pour que le jour passe au vert. */
fun dayStatus(journal: Journal, day: LocalDate): String {
    return if (day in journal.complete) "Jour réussi, ${duration(journal.seconds(day))} de dessin"
    else "${journal.seconds(day) / 60} min de dessin sur ${Journal.GOAL_SECONDS / 60}"
}

/** Seules les vignettes visibles sont chargées, même avec des centaines de dessins. */
@Composable
private fun DrawingGrid(modifier: Modifier, content: LazyGridScope.() -> Unit) = LazyVerticalGrid(
    GridCells.Adaptive(140.dp), modifier.fillMaxWidth(),
    verticalArrangement = Arrangement.spacedBy(12.dp),
    horizontalArrangement = Arrangement.spacedBy(12.dp),
    content = content,
)

private fun LazyGridScope.wide(key: String, content: @Composable () -> Unit) =
    item(key, span = { GridItemSpan(maxLineSpan) }) { content() }

private fun LazyGridScope.details(
    journal: Journal,
    today: LocalDate,
    day: LocalDate,
    files: DrawingFiles,
    error: String?,
    onOpen: (Drawing) -> Unit,
) {
    val ofDay = journal.drawingsOn(day)
    val others = journal.drawings.filter { it.date != day }.asReversed()
    wide("jour") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Label(if (day == today) "Aujourd'hui" else day.format(shortDate))
            val drawn = day == today || day in journal.complete || journal.seconds(day) > 0 || ofDay.isNotEmpty()
            Text(
                if (drawn) dayStatus(journal, day) else "Pas de dessin ce jour-là",
                style = MaterialTheme.typography.titleLarge,
            )
        }
    }
    items(ofDay, key = { it.id }) { Thumbnail(it, files, onOpen) }
    if (journal.toRework.isNotEmpty()) {
        wide("retravailler") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Label("À retravailler")
                journal.toRework.forEach { drawing ->
                    Column(Modifier.fillMaxWidth().clickable { onOpen(drawing) }.panel()) {
                        Text(drawing.rework, style = MaterialTheme.typography.bodyLarge)
                        Text(drawing.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    if (others.isNotEmpty()) {
        wide("autres") { Label("Mes autres dessins") }
        items(others, key = { it.id }) { Thumbnail(it, files, onOpen) }
    } else if (journal.drawings.isEmpty()) {
        wide("vide") {
            Text("Exporte un dessin depuis ton appli de dessin, puis ajoute-le ici. Garde aussi les ratés : ils montreront le chemin parcouru.")
        }
    }
}

@Composable
private fun Thumbnail(drawing: Drawing, files: DrawingFiles, onOpen: (Drawing) -> Unit) {
    Column(Modifier.clickable { onOpen(drawing) }) {
        LocalImage(
            drawing.id, files, 320, null,
            Modifier.fillMaxWidth().aspectRatio(1f), ContentScale.Crop,
        )
        Text(drawing.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun Label(text: String) =
    Text(text, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)

/**
 * Un mois entier, du lundi au dimanche.
 * Les semaines sont complétées par les mois voisins : le 1er du mois, la semaine passée reste visible.
 */
@Composable
internal fun MonthGrid(
    month: YearMonth,
    range: ClosedRange<YearMonth>,
    onMonth: (YearMonth) -> Unit,
    day: @Composable RowScope.(date: LocalDate, inMonth: Boolean) -> Unit,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(
            onClick = { onMonth(month.minusMonths(1)) },
            enabled = month > range.start,
        ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, "Mois précédent") }
        Text(
            month.format(monthName).replaceFirstChar { it.uppercase() },
            Modifier.weight(1f),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center,
        )
        IconButton(
            onClick = { onMonth(month.plusMonths(1)) },
            enabled = month < range.endInclusive,
        ) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, "Mois suivant") }
    }
    Row {
        listOf("lun", "mar", "mer", "jeu", "ven", "sam", "dim").forEach {
            Text(it, Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        }
    }
    val first = month.atDay(1)
    val before = first.dayOfWeek.value - 1
    repeat((before + month.lengthOfMonth() + 6) / 7) { week ->
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            repeat(7) { column ->
                val date = first.plusDays(week * 7L + column - before)
                day(date, YearMonth.from(date) == month)
            }
        }
    }
}

/** Case d'un jour : verte si [marked], grisée si on ne peut pas la toucher. */
@Composable
internal fun RowScope.DayCell(
    date: LocalDate,
    inMonth: Boolean,
    marked: Boolean,
    selected: Boolean,
    enabled: Boolean,
    today: LocalDate,
    markedText: String,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val background = when {
        marked -> colors.primary
        enabled -> colors.surfaceVariant
        else -> colors.surfaceVariant.copy(alpha = 0.35f)
    }
    Box(
        Modifier.weight(1f).height(44.dp).alpha(if (inMonth) 1f else 0.5f)
            .clip(MaterialTheme.shapes.small).background(background)
            .then(if (selected) Modifier.border(2.dp, colors.onSurface, MaterialTheme.shapes.small) else Modifier)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = date.format(shortDate) + if (marked) ", $markedText" else "" },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            color = if (marked) colors.onPrimary else if (enabled) colors.onSurface else colors.outline,
            fontWeight = if (date == today) FontWeight.Bold else null,
        )
    }
}

/** Les jours réussis sont verts. */
@Composable
internal fun Calendar(
    journal: Journal,
    today: LocalDate,
    month: YearMonth,
    selected: LocalDate,
    onMonth: (YearMonth) -> Unit,
    onDay: (LocalDate) -> Unit,
    modifier: Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        MonthGrid(month, YearMonth.of(2000, 1)..YearMonth.from(today), onMonth) { date, inMonth ->
            DayCell(date, inMonth, date in journal.complete, date == selected, date <= today, today, "réussi") {
                onDay(date)
                if (!inMonth) onMonth(YearMonth.from(date))
            }
        }
        Text(
            "Jours réussis : ${journal.completeIn(month)} ce mois-ci, ${journal.complete.size} en tout",
            Modifier.padding(top = 8.dp),
            style = MaterialTheme.typography.titleMedium,
        )
        Text("Un jour passe au vert avec 15 min dans une appli de dessin ouverte depuis Kansei.", color = colors.onSurfaceVariant)
    }
}

@Composable
private fun DrawingDetail(
    drawing: Drawing,
    files: DrawingFiles,
    onChange: (Drawing) -> Unit,
    onDelete: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var deleting by remember { mutableStateOf(false) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading(drawing.date.format(shortDate), "Mes progrès", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LocalImage(drawing.id, files, 1400, drawing.title, Modifier.fillMaxWidth().height(320.dp))
            OutlinedTextField(
                drawing.title, { onChange(drawing.copy(title = it)) }, Modifier.fillMaxWidth(),
                label = { Text("Titre") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            OutlinedTextField(
                drawing.rework, { onChange(drawing.copy(rework = it, solved = false)) }, Modifier.fillMaxWidth(),
                label = { Text("Un point à retravailler (facultatif)") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            )
            if (drawing.rework.isNotBlank()) {
                FilterChip(
                    drawing.solved,
                    onClick = { onChange(drawing.copy(solved = !drawing.solved)) },
                    label = { Text(if (drawing.solved) "Point réglé, bravo !" else "Marquer comme réglé") },
                )
            }
        }
        TextButton(onClick = { deleting = true }, Modifier.align(Alignment.End)) { Text("Supprimer") }
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Supprimer ce dessin du journal ?") },
            text = { Text("L'image d'origine reste dans ta galerie.") },
            confirmButton = { TextButton(onClick = onDelete) { Text("Supprimer le dessin") } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Garder") } },
        )
    }
}

@Composable
private fun Compare(drawings: List<Drawing>, files: DrawingFiles, onBack: () -> Unit, modifier: Modifier) {
    var left by rememberSaveable { mutableIntStateOf(0) }
    var right by rememberSaveable { mutableIntStateOf(drawings.lastIndex) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Avant / après", "Mes progrès", onBack)
        Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Side("Avant", drawings, left, files, Modifier.weight(1f)) { left = it }
            Side("Après", drawings, right, files, Modifier.weight(1f)) { right = it }
        }
    }
}

@Composable
private fun Side(
    label: String,
    drawings: List<Drawing>,
    index: Int,
    files: DrawingFiles,
    modifier: Modifier,
    onMove: (Int) -> Unit,
) {
    val drawing = drawings[index]
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Label(label)
        LocalImage(drawing.id, files, 1400, drawing.title, Modifier.fillMaxWidth().weight(1f))
        Text(drawing.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(drawing.date.format(shortDate), color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextButton(onClick = { onMove(index - 1) }, enabled = index > 0) { Text("Précédent") }
            TextButton(onClick = { onMove(index + 1) }, enabled = index < drawings.lastIndex) { Text("Suivant") }
        }
    }
}
