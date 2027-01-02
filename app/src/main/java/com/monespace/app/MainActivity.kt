package com.monespace.app

import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Store(this).repairSchedule()
        if (savedInstanceState == null && leaveHome(intent)) {
            finish()
            return
        }
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        setContent {
            SpaceTheme { Space() }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        leaveHome(intent)
    }

    /**
     * Bouton Accueil hors séance : Kansei laisse la place à l'accueil habituel de la tablette.
     * Il reste l'écran d'accueil d'Android, pour être déjà en place au prochain blocage.
     * Son icône et le début d'une séance l'ouvrent toujours.
     */
    private fun leaveHome(intent: Intent): Boolean {
        if (!intent.hasCategory(Intent.CATEGORY_HOME)) return false
        val store = Store(this)
        // Installation pas finie : il faut pouvoir revenir ici.
        if (store.session(LocalDateTime.now()) != null || !Apps.isServiceEnabled(this)) return false
        if (!Apps.openMainSpace(this)) return false
        store.pauseDrawing(System.currentTimeMillis())
        FloatingReferenceActivity.close()
        GestureActivity.close()
        return true
    }
}

private enum class Screen { HOME, APPS, WARMUP, SESSION, FINISHED, REDO, MANGA, PROGRESS, IMAGES, GESTURE, SCHEDULE, SETTINGS }

@Composable
private fun Space() {
    val context = LocalContext.current
    val store = remember { Store(context) }
    var schedule by remember { mutableStateOf(store.schedule) }
    var session by remember { mutableStateOf(store.session(LocalDateTime.now())) }
    var next by remember { mutableStateOf(schedule.next(LocalDateTime.now())) }
    val blocking = session != null
    var allowed by remember { mutableStateOf(store.allowed) }
    var area by remember { mutableStateOf(store.area) }
    var drawingApp by remember { mutableStateOf(store.drawingApp) }
    var isHome by remember { mutableStateOf(Apps.isDefaultHome(context)) }
    var serviceOn by remember { mutableStateOf(Apps.isServiceEnabled(context)) }
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    var part by rememberSaveable { mutableStateOf(Part.CONSTRUCTION) }
    var warmup by remember { mutableStateOf(store.warmup.on(LocalDate.now())) }
    var redo by remember { mutableStateOf(store.redo) }
    var progress by remember { mutableStateOf(store.progress) }
    var library by remember { mutableStateOf(store.library) }
    var journal by remember { mutableStateOf(store.journal) }
    var references by remember { mutableStateOf(store.references) }
    var refKind by rememberSaveable { mutableStateOf(RefKind.OBJET) }
    // Image choisie, et l'exercice pour lequel elle l'a été.
    var refId by rememberSaveable { mutableStateOf<String?>(null) }
    var refFor by rememberSaveable { mutableStateOf<String?>(null) }
    // Où revenir après la bibliothèque d'images.
    var imagesFrom by rememberSaveable { mutableStateOf(Screen.HOME) }
    // Dessin à lancer dès que l'image de référence est réduite dans sa fenêtre.
    var pending by remember { mutableStateOf<(() -> Unit)?>(null) }
    var refresh by remember { mutableIntStateOf(0) }
    var apps by remember { mutableStateOf<List<AppInfo>>(emptyList()) }

    fun checkSession() {
        val now = LocalDateTime.now()
        session = store.session(now)
        next = schedule.next(now)
        // Ni les applis autorisées ni les données (qui contiennent le programme) ne se changent pendant une séance.
        if (session != null && (screen == Screen.APPS || screen == Screen.SETTINGS)) screen = Screen.HOME
    }

    LaunchedEffect(Unit) {
        while (true) {
            checkSession()
            delay(1_000)
        }
    }

    // Au retour des réglages Android, l'état des autorisations a pu changer.
    LifecycleResumeEffect(Unit) {
        // Kansei peut être ouvert deux fois (écran d'accueil et icône), et des étapes ont pu être cochées
        // au-dessus de l'appli de dessin : tout est relu, sinon de vieilles données effaceraient les nouvelles.
        schedule = store.schedule
        allowed = store.allowed
        area = store.area
        drawingApp = store.drawingApp
        warmup = store.warmup
        redo = store.redo
        progress = store.progress
        library = store.library
        journal = store.journal
        references = store.references
        if (store.drawingSince > 0) {
            val now = store.drawingEnd(System.currentTimeMillis())
            when (store.drawingFor) {
                DrawingFor.REDO -> {
                    redo = redo?.addDrawing(store.drawingSince, now)
                    store.redo = redo
                }
                DrawingFor.SESSION -> {
                    Part.entries.mapNotNull(progress::attempt)
                        .firstOrNull { it.exercise.id == store.drawingExercise }
                        ?.let { progress = progress.update(it.addDrawing(store.drawingSince, now)) }
                    store.progress = progress
                }
                DrawingFor.WARMUP -> {
                    warmup = warmup.copy(attempt = warmup.attempt.addDrawing(store.drawingSince, now))
                    store.warmup = warmup
                }
                DrawingFor.MANGA, DrawingFor.GESTURE, DrawingFor.FREE -> Unit
            }
            // Fuseau horaire de la tablette. Une séance compte pour le jour où elle a commencé.
            val day = Instant.ofEpochMilli(store.drawingSince).atZone(ZoneId.systemDefault()).toLocalDate()
            journal = journal.addTime(day, Attempt.runSeconds(store.drawingSince, now))
            store.journal = journal
            store.drawingSince = 0
            FloatingReferenceActivity.close()
            GestureActivity.close()
        }
        pending?.let {
            pending = null
            it()
        }
        warmup = warmup.on(LocalDate.now())
        schedule = schedule.clean(LocalDateTime.now()).also { if (it != schedule) store.schedule = it }
        checkSession()
        isHome = Apps.isDefaultHome(context)
        serviceOn = Apps.isServiceEnabled(context)
        refresh++
        onPauseOrDispose { }
    }
    // Des images ajoutées peuvent arriver après avoir quitté leur écran.
    LaunchedEffect(Unit) {
        Imports.saved.collect {
            journal = store.journal
            references = store.references
        }
    }
    LaunchedEffect(refresh) {
        apps = withContext(Dispatchers.IO) { Apps.selectable(context) }
    }
    // Un écran d'accueil ne se ferme pas avec le bouton Retour.
    BackHandler {
        screen = when (screen) {
            Screen.REDO -> Screen.FINISHED
            else -> Screen.HOME
        }
    }

    fun save(value: Progress) {
        progress = value
        store.progress = value
    }

    fun saveRedo(value: Attempt?) {
        redo = value
        store.redo = value
    }

    fun saveWarmup(value: WarmupState) {
        warmup = value
        store.warmup = value
    }

    val drawing = DrawingApp.find(apps, drawingApp, allowed)

    fun draw(target: DrawingFor, exercise: String? = null, pkg: String? = drawing.pkg) {
        pkg?.let {
            store.drawingFor = target
            store.drawingExercise = exercise
            store.drawingSince = System.currentTimeMillis()
            Apps.launch(context, it)
        }
    }

    /** Dessine avec l'image de référence à côté, si la tablette le permet. */
    fun drawWith(reference: Reference?, target: DrawingFor, exercise: String? = null) {
        if (reference != null && FloatingReferenceActivity.supported(context)) {
            pending = { draw(target, exercise) }
            FloatingReferenceActivity.open(context, reference)
        } else {
            draw(target, exercise)
        }
    }

    /** L'IA tourne dans un autre processus : elle lit ces points dans un fichier. */
    fun shareRework() = MemoryFiles(context.filesDir).saveRework(journal.toRework.map { it.rework })

    fun openImages(kind: RefKind) {
        refKind = kind
        imagesFrom = screen
        screen = Screen.IMAGES
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 32.dp, vertical = if (isShort()) 16.dp else 32.dp).appear(screen),
        verticalArrangement = Arrangement.spacedBy(if (isShort()) 14.dp else 24.dp),
    ) {
        if (screen == Screen.APPS) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                BackButton("Accueil", { screen = Screen.HOME })
                Text(
                    "Applis de productivité",
                    Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineMedium,
                )
            }
            AppGrid(apps, Modifier.weight(1f), checked = allowed) { app ->
                allowed = if (app.pkg in allowed) allowed - app.pkg else allowed + app.pkg
                store.allowed = allowed
            }
            return@Column
        }
        if (screen == Screen.WARMUP) {
            SessionScreen(
                warmup.attempt,
                heading = "Échauffement",
                backLabel = "Accueil",
                drawing = drawing,
                onToggle = { saveWarmup(warmup.copy(attempt = warmup.attempt.toggle(it))) },
                // Le service affiche les cases au-dessus de l'appli de dessin.
                onDraw = {
                    // Le panneau relit l'échauffement enregistré : ce doit être celui du jour, pas celui d'hier.
                    saveWarmup(warmup.on(LocalDate.now()))
                    draw(DrawingFor.WARMUP)
                },
                onFinish = {
                    saveWarmup(warmup.copy(done = true))
                    screen = Screen.HOME
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        if (screen == Screen.SETTINGS) {
            SettingsScreen(
                store.lastBackup,
                onSaved = { store.lastBackup = LocalDate.now() },
                // Relit toutes les données.
                onRestored = {
                    screen = Screen.HOME
                    (context as ComponentActivity).recreate()
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
                top = {
                    DrawingAppSection(apps, drawing) {
                        drawingApp = it
                        store.drawingApp = it
                        // La choisir, c'est aussi l'autoriser pendant les séances.
                        allowed = allowed + it
                        store.allowed = allowed
                    }
                },
            )
            return@Column
        }
        if (screen == Screen.SCHEDULE) {
            ScheduleSection(
                schedule, session,
                onChange = {
                    // Une séance a pu commencer entre-temps.
                    if (store.session(LocalDateTime.now()) == null) {
                        schedule = it
                        store.schedule = it
                        Reminder.update(context)
                    }
                    checkSession()
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        if (screen == Screen.GESTURE) {
            GestureScreen(
                references.of(RefKind.CORPS), drawing,
                onImages = { openImages(RefKind.CORPS) },
                onStart = { series, onTablet ->
                    if (onTablet && FloatingReferenceActivity.supported(context)) {
                        pending = { draw(DrawingFor.GESTURE) }
                        GestureActivity.open(context, series, floating = true)
                    } else {
                        GestureActivity.open(context, series, floating = false)
                    }
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        // Depuis la bibliothèque aussi, il faut savoir quel exercice est en cours.
        val where = if (screen == Screen.IMAGES) imagesFrom else screen
        val exercise = if (where == Screen.REDO) redo?.exercise else progress.attempt(part)?.exercise
        fun choose(id: String?) {
            refId = id
            refFor = exercise?.id
        }
        if (screen == Screen.IMAGES) {
            ReferenceSection(
                references,
                onChange = {
                    references = it
                    store.references = it
                },
                start = refKind,
                backLabel = if (imagesFrom == Screen.GESTURE) "Poses rapides" else "Exercice",
                onBack = { screen = imagesFrom },
                // Les poses prennent toute la section Corps : rien à choisir.
                onUse = if (imagesFrom == Screen.GESTURE) null else ({
                    choose(it.id)
                    screen = imagesFrom
                }),
                modifier = Modifier.weight(1f),
            )
            return@Column
        }
        val guide = exercise?.let { Guides[it] }
        // N'importe quelle section convient ; sans choix, celle conseillée pour l'exercice.
        val reference = guide?.let { g ->
            references.items.firstOrNull { it.id == refId && refFor == exercise.id } ?: references.of(g.kind).firstOrNull()
        }
        val video: (() -> Unit)? = guide?.video?.let { { context.startActivity(VideoActivity.intent(context, it)) } }
        val side: (@Composable (Modifier) -> Unit)? = guide?.let {
            { m ->
                ReferencePanel(
                    it.kind, reference,
                    several = reference != null && references.of(reference.kind).size > 1,
                    anyImage = references.items.isNotEmpty(),
                    onOther = { choose(references.pick(reference?.kind ?: it.kind, reference?.id)?.id) },
                    onLibrary = { openImages(reference?.kind ?: it.kind) },
                    modifier = m,
                )
            }
        }
        val attempt = progress.attempt(part)
        if (screen == Screen.SESSION && attempt != null) {
            SessionScreen(
                attempt,
                heading = "${part.label}, étape ${progress.countDone(part) + 1} sur ${part.exercises.size}",
                backLabel = "Accueil",
                drawing = drawing,
                onToggle = { save(progress.update(attempt.toggle(it))) },
                onDraw = { drawWith(reference, DrawingFor.SESSION, attempt.exercise.id) },
                onFinish = {
                    save(progress.finish(part))
                    // Retour à l'accueil : finir est une vraie étape, pas un enchaînement.
                    screen = Screen.HOME
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
                onFinished = if (progress.finished.isEmpty()) null else ({ screen = Screen.FINISHED }),
                onVideo = video,
                side = side,
            )
            return@Column
        }
        val again = redo
        if (screen == Screen.REDO && again != null) {
            SessionScreen(
                again,
                heading = "Exercice à refaire",
                backLabel = "Exercices finis",
                drawing = drawing,
                onToggle = { saveRedo(again.toggle(it)) },
                onDraw = { drawWith(reference, DrawingFor.REDO) },
                onFinish = {
                    store.countRedone(again.exercise.id)
                    saveRedo(null)
                    screen = Screen.FINISHED
                },
                onBack = { screen = Screen.FINISHED },
                modifier = Modifier.weight(1f),
                onVideo = video,
                side = side,
            )
            return@Column
        }
        if (screen == Screen.FINISHED || screen == Screen.REDO) {
            FinishedScreen(
                progress.finished,
                redo,
                timesRedone = store::timesRedone,
                onRedo = {
                    if (redo == null) saveRedo(Attempt(it))
                    screen = Screen.REDO
                },
                onStop = { saveRedo(null) },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        if (screen == Screen.MANGA) {
            MangaSection(
                library,
                onChange = {
                    library = it
                    store.library = it
                },
                canDraw = drawing.ready,
                onDraw = { draw(DrawingFor.MANGA) },
                onAssistant = { manga, draft ->
                    shareRework()
                    context.startActivity(AssistantActivity.intent(context, manga, draft))
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        if (screen == Screen.PROGRESS) {
            ProgressSection(
                journal,
                onChange = {
                    journal = it
                    store.journal = it
                },
                onBack = { screen = Screen.HOME },
                modifier = Modifier.weight(1f),
            )
            return@Column
        }

        val wide = LocalConfiguration.current.screenWidthDp >= 840
        Row(verticalAlignment = Alignment.CenterVertically) {
            Clock()
            Spacer(Modifier.weight(1f))
            if (!blocking) {
                IconButton(onClick = { screen = Screen.SETTINGS }) { Icon(Icons.Default.Settings, "Réglages") }
            }
            OutlinedButton(onClick = {
                shareRework()
                CoursesActivity.open(context)
            }) { Text("Mes cours") }
            Spacer(Modifier.width(16.dp))
            val today = LocalDate.now()
            Row(
                Modifier.clip(MaterialTheme.shapes.medium).clickable { screen = Screen.PROGRESS }.padding(if (isShort()) 4.dp else 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Column(horizontalAlignment = Alignment.End) {
                    Text("Mes progrès", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                    Text(dayStatus(journal, today))
                }
                DayCircle(journal.seconds(today), today in journal.complete, Modifier.size(if (isShort()) 60.dp else 80.dp))
            }
        }
        if (!isHome || !serviceOn) {
            Setup(
                isHome, serviceOn,
                onHome = { context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS)) },
                onService = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) },
                // Sans cela, le blocage empêcherait d'ouvrir les Réglages.
                enabled = !blocking,
            )
        } else {
            val warmupCard = @Composable { m: Modifier ->
                WarmupCard(
                    warmup,
                    onOpen = { screen = Screen.WARMUP },
                    onAgain = {
                        saveWarmup(WarmupState(warmup.day))
                        screen = Screen.WARMUP
                    },
                    modifier = m,
                )
            }
            val gesture = @Composable { m: Modifier -> GestureCard(onOpen = { screen = Screen.GESTURE }, m) }
            val construction = @Composable { m: Modifier ->
                PartCard(
                    Part.CONSTRUCTION, progress,
                    onOpen = {
                        part = Part.CONSTRUCTION
                        screen = Screen.SESSION
                    },
                    onFinished = { screen = Screen.FINISHED },
                    modifier = m,
                )
            }
            val mangas = @Composable { m: Modifier ->
                MangaCard(
                    library,
                    onOpen = { screen = Screen.MANGA },
                    onTrain = {
                        part = Part.MANGA
                        // Tout est fini : il ne reste qu'à refaire.
                        screen = if (progress.attempt(Part.MANGA) == null) Screen.FINISHED else Screen.SESSION
                    },
                    modifier = m,
                )
            }
            AreaTabs(area) {
                area = it
                store.area = it
            }
            // Côte à côte en paysage, pour laisser de la place aux applis.
            if (!area.ready) {
                EmptyArea(area)
            } else if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    warmupCard(Modifier.weight(1f))
                    gesture(Modifier.weight(1f))
                    construction(Modifier.weight(1f))
                    mangas(Modifier.weight(1.2f))
                }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    warmupCard(Modifier.weight(1f))
                    gesture(Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    construction(Modifier.weight(1f))
                    mangas(Modifier.weight(1f))
                }
            }
        }

        val visible = apps.filter { it.pkg in allowed }
        if (visible.isEmpty()) {
            Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                Text("Aucune appli autorisée pour l'instant.")
            }
        } else {
            AppGrid(visible, Modifier.weight(1f)) {
                // Toutes les applis de dessin comptent, pas seulement celle choisie.
                if (ProductivityFilter.isDrawing(it.pkg, it.label)) draw(DrawingFor.FREE, pkg = it.pkg) else Apps.launch(context, it.pkg)
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(blockStatus(session, next, LocalDateTime.now()), Modifier.weight(1f))
            if (!blocking) {
                TextButton(onClick = { Apps.openMainSpace(context) }) { Text("Espace principal") }
                OutlinedButton(onClick = { screen = Screen.APPS }) { Text("Choisir les applis") }
                Button(onClick = { screen = Screen.SCHEDULE }, enabled = isHome && serviceOn) {
                    Text("Programmer le blocage")
                }
            }
        }
    }
}

@Composable
private fun Clock() {
    var now by remember { mutableStateOf(LocalDateTime.now()) }
    LaunchedEffect(Unit) {
        while (true) {
            now = LocalDateTime.now()
            delay(1_000)
        }
    }
    val time = now.format(DateTimeFormatter.ofPattern("HH:mm"))
    val date = now.format(DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.FRENCH))
    val color = MaterialTheme.colorScheme.primary
    if (isShort()) {
        // Sur une ligne : la hauteur est gardée pour les applis.
        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(time, Modifier.alignByBaseline(), style = MaterialTheme.typography.displaySmall)
            Text(date, Modifier.alignByBaseline(), style = MaterialTheme.typography.titleMedium, color = color)
        }
    } else {
        Column {
            Text(time, style = MaterialTheme.typography.displayLarge)
            Text(date, style = MaterialTheme.typography.titleLarge, color = color)
        }
    }
}

@Composable
private fun Setup(
    isHome: Boolean,
    serviceOn: Boolean,
    onHome: () -> Unit,
    onService: () -> Unit,
    enabled: Boolean,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("À faire une seule fois", style = MaterialTheme.typography.titleMedium)
            Step("1. Choisir Kansei comme écran d'accueil", isHome, enabled, onHome)
            Step("2. Activer « Kansei – Blocage » dans Accessibilité", serviceOn, enabled, onService)
            Text("Hors séance, le bouton Accueil ouvrira ton accueil habituel. Kansei ne prend sa place que pendant un blocage.")
        }
    }
}

@Composable
private fun Step(text: String, done: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, Modifier.weight(1f))
        if (done) {
            Text("Fait", color = MaterialTheme.colorScheme.primary)
        } else {
            FilledTonalButton(onClick, enabled = enabled) { Text("Ouvrir") }
        }
    }
}

@Composable
private fun AppGrid(
    apps: List<AppInfo>,
    modifier: Modifier,
    checked: Set<String>? = null,
    onClick: (AppInfo) -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        // Une rangée tient toujours en entier : si la place manque, les icônes rétrécissent.
        val icon = if (checked == null) (maxHeight - 52.dp).coerceIn(32.dp, 64.dp) else 64.dp
        LazyVerticalGrid(
            GridCells.Adaptive(120.dp),
            Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            items(apps, key = { it.pkg }) { app ->
                Column(
                    Modifier.clip(MaterialTheme.shapes.medium).clickable { onClick(app) }.padding(8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(app.icon, contentDescription = null, Modifier.size(icon))
                    Spacer(Modifier.height(8.dp))
                    Text(
                        app.label,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center,
                    )
                    if (checked != null) {
                        Checkbox(app.pkg in checked, onCheckedChange = { onClick(app) })
                    }
                }
            }
        }
    }
}
