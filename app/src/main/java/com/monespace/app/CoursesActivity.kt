package com.monespace.app

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

private enum class Page { LIST, ASK, MEMORY }

/** « Mes cours » : les fiches de leçons. Dans le processus de l'IA, seul à écrire ces fichiers. */
class CoursesActivity : ComponentActivity() {
    private lateinit var study: Study
    private lateinit var asker: Asker
    private lateinit var brain: Brain
    private lateinit var files: SheetFiles
    private lateinit var memoryFiles: MemoryFiles
    private var memory by mutableStateOf(Memory())
    // Doit survivre à l'écran, le temps de fermer proprement le modèle.
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var sheets by mutableStateOf(emptyList<Sheet>())
    private val unsaved = mutableSetOf<String>()

    private fun change(id: String, change: (Sheet) -> Sheet) {
        sheets = sheets.map { if (it.id == id) change(it) else it }
        unsaved += id
    }

    private fun flush() {
        sheets.filter { it.id in unsaved }.forEach(files::save)
        unsaved.clear()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        files = SheetFiles(File(filesDir, "cours"))
        sheets = files.all()
        val model = ModelFile(this)
        memoryFiles = MemoryFiles(filesDir)
        memory = memoryFiles.load()
        brain = AssistantActivity.brainFactory?.invoke() ?: ChosenBrain(this, GemmaBrain(model.file, cacheDir))
        study = Study(brain, scope, { memory }, ::change)
        asker = Asker(
            brain, scope, memoryFiles.answers(), { Tutor.instructions + memory.prompt() }, memoryFiles::saveAnswers,
        )
        setContent {
            SpaceTheme {
                var openId by rememberSaveable { mutableStateOf<String?>(null) }
                var page by rememberSaveable { mutableStateOf(Page.LIST) }
                val questions by asker.state.collectAsStateWithLifecycle()
                val open = sheets.firstOrNull { it.id == openId }
                val state by study.state.collectAsStateWithLifecycle()
                LaunchedEffect(sheets) {
                    delay(500)
                    flush()
                }
                val working = state.sheet != null || questions.question != null
                LaunchedEffect(working) {
                    val flag = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                    if (working) window.addFlags(flag) else window.clearFlags(flag)
                }
                // Avec le clavier à l'écran, il reste peu de hauteur : la fiche ne garde que l'essentiel.
                var height by remember { mutableIntStateOf(Int.MAX_VALUE) }
                val density = LocalDensity.current
                val tight = WindowInsets.ime.getBottom(density) > 0 && height < with(density) { 360.dp.roundToPx() }
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().onSizeChanged { height = it.height }
                        .padding(if (tight && open != null) 12.dp else 32.dp).appear(openId ?: page),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (open == null && page == Page.MEMORY) {
                        MemoryScreen(memory, onChange = { memory = it }, onBack = { page = Page.LIST })
                        LaunchedEffect(memory) {
                            delay(500)
                            memoryFiles.save(memory)
                        }
                    } else if (open == null && page == Page.ASK) {
                        AskScreen(
                            questions, sheets, ready = state.sheet == null && model.state() == ModelState.Ready,
                            onAsk = { asker.ask(it, sheets) }, onStop = asker::stop, onClear = asker::clear,
                            onOpen = { openId = it.id }, onBack = { page = Page.LIST },
                        )
                    } else if (open == null) {
                        SheetList(
                            sheets, onOpen = { openId = it.id },
                            onNew = {
                                val sheet = Sheet(UUID.randomUUID().toString(), sheets.firstOrNull()?.course.orEmpty())
                                sheets = listOf(sheet) + sheets
                                openId = sheet.id
                            },
                            onUdemy = { UdemyActivity.open(this@CoursesActivity) },
                            onAsk = { page = Page.ASK }, onMemory = { page = Page.MEMORY }, onBack = ::finish,
                        )
                    } else {
                        SheetScreen(
                            open, state, model, tight,
                            onChange = { new -> change(open.id) { new } },
                            free = !working,
                            onStart = { study.start(open, it) }, onStop = study::stop,
                            onDelete = {
                                if (state.sheet == open.id) study.stop()
                                openId = null
                                unsaved -= open.id
                                sheets = sheets.filter { it.id != open.id }
                                files.delete(open.id)
                            },
                            onUdemy = { UdemyActivity.open(this@CoursesActivity) },
                            onBack = { openId = null },
                        )
                    }
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        flush()
        memoryFiles.save(memory)
        study.stop()
        asker.stop()
        scope.launch { brain.close() }
    }

    override fun onStart() {
        super.onStart()
        // Les points à retravailler ont pu changer dans Mes progrès.
        memory = memoryFiles.load()
    }

    companion object {
        fun open(context: Context) = context.startActivity(
            Intent(context, CoursesActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}

@Composable
private fun ColumnScope.SheetList(
    sheets: List<Sheet>,
    onOpen: (Sheet) -> Unit,
    onNew: () -> Unit,
    onUdemy: () -> Unit,
    onAsk: () -> Unit,
    onMemory: () -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    Heading("Mes cours", "Accueil", onBack)
    if (sheets.isEmpty()) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("1. Ouvre ta leçon dans Udemy, regarde-la, puis copie les passages utiles de la transcription.")
            Text("2. Crée une fiche et colle le texte, ou écris tes propres notes.")
            Text("3. L'IA de ta tablette en fait un résumé, un quiz ou un exercice : tu choisis.")
        }
    } else {
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sheets.groupBy { it.course.trim() }.forEach { (course, lessons) ->
                item(key = "cours $course") {
                    Text(
                        course.ifEmpty { "Sans nom de cours" }, Modifier.padding(top = 8.dp),
                        style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary,
                    )
                }
                items(lessons, key = { it.id }) { sheet ->
                    Column(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onOpen(sheet) }.panel()) {
                        Text(
                            sheet.name(), style = MaterialTheme.typography.titleMedium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                        )
                        val ready = Work.entries.filter { sheet.result(it).isNotEmpty() }.joinToString { it.label }
                        Text(ready.ifEmpty { "À résumer" }, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        TextButton(onClick = onMemory) { Text("Ma mémoire") }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onUdemy) { Text("Ouvrir Udemy") }
        OutlinedButton(onClick = onAsk, enabled = sheets.any { it.text.isNotBlank() }) { Text("Poser une question") }
        Button(onClick = onNew) { Text("Nouvelle fiche") }
    }
}

private fun Sheet.result(work: Work) = when (work) {
    Work.SUMMARY -> summary
    Work.QUIZ -> quiz
    Work.EXERCISE -> exercise
}

@Composable
private fun ColumnScope.SheetScreen(
    sheet: Sheet,
    state: StudyState,
    model: ModelFile,
    tight: Boolean,
    onChange: (Sheet) -> Unit,
    free: Boolean,
    onStart: (Work) -> Unit,
    onStop: () -> Unit,
    onDelete: () -> Unit,
    onUdemy: () -> Unit,
    onBack: () -> Unit,
) {
    // null : le texte de la leçon.
    var tab by rememberSaveable(sheet.id) { mutableStateOf(Work.entries.firstOrNull { sheet.result(it).isNotEmpty() }) }
    var deleting by remember { mutableStateOf(false) }
    BackHandler(onBack = onBack)
    Heading(sheet.name(), "Mes cours", onBack)
    val writing = tight && tab == null
    if (!writing) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        FilterChip(tab == null, onClick = { tab = null }, label = { Text("Texte") })
        Work.entries.forEach { FilterChip(tab == it, onClick = { tab = it }, label = { Text(it.label) }) }
        Spacer(Modifier.weight(1f))
        TextButton(onClick = { deleting = true }) { Text("Supprimer") }
    }
    val current = tab
    if (current == null) {
        LessonText(sheet, enabled = state.sheet != sheet.id, tight, onChange, onUdemy, onWork = {
            tab = it
            if (free && sheet.result(it).isEmpty() && model.state() == ModelState.Ready) onStart(it)
        })
    } else {
        Result(sheet, current, state, model, free, onStart, onStop)
    }
    if (deleting) {
        AlertDialog(
            onDismissRequest = { deleting = false },
            title = { Text("Supprimer cette fiche ?") },
            text = { Text("Le texte, le résumé, le quiz et l'exercice seront effacés.") },
            confirmButton = { Button(onClick = onDelete) { Text("Supprimer la fiche") } },
            dismissButton = { TextButton(onClick = { deleting = false }) { Text("Garder") } },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ColumnScope.LessonText(
    sheet: Sheet,
    enabled: Boolean,
    tight: Boolean,
    onChange: (Sheet) -> Unit,
    onUdemy: () -> Unit,
    onWork: (Work) -> Unit,
) {
    val context = LocalContext.current
    var notice by remember { mutableStateOf<String?>(null) }

    fun write(text: String) {
        notice = if (text.length > Tutor.MAX_TEXT) "Texte trop long : la fin a été coupée. Mets la suite dans une autre fiche." else null
        onChange(sheet.write(text.take(Tutor.MAX_TEXT)))
    }

    val sentences = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    var inText by remember { mutableStateOf(false) }
    if (!tight || !inText) Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            sheet.course, { onChange(sheet.copy(course = it)) }, Modifier.weight(1f),
            label = { Text("Cours") }, singleLine = true, keyboardOptions = sentences,
        )
        OutlinedTextField(
            sheet.title, { onChange(sheet.copy(title = it)) }, Modifier.weight(1f),
            label = { Text("Leçon") }, singleLine = true, keyboardOptions = sentences,
        )
    }
    OutlinedTextField(
        sheet.text, ::write, Modifier.fillMaxWidth().weight(1f).onFocusChanged { inText = it.isFocused },
        enabled = enabled,
        label = { Text("Texte de la leçon ou tes notes") }, keyboardOptions = sentences,
    )
    notice?.let { Text(it, color = MaterialTheme.colorScheme.tertiary) }
    // Les boutons reviennent dès que le clavier se ferme.
    if (!tight) FlowRow(Modifier.align(Alignment.End), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.End)) {
        TextButton(onClick = onUdemy) { Text("Ouvrir Udemy") }
        OutlinedButton(
            onClick = {
                val copied = context.getSystemService(ClipboardManager::class.java).primaryClip
                    ?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString()?.trim()
                if (copied.isNullOrEmpty()) notice = "Rien à coller : copie d'abord un texte."
                // À la suite : une longue transcription se copie souvent en plusieurs fois.
                else write(if (sheet.text.isBlank()) copied else sheet.text.trimEnd() + "\n" + copied)
            },
            enabled = enabled,
        ) { Text("Coller") }
        // Au choix : le résumé n'est pas obligatoire pour le quiz ou l'exercice.
        Work.entries.forEach {
            FilledTonalButton(onClick = { onWork(it) }, enabled = sheet.text.isNotBlank()) { Text(it.action) }
        }
    }
}

@Composable
private fun ColumnScope.Result(
    sheet: Sheet,
    work: Work,
    state: StudyState,
    model: ModelFile,
    free: Boolean,
    onStart: (Work) -> Unit,
    onStop: () -> Unit,
) {
    val result = sheet.result(work)
    val busy = state.sheet == sheet.id && state.work == work
    var download by rememberModelState(model)
    if (result.isEmpty() && download != ModelState.Ready) {
        DownloadBody(
            download,
            onDownload = { download = model.download() },
            onCancel = {
                model.cancel()
                download = model.state()
            },
        )
        return
    }
    OnlineNotice()
    Column(
        Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (state.error != null && state.work == work) Text(state.error, color = MaterialTheme.colorScheme.error)
        when {
            busy -> {
                Text(state.step, color = MaterialTheme.colorScheme.primary)
                LinearProgressIndicator(Modifier.fillMaxWidth())
                Text(Mentor.clean(state.writing).ifEmpty { "L'IA lit la leçon. Garde cet écran ouvert." })
            }
            result.isEmpty() -> Text(
                when {
                    sheet.text.isBlank() -> "Colle d'abord le texte de la leçon, ou écris tes notes."
                    sheet.parts.isNotEmpty() && sheet.parts.size < Tutor.split(sheet.text).size ->
                        "La lecture a été interrompue. Elle reprendra où elle en était."
                    else -> "Rien pour l'instant."
                },
            )
            work == Work.QUIZ && Tutor.items(result).isNotEmpty() -> Quiz(Tutor.items(result))
            else -> SelectionContainer { Text(result, style = MaterialTheme.typography.bodyLarge) }
        }
    }
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("L'IA peut se tromper : en cas de doute, revois la leçon.", Modifier.weight(1f), color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (busy) {
            OutlinedButton(onClick = onStop) { Text("Arrêter") }
        } else {
            val possible = free && download == ModelState.Ready && sheet.text.isNotBlank()
            if (result.isEmpty()) Button(onClick = { onStart(work) }, enabled = possible) { Text(work.action) }
            else TextButton(onClick = { onStart(work) }, enabled = possible) { Text("Refaire") }
        }
    }
}

@Composable
private fun Quiz(items: List<QuizItem>) {
    items.forEachIndexed { i, item ->
        var shown by remember(item) { mutableStateOf(false) }
        Column(Modifier.fillMaxWidth().panel(), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("${i + 1}. ${item.question}", style = MaterialTheme.typography.titleMedium)
            if (shown) Text(item.answer) else TextButton(onClick = { shown = true }) { Text("Voir la réponse") }
        }
    }
}
