package com.monespace.app

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.accessibility.AccessibilityEvent
import androidx.core.content.ContextCompat
import java.time.LocalDateTime

/** Pendant une séance, ramène à Kansei dès qu'une application non autorisée est au premier plan. */
class BlockerService : AccessibilityService() {
    private val store by lazy { Store(this) }

    /** Dernière appli vue au premier plan, null si on ne sait pas encore. */
    private var front: String? = null

    /** Chaque minute et à chaque réveil : une séance peut commencer alors qu'une appli est déjà ouverte. */
    private val clock = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) = check()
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
    }

    override fun onDestroy() {
        // Le service peut être détruit sans avoir été connecté.
        runCatching { unregisterReceiver(clock) }
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        // Un clavier ou un panneau du système s'affiche par-dessus l'appli, sans la remplacer.
        if (pkg != packageName && (pkg in Apps.keyboards(this) || !Apps.isUserApp(this, pkg))) return
        front = pkg
        check()
    }

    private fun check() {
        if (store.session(LocalDateTime.now()) == null) return
        val pkg = front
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
}
