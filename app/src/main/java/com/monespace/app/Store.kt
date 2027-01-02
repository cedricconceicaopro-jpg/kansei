package com.monespace.app

import android.content.Context
import androidx.core.content.edit
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime

/** Réglages enregistrés sur la tablette. */
class Store(context: Context) {
    private val prefs = context.getSharedPreferences("mon_espace", Context.MODE_PRIVATE)

    var lastBackup: LocalDate?
        get() = prefs.getString("last_backup", null)?.let(LocalDate::parse)
        set(value) = prefs.edit { putString("last_backup", value?.toString()) }

    var schedule: Schedule
        get() = prefs.getString("schedule", null)?.let(Schedule::fromJson) ?: Schedule()
        set(value) = prefs.edit { putString("schedule", value.toJson()) }

    /** Espace affiché sur l'accueil. */
    var area: Area
        get() = Area.entries.firstOrNull { it.name == prefs.getString("area", null) } ?: Area.MANGA
        set(value) = prefs.edit { putString("area", value.name) }

    /** Début du blocage déjà annoncé par une notification. */
    var reminded: String?
        get() = prefs.getString("reminded", null)
        set(value) {
            if (value != reminded) prefs.edit { putString("reminded", value) }
        }

    /** Un programme d'une version précédente pouvait bloquer la tablette sans fin : les séances en trop sont éteintes. */
    fun repairSchedule() {
        val saved = schedule
        val today = LocalDate.now()
        if (saved.endless(today)) schedule = saved.withFreeTime(today)
    }

    /** Séance de blocage en cours. Rien ne l'arrête avant l'heure de fin. */
    fun session(now: LocalDateTime): Session? = schedule.active(now)

    var allowed: Set<String>
        get() = prefs.getStringSet("allowed", emptySet()).orEmpty().toSet()
        set(value) = prefs.edit { putStringSet("allowed", value) }

    /** Appli de dessin choisie dans les Réglages. Sans choix, [DrawingApp.find] décide. */
    var drawingApp: String?
        get() = prefs.getString("drawing_app", null)
        set(value) = prefs.edit { putString("drawing_app", value) }

    var progress: Progress
        get() {
            val done = prefs.getStringSet("done", emptySet()).orEmpty().toSet()
            val saved = prefs.getString("running", null) ?: return Progress(done, oldAttempt(done))
            val json = JSONObject(saved)
            val running = Program.exercises.filter { json.has(it.id) }.associate { exercise ->
                val item = json.getJSONObject(exercise.id)
                val steps = item.getJSONArray("steps")
                exercise.id to Attempt(exercise, List(steps.length(), steps::getInt).toSet(), item.getLong("seconds"))
            }
            return Progress(done, running)
        }
        set(value) = prefs.edit {
            putStringSet("done", value.done)
            val running = value.running.mapValues { (_, attempt) ->
                JSONObject().put("steps", JSONArray(attempt.checked)).put("seconds", attempt.seconds)
            }
            putString("running", JSONObject(running).toString())
        }

    /** Jusqu'à la version 0.8, un seul exercice était en cours, dans l'ordre [OLD_ORDER]. */
    private fun oldAttempt(done: Set<String>): Map<String, Attempt> {
        val id = OLD_ORDER.firstOrNull { it !in done }
        val exercise = Program.exercises.firstOrNull { it.id == id } ?: return emptyMap()
        val attempt = Attempt(exercise, steps("steps"), prefs.getLong("seconds", 0))
        return if (attempt.started) mapOf(exercise.id to attempt) else emptyMap()
    }

    private fun steps(key: String): Set<Int> =
        prefs.getStringSet(key, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()

    var warmup: WarmupState
        get() {
            val day = prefs.getString("warmup_day", null)?.let(LocalDate::parse) ?: return WarmupState(LocalDate.now())
            val attempt = Attempt(Warmup.of(day), steps("warmup_steps"), prefs.getLong("warmup_seconds", 0))
            return WarmupState(day, attempt, prefs.getBoolean("warmup_done", false))
        }
        set(value) = prefs.edit {
            putString("warmup_day", value.day.toString())
            putStringSet("warmup_steps", value.attempt.checked.map { it.toString() }.toSet())
            putLong("warmup_seconds", value.attempt.seconds)
            putBoolean("warmup_done", value.done)
        }

    var library: Library
        get() = prefs.getString("mangas", null)?.let(Library::fromJson) ?: Library()
        set(value) = prefs.edit { putString("mangas", value.toJson()) }

    /** Exercice refait en ce moment, à part : il ne touche jamais à [progress]. */
    var redo: Attempt?
        get() = Program.exercises.firstOrNull { it.id == prefs.getString("redo_id", null) }?.let {
            Attempt(
                it,
                steps("redo_steps"),
                prefs.getLong("redo_seconds", 0),
            )
        }
        set(value) = prefs.edit {
            putString("redo_id", value?.exercise?.id)
            putStringSet("redo_steps", value?.checked.orEmpty().map { it.toString() }.toSet())
            putLong("redo_seconds", value?.seconds ?: 0)
        }

    fun timesRedone(id: String): Int = prefs.getInt("redone_$id", 0)

    fun countRedone(id: String) = prefs.edit { putInt("redone_$id", timesRedone(id) + 1) }

    var journal: Journal
        get() = prefs.getString("journal", null)?.let(Journal::fromJson) ?: Journal()
        set(value) = prefs.edit { putString("journal", value.toJson()) }

    var references: References
        get() = prefs.getString("references", null)?.let(References::fromJson) ?: References()
        set(value) = prefs.edit { putString("references", value.toJson()) }

    /** Ce que l'on dessine en ce moment. */
    var drawingFor: DrawingFor
        get() = prefs.getString("drawing_for", null)?.let(DrawingFor::valueOf) ?: DrawingFor.SESSION
        set(value) = prefs.edit { putString("drawing_for", value.name) }

    /** Id de l'exercice dessiné, pour [DrawingFor.SESSION]. */
    var drawingExercise: String?
        get() = prefs.getString("drawing_exercise", null)
        set(value) = prefs.edit { putString("drawing_exercise", value) }

    /** Heure de départ vers l'appli de dessin, 0 si aucun dessin en cours. Survit à l'arrêt de l'appli. */
    var drawingSince: Long
        get() = prefs.getLong("drawing_since", 0)
        set(value) = prefs.edit {
            putLong("drawing_since", value)
            remove("drawing_until")
            remove("drawing_out")
        }

    /** L'appli de dessin n'est plus devant, ou l'écran est éteint : le temps ne compte plus, jusqu'à [resumeDrawing]. */
    fun pauseDrawing(now: Long) {
        if (drawingSince > 0 && !prefs.contains("drawing_until")) prefs.edit { putLong("drawing_until", now) }
    }

    /** Retour dans l'appli de dessin : le temps passé ailleurs est mis de côté. */
    fun resumeDrawing(now: Long) {
        if (drawingSince == 0L || !prefs.contains("drawing_until")) return
        val away = (now - prefs.getLong("drawing_until", now)).coerceAtLeast(0)
        prefs.edit {
            putLong("drawing_out", prefs.getLong("drawing_out", 0) + away)
            remove("drawing_until")
        }
    }

    /** Fin du dessin en cours, sans le temps passé ailleurs : [drawingSince] jusqu'ici est le temps vraiment dessiné. */
    fun drawingEnd(now: Long): Long = prefs.getLong("drawing_until", now) - prefs.getLong("drawing_out", 0)

    private companion object {
        val OLD_ORDER = listOf(
            "lignes", "formes", "boites", "objet", "case1",
            "tete_face", "emotions", "tete_34", "mosha1", "strip3",
            "baton", "corps", "mains", "perso", "mosha2",
            "decor", "yonkoma", "page_name", "page_crayonne", "page_finie",
        )
    }
}

/** FREE : appli de dessin ouverte depuis son icône. Les noms sont enregistrés. */
enum class DrawingFor { SESSION, REDO, MANGA, WARMUP, GESTURE, FREE }
