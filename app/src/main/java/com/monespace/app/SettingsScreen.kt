package com.monespace.app

import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Réglages, accessibles seulement hors d'une séance de blocage. */
/** Choix de l'appli ouverte par « Dessiner ». */
@Composable
fun DrawingAppSection(apps: List<AppInfo>, current: DrawingApp, onChoose: (String) -> Unit) {
    Text("Mon appli de dessin", style = MaterialTheme.typography.titleLarge)
    Text("C'est elle que « Dessiner » ouvre. Le temps passé dans les autres applis de dessin compte aussi, si tu les ouvres depuis Kansei.")
    val known = DrawingApp.among(apps)
    if (known.isEmpty()) DrawingApp().hint?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
    known.forEach { app ->
        val selected = app.pkg == current.pkg
        RadioChoice(app.label, if (selected && !current.ready) "Pas encore autorisée : touche-la pour l'autoriser" else "Installée sur la tablette", selected) {
            onChoose(app.pkg)
        }
    }
    HorizontalDivider()
}

@Composable
fun SettingsScreen(
    lastBackup: LocalDate?,
    onSaved: () -> Unit,
    onRestored: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    top: @Composable () -> Unit = {},
) {
    val context = LocalContext.current
    // Pas celui de l'écran : si une séance démarre pendant une restauration, l'accueil doit quand même être relancé.
    val scope = (context as ComponentActivity).lifecycleScope
    val backup = remember { Backup(context.applicationContext) }
    var working by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var failed by remember { mutableStateOf(false) }
    var chosen by remember { mutableStateOf<Uri?>(null) }

    fun run(label: String, work: () -> Unit, done: () -> Unit) {
        working = label
        message = null
        scope.launch {
            val error = withContext(Dispatchers.IO) { runCatching(work).exceptionOrNull() }
            working = null
            failed = error != null
            if (error == null) done() else message = error.message ?: "Une erreur est survenue."
        }
    }

    val create = rememberLauncherForActivityResult(CreateDocument("application/zip")) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val resolver = context.contentResolver
        run("Sauvegarde en cours", {
            try {
                (resolver.openOutputStream(uri, "wt") ?: throw IOException("Impossible d'écrire à cet endroit.")).use(backup::write)
                // Une sauvegarde illisible serait pire que pas de sauvegarde.
                (resolver.openInputStream(uri) ?: throw IOException("Impossible de relire la sauvegarde.")).use(backup::check)
            } catch (e: Exception) {
                runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                throw e
            }
        }) {
            onSaved()
            message = "Sauvegarde terminée et vérifiée."
        }
    }
    val open = rememberLauncherForActivityResult(OpenDocument()) { chosen = it }

    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Heading("Réglages", "Accueil", onBack)
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            top()
            AiSection()
            HorizontalDivider()
            Text("Mes données", style = MaterialTheme.typography.titleLarge)
            Text(
                "La sauvegarde contient tes mangas, dessins, images, fiches de cours, mémoire, progression et réglages. " +
                    "L'IA locale n'y est pas : elle se télécharge à nouveau. Tes clés API non plus.",
            )
            Text("Garde le fichier ailleurs que sur la tablette, par exemple dans Google Drive ou sur un PC. Il n'est pas chiffré.")
            Text(
                lastBackup?.let { "Dernière sauvegarde : ${it.format(DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.FRENCH))}" }
                    ?: "Aucune sauvegarde pour l'instant.",
                color = MaterialTheme.colorScheme.primary,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { create.launch("Kansei-${LocalDate.now()}.zip") }, enabled = working == null) {
                    Text("Sauvegarder")
                }
                OutlinedButton(onClick = { open.launch(arrayOf("application/zip", "application/octet-stream")) }, enabled = working == null) {
                    Text("Restaurer")
                }
            }
            working?.let {
                Text(it)
                LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            message?.let { Text(it, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary) }
        }
    }
    chosen?.let { uri ->
        AlertDialog(
            onDismissRequest = { chosen = null },
            title = { Text("Remplacer tes données ?") },
            text = { Text("Tout ce qui est dans Kansei aujourd'hui sera remplacé par la sauvegarde. Dans le doute, sauvegarde d'abord.") },
            confirmButton = {
                Button(
                    onClick = {
                        chosen = null
                        run("Restauration en cours", {
                            (context.contentResolver.openInputStream(uri) ?: throw IOException("Ce fichier est introuvable.")).use(backup::restore)
                        }, onRestored)
                    },
                ) { Text("Remplacer") }
            },
            dismissButton = { TextButton(onClick = { chosen = null }) { Text("Annuler") } },
        )
    }
}
