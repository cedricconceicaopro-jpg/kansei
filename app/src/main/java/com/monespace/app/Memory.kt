package com.monespace.app

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.Normalizer
import kotlin.math.ln

/** Une coupure pendant l'écriture ne doit pas abîmer la version précédente. */
internal fun File.writeSafely(text: String) {
    parentFile?.mkdirs()
    val temporary = File(parentFile, "$name.tmp")
    temporary.writeText(text)
    temporary.renameTo(this)
}

/** Ce que l'IA sait de l'utilisateur. Il écrit tout lui-même et peut tout effacer. */
data class Memory(
    val level: String = "",
    val goal: String = "",
    val work: String = "",
    val style: String = "",
    /** Points « à retravailler » notés dans Mes progrès. */
    val rework: List<String> = emptyList(),
) {
    /** Ajouté aux consignes de l'IA. Vide si rien n'est renseigné. */
    fun prompt(): String {
        val lines = listOf(
            "Mon niveau" to level, "Mon objectif" to goal, "Ce que je veux travailler" to work,
            "À retravailler dans mes dessins" to rework.takeLast(3).joinToString(" ; ") { it.take(80) },
            "Comment me répondre" to style,
        ).filter { it.second.isNotBlank() }
        if (lines.isEmpty()) return ""
        return "\n\nCe que je t'ai dit de moi. Tiens-en compte seulement si c'est utile, sans me le répéter :\n" +
            lines.joinToString("\n") { "${it.first} : ${it.second.trim()}" }
    }

    fun toJson(): String = JSONObject().put("level", level).put("goal", goal).put("work", work).put("style", style).toString()

    companion object {
        const val MAX_FIELD = 160
    }
}

/**
 * Deux fichiers, chacun écrit par un seul processus : la mémoire par « Mes cours »,
 * les points à retravailler par l'accueil.
 */
class MemoryFiles(folder: File) {
    private val memory = File(folder, "memoire.json")
    private val rework = File(folder, "a_retravailler.json")
    private val questions = File(folder, "questions.json")

    fun load(): Memory {
        val points = runCatching { JSONArray(rework.readText()).run { List(length(), ::getString) } }.getOrDefault(emptyList())
        return runCatching {
            JSONObject(memory.readText()).run {
                Memory(getString("level"), getString("goal"), getString("work"), getString("style"), points)
            }
        }.getOrDefault(Memory(rework = points))
    }

    fun save(value: Memory) = memory.writeSafely(value.toJson())
    fun saveRework(points: List<String>) = rework.writeSafely(JSONArray(points).toString())

    fun answers(): List<Answer> = runCatching {
        JSONArray(questions.readText()).run {
            List(length()) {
                getJSONObject(it).run {
                    val ids = getJSONArray("sheets")
                    Answer(getString("q"), getString("a"), List(ids.length(), ids::getString))
                }
            }
        }
    }.getOrDefault(emptyList())

    fun saveAnswers(all: List<Answer>) = questions.writeSafely(
        JSONArray(
            all.takeLast(100).map { JSONObject().put("q", it.question).put("a", it.text).put("sheets", JSONArray(it.sheets)) },
        ).toString(),
    )
}

/** Réponse à une question, et les fiches sur lesquelles elle s'appuie. */
data class Answer(val question: String, val text: String, val sheets: List<String> = emptyList())

/** Extrait d'une fiche. */
data class Passage(val sheet: Sheet, val text: String)

/** Retrouve les passages utiles dans les fiches, sans Internet et sans l'IA. */
object Search {
    private const val PASSAGE = 900

    private val ignored = (
        "les des une est que qui quoi dans pour par sur avec sans son ses mon mes ton tes ces cette aux mais donc comme plus " +
            "moins tout tous toute toutes fait faire faut peut peux dois doit etre avoir sont ont elle ils nous vous leur " +
            "comment pourquoi quand quel quelle quels quelles combien explique dire dit parle cours lecon lecons fiche fiches " +
            "dessin dessins dessiner dessine apprendre bien tres aussi alors entre chaque " +
            "the and you for with that this are was not but have has can will your from they what how why when which there " +
            "just like going then than into its all one about get got draw drawing drawings lesson course really want know"
        ).split(" ").toSet()

    private fun stem(word: String) = word.trimEnd('s', 'x').take(6)

    /** Vocabulaire du dessin : les questions sont en français, les leçons souvent en anglais. */
    private val french = (
        "main:hand doigt:finger tete:head visage:face oeil:eye yeux:eye nez:nose bouche:mouth levre:lip oreille:ear " +
            "cheveux:hair cou:neck epaule:shoulder bras:arm coude:elbow poignet:wrist jambe:leg cuisse:thigh genou:knee " +
            "pied:foot dos:back torse:torso buste:torso bassin:pelvis hanche:hip corps:body squelette:skeleton crane:skull " +
            "ombre:shadow lumiere:light couleur:color ligne:line trait:line courbe:curve forme:shape cube:box boite:box " +
            "cylindre:cylinder geste:gesture mouvement:movement equilibre:balance poids:weight vetement:clothes pli:fold " +
            "pinceau:brush brosse:brush calque:layer croquis:sketch esquisse:sketch brouillon:rough brut:rough " +
            "personnage:character decor:background crayon:pencil encre:ink encrage:ink contour:outline erreur:mistake " +
            "exercice:exercise profondeur:depth taille:size valeur:value oeuf:egg colere:anger joie:joy"
        ).pairs()
    private val english = "feet:foot shade:shadow shading:shadow boxes:box inking:ink colour:color cube:box moving:movement".pairs()

    private fun String.pairs() = split(" ").associate { p -> p.split(":").let { stem(it[0]) to stem(it[1]) } }

    private fun words(text: String) = Normalizer.normalize(text.lowercase().replace("œ", "oe"), Normalizer.Form.NFD)
        .replace(Regex("\\p{M}"), "").split(Regex("[^a-z0-9]+"))

    private val englishMarks = setOf("the", "and", "you", "of", "to", "is", "it")
    private val frenchMarks = setOf("le", "la", "les", "et", "de", "des", "un", "une", "est", "du")

    /** Mots utiles, ramenés à une forme commune aux deux langues. */
    fun terms(text: String): List<String> {
        val words = words(text)
        // « main » veut dire « principal » en anglais : on ne traduit pas un texte anglais.
        val inEnglish = words.count { it in englishMarks } > words.count { it in frenchMarks }
        return words.filter { it.length >= 3 && it !in ignored }.map(::stem)
            .map { (if (inEnglish) null else french[it]) ?: english[it] ?: it }
    }

    private fun passages(sheet: Sheet): List<Passage> = buildList {
        if (sheet.summary.isNotBlank()) add(Passage(sheet, sheet.summary.take(1_600)))
        sheet.parts.forEach { add(Passage(sheet, it.take(PASSAGE))) }
        Tutor.split(sheet.text, PASSAGE).forEach { add(Passage(sheet, it)) }
    }

    /**
     * Les meilleurs passages, [budget] caractères au plus. [before] : la question précédente,
     * pour comprendre « et pour les pieds ? ».
     */
    fun find(sheets: List<Sheet>, question: String, before: String = "", budget: Int = 4_200): List<Passage> {
        val wanted = terms(before).associateWith { 0.4 } + terms(question).associateWith { 1.0 }
        if (wanted.isEmpty()) return emptyList()
        // Le titre compte dans chaque passage : il dit souvent mieux que le texte de quoi parle la leçon.
        val all = sheets.flatMap(::passages).map { it to terms(it.text) + terms(it.sheet.title) }
        if (all.isEmpty()) return emptyList()
        val average = all.sumOf { it.second.size }.toDouble() / all.size + 1
        val rarity = wanted.mapValues { (term, _) ->
            val n = all.count { term in it.second }
            ln(1 + (all.size - n + 0.5) / (n + 0.5))
        }
        var left = budget
        return all.map { (passage, terms) ->
            passage to wanted.entries.sumOf { (term, weight) ->
                val count = terms.count { it == term }
                weight * rarity.getValue(term) * count * 2.2 / (count + 1.2 * (0.25 + 0.75 * terms.size / average))
            }
        }.filter { it.second > 0 }.sortedByDescending { it.second }.map { it.first }
            .filter { p -> (p.text.length <= left).also { if (it) left -= p.text.length } }
            .take(6)
    }
}
