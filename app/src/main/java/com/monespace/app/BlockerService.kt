package com.monespace.app

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.view.accessibility.AccessibilityEvent

/** Ramène à Kansei dès qu'une application non autorisée passe au premier plan. */
class BlockerService : AccessibilityService() {
    private val store by lazy { Store(this) }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!store.blocking) return
        val pkg = event.packageName?.toString() ?: return
        // Revérifié ici : une appli cochée avant l'ajout du filtre (YouTube...) reste bloquée.
        val allowed = store.allowed.filterTo(mutableSetOf()) { it == pkg && Apps.isProductive(this, it) }
        val block = BlockRules.shouldBlock(
            pkg, blocking = true, allowed, Apps.exempt(this),
        ) { Apps.isUserApp(this, it) }
        if (block) {
            startActivity(
                Intent(this, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
        }
    }

    override fun onInterrupt() = Unit
}
