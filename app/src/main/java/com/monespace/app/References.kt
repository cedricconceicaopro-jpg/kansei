package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject

enum class RefKind(val label: String) {
    OBJET("Objets"), CORPS("Corps"), TETE("Têtes"), MAIN("Mains"), DECOR("Lieux")
}

/** Image de référence choisie hors séance. Le fichier porte le même id. */
data class Reference(val id: String, val kind: RefKind)

data class References(val items: List<Reference> = emptyList()) {
    fun of(kind: RefKind) = items.filter { it.kind == kind }
    fun add(new: List<Reference>) = copy(items = items + new)
    fun delete(id: String) = copy(items = items.filter { it.id != id })

    /** Une image au hasard, différente de [current] si possible. */
    fun pick(kind: RefKind, current: String? = null): Reference? {
        val all = of(kind)
        return all.filter { it.id != current }.randomOrNull() ?: all.firstOrNull()
    }

    fun toJson(): String =
        JSONArray(items.map { JSONObject().put("id", it.id).put("kind", it.kind.name) }).toString()

    companion object {
        fun fromJson(text: String): References {
            val array = JSONArray(text)
            return References(
                List(array.length()) {
                    array.getJSONObject(it).run { Reference(getString("id"), RefKind.valueOf(getString("kind"))) }
                },
            )
        }
    }
}

data class Video(val id: String, val title: String, val channel: String)

/** Aides d'un exercice : le type d'image à observer et une courte leçon. */
data class Guide(val kind: RefKind, val video: Video? = null)

object Guides {
    private val head = Video("1EPNYWeEf1U", "La tête sous tous les angles", "Proko")

    // Leçons en anglais, vérifiées dans le lecteur : certaines vidéos, soumises à une limite
    // d'âge, ne se lisent que sur YouTube.
    private val all = mapOf(
        "objet" to Guide(RefKind.OBJET, Video("3uEtdDvK6Xo", "Donner du volume avec des formes simples", "Proko")),
        "baton" to Guide(RefKind.CORPS, Video("8c6Peo0ychw", "Les bases du dessin de gestes", "Steven Michael Hampton")),
        "torse" to Guide(RefKind.CORPS, Video("ud1DlP37Ey0", "Construire le torse avec des boîtes", "Hikaiko")),
        "corps" to Guide(RefKind.CORPS, Video("UBJvcoMuso0", "Le corps en mannequin de boîtes", "Can I Learn To Draw ?")),
        "tete_face" to Guide(RefKind.TETE, head),
        "tete_34" to Guide(RefKind.TETE, head),
        "emotions" to Guide(RefKind.TETE, Video("WcLx7VOXidI", "Un visage manga, 7 expressions", "koizu")),
        "mains" to Guide(RefKind.MAIN, Video("kV2e_v5Pqho", "Dessiner les mains, étape par étape", "Proko")),
        "decor" to Guide(RefKind.DECOR, Video("Ok58EFWIdDQ", "Une pièce avec un point de fuite", "Jescia Hopper")),
    )

    operator fun get(exercise: Exercise): Guide? = all[exercise.id]
}
