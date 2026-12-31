package com.monespace.app

import android.net.Uri
import android.webkit.WebResourceRequest
import android.webkit.WebView
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class UdemyTest {
    @get:Rule val rule = createAndroidComposeRule<UdemyActivity>()

    private fun web() = UdemyActivity::class.java.getDeclaredField("web")
        .apply { isAccessible = true }.get(rule.activity) as WebView

    private fun request(url: String, main: Boolean = true) = object : WebResourceRequest {
        override fun getUrl(): Uri = Uri.parse(url)
        override fun isForMainFrame() = main
        override fun isRedirect() = false
        override fun hasGesture() = true
        override fun getMethod() = "GET"
        override fun getRequestHeaders() = emptyMap<String, String>()
    }

    @Test fun `seul Udemy s'ouvre`() {
        val client = web().webViewClient
        fun refused(url: String) = client.shouldOverrideUrlLoading(web(), request(url))
        assertEquals(UdemySite.HOME, shadowOf(web()).lastLoadedUrl)
        assertFalse(refused("https://www.udemy.com/course/dessin/learn/lecture/1"))
        assertFalse(refused("https://udemy.com/"))
        listOf(
            "https://www.youtube.com/", "https://www.google.com/", "http://www.udemy.com/",
            "https://udemy.com.pirate.fr/", "https://fauxudemy.com/", "https://udemy.com@youtube.com/",
            "intent://youtube.com#Intent;end", "market://details?id=x", "file:///sdcard/x", "javascript:alert(1)",
        ).forEach { assertTrue(it, refused(it)) }
        rule.onNodeWithText("Lien refusé", substring = true).assertExists()
        // Le contrôle anti-robot est un cadre à l'intérieur de la page.
        assertFalse(client.shouldOverrideUrlLoading(web(), request("https://challenges.cloudflare.com/x", main = false)))
        // Page étrangère atteinte par un formulaire : retour à Udemy.
        web().loadUrl("https://www.youtube.com/")
        client.onPageStarted(web(), "https://www.youtube.com/", null)
        assertEquals(UdemySite.HOME, shadowOf(web()).lastLoadedUrl)
        rule.waitForIdle()
        rule.activity.shot("udemy")
    }

    @Test fun `le site recoit l'identite d'un ordinateur`() {
        val phone = "Mozilla/5.0 (Linux; Android 14; TB320FC Build/X; wv) AppleWebKit/537.36 (KHTML, like Gecko) " +
            "Version/4.0 Chrome/140.0.0.0 Mobile Safari/537.36"
        assertEquals(
            "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Safari/537.36",
            UdemySite.desktop(phone),
        )
    }

    @Test fun `le bouton Fermer ferme la fenetre`() {
        rule.onNodeWithText("Fermer").performClick()
        assertTrue(rule.activity.isFinishing)
    }
}
