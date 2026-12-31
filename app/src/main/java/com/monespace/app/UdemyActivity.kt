package com.monespace.app

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView

object UdemySite {
    const val HOME = "https://www.udemy.com/home/my-courses/learning/"

    /** Seules les pages d'Udemy, en connexion sécurisée. */
    fun allows(scheme: String?, host: String?): Boolean {
        val name = host?.lowercase() ?: return false
        return scheme.equals("https", ignoreCase = true) && (name == "udemy.com" || name.endsWith(".udemy.com"))
    }

    /** Identité « version pour ordinateur », comme dans le menu de Chrome. */
    fun desktop(agent: String) = agent
        .replaceFirst(Regex("\\([^)]*\\)"), "(X11; Linux x86_64)")
        .replace("Version/4.0 ", "").replace(" Mobile ", " ")
}

/**
 * Le site d'Udemy en version ordinateur, et rien d'autre : tout lien qui en sort est refusé.
 * Processus et tâche à part : aller lire un code reçu par e-mail ne ferme pas la page.
 */
class UdemyActivity : ComponentActivity() {
    private var web: WebView? = null
    private var full by mutableStateOf<View?>(null)
    private var failed by mutableStateOf(false)
    private var loaded by mutableIntStateOf(0)
    private var address by mutableStateOf("udemy.com")
    private var notice by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(SystemBarStyle.dark(0), SystemBarStyle.dark(0))
        // La fenêtre des leçons utilise déjà le dossier par défaut. Échoue sans gravité s'il est déjà choisi.
        if (Build.VERSION.SDK_INT >= 28) runCatching { WebView.setDataDirectorySuffix("udemy") }
        val view = browser().also { web = it }
        view.loadUrl(UdemySite.HOME)
        setContent {
            SpaceTheme {
                val fullScreen = full
                if (fullScreen != null) {
                    BackHandler { view.webChromeClient?.onHideCustomView() }
                    AndroidView({ fullScreen }, Modifier.fillMaxSize())
                    return@SpaceTheme
                }
                BackHandler { if (view.canGoBack()) view.goBack() else finish() }
                Column(Modifier.fillMaxSize().safeDrawingPadding()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TextButton(onClick = { if (view.canGoBack()) view.goBack() }) { Text("Précédent") }
                        TextButton(onClick = { retry(view) }) { Text("Actualiser") }
                        Text(
                            notice ?: address, Modifier.weight(1f).padding(horizontal = 12.dp),
                            maxLines = 1, overflow = TextOverflow.Ellipsis,
                            color = if (notice == null) MaterialTheme.colorScheme.onSurfaceVariant
                            else MaterialTheme.colorScheme.tertiary,
                        )
                        TextButton(onClick = { view.loadUrl(UdemySite.HOME) }) { Text("Accueil Udemy") }
                        TextButton(onClick = { CoursesActivity.open(this@UdemyActivity) }) { Text("Mes fiches") }
                        Button(onClick = ::finish) { Text("Fermer") }
                    }
                    if (loaded in 1..99) {
                        LinearProgressIndicator({ loaded / 100f }, Modifier.fillMaxWidth(), drawStopIndicator = {})
                    }
                    if (failed) {
                        Column(
                            Modifier.weight(1f).fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text("Udemy ne se charge pas. Vérifie le Wi-Fi.")
                            Button(onClick = { retry(view) }) { Text("Réessayer") }
                        }
                    } else {
                        AndroidView({ view }, Modifier.weight(1f).fillMaxWidth())
                    }
                }
            }
        }
    }

    private fun retry(view: WebView) {
        failed = false
        notice = null
        if (view.url == null) view.loadUrl(UdemySite.HOME) else view.reload()
    }

    private fun allowed(uri: Uri) = UdemySite.allows(uri.scheme, uri.host)

    private fun refuse() {
        notice = "Lien refusé : il sort d'Udemy"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun browser() = WebView(this).apply {
        layoutParams = LayoutParams(MATCH_PARENT, MATCH_PARENT)
        settings.run {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = false
            useWideViewPort = true
            loadWithOverviewMode = true
            builtInZoomControls = true
            displayZoomControls = false
            userAgentString = UdemySite.desktop(userAgentString.orEmpty())
        }
        // Le contrôle anti-robot de la connexion peut en avoir besoin.
        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
        setDownloadListener { _, _, _, _, _ -> notice = "Les téléchargements ne sont pas possibles ici" }
        webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val refused = !allowed(request.url)
                if (refused) refuse()
                return refused
            }

            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                // Un formulaire envoyé ne passe pas par le contrôle ci-dessus.
                if (url != "about:blank" && !allowed(Uri.parse(url))) {
                    view.stopLoading()
                    view.loadUrl(UdemySite.HOME)
                    refuse()
                    return
                }
                failed = false
                notice = null
                address = Uri.parse(url).host ?: address
            }

            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                if (request.isForMainFrame) failed = true
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                finish()
                return true
            }
        }
        webChromeClient = object : WebChromeClient() {
            private var done: CustomViewCallback? = null

            override fun onProgressChanged(view: WebView, newProgress: Int) {
                loaded = newProgress
            }

            /** Lecture des vidéos protégées seulement : ni caméra, ni micro. */
            override fun onPermissionRequest(request: PermissionRequest) {
                val video = PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID
                if (allowed(request.origin) && video in request.resources) request.grant(arrayOf(video)) else request.deny()
            }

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
        // Garde la connexion même si Android arrête l'appli.
        CookieManager.getInstance().flush()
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
        fun open(context: Context) = context.startActivity(
            Intent(context, UdemyActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
