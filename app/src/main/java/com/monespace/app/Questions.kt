package com.monespace.app

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class AskState(
    val answers: List<Answer> = emptyList(),
    /** Question en cours, null si l'IA est libre. */
    val question: String? = null,
    val writing: String = "",
    val error: String? = null,
)

/** Questions sur l'ensemble des fiches. */
class Asker(
    private val brain: Brain,
    private val scope: CoroutineScope,
    saved: List<Answer>,
    private val instructions: () -> String,
    private val save: (List<Answer>) -> Unit,
) {
    private val mutable = MutableStateFlow(AskState(saved))
    val state: StateFlow<AskState> = mutable
    private var job: Job? = null

    private fun finish(answer: Answer) {
        mutable.update { AskState(it.answers + answer) }
        save(state.value.answers)
    }

    fun ask(question: String, sheets: List<Sheet>) {
        if (state.value.question != null || question.isBlank()) return
        val last = state.value.answers.lastOrNull { it.sheets.isNotEmpty() }
        mutable.update { AskState(it.answers, question) }
        job = scope.launch {
            try {
                val found = withContext(Dispatchers.Default) { Search.find(sheets, question, last?.question.orEmpty()) }
                if (found.isEmpty()) return@launch finish(Answer(question, NOTHING))
                val sources = found.map { it.sheet }.distinctBy { it.id }
                val history = last?.let { listOf(Line(true, it.question), Line(false, it.text.take(800))) }.orEmpty()
                brain.reply(instructions(), history, message(question, found, sources)).collect { piece ->
                    mutable.update { it.copy(writing = it.writing + piece) }
                }
                val text = Mentor.clean(state.value.writing).ifEmpty { error("elle n'a rien répondu") }
                // Seulement les fiches citées ; toutes celles lues si l'IA a oublié de citer.
                val cited = Regex("\\[(\\d+)]").findAll(text).mapNotNull { sources.getOrNull(it.groupValues[1].toInt() - 1) }
                    .distinct().toList()
                finish(Answer(question, readable(text, sources), cited.ifEmpty { sources }.map { it.id }))
            } catch (e: CancellationException) {
                mutable.update { AskState(it.answers) }
                throw e
            } catch (e: Exception) {
                mutable.update { AskState(it.answers, error = "L'IA a rencontré un problème : ${e.message ?: e.javaClass.simpleName}") }
            }
        }
    }

    fun stop() {
        job?.cancel()
    }

    fun clear() {
        if (state.value.question != null) return
        mutable.value = AskState()
        save(emptyList())
    }

    companion object {
        const val MAX_QUESTION = 400
        const val NOTHING = "Aucune de tes fiches ne parle de ça. Essaie avec d'autres mots, ou ajoute une fiche sur ce sujet."

        fun message(question: String, found: List<Passage>, sources: List<Sheet>) =
            "Voici des extraits de mes leçons :\n" + found.joinToString("\n\n") { p ->
                "[${sources.indexOfFirst { it.id == p.sheet.id } + 1}] ${p.sheet.name()}\n${p.text}"
            } + "\n\nRéponds à ma question en 120 mots au maximum, seulement avec ces extraits, et indique le numéro de la leçon " +
                "entre crochets, par exemple [1]. Si les extraits ne répondent pas à la question, dis-le simplement.\nQuestion : $question"

        /** Les numéros n'ont de sens que pour une question : on écrit le nom de la leçon. */
        fun readable(text: String, sources: List<Sheet>) = Regex("\\s*\\[(\\d+)]").replace(text) { match ->
            sources.getOrNull(match.groupValues[1].toInt() - 1)?.let { " (${it.name()})" }.orEmpty()
        }
    }
}

@Composable
fun ColumnScope.AskScreen(
    state: AskState,
    sheets: List<Sheet>,
    ready: Boolean,
    onAsk: (String) -> Unit,
    onStop: () -> Unit,
    onClear: () -> Unit,
    onOpen: (Sheet) -> Unit,
    onBack: () -> Unit,
) {
    var text by rememberSaveable { mutableStateOf("") }
    val busy = state.question != null
    val list = rememberLazyListState()
    LaunchedEffect(state.answers.size, busy, state.writing.length) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE / 2)
    }
    var clearing by remember { mutableStateOf(false) }
    if (clearing) {
        ConfirmDialog(
            "Effacer les questions ?", "Toutes tes questions et leurs réponses seront effacées. Tes fiches restent.",
            "Tout effacer", onConfirm = onClear, onDismiss = { clearing = false },
        )
    }
    fun send() {
        onAsk(text.trim())
        text = ""
    }
    BackHandler(onBack = onBack)
    Heading("Questions sur mes cours", "Mes cours", onBack)
    OnlineNotice()
    LazyColumn(Modifier.weight(1f).fillMaxWidth(), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.answers.isEmpty() && !busy) {
            item { Text("Pose une question en français. L'IA cherche la réponse dans toutes tes fiches et te dit d'où elle vient.") }
        }
        items(state.answers) { answer ->
            Column(Modifier.fillMaxWidth().panel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(answer.question, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                SelectionContainer { Text(answer.text, style = MaterialTheme.typography.bodyLarge) }
                // Une fiche supprimée depuis n'est plus proposée.
                val used = answer.sheets.mapNotNull { id -> sheets.firstOrNull { it.id == id } }
                if (used.isNotEmpty()) SourceChips(used, onOpen)
            }
        }
        state.question?.let {
            item {
                Column(Modifier.fillMaxWidth().panel(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(it, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(Mentor.clean(state.writing).ifEmpty { "Je cherche dans tes fiches…" })
                }
            }
        }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            text, { text = it.take(Asker.MAX_QUESTION) }, Modifier.weight(1f),
            placeholder = { Text("Comment simplifier une main ?") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), maxLines = 3,
        )
        if (busy) {
            OutlinedButton(onClick = onStop) { Text("Arrêter") }
        } else {
            if (state.answers.isNotEmpty()) TextButton(onClick = { clearing = true }) { Text("Effacer") }
            Button(onClick = ::send, enabled = ready && text.isNotBlank()) { Text("Demander") }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SourceChips(sheets: List<Sheet>, onOpen: (Sheet) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        sheets.forEach { AssistChip(onClick = { onOpen(it) }, label = { Text("Fiche : ${it.name()}", maxLines = 1) }) }
    }
}

/** Tout ce que l'IA sait de l'utilisateur, visible et modifiable au même endroit. */
@Composable
fun ColumnScope.MemoryScreen(memory: Memory, onChange: (Memory) -> Unit, onBack: () -> Unit) {
    BackHandler(onBack = onBack)
    Heading("Ma mémoire", "Mes cours", onBack)
    var clearing by remember { mutableStateOf(false) }
    if (clearing) {
        ConfirmDialog(
            "Effacer ta mémoire ?", "Ton niveau, ton objectif et tes préférences seront effacés.",
            "Effacer", onConfirm = { onChange(Memory(rework = memory.rework)) }, onDismiss = { clearing = false },
        )
    }
    Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Voici tout ce que l'IA sait de toi, en plus de tes fiches et de ton manga." + (rememberOnline()?.let { " Avec ${it.label}, elle est envoyée à ${it.company} à chaque demande." } ?: " Rien ne sort de la tablette."))
        Field("Mon niveau", "Débutant complet", memory.level) { onChange(memory.copy(level = it)) }
        Field("Mon objectif", "Devenir mangaka", memory.goal) { onChange(memory.copy(goal = it)) }
        Field("Ce que je veux travailler", "Les mains, finir mes dessins", memory.work) { onChange(memory.copy(work = it)) }
        Field("Comment me répondre", "Court, avec un exemple", memory.style) { onChange(memory.copy(style = it)) }
        if (memory.rework.isNotEmpty()) {
            Text("À retravailler, depuis Mes progrès", style = MaterialTheme.typography.titleMedium)
            memory.rework.takeLast(3).forEach { Text(it) }
        }
    }
    TextButton(
        onClick = { clearing = true }, Modifier.align(Alignment.End),
        enabled = memory != Memory(rework = memory.rework),
    ) { Text("Tout effacer") }
}

@Composable
private fun Field(label: String, example: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, { onChange(it.take(Memory.MAX_FIELD)) }, Modifier.fillMaxWidth(),
        label = { Text(label) }, placeholder = { Text("Par exemple : $example") },
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences), maxLines = 2,
    )
}
