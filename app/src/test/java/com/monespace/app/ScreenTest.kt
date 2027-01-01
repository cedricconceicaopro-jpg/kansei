package com.monespace.app

import android.app.Activity
import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

internal fun Activity.shot(name: String) = runOnUiThread {
    val view = window.decorView
    val bitmap = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
    view.draw(Canvas(bitmap))
    val file = File("build/captures/$name.png").apply { parentFile!!.mkdirs() }
    file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
}

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp-land-mdpi")
class ScreenTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun `on coche, on finit, et l'exercice suivant arrive`() {
        val part = Part.CONSTRUCTION
        val first = part.exercises[0]
        var progress by mutableStateOf(Progress().update(Attempt(first, seconds = 750)))
        rule.setContent {
            MaterialTheme(darkColorScheme()) {
                Surface {
                    SessionScreen(
                        progress.attempt(part)!!, "Exercice", "Accueil", DrawingApp("x", "X", ready = true),
                        onToggle = { progress = progress.update(progress.attempt(part)!!.toggle(it)) }, onDraw = {},
                        onFinish = { progress = progress.finish(part) }, onBack = {},
                        modifier = Modifier.padding(32.dp),
                    )
                }
            }
        }
        rule.onNodeWithText("J'ai fini").assertIsNotEnabled()
        first.steps.forEach { rule.onNodeWithText(it).performScrollTo().performClick() }
        rule.activity.shot("seance")
        rule.onNodeWithText("J'ai fini").assertIsEnabled().performClick()
        rule.onNodeWithText(part.exercises[1].title).assertExists()
        rule.onNodeWithText("J'ai fini").assertIsNotEnabled()
    }

    @Test fun `la carte d'accueil ouvre l'echauffement`() {
        var opened = false
        rule.setContent {
            MaterialTheme(darkColorScheme()) { Surface { WarmupCard(WarmupState(LocalDate.now()), { opened = true }, {}) } }
        }
        rule.activity.shot("carte")
        rule.onNodeWithText("Commencer").performClick()
        assert(opened)
    }
}

/** Le vrai écran complet, avec les vrais réglages enregistrés. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp-land-mdpi")
class MainActivityTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()

    /** Simule la tablette configurée : accueil par défaut, service actif, Clip Studio installé. */
    private fun setUpTablet() {
        val pm = shadowOf(app.packageManager)
        val home = ComponentName(app, MainActivity::class.java)
        val filter = IntentFilter(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            addCategory(Intent.CATEGORY_DEFAULT)
        }
        pm.addActivityIfNotPresent(home)
        pm.addIntentFilterForActivity(home, filter)
        val clip = ComponentName(CLIP, "$CLIP.Main")
        pm.addActivityIfNotPresent(clip)
        pm.addIntentFilterForActivity(
            clip, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(app, BlockerService::class.java).flattenToString(),
        )
        Store(app).allowed = setOf(CLIP)
    }

    @Test fun `sans configuration, l'accueil guide l'utilisateur`() {
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("À faire une seule fois").assertExists()
        }
    }

    @Test fun `dessiner ouvre Clip Studio et compte le temps au retour`() {
        setUpTablet()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(5_000) {
                rule.onAllNodesWithText("Aucune appli autorisée", substring = true).fetchSemanticsNodes().isEmpty()
            }
            scenario.onActivity { it.shot("accueil") }
            rule.onNodeWithText("Commencer").performClick()
            rule.onNodeWithText("Dessiner").assertIsEnabled().performClick()
            rule.waitForIdle()
            assertEquals(CLIP, shadowOf(app).nextStartedActivity.component?.packageName)

            val store = Store(app)
            assertTrue(store.drawingSince > 0)
            store.drawingSince -= 600_000
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.onNodeWithText("Temps passé à dessiner : 10 min").assertExists()
            assertEquals(0L, store.drawingSince)
        }
    }

    private fun installPainters() = listOf("jp.ne.ibis.ibispaintx.app", "org.krita").forEach {
        val name = ComponentName(it, "$it.Main")
        shadowOf(app.packageManager).addActivityIfNotPresent(name)
        shadowOf(app.packageManager).addIntentFilterForActivity(
            name, IntentFilter(Intent.ACTION_MAIN).apply { addCategory(Intent.CATEGORY_LAUNCHER) },
        )
    }

    @Test fun `une autre appli de dessin se choisit dans les reglages`() {
        setUpTablet()
        installPainters()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(5_000) { rule.onAllNodesWithText(CLIP, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithContentDescription("Réglages").performClick()
            rule.onNodeWithText("Mon appli de dessin").assertExists()
            rule.onNodeWithText("krita", substring = true).performClick()
            rule.waitForIdle()
            scenario.onActivity { it.shot("reglages_dessin") }
            assertEquals("org.krita", Store(app).drawingApp)
            assertTrue("org.krita" in Store(app).allowed)
            rule.onNodeWithText("Accueil").performClick()
            rule.onNodeWithText("Commencer").performClick()
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitForIdle()
            assertEquals("org.krita", shadowOf(app).nextStartedActivity.component?.packageName)
            // 15 minutes suffisent, sans photo.
            val store = Store(app)
            val day = java.time.LocalDateTime.now().minusMinutes(15).toLocalDate()
            store.drawingSince -= 900_000
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.waitForIdle()
            assertEquals(setOf(day), store.journal.complete)
        }
    }

    @Test fun `sans Clip Studio, une autre appli autorisee suffit et son icone compte`() {
        setUpTablet()
        installPainters()
        Store(app).allowed = setOf("jp.ne.ibis.ibispaintx.app")
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(5_000) { rule.onAllNodesWithText("ibispaint", substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("ibispaint", substring = true).performClick()
            rule.waitForIdle()
            assertEquals("jp.ne.ibis.ibispaintx.app", shadowOf(app).nextStartedActivity.component?.packageName)
            assertTrue(Store(app).drawingSince > 0)
        }
    }

    @Config(qualifiers = "w640dp-h1024dp-port-mdpi")
    @Test fun `l'exercice coche survit a un redemarrage`() {
        setUpTablet()
        val step = Warmup.of(LocalDate.now()).steps[0]
        repeat(2) { run ->
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                rule.onNodeWithText(if (run == 0) "Commencer" else "Continuer").performClick()
                if (run == 0) rule.onNodeWithText(step).performClick()
                rule.onNodeWithText(step).assertIsOn()
                scenario.onActivity { it.shot("portrait") }
            }
        }
    }

    @Test fun `refaire un exercice ne touche pas a la progression`() {
        setUpTablet()
        val first = Program.exercises[0]
        val next = Program.exercises[2]
        val before = Progress(setOf(first.id, Program.exercises[1].id), mapOf(next.id to Attempt(next, setOf(1), 300)))
        Store(app).progress = before
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Dessiner").performClick()
            rule.onNodeWithText("Déjà faits").performClick()
            rule.onAllNodesWithText("Refaire")[0].performClick()
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitForIdle()
            Store(app).drawingSince -= 600_000
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.onNodeWithText("Temps passé à dessiner : 10 min").assertExists()
            first.steps.forEach { rule.onNodeWithText(it).performScrollTo().performClick() }
            assertEquals(first.steps.size, Store(app).redo?.checked?.size)
            rule.onNodeWithText("J'ai fini").performClick()

            rule.onNodeWithText("refait 1 fois", substring = true).assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("finis") }
            assertEquals(null, Store(app).redo)
            assertEquals(before, Store(app).progress)
        }
    }

    @Test fun `un exercice refait peut etre arrete`() {
        setUpTablet()
        Store(app).progress = Progress(Program.exercises.map { it.id }.toSet())
        Store(app).redo = Attempt(Program.exercises[0], setOf(0))
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Parcours terminé").assertExists()
            rule.onNodeWithText("Déjà faits").performClick()
            rule.onAllNodesWithText("Refaire")[0].assertIsNotEnabled()
            rule.onNodeWithText("Arrêter").performClick()
            rule.onAllNodesWithText("Refaire")[0].assertIsEnabled()
        }
    }

    @Test fun `creer une idee, commencer le manga et finir une etape`() {
        setUpTablet()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { it.shot("accueil2") }
            rule.onNodeWithText("Ouvrir").performClick()
            rule.onNodeWithText("Nouvelle idée").performClick()
            rule.onNodeWithText("Donne-moi une piste").performClick()
            rule.onNodeWithText("Piste : ", substring = true).assertExists()
            storyQuestions.forEachIndexed { i, q ->
                rule.onNodeWithText(q.title).assertExists()
                rule.onNode(hasSetTextAction()).performTextInput("Réponse $i")
                rule.waitForIdle()
                if (i == 0) scenario.onActivity { it.shot("question") }
                rule.onNodeWithText(if (i == storyQuestions.lastIndex) "Terminer" else "Suivant").performClick()
            }
            rule.onNodeWithText("Commencer ce manga").performClick()
            rule.onNodeWithText("À faire maintenant : name de la page 1").assertExists()
            rule.onNodeWithText("Manga fini").assertIsNotEnabled()
            rule.onNodeWithText("Name : fini").performClick()
            rule.onNodeWithText("À faire maintenant : crayonné de la page 1").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("manga") }
            val saved = Store(app).library.current!!
            assertEquals("Réponse 8", saved.title)
            assertEquals(listOf(1), saved.pages)
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitForIdle()
            assertEquals(CLIP, shadowOf(app).nextStartedActivity.component?.packageName)
            Store(app).drawingSince -= 600_000
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.waitForIdle()
            // Le temps compte dans le journal, mais pas dans l'exercice en cours.
            // Une séance compte pour le jour où elle a commencé : la veille, juste après minuit.
            assertEquals(600L, Store(app).journal.seconds(java.time.LocalDateTime.now().minusSeconds(600).toLocalDate()))
            assertEquals(Progress(), Store(app).progress)
        }
    }

    @Test fun `l'icone de Clip Studio compte aussi le temps`() {
        setUpTablet()
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.waitUntil(5_000) { rule.onAllNodesWithText(CLIP, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(CLIP, substring = true).performClick()
            rule.waitForIdle()
            assertTrue(Store(app).drawingSince > 0)
            assertEquals(DrawingFor.FREE, Store(app).drawingFor)
        }
    }

    @Test fun `l'image de reference s'ouvre avant Clip Studio, puis le temps demarre`() {
        setUpTablet()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        val file = File(app.cacheDir, "pose.png")
        Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888).apply { eraseColor(0xFFC8B4A0.toInt()) }
            .let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        DrawingFiles(app, DrawingFiles.REFERENCES).import(Uri.fromFile(file), "r")
        Store(app).references = References(listOf(Reference("r", RefKind.OBJET)))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(5_000) { rule.onAllNodesWithText(CLIP, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitUntil(5_000) {
                rule.onAllNodesWithContentDescription("Image de référence").fetchSemanticsNodes().isNotEmpty()
            }
            rule.waitForIdle()
            scenario.onActivity { it.shot("construction") }
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitForIdle()
            assertEquals(FloatingReferenceActivity::class.java.name, shadowOf(app).nextStartedActivity.component?.className)
            assertEquals(0L, Store(app).drawingSince)
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.waitForIdle()
            assertEquals(CLIP, shadowOf(app).nextStartedActivity.component?.packageName)
            assertTrue(Store(app).drawingSince > 0)
        }
    }

    @Test fun `la bibliotheque d'images range par sujet et revient a l'exercice`() {
        setUpTablet()
        Store(app).references = References(listOf(Reference("a", RefKind.CORPS), Reference("b", RefKind.CORPS)))
        assertEquals(2, Store(app).references.of(RefKind.CORPS).size)
        assertEquals("b", Store(app).references.pick(RefKind.CORPS, "a")?.id)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Dessiner").performClick()
            rule.onNodeWithText("Choisir une image").performClick()
            rule.onNodeWithText("Corps (2)").performClick()
            rule.waitForIdle()
            scenario.onActivity { it.shot("images") }
            rule.onNodeWithText("Exercice").performClick()
            rule.onNodeWithText("Un objet en volumes").assertExists()
            rule.onNodeWithText("Choisir une image").assertExists()
        }
    }

    @Test fun `un exercice accepte une image de n'importe quelle section`() {
        setUpTablet()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        val file = File(app.cacheDir, "pose.png")
        Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888).let { b -> file.outputStream().use { b.compress(Bitmap.CompressFormat.PNG, 100, it) } }
        listOf("o", "x").forEach { DrawingFiles(app, DrawingFiles.REFERENCES).import(Uri.fromFile(file), it) }
        for (kind in RefKind.entries.filter { it != RefKind.OBJET }) {
            Store(app).references = References(listOf(Reference("o", RefKind.OBJET), Reference("x", kind)))
            ActivityScenario.launch(MainActivity::class.java).use { _ ->
                rule.waitUntil(5_000) { rule.onAllNodesWithText(CLIP, substring = true).fetchSemanticsNodes().isNotEmpty() }
                rule.onNodeWithText("Dessiner").performClick()
                rule.onNodeWithText("Mes images").performClick()
                rule.onNodeWithText("${kind.label} (1)").performClick()
                rule.waitUntil(5_000) { rule.onAllNodesWithContentDescription("Image de référence").fetchSemanticsNodes().size == 1 }
                rule.onNodeWithContentDescription("Image de référence").performClick()
                rule.onNodeWithText("Utiliser cette image").performClick()
                rule.onNodeWithText("Un objet en volumes").assertExists()
                rule.onNodeWithText("Dessiner").performClick()
                rule.waitForIdle()
                val opened = shadowOf(app).nextStartedActivity
                assertEquals(FloatingReferenceActivity::class.java.name, opened.component?.className)
                assertTrue(kind.label, opened.extras!!.run { keySet().any { k -> getString(k) == "x" } })
            }
            shadowOf(app).clearNextStartedActivities()
        }
    }

    @Test fun `l'echauffement fini reste fait aujourd'hui et repart demain`() {
        setUpTablet()
        val today = LocalDate.now()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Commencer").performClick()
            Warmup.of(today).steps.forEach { rule.onNodeWithText(it).performScrollTo().performClick() }
            rule.onNodeWithText("J'ai fini").performClick()
            rule.onNodeWithText("C'est fait pour aujourd'hui").assertExists()
        }
        assertTrue(Store(app).warmup.done)
        assertEquals(WarmupState(today.plusDays(1)), Store(app).warmup.on(today.plusDays(1)))
    }

    @Test fun `l'exercice en cours de la version precedente est garde`() {
        app.getSharedPreferences("mon_espace", 0).edit()
            .putStringSet("done", setOf("lignes", "formes", "boites"))
            .putStringSet("steps", setOf("0", "1")).putLong("seconds", 120).commit()
        val attempt = Store(app).progress.attempt(Part.CONSTRUCTION)!!
        assertEquals("objet", attempt.exercise.id)
        assertEquals(setOf(0, 1), attempt.checked)
        assertEquals(120L, attempt.seconds)
        Store(app).progress = Store(app).progress
        assertEquals(attempt, Store(app).progress.attempt(Part.CONSTRUCTION))
    }

    @Test fun `supprimer une idee demande confirmation`() {
        setUpTablet()
        Store(app).library = Library(listOf(Manga("a", answers = mapOf("title" to "Test"))))
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Ouvrir").performClick()
            rule.onNodeWithText("Ouvrir").performClick()
            rule.onNodeWithText("Supprimer").performClick()
            assertEquals(1, Store(app).library.mangas.size)
            rule.onNodeWithText("Supprimer l'idée").performClick()
            rule.onNodeWithText("Aucune idée en attente.").assertExists()
            assertEquals(0, Store(app).library.mangas.size)
        }
    }

    private companion object {
        const val CLIP = "jp.co.celsys.clipstudiopaint.googleplay"
    }
}
