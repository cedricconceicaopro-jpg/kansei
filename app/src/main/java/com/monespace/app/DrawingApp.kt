package com.monespace.app

/** L'appli de dessin ouverte par « Dessiner ». [name] est vide si la tablette n'en a aucune. */
data class DrawingApp(val pkg: String? = null, val name: String = "", val ready: Boolean = false) {
    /** Ce qu'il faut faire pour pouvoir dessiner, null si tout est prêt. */
    val hint: String?
        get() = when {
            ready -> null
            pkg == null -> "Aucune appli de dessin sur la tablette. Installe par exemple Clip Studio Paint, ibis Paint ou Krita."
            else -> "Coche $name dans « Choisir les applis » pour l'ouvrir d'ici."
        }

    companion object {
        fun among(apps: List<AppInfo>) = apps.filter { ProductivityFilter.isDrawing(it.pkg, it.label) }

        /** L'appli choisie dans les Réglages. Sinon une appli déjà autorisée, Clip Studio d'abord. */
        fun find(apps: List<AppInfo>, chosen: String?, allowed: Set<String>): DrawingApp {
            val known = among(apps).sortedByDescending { "clipstudio" in it.pkg }
            val app = known.firstOrNull { it.pkg == chosen } ?: known.firstOrNull { it.pkg in allowed } ?: known.firstOrNull()
            return app?.let { DrawingApp(it.pkg, it.label, it.pkg in allowed) } ?: DrawingApp()
        }
    }
}
