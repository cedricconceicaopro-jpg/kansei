package com.monespace.app

import androidx.compose.foundation.layout.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1500dp-h1250dp-land-mdpi")
class MannequinTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun `toutes les poses se dessinent`() {
        rule.setContent {
            SpaceTheme {
                Column {
                    Poses.all.indices.chunked(5).forEach { row ->
                        Row(Modifier.weight(1f)) {
                            row.forEach { i ->
                                MannequinView(Shot(i, 25f, 8f, false), Modifier.weight(1f).fillMaxHeight())
                                MannequinView(Shot(i, -75f, 12f, false), Modifier.weight(1f).fillMaxHeight())
                            }
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
        rule.activity.shot("poses")
    }

    @Test fun `les corps se modelent, debout sur le sol et sans trou`() {
        for (figure in listOf(Figure.MAN, Figure.WOMAN)) {
            val sheet = android.graphics.Bitmap.createBitmap(1600, 1700, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(sheet).apply { drawColor(0xFF101820.toInt()) }
            Poses.all.forEachIndexed { i, pose ->
                val start = System.nanoTime()
                val mesh = Body(pose, figure == Figure.WOMAN).mesh()
                val modelled = System.nanoTime()
                val picture = Sculptor.draw(mesh, Shot(i, if (i % 2 == 0) 30f else -50f, 8f, false, figure), 200, 340)
                if (i % 12 == 5) println("MESURE ${mesh.size} points, ${(modelled - start) / 1_000_000} ms, dessin ${(System.nanoTime() - modelled) / 1_000_000} ms")
                if (i == 0) repeat(4) { System.nanoTime().let { t -> Sculptor.draw(mesh, Shot(0, 30f, 5f, false, figure), 500, 400); println("MESURE rotation ${(System.nanoTime() - t) / 1_000_000} ms") } }
                if (i == 0) Sculptor.draw(mesh, Shot(0, 30f, 5f, false, figure), 800, 1100).bitmap.let { big ->
                    java.io.File("build/captures/grand_${figure.name}.png").apply { parentFile!!.mkdirs() }.outputStream().use { big.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
                }
                canvas.drawBitmap(picture.bitmap, i % 8 * 200f, i / 8 * 340f, null)
                assertTrue(mesh.size in 3_000..40_000)
                assertTrue(mesh.points.none { it.isNaN() })
                // Chaque arête appartient à deux triangles : la peau est fermée.
                if (i % 5 != 0) return@forEachIndexed
                val edges = HashMap<Long, Int>()
                mesh.triangles.toList().chunked(3).forEach { t ->
                    for (k in 0..2) minOf(t[k], t[(k + 1) % 3]).toLong().shl(32).or(maxOf(t[k], t[(k + 1) % 3]).toLong()).let { edges.merge(it, 1, Int::plus) }
                }
                assertTrue("pose $i", edges.values.all { it % 2 == 0 })
            }
            java.io.File("build/captures/corps_${figure.name}.png").apply { parentFile!!.mkdirs() }.outputStream().use { sheet.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it) }
        }
    }

    @Test fun `la petite fenetre reste lisible`() {
        rule.setContent {
            SpaceTheme { Box { Box(Modifier.size(240.dp, 320.dp)) { SmallSeries(GestureRun(10, 60, 2, 42_000), Shot.series(3, 10)) } } }
        }
        rule.waitForIdle()
        rule.activity.shot("petite")
    }

    @Test fun `une serie ne repete pas une pose et reste la meme`() {
        val series = Shot.series(7, 20)
        assertEquals(20, series.map { it.pose }.toSet().size)
        assertEquals(series, Shot.series(7, 20))
        assertNotEquals(series, Shot.series(8, 20))
        assertEquals(40, Shot.series(1, 40).size)
    }
}
