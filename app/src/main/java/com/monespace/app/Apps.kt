package com.monespace.app

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.inputmethod.InputMethodManager
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.graphics.drawable.toBitmap
import java.util.concurrent.ConcurrentHashMap

data class AppInfo(val pkg: String, val label: String, val icon: ImageBitmap)

/** Accès aux applications installées et à l'état du système. */
object Apps {
    /** Noms et icônes déjà lus : revenir à l'accueil ne les recharge pas. */
    private val known = ConcurrentHashMap<String, AppInfo>()

    private val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)

    private fun settingsPackage(context: Context): String =
        Intent(Settings.ACTION_SETTINGS).resolveActivity(context.packageManager)?.packageName
            ?: "com.android.settings"

    /** Un navigateur sait ouvrir n'importe quel site, pas seulement le sien. */
    private fun browsers(context: Context): Set<String> =
        context.packageManager.queryIntentActivities(
            Intent(Intent.ACTION_VIEW, Uri.parse("https://exemple.invalid"))
                .addCategory(Intent.CATEGORY_BROWSABLE),
            PackageManager.MATCH_ALL,
        ).mapTo(mutableSetOf()) { it.activityInfo.packageName }

    fun isProductive(context: Context, pkg: String): Boolean = try {
        val pm = context.packageManager
        val info = pm.getApplicationInfo(pkg, 0)
        ProductivityFilter.isProductive(
            pkg, info.loadLabel(pm).toString(), info.category, pkg in browsers(context),
        )
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    fun isDrawing(context: Context, pkg: String): Boolean = try {
        val pm = context.packageManager
        ProductivityFilter.isDrawing(pkg, pm.getApplicationInfo(pkg, 0).loadLabel(pm).toString())
    } catch (_: PackageManager.NameNotFoundException) {
        false
    }

    /** Applis de productivité, sauf la nôtre et les Réglages (qui permettraient de couper le blocage). */
    fun selectable(context: Context): List<AppInfo> {
        val pm = context.packageManager
        val hidden = setOf(context.packageName, settingsPackage(context))
        val browsers = browsers(context)
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0)
            .distinctBy { it.activityInfo.packageName }
            .filter {
                val info = it.activityInfo.applicationInfo
                // Même nom que dans isProductive : la liste et le blocage doivent s'accorder.
                info.packageName !in hidden && ProductivityFilter.isProductive(
                    info.packageName, info.loadLabel(pm).toString(), info.category,
                    info.packageName in browsers,
                )
            }
            .map {
                // Le dossier change à chaque mise à jour de l'appli : l'icône est alors relue.
                known.getOrPut(it.activityInfo.applicationInfo.sourceDir ?: it.activityInfo.packageName) {
                    AppInfo(
                        it.activityInfo.packageName,
                        it.loadLabel(pm).toString(),
                        it.loadIcon(pm).toBitmap(144, 144).asImageBitmap(),
                    )
                }
            }
            .sortedBy { it.label.lowercase() }
    }

    fun launch(context: Context, pkg: String) {
        context.packageManager.getLaunchIntentForPackage(pkg)?.let(context::startActivity)
    }

    private fun otherHomes(context: Context): List<ComponentName> =
        context.packageManager.queryIntentActivities(homeIntent, 0)
            .map { ComponentName(it.activityInfo.packageName, it.activityInfo.name) }
            // Les Réglages déclarent un faux écran d'accueil utilisé pendant le démarrage.
            .filter { it.packageName != context.packageName && it.packageName != settingsPackage(context) }

    /** Faux s'il n'y a pas d'autre écran d'accueil. */
    fun openMainSpace(context: Context): Boolean {
        val home = otherHomes(context).firstOrNull() ?: return false
        context.startActivity(
            Intent(homeIntent).setComponent(home)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_ANIMATION),
        )
        return true
    }

    fun isUserApp(context: Context, pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null ||
            otherHomes(context).any { it.packageName == pkg } ||
            pkg == settingsPackage(context)

    fun keyboards(context: Context): Set<String> =
        context.getSystemService(InputMethodManager::class.java)
            ?.enabledInputMethodList.orEmpty().mapTo(mutableSetOf()) { it.packageName }

    /** L'horloge de la tablette : un réveil qui sonne pendant une séance doit pouvoir être arrêté. */
    private fun clocks(context: Context): Set<String> =
        context.packageManager.queryIntentActivities(Intent(AlarmClock.ACTION_SHOW_ALARMS), 0)
            .map { it.activityInfo.applicationInfo }
            // N'importe quelle appli peut se déclarer horloge : seules celles de la tablette et celle de Google comptent.
            .filter { it.flags and ApplicationInfo.FLAG_SYSTEM != 0 && !ProductivityFilter.isDistracting(it.packageName) }
            .mapTo(mutableSetOf(GOOGLE_CLOCK)) { it.packageName }

    private const val GOOGLE_CLOCK = "com.google.android.deskclock"

    fun exempt(context: Context): Set<String> = buildSet {
        add(context.packageName)
        addAll(keyboards(context))
        addAll(clocks(context))
        context.getSystemService(TelecomManager::class.java)
            ?.defaultDialerPackage?.let(::add)
    }

    fun isDefaultHome(context: Context): Boolean =
        context.packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName == context.packageName

    fun isServiceEnabled(context: Context): Boolean {
        val mine = ComponentName(context, BlockerService::class.java)
        return Settings.Secure.getString(
            context.contentResolver, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty().split(':').any { ComponentName.unflattenFromString(it) == mine }
    }
}
