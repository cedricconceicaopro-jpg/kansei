package com.monespace.app

data class Exercise(
    val id: String,
    val title: String,
    val why: String,
    val steps: List<String>,
    val doneWhen: String,
    val minutes: Int,
)

/**
 * Programme débutant, en deux parcours. Chaque exercice est court et se termine vraiment.
 * Les traits, ovales et cubes sont dans [Warmup]. Les id sont enregistrés : ne pas les changer.
 */
object Program {
    private fun ex(id: String, title: String, minutes: Int, why: String, doneWhen: String, vararg steps: String) =
        Exercise(id, title, why, steps.toList(), doneWhen, minutes)

    val construction = listOf(
        ex("objet", "Un objet en volumes", 20,
            "Tout objet se ramène à des formes simples. C'est le secret pour dessiner en 3D.",
            "L'objet est reconnaissable. Il n'a pas à être beau.",
            "Choisis un objet simple, devant toi ou dans tes images",
            "Ramène-le à des cubes, des cylindres ou des œufs",
            "Ajoute trois détails, puis arrête-toi",
            "Refais-le sans le regarder"),
        ex("baton", "Le corps en mouvement", 20,
            "Une ligne d'action rend une pose vivante avant même les détails.",
            "Tu as 10 bonshommes dans 10 poses.",
            "Trace une grande courbe pour l'élan du corps",
            "Ajoute la tête, le torse, le bassin et les membres en traits",
            "Fais 10 poses, deux minutes chacune au maximum"),
        ex("torse", "Le torse en deux boîtes", 25,
            "Le torse et le bassin s'inclinent l'un par rapport à l'autre. Deux boîtes suffisent à le montrer.",
            "Tu as 4 torses, dont un dessiné sans image.",
            "Choisis une image où l'on voit bien le torse",
            "Trace la ligne du dos, puis une boîte pour le torse et une pour le bassin",
            "Marque la ligne du milieu sur les deux boîtes",
            "Fais 3 torses, puis un quatrième sans image"),
        ex("corps", "Le corps en volumes", 30,
            "Un œuf, des boîtes et des cylindres donnent du poids à tes personnages.",
            "Tu as 4 corps complets, de la tête aux pieds.",
            "Choisis une pose claire dans tes images",
            "Trace la ligne d'action et l'œuf de la tête",
            "Construis le torse et le bassin en boîtes, les membres en cylindres",
            "Fais 3 corps, puis refais le dernier sans l'image"),
        ex("tete_face", "La tête de face", 25,
            "Les lignes de construction évitent les visages de travers.",
            "Tu as 3 têtes avec leurs lignes de construction visibles.",
            "Dessine un cercle, puis ajoute la mâchoire",
            "Trace la ligne du milieu et la ligne des yeux",
            "Place les yeux, le nez, la bouche et les oreilles",
            "Refais une tête deux fois"),
        ex("tete_34", "La tête de trois quarts", 25,
            "C'est l'angle le plus utilisé dans les mangas.",
            "Tu as 3 têtes tournées, d'un côté ou de l'autre.",
            "Dessine un cercle et courbe la ligne du milieu vers un côté",
            "Ajoute la mâchoire et place le visage sur les lignes",
            "Refais-la deux fois, dont une tournée de l'autre côté"),
        ex("emotions", "Quatre émotions", 25,
            "Les sourcils, les yeux et la bouche suffisent à raconter une émotion.",
            "On devine les 4 émotions sans explication.",
            "Prépare 4 têtes simples",
            "Dessine la joie et la colère",
            "Dessine la tristesse et la surprise"),
        ex("mains", "Ta main comme modèle", 30,
            "Tu as toujours un modèle sous les yeux : ta main libre.",
            "Tu as 4 mains sur la page, quel que soit le résultat.",
            "Dessine la paume comme une boîte plate",
            "Ajoute les doigts en petits cylindres",
            "Dessine ta main ouverte, fermée, de côté et tenant un objet"),
        ex("mosha1", "Copie analytique : un visage", 30,
            "Copier en se posant des questions apprend plus que copier à l'identique.",
            "La copie est faite et tu as écrit ta réponse à côté.",
            "Choisis un visage dans un manga que tu aimes",
            "Repère ses formes simples avant de copier",
            "Copie-le en regardant, sans décalquer",
            "Écris à côté : qu'est-ce qui rend ce visage expressif ?"),
        ex("decor", "Un lieu simple", 30,
            "Un décor dit au lecteur où il se trouve.",
            "On reconnaît le lieu.",
            "Trace une ligne d'horizon et un point de fuite",
            "Dessine une pièce avec un sol, deux murs et une porte",
            "Ajoute trois objets"),
    )

    val manga = listOf(
        ex("case1", "Ta première case de manga", 25,
            "Première petite œuvre terminée : une seule case, mais complète.",
            "La case a un cadre, un dessin et un texte.",
            "Trace un cadre",
            "Dessine un objet simple à l'intérieur",
            "Ajoute une bulle ou un bruitage",
            "Exporte l'image : elle est finie"),
        ex("strip3", "Une histoire en 3 cases", 40,
            "Raconter, c'est montrer un changement : avant, pendant, après.",
            "Les 3 cases se comprennent sans ton aide.",
            "Trouve l'idée : quelqu'un veut une chose, puis un problème arrive",
            "Dessine les 3 cases en bonshommes bâtons",
            "Repasse au propre, simplement",
            "Exporte l'image : elle est finie"),
        ex("perso", "Ton premier personnage", 40,
            "Un bon personnage se reconnaît à sa silhouette et à ce qu'il veut.",
            "Ton personnage a un nom, une envie et un dessin en pied.",
            "Écris son nom, ce qu'il veut et ce qui l'en empêche",
            "Dessine 3 petites silhouettes et garde la meilleure",
            "Dessine-le en pied",
            "Dessine son visage avec 2 émotions"),
        ex("mosha2", "Copie analytique : une page", 40,
            "Le découpage guide le regard et donne le rythme.",
            "La page est copiée en croquis et tes 2 réponses sont écrites.",
            "Choisis une page de manga que tu trouves claire",
            "Copie seulement les cadres, les bulles et des bonshommes bâtons",
            "Trace le chemin que suit ton regard",
            "Écris : quelle case est la plus grande, et pourquoi ?"),
        ex("yonkoma", "Un manga en 4 cases", 60,
            "Les 4 temps du kishōtenketsu : introduction, développement, retournement, conclusion.",
            "Les 4 cases sont propres, avec leurs textes.",
            "Écris une phrase pour chacun des 4 temps",
            "Dessine le brouillon des 4 cases",
            "Vérifie que le retournement surprend",
            "Repasse au propre",
            "Exporte l'image : elle est finie"),
        ex("page_name", "Ta première page : le name", 45,
            "Le name est un brouillon de la page. On y règle l'histoire, pas la beauté.",
            "La page se lit du début à la fin, en brouillon.",
            "Reprends ton personnage et écris ce qui lui arrive en 4 phrases",
            "Découpe la page en 4 à 6 cases",
            "Place les bulles avant les personnages",
            "Ajoute les personnages en bonshommes bâtons"),
        ex("page_crayonne", "Ta première page : le crayonné", 60,
            "On construit les personnages sur le name, sans changer l'histoire.",
            "Chaque case a ses personnages construits.",
            "Baisse l'opacité du name et crée un calque au-dessus",
            "Construis les personnages en volumes",
            "Ajoute les visages et un décor dans une case au moins"),
        ex("page_finie", "Ta première page : terminée", 90,
            "Une page finie et imparfaite t'apprend plus qu'une page parfaite abandonnée.",
            "La page est exportée. Tu ne la retouches plus.",
            "Encre les cadres et les bulles",
            "Encre les personnages, puis les décors",
            "Ajoute les noirs, les trames et les textes",
            "Exporte la page : ton premier manga d'une page est fini"),
    )

    val exercises = construction + manga
}

/** Un exercice en train d'être fait, pour la première fois ou à nouveau. */
data class Attempt(
    val exercise: Exercise,
    val checked: Set<Int> = emptySet(),
    val seconds: Long = 0,
) {
    val started: Boolean get() = checked.isNotEmpty() || seconds > 0
    val canFinish: Boolean get() = exercise.steps.indices.all(checked::contains)

    fun toggle(step: Int) = copy(checked = if (step in checked) checked - step else checked + step)

    /** Ajoute un passage dans une appli de dessin, plafonné si la tablette est restée ouverte. */
    fun addDrawing(startMs: Long, endMs: Long) =
        copy(seconds = seconds + runSeconds(startMs, endMs))

    companion object {
        const val MAX_RUN_SECONDS = 2 * 3600L

        fun runSeconds(startMs: Long, endMs: Long) = ((endMs - startMs) / 1000).coerceIn(0, MAX_RUN_SECONDS)
    }
}

enum class Part(val label: String, val exercises: List<Exercise>) {
    CONSTRUCTION("Observation et construction", Program.construction),
    MANGA("Exercices de manga", Program.manga),
}

/** Avancement dans les parcours. On ne passe au suivant qu'une fois l'exercice fini. */
data class Progress(
    val done: Set<String> = emptySet(),
    /** Exercices commencés, par id. */
    val running: Map<String, Attempt> = emptyMap(),
) {
    val finished: List<Exercise> get() = Program.exercises.filter { it.id in done }

    fun attempt(part: Part): Attempt? =
        part.exercises.firstOrNull { it.id !in done }?.let { running[it.id] ?: Attempt(it) }

    fun countDone(part: Part) = part.exercises.count { it.id in done }

    fun update(attempt: Attempt) = copy(running = running + (attempt.exercise.id to attempt))

    fun finish(part: Part): Progress = attempt(part)?.takeIf { it.canFinish }?.exercise?.id
        ?.let { Progress(done + it, running - it) } ?: this
}
