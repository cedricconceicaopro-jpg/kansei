package com.monespace.app

import android.app.ActivityManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Process
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/**
 * Toutes les données de l'utilisateur dans un fichier .zip, sauf l'IA, trop lourde et téléchargeable.
 * La restauration remplace tout, ou ne change rien si le fichier n'est pas complet.
 */
class Backup(private val context: Context) {
    class Refused(message: String) : IOException(message)

    /** Dossiers et fichiers gardés, dans filesDir. Rien d'autre n'est accepté à la restauration. */
    private val folders = listOf("dessins", DrawingFiles.REFERENCES, "cours")
    private val files = listOf("memoire.json", "questions.json", "a_retravailler.json")

    @Suppress("DEPRECATION") // Relit le fichier : l'autre processus a pu l'écrire.
    private fun chats() = context.getSharedPreferences("assistant", Context.MODE_MULTI_PROCESS)
    private fun settings() = context.getSharedPreferences("mon_espace", Context.MODE_PRIVATE)

    fun write(output: OutputStream) {
        ZipOutputStream(output.buffered()).use { zip ->
            var count = 0
            fun entry(name: String, write: () -> Unit) {
                zip.putNextEntry(ZipEntry(name))
                write()
                zip.closeEntry()
            }
            entry(SETTINGS) { zip.write(toJson(settings()) { it !in setOf("drawing_since", "drawing_until", "drawing_out", "reminded") }.toByteArray()) }
            entry(CHATS) { zip.write(toJson(chats()) { it.startsWith(CHAT) }.toByteArray()) }
            val all = folders.flatMap { name ->
                File(context.filesDir, name).listFiles().orEmpty().filter { it.isFile && it.extension != "tmp" }.map { "$name/${it.name}" to it }
            } + files.map { it to File(context.filesDir, it) }.filter { it.second.exists() }
            all.forEach { (name, file) ->
                entry(DATA + name) { file.inputStream().use { it.copyTo(zip) } }
                count++
            }
            // En dernier : son absence révèle un fichier coupé.
            entry(MANIFEST) { zip.write(JSONObject().put("format", FORMAT).put("files", count).toString().toByteArray()) }
        }
    }

    /** Vérifie qu'une sauvegarde est complète, en la lisant en entier. */
    fun check(input: InputStream) {
        val buffer = ByteArray(64 * 1024)
        unpack(input) { _, zip ->
            do { val read = zip.read(buffer) } while (read >= 0)
        }
    }

    private fun unpack(input: InputStream, onFile: (String, ZipInputStream) -> Unit): Map<String, String> {
        val texts = mutableMapOf<String, String>()
        var count = 0
        try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val name = (zip.nextEntry ?: break).name
                    if (name in setOf(MANIFEST, SETTINGS, CHATS)) {
                        texts[name] = zip.readBytes().decodeToString()
                    } else {
                        if (!accepted(name)) throw Refused(NOT_OURS)
                        onFile(name.removePrefix(DATA), zip)
                        count++
                    }
                }
            }
        } catch (e: Refused) {
            throw e
        } catch (e: IOException) {
            throw Refused("Ce fichier est abîmé ou illisible.")
        } catch (e: IllegalArgumentException) {
            throw Refused(NOT_OURS)
        }
        val manifest = texts[MANIFEST]?.let { runCatching { JSONObject(it) }.getOrNull() }
            ?: throw Refused(if (SETTINGS in texts) "Cette sauvegarde est incomplète." else NOT_OURS)
        if (manifest.optInt("format") > FORMAT) throw Refused("Cette sauvegarde vient d'une version plus récente de Kansei.")
        if (manifest.optInt("files", -1) != count || SETTINGS !in texts || CHATS !in texts) throw Refused("Cette sauvegarde est incomplète.")
        return texts
    }

    /** Un nom simple dans un dossier connu : un fichier piégé ne doit pas pouvoir écrire ailleurs. */
    private fun accepted(name: String): Boolean {
        val path = name.removePrefix(DATA).takeIf { it != name } ?: return false
        if (path in files) return true
        val (folder, file) = path.split("/").takeIf { it.size == 2 } ?: return false
        return folder in folders && Regex("[A-Za-z0-9_-]+\\.(jpg|json)").matches(file)
    }

    fun restore(input: InputStream) {
        val fresh = File(context.filesDir, "restauration").apply { deleteRecursively() }
        val old = File(context.filesDir, "avant_restauration").apply { deleteRecursively() }
        try {
            val texts = unpack(input) { name, zip ->
                File(fresh, name).apply { parentFile!!.mkdirs() }.outputStream().use { zip.copyTo(it) }
            }
            // Tout est lu avant de toucher aux données actuelles.
            val settings = parse(texts.getValue(SETTINGS))
            val chats = parse(texts.getValue(CHATS)).filterKeys { it.startsWith(CHAT) }
            stopOthers()
            old.mkdirs()
            val roots = folders + files
            val oldSettings = settings().all.toMap()
            val oldChats = chats().all.toMap()
            try {
                roots.forEach { move(File(context.filesDir, it), File(old, it)) }
                roots.forEach { move(File(fresh, it), File(context.filesDir, it)) }
                apply(settings(), settings) { true }
                apply(chats(), chats) { it.startsWith(CHAT) }
            } catch (e: IOException) {
                roots.forEach {
                    if (File(old, it).exists()) {
                        File(context.filesDir, it).deleteRecursively()
                        File(old, it).renameTo(File(context.filesDir, it))
                    }
                }
                runCatching { apply(settings(), oldSettings) { true } }
                runCatching { apply(chats(), oldChats) { true } }
                throw e
            }
        } finally {
            fresh.deleteRecursively()
            old.deleteRecursively()
        }
    }

    private fun move(from: File, to: File) {
        if (from.exists() && !from.renameTo(to)) throw IOException("La restauration a échoué. Rien n'a été changé.")
    }

    /** L'IA et Udemy gardent des données en mémoire : sans cela, ils pourraient réécrire les anciennes. */
    private fun stopOthers() {
        context.getSystemService(ActivityManager::class.java).runningAppProcesses.orEmpty()
            .filter { it.uid == Process.myUid() && it.pid != Process.myPid() && ':' in it.processName }
            .forEach { Process.killProcess(it.pid) }
    }

    private fun toJson(prefs: SharedPreferences, keep: (String) -> Boolean): String {
        val json = JSONObject()
        prefs.all.filterKeys(keep).forEach { (key, value) ->
            val (type, content) = when (value) {
                is Boolean -> "b" to value
                is Int -> "i" to value
                is Long -> "l" to value
                is Set<*> -> "set" to JSONArray(value)
                is String -> "s" to value
                else -> return@forEach
            }
            json.put(key, JSONObject().put("t", type).put("v", content))
        }
        return json.toString()
    }

    private fun parse(text: String): Map<String, Any> = try {
        val json = JSONObject(text)
        json.keys().asSequence().associateWith { key ->
            json.getJSONObject(key).run {
                when (getString("t")) {
                    "b" -> getBoolean("v")
                    "i" -> getInt("v")
                    "l" -> getLong("v")
                    "set" -> getJSONArray("v").run { List(length(), ::getString).toSet() }
                    else -> getString("v")
                }
            }
        }
    } catch (_: org.json.JSONException) {
        throw Refused("Ce fichier est abîmé ou illisible.")
    }

    @Suppress("UNCHECKED_CAST", "ApplySharedPref") // Écrit tout de suite : l'écran est relancé juste après.
    private fun apply(prefs: SharedPreferences, values: Map<String, Any?>, owned: (String) -> Boolean) {
        val edit = prefs.edit()
        prefs.all.keys.filter(owned).forEach(edit::remove)
        values.forEach { (key, value) ->
            when (value) {
                is Boolean -> edit.putBoolean(key, value)
                is Int -> edit.putInt(key, value)
                is Long -> edit.putLong(key, value)
                is Set<*> -> edit.putStringSet(key, value as Set<String>)
                is String -> edit.putString(key, value)
            }
        }
        if (!edit.commit()) throw IOException("La restauration a échoué. Rien n'a été changé.")
    }

    private companion object {
        const val FORMAT = 1
        const val MANIFEST = "kansei.json"
        const val SETTINGS = "reglages.json"
        const val CHATS = "assistant.json"
        const val DATA = "donnees/"
        const val CHAT = "chat_"
        const val NOT_OURS = "Ce fichier n'est pas une sauvegarde de Kansei."
    }
}
