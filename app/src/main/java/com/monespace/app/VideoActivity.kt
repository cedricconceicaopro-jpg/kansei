package com.monespace.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup.LayoutParams
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Une seule leçon YouTube, sans l'accueil ni la recherche : tout lien qui en sort est refusé.
 * Processus séparé : un souci du lecteur ne doit pas couper le blocage.
 */
class VideoActivity : ComponentActivity() {
    private var web: WebView? = null
    private var full by mutableStateOf<View?>(null)
    private var failed by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        val id = intent.getStringExtra(ID) ?: return finish()
        val view = player(id).also { web = it }
        load(id)
        setContent {
            SpaceTheme {
                val fullScreen = full
                if (fullScreen != null) {
                    BackHandler { view.webChromeClient?.onHideCustomView() }
                    AndroidView({ fullScreen }, Modifier.fillMaxSize())
                    return@SpaceTheme
                }
                Column(
                    Modifier.fillMaxSize().safeDrawingPadding().padding(32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Heading(intent.getStringExtra(TITLE).orEmpty(), "Retour à l'exercice", ::finish)
                    if (failed) {
                        Text("La vidéo ne se charge pas. Vérifie le Wi-Fi.")
                        Button(onClick = { load(id) }) { Text("Réessayer") }
                    } else {
                        AndroidView({ view }, Modifier.weight(1f).fillMaxWidth())
                        Text(
                            "Vidéo de ${intent.getStringExtra(CHANNEL)}, sur YouTube. " +
                                "Regarde une fois, puis va dessiner.",
                            Modifier.align(Alignment.CenterHorizontally),
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }

    private fun load(id: String) {
        failed = false
        // YouTube demande que l'appli s'identifie par cette adresse.
        web?.loadDataWithBaseURL("https://$packageName", page(id), "text/html", "utf-8", null)
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun player(id: String) = WebView(this).apply {
        layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT)
        setBackgroundColor(0)
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.allowFileAccess = false
        webViewClient = object : WebViewClient() {
            // Les suggestions et le logo YouTube mèneraient ailleurs que cette leçon.
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest) =
                request.isForMainFrame || request.url.path != "/embed/$id"

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.url.path?.startsWith("/embed/") == true) failed = true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish()
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            private var done: CustomViewCallback? = null

            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                done = callback
                full = view
            }

            override fun onHideCustomView() {
                full = null
                done?.onCustomViewHidden()
                done = null
            }
        }
    }

    override fun onPause() {
        web?.onPause()
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        web?.onResume()
    }

    override fun onDestroy() {
        web?.destroy()
        web = null
        super.onDestroy()
    }

    companion object {
        private const val ID = "id"
        private const val TITLE = "title"
        private const val CHANNEL = "channel"

        fun intent(context: Context, video: Video): Intent = Intent(context, VideoActivity::class.java)
            .putExtra(ID, video.id).putExtra(TITLE, video.title).putExtra(CHANNEL, video.channel)

        internal fun page(id: String) = """
            <!DOCTYPE html><html><head><meta name="viewport" content="width=device-width">
            <meta name="referrer" content="strict-origin-when-cross-origin">
            <style>html,body,iframe{margin:0;width:100%;height:100%;border:0;background:#101820}</style></head>
            <body><iframe src="https://www.youtube.com/embed/$id?rel=0&playsinline=1&hl=fr&cc_load_policy=1&cc_lang_pref=fr"
            allow="autoplay; encrypted-media; fullscreen" allowfullscreen></iframe></body></html>
        """.trimIndent()
    }
}
