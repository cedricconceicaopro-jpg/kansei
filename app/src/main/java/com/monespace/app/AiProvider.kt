package com.monespace.app

data class AiModel(val id: String, val label: String, val hint: String)

/** Services en ligne possibles. Le premier modèle est choisi au départ. */
enum class AiProvider(
    val label: String,
    val company: String,
    val site: String,
    val summary: String,
    /** Affiché avant l'activation. */
    val warning: String,
    val models: List<AiModel>,
) {
    CLAUDE(
        "Claude", "Anthropic", "platform.claude.com",
        "En ligne, avec ta propre clé. Payant selon l'utilisation.",
        "Anthropic peut conserver ces textes : au moins 30 jours avec Opus 5.6. Ses conditions s'appliquent. " +
            "Il faut du crédit sur ton compte : un abonnement Claude ne suffit pas.",
        ClaudeModel.entries.map { AiModel(it.id, it.label, it.hint) },
    ),
    CHATGPT(
        "ChatGPT", "OpenAI", "platform.openai.com",
        "En ligne, avec ta propre clé. Payant selon l'utilisation.",
        "OpenAI garde en général ces textes jusqu'à 30 jours, pour repérer les abus. Ses conditions s'appliquent. " +
            "Il faut du crédit sur ton compte : un abonnement ChatGPT ne suffit pas.",
        listOf(
            AiModel("gpt-6.1-terra", "GPT-6.1 Terra", "Un bon équilibre"),
            AiModel("gpt-6.2-sol", "GPT-6.2 Sol", "Le plus capable des trois, et le plus cher"),
            AiModel("gpt-6-luna", "GPT-6 Luna", "Le moins cher des trois"),
        ),
    );

    fun brain(key: String, model: AiModel): OnlineBrain = when (this) {
        CLAUDE -> ClaudeBrain(key, ClaudeModel.entries.first { it.id == model.id })
        CHATGPT -> OpenAiBrain(key, model)
    }
}

/** Problème expliqué à l'utilisateur. */
open class AiProblem(message: String, cause: Throwable? = null) : java.io.IOException(message, cause)

/** L'IA a refusé : ce qui est déjà écrit ne doit pas être gardé. */
class AiRefusal(who: AiProvider) : AiProblem("${who.label} n'a pas voulu répondre à cette demande. Essaie de la formuler autrement.")

/** Une IA en ligne, avec la clé de l'utilisateur. */
interface OnlineBrain : Brain {
    /** Vérifie la clé sans rien dépenser. Lève [AiProblem] si elle ne convient pas. */
    fun check()

    override suspend fun close() = Unit
}
