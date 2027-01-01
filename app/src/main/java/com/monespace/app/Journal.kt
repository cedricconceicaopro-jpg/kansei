package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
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
 * Un jour est réussi avec [GOAL_SECONDS] dans une appli de dessin. Les photos sont libres.
 */
data class Journal(
    /** Du plus ancien au plus récent. */
    val drawings: List<Drawing> = emptyList(),
    /** Secondes passées dans une appli de dessin, par jour. */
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
        if (enoughTime(day)) copy(complete = complete + day) else this

    fun addTime(day: LocalDate, seconds: Long): Journal =
        if (seconds <= 0) this else copy(days = days + (day to seconds(day) + seconds)).check(day)

    fun add(drawing: Drawing) = copy(drawings = drawings + drawing)
    fun update(drawing: Drawing) = copy(drawings = drawings.map { if (it.id == drawing.id) drawing else it })
    fun delete(id: String) = copy(drawings = drawings.filter { it.id != id })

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
            // Recalculé plus bas : jusqu'à la 1.9.1, une photo était aussi demandée.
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
