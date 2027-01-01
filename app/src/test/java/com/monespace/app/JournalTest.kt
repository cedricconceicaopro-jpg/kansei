package com.monespace.app

import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Surface
import java.time.YearMonth
import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.compose.runtime.*
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.LocalDate

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1024dp-h640dp-land-mdpi")
class JournalTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val today = LocalDate.now()

    private fun image(name: String, width: Int, height: Int, color: Int): Uri {
        val file = File(app.cacheDir, name)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return Uri.fromFile(file)
    }

    @Test fun `un jour est vert avec 15 minutes de dessin, sans photo`() {
        assertTrue(Journal().addTime(today, 899).complete.isEmpty())
        assertTrue(Journal().add(Drawing("a", today, "A")).complete.isEmpty())
        val j = Journal().addTime(today, 600).addTime(today, 300)
        assertEquals(setOf(today), j.complete)
        assertEquals("Jour réussi, 15 min de dessin", dayStatus(j, today))
        assertEquals("10 min de dessin sur 15", dayStatus(Journal().addTime(today, 600), today))
        assertEquals(j, Journal.fromJson(j.toJson()))
    }

    @Test fun `un ancien jour de 15 minutes sans photo devient vert`() {
        val old = """{"drawings":[],"days":{"2026-12-30":900,"2026-12-31":899},"complete":[]}"""
        assertEquals(setOf(LocalDate.of(2026, 12, 30)), Journal.fromJson(old).complete)
    }

    @Test fun `le journal de la version 0,8 est relu`() {
        val old = """{"drawings":[{"id":"a","date":"2026-12-30","title":"A","rework":"","solved":false}],
            "days":{"2026-12-30":1000,"2026-12-29":800}}"""
        assertEquals(setOf(LocalDate.of(2026, 12, 30)), Journal.fromJson(old).complete)
    }

    @Test fun `l'enregistrement garde tout`() {
        val j = Journal(listOf(Drawing("a", today, "Tête \"3/4\"", "Les mains\n", true))).addTime(today, 90)
        assertEquals(j, Journal.fromJson(j.toJson()))
    }

    @Test fun `une grande image est reduite et la transparence devient blanche`() {
        val files = DrawingFiles(app)
        files.import(image("grand.png", 5000, 1000, Color.TRANSPARENT), "a")
        val saved = files.load("a", 4096)!!
        assertEquals(2048, saved.width)
        assertTrue(saved.height in 408..411)
        assertEquals(Color.WHITE, saved.getPixel(10, 10))
        files.delete("a")
        assertNull(files.load("a", 100))
    }

    @Test fun `un fichier qui n'est pas une image est refuse`() {
        val file = File(app.cacheDir, "faux.png").apply { writeText("texte") }
        assertTrue(runCatching { DrawingFiles(app).import(Uri.fromFile(file), "b") }.isFailure)
    }

    @Test fun `au nouvel an, les jours reussis de decembre restent visibles`() {
        val newYear = LocalDate.of(2027, 1, 1)
        val done = setOf(LocalDate.of(2026, 12, 10), LocalDate.of(2026, 12, 30), LocalDate.of(2026, 12, 31))
        var month by mutableStateOf(YearMonth.from(newYear))
        var day by mutableStateOf(newYear)
        // Relu depuis l'enregistrement, comme au démarrage de l'appli.
        val journal = Journal.fromJson(Journal(complete = done).toJson())
        rule.setContent {
            SpaceTheme { Surface { Calendar(journal, newYear, month, day, { month = it }, { day = it }, Modifier.width(380.dp)) } }
        }
        rule.onNodeWithText("Janvier 2027").assertExists()
        rule.onNodeWithText("Jours réussis : 0 ce mois-ci, 3 en tout").assertExists()
        rule.onNodeWithContentDescription("30 décembre 2026, réussi").assertExists()
        rule.waitForIdle()
        rule.activity.shot("nouvel_an")
        rule.onNodeWithContentDescription("31 décembre 2026, réussi").performClick()
        rule.onNodeWithText("Décembre 2026").assertExists()
        rule.onNodeWithContentDescription("10 décembre 2026, réussi").assertExists()
        rule.onNodeWithText("Jours réussis : 3 ce mois-ci, 3 en tout").assertExists()
        assertEquals(LocalDate.of(2026, 12, 31), day)
        rule.onNodeWithContentDescription("Mois suivant").performClick()
        rule.onNodeWithText("Janvier 2027").assertExists()
    }

    @Test fun `noter un point, le regler et comparer`() {
        val files = DrawingFiles(app)
        files.import(image("1.png", 600, 800, Color.rgb(200, 180, 160)), "1")
        files.import(image("2.png", 800, 600, Color.rgb(120, 160, 200)), "2")
        var journal by mutableStateOf(
            Journal(listOf(Drawing("1", today.minusDays(20), "Première tête"), Drawing("2", today, "Tête de face")))
                .addTime(today, 1500).addTime(today.minusDays(20), 1500).addTime(today.minusDays(9), 4000),
        )
        rule.setContent {
            SpaceTheme { ProgressSection(journal, { journal = it }, {}) }
        }
        rule.onNodeWithText("Jour réussi, 25 min de dessin").assertExists()
        rule.onNodeWithContentDescription("Mois suivant").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Mois précédent").performClick()
        rule.onNodeWithContentDescription("Mois suivant").performClick()
        rule.onNodeWithText("Tête de face").performScrollTo().performClick()
        rule.onNode(hasSetTextAction() and hasText("Un point à retravailler", substring = true))
            .performScrollTo().performTextInput("Les yeux sont trop hauts")
        rule.onNodeWithText("Mes progrès").performClick()
        rule.onNodeWithText("Les yeux sont trop hauts").assertExists()
        rule.waitForIdle()
        Thread.sleep(300)
        rule.waitForIdle()
        rule.activity.shot("progres")
        rule.onNodeWithText("Les yeux sont trop hauts").performScrollTo().performClick()
        rule.onNodeWithText("Marquer comme réglé").performScrollTo().performClick()
        assertTrue(journal.toRework.isEmpty())
        rule.onNodeWithText("Mes progrès").performClick()

        rule.onNodeWithText("Avant / après").performClick()
        rule.onNodeWithText("Première tête").assertExists()
        rule.onNodeWithText("Tête de face").assertExists()
        rule.waitForIdle()
        Thread.sleep(300)
        rule.waitForIdle()
        rule.activity.shot("compare")
    }
}
