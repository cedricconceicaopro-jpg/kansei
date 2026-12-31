package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject

/** Question posée pour construire l'histoire. [hints] débloque quand on n'a pas d'idée. */
data class Question(val id: String, val title: String, val help: String, val hints: List<String>)

/** Les id sont enregistrés : ne pas les changer. */
val storyQuestions = listOf(
    Question("hero", "Qui est ton personnage principal ?",
        "Un prénom, un âge et un trait de caractère suffisent.",
        listOf("Quelqu'un de très doué, mais qui a peur d'échouer",
            "Une personne âgée qui recommence tout à zéro",
            "Quelqu'un qui ment tout le temps, mais pour aider",
            "Un animal ou un objet qui pense comme un humain",
            "Quelqu'un qui te ressemble, avec un défaut exagéré")),
    Question("want", "Que veut-il plus que tout, là, maintenant ?",
        "Choisis une chose précise, que l'on peut dessiner.",
        listOf("Récupérer un objet perdu", "Dire quelque chose à quelqu'un avant ce soir",
            "Gagner contre une personne plus forte", "Garder un secret", "Manger le dernier gâteau")),
    Question("obstacle", "Qu'est-ce qui l'en empêche ?",
        "Sans obstacle, il n'y a pas d'histoire.",
        listOf("Son meilleur ami veut la même chose", "Il n'a que dix minutes",
            "Il a promis de ne pas le faire", "Sa propre peur", "Tout le monde le prend pour un autre")),
    Question("place", "Où cela se passe-t-il ?",
        "Un seul lieu est plus facile à dessiner pour commencer.",
        listOf("Une salle de classe vide", "Un toit sous la pluie", "Un petit magasin la nuit",
            "Un train qui ne s'arrête pas", "Ta chambre")),
    Question("ki", "Introduction : comment ça commence ?",
        "Montre le personnage, le lieu et ce qu'il veut.",
        listOf("Commence quand le problème est sur le point d'arriver",
            "Montre d'abord un détail du lieu, puis le personnage",
            "Commence par une phrase étonnante du personnage")),
    Question("sho", "Développement : qu'essaie-t-il de faire ?",
        "Il tente quelque chose et la situation se complique.",
        listOf("Son premier essai aggrave le problème", "Quelqu'un l'aide, mais mal",
            "Il réussit trop facilement, et c'est louche")),
    Question("ten", "Retournement : qu'est-ce qui surprend ?",
        "Un fait nouveau change notre façon de voir l'histoire.",
        listOf("Ce qu'il cherchait était là depuis le début", "L'adversaire avait une bonne raison",
            "Il comprend qu'il voulait autre chose", "Quelqu'un savait tout depuis le début")),
    Question("ketsu", "Conclusion : qu'est-ce qui a changé ?",
        "Compare avec le début : le personnage n'est plus tout à fait le même.",
        listOf("Reprends l'image du début, avec une différence",
            "Il n'obtient pas ce qu'il voulait, mais il sourit", "Termine sur un silence, sans texte")),
    Question("title", "Quel est le titre ?",
        "Un titre provisoire va très bien. Tu pourras le changer.",
        listOf("Le nom du personnage", "L'objet le plus important", "Une phrase dite dans l'histoire")),
)

/** Étapes de chaque page, dans l'ordre. */
val pageSteps = listOf("name", "crayonné", "encrage", "trames")

enum class MangaStatus { IDEA, CURRENT, FINISHED }

data class Manga(
    val id: String,
    val status: MangaStatus = MangaStatus.IDEA,
    val answers: Map<String, String> = emptyMap(),
    /** Nombre d'étapes finies pour chaque page. Vide tant que le manga n'a pas commencé. */
    val pages: List<Int> = emptyList(),
) {
    val title: String
        get() = answers["title"]?.trim().orEmpty().ifEmpty {
            answers["hero"]?.trim().orEmpty().ifEmpty { "Nouvelle idée" }
        }
    val firstUnanswered: Int?
        get() = storyQuestions.indexOfFirst { answers[it.id].isNullOrBlank() }.takeIf { it >= 0 }
    val storyReady: Boolean get() = firstUnanswered == null
    val finishedPages: Int get() = pages.count { it == pageSteps.size }
    val allPagesDone: Boolean get() = pages.isNotEmpty() && finishedPages == pages.size

    /** Une étape sur toutes les pages avant la suivante : tous les names, puis les crayonnés... */
    val nextPage: Int?
        get() = pages.indices.filter { pages[it] < pageSteps.size }.minByOrNull { pages[it] }

    fun answer(id: String, text: String) = copy(answers = answers + (id to text))

    fun movePage(index: Int, delta: Int) = copy(
        pages = pages.mapIndexed { i, n -> if (i == index) (n + delta).coerceIn(0, pageSteps.size) else n },
    )
}

/** Tous les mangas. Garantit la règle : un seul manga en cours à la fois. */
data class Library(val mangas: List<Manga> = emptyList()) {
    val current: Manga? get() = mangas.firstOrNull { it.status == MangaStatus.CURRENT }
    val ideas: List<Manga> get() = mangas.filter { it.status == MangaStatus.IDEA }
    val finished: List<Manga> get() = mangas.filter { it.status == MangaStatus.FINISHED }

    /** 1 page, puis 4, 8 et 16 : on allonge seulement après avoir fini. */
    val advisedLength: Int get() = lengths[finished.size.coerceAtMost(lengths.lastIndex)]

    operator fun get(id: String?) = mangas.firstOrNull { it.id == id }

    fun add(manga: Manga) = copy(mangas = mangas + manga)

    fun update(manga: Manga) = copy(mangas = mangas.map { if (it.id == manga.id) manga else it })

    fun delete(id: String) = copy(mangas = mangas.filter { it.id != id || it.status != MangaStatus.IDEA })

    fun start(id: String, length: Int): Library {
        val manga = this[id] ?: return this
        if (current != null || !manga.storyReady || manga.status != MangaStatus.IDEA) return this
        // Un manga mis de côté reprend avec ses pages déjà avancées.
        val pages = manga.pages.ifEmpty { List(length) { 0 } }
        return update(manga.copy(status = MangaStatus.CURRENT, pages = pages))
    }

    fun setAside(id: String): Library {
        val manga = this[id]?.takeIf { it.status == MangaStatus.CURRENT } ?: return this
        return update(manga.copy(status = MangaStatus.IDEA))
    }

    fun finish(id: String): Library {
        val manga = this[id]?.takeIf { it.status == MangaStatus.CURRENT && it.allPagesDone } ?: return this
        return update(manga.copy(status = MangaStatus.FINISHED))
    }

    fun toJson(): String = JSONArray(
        mangas.map { m ->
            JSONObject()
                .put("id", m.id)
                .put("status", m.status.name)
                .put("answers", JSONObject(m.answers))
                .put("pages", JSONArray(m.pages))
        },
    ).toString()

    companion object {
        val lengths = listOf(1, 4, 8, 16)

        fun fromJson(text: String): Library {
            val array = JSONArray(text)
            return Library(
                List(array.length()) { i ->
                    val o = array.getJSONObject(i)
                    val answers = o.getJSONObject("answers")
                    val pages = o.getJSONArray("pages")
                    Manga(
                        o.getString("id"),
                        MangaStatus.valueOf(o.getString("status")),
                        answers.keys().asSequence().associateWith { answers.getString(it) },
                        List(pages.length()) { pages.getInt(it) },
                    )
                },
            )
        }
    }
}
