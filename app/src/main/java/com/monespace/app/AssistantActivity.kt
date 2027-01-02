package com.monespace.app

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay

/**
 * Assistant d'écriture. Tourne dans son propre processus (voir le manifeste) : si le modèle
 * manque de mémoire, le blocage et l'accueil continuent de fonctionner.
 */
class AssistantActivity : ComponentActivity() {
    private lateinit var model: ModelFile
    private var chat by mutableStateOf<Chat?>(null)
    private var title by mutableStateOf("")
    private var draft by mutableStateOf("")

    private fun newChat(intent: Intent): Chat {
        val prefs = getSharedPreferences("assistant", MODE_PRIVATE)
        val key = "chat_${intent.getStringExtra(ID)}"
        return Chat(
            brainFactory?.invoke() ?: ChosenBrain(this, GemmaBrain(model.file, cacheDir)),
            // Doit survivre à l'écran, le temps de fermer proprement le modèle.
            CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
            Mentor.instructions(intent.getStringExtra(STORY).orEmpty()) + MemoryFiles(filesDir).load().prompt(),
            prefs.getString(key, null)?.let(Mentor::fromJson).orEmpty(),
        ) { lines -> prefs.edit { putString(key, Mentor.toJson(lines)) } }
    }

    private fun show(intent: Intent) {
        title = intent.getStringExtra(TITLE).orEmpty()
        draft = intent.getStringExtra(DRAFT).orEmpty()
    }

    /** L'assistant était resté ouvert. Sans changement, le texte en train d'être écrit est gardé. */
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        val old = this.intent
        setIntent(intent)
        show(intent)
        if (listOf(ID, STORY).any { old.getStringExtra(it) != intent.getStringExtra(it) }) {
            chat?.release()
            chat = newChat(intent)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        model = ModelFile(this)
        show(intent)
        chat = newChat(intent)

        setContent {
            SpaceTheme {
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    var state by rememberModelState(model)
                    val current = chat
                    if (state == ModelState.Ready && current != null) {
                        // Un autre manga ou un autre texte à corriger remplace ce qui était écrit.
                        key("${intent.getStringExtra(ID)} $draft") { ChatScreen(title, current, draft, ::finish) }
                    } else {
                        Title("Assistant", ::finish)
                        DownloadBody(
                            state,
                            onDownload = { state = model.download() },
                            onCancel = {
                                model.cancel()
                                state = model.state()
                            },
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        chat?.release()
    }

    companion object {
        private const val ID = "id"
        private const val TITLE = "title"
        private const val STORY = "story"
        private const val DRAFT = "draft"

        /** Remplace le modèle dans les tests. */
        internal var brainFactory: (() -> Brain)? = null

        fun intent(context: Context, manga: Manga, draft: String): Intent =
            Intent(context, AssistantActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(ID, manga.id)
                .putExtra(TITLE, manga.title)
                .putExtra(STORY, Mentor.story(manga))
                .putExtra(DRAFT, draft)
    }
}

@Composable
private fun Title(text: String, onBack: () -> Unit, extra: @Composable () -> Unit = {}) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        BackButton("Retour", onBack)
        Text(text, Modifier.weight(1f), style = MaterialTheme.typography.headlineSmall, maxLines = 1)
        extra()
    }
}

/** Suit le téléchargement tant que l'écran est affiché. */
@Composable
fun rememberModelState(model: ModelFile): MutableState<ModelState> {
    val state = remember { mutableStateOf(model.state()) }
    // Le choix de l'IA a pu changer dans les Réglages.
    LifecycleResumeEffect(model) {
        state.value = model.state()
        onPauseOrDispose { }
    }
    LaunchedEffect(state.value) {
        if (state.value is ModelState.Downloading) {
            delay(1_000)
            // Relit même si le pourcentage n'a pas bougé.
            while (model.state().also { state.value = it } is ModelState.Downloading) delay(1_000)
        }
    }
    return state
}

@Composable
fun DownloadBody(state: ModelState, onDownload: () -> Unit, onCancel: () -> Unit) {
    when (state) {
        is ModelState.Downloading -> {
            Text(
                if (state.waiting) "En attente du Wi-Fi ou du réseau : ${state.percent} %"
                else "Téléchargement : ${state.percent} %",
            )
            LinearProgressIndicator(progress = { state.percent / 100f }, Modifier.fillMaxWidth())
            Text("Tu peux quitter cet écran, le téléchargement continue.")
            OutlinedButton(onClick = onCancel) { Text("Annuler le téléchargement") }
        }
        else -> {
            Text("L'assistant utilise Gemma 4 E4B, directement sur ta tablette. Tes textes n'en sortent pas.")
            Text("Il faut le télécharger une seule fois : 3,7 Go, en Wi-Fi. Sinon, tu peux choisir une IA en ligne dans les Réglages de l'accueil.")
            if (state is ModelState.Failed) Text(state.reason, color = MaterialTheme.colorScheme.error)
            Button(onClick = onDownload) {
                Text(if (state is ModelState.Failed) "Réessayer" else "Télécharger")
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.ChatScreen(title: String, chat: Chat, draft: String, onBack: () -> Unit) {
    val state by chat.state.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf(draft) }
    val busy = state.writing != null
    val list = rememberLazyListState()
    LaunchedEffect(state.lines.size, state.writing?.length) {
        val count = list.layoutInfo.totalItemsCount
        if (count > 0) list.scrollToItem(count - 1, Int.MAX_VALUE / 2)
    }

    var clearing by remember { mutableStateOf(false) }
    if (clearing) {
        ConfirmDialog(
            "Effacer la conversation ?", "Tes messages et les réponses de l'assistant pour ce manga seront effacés.",
            "Tout effacer", onConfirm = chat::clear, onDismiss = { clearing = false },
        )
    }
    Title("Assistant : $title", onBack) {
        if (state.lines.isNotEmpty()) {
            TextButton(onClick = { clearing = true }, enabled = !busy) { Text("Effacer") }
        }
    }
    OnlineNotice()
    LazyColumn(Modifier.weight(1f), list, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.lines.isEmpty()) {
            item {
                Text(
                    "Choisis une demande, ou écris la tienne. Pour « Dialogues » et « Corrige », " +
                        "écris d'abord ton texte en bas.",
                )
            }
        }
        itemsIndexed(state.lines) { _, line -> Bubble(line.text, line.fromUser) }
        state.writing?.let {
            item { Bubble(Mentor.clean(it).ifEmpty { "Je réfléchis… Le premier message est plus long." }, false) }
        }
        state.error?.let { item { Text(it, color = MaterialTheme.colorScheme.error) } }
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Mentor.requests.forEach { request ->
            AssistChip(
                onClick = {
                    if (request.needsText) {
                        chat.send("${request.prompt}\n${text.trim()}")
                        text = ""
                    } else {
                        chat.send(request.prompt)
                    }
                },
                enabled = !busy && (!request.needsText || text.isNotBlank()),
                label = { Text(request.label) },
            )
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = text,
            onValueChange = { text = it.take(Mentor.MAX_INPUT) },
            modifier = Modifier.weight(1f),
            placeholder = { Text("Écris ta question ou ton texte") },
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            maxLines = 4,
        )
        if (busy) {
            OutlinedButton(onClick = chat::stop) { Text("Arrêter") }
        } else {
            Button(
                onClick = {
                    chat.send(text.trim())
                    text = ""
                },
                enabled = text.isNotBlank(),
            ) { Text("Envoyer") }
        }
    }
}

@Composable
private fun Bubble(text: String, fromUser: Boolean) {
    Box(
        Modifier.fillMaxWidth(),
        contentAlignment = if (fromUser) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Surface(
            Modifier.widthIn(max = 640.dp),
            color = if (fromUser) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
            shape = MaterialTheme.shapes.large,
        ) {
            SelectionContainer { Text(text, Modifier.padding(16.dp)) }
        }
    }
}
