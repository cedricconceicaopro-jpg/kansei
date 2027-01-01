package com.monespace.app

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Choix de l'IA dans les Réglages. Une IA en ligne n'est activée qu'après l'explication et une clé vérifiée. */
@Composable
fun AiSection() {
    val context = LocalContext.current
    val settings = remember { AiSettings(context) }
    var choice by remember { mutableStateOf(settings.load()) }
    var shown by remember { mutableStateOf(choice.provider) }
    // Jamais gardée par Android si l'écran est recréé.
    var key by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun change(new: AiChoice) {
        choice = new
        settings.save(new)
    }

    Text("Intelligence artificielle", style = MaterialTheme.typography.titleLarge)
    RadioChoice("IA locale", "Gemma, sur la tablette. Gratuite, sans Internet, et tes textes n'en sortent pas.", shown == null, !checking) {
        shown = null
        change(choice.copy(provider = null))
    }
    AiProvider.entries.forEach {
        RadioChoice(it.label, it.summary, shown == it, !checking) {
            shown = it
            key = ""
            error = null
        }
    }
    val provider = shown ?: return
    val lockedKey = choice.keys[provider]
    val active = choice.provider == provider

    Column(Modifier.fillMaxWidth().panel(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Avant d'activer", style = MaterialTheme.typography.titleMedium)
        Text(
            "Ce que l'IA doit lire est envoyé à ${provider.company}, l'entreprise qui fait ${provider.label} : tes questions, tes leçons, " +
                "la fiche de ton manga et Ma mémoire. Tes dessins et tes photos ne sont pas envoyés.",
        )
        Text(provider.warning)
        Text("La clé API se crée sur ${provider.site}. Si tu ajoutes une carte, fixe-y une limite de dépenses.")
        Text("Modèle", style = MaterialTheme.typography.titleMedium)
        provider.models.forEach { model ->
            RadioChoice(model.label, model.hint, choice.model(provider) == model, !checking) { change(choice.withModel(provider, model)) }
        }
        if (lockedKey == null) {
            OutlinedTextField(
                key, { key = it.filterNot(Char::isWhitespace).take(300) }, Modifier.fillMaxWidth(),
                label = { Text("Clé API") }, singleLine = true, enabled = !checking,
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrectEnabled = false),
            )
            Text("Elle est chiffrée sur la tablette et n'est jamais dans tes sauvegardes.")
        } else {
            Text(
                if (active) "${provider.label} est activé." else "Ta clé est enregistrée, mais ${provider.label} n'est pas activé.",
                color = MaterialTheme.colorScheme.primary,
            )
        }
        error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
        if (checking) LinearProgressIndicator(Modifier.fillMaxWidth())
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (lockedKey == null) {
                Button(
                    onClick = {
                        checking = true
                        error = null
                        val typed = key
                        val model = choice.model(provider)
                        (context as ComponentActivity).lifecycleScope.launch {
                            val result = withContext(Dispatchers.IO) {
                                runCatching {
                                    provider.brain(typed, model).check()
                                    AiSettings.vault.lock(typed)
                                }
                            }
                            checking = false
                            result.onSuccess {
                                key = ""
                                change(choice.copy(provider = provider, keys = choice.keys + (provider to it)))
                            }.onFailure { error = (it as? AiProblem)?.message ?: "La clé n'a pas pu être enregistrée." }
                        }
                    },
                    enabled = key.isNotEmpty() && !checking,
                ) { Text("Vérifier et activer") }
            } else {
                if (!active) Button(onClick = { change(choice.copy(provider = provider)) }) { Text("Activer ${provider.label}") }
                OutlinedButton(onClick = { change(choice.copy(provider = choice.provider.takeIf { !active }, keys = choice.keys - provider)) }) { Text("Supprimer la clé") }
            }
        }
    }
}

@Composable
internal fun RadioChoice(title: String, detail: String, selected: Boolean, enabled: Boolean = true, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, enabled, Role.RadioButton, onClick).padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        RadioButton(selected, onClick = null, enabled = enabled)
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(detail, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
