package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.YearMonth

/** Un dessin gardé dans le journal. L'image est dans [DrawingFiles], sous le même id. */
data class Drawing(
    val id: String,
    val date: LocalDate,
    val title: String,
    /** Point à retravailler, vide si aucun. */
    val rework: String = "",
    val solved: Boolean = false,
) {
    val toRework: Boolean get() = rework.isNotBlank() && !solved
}

/**
 * Un jour est réussi avec [GOAL_SECONDS] de Clip Studio et au moins une photo ajoutée.
 * Il le reste ensuite, même si la photo est supprimée du journal.
 */
data class Journal(
    /** Du plus ancien au plus récent. */
    val drawings: List<Drawing> = emptyList(),
    /** Secondes passées dans Clip Studio, par jour. */
    val days: Map<LocalDate, Long> = emptyMap(),
    val complete: Set<LocalDate> = emptySet(),
) {
    val toRework: List<Drawing> get() = drawings.filter { it.toRework }

    operator fun get(id: String?) = drawings.firstOrNull { it.id == id }

    fun seconds(day: LocalDate): Long = days[day] ?: 0
    fun enoughTime(day: LocalDate) = seconds(day) >= GOAL_SECONDS
    fun drawingsOn(day: LocalDate) = drawings.filter { it.date == day }
    fun completeIn(month: YearMonth) = complete.count { YearMonth.from(it) == month }

    private fun check(day: LocalDate) =
        if (enoughTime(day) && drawings.any { it.date == day }) copy(complete = complete + day) else this

    fun addTime(day: LocalDate, seconds: Long): Journal =
        if (seconds <= 0) this else copy(days = days + (day to seconds(day) + seconds)).check(day)

    fun add(drawing: Drawing) = copy(drawings = drawings + drawing).check(drawing.date)
    fun update(drawing: Drawing) = copy(drawings = drawings.map { if (it.id == drawing.id) drawing else it })
    fun delete(id: String) = copy(drawings = drawings.filter { it.id != id })

    /** Une photo ajoutée juste après minuit termine la séance de la veille, si elle l'attendait. */
    fun dayForPhoto(now: LocalDateTime): LocalDate {
        val today = now.toLocalDate()
        val yesterday = today.minusDays(1)
        val late = now.hour < 4 && !enoughTime(today) && enoughTime(yesterday) && yesterday !in complete
        return if (late) yesterday else today
    }

    fun toJson(): String = JSONObject()
        .put(
            "drawings",
            JSONArray(
                drawings.map {
                    JSONObject().put("id", it.id).put("date", it.date.toString()).put("title", it.title)
                        .put("rework", it.rework).put("solved", it.solved)
                },
            ),
        )
        .put("days", JSONObject(days.mapKeys { it.key.toString() }))
        .put("complete", JSONArray(complete.map { it.toString() }))
        .toString()

    companion object {
        const val GOAL_SECONDS = 15 * 60L

        fun fromJson(text: String): Journal {
            val root = JSONObject(text)
            val drawings = root.getJSONArray("drawings")
            val days = root.getJSONObject("days")
            // Absent des journaux de la version 0.8 : les jours réussis sont alors recalculés.
            val complete = root.optJSONArray("complete") ?: JSONArray()
            val journal = Journal(
                List(drawings.length()) {
                    drawings.getJSONObject(it).run {
                        Drawing(
                            getString("id"), LocalDate.parse(getString("date")), getString("title"),
                            getString("rework"), getBoolean("solved"),
                        )
                    }
                },
                days.keys().asSequence().associate { LocalDate.parse(it) to days.getLong(it) },
                List(complete.length()) { LocalDate.parse(complete.getString(it)) }.toSet(),
            )
            return journal.days.keys.fold(journal) { j, day -> j.check(day) }
        }
    }
}
