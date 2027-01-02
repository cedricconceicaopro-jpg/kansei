package com.monespace.app

import android.app.Application
import android.content.ClipData
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import android.graphics.Bitmap
import android.graphics.Insets
import android.net.Uri
import android.os.Looper
import android.os.PowerManager
import android.provider.AlarmClock
import android.provider.Settings
import android.view.WindowInsets
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit

/** Un test pour chaque défaut trouvé dans la 2.2.1 : aucun ne doit revenir. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class RegressionTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store = Store(app)
    private val clip = "jp.co.celsys.clipstudiopaint.googleplay"
    private val game = "com.exemple.jeu"
    private val everyDay = DayOfWeek.entries.toSet()

    @After fun reset() {
        AssistantActivity.brainFactory = null
        store.drawingSince = 0
    }

    private fun install(pkg: String, action: String, vararg categories: String, system: Boolean = false) {
        val name = if (pkg == app.packageName) ComponentName(app, MainActivity::class.java) else ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).run {
            val info = addActivityIfNotPresent(name)
            if (system) {
                info.applicationInfo = (info.applicationInfo ?: ApplicationInfo()).apply {
                    packageName = pkg
                    flags = flags or ApplicationInfo.FLAG_SYSTEM
                }
                addOrUpdateActivity(info)
            }
            addIntentFilterForActivity(name, IntentFilter(action).apply { categories.forEach(::addCategory) })
        }
    }

    private fun setUpTablet() {
        install(app.packageName, Intent.ACTION_MAIN, Intent.CATEGORY_HOME, Intent.CATEGORY_DEFAULT)
        listOf(clip, game).forEach { install(it, Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER) }
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(app, BlockerService::class.java).flattenToString(),
        )
        store.allowed = setOf(clip)
    }

    private fun slotNow(): Slot {
        val start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(5)
        return Slot("s", start.toLocalTime(), start.toLocalTime().plusHours(1), date = start.toLocalDate())
    }

    private fun image(name: String) = File(app.cacheDir, name).also { file ->
        val bitmap = Bitmap.createBitmap(300, 500, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }.let(Uri::fromFile)

    private fun started() = shadowOf(app).nextStartedActivity?.component?.className

    @Test fun `1, une deuxieme fenetre de Kansei n'efface pas les donnees de la premiere`() {
        setUpTablet()
        val today = LocalDate.now()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitForIdle()
            scenario.moveToState(Lifecycle.State.STARTED)
            // L'autre fenêtre travaille pendant ce temps.
            val journal = Journal().add(Drawing("d", today, "Main")).addTime(today, 1_200)
            store.journal = journal
            store.library = Library(listOf(Manga("m", answers = mapOf("title" to "Le mensonge"))))
            store.references = References(listOf(Reference("r", RefKind.CORPS)))
            store.progress = Progress(setOf(Program.exercises[0].id))
            store.drawingFor = DrawingFor.FREE
            store.drawingSince = System.currentTimeMillis() - 60_000
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.waitForIdle()
            assertEquals(listOf("d"), store.journal.drawings.map { it.id })
            assertTrue(Journal.fromJson(store.journal.toJson()).days.values.sum() in 1_260..1_262)
            rule.onNodeWithText("2 sur", substring = true).assertExists()
        }
        assertEquals(1, store.library.mangas.size)
        assertEquals(1, store.references.items.size)
        assertEquals(setOf(Program.exercises[0].id), store.progress.done)
    }

    private fun slot(id: String, start: Int, end: Int, days: Set<DayOfWeek> = everyDay) =
        Slot(id, LocalTime.of(start, 0), LocalTime.of(end, 0), days)

    @Test fun `2, il reste toujours une heure libre par jour`() {
        val today = LocalDate.of(2027, 1, 4)
        fun endless(vararg slots: Slot) = Schedule(slots.toList()).endless(today)
        assertTrue(endless(slot("a", 8, 20), slot("b", 20, 8)))
        assertFalse(endless(slot("a", 8, 20), slot("b", 20, 7)))
        // Deux pauses de 30 minutes ne font pas une heure.
        assertTrue(endless(slot("a", 8, 20), Slot("b", LocalTime.of(20, 30), LocalTime.of(7, 30), everyDay)))
        assertFalse(endless(slot("a", 8, 20), slot("b", 20, 8).copy(enabled = false)))
        // Une date unique, même lointaine, qui comble le trou d'un programme de semaine.
        val far = today.plusDays(90)
        assertTrue(endless(slot("a", 8, 20), slot("b", 20, 7), Slot("c", LocalTime.of(7, 0), LocalTime.of(8, 0), date = far)))
        // Trois blocages qui s'enchaînent sur un seul week-end.
        assertTrue(endless(slot("a", 8, 20, setOf(DayOfWeek.SATURDAY)), slot("b", 20, 8, setOf(DayOfWeek.SATURDAY))))

        // Un programme sans fin enregistré avant la mise à jour est réparé, sans rien supprimer.
        store.schedule = Schedule(listOf(slot("a", 8, 20), slot("b", 20, 8)))
        store.repairSchedule()
        assertEquals(listOf(true, false), store.schedule.slots.map { it.enabled })
        store.repairSchedule()
        assertEquals(2, store.schedule.slots.size)
    }

    @Test fun `2, l'ecran refuse un programme sans temps libre`() {
        setUpTablet()
        val start = LocalTime.now().truncatedTo(ChronoUnit.HOURS).plusHours(2)
        // Hors de l'heure actuelle : sinon le programme serait verrouillé.
        val long = Slot("a", start, start.plusHours(12), everyDay)
        val rest = Slot("b", start.plusHours(12), start, everyDay, enabled = false)
        store.schedule = Schedule(listOf(long, rest))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Programmer le blocage").performClick()
            rule.onNodeWithContentDescription("Séance de ${rest.start.toString().take(5)} active").performClick()
            rule.onNodeWithText("Pas assez de temps libre").assertExists()
            rule.onNodeWithText("D'accord").performClick()
            assertFalse(store.schedule.slots.first { it.id == "b" }.enabled)
            rule.waitForIdle()
            scenario.onActivity { it.shot("seances_222") }
        }
    }

    @Test fun `3, allumer une seance en cours demande d'abord`() {
        setUpTablet()
        val slot = slotNow().copy(enabled = false)
        store.schedule = Schedule(listOf(slot))
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Programmer le blocage").performClick()
            val switch = rule.onNodeWithContentDescription("Séance de", substring = true)
            switch.performClick()
            rule.onNodeWithText("Bloquer maintenant ?").assertExists()
            assertNull(store.session(LocalDateTime.now()))
            rule.onNodeWithText("Annuler").performClick()
            assertNull(store.session(LocalDateTime.now()))
            switch.performClick()
            rule.onNodeWithText("Bloquer").performClick()
            assertNotNull(store.session(LocalDateTime.now()))
        }
    }

    @Test fun `4, rouvrir Kansei par son icone ne ferme pas les ecrans ou un travail est en cours`() {
        val pm = app.packageManager
        val main = pm.getActivityInfo(ComponentName(app, MainActivity::class.java), 0).taskAffinity
        val own = listOf("AssistantActivity", "CoursesActivity").mapNotNull { name ->
            runCatching { pm.getActivityInfo(ComponentName(app.packageName, "com.monespace.app.$name"), 0) }.getOrNull()
        }
        assertTrue(own.size >= 2)
        own.forEach { assertNotEquals(it.name, main, it.taskAffinity) }
        assertEquals(own.size, own.map { it.taskAffinity }.toSet().size)
    }

    @Test fun `4 et 9, l'assistant garde le texte en cours, et efface seulement apres accord`() {
        AssistantActivity.brainFactory = {
            object : Brain {
                override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = flow { emit("Réponse à $message") }
                override suspend fun close() = Unit
            }
        }
        ModelFile(app).file.writeText("x")
        val manga = Manga("a", answers = mapOf("title" to "Premier"))
        val field = hasSetTextAction()
        ActivityScenario.launch<AssistantActivity>(AssistantActivity.intent(app, manga, "")).use { scenario ->
            fun again(intent: Intent) {
                scenario.onActivity { a ->
                    AssistantActivity::class.java.getDeclaredMethod("onNewIntent", Intent::class.java).apply { isAccessible = true }.invoke(a, intent)
                }
                rule.waitForIdle()
            }
            rule.onNode(field).performTextInput("Bonjour")
            rule.onNodeWithText("Envoyer").performClick()
            rule.onNodeWithText("Réponse à Bonjour").assertExists()
            rule.onNode(field).performTextInput("pas encore envoyé")
            again(AssistantActivity.intent(app, manga, ""))
            rule.onNodeWithText("pas encore envoyé").assertExists()

            rule.onNodeWithText("Effacer").performClick()
            rule.onNodeWithText("Annuler").performClick()
            rule.onNodeWithText("Réponse à Bonjour").assertExists()

            again(AssistantActivity.intent(app, Manga("b", answers = mapOf("title" to "Second")), "Texte à corriger"))
            rule.onNodeWithText("Assistant : Second").assertExists()
            rule.onNodeWithText("Texte à corriger").assertExists()
            rule.onNodeWithText("Réponse à Bonjour").assertDoesNotExist()

            again(AssistantActivity.intent(app, manga, ""))
            rule.onNodeWithText("Réponse à Bonjour").assertExists()
            rule.onNodeWithText("Effacer").performClick()
            rule.onNodeWithText("Tout effacer").performClick()
            rule.onNodeWithText("Réponse à Bonjour").assertDoesNotExist()
        }
    }

    private fun service(): BlockerService = Robolectric.setupService(BlockerService::class.java).also {
        BlockerService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(it)
    }

    private fun BlockerService.open(pkg: String) = onAccessibilityEvent(
        AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
            packageName = pkg
            className = "$pkg.Main"
        },
    )

    @Test fun `5, un reveil peut sonner et etre arrete pendant une seance`() {
        setUpTablet()
        val clock = "com.marque.reveil"
        val fake = "com.exemple.faux"
        listOf(clock, fake).forEach {
            install(it, Intent.ACTION_MAIN, Intent.CATEGORY_LAUNCHER, system = it == clock)
            install(it, AlarmClock.ACTION_SHOW_ALARMS, Intent.CATEGORY_DEFAULT, system = it == clock)
        }
        store.schedule = Schedule(listOf(slotNow()))
        val service = service()
        shadowOf(app).clearNextStartedActivities()
        service.open(clock)
        assertNull(started())
        service.open(fake)
        assertEquals(MainActivity::class.java.name, started())
        service.onDestroy()
    }

    @Test fun `6, quitter l'ecran pendant l'ajout garde les images`() {
        setUpTablet()
        val uris = List(3) { image("i$it.png") }
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Dessiner").performClick()
            rule.onNodeWithText("Ajouter des images").performClick()
            rule.onNodeWithText("Ajouter des images").performClick()
            rule.waitForIdle()
            scenario.onActivity { activity ->
                val asked = shadowOf(activity).nextStartedActivityForResult
                val data = Intent().apply {
                    clipData = ClipData.newRawUri("", uris[0]).apply { uris.drop(1).forEach { addItem(ClipData.Item(it)) } }
                }
                shadowOf(activity).receiveResult(asked.intent, android.app.Activity.RESULT_OK, data)
                // Retour tout de suite, avant la fin de l'ajout.
                activity.onBackPressedDispatcher.onBackPressed()
            }
            rule.waitUntil(10_000) {
                shadowOf(Looper.getMainLooper()).idle()
                store.references.items.size == 3
            }
            rule.waitForIdle()
            // De retour dans l'exercice, l'image est déjà là.
            rule.onNodeWithText("Une autre").assertIsEnabled()
        }
        val saved = store.references.items.map { "${it.id}.jpg" }.toSet()
        assertEquals(saved, File(app.filesDir, DrawingFiles.REFERENCES).list().orEmpty().toSet())
    }

    @Test fun `7, le temps hors de l'appli de dessin ne compte pas`() {
        val t = System.currentTimeMillis()
        store.drawingSince = t
        store.pauseDrawing(t + 10_000)
        store.resumeDrawing(t + 70_000)
        store.pauseDrawing(t + 90_000)
        store.pauseDrawing(t + 95_000)
        assertEquals(t + 30_000, store.drawingEnd(t + 500_000))
        store.resumeDrawing(t + 100_000)
        store.resumeDrawing(t + 110_000)
        assertEquals(t + 40_000, store.drawingEnd(t + 110_000))

        // Le service met en pause et reprend tout seul.
        setUpTablet()
        val service = service()
        fun paused() = app.getSharedPreferences("mon_espace", 0).contains("drawing_until")
        fun screen(action: String, on: Boolean) {
            shadowOf(app.getSystemService(PowerManager::class.java)).turnScreenOn(on)
            app.sendBroadcast(Intent(action))
            shadowOf(Looper.getMainLooper()).idle()
        }
        store.drawingSince = t
        service.open(clip)
        assertFalse(paused())
        service.open(game)
        assertTrue(paused())
        service.open(clip)
        assertFalse(paused())
        screen(Intent.ACTION_SCREEN_OFF, false)
        assertTrue(paused())
        screen(Intent.ACTION_SCREEN_ON, true)
        assertFalse(paused())
        // Une barre du système par-dessus ne change rien.
        service.open("com.android.systemui")
        assertFalse(paused())
        service.onDestroy()
    }

    @Test fun `8, modifier une seance eteinte ne l'allume pas`() {
        setUpTablet()
        store.schedule = Schedule(listOf(slotNow().copy(enabled = false, date = null, days = everyDay)))
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Programmer le blocage").performClick()
            rule.onNodeWithText("Modifier").performClick()
            rule.onNodeWithText("Dim").performClick()
            rule.onNodeWithText("Enregistrer").performClick()
            val saved = store.schedule.slots.single()
            assertEquals(6, saved.days.size)
            assertFalse(saved.enabled)
            assertNull(store.session(LocalDateTime.now()))
        }
    }

    @Test fun `9, effacer les questions demande d'abord`() {
        val memory = MemoryFiles(app.filesDir)
        SheetFiles(File(app.filesDir, "cours")).save(Sheet("h", "Dessin", "Mains", text = "Une boîte pour la paume."))
        memory.saveAnswers(listOf(Answer("Comment ?", "Comme ceci.", listOf("h"))))
        ModelFile(app).file.writeText("x")
        ActivityScenario.launch<CoursesActivity>(Intent(app, CoursesActivity::class.java)).use {
            rule.onNodeWithText("Poser une question").performClick()
            rule.onNodeWithText("Effacer").performClick()
            rule.onNodeWithText("Annuler").performClick()
            assertEquals(1, memory.answers().size)
            rule.onNodeWithText("Effacer").performClick()
            rule.onNodeWithText("Tout effacer").performClick()
            rule.waitForIdle()
            assertEquals(0, memory.answers().size)
        }
    }

    /** Lenovo Legion Tab 3 en paysage, avec le clavier à l'écran. */
    @Config(sdk = [35], qualifiers = "w1016dp-h635dp-land-xhdpi")
    @Test fun `10, avec le clavier a l'ecran le texte de la lecon reste lisible`() {
        SheetFiles(File(app.filesDir, "cours")).save(Sheet("h", "Dessin", "Mains", text = "Une boîte pour la paume."))
        ModelFile(app).file.writeText("x")
        ActivityScenario.launch<CoursesActivity>(Intent(app, CoursesActivity::class.java)).use { scenario ->
            fun bars(keyboard: Int) {
                scenario.onActivity {
                    it.window.decorView.dispatchApplyWindowInsets(
                        WindowInsets.Builder()
                            .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 48, 0, 0))
                            .setInsets(WindowInsets.Type.navigationBars(), Insets.of(0, 0, 0, 180))
                            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, keyboard))
                            .setVisible(WindowInsets.Type.ime(), keyboard > 0).build(),
                    )
                }
                rule.waitForIdle()
            }
            val text = rule.onNode(hasSetTextAction() and hasText("Une boîte", substring = true))
            fun height() = text.fetchSemanticsNode().run { boundsInRoot.height / 2 }
            bars(0)
            rule.onNodeWithText("Mains").performClick()
            val free = height()
            text.performClick()
            // 300 dp de clavier sur 635.
            bars(600)
            scenario.onActivity { it.shot("lecon_clavier") }
            assertTrue("${height()} dp", height() >= 130)
            text.assertIsFocused()
            rule.onNodeWithText("Mes cours").assertIsDisplayed()
            text.performTextInput("Puis les doigts. ")
            bars(0)
            rule.onNodeWithText("Coller").assertIsDisplayed()
            assertEquals(free, height(), 1f)
            scenario.onActivity { it.shot("lecon_sans_clavier") }
        }
    }
}
