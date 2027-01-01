package com.monespace.app

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.CheckBox
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.content.res.ResourcesCompat

/**
 * Les cases de l'échauffement, au-dessus de l'appli de dessin.
 * Le service d'accessibilité peut afficher ce panneau sans autre autorisation.
 */
class WarmupPanel(private val service: AccessibilityService) {
    private val store = Store(service)
    private val windows = service.getSystemService(WindowManager::class.java)
    private val density = service.resources.displayMetrics.density
    private var panel: LinearLayout? = null

    /** Séance de dessin pour laquelle le panneau a été fermé avec la croix. */
    private var closedFor = 0L

    /** Place choisie en le déplaçant, gardée jusqu'à l'arrêt du service. */
    private var place: Pair<Int, Int>? = null

    val shown get() = panel != null

    /** Visible seulement pendant un échauffement, et quand l'appli de dessin est devant. */
    fun update(front: String?) {
        val since = store.drawingSince
        val wanted = since > 0 && since != closedFor && store.drawingFor == DrawingFor.WARMUP &&
            front != null && front != service.packageName && Apps.isDrawing(service, front)
        if (wanted && panel == null) show() else if (!wanted) hide()
    }

    fun hide() {
        panel?.let { runCatching { windows.removeView(it) } }
        panel = null
    }

    private fun dp(value: Int) = (value * density).toInt()

    private fun text(content: String, size: Float, bold: Boolean = false) = TextView(service).apply {
        text = content
        textSize = size
        setTextColor(WHITE)
        typeface = ResourcesCompat.getFont(service, if (bold) R.font.zen_bold else R.font.zen_medium)
    }

    private fun button(sign: String, description: String, onClick: () -> Unit) = text(sign, 20f).apply {
        contentDescription = description
        gravity = Gravity.CENTER
        minWidth = dp(44)
        minHeight = dp(44)
        setOnClickListener { onClick() }
    }

    private fun show() {
        val shownAt = SystemClock.uptimeMillis()
        val title = text("", 15f, bold = true).apply { setTextColor(GREEN) }
        val steps = LinearLayout(service).apply { orientation = LinearLayout.VERTICAL }

        fun refresh() {
            val attempt = store.warmup.attempt
            title.text = if (attempt.canFinish) "Fini ! Reviens dans Kansei"
            else "Échauffement ${attempt.checked.size}/${attempt.exercise.steps.size}"
            for (i in 0 until steps.childCount) (steps.getChildAt(i) as CheckBox).isChecked = i in attempt.checked
        }

        store.warmup.attempt.exercise.steps.forEachIndexed { i, step ->
            steps.addView(
                CheckBox(service).apply {
                    text = step
                    textSize = 14f
                    setTextColor(WHITE)
                    typeface = ResourcesCompat.getFont(service, R.font.zen_medium)
                    buttonTintList = ColorStateList.valueOf(GREEN)
                    minHeight = dp(48)
                    setPadding(dp(8), dp(4), 0, dp(4))
                    // Seul un vrai toucher coche. Le clic qui vient d'ouvrir l'appli de dessin ne compte pas.
                    setOnClickListener {
                        val now = store.warmup
                        if (SystemClock.uptimeMillis() - shownAt >= GUARD_MS) store.warmup = now.copy(attempt = now.attempt.toggle(i))
                        refresh()
                    }
                },
            )
        }
        val params = LayoutParams(
            dp(WIDTH), LayoutParams.WRAP_CONTENT, LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // Sans prendre le clavier : les raccourcis de l'appli de dessin marchent toujours.
            LayoutParams.FLAG_NOT_FOCUSABLE or LayoutParams.FLAG_NOT_TOUCH_MODAL, PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val spot = place ?: (service.resources.displayMetrics.widthPixels - dp(WIDTH + 24) to dp(96))
            x = spot.first
            y = spot.second
        }
        val root = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(4), dp(10), dp(8))
            background = GradientDrawable().apply {
                setColor(Color.argb(0xF2, 0x1A, 0x25, 0x2E))
                setStroke(dp(1), Color.argb(0x80, 0x7F, 0xD1, 0xAE))
                cornerRadius = dp(16).toFloat()
            }
        }
        val header = LinearLayout(service).apply {
            gravity = Gravity.CENTER_VERTICAL
            contentDescription = "Déplacer"
            addView(title, LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
            lateinit var fold: TextView
            fold = button("–", "Réduire") {
                val open = steps.visibility != View.VISIBLE
                steps.visibility = if (open) View.VISIBLE else View.GONE
                fold.text = if (open) "–" else "+"
                fold.contentDescription = if (open) "Réduire" else "Agrandir"
            }
            addView(fold)
            addView(button("✕", "Fermer") {
                closedFor = store.drawingSince
                hide()
            })
            drag(this, root, params)
        }
        root.addView(header)
        root.addView(steps)
        refresh()
        // Refusé si Android vient de couper le service : le dessin continue sans panneau.
        if (runCatching { windows.addView(root, params) }.isSuccess) panel = root
    }

    @SuppressLint("ClickableViewAccessibility") // Glisser ne fait que déplacer le panneau.
    private fun drag(header: View, root: View, params: LayoutParams) {
        var startX = 0f
        var startY = 0f
        header.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    startX = event.rawX - params.x
                    startY = event.rawY - params.y
                }
                MotionEvent.ACTION_MOVE -> {
                    val screen = service.resources.displayMetrics
                    params.x = (event.rawX - startX).toInt().coerceIn(0, maxOf(0, screen.widthPixels - root.width))
                    params.y = (event.rawY - startY).toInt().coerceIn(0, maxOf(0, screen.heightPixels - dp(60)))
                    place = params.x to params.y
                    runCatching { windows.updateViewLayout(root, params) }
                }
            }
            true
        }
    }

    private companion object {
        const val WIDTH = 320
        const val GUARD_MS = 800L
        val WHITE = Color.rgb(0xE8, 0xEE, 0xF2)
        val GREEN = Color.rgb(0x7F, 0xD1, 0xAE)
    }
}
