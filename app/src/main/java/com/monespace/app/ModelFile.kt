package com.monespace.app

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import java.io.File

sealed interface ModelState {
    data object Absent : ModelState
    data class Downloading(val percent: Int, val waiting: Boolean) : ModelState
    data class Failed(val reason: String) : ModelState
    data object Ready : ModelState
}

/** Télécharge le modèle avec le service d'Android, qui continue en arrière-plan et reprend après coupure. */
class ModelFile(private val context: Context) {
    private val manager = context.getSystemService(DownloadManager::class.java)
    private val prefs = context.getSharedPreferences("assistant", Context.MODE_PRIVATE)
    private val folder: File? get() = context.getExternalFilesDir(null)
    // Android réserve toute la place dès le début : la taille seule ne prouve pas que c'est fini.
    private val partial get() = File(folder, "$NAME.part")
    val file get() = File(folder, NAME)

    /** Prêt aussi quand une IA en ligne est choisie : il n'y a alors rien à télécharger. */
    fun state(): ModelState {
        if (file.exists() || AiSettings(context).load().provider != null) return ModelState.Ready
        val id = prefs.getLong("download", -1)
        if (id < 0) return ModelState.Absent
        manager.query(DownloadManager.Query().setFilterById(id)).use { c ->
            if (c == null || !c.moveToFirst()) {
                forget()
                return ModelState.Absent
            }
            fun long(column: String) = c.getLong(c.getColumnIndexOrThrow(column))
            return when (long(DownloadManager.COLUMN_STATUS).toInt()) {
                DownloadManager.STATUS_SUCCESSFUL -> complete()
                DownloadManager.STATUS_FAILED -> {
                    val reason = long(DownloadManager.COLUMN_REASON).toInt()
                    ModelState.Failed(
                        if (reason == DownloadManager.ERROR_INSUFFICIENT_SPACE) "Il n'y a pas assez de place."
                        else "Le téléchargement a échoué (code $reason).",
                    )
                }
                else -> ModelState.Downloading(
                    (long(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR) * 100 / SIZE).toInt().coerceIn(0, 100),
                    waiting = long(DownloadManager.COLUMN_STATUS).toInt() != DownloadManager.STATUS_RUNNING,
                )
            }
        }
    }

    private fun complete(): ModelState {
        if (partial.length() == SIZE && partial.renameTo(file)) {
            forget()
            return ModelState.Ready
        }
        return ModelState.Failed("Le fichier reçu est incomplet.")
    }

    fun download(): ModelState {
        cancel()
        val space = folder?.usableSpace ?: 0
        if (space < SIZE + MARGIN) {
            return ModelState.Failed("Il faut environ 5 Go libres. Il reste ${space / 1_000_000_000} Go.")
        }
        val request = DownloadManager.Request(Uri.parse(URL))
            .setTitle("Assistant de Kansei")
            .setAllowedOverMetered(false)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE)
            .setDestinationInExternalFilesDir(context, null, partial.name)
        prefs.edit { putLong("download", manager.enqueue(request)) }
        return state()
    }

    fun cancel() {
        val id = prefs.getLong("download", -1)
        if (id >= 0) manager.remove(id)
        partial.delete()
        forget()
    }

    private fun forget() = prefs.edit { remove("download") }

    companion object {
        // Version, taille et adresse issues de la liste officielle de Google AI Edge Gallery.
        const val NAME = "gemma-4-E4B-it.litertlm"
        const val SIZE = 3_659_530_240L
        private const val MARGIN = 1_300_000_000L
        const val URL = "https://huggingface.co/litert-community/gemma-4-E4B-it-litert-lm/resolve/" +
            "28299f30ee4d43294517a4ac93abd6163412f07f/$NAME?download=true"
    }
}
