package com.monespace.app

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BlockRulesTest {
    private val userApps = setOf("jeu", "notes", "clavier", "launcher")

    private fun blocks(pkg: String, blocking: Boolean = true) =
        BlockRules.shouldBlock(pkg, blocking, setOf("notes"), setOf("moi", "clavier")) { it in userApps }

    @Test fun `bloque les applis non autorisees et l'ancien accueil`() {
        assertTrue(blocks("jeu"))
        assertTrue(blocks("launcher"))
    }

    @Test fun `laisse passer les applis autorisees et indispensables`() {
        assertFalse(blocks("notes"))
        assertFalse(blocks("moi"))
        assertFalse(blocks("clavier"))
    }

    @Test fun `ignore les composants internes du systeme`() = assertFalse(blocks("systemui"))

    @Test fun `ne bloque rien quand le blocage est coupe`() = assertFalse(blocks("jeu", blocking = false))
}
