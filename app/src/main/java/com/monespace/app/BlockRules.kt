package com.monespace.app

/** Décision de blocage, sans dépendance à Android pour rester testable. */
object BlockRules {
    /**
     * @param exempt applis indispensables : la nôtre, les claviers, le téléphone, l'horloge
     * @param isUserApp vrai si l'appli a une icône ou est un écran d'accueil. Les
     *   composants internes du système (volume, permissions...) ne sont pas bloqués.
     */
    fun shouldBlock(
        pkg: String,
        blocking: Boolean,
        allowed: Set<String>,
        exempt: Set<String>,
        isUserApp: (String) -> Boolean,
    ): Boolean = blocking && pkg !in exempt && pkg !in allowed && isUserApp(pkg)
}
