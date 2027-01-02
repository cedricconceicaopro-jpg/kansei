package com.monespace.app

import android.app.PendingIntent
import android.app.PictureInPictureParams
import android.app.RemoteAction
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.drawable.Icon
import android.os.Bundle
import android.os.SystemClock
import android.util.Rational
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

/** Fait défiler les poses, en grand ou dans une petite fenêtre au-dessus de l'appli de dessin. */
class GestureActivity : ComponentActivity() {
    private var run by mutableStateOf(GestureRun(1, 60))
    private var small by mutableStateOf(false)
    private var asked = false

    /** Boutons de la petite fenêtre. */
    private val buttons = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            run = if (intent.action == NEXT) run.next() else run.toggle()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val count = intent.getIntExtra(COUNT, 10)
        val images = intent.getStringArrayExtra(IMAGES).orEmpty()
        val poses: List<Any> = if (images.isEmpty()) {
            Shot.series(
                intent.getLongExtra(SEED, 0), count,
                Figure.valueOf(intent.getStringExtra(FIGURE) ?: Figure.MAN.name), intent.getStringExtra(THEME)?.let(Theme::valueOf),
            )
        }
        else generateSequence { images.toList().shuffled() }.flatten().take(count).toList()
        run = GestureRun(count, intent.getIntExtra(SECONDS, 60))
        ContextCompat.registerReceiver(
            this, buttons, IntentFilter(NEXT).apply { addAction(PAUSE) }, ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        setContent {
            val owner = LocalLifecycleOwner.current
            LaunchedEffect(Unit) {
                // S'arrête quand la fenêtre n'est plus visible.
                owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    var last = SystemClock.elapsedRealtime()
                    while (true) {
                        delay(100)
                        val now = SystemClock.elapsedRealtime()
                        run = run.tick(now - last)
                        last = now
                    }
                }
            }
            // La pose suivante est modelée d'avance : elle apparaît sans attente.
            LaunchedEffect(run.index) {
                (poses.getOrNull(run.index + 1) as? Shot)?.takeIf { it.figure != Figure.VOLUMES }?.let {
                    delay(1_000)
                    Meshes.get(it.pose, it.figure)
                }
            }
            LaunchedEffect(run.paused) { if (small) setPictureInPictureParams(params()) }
            SpaceTheme {
                if (small) SmallSeries(run, poses)
                else FullSeries(
                    run, poses, onPause = { run = run.toggle() }, onNext = { run = run.next() },
                    onShrink = if (floating) ({ shrink() }) else null, onClose = ::finish,
                )
            }
        }
    }

    private val floating get() = intent.getBooleanExtra(FLOATING, false)

    override fun onPostResume() {
        super.onPostResume()
        if (asked || !floating) return
        asked = true
        window.decorView.post { if (!shrink()) finish() }
    }

    private fun action(name: String, label: String, icon: Int) = RemoteAction(
        Icon.createWithResource(this, icon), label, label,
        PendingIntent.getBroadcast(
            this, 0, Intent(name).setPackage(packageName), PendingIntent.FLAG_IMMUTABLE,
        ),
    )

    private fun params(): PictureInPictureParams = PictureInPictureParams.Builder()
        .setAspectRatio(Rational(3, 4))
        .setActions(
            listOf(
                if (run.paused) action(PAUSE, "Reprendre", android.R.drawable.ic_media_play)
                else action(PAUSE, "Pause", android.R.drawable.ic_media_pause),
                action(NEXT, "Pose suivante", android.R.drawable.ic_media_next),
            ),
        ).build()

    private fun shrink(): Boolean = try {
        enterPictureInPictureMode(params())
    } catch (_: IllegalStateException) {
        false
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        small = isInPictureInPictureMode
        // Fenêtre fermée avec la croix.
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) finish()
    }

    override fun onDestroy() {
        unregisterReceiver(buttons)
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        private const val IMAGES = "images"
        private const val COUNT = "count"
        private const val SECONDS = "seconds"
        private const val SEED = "seed"
        private const val FIGURE = "figure"
        private const val THEME = "theme"
        private const val FLOATING = "floating"
        private const val NEXT = "com.monespace.app.POSE_NEXT"
        private const val PAUSE = "com.monespace.app.POSE_PAUSE"
        private var current: GestureActivity? = null

        fun intent(context: Context, series: GestureSeries, floating: Boolean): Intent =
            Intent(context, GestureActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                .putExtra(IMAGES, series.images.toTypedArray())
                .putExtra(COUNT, series.count)
                .putExtra(SECONDS, series.seconds)
                .putExtra(SEED, System.nanoTime())
                .putExtra(FIGURE, series.figure.name)
                .putExtra(THEME, series.theme?.name)
                .putExtra(FLOATING, floating)

        fun open(context: Context, series: GestureSeries, floating: Boolean) {
            close()
            context.startActivity(intent(context, series, floating))
        }

        fun close() {
            current?.finish()
        }
    }
}

@Composable
private fun PoseView(pose: Any, modifier: Modifier, turn: Boolean = false, line: Boolean = false) {
    val context = androidx.compose.ui.platform.LocalContext.current
    if (pose is Shot) {
        MannequinView(pose, modifier, turn, line)
    } else {
        val files = remember { DrawingFiles(context, DrawingFiles.REFERENCES) }
        LocalImage(pose as String, files, 1200, "Image de référence", modifier, ContentScale.Fit)
    }
}

@Composable
private fun TimeBar(run: GestureRun) {
    LinearProgressIndicator(
        progress = { run.leftMs / (run.seconds * 1000f) },
        Modifier.fillMaxWidth(),
        color = if (run.leftMs <= 5_000) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
        drawStopIndicator = {},
    )
}

private fun left(run: GestureRun) = ((run.leftMs + 999) / 1000).let { "${it / 60}:${(it % 60).toString().padStart(2, '0')}" }

@Composable
internal fun SmallSeries(run: GestureRun, poses: List<Any>) {
    Column(Modifier.fillMaxSize().padding(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        if (run.done) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("Série terminée") }
            return@Column
        }
        PoseView(poses[run.index], Modifier.weight(1f).fillMaxWidth())
        Text(
            "${run.index + 1}/${run.count}   ${if (run.paused) "Pause" else left(run)}",
            style = MaterialTheme.typography.labelMedium,
        )
        TimeBar(run)
    }
}

@Composable
private fun FullSeries(
    run: GestureRun,
    poses: List<Any>,
    onPause: () -> Unit,
    onNext: () -> Unit,
    onShrink: (() -> Unit)?,
    onClose: () -> Unit,
) {
    var line by rememberSaveable { mutableStateOf(false) }
    val hasLine = (poses.firstOrNull() as? Shot)?.let { it.figure != Figure.VOLUMES } == true
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (run.done) {
            Heading("Série terminée", "Poses rapides", onClose)
            Text(
                "Compare avec tes dessins : le mouvement se lit-il du premier coup d'œil ?" +
                    if (hasLine) " En jaune, la ligne d'action : la première courbe à chercher." else "",
            )
            LazyVerticalGrid(
                GridCells.Adaptive(150.dp), Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) { items(poses) { PoseView(it, Modifier.fillMaxWidth().aspectRatio(0.75f), line = true) } }
            return@Column
        }
        BackButton("Poses rapides", onClose)
        PoseView(poses[run.index], Modifier.weight(1f).fillMaxWidth(), turn = true, line = line)
        TimeBar(run)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(left(run), style = MaterialTheme.typography.headlineMedium)
            Text("Pose ${run.index + 1} sur ${run.count}", Modifier.weight(1f))
            if (hasLine) FilterChip(line, onClick = { line = !line }, label = { Text("Ligne d'action") })
            onShrink?.let { TextButton(onClick = it) { Text("Réduire") } }
            OutlinedButton(onClick = onPause) { Text(if (run.paused) "Reprendre" else "Pause") }
            Button(onClick = onNext) { Text("Suivante") }
        }
    }
}
