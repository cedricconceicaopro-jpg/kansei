package com.monespace.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import org.json.JSONObject
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** Chiffre la clé API. */
interface Vault {
    fun lock(text: String): String
    fun unlock(locked: String): String
}

/** Le secret reste dans la puce de sécurité d'Android : le fichier seul ne sert à rien. */
private object KeystoreVault : Vault {
    private const val NAME = "kansei_ia"
    private const val MODE = "AES/GCM/NoPadding"
    private const val IV = 12

    private fun secret(): SecretKey {
        val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (store.getKey(NAME, null) as? SecretKey)?.let { return it }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore").run {
            init(
                KeyGenParameterSpec.Builder(NAME, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build(),
            )
            generateKey()
        }
    }

    override fun lock(text: String): String {
        val cipher = Cipher.getInstance(MODE).apply { init(Cipher.ENCRYPT_MODE, secret()) }
        return Base64.encodeToString(cipher.iv + cipher.doFinal(text.toByteArray()), Base64.NO_WRAP)
    }

    override fun unlock(locked: String): String {
        val bytes = Base64.decode(locked, Base64.NO_WRAP)
        val cipher = Cipher.getInstance(MODE)
        cipher.init(Cipher.DECRYPT_MODE, secret(), GCMParameterSpec(128, bytes, 0, IV))
        return cipher.doFinal(bytes, IV, bytes.size - IV).decodeToString()
    }
}

/** [provider] : l'IA en ligne choisie, null pour l'IA locale. Une clé et un modèle par service. */
data class AiChoice(
    val provider: AiProvider? = null,
    val keys: Map<AiProvider, String> = emptyMap(),
    private val models: Map<AiProvider, String> = emptyMap(),
) {
    /** Un modèle retiré d'une nouvelle version est remplacé par le premier de la liste. */
    fun model(of: AiProvider) = of.models.firstOrNull { it.id == models[of] } ?: of.models.first()
    fun withModel(of: AiProvider, model: AiModel) = copy(models = models + (of to model.id))

    fun toJson(): String = JSONObject().put("provider", provider?.name.orEmpty())
        .put("keys", JSONObject(keys.mapKeys { it.key.name })).put("models", JSONObject(models.mapKeys { it.key.name })).toString()

    companion object {
        fun fromJson(text: String): AiChoice = JSONObject(text).run {
            // Version 1.6 : Claude seulement.
            if (has("online")) {
                val key = getString("key")
                val old = AiProvider.CLAUDE
                return AiChoice(
                    old.takeIf { getBoolean("online") && key.isNotEmpty() },
                    if (key.isEmpty()) emptyMap() else mapOf(old to key),
                    mapOf(old to ClaudeModel.valueOf(getString("model")).id),
                )
            }
            fun read(name: String) = getJSONObject(name).let { map ->
                AiProvider.entries.filter { map.has(it.name) }.associateWith { map.getString(it.name) }
            }
            val keys = read("keys")
            AiChoice(keys.keys.firstOrNull { it.name == getString("provider") }, keys, read("models"))
        }
    }
}

/**
 * Choix de l'IA. Dans un fichier, car l'accueil l'écrit et l'IA, dans un autre processus, le lit.
 * Il n'est pas dans la sauvegarde : celle-ci n'est pas chiffrée.
 */
class AiSettings(context: Context) {
    private val file = File(context.filesDir, FILE)

    fun load(): AiChoice = runCatching { AiChoice.fromJson(file.readText()) }.getOrDefault(AiChoice())
    fun save(choice: AiChoice) = file.writeSafely(choice.toJson())

    companion object {
        const val FILE = "ia.json"

        internal var vault: Vault = KeystoreVault
    }
}

/** L'IA choisie dans les Réglages, relue à chaque demande. */
class ChosenBrain(context: Context, private val local: Brain) : Brain {
    private val settings = AiSettings(context.applicationContext)

    override fun reply(instructions: String, history: List<Line>, message: String): Flow<String> = flow {
        val choice = settings.load()
        val provider = choice.provider
        val brain = if (provider == null) local else {
            val key = runCatching { AiSettings.vault.unlock(choice.keys.getValue(provider)) }
                .getOrElse { throw AiProblem("Ta clé n'est plus lisible. Supprime-la dans les Réglages, puis saisis-la de nouveau.", it) }
            provider.brain(key, choice.model(provider))
        }
        emitAll(brain.reply(instructions, history, message))
    }

    override suspend fun close() = local.close()
}

/** Service en ligne choisi, null avec l'IA locale. */
@Composable
fun rememberOnline(): AiProvider? {
    val settings = AiSettings(LocalContext.current)
    var online by remember { mutableStateOf(settings.load().provider) }
    LifecycleResumeEffect(Unit) {
        online = settings.load().provider
        onPauseOrDispose { }
    }
    return online
}

/** Rappelle que les textes partent sur Internet. Rien avec l'IA locale. */
@Composable
fun OnlineNotice() {
    rememberOnline()?.let {
        Text(
            "${it.label}, en ligne : ce que l'IA lit est envoyé à ${it.company}.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.tertiary,
        )
    }
}
