package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject
import java.time.DayOfWeek
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

/** Séance prévue : chaque semaine aux [days], ou une seule fois à [date]. */
data class Slot(
    val id: String,
    val start: LocalTime,
    val end: LocalTime,
    val days: Set<DayOfWeek> = emptySet(),
    val date: LocalDate? = null,
    val enabled: Boolean = true,
) {
    /** Une fin avant le début veut dire le lendemain matin. */
    val minutes: Int get() = Math.floorMod(Duration.between(start, end).toMinutes(), 24 * 60L).toInt()
    val valid: Boolean get() = minutes in 1..MAX_MINUTES && (days.isNotEmpty() || date != null)

    fun on(day: LocalDate): Session? {
        val planned = if (date != null) day == date else day.dayOfWeek in days
        return if (enabled && valid && planned) day.atTime(start).let { Session(it, it.plusMinutes(minutes.toLong())) } else null
    }

    companion object {
        /** Une erreur de saisie ne doit pas bloquer la tablette toute une journée. */
        const val MAX_MINUTES = 12 * 60
    }
}

/** Un blocage précis, avec son début et sa fin. */
data class Session(val start: LocalDateTime, val end: LocalDateTime) {
    operator fun contains(now: LocalDateTime) = now >= start && now < end
}

data class Schedule(val slots: List<Slot> = emptyList()) {
    private fun around(now: LocalDateTime, days: LongRange) =
        days.flatMap { d -> slots.mapNotNull { it.on(now.toLocalDate().plusDays(d)) } }

    /** Séance en cours. Si plusieurs se chevauchent, celle qui finit en dernier. */
    fun active(now: LocalDateTime): Session? = around(now, -1L..0L).filter { now in it }.maxByOrNull { it.end }

    fun next(now: LocalDateTime): Session? = around(now, 0L..7L).filter { it.start > now }.minByOrNull { it.start }
        ?: slots.filter { it.date != null }.mapNotNull { it.on(it.date!!) }.filter { it.start > now }.minByOrNull { it.start }

    fun save(slot: Slot) = Schedule((slots.filter { it.id != slot.id } + slot).sortedBy { it.start })
    fun delete(id: String) = Schedule(slots.filter { it.id != id })

    /** Retire les séances uniques déjà passées. */
    fun clean(now: LocalDateTime) = Schedule(
        slots.filter { it.date == null || it.date.atTime(it.start).plusMinutes(it.minutes.toLong()) > now },
    )

    fun toJson(): String = JSONArray(
        slots.map {
            JSONObject().put("id", it.id).put("start", it.start.toString()).put("end", it.end.toString())
                .put("days", JSONArray(it.days.map(DayOfWeek::getValue))).put("date", it.date?.toString().orEmpty())
                .put("enabled", it.enabled)
        },
    ).toString()

    companion object {
        fun fromJson(text: String): Schedule {
            val array = JSONArray(text)
            return Schedule(
                List(array.length()) { i ->
                    array.getJSONObject(i).run {
                        val days = getJSONArray("days")
                        Slot(
                            getString("id"), LocalTime.parse(getString("start")), LocalTime.parse(getString("end")),
                            List(days.length()) { DayOfWeek.of(days.getInt(it)) }.toSet(),
                            getString("date").ifEmpty { null }?.let(LocalDate::parse), getBoolean("enabled"),
                        )
                    }
                },
            )
        }
    }
}
