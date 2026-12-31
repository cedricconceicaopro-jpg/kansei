package com.monespace.app

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/** Vecteur : x vers la gauche du personnage, y vers le haut, z devant lui. */
data class V(val x: Float, val y: Float, val z: Float) {
    operator fun plus(o: V) = V(x + o.x, y + o.y, z + o.z)
    operator fun minus(o: V) = V(x - o.x, y - o.y, z - o.z)
    operator fun times(k: Float) = V(x * k, y * k, z * k)
    infix fun dot(o: V) = x * o.x + y * o.y + z * o.z
    infix fun cross(o: V) = V(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x)
    val length get() = sqrt(this dot this)
    fun unit() = this * (1 / length.coerceAtLeast(1e-6f))
}

private fun v(x: Number, y: Number, z: Number) = V(x.toFloat(), y.toFloat(), z.toFloat())
private fun rad(degrees: Float) = degrees * PI.toFloat() / 180

/** Un membre : direction du haut (bras, cuisse), puis du bas (avant-bras, tibia). */
class Limb(val upper: V, val lower: V)

private fun limb(a: V, b: V) = Limb(a, b)

/** Pose décrite par la direction de chaque partie du corps. */
class Pose(
    val rightArm: Limb,
    val leftArm: Limb,
    val rightLeg: Limb,
    val leftLeg: Limb,
    val hips: V = v(0, 1, 0),
    val spine: V = v(0, 1, 0),
    val head: V = v(0, 1, 0),
    val hipYaw: Float = 0f,
    val chestYaw: Float = 0f,
    val headYaw: Float = 0f,
    /** Hauteur au-dessus du sol. */
    val air: Float = 0f,
)

object Poses {
    private val stand = limb(v(-.1, -1, .03), v(0, -1, -.05))
    private val standLeft = limb(v(.1, -1, .03), v(0, -1, -.05))
    private val guardRight = limb(v(-.4, -.85, .3), v(.25, .75, .6))
    private val guardLeft = limb(v(.4, -.8, .4), v(-.2, .6, .75))

    val all = listOf(
        // Appui sur une jambe, main sur la hanche
        Pose(limb(v(-.25, -1, .05), v(-.05, -1, .25)), limb(v(.8, -.65, -.2), v(-.75, -.55, .3)),
            limb(v(.02, -1, .02), v(-.02, -1, -.05)), limb(v(.3, -1, .3), v(.1, -1, -.15)),
            hips = v(.16, 1, 0), spine = v(-.14, 1, 0), head = v(.1, 1, .05), headYaw = 20f),
        // Course
        Pose(limb(v(-.25, -.55, -.85), v(-.05, -.75, .65)), limb(v(.2, -.65, .75), v(-.25, .65, .7)),
            limb(v(-.1, -.2, 1), v(0, -1, -.2)), limb(v(.05, -.85, -.55), v(0, -.25, -1)),
            hips = v(0, 1, .15), spine = v(0, 1, .35), head = v(0, 1, .2), hipYaw = 12f, chestYaw = -20f, air = .35f),
        // Saut de joie
        Pose(limb(v(-.7, .8, .1), v(-.3, 1, .1)), limb(v(.7, .8, .1), v(.3, 1, 0)),
            limb(v(-.35, -.75, .55), v(-.1, -.55, -.85)), limb(v(.35, -1, -.2), v(.15, -.6, -.8)),
            spine = v(0, 1, -.12), head = v(0, 1, -.25), air = 1.3f),
        // Coup de poing
        Pose(limb(v(.05, .05, 1), v(.1, .05, 1)), limb(v(.55, -.8, -.1), v(-.2, .65, .75)),
            limb(v(-.25, -.8, -.65), v(-.05, -.8, -.55)), limb(v(.2, -.65, .75), v(0, -1, -.05)),
            spine = v(0, 1, .3), hipYaw = 20f, chestYaw = 45f),
        // Coup de pied haut
        Pose(limb(v(-.5, -.6, -.5), v(-.1, .3, .9)), guardLeft,
            limb(v(-.45, .4, .85), v(-.4, .5, .8)), limb(v(.08, -1, 0), v(0, -1, -.05)),
            hips = v(.2, 1, -.25), spine = v(.3, 1, -.3), head = v(.05, 1, .05), hipYaw = -20f),
        // Assis, genoux relevés
        Pose(limb(v(-.15, -.55, .8), v(.5, -.25, .75)), limb(v(.15, -.55, .8), v(-.5, -.25, .75)),
            limb(v(-.12, .6, .75), v(-.02, -.9, .4)), limb(v(.12, .6, .75), v(.02, -.9, .4)),
            hips = v(0, 1, -.2), spine = v(0, 1, .25), head = v(0, 1, .35)),
        // Assis en tailleur
        Pose(limb(v(-.45, -.85, .2), v(.05, -.5, .85)), limb(v(.45, -.85, .2), v(-.05, -.5, .85)),
            limb(v(-.8, .02, .6), v(.95, -.12, .3)), limb(v(.8, .02, .6), v(-.9, -.12, .05)),
            spine = v(0, 1, .05)),
        // À genoux
        Pose(limb(v(-.2, -1, .2), v(.1, -.7, .7)), limb(v(.2, -1, .2), v(-.1, -.7, .7)),
            limb(v(-.15, -.4, .9), v(.05, -.2, -1)), limb(v(.15, -.4, .9), v(-.05, -.2, -1)),
            spine = v(0, 1, .08), head = v(0, 1, .2)),
        // Un genou au sol
        Pose(limb(v(-.35, -1, .05), v(.05, -.9, .4)), limb(v(.2, -.65, .7), v(-.35, -.25, .9)),
            limb(v(-.1, -1, .05), v(0, -.12, -1)), limb(v(.15, -.08, 1), v(0, -1, 0)),
            spine = v(0, 1, .15), chestYaw = 10f),
        // Épée levée
        Pose(limb(v(-.35, .85, .35), v(.4, .75, -.45)), limb(v(.45, .75, .5), v(-.6, .6, -.4)),
            limb(v(-.3, -.8, -.45), v(-.05, -.95, -.35)), limb(v(.25, -.75, .6), v(0, -1, -.05)),
            spine = v(0, 1, -.15), hipYaw = 10f, chestYaw = 10f),
        // Archer
        Pose(limb(v(-.95, .1, -.1), v(.9, .12, .35)), limb(v(1, .08, .1), v(1, .08, .12)),
            limb(v(-.4, -1, 0), v(-.15, -1, 0)), limb(v(.4, -1, .1), v(.15, -1, 0)),
            headYaw = 75f, chestYaw = 5f),
        // Arabesque
        Pose(limb(v(-.8, .1, -.3), v(-.9, .15, -.2)), limb(v(.3, .7, .75), v(.1, .6, .85)),
            limb(v(-.15, -.15, -1), v(-.05, .15, -1)), limb(v(.03, -1, .05), v(0, -1, -.02)),
            hips = v(0, 1, .45), spine = v(0, 1, .1), head = v(0, 1, -.1)),
        // Accroupi, mains au sol
        Pose(limb(v(-.05, -.95, .35), v(.05, -1, .15)), limb(v(.05, -.95, .35), v(-.05, -1, .15)),
            limb(v(-.45, .05, .9), v(.05, -.9, -.45)), limb(v(.45, .05, .9), v(-.05, -.9, -.45)),
            hips = v(0, 1, .5), spine = v(0, .75, .75), head = v(0, 1, .1)),
        // Marche
        Pose(limb(v(-.15, -1, .4), v(-.02, -.85, .6)), limb(v(.15, -1, -.4), v(.05, -1, -.05)),
            limb(v(-.05, -.95, -.35), v(0, -.85, -.55)), limb(v(.05, -.9, .45), v(0, -1, .05)),
            spine = v(0, 1, .06), chestYaw = 12f, hipYaw = -10f),
        // Bras croisés
        Pose(limb(v(-.25, -.95, .3), v(.95, .12, .5)), limb(v(.25, -.95, .3), v(-.95, .02, .65)),
            limb(v(-.22, -1, .02), v(-.05, -1, -.03)), limb(v(.22, -1, .05), v(.08, -1, -.05)),
            spine = v(0, 1, -.06), head = v(.08, 1, 0), headYaw = -15f),
        // Main au menton
        Pose(limb(v(-.15, -.9, .45), v(.35, .85, .4)), limb(v(.2, -.95, .2), v(-.85, -.05, .6)),
            stand, limb(v(.25, -1, .15), v(.05, -1, -.1)),
            hips = v(-.1, 1, 0), spine = v(.08, 1, .05), head = v(.1, 1, .2), headYaw = 20f),
        // Doigt pointé
        Pose(limb(v(-.35, .25, .9), v(-.3, .25, .95)), limb(v(.7, -.7, -.2), v(-.7, -.6, .25)),
            limb(v(-.2, -.85, .45), v(0, -1, -.05)), limb(v(.25, -.95, -.3), v(.05, -.95, -.35)),
            spine = v(0, 1, .12), chestYaw = 25f, headYaw = -10f),
        // Lancer
        Pose(limb(v(-.75, .35, -.55), v(-.1, .85, -.5)), limb(v(.5, .3, .8), v(.3, .35, .9)),
            limb(v(-.2, -.9, -.5), v(0, -.95, -.25)), limb(v(.2, -.3, .95), v(.05, -.75, .65)),
            spine = v(-.1, 1, -.35), hipYaw = -15f, chestYaw = -40f, headYaw = 0f),
        // Étirement sur le côté
        Pose(limb(v(-.75, -.65, 0), v(.75, -.5, .3)), limb(v(.1, 1, .05), v(-.65, .75, .05)),
            limb(v(-.25, -1, 0), v(-.05, -1, 0)), limb(v(.3, -1, 0), v(.1, -1, 0)),
            hips = v(.08, 1, 0), spine = v(-.5, 1, 0), head = v(-.45, 1, 0)),
        // Réception de héros
        Pose(limb(v(-.1, -1, .3), v(.1, -1, .1)), limb(v(.75, .25, -.65), v(.5, .5, -.75)),
            limb(v(-.55, -.45, .55), v(-.1, -.35, -.95)), limb(v(.45, .05, .9), v(.05, -.95, -.1)),
            hips = v(-.1, 1, .5), spine = v(-.15, .7, .75), head = v(0, 1, .2)),
        // Déséquilibre en arrière
        Pose(limb(v(-.8, .35, .35), v(-.6, .55, .6)), limb(v(.85, .15, .3), v(.5, .7, .5)),
            limb(v(-.15, -.5, .85), v(0, -.6, .8)), limb(v(.1, -.95, .3), v(0, -.95, -.3)),
            hips = v(0, 1, -.35), spine = v(0, 1, -.6), head = v(0, 1, .1)),
        // Ramasser un objet
        Pose(limb(v(0, -1, .25), v(.05, -1, .1)), limb(v(.35, -.85, -.35), v(-.1, -.8, .5)),
            limb(v(-.12, -1, .15), v(0, -1, -.15)), limb(v(.15, -.95, .4), v(0, -.95, -.35)),
            hips = v(0, .8, .65), spine = v(0, .3, 1), head = v(0, .55, .9)),
        // Grande fente
        Pose(limb(v(-.35, -.75, -.6), v(-.2, -.6, -.8)), limb(v(.25, .5, .85), v(.1, .55, .85)),
            limb(v(-.15, -.55, -.85), v(0, -.45, -.9)), limb(v(.12, -.3, .95), v(0, -1, -.05)),
            spine = v(0, 1, .35), head = v(0, 1, .05)),
        // Garde de combat
        Pose(guardRight, guardLeft, limb(v(-.4, -.85, -.3), v(-.05, -.9, -.35)), limb(v(.3, -.8, .5), v(.05, -1, -.15)),
            hips = v(0, 1, .08), spine = v(0, 1, .2), hipYaw = -25f, chestYaw = -30f, headYaw = 0f),
        // Appel de la main
        Pose(limb(v(-.7, .7, .1), v(-.1, 1, .15)), limb(v(.2, -1, 0), v(.05, -1, .2)), stand, standLeft,
            hips = v(.06, 1, 0), spine = v(.12, 1, 0), head = v(-.1, 1, 0)),
    )
}

/** Une vue d'une pose. */
data class Shot(val pose: Int, val yaw: Float, val pitch: Float, val mirror: Boolean) {
    companion object {
        /** Série tirée au hasard, mais toujours la même pour un [seed] : aucune pose ne revient avant la fin. */
        fun series(seed: Long, count: Int): List<Shot> {
            val random = Random(seed)
            val order = generateSequence { Poses.all.indices.shuffled(random) }.flatten().take(count)
            return order.map {
                Shot(it, random.nextInt(-160, 161).toFloat(), random.nextInt(-5, 22).toFloat(), random.nextBoolean())
            }.toList()
        }
    }
}

/** Morceau de dessin déjà projeté, du plus loin au plus proche. */
class Piece(val points: List<Offset>, val color: Color, val line: Boolean)

/** Construit le mannequin : œuf pour la tête, boîtes pour le torse et le bassin, cylindres pour les membres. */
class Mannequin(private val shot: Shot) {
    private class Face(val points: List<V>, val color: Color, val line: Boolean = false, val nearer: Float = 0f)

    private val faces = mutableListOf<Face>()
    private val light = v(-.45, .7, .6).unit()

    private class Axes(val side: V, val up: V, val front: V)

    private fun axes(up: V, yaw: Float): Axes {
        val u = up.unit()
        val forward = V(sin(rad(yaw)), 0f, cos(rad(yaw)))
        val front = (forward - u * (forward dot u)).unit()
        return Axes(u cross front, u, front)
    }

    /** Du monde à la caméra, en tournant autour du personnage. */
    private fun camera(p: V): V {
        val x = if (shot.mirror) -p.x else p.x
        val a = rad(shot.yaw)
        val b = rad(shot.pitch)
        val rx = x * cos(a) + p.z * sin(a)
        val rz = -x * sin(a) + p.z * cos(a)
        return V(rx, p.y * cos(b) - rz * sin(b), p.y * sin(b) + rz * cos(b))
    }

    private fun face(points: List<V>, center: V, base: Color) {
        val seen = points.map(::camera)
        val middle = seen.reduce(V::plus) * (1f / seen.size)
        var normal = ((seen[2] - seen[0]) cross (seen[seen.size - 1] - seen[1])).unit()
        if (normal dot (middle - camera(center)) < 0) normal *= -1f
        if (normal.z <= -.05f) return
        val shade = .42f + .58f * (normal dot light).coerceAtLeast(0f)
        faces += Face(seen, Color(base.red * shade, base.green * shade, base.blue * shade))
    }

    private operator fun V.unaryMinus() = this * -1f

    private fun box(c: V, a: Axes, w: Float, h: Float, d: Float, bottom: Float) {
        fun corner(x: Int, y: Int, z: Int): V {
            val k = if (y < 0) bottom else 1f
            return c + a.side * (x * w * k / 2) + a.up * (y * h / 2) + a.front * (z * d * k / 2)
        }
        val s = listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)
        for (k in listOf(-1, 1)) {
            face(s.map { (p, q) -> corner(k, p, q) }, c, BODY)
            face(s.map { (p, q) -> corner(p, k, q) }, c, BODY)
            face(s.map { (p, q) -> corner(p, q, k) }, c, BODY)
        }
        // Ligne du milieu, devant : elle montre l'orientation du volume.
        val top = c + a.up * (h / 2) + a.front * (d / 2)
        val low = c - a.up * (h / 2) + a.front * (d * bottom / 2)
        if (camera(a.front).z > .02f) faces += Face(listOf(camera(low), camera(top)), GUIDE, true, .3f)
    }

    private fun egg(c: V, a: Axes, w: Float, h: Float, d: Float, color: Color) {
        val rows = 8
        val turns = 14
        fun at(i: Int, j: Int): V {
            val p = PI.toFloat() * i / rows
            val t = 2 * PI.toFloat() * j / turns
            return c + a.side * (w * sin(p) * cos(t)) + a.up * (h * cos(p)) + a.front * (d * sin(p) * sin(t))
        }
        for (i in 0 until rows) for (j in 0 until turns) {
            // Aux pôles, deux points se confondent.
            val points = listOf(at(i, j), at(i, j + 1), at(i + 1, j + 1), at(i + 1, j))
            face(if (i == 0) points.drop(1) else if (i == rows - 1) points.dropLast(1) else points, c, color)
        }
    }

    private fun ball(c: V, r: Float) = egg(c, axes(v(0, 1, 0), 0f), r, r, r, JOINT)

    private fun tube(from: V, to: V, r1: Float, r2: Float) {
        val dir = (to - from).unit()
        val side = (dir cross (if (kotlin.math.abs(dir.y) > .9f) v(1, 0, 0) else v(0, 1, 0))).unit()
        val other = dir cross side
        val n = 12
        fun ring(c: V, r: Float, i: Int): V {
            val t = 2 * PI.toFloat() * i / n
            return c + side * (r * cos(t)) + other * (r * sin(t))
        }
        for (i in 0 until n) {
            face(listOf(ring(from, r1, i), ring(from, r1, i + 1), ring(to, r2, i + 1), ring(to, r2, i)), (from + to) * .5f, BODY)
        }
    }

    private fun arm(shoulder: V, limb: Limb): List<V> {
        val elbow = shoulder + limb.upper.unit() * 1.35f
        val wrist = elbow + limb.lower.unit() * 1.15f
        ball(shoulder, .29f)
        tube(shoulder, elbow, .24f, .19f)
        ball(elbow, .2f)
        tube(elbow, wrist, .19f, .13f)
        val dir = limb.lower.unit()
        egg(wrist + dir * .3f, axes(dir, 0f), .17f, .34f, .13f, BODY)
        return listOf(wrist + dir * .64f)
    }

    private fun leg(hip: V, limb: Limb, front: V): List<V> {
        val knee = hip + limb.upper.unit() * 1.9f
        val dir = limb.lower.unit()
        val ankle = knee + dir * 1.8f
        ball(hip, .34f)
        tube(hip, knee, .35f, .25f)
        ball(knee, .26f)
        tube(knee, ankle, .25f, .15f)
        ball(ankle, .16f)
        // Le pied suit le genou ; s'il est derrière, la pointe s'étire.
        val flat = front - dir * (front dot dir)
        val toe = if (dir.y > -.45f) (dir * .8f + v(0, -.35, 0)).unit() else flat.unit()
        val up = if (dir.y > -.45f) (front - toe * (front dot toe)).unit() else -dir
        val sole = ankle + toe * .3f - up * .12f
        box(sole, Axes(up cross toe, up, toe), .36f, .24f, .95f, 1.1f)
        return listOf(ankle - up * .25f, sole + toe * .48f - up * .13f, knee - v(0, .26, 0))
    }

    fun draw(): List<Piece> {
        val pose = Poses.all[shot.pose]
        val hips = axes(pose.hips, pose.hipYaw)
        val chest = axes(pose.spine, pose.chestYaw)
        val head = axes(pose.head, pose.headYaw)
        val pelvis = v(0, 0, 0)
        val waist = pelvis + hips.up * .5f
        val torso = waist + chest.up * 1.05f
        val neck = torso + chest.up * .75f
        val skull = neck + head.up * .85f

        box(pelvis, hips, 1.25f, .85f, .8f, .85f)
        tube(waist - hips.up * .25f, waist + chest.up * .5f, .44f, .48f)
        box(torso, chest, 1.6f, 1.45f, .95f, .78f)
        tube(neck - chest.up * .1f, neck + head.up * .5f, .2f, .19f)
        egg(skull, head, .4f, .54f, .47f, BODY)
        // Ligne des yeux et du milieu du visage
        for (axis in 0..1) for (i in -6..5) {
            fun at(k: Int): V {
                val t = k * PI.toFloat() / 14
                return if (axis == 0) head.side * (.41f * sin(t)) + head.front * (.48f * cos(t))
                else head.up * (.55f * sin(t)) + head.front * (.48f * cos(t))
            }
            if (camera(at(i) + at(i + 1)).z > .05f) {
                faces += Face(listOf(camera(skull + at(i)), camera(skull + at(i + 1))), GUIDE, true, .3f)
            }
        }
        val low = mutableListOf<V>()
        low += arm(torso - chest.side * .95f + chest.up * .5f, pose.rightArm)
        low += arm(torso + chest.side * .95f + chest.up * .5f, pose.leftArm)
        low += leg(pelvis - hips.side * .4f - hips.up * .35f, pose.rightLeg, hips.front)
        low += leg(pelvis + hips.side * .4f - hips.up * .35f, pose.leftLeg, hips.front)
        val floor = minOf(low.minOf { it.y }, pelvis.y - .5f) - pose.air

        val sorted = faces.sortedBy { f -> f.points.map { it.z }.average() + f.nearer }
        val shadow = List(28) {
            val t = 2 * PI.toFloat() * it / 28
            camera(V(1.7f * cos(t), floor, 1.7f * sin(t)))
        }
        return listOf(Piece(shadow.map(::flat), SHADOW, false)) +
            sorted.map { Piece(it.points.map(::flat), it.color, it.line) }
    }

    /** Légère perspective. */
    private fun flat(p: V): Offset = (16f / (16f - p.z)).let { Offset(p.x * it, -p.y * it) }

    private companion object {
        val BODY = Color(0xFFF1E4CF)
        val JOINT = Color(0xFFC9B79C)
        val GUIDE = Color(0xFFC2543F)
        val SHADOW = Color(0xFF172029)
    }
}

@Composable
fun MannequinView(shot: Shot, modifier: Modifier = Modifier) {
    val pieces = remember(shot) { Mannequin(shot).draw() }
    Canvas(modifier) {
        val all = pieces.flatMap { it.points }
        val left = all.minOf { it.x }
        val top = all.minOf { it.y }
        val w = all.maxOf { it.x } - left
        val h = all.maxOf { it.y } - top
        val scale = min(size.width / w, size.height / h) * .9f
        fun place(o: Offset) = Offset(
            (o.x - left - w / 2) * scale + size.width / 2, (o.y - top - h / 2) * scale + size.height / 2,
        )
        pieces.forEach { piece ->
            val points = piece.points.map(::place)
            if (piece.line) {
                drawLine(piece.color, points[0], points[1], .07f * scale, StrokeCap.Round)
            } else {
                val path = Path().apply {
                    moveTo(points[0].x, points[0].y)
                    points.drop(1).forEach { lineTo(it.x, it.y) }
                    close()
                }
                drawPath(path, piece.color)
                // Ferme les fins interstices entre deux facettes.
                drawPath(path, piece.color, style = Stroke(1f))
            }
        }
    }
}
