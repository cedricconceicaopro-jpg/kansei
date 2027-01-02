package com.monespace.app

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sqrt

/** Points importants du corps, pour la ligne d'action. */
class Joints(val crown: V, val neck: V, val chest: V, val pelvis: V, val knee: V, val ankle: V)

/** Surface du corps. Pour chaque point : position, normale, creux, ligne du milieu, ligne des yeux, tenue. */
class Mesh(val points: FloatArray, val triangles: IntArray, val floor: Float, val joints: Joints) {
    val size get() = points.size / STRIDE

    companion object { const val STRIDE = 10 }
}

/**
 * Corps modelé comme de l'argile : des os et des muscles simples, fondus les uns dans les autres.
 * Les membres ne se collent qu'à leur articulation, jamais à un corps qu'ils touchent.
 */
class Body(private val pose: Pose, private val woman: Boolean) {
    private abstract class Part { abstract fun distance(x: Float, y: Float, z: Float): Float }

    private class Egg(val c: V, val a: Axes, val rx: Float, val ry: Float, val rz: Float) : Part() {
        override fun distance(x: Float, y: Float, z: Float): Float {
            val dx = x - c.x; val dy = y - c.y; val dz = z - c.z
            val px = (dx * a.side.x + dy * a.side.y + dz * a.side.z) / rx
            val py = (dx * a.up.x + dy * a.up.y + dz * a.up.z) / ry
            val pz = (dx * a.front.x + dy * a.front.y + dz * a.front.z) / rz
            val k = sqrt(px * px + py * py + pz * pz)
            if (k < 1e-4f) return -min(rx, min(ry, rz))
            val qx = px / rx; val qy = py / ry; val qz = pz / rz
            return k * (k - 1) / sqrt(qx * qx + qy * qy + qz * qz)
        }
    }

    private class Bone(val from: V, to: V, val r1: Float, val r2: Float) : Part() {
        val d = to - from
        val inv = 1 / (d dot d)
        override fun distance(x: Float, y: Float, z: Float): Float {
            val px = x - from.x; val py = y - from.y; val pz = z - from.z
            val t = ((px * d.x + py * d.y + pz * d.z) * inv).coerceIn(0f, 1f)
            val qx = px - d.x * t; val qy = py - d.y * t; val qz = pz - d.z * t
            return sqrt(qx * qx + qy * qy + qz * qz) - r1 - (r2 - r1) * t
        }
    }

    /** [joint] : là où ce groupe se fond dans le torse. */
    private class Group(val blend: Float, val joint: V, val parts: List<Part>, val middle: V, val reach: Float) {
        fun distance(x: Float, y: Float, z: Float): Float {
            val dx = x - middle.x; val dy = y - middle.y; val dz = z - middle.z
            // Loin du groupe, inutile de tout calculer.
            val far = sqrt(dx * dx + dy * dy + dz * dz) - reach
            if (far > .7f) return far
            var value = 9f
            for (part in parts) value = blend(value, part.distance(x, y, z), blend)
            return value
        }
    }

    private val hips = axes(pose.hips, pose.hipYaw)
    private val chest = axes(pose.spine, pose.chestYaw)
    private val head = axes(pose.head, pose.headYaw)
    private val pelvis = V(0f, 0f, 0f)
    private val torso = pelvis + hips.up * .5f + chest.up * 1.05f
    private val neck = torso + chest.up * .75f
    private val skull = neck + head.up * .85f
    private val shoulder = if (woman) .76f else .9f
    private val limbs = if (woman) .87f else 1f
    private val rightShoulder = torso - chest.side * shoulder + chest.up * .46f
    private val leftShoulder = torso + chest.side * shoulder + chest.up * .46f
    private val rightHip = pelvis - hips.side * .4f - hips.up * .35f
    private val leftHip = pelvis + hips.side * .4f - hips.up * .35f

    private val trunk = Group(.17f, pelvis, trunk(), (pelvis + neck) * .5f, 1.9f)
    private val others = listOf(
        Group(.07f, neck, head(), skull, 1.15f),
        arm(rightShoulder, pose.rightArm, -1f), arm(leftShoulder, pose.leftArm, 1f),
        leg(rightHip, pose.rightLeg), leg(leftHip, pose.leftLeg),
    )

    private fun at(o: V, a: Axes, x: Float, y: Float, z: Float) = o + a.side * x + a.up * y + a.front * z

    private fun trunk(): List<Part> = buildList {
        val belly = (pelvis + torso) * .5f
        val spine = axes(torso - pelvis, (pose.hipYaw + pose.chestYaw) / 2)
        for (s in listOf(-1f, 1f)) {
            add(Bone(at(neck, chest, .1f * s, .12f, -.06f), at(torso, chest, (shoulder - .22f) * s, .5f, -.05f), .13f, .15f))
            add(Egg(at(pelvis, hips, .28f * s, -.22f, -.2f), hips, .33f, .36f, .32f))
            if (woman) add(Egg(at(torso, chest, .27f * s, .08f, .28f), chest, .25f, .25f, .22f))
            else add(Egg(at(torso, chest, .33f * s, .2f, .27f), chest, .35f, .26f, .18f))
        }
        add(Bone(at(torso, chest, -shoulder + .26f, .42f, -.02f), at(torso, chest, shoulder - .26f, .42f, -.02f), .23f, .23f))
        if (woman) {
            add(Egg(at(torso, chest, 0f, .05f, 0f), chest, .58f, .78f, .41f))
            add(Egg(belly, spine, .42f, .72f, .32f))
            add(Egg(at(pelvis, hips, 0f, -.02f, 0f), hips, .67f, .47f, .41f))
        } else {
            add(Egg(at(torso, chest, 0f, .05f, 0f), chest, .71f, .85f, .46f))
            add(Egg(belly, spine, .52f, .75f, .37f))
            add(Egg(at(pelvis, hips, 0f, .02f, 0f), hips, .6f, .45f, .4f))
        }
    }

    private fun head(): List<Part> = buildList {
        val n = if (woman) .17f else .215f
        add(Bone(neck - chest.up * .15f, at(skull, head, 0f, -.3f, -.1f), n + .03f, n))
        add(Egg(at(skull, head, 0f, .1f, -.05f), head, .385f, .43f, .46f))
        add(Egg(at(skull, head, 0f, -.17f, .1f), head, if (woman) .265f else .295f, .36f, .335f))
        add(Bone(at(skull, head, -.06f, -.43f, .24f), at(skull, head, .06f, -.43f, .24f), .1f, .1f))
        add(Bone(at(skull, head, 0f, .02f, .4f), at(skull, head, 0f, -.16f, .445f), .035f, .05f))
        for (s in listOf(-1f, 1f)) add(Egg(at(skull, head, .38f * s, -.05f, -.02f), head, .04f, .11f, .07f))
        if (woman) add(Egg(at(skull, head, 0f, .32f, -.47f), head, .2f, .19f, .2f))
    }

    private fun perpendicular(a: V, dir: V) = a - dir * (a dot dir)

    private fun arm(from: V, limb: Limb, out: Float): Group {
        val a = limb.upper.unit()
        val b = limb.lower.unit()
        val elbow = from + a * 1.35f
        val wrist = elbow + b * 1.15f
        // Côté où le bras se plie, puis côté du pouce.
        val inside = (perpendicular(b, a) + perpendicular(chest.front, a) * .2f + chest.front * .01f).unit()
        val upper = Axes(inside cross a, a, inside)
        val thumb = (perpendicular(a * -1f, b) + perpendicular(chest.front, b) * .35f + chest.front * .01f).unit()
        val flat = perpendicular(thumb, b).unit()
        val hand = Axes(flat, b, flat cross b)
        val k = limbs
        val parts = buildList {
            add(Egg(from + a * .1f - chest.up * .02f, upper, .24f * k, .36f * k, .235f * k))
            add(Bone(from, elbow, .18f * k, .135f * k))
            add(Egg(from + a * .72f + inside * .06f, upper, .15f * k, .4f, .16f * k))
            add(Egg(from + a * .68f - inside * .08f, upper, .15f * k, .45f, .14f * k))
            add(Bone(elbow, wrist, .135f * k, .085f * k))
            add(Egg(elbow + b * .35f, hand, .165f * k, .42f, .135f * k))
            if (pose.fists) {
                add(Egg(wrist + b * .2f, hand, .17f * k, .19f * k, .14f * k))
                add(Bone(wrist + b * .12f + flat * .1f + hand.front * .1f, wrist + b * .27f + flat * .02f + hand.front * .14f, .055f, .05f))
            } else {
                // La paume est tournée vers l'intérieur du coude, les doigts un peu pliés.
                val palm = hand.front * (if ((hand.front dot chest.side) * out > 0) -1f else 1f)
                val knuckles = wrist + b * .32f
                add(Egg(wrist + b * .19f, hand, .15f * k, .21f * k, .075f * k))
                for (i in 0..1) {
                    val side = flat * ((i - .5f) * .14f * k)
                    add(Bone(knuckles + side, knuckles + side + b * .17f + palm * .02f, .065f * k, .058f * k))
                    add(Bone(knuckles + side + b * .17f + palm * .02f, knuckles + side * .8f + b * .32f + palm * .08f, .058f * k, .045f * k))
                }
                add(Bone(wrist + b * .1f + flat * .1f, wrist + b * .3f + flat * .21f + palm * .05f, .055f * k, .045f * k))
            }
        }
        return group(.09f, from, parts, listOf(from, elbow, wrist + b * .65f))
    }

    private fun leg(from: V, limb: Limb): Group {
        val a = limb.upper.unit()
        val b = limb.lower.unit()
        val knee = from + a * 1.9f
        val ankle = knee + b * 1.8f
        val front = (perpendicular(b, a) * -1f + perpendicular(hips.front, a) * .35f + hips.front * .01f).unit()
        val thigh = Axes(a cross front, a, front)
        val forward = (perpendicular(front, b) + b * .001f).unit()
        val shin = Axes(b cross forward, b, forward)
        // Le pied suit le genou ; s'il est derrière, la pointe s'étire.
        val stretched = b.y > -.45f
        val toe = if (stretched) (b * .8f + v(0, -.35, 0)).unit() else (perpendicular(hips.front, b) + forward * .6f).unit()
        val up = perpendicular(if (stretched) forward else b * -1f, toe).unit()
        val foot = Axes(up cross toe, up, toe)
        val k = limbs
        val t = if (woman) 1.02f else 1f
        val parts = listOf(
            Bone(from, knee, .31f * t, .175f * k),
            Egg(from + a * .75f + front * .07f, thigh, .28f * t, .8f, .27f * t),
            Egg(from + a * .85f - front * .1f, thigh, .24f * t, .75f, .2f * t),
            Egg(knee + front * .04f, thigh, .16f * k, .26f, .165f * k),
            Bone(knee, ankle, .17f * k, .1f * k),
            Egg(knee + b * .55f - forward * .1f, shin, .195f * k, .62f, .19f * k),
            Egg(ankle + toe * -.1f - up * .1f, foot, .125f * k, .14f, .15f),
            Egg(ankle + toe * .25f - up * .13f, foot, .14f * k, .105f, .36f),
            Egg(ankle + toe * .52f - up * .17f, foot, .17f * k, .07f, .2f),
        )
        return group(.15f, from, parts, listOf(from, knee, ankle + toe * .7f))
    }

    private fun group(blend: Float, joint: V, parts: List<Part>, ends: List<V>): Group {
        val low = V(ends.minOf { it.x }, ends.minOf { it.y }, ends.minOf { it.z })
        val high = V(ends.maxOf { it.x }, ends.maxOf { it.y }, ends.maxOf { it.z })
        val middle = (low + high) * .5f
        return Group(blend, joint, parts, middle, ends.maxOf { (it - middle).length } + .4f)
    }

    private fun distance(x: Float, y: Float, z: Float): Float {
        var value = trunk.distance(x, y, z)
        for (g in others) {
            val d = g.distance(x, y, z)
            val dx = x - g.joint.x; val dy = y - g.joint.y; val dz = z - g.joint.z
            val near = 1 - sqrt(dx * dx + dy * dy + dz * dz) / .85f
            value = if (near > 0) blend(value, d, .2f * near) else min(value, d)
        }
        return value
    }

    fun mesh(): Mesh {
        val ends = (listOf(trunk) + others)
        val low = V(ends.minOf { it.middle.x - it.reach }, ends.minOf { it.middle.y - it.reach }, ends.minOf { it.middle.z - it.reach })
        val high = V(ends.maxOf { it.middle.x + it.reach }, ends.maxOf { it.middle.y + it.reach }, ends.maxOf { it.middle.z + it.reach })
        val blocks = IntArray(3)
        for ((i, side) in listOf(high.x - low.x, high.y - low.y, high.z - low.z).withIndex()) blocks[i] = (side / (CELL * BLOCK)).toInt() + 1
        val nx = blocks[0] * BLOCK + 1
        val ny = blocks[1] * BLOCK + 1
        val nz = blocks[2] * BLOCK + 1
        val grid = FloatArray(nx * ny * nz) { 1f }
        fun index(x: Int, y: Int, z: Int) = (z * ny + y) * nx + x
        // Seuls les petits cubes proches de la peau sont calculés en détail.
        val half = CELL * BLOCK / 2
        for (bz in 0 until blocks[2]) for (by in 0 until blocks[1]) for (bx in 0 until blocks[0]) {
            val x0 = bx * BLOCK; val y0 = by * BLOCK; val z0 = bz * BLOCK
            val center = distance(low.x + x0 * CELL + half, low.y + y0 * CELL + half, low.z + z0 * CELL + half)
            if (center > half * 2.6f) continue
            for (z in z0..z0 + BLOCK) for (y in y0..y0 + BLOCK) for (x in x0..x0 + BLOCK) {
                val i = index(x, y, z)
                if (grid[i] == 1f) grid[i] = distance(low.x + x * CELL, low.y + y * CELL, low.z + z * CELL)
            }
        }
        return surface(grid, nx, ny, nz, low)
    }

    /** Un point par cellule traversée par la peau, reliés entre voisins. */
    private fun surface(grid: FloatArray, nx: Int, ny: Int, nz: Int, low: V): Mesh {
        val step = intArrayOf(1, nx, nx * ny)
        val cells = IntArray(grid.size) { -1 }
        var points = FloatArray(40_000)
        var count = 0
        for (z in 0 until nz - 1) for (y in 0 until ny - 1) for (x in 0 until nx - 1) {
            val o = (z * ny + y) * nx + x
            var sx = 0f; var sy = 0f; var sz = 0f
            var crossed = 0
            for (edge in 0 until 12) {
                // Arête le long de l'axe, à l'un des quatre coins de la cellule.
                val axis = edge shr 2
                val p = edge and 1
                val q = edge shr 1 and 1
                val cx = if (axis == 0) 0 else p
                val cy = if (axis == 1) 0 else if (axis == 0) p else q
                val cz = if (axis == 2) 0 else q
                val i = o + cx + cy * step[1] + cz * step[2]
                val a = grid[i]
                val b = grid[i + step[axis]]
                if ((a < 0) == (b < 0)) continue
                val t = a / (a - b)
                sx += cx + if (axis == 0) t else 0f
                sy += cy + if (axis == 1) t else 0f
                sz += cz + if (axis == 2) t else 0f
                crossed++
            }
            if (crossed == 0) continue
            cells[o] = count
            if ((count + 1) * Mesh.STRIDE > points.size) points = points.copyOf(points.size * 2)
            fill(points, count * Mesh.STRIDE, low.x + (x + sx / crossed) * CELL, low.y + (y + sy / crossed) * CELL, low.z + (z + sz / crossed) * CELL)
            count++
        }
        var triangles = IntArray(120_000)
        var n = 0
        for (z in 1 until nz - 1) for (y in 1 until ny - 1) for (x in 1 until nx - 1) {
            val o = (z * ny + y) * nx + x
            for (axis in 0..2) {
                if ((grid[o] < 0) == (grid[o + step[axis]] < 0)) continue
                val u = step[(axis + 1) % 3]
                val w = step[(axis + 2) % 3]
                val a = cells[o]; val b = cells[o - u]; val c = cells[o - u - w]; val d = cells[o - w]
                if (a < 0 || b < 0 || c < 0 || d < 0) continue
                if (n + 6 > triangles.size) triangles = triangles.copyOf(triangles.size * 2)
                triangles[n++] = a; triangles[n++] = b; triangles[n++] = c
                triangles[n++] = a; triangles[n++] = c; triangles[n++] = d
            }
        }
        var bottom = 9f
        for (i in 0 until count) bottom = min(bottom, points[i * Mesh.STRIDE + 1])
        return Mesh(points.copyOf(count * Mesh.STRIDE), triangles.copyOf(n), bottom - pose.air, joints())
    }

    private fun fill(out: FloatArray, o: Int, x0: Float, y0: Float, z0: Float) {
        val e = .02f
        var n = V(
            distance(x0 + e, y0, z0) - distance(x0 - e, y0, z0),
            distance(x0, y0 + e, z0) - distance(x0, y0 - e, z0),
            distance(x0, y0, z0 + e) - distance(x0, y0, z0 - e),
        ).unit()
        // Ramène le point exactement sur la peau.
        val p = V(x0, y0, z0) - n * distance(x0, y0, z0).coerceIn(-CELL, CELL)
        n = n.unit()
        out[o] = p.x; out[o + 1] = p.y; out[o + 2] = p.z
        out[o + 3] = n.x; out[o + 4] = n.y; out[o + 5] = n.z
        // Les creux reçoivent moins de lumière.
        val a = p + n * .22f
        out[o + 6] = (distance(a.x, a.y, a.z) / .22f).coerceIn(0f, 1f)
        marks(out, o + 7, p, n)
    }

    /** Ligne du milieu, ligne des yeux, et bord de la tenue (négatif : tissu). */
    private fun marks(out: FloatArray, o: Int, p: V, n: V) {
        var best = trunk.distance(p.x, p.y, p.z)
        var which = -1
        others.forEachIndexed { i, g -> g.distance(p.x, p.y, p.z).let { if (it < best) { best = it; which = i } } }
        val c = p - torso
        // Les emmanchures s'arrêtent sous les bras : plus bas, tout le tronc est habillé.
        val under = max(0f, -.15f - (c dot chest.up)) * 3
        val onChest = max((c dot chest.up) - .6f, abs(c dot chest.side) - shoulder + .2f - under)
        var middle = if ((c dot chest.side) < 0) -9f else 9f
        var eyes = -9f
        var cloth = 9f
        // Un point caché garde son côté : sinon une fausse ligne apparaîtrait entre deux points.
        fun line(value: Float, seen: Boolean) = if (seen) value else 9 * (if (value == 0f) 1f else sign(value))
        when (which) {
            -1 -> {
                // À la taille, on passe peu à peu du repère du bassin à celui du torse.
                val t = ((c dot chest.up) + 1.2f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
                val side = (c dot chest.side) * t + (p dot hips.side) * (1 - t)
                middle = line(side, (n dot chest.front) * t + (n dot hips.front) * (1 - t) > .15f)
                cloth = onChest
            }
            0 -> {
                val h = p - skull
                val seen = (n dot head.front) > .1f && (h dot head.up) > -.5f
                middle = line(h dot head.side, seen)
                eyes = line((h dot head.up) + .02f, (n dot head.front) > .1f)
                if ((p - neck).length < .6f) cloth = onChest
            }
            1, 2 -> if ((p - others[which].joint).length < .7f) cloth = onChest
            else -> {
                val limb = if (which == 3) pose.rightLeg else pose.leftLeg
                val hip = others[which].joint
                val a = limb.upper.unit()
                // Jambe repliée : le mollet est près de la hanche, mais il n'est pas habillé.
                val along = (p - hip) dot a
                val onThigh = (p - hip - a * along.coerceIn(0f, 1.9f)).length
                val q = p - hip - a * 1.9f
                val b = limb.lower.unit()
                val onShin = (q - b * (q dot b).coerceIn(0f, 2.2f)).length
                cloth = if (onThigh <= onShin) along - .62f else 9f
            }
        }
        out[o] = middle; out[o + 1] = eyes; out[o + 2] = cloth
    }

    private fun joints(): Joints {
        fun ankle(hip: V, l: Limb) = hip + l.upper.unit() * 1.9f + l.lower.unit() * 1.8f
        val right = ankle(rightHip, pose.rightLeg)
        val left = ankle(leftHip, pose.leftLeg)
        // En l'air ou couché, la jambe la plus tendue prolonge le mouvement ; sinon, celle qui porte le poids.
        val useRight = if (pose.air > 0 || hips.up.y < .5f) (right - rightHip).length > (left - leftHip).length else right.y < left.y
        val hip = if (useRight) rightHip else leftHip
        val limb = if (useRight) pose.rightLeg else pose.leftLeg
        return Joints(skull + head.up * .55f, neck, torso, pelvis, hip + limb.upper.unit() * 1.9f, if (useRight) right else left)
    }

    private companion object {
        const val CELL = .055f
        const val BLOCK = 8
    }
}

/** Union fondue de deux volumes. */
private fun blend(a: Float, b: Float, k: Float): Float {
    val h = max(k - abs(a - b), 0f) / k
    return min(a, b) - h * h * k * .25f
}
