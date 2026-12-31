package com.monespace.app

import android.app.Application
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.ByteArrayOutputStream
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.temporal.ChronoUnit
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class BackupTest {
    @get:Rule val rule = createEmptyComposeRule()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val store = Store(app)
    private val backup = Backup(app)
    private val day = LocalDate.of(2027, 1, 4)
    private val chats get() = app.getSharedPreferences("assistant", 0)

    private fun bytes() = ByteArrayOutputStream().also(backup::write).toByteArray()
    private fun file(name: String) = File(app.filesDir, name).apply { parentFile!!.mkdirs() }

    private fun fill() {
        store.allowed = setOf("a.b", "c.d")
        store.progress = Progress(setOf("objet"), mapOf("baton" to Attempt(Program.exercises.first { it.id == "baton" }, setOf(1), 90)))
        store.library = Library(listOf(Manga("m", answers = mapOf("title" to "L'été"))))
        store.journal = Journal(listOf(Drawing("d", day, "Main")), mapOf(day to 1_000L), setOf(day))
        store.schedule = Schedule(listOf(Slot("s", LocalTime.of(18, 0), LocalTime.of(19, 0), setOf(DayOfWeek.MONDAY))))
        store.countRedone("objet")
        store.drawingSince = 5
        file("dessins/d.jpg").writeBytes(ByteArray(5_000) { it.toByte() })
        file("references/r.jpg").writeText("image")
        SheetFiles(File(app.filesDir, "cours")).save(Sheet("f", "Cours", "Leçon", text = "Texte", summary = "Résumé"))
        MemoryFiles(app.filesDir).save(Memory(goal = "Mangaka"))
        chats.edit().putString("chat_m", "[]").putLong("download", 7).commit()
    }

    private fun wipe() {
        app.getSharedPreferences("mon_espace", 0).edit().clear().commit()
        chats.edit().clear().commit()
        app.filesDir.listFiles()!!.forEach { it.deleteRecursively() }
    }

    @Test fun `tout revient apres une reinstallation`() {
        fill()
        val before = listOf(store.allowed, store.progress, store.library, store.journal, store.schedule)
        val saved = bytes()
        backup.check(saved.inputStream())
        wipe()
        // Données créées depuis : la restauration les remplace.
        file("dessins/autre.jpg").writeText("x")
        chats.edit().putLong("download", 9).commit()
        backup.restore(saved.inputStream())
        assertEquals(before, listOf(store.allowed, store.progress, store.library, store.journal, store.schedule))
        assertEquals(1, store.timesRedone("objet"))
        assertEquals("un dessin en cours n'est pas repris", 0L, store.drawingSince)
        assertArrayEquals(ByteArray(5_000) { it.toByte() }, file("dessins/d.jpg").readBytes())
        assertFalse(file("dessins/autre.jpg").exists())
        assertEquals("Résumé", SheetFiles(File(app.filesDir, "cours")).all().single().summary)
        assertEquals("Mangaka", MemoryFiles(app.filesDir).load().goal)
        assertEquals("[]", chats.getString("chat_m", null))
        assertEquals("le téléchargement de l'IA n'est pas touché", 9L, chats.getLong("download", 0))
        assertFalse(File(app.filesDir, "restauration").exists() || File(app.filesDir, "avant_restauration").exists())
    }

    /** Refait la sauvegarde en changeant ses fichiers. */
    private fun edited(saved: ByteArray, change: (String, ByteArray) -> Pair<String, ByteArray>?): ByteArray {
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { out ->
            ZipInputStream(saved.inputStream()).use { zip ->
                while (true) {
                    val name = (zip.nextEntry ?: break).name
                    val (newName, content) = change(name, zip.readBytes()) ?: continue
                    out.putNextEntry(ZipEntry(newName))
                    out.write(content)
                }
            }
        }
        return output.toByteArray()
    }

    @Test fun `un fichier abime, piege ou etranger ne change rien`() {
        fill()
        val saved = bytes()
        store.allowed = setOf("actuel")
        file("dessins/d.jpg").writeText("actuel")
        val bad = mapOf(
            "coupé" to saved.copyOf(saved.size / 2),
            "vide" to ByteArray(0),
            "autre fichier" to "bonjour".toByteArray(),
            "sans manifeste" to edited(saved) { n, b -> if (n == "kansei.json") null else n to b },
            "dessin manquant" to edited(saved) { n, b -> if (n.endsWith("d.jpg")) null else n to b },
            "hors du dossier" to edited(saved) { n, b -> (if (n.endsWith("d.jpg")) "donnees/dessins/../../x.jpg" else n) to b },
            "réglages illisibles" to edited(saved) { n, b -> n to if (n == "reglages.json") "{".toByteArray() else b },
            "version future" to edited(saved) { n, b -> n to if (n == "kansei.json") """{"format":99,"files":5}""".toByteArray() else b },
        )
        bad.forEach { (name, content) ->
            assertThrows(name, Backup.Refused::class.java) { backup.restore(content.inputStream()) }
            assertEquals(name, setOf("actuel"), store.allowed)
            assertEquals(name, "actuel", file("dessins/d.jpg").readText())
        }
        assertFalse(File(app.filesDir.parentFile, "x.jpg").exists())
    }

    @Test fun `les reglages sont fermes pendant une seance`() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.onNodeWithContentDescription("Réglages").performClick()
            rule.onNodeWithText("Sauvegarder").performScrollTo().assertIsEnabled()
            rule.onNodeWithText("Aucune sauvegarde", substring = true).assertExists()
            rule.waitForIdle()
            scenario.onActivity { it.shot("reglages") }
        }
        val start = LocalDateTime.now().truncatedTo(ChronoUnit.MINUTES).minusMinutes(5)
        store.schedule = Schedule(listOf(Slot("s", start.toLocalTime(), start.toLocalTime().plusHours(1), date = start.toLocalDate())))
        ActivityScenario.launch(MainActivity::class.java).use {
            rule.onNodeWithText("Mes cours").assertExists()
            rule.onNodeWithContentDescription("Réglages").assertDoesNotExist()
        }
    }
}
