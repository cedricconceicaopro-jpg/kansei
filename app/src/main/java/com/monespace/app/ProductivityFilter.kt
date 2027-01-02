package com.monespace.app

import android.content.pm.ApplicationInfo
import java.text.Normalizer

/** Décide quelles applis peuvent être proposées. En cas de doute, l'appli est cachée. */
object ProductivityFilter {
    /** Toujours cachées, même si elles se déclarent « productivité ». */
    private val distracting = setOf(
        "com.android.vending",
        "com.google.android.googlequicksearchbox",
        "com.google.android.youtube",
        "com.google.android.apps.youtube.music",
        "com.google.android.apps.youtube.kids",
    )

    /** Applis utiles connues : beaucoup ne déclarent aucune catégorie à Android. */
    private val productive = setOf(
        // Google
        "com.google.android.apps.docs",
        "com.google.android.apps.docs.editors.docs",
        "com.google.android.apps.docs.editors.sheets",
        "com.google.android.apps.docs.editors.slides",
        "com.google.android.apps.tasks",
        "com.google.android.apps.classroom",
        "com.google.android.apps.translate",
        "com.google.android.calendar",
        "com.google.android.calculator",
        "com.google.android.deskclock",
        "com.google.android.gm",
        "com.google.android.keep",
        // Microsoft
        "com.microsoft.office.officehubrow",
        "com.microsoft.office.word",
        "com.microsoft.office.excel",
        "com.microsoft.office.powerpoint",
        "com.microsoft.office.onenote",
        "com.microsoft.office.outlook",
        "com.microsoft.skydrive",
        "com.microsoft.teams",
        "com.microsoft.todos",
        // Notes, organisation, lecture de documents
        "notion.id",
        "md.obsidian",
        "com.evernote",
        "com.todoist",
        "com.ticktick.task",
        "com.trello",
        "com.adobe.reader",
        "com.steadfastinnovation.android.projectpapyrus",
        "com.fluidtouch.noteshelf3",
        "cc.forestapp",
        // Apprentissage
        "com.ichi2.anki",
        "com.duolingo",
        "com.quizlet.quizletandroid",
        "org.khanacademy.android",
        // Images de référence pour dessiner, demandé malgré son côté réseau social
        "com.pinterest",
        // Assistants
        "com.anthropic.claude",
        "com.openai.chatgpt",
    )

    private val distractingCategories = setOf(
        ApplicationInfo.CATEGORY_GAME,
        ApplicationInfo.CATEGORY_AUDIO,
        ApplicationInfo.CATEGORY_VIDEO,
        ApplicationInfo.CATEGORY_IMAGE,
        ApplicationInfo.CATEGORY_SOCIAL,
        ApplicationInfo.CATEGORY_NEWS,
    )

    /** Marques reconnues dans le nom ou l'identifiant, espaces et accents ignorés. */
    private val brands = setOf(
        // Apprentissage
        "udemy", "coursera", "openclassrooms", "skillshare", "linkedinlearning", "babbel",
        "busuu", "memrise", "photomath", "geogebra", "wolframalpha", "sololearn", "quizlet",
        "pronote", "moodle", "ankidroid",
        // Création
        "canva", "figma",
        // Documents et notes
        "goodnotes", "noteshelf", "xodo", "wpsoffice", "deepl",
    )

    /** Mots entiers qui signalent une appli d'apprentissage, de création ou un outil. */
    private val usefulWords = setOf(
        "learn", "learning", "education", "educational", "academy", "academie", "cours",
        "courses", "study", "etudes", "revision", "revisions", "math", "maths", "edx",
        "language", "languages", "langues", "dictionary", "dictionnaire", "translate",
        "translator", "traduction", "traducteur",
        "calculator", "calculatrice", "calendar", "calendrier", "agenda", "deskclock", "horloge",
        "note", "notes", "notepad", "todo", "tasks", "taches", "pomodoro", "office", "pdf",
        "scanner", "files", "fichiers", "recorder", "dictaphone",
    )

    /** Applis de dessin : leur temps compte pour le calendrier. */
    private val drawingBrands = setOf(
        "clipstudio", "ibispaint", "krita", "infinitepainter", "medibang", "sketchbook", "artflow", "hipaint",
        "artrage", "penup", "tophatchconcepts", "flipaclip", "tayasui", "pixelstudio", "dotpict",
    )
    private val drawingWords = setOf("paint", "painter", "painting", "drawing", "draw", "dessin", "dessiner", "sketch")

    fun isDistracting(pkg: String) = pkg in distracting

    fun isDrawing(pkg: String, label: String): Boolean {
        val names = listOf(normalize(pkg), normalize(label))
        return names.any { name -> name.replace(Regex("[^a-z0-9]"), "").let { compact -> drawingBrands.any { it in compact } } } ||
            names.flatMap { it.split(Regex("[^a-z0-9]+")) }.any { it in drawingWords }
    }

    private fun normalize(text: String) =
        Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(Regex("\\p{M}"), "")

    fun isProductive(pkg: String, label: String, category: Int, isBrowser: Boolean): Boolean {
        if (pkg in distracting || isBrowser) return false
        if (pkg in productive) return true
        val names = listOf(normalize(pkg), normalize(label))
        val compact = names.map { it.replace(Regex("[^a-z0-9]"), "") }
        if (brands.any { brand -> compact.any { brand in it } }) return true
        // Une appli de dessin peut se déclarer « image » : les mots utiles priment alors.
        if (category in distractingCategories && category != ApplicationInfo.CATEGORY_IMAGE) {
            return drawingBrands.any { brand -> compact.any { brand in it } }
        }
        if (isDrawing(pkg, label)) return true
        if (category == ApplicationInfo.CATEGORY_PRODUCTIVITY) return true
        return names.flatMap { it.split(Regex("[^a-z0-9]+")) }.any { it in usefulWords }
    }
}
