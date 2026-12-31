package com.monespace.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.util.UUID

/** Section « Mes mangas » : liste, fiche d'un manga, questions sur l'histoire. */
@Composable
fun MangaSection(
    library: Library,
    onChange: (Library) -> Unit,
    canDraw: Boolean,
    onDraw: () -> Unit,
    onAssistant: (manga: Manga, draft: String) -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    var question by rememberSaveable { mutableIntStateOf(-1) }
    val open = library[openId]

    BackHandler {
        when {
            question >= 0 -> question = -1
            open != null -> openId = null
            else -> onBack()
        }
    }

    when {
        open == null -> MangaList(
            library,
            onOpen = { openId = it.id },
            onNew = {
                val manga = Manga(UUID.randomUUID().toString())
                onChange(library.add(manga))
                openId = manga.id
                question = 0
            },
            onBack = onBack,
            modifier = modifier.appear("liste"),
        )
        question in storyQuestions.indices -> QuestionScreen(
            open, question,
            onAnswer = { onChange(library.update(open.answer(storyQuestions[question].id, it))) },
            onMove = { question = if (it in storyQuestions.indices) it else -1 },
            onClose = { question = -1 },
            onAssistant = {
                onAssistant(open, "Aide-moi à répondre à cette question : ${storyQuestions[question].title}")
            },
            modifier = modifier.appear(question),
        )
        else -> MangaDetail(
            open, library, onChange,
            onQuestion = { question = it },
            canDraw = canDraw,
            onDraw = onDraw,
            onAssistant = { onAssistant(open, "") },
            onBack = { openId = null },
            modifier = modifier.appear("fiche"),
        )
    }
}

@Composable
private fun MangaList(
    library: Library,
    onOpen: (Manga) -> Unit,
    onNew: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Mes mangas", "Accueil", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Section("En cours", listOfNotNull(library.current), "Aucun manga en cours.", onOpen) {
                "${it.finishedPages} pages finies sur ${it.pages.size}"
            }
            Section("Idées en attente", library.ideas, "Aucune idée en attente.", onOpen) {
                when {
                    it.pages.isNotEmpty() -> "Mis de côté, ${it.finishedPages} pages finies sur ${it.pages.size}"
                    it.storyReady -> "Histoire prête"
                    else -> "${it.answers.values.count(String::isNotBlank)} réponses sur ${storyQuestions.size}"
                }
            }
            if (library.finished.isNotEmpty()) {
                Section("Finis", library.finished, "", onOpen) { pagesLabel(it.pages.size) }
            }
        }
        Button(onClick = onNew, Modifier.align(Alignment.End)) { Text("Nouvelle idée") }
    }
}

@Composable
private fun Section(
    title: String,
    mangas: List<Manga>,
    empty: String,
    onOpen: (Manga) -> Unit,
    detail: (Manga) -> String,
) {
    Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    if (mangas.isEmpty()) Text(empty)
    mangas.forEach { manga ->
        Row(
            Modifier.fillMaxWidth().panel(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(manga.title, style = MaterialTheme.typography.titleMedium, maxLines = 2)
                Text(detail(manga), color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onClick = { onOpen(manga) }) { Text("Ouvrir") }
        }
    }
    Spacer(Modifier.height(8.dp))
}

@Composable
private fun QuestionScreen(
    manga: Manga,
    index: Int,
    onAnswer: (String) -> Unit,
    onMove: (Int) -> Unit,
    onClose: () -> Unit,
    onAssistant: () -> Unit,
    modifier: Modifier,
) {
    val question = storyQuestions[index]
    var hint by rememberSaveable(question.id) { mutableIntStateOf(-1) }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                "Question ${index + 1} sur ${storyQuestions.size}",
                color = MaterialTheme.colorScheme.primary,
            )
            Text(question.title, style = MaterialTheme.typography.headlineSmall)
            Text(question.help)
            OutlinedTextField(
                value = manga.answers[question.id].orEmpty(),
                onValueChange = onAnswer,
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Ta réponse") },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                minLines = 2,
            )
            if (hint >= 0) {
                Text("Piste : ${question.hints[hint]}", style = MaterialTheme.typography.bodyLarge)
            }
            TextButton(onClick = onAssistant) { Text("Demander à l'assistant") }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedButton(onClick = { hint = (hint + 1) % question.hints.size }) {
                Text(if (hint < 0) "Donne-moi une piste" else "Une autre piste")
            }
            Spacer(Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("Fiche") }
            if (index > 0) TextButton(onClick = { onMove(index - 1) }) { Text("Précédent") }
            Button(onClick = { onMove(index + 1) }) {
                Text(if (index == storyQuestions.lastIndex) "Terminer" else "Suivant")
            }
        }
    }
}

@Composable
private fun MangaDetail(
    manga: Manga,
    library: Library,
    onChange: (Library) -> Unit,
    onQuestion: (Int) -> Unit,
    canDraw: Boolean,
    onDraw: () -> Unit,
    onAssistant: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier,
) {
    var deleting by remember { mutableStateOf(false) }
    var length by rememberSaveable(manga.id) { mutableIntStateOf(library.advisedLength) }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading(manga.title, "Mes mangas", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (manga.status == MangaStatus.CURRENT) {
                Pages(manga) { onChange(library.update(it)) }
            }
            if (manga.status == MangaStatus.IDEA && manga.storyReady) {
                if (library.current != null) {
                    Text("Finis d'abord « ${library.current!!.title} ». Cette idée t'attend ici.")
                } else if (manga.pages.isEmpty()) {
                    Text("Longueur (conseillée : ${pagesLabel(library.advisedLength)})")
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Library.lengths.forEach {
                            FilterChip(length == it, onClick = { length = it }, label = { Text(pagesLabel(it)) })
                        }
                    }
                }
            }
            Text("Histoire", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            storyQuestions.forEachIndexed { i, q ->
                Row(Modifier.fillMaxWidth().panel(), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(q.title, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            manga.answers[q.id].orEmpty().ifBlank { "Pas encore de réponse" },
                            style = MaterialTheme.typography.bodyLarge,
                        )
                    }
                    TextButton(onClick = { onQuestion(i) }) { Text("Modifier") }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End),
        ) {
            TextButton(onClick = onAssistant) { Text("Assistant") }
            when (manga.status) {
                MangaStatus.IDEA -> {
                    TextButton(onClick = { deleting = true }) { Text("Supprimer") }
                    val next = manga.firstUnanswered
                    if (next != null) {
                        Button(onClick = { onQuestion(next) }) { Text("Continuer l'histoire") }
                    } else {
                        Button(
                            onClick = { onChange(library.start(manga.id, length)) },
                            enabled = library.current == null,
                        ) { Text(if (manga.pages.isEmpty()) "Commencer ce manga" else "Reprendre ce manga") }
                    }
                }
                MangaStatus.CURRENT -> {
                    TextButton(onClick = { onChange(library.setAside(manga.id)) }) { Text("Mettre de côté") }
                    OutlinedButton(
                        onClick = { onChange(library.finish(manga.id)) },
                        enabled = manga.allPagesDone,
                    ) { Text("Manga fini") }
                    Button(onClick = onDraw, enabled = canDraw) { Text("Dessiner") }
                }
                MangaStatus.FINISHED -> Text("Fini : ${pagesLabel(manga.pages.size)}. Bravo !")
            }
        }
    }

    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Supprimer « ${manga.title} » ?") },
            text = { Text("Les réponses et l'avancement seront perdus.") },
            confirmButton = {
                TextButton(onClick = {
                    deleting = false
                    onBack()
                    onChange(library.delete(manga.id))
                }) { Text("Supprimer l'idée") }
            },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Garder") } },
        )
    }
}

@Composable
private fun Pages(manga: Manga, onChange: (Manga) -> Unit) {
    val next = manga.nextPage
    Text(
        if (next == null) "Toutes les pages sont finies. Exporte ton manga, puis touche « Manga fini »."
        else "À faire maintenant : ${pageSteps[manga.pages[next]]} de la page ${next + 1}",
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary,
    )
    manga.pages.forEachIndexed { i, steps ->
        Row(
            Modifier.fillMaxWidth().panel(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f)) {
                Text("Page ${i + 1}", style = MaterialTheme.typography.titleMedium)
                Text(
                    if (steps == 0) "Pas commencée" else if (steps == pageSteps.size) "Finie"
                    else "Fait : ${pageSteps.take(steps).joinToString(", ")}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (steps > 0) TextButton(onClick = { onChange(manga.movePage(i, -1)) }) { Text("Annuler") }
            if (steps < pageSteps.size) {
                FilledTonalButton(onClick = { onChange(manga.movePage(i, 1)) }) {
                    Text("${pageSteps[steps].replaceFirstChar(Char::uppercase)} : fini")
                }
            }
        }
    }
}

private fun pagesLabel(n: Int) = if (n == 1) "1 page" else "$n pages"
