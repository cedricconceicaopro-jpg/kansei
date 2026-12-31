package com.monespace.app

import java.time.LocalDate

/**
 * Échauffement quotidien : des traits, des ovales et des cubes, toujours courts.
 * Les variantes tournent chaque jour, la même combinaison ne revient qu'après 60 jours.
 */
object Warmup {
    private val lines = listOf(
        "Traits : place deux points et relie-les d'un seul geste, 20 fois",
        "Traits : trace 20 lignes parallèles, sans règle",
        "Courbes : trace 15 courbes d'un seul geste, dans les deux sens",
        "Traits : trace une ligne, puis repasse dessus 4 fois. Recommence avec 8 lignes",
        "Traits : 10 lignes qui commencent fines et finissent épaisses, puis 10 à l'inverse",
    )
    private val ovals = listOf(
        "Ovales : 15 cercles, en faisant deux tours sans lever le stylet",
        "Ovales : 15 ovales penchés, de plus en plus aplatis",
        "Ovales : 15 ovales entre deux lignes, sans les dépasser",
        "Œufs : 8 œufs dans des positions différentes, avec la ligne du milieu qui suit le volume",
    )
    private val volumes = listOf(
        "Cubes : 4 cubes vus sous des angles différents",
        "Cylindres : 4 cylindres, debout, couchés et penchés",
        "Cubes : 3 cubes transparents, avec les arêtes cachées visibles",
    )

    fun of(day: LocalDate): Exercise {
        fun List<String>.today() = this[Math.floorMod(day.toEpochDay(), size.toLong()).toInt()]
        return Exercise(
            "echauffement", "Échauffement du jour",
            "Quelques minutes pour réveiller le bras, avant le vrai dessin.",
            listOf(lines.today(), ovals.today(), volumes.today()),
            "Les 3 parties sont faites. Ne cherche pas à faire joli.",
            minutes = 8,
        )
    }
}

/** L'échauffement d'un jour donné. Le lendemain, il repart à zéro. */
data class WarmupState(val day: LocalDate, val attempt: Attempt = Attempt(Warmup.of(day)), val done: Boolean = false) {
    fun on(today: LocalDate) = if (day == today) this else WarmupState(today)
}
