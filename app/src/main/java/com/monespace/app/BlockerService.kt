package com.monespace.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.LocalDateTime

/** Appli au premier plan, null si on ne sait pas encore. Jamais enregistrée. */
object Front {
    val app = MutableStateFlow<String?>(null)
}

/** Pendant une séance, ramène à Kansei dès qu'une application non autorisée est au premier plan. */
class BlockerService : AccessibilityService() {
    private val store by lazy { Store(this) }
    private val panel by lazy { WarmupPanel(this) }

    /** Chaque minute et à chaque réveil : une séance peut commencer alors qu'une appli est déjà ouverte. */
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            check()
            Reminder.update(context)
        }
    }

    override fun onServiceConnected() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_TIME_TICK)
            addAction(Intent.ACTION_TIME_CHANGED)
            addAction(Intent.ACTION_TIMEZONE_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        ContextCompat.registerReceiver(this, clock, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        check()
        Reminder.update(this)
    }

    override fun onDestroy() {
        // Le service peut être détruit sans avoir été connecté.
        runCatching { unregisterReceiver(clock) }
        runCatching { panel.hide() }
        Front.app.value = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Une petite fenêtre de Kansei ne remplace pas l'appli de dessin.
        val window: CharSequence? = event.className
        if (window.toString() in floating) return
        // Le panneau de l'échauffement non plus.
        if (pkg == packageName && panel.shown && !window.toString().startsWith("com.monespace.app.")) return
        // Un clavier ou un panneau du système s'affiche par-dessus l'appli, sans la remplacer.
        if (pkg != packageName && (pkg in Apps.keyboards(this) || !Apps.isUserApp(this, pkg))) return
        Front.app.value = pkg
        panel.update(pkg)
        check()
    }

    private fun check() {
        if (store.session(LocalDateTime.now()) == null) return
        val pkg = Front.app.value
        // Revérifié ici : une appli cochée avant l'ajout du filtre (YouTube...) reste bloquée.
        val allowed = store.allowed.filterTo(mutableSetOf()) { it == pkg && Apps.isProductive(this, it) }
        val block = pkg == null || BlockRules.shouldBlock(
            pkg, blocking = true, allowed, Apps.exempt(this),
        ) { Apps.isUserApp(this, it) }
        if (block) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    override fun onInterrupt() = Unit

    private companion object {
        val floating = setOf(FloatingReferenceActivity::class, GestureActivity::class).map { it.java.name }
    }
}
