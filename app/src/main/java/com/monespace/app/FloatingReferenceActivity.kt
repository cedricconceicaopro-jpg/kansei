package com.monespace.app

import android.app.PictureInPictureParams
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.lifecycle.Lifecycle

/**
 * Garde l'image de référence dans une petite fenêtre au-dessus de l'appli de dessin.
 * Dès qu'elle est réduite, l'accueil revient dessous et ouvre l'appli de dessin.
 */
class FloatingReferenceActivity : ComponentActivity() {
    private var asked = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        current = this
        val id = intent.getStringExtra(ID) ?: return finish()
        val files = DrawingFiles(this, DrawingFiles.REFERENCES)
        setContent {
            SpaceTheme { LocalImage(id, files, 1200, "Image de référence", Modifier.fillMaxSize()) }
        }
    }

    override fun onPostResume() {
        super.onPostResume()
        // Agrandie par l'utilisateur, elle reste en grand jusqu'au bouton Retour.
        if (asked) return
        asked = true
        window.decorView.post { if (!shrink()) finish() }
    }

    private fun shrink(): Boolean = try {
        val size = DrawingFiles(this, DrawingFiles.REFERENCES).size(intent.getStringExtra(ID).orEmpty())
        // Android refuse les fenêtres trop allongées.
        val ratio = size?.let { (w, h) -> (w.toFloat() / h).coerceIn(0.45f, 2.3f) } ?: 1f
        enterPictureInPictureMode(
            PictureInPictureParams.Builder().setAspectRatio(Rational((ratio * 1000).toInt(), 1000)).build(),
        )
    } catch (_: IllegalStateException) {
        false
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        // Fenêtre fermée avec la croix.
        if (!isInPictureInPictureMode && !lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) finish()
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }

    companion object {
        private const val ID = "id"
        private var current: FloatingReferenceActivity? = null

        fun supported(context: Context) =
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)

        fun open(context: Context, reference: Reference) {
            close()
            context.startActivity(
                Intent(context, FloatingReferenceActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    .putExtra(ID, reference.id),
            )
        }

        fun close() {
            current?.finish()
        }
    }
}
