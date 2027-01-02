package com.monespace.app

import android.app.Application
import android.content.ComponentName
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Looper
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.lifecycle.Lifecycle
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.DayOfWeek
import java.time.LocalDateTime
import java.time.temporal.ChronoUnit

/** Séances de blocage et poses rapides, sur l'écran et le service réels. */
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class BlockingTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val clip = "jp.co.celsys.clipstudiopaint.googleplay"
    private val game = "com.exemple.jeu"

    private fun install(pkg: String, vararg categories: String) {
        val name = if (pkg == app.packageName) ComponentName(app, MainActivity::class.java) else ComponentName(pkg, "$pkg.Main")
        shadowOf(app.packageManager).run {
            addActivityIfNotPresent(name)
            addIntentFilterForActivity(name, IntentFilter(Intent.ACTION_MAIN).apply { categories.forEach(::addCategory) })
        }
    }

    private fun setUpTablet() {
        install(app.packageName, Intent.CATEGORY_HOME, Intent.CATEGORY_DEFAULT)
        install(clip, Intent.CATEGORY_LAUNCHER)
        install(game, Intent.CATEGORY_LAUNCHER)
        Settings.Secure.putString(
            app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
            ComponentName(app, BlockerService::class.java).flattenToString(),
        )
        Store(app).allowed = setOf(clip)
    }

    private fun slotNow(): Slot {
        val start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(5)
        return Slot("s", start.toLocalTime(), start.toLocalTime().plusHours(1), date = start.toLocalDate())
    }

    private fun started() = shadowOf(app).nextStartedActivity?.component?.className

    @Test fun `le service bloque une appli deja ouverte quand la seance commence`() {
        setUpTablet()
        val service = Robolectric.setupService(BlockerService::class.java)
        BlockerService::class.java.getDeclaredMethod("onServiceConnected").apply { isAccessible = true }.invoke(service)
        fun open(pkg: String) = service.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply { packageName = pkg },
        )
        fun minute() {
            app.sendBroadcast(Intent(Intent.ACTION_TIME_TICK))
            shadowOf(Looper.getMainLooper()).idle()
        }
        open(game)
        minute()
        assertNull(started())
        Store(app).schedule = Schedule(listOf(slotNow()))
        minute()
        assertEquals(MainActivity::class.java.name, started())
        open(app.packageName)
        minute()
        assertNull(started())
        open(clip)
        minute()
        assertNull(started())
        // Un panneau du système ne cache pas l'appli bloquée.
        open(game)
        assertEquals(MainActivity::class.java.name, started())
        open("com.android.systemui")
        assertEquals(null, started())
        minute()
        assertEquals(MainActivity::class.java.name, started())
        Store(app).schedule = Schedule()
        minute()
        assertNull(started())
    }

    @Test fun `hors seance, le bouton Accueil ouvre l'accueil habituel`() {
        setUpTablet()
        val store = Store(app)
        val other = "com.exemple.accueil"
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).setClass(app, MainActivity::class.java)
        // Refermé tout de suite : un écran oublié ici empêcherait les tests suivants de se terminer.
        fun leaves(intent: Intent) = Robolectric.buildActivity(MainActivity::class.java, intent).create().run {
            get().isFinishing.also { destroy() }
        }

        // Sans autre accueil, Kansei reste.
        assertFalse(leaves(home))
        assertNull(started())
        install(other, Intent.CATEGORY_HOME, Intent.CATEGORY_DEFAULT)
        assertTrue(leaves(home))
        assertEquals("$other.Main", started())

        // Déjà ouvert : même chose, et le temps de dessin s'arrête là.
        val since = System.currentTimeMillis() - 20 * 60_000
        store.drawingSince = since
        val open = Robolectric.buildActivity(MainActivity::class.java, Intent(app, MainActivity::class.java)).create()
        assertFalse(open.get().isFinishing)
        assertNull(started())
        open.newIntent(home)
        assertEquals("$other.Main", started())
        val end = store.drawingEnd(Long.MAX_VALUE)
        assertTrue(end - since in 20 * 60_000L..21 * 60_000L)
        store.pauseDrawing(end + 5)
        assertEquals(end, store.drawingEnd(Long.MAX_VALUE))
        store.drawingSince = since
        assertEquals("un nouveau dessin repart de zéro", 7L, store.drawingEnd(7))

        // Pendant une séance, le bouton Accueil garde Kansei.
        store.schedule = Schedule(listOf(slotNow()))
        assertFalse(leaves(home))
        open.newIntent(home)
        assertNull(started())
        open.destroy()

        // Installation pas finie : Kansei reste accessible.
        store.schedule = Schedule()
        Settings.Secure.putString(app.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, "")
        assertFalse(leaves(home))
        // Compose garde une file commune à tous les tests : la vider, sinon les suivants attendraient pour toujours.
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test fun `programmer une seance depuis l'accueil`() {
        setUpTablet()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(5_000) { rule.onAllNodesWithText(clip, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Aucun blocage programmé").assertExists()
            scenario.onActivity { it.shot("accueil_1_1") }
            rule.onNodeWithText("Programmer le blocage").performClick()
            rule.onNodeWithText("Ajouter une séance").performClick()
            rule.onNodeWithText("une seule fois", substring = true).assertExists()
            rule.onNodeWithText("Début").performClick()
            rule.waitForIdle()
            scenario.onActivity {
                // La boîte de dialogue a sa propre fenêtre.
                val views = Class.forName("android.view.WindowManagerGlobal").run {
                    val all = getMethod("getInstance").invoke(null)
                    getDeclaredField("mViews").apply { isAccessible = true }.get(all) as List<*>
                }
                val view = views.last() as android.view.View
                val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
                view.draw(android.graphics.Canvas(bitmap))
                java.io.File("build/captures/heure.png").outputStream()
                    .use { out -> bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out) }
            }
            rule.onNodeWithText("Choisir").performClick()
            listOf("Lun", "Mer").forEach { rule.onNodeWithText(it).performClick() }
            rule.waitForIdle()
            scenario.onActivity { it.shot("seance_edition") }
            rule.onNodeWithText("Enregistrer").performClick()
            rule.onNodeWithText("Lun, Mer").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("seances") }
            assertEquals(setOf(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY), Store(app).schedule.slots.single().days)
            rule.onNodeWithText("Modifier").performClick()
            rule.onNodeWithText("Supprimer").performClick()
            assertEquals(Schedule(), Store(app).schedule)
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun `dessiner l'echauffement du jour ne reprend pas les cases d'hier`() {
        setUpTablet()
        val store = Store(app)
        val today = java.time.LocalDate.now()
        store.warmup = WarmupState(today.minusDays(1)).let { it.copy(attempt = it.attempt.copy(checked = setOf(0, 1, 2))) }
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onAllNodesWithText("Commencer")[0].performClick()
            rule.onNodeWithText("J'ai fini").assertExists()
            rule.waitUntil(5_000) { rule.onAllNodes(hasText("Dessiner") and isEnabled()).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Dessiner").performClick()
            rule.waitForIdle()
            assertTrue(store.drawingSince > 0)
            assertEquals(WarmupState(today), store.warmup)
        }
        store.drawingSince = 0
    }

    /** Lenovo Legion Tab 3 en paysage : l'écran entier, dont une partie est prise par les barres d'Android. */
    @Config(sdk = [35], qualifiers = "w1016dp-h635dp-land-xhdpi")
    @Test fun `sur la tablette, les applis se voient en entier`() {
        setUpTablet()
        val others = listOf("anki", "copilot", "gmail", "pinterest", "udemy").map { "com.outil.$it" }
        others.forEach { install(it, Intent.CATEGORY_LAUNCHER) }
        Store(app).allowed = setOf(clip) + others
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity {
                val bars = android.view.WindowInsets.Builder()
                    .setInsets(android.view.WindowInsets.Type.statusBars(), android.graphics.Insets.of(0, 48, 0, 0))
                    .setInsets(android.view.WindowInsets.Type.navigationBars(), android.graphics.Insets.of(0, 0, 0, 180))
                    .build()
                it.window.decorView.dispatchApplyWindowInsets(bars)
            }
            rule.waitForIdle()
            rule.waitUntil(5_000) { rule.onAllNodesWithText(clip, substring = true).fetchSemanticsNodes().isNotEmpty() }
            val app = rule.onNodeWithText(clip, substring = true)
            scenario.onActivity { it.shot("tablette_accueil") }
            app.assertIsDisplayed()
            val whole = app.fetchSemanticsNode()
            // Rien n'est coupé : la partie visible fait toute la hauteur.
            assertEquals(whole.size.height.toFloat(), whole.boundsInRoot.height, 1f)
            assertTrue(whole.boundsInRoot.bottom <= rule.onNodeWithText("Programmer le blocage").fetchSemanticsNode().boundsInRoot.top)
            rule.onNodeWithText("Choisir").performClick()
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("Modèle").fetchSemanticsNodes().isNotEmpty() }
            rule.waitForIdle()
            scenario.onActivity { it.shot("tablette_poses") }
            rule.onNodeWithContentDescription("Modèle").performTouchInput { swipeRight() }
            rule.onNodeWithText("Volumes").performClick().assertIsSelected()
            rule.onNodeWithText("Au sol").performClick().assertIsSelected()
        }
    }

    @Test fun `on change d'espace et le choix est garde`() {
        setUpTablet()
        val store = Store(app)
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Manga").assertIsSelected()
            rule.onNodeWithText("Poses rapides").assertExists()
            rule.onNode(hasText("Anglais") and isSelectable()).performClick().assertIsSelected()
            rule.onNodeWithText("en préparation", substring = true).assertExists()
            rule.onNodeWithText("Poses rapides").assertDoesNotExist()
            rule.onNodeWithText("Mes cours").assertExists()
            rule.waitForIdle()
            it.onActivity { a -> a.shot("espace_vide") }
        }
        assertEquals(Area.ENGLISH, store.area)
        store.area = Area.MANGA
    }

    @Test fun `les cases de l'echauffement ne se cochent que si on les touche`() {
        setUpTablet()
        val store = Store(app)
        store.warmup = WarmupState(java.time.LocalDate.now())
        val service = Robolectric.setupService(BlockerService::class.java)
        fun open(pkg: String, window: String = "$pkg.Main") = service.onAccessibilityEvent(
            AccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED).apply {
                packageName = pkg
                className = window
            },
        )
        fun panel() = Class.forName("android.view.WindowManagerGlobal").run {
            shadowOf(Looper.getMainLooper()).idle()
            val all = getMethod("getInstance").invoke(null)
            getDeclaredField("mViews").apply { isAccessible = true }.get(all) as List<*>
        }.filterIsInstance<android.widget.LinearLayout>().singleOrNull()
        fun boxes() = (panel()!!.getChildAt(1) as android.widget.LinearLayout).let { l -> List(l.childCount) { l.getChildAt(it) as android.widget.CheckBox } }
        fun checked() = store.warmup.attempt.checked

        // Un autre dessin que l'échauffement : pas de panneau.
        store.drawingFor = DrawingFor.FREE
        store.drawingSince = 1
        open(clip)
        assertNull(panel())
        store.drawingFor = DrawingFor.WARMUP
        open(clip)
        assertEquals(3, boxes().size)
        // Ouvrir, revenir, attendre : rien ne se coche.
        open(clip)
        shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(5))
        assertTrue(checked().isEmpty() && boxes().none { it.isChecked })
        // L'affichage du panneau ne fait pas croire que Kansei est devant.
        open(app.packageName, "android.widget.LinearLayout")
        assertEquals(clip, Front.app.value)
        boxes()[1].performClick()
        assertEquals(setOf(1), checked())
        panel()!!.let { root ->
            val width = (320 * app.resources.displayMetrics.density).toInt()
            root.measure(
                android.view.View.MeasureSpec.makeMeasureSpec(width, android.view.View.MeasureSpec.EXACTLY),
                android.view.View.MeasureSpec.UNSPECIFIED,
            )
            root.layout(0, 0, width, root.measuredHeight)
            root.jumpDrawablesToCurrentState()
            val bitmap = android.graphics.Bitmap.createBitmap(width, root.measuredHeight, android.graphics.Bitmap.Config.ARGB_8888)
            root.draw(android.graphics.Canvas(bitmap))
            java.io.File("build/captures/panneau.png").outputStream().use { bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
        boxes()[1].performClick()
        assertTrue(checked().isEmpty())
        // Il disparaît dans une autre appli et revient avec l'appli de dessin.
        open(game)
        assertNull(panel())
        open(clip)
        // Un clic déjà en route au moment où il apparaît est ignoré.
        boxes()[0].performClick()
        assertTrue(checked().isEmpty() && !boxes()[0].isChecked)
        open(app.packageName, MainActivity::class.java.name)
        assertNull(panel())
        store.drawingSince = 0
        service.onDestroy()
    }

    @Test fun `une seance se programme a une date choisie dans le calendrier`() {
        setUpTablet()
        val day = java.time.YearMonth.now().plusMonths(1).atDay(15)
        val label = day.format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.FRENCH))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Programmer le blocage").performClick()
            rule.onNodeWithText("Ajouter une séance").performClick()
            rule.onNodeWithContentDescription("Mois précédent").assertIsNotEnabled()
            // Une répétition choisie d'abord est remplacée par la date.
            rule.onNodeWithText("Lun").performClick()
            rule.onNodeWithContentDescription("Mois suivant").performClick()
            rule.onNodeWithContentDescription(label, substring = true).performScrollTo().performClick()
            rule.onNodeWithContentDescription("$label, séance prévue").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("seance_date") }
            rule.onNodeWithText("Enregistrer").performClick()
            val saved = Store(app).schedule.slots.single()
            assertEquals(day, saved.date)
            assertTrue(saved.days.isEmpty())
            assertEquals(day.atTime(saved.start), Store(app).schedule.next(LocalDateTime.now())?.start)
            assertNotNull(Store(app).session(day.atTime(saved.start)))
            assertNull(Store(app).session(day.minusDays(1).atTime(saved.start)))
            // Modifier la séance garde sa date.
            rule.onNodeWithText("Modifier").performClick()
            rule.onNodeWithContentDescription("$label, séance prévue").assertExists()
            rule.onNodeWithText("Enregistrer").performClick()
            assertEquals(saved, Store(app).schedule.slots.single())
        }
    }

    @Test fun `pendant une seance le programme est verrouille, sauf bouton de test`() {
        setUpTablet()
        val slot = slotNow()
        Store(app).schedule = Schedule(listOf(slot))
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithText("Blocage en cours", substring = true).assertExists()
            rule.onNodeWithText("Espace principal").assertDoesNotExist()
            rule.onNodeWithText("Choisir les applis").assertDoesNotExist()
            rule.onNodeWithText("Programmer le blocage").assertDoesNotExist()
            rule.waitForIdle()
            scenario.onActivity { it.shot("bloque") }
            rule.onNodeWithText("Désactiver", substring = true).assertDoesNotExist()
            // Fin de la séance : tout revient.
            Store(app).schedule = Schedule()
            assertNull(Store(app).session(LocalDateTime.now()))
            rule.waitUntil(5_000) { rule.onAllNodesWithText("Espace principal").fetchSemanticsNodes().isNotEmpty() }
            // Une autre séance bloque de nouveau.
            Store(app).schedule = Schedule(listOf(slot.copy(end = slot.end.plusMinutes(5))))
            assertNotNull(Store(app).session(LocalDateTime.now()))
        }
    }

    @Test fun `les poses s'ouvrent en petit avant Clip Studio et comptent le temps`() {
        setUpTablet()
        shadowOf(app.packageManager).setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitUntil(5_000) { rule.onAllNodesWithText(clip, substring = true).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Choisir").performClick()
            rule.onNodeWithText("30 s").performClick()
            rule.onNodeWithText("Série de 5 min").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("poses_choix") }
            rule.onNodeWithText("Sur tablette").performClick()
            rule.waitForIdle()
            assertEquals(GestureActivity::class.java.name, started())
            scenario.moveToState(Lifecycle.State.STARTED)
            scenario.moveToState(Lifecycle.State.RESUMED)
            rule.waitForIdle()
            assertEquals("$clip.Main", started())
            assertEquals(DrawingFor.GESTURE, Store(app).drawingFor)
            assertTrue(Store(app).drawingSince > 0)
        }
    }

    @Config(qualifiers = "w800dp-h1280dp-port-mdpi")
    @Test fun `l'accueil tient en portrait`() {
        setUpTablet()
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            listOf("Commencer", "Choisir", "Dessiner", "Ouvrir", "Programmer le blocage").forEach {
                rule.onNodeWithText(it).assertIsDisplayed()
            }
            rule.waitForIdle()
            scenario.onActivity { it.shot("accueil_portrait") }
        }
    }

    @Test fun `une serie sur papier va jusqu'au bout`() {
        val intent = GestureActivity.intent(app, GestureSeries(2, 60), floating = false)
        ActivityScenario.launch<GestureActivity>(intent).use { scenario ->
            rule.onNodeWithText("Pose 1 sur 2").assertExists()
            rule.onNodeWithText("Ligne d'action").performClick().assertIsSelected()
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("Modèle").fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText("Pause").performClick()
            rule.onNodeWithText("Reprendre").assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("pose") }
            rule.onNodeWithText("Suivante").performClick()
            rule.onNodeWithText("Pose 2 sur 2").assertExists()
            rule.onNodeWithText("Suivante").performClick()
            rule.onNodeWithText("Série terminée").assertExists()
            rule.waitUntil(20_000) { rule.onAllNodesWithContentDescription("Modèle").fetchSemanticsNodes().size == 2 }
            rule.waitForIdle()
            scenario.onActivity { it.shot("serie_finie") }
        }
    }
}
