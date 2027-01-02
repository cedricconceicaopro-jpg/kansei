package com.monespace.app

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Bouton de retour, toujours en haut à gauche : pas besoin de la barre d'Android. */
@Composable
fun BackButton(label: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    FilledTonalButton(onBack, modifier, contentPadding = ButtonDefaults.ButtonWithIconContentPadding) {
        // Le texte dit déjà où l'on retourne.
        Icon(Icons.AutoMirrored.Filled.ArrowBack, null, Modifier.size(ButtonDefaults.IconSize))
        Spacer(Modifier.width(ButtonDefaults.IconSpacing))
        Text(label, maxLines = 1)
    }
}

/** Titre d'un écran et son bouton de retour. */
@Composable
fun Heading(title: String, backLabel: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BackButton(backLabel, onBack)
        Text(
            title, Modifier.weight(1f),
            style = MaterialTheme.typography.headlineMedium, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

/** Demande avant une action qu'on ne peut pas annuler. */
@Composable
fun ConfirmDialog(title: String, text: String, action: String, onConfirm: () -> Unit, onDismiss: () -> Unit) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = {
        Button(onClick = {
            onDismiss()
            onConfirm()
        }) { Text(action) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Annuler") } },
)

/** Carte de l'accueil : une rubrique et ses boutons. */
@Composable
fun HomeCard(
    label: String,
    title: String,
    detail: String,
    modifier: Modifier = Modifier,
    colors: CardColors = CardDefaults.cardColors(contentColor = MaterialTheme.colorScheme.onSurface),
    buttons: @Composable RowScope.() -> Unit,
) {
    Card(modifier, colors = colors) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = if (isShort()) 10.dp else 16.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                title,
                style = MaterialTheme.typography.titleLarge.let { if (isShort()) it.copy(fontSize = 18.sp, lineHeight = 24.sp) else it },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(detail, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(if (isShort()) 4.dp else 8.dp))
            Row(
                Modifier.align(Alignment.End),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                content = buttons,
            )
        }
    }
}

/** Première carte de l'accueil, mise en avant par sa couleur. */
@Composable
fun WarmupCard(warmup: WarmupState, onOpen: () -> Unit, onAgain: () -> Unit, modifier: Modifier = Modifier) {
    HomeCard(
        "Échauffement",
        "Traits et volumes",
        if (warmup.done) "C'est fait pour aujourd'hui" else "Environ ${warmup.attempt.exercise.minutes} min",
        modifier,
        CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        if (warmup.done) {
            TextButton(onClick = onAgain) { Text("Refaire") }
        } else {
            Button(onClick = onOpen) { Text(if (warmup.attempt.started) "Continuer" else "Commencer") }
        }
    }
}

@Composable
fun PartCard(
    part: Part,
    progress: Progress,
    onOpen: () -> Unit,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val attempt = progress.attempt(part)
    HomeCard(
        part.label,
        attempt?.exercise?.title ?: "Parcours terminé",
        "Étape ${minOf(progress.countDone(part) + 1, part.exercises.size)} sur ${part.exercises.size}",
        modifier,
    ) {
        if (attempt != null) {
            FilledTonalButton(onClick = onOpen) { Text("Dessiner") }
        } else {
            FilledTonalButton(onClick = onFinished) { Text("Déjà faits") }
        }
    }
}

@Composable
fun MangaCard(library: Library, onOpen: () -> Unit, onTrain: () -> Unit, modifier: Modifier = Modifier) {
    val current = library.current
    val next = current?.nextPage
    HomeCard(
        "Mes mangas",
        current?.title ?: "Aucun manga en cours",
        when {
            current == null -> "Idées en attente : ${library.ideas.size}"
            next == null -> "Toutes les pages sont finies"
            else -> "À faire : ${pageSteps[current.pages[next]]} de la page ${next + 1}"
        },
        modifier,
    ) {
        TextButton(onClick = onTrain) { Text("Exercices") }
        FilledTonalButton(onClick = onOpen) { Text("Ouvrir") }
    }
}

@Composable
fun SessionScreen(
    attempt: Attempt,
    heading: String,
    backLabel: String,
    drawing: DrawingApp,
    onToggle: (Int) -> Unit,
    onDraw: () -> Unit,
    onFinish: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onFinished: (() -> Unit)? = null,
    onVideo: (() -> Unit)? = null,
    side: (@Composable (Modifier) -> Unit)? = null,
) {
    val exercise = attempt.exercise
    val wide = LocalConfiguration.current.screenWidthDp >= 840
    val steps = @Composable { m: Modifier ->
        Column(m.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                "$heading, environ ${exercise.minutes} min",
                color = MaterialTheme.colorScheme.primary,
            )
            Text(exercise.title, style = MaterialTheme.typography.headlineMedium)
            Text(exercise.why, style = MaterialTheme.typography.bodyLarge)
            if (onVideo != null) OutlinedButton(onClick = onVideo) { Text("Voir la leçon en vidéo") }
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                exercise.steps.forEachIndexed { i, step ->
                    Row(
                        Modifier.fillMaxWidth().toggleable(
                            value = i in attempt.checked,
                            role = Role.Checkbox,
                            onValueChange = { onToggle(i) },
                        ).panel(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Checkbox(i in attempt.checked, onCheckedChange = null)
                        Text(step, style = MaterialTheme.typography.bodyLarge)
                    }
                }
            }
            Text("C'est fini quand : ${exercise.doneWhen}", style = MaterialTheme.typography.titleMedium)
            if (attempt.seconds > 0) Text("Temps passé à dessiner : ${duration(attempt.seconds)}")
            drawing.hint?.let { Text(it) }
            if (side != null && !wide) side(Modifier.fillMaxWidth().height(360.dp))
        }
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        BackButton(backLabel, onBack)
        if (side != null && wide) {
            Row(Modifier.weight(1f), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                steps(Modifier.weight(1.3f).fillMaxHeight())
                side(Modifier.weight(1f).fillMaxHeight())
            }
        } else {
            steps(Modifier.weight(1f).fillMaxWidth())
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        ) {
            if (onFinished != null) TextButton(onClick = onFinished) { Text("Déjà faits") }
            OutlinedButton(onClick = onFinish, enabled = attempt.canFinish) { Text("J'ai fini") }
            Button(onClick = onDraw, enabled = drawing.ready) { Text("Dessiner") }
        }
    }
}

/** Exercices déjà finis. Un seul peut être refait à la fois, pour rester sur « finir ». */
@Composable
fun FinishedScreen(
    finished: List<Exercise>,
    redo: Attempt?,
    timesRedone: (String) -> Int,
    onRedo: (Exercise) -> Unit,
    onStop: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Exercices finis", "Accueil", onBack)
        Text("Refaire un exercice ne change pas ta progression.")
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(finished, key = { it.id }) { exercise ->
                val current = redo?.exercise?.id == exercise.id
                Row(
                    Modifier.fillMaxWidth().panel(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(exercise.title, style = MaterialTheme.typography.titleMedium)
                        val times = timesRedone(exercise.id)
                        Text(
                            "Environ ${exercise.minutes} min" + if (times > 0) ", refait $times fois" else "",
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    if (current) TextButton(onClick = onStop) { Text("Arrêter") }
                    FilledTonalButton(
                        onClick = { onRedo(exercise) },
                        enabled = redo == null || current,
                    ) { Text(if (current) "Continuer" else "Refaire") }
                }
            }
        }
    }
}

fun duration(seconds: Long): String {
    val minutes = seconds / 60
    return when {
        minutes < 1 -> "moins d'une minute"
        minutes < 60 -> "$minutes min"
        else -> "${minutes / 60} h ${(minutes % 60).toString().padStart(2, '0')}"
    }
}
