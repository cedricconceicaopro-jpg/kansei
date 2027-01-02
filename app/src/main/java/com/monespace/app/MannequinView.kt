package com.monespace.app

import android.graphics.Bitmap
import android.util.LruCache
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin

/** Corps déjà modelés : tourner autour ou revenir à une pose est immédiat. */
object Meshes {
    private val kept = LruCache<Pair<Int, Figure>, Mesh>(8)
    private val one = Mutex()

    suspend fun get(pose: Int, figure: Figure): Mesh = one.withLock {
        val key = pose to figure
        kept.get(key) ?: withContext(Dispatchers.Default) { Body(Poses.all[pose], figure == Figure.WOMAN).mesh() }.also { kept.put(key, it) }
    }
}

/** Image du corps, et sa ligne d'action dans les mêmes coordonnées. */
class Picture(val bitmap: Bitmap, val line: List<Offset>)

/** Dessine le corps avec sa lumière, son ombre et ses lignes de construction. */
object Sculptor {
    private const val DISTANCE = 14f
    private const val FINE = 2
    private val key = v(-.45, .7, .6).unit()
    private val fill = v(.85, .1, .45).unit()
    private val sun = v(-.22, 1, .2)

    fun draw(mesh: Mesh, shot: Shot, width: Int, height: Int): Picture {
        val w = width * FINE
        val h = height * FINE
        val n = mesh.size
        val s = Mesh.STRIDE
        val xs = FloatArray(n); val ys = FloatArray(n); val zs = FloatArray(n)
        val normals = FloatArray(n * 3)
        val from = mesh.points
        var sumX = 0f; var sumZ = 0f
        for (i in 0 until n) {
            val o = i * s
            val p = shot.camera(V(from[o], from[o + 1], from[o + 2]))
            val m = shot.camera(V(from[o + 3], from[o + 4], from[o + 5]))
            xs[i] = p.x; ys[i] = p.y; zs[i] = p.z
            normals[i * 3] = m.x; normals[i * 3 + 1] = m.y; normals[i * 3 + 2] = m.z
            sumX += from[o]; sumZ += from[o + 2]
        }
        // Le sol : un disque, et l'ombre du corps dessus.
        val center = V(sumX / n, mesh.floor, sumZ / n)
        var wide = 1.7f
        for (i in 0 until n) wide = max(wide, V(from[i * s] - center.x, 0f, from[i * s + 2] - center.z).length)
        val disc = List(48) { (2 * PI * it / 48).toFloat().let { t -> shot.camera(center + V(cos(t) * wide, 0f, sin(t) * wide)) } }
        val up = shot.camera(V(0f, 1f, 0f))
        val ground = shot.camera(center)
        fun flatX(p: V) = p.x * DISTANCE / (DISTANCE - p.z)
        fun flatY(p: V) = -p.y * DISTANCE / (DISTANCE - p.z)

        var left = disc.minOf(::flatX); var right = disc.maxOf(::flatX)
        var top = disc.minOf(::flatY); var bottom = disc.maxOf(::flatY)
        for (i in 0 until n) {
            val k = DISTANCE / (DISTANCE - zs[i])
            left = min(left, xs[i] * k); right = max(right, xs[i] * k)
            top = min(top, -ys[i] * k); bottom = max(bottom, -ys[i] * k)
        }
        val scale = min(w / (right - left), h / (bottom - top)) * .95f
        val dx = w / 2f - (left + right) / 2 * scale
        val dy = h / 2f - (top + bottom) / 2 * scale
        fun px(p: V) = flatX(p) * scale + dx
        fun py(p: V) = flatY(p) * scale + dy

        val pixels = IntArray(w * h)
        fun flat(ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float, color: Int, over: Int) =
            triangle(w, h, ax, ay, bx, by, cx, cy) { at, _, _, _ -> if (pixels[at] == over) pixels[at] = color }
        for (i in 0 until 48) {
            val a = disc[i]; val b = disc[(i + 1) % 48]
            flat(px(ground), py(ground), px(a), py(a), px(b), py(b), DISC, 0)
        }
        val slope = sun dot up
        val sx = FloatArray(n); val sy = FloatArray(n)
        for (i in 0 until n) {
            val p = V(xs[i], ys[i], zs[i])
            val q = p - sun * (((p - ground) dot up) / max(slope, .2f))
            sx[i] = px(q); sy[i] = py(q)
            val k = DISTANCE / (DISTANCE - zs[i]) * scale
            xs[i] = xs[i] * k + dx; ys[i] = -ys[i] * k + dy
        }
        val t = mesh.triangles
        for (i in t.indices step 3) flat(sx[t[i]], sy[t[i]], sx[t[i + 1]], sy[t[i + 1]], sx[t[i + 2]], sy[t[i + 2]], SHADE, DISC)

        val depth = FloatArray(w * h) { -99f }
        for (i in t.indices step 3) {
            val a = t[i]; val b = t[i + 1]; val c = t[i + 2]
            triangle(w, h, xs[a], ys[a], xs[b], ys[b], xs[c], ys[c]) { at, ka, kb, kc ->
                val z = zs[a] * ka + zs[b] * kb + zs[c] * kc
                if (z > depth[at]) {
                    depth[at] = z
                    fun mix(field: Int) = from[a * s + field] * ka + from[b * s + field] * kb + from[c * s + field] * kc
                    fun normal(j: Int) = normals[a * 3 + j] * ka + normals[b * 3 + j] * kb + normals[c * 3 + j] * kc
                    pixels[at] = light(V(normal(0), normal(1), normal(2)).unit(), mix(6), mix(7), mix(8), mix(9))
                }
            }
        }
        val j = mesh.joints
        val line = listOf(j.crown, j.neck, j.chest, j.pelvis, j.knee, j.ankle).map(shot::camera).map { Offset(px(it) / FINE, py(it) / FINE) }
        return Picture(shrink(pixels, width, height), line)
    }

    private fun light(n: V, open: Float, middle: Float, eyes: Float, cloth: Float): Int {
        val lit = ((n dot key) + .08f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) * .45f + it * .55f }
        val edge = (1 - n.z.coerceIn(0f, 1f)).pow(3) * .16f
        val tone = (.2f + .1f * (n.y + 1) / 2) * (.45f + .55f * open) + .7f * lit * (.6f + .4f * open) +
            (n dot fill).coerceAtLeast(0f) * .13f * open + edge
        val guide = middle > -WIDTH && middle < WIDTH || eyes > -WIDTH && eyes < WIDTH
        val color = if (guide) GUIDE else if (cloth < 0) CLOTH else SKIN
        fun part(shift: Int) = ((color shr shift and 255) * tone).toInt().coerceIn(0, 255) shl shift
        return 255 shl 24 or part(16) or part(8) or part(0)
    }

    private inline fun triangle(
        w: Int, h: Int, ax: Float, ay: Float, bx: Float, by: Float, cx: Float, cy: Float,
        paint: (at: Int, a: Float, b: Float, c: Float) -> Unit,
    ) {
        val area = (bx - ax) * (cy - ay) - (cx - ax) * (by - ay)
        if (area == 0f) return
        val x0 = max(0, floor(min(ax, min(bx, cx))).toInt())
        val x1 = min(w - 1, ceil(max(ax, max(bx, cx))).toInt())
        val y0 = max(0, floor(min(ay, min(by, cy))).toInt())
        val y1 = min(h - 1, ceil(max(ay, max(by, cy))).toInt())
        for (y in y0..y1) for (x in x0..x1) {
            val b = ((x - ax) * (cy - ay) - (cx - ax) * (y - ay)) / area
            val c = ((bx - ax) * (y - ay) - (x - ax) * (by - ay)) / area
            val a = 1 - b - c
            if (a >= -1e-4f && b >= -1e-4f && c >= -1e-4f) paint(y * w + x, a, b, c)
        }
    }

    /** Moyenne de quatre points : des bords lisses. */
    private fun shrink(from: IntArray, width: Int, height: Int): Bitmap {
        val w = width * FINE
        val out = IntArray(width * height)
        for (y in 0 until height) for (x in 0 until width) {
            var r = 0; var g = 0; var b = 0; var n = 0
            for (k in 0..3) {
                val c = from[(y * 2 + (k shr 1)) * w + x * 2 + (k and 1)]
                if (c != 0) {
                    r += c shr 16 and 255; g += c shr 8 and 255; b += c and 255; n++
                }
            }
            if (n > 0) out[y * width + x] = (255 * n / 4 shl 24) or (r / n shl 16) or (g / n shl 8) or b / n
        }
        return Bitmap.createBitmap(out, width, height, Bitmap.Config.ARGB_8888)
    }

    private const val WIDTH = .017f
    private const val SKIN = 0xF6E3CC
    private const val CLOTH = 0x5F8F92
    private const val GUIDE = 0xC2543F
    private const val DISC = 0xFF1B2732.toInt()
    private const val SHADE = 0xFF0B1117.toInt()
}

/** Une pose. [turn] : on tourne autour en faisant glisser. [line] : montre la ligne d'action. */
@Composable
fun MannequinView(shot: Shot, modifier: Modifier = Modifier, turn: Boolean = false, line: Boolean = false) {
    var seen by remember(shot) { mutableStateOf(shot) }
    var moving by remember { mutableStateOf(false) }
    val drag = if (!turn) Modifier else Modifier.pointerInput(shot) {
        detectDragGestures(onDragStart = { moving = true }, onDragEnd = { moving = false }, onDragCancel = { moving = false }) { change, by ->
            change.consume()
            seen = seen.copy(yaw = seen.yaw + by.x / density * .5f, pitch = (seen.pitch + by.y / density * .3f).coerceIn(-15f, 60f))
        }
    }
    if (shot.figure == Figure.VOLUMES) {
        VolumesView(seen, modifier.then(drag))
        return
    }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var picture by remember(shot) { mutableStateOf<Picture?>(null) }
    LaunchedEffect(shot, size) {
        if (size.width < 8 || size.height < 8) return@LaunchedEffect
        val mesh = Meshes.get(shot.pose, shot.figure)
        // Au-delà, l'œil ne voit plus la différence, mais tourner serait moins fluide.
        val shrink = min(1f, 1000f / max(size.width, size.height))
        // Moins de détails pendant le mouvement, pour que le corps suive le doigt.
        snapshotFlow { seen to moving }.conflate().collect { (view, fast) ->
            val k = if (fast) shrink / 2 else shrink
            picture = withContext(Dispatchers.Default) { Sculptor.draw(mesh, view, (size.width * k).toInt(), (size.height * k).toInt()) }
        }
    }
    val ready = picture != null
    Canvas(modifier.then(drag).onSizeChanged { size = it }.semantics { contentDescription = if (ready) "Modèle" else "Modèle en préparation" }) {
        val shown = picture ?: return@Canvas
        val image = shown.bitmap.asImageBitmap()
        drawImage(image, dstOffset = IntOffset.Zero, dstSize = IntSize(this.size.width.toInt(), this.size.height.toInt()), filterQuality = FilterQuality.Medium)
        if (!line) return@Canvas
        val k = this.size.width / image.width
        val p = shown.line.map { it * k }
        val path = Path().apply {
            moveTo(p[0].x, p[0].y)
            // Une seule courbe souple, sans angle aux articulations.
            for (i in 1 until p.size - 1) {
                val next = if (i == p.size - 2) p[i + 1] else (p[i] + p[i + 1]) / 2f
                quadraticTo(p[i].x, p[i].y, next.x, next.y)
            }
        }
        drawPath(path, Color(0xFFF4C95D), style = Stroke(this.size.minDimension * .012f, cap = StrokeCap.Round))
    }
}
