package com.monespace.app

import android.content.pm.ApplicationInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProductivityFilterTest {
    private fun shown(
        pkg: String,
        category: Int = ApplicationInfo.CATEGORY_UNDEFINED,
        browser: Boolean = false,
        label: String = "",
    ) = ProductivityFilter.isProductive(pkg, label, category, browser)

    @Test fun `cache YouTube et les navigateurs meme declares productifs`() {
        assertFalse(shown("com.google.android.youtube", ApplicationInfo.CATEGORY_PRODUCTIVITY))
        assertFalse(shown("com.android.chrome", ApplicationInfo.CATEGORY_PRODUCTIVITY, browser = true))
    }

    @Test fun `cache jeux, reseaux sociaux et applis inconnues`() {
        assertFalse(shown("un.jeu", ApplicationInfo.CATEGORY_GAME))
        assertFalse(shown("un.reseau.notes", ApplicationInfo.CATEGORY_SOCIAL))
        assertFalse(shown("appli.inconnue"))
    }

    @Test fun `montre les applis connues, declarees productives et les outils de la marque`() {
        assertTrue(shown("notion.id"))
        assertTrue(shown("com.duolingo", ApplicationInfo.CATEGORY_GAME))
        assertTrue(shown("une.appli", ApplicationInfo.CATEGORY_PRODUCTIVITY))
        assertTrue(shown("com.marque.calculator"))
    }

    @Test fun `montre les applis d'apprentissage et de creation`() {
        assertTrue(shown("com.udemy.android", ApplicationInfo.CATEGORY_VIDEO))
        assertTrue(shown("jp.co.celsys.clipstudiopaint.googleplay", ApplicationInfo.CATEGORY_IMAGE))
        assertTrue(shown("com.pinterest", ApplicationInfo.CATEGORY_SOCIAL, label = "Pinterest"))
        assertTrue(shown("com.linkedin.android.learning"))
        assertTrue(shown("x.y", label = "Académie de dessin"))
        assertTrue(shown("x.y", label = "Infinite Painter"))
    }

    @Test fun `reconnait les applis de dessin, et elles seules`() {
        val drawing = mapOf(
            "jp.co.celsys.clipstudiopaint.googleplay" to "CLIP STUDIO PAINT", "jp.ne.ibis.ibispaintx.app" to "ibis Paint X",
            "org.krita" to "Krita", "com.brakefield.painter" to "Infinite Painter", "com.medibang.android.paint.tablet" to "MediBang Paint",
            "com.adsk.sketchbook" to "Sketchbook", "com.tophatch.concepts" to "Concepts", "com.aige.hipaint" to "HiPaint",
        )
        drawing.forEach { (pkg, label) ->
            assertTrue(pkg, ProductivityFilter.isDrawing(pkg, label))
            assertTrue(pkg, shown(pkg, ApplicationInfo.CATEGORY_IMAGE, label = label))
        }
        listOf("com.pinterest" to "Pinterest", "com.udemy.android" to "Udemy", "com.google.android.keep" to "Keep").forEach { (pkg, label) ->
            assertFalse(pkg, ProductivityFilter.isDrawing(pkg, label))
        }
    }

    @Test fun `un mot utile ne suffit pas pour un jeu, une video ou un navigateur`() {
        assertFalse(shown("x.y", ApplicationInfo.CATEGORY_GAME, label = "Paint Battle"))
        assertFalse(shown("x.y", ApplicationInfo.CATEGORY_VIDEO, label = "Learn TV"))
        assertFalse(shown("x.y", browser = true, label = "Office Browser"))
        assertFalse(shown("com.linkedin.android", ApplicationInfo.CATEGORY_SOCIAL, label = "LinkedIn"))
        assertFalse(shown("com.google.android.apps.photos", ApplicationInfo.CATEGORY_IMAGE, label = "Photos"))
    }
}
