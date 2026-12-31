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
