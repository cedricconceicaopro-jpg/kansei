package com.monespace.app

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.withContext
import java.util.UUID

/** Ajout d'images. Continue même si on quitte l'écran : chaque image est enregistrée dès qu'elle est prête. */
object Imports {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val changes = MutableSharedFlow<Unit>(extraBufferCapacity = 1, onBufferOverflow = BufferOverflow.DROP_OLDEST)

    /** Une image vient d'être enregistrée : les écrans ouverts doivent relire les données. */
    val saved: SharedFlow<Unit> = changes

    /** Null si l'image est illisible ou trop lourde : elle ne doit pas faire planter l'écran d'accueil. */
    private suspend fun import(files: DrawingFiles, uri: Uri): String? = withContext(Dispatchers.IO) {
        UUID.randomUUID().toString().takeIf { runCatching { files.import(uri, it) }.isSuccess }
    }

    /** Donne le nombre d'images illisibles. */
    fun references(context: Context, uris: List<Uri>, kind: RefKind): Deferred<Int> {
        val app = context.applicationContext
        return scope.async {
            val files = DrawingFiles(app, DrawingFiles.REFERENCES)
            val store = Store(app)
            uris.count { uri ->
                val id = import(files, uri)
                if (id != null) {
                    store.references = store.references.add(listOf(Reference(id, kind)))
                    changes.emit(Unit)
                }
                id == null
            }
        }
    }

    /** Donne l'id du dessin, null si l'image est illisible. */
    fun drawing(context: Context, uri: Uri, create: (String) -> Drawing): Deferred<String?> {
        val app = context.applicationContext
        return scope.async {
            import(DrawingFiles(app), uri)?.also {
                val store = Store(app)
                store.journal = store.journal.add(create(it))
                changes.emit(Unit)
            }
        }
    }
}
