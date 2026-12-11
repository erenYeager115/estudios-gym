package com.estudiosgym.app.ui.progress

import androidx.compose.ui.graphics.vector.PathParser
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.estudiosgym.app.data.progress.parseBodyFigure
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class BodyFigurePathsTest {

    @Test fun everyPathCanBeParsed() {
        val assets = InstrumentationRegistry.getInstrumentation().targetContext.assets
        for (name in listOf("body_male", "body_female")) {
            val figure = parseBodyFigure(assets.open("$name.json").bufferedReader().use { it.readText() })
            for ((side, parts) in listOf("front" to figure.front, "back" to figure.back)) {
                assertTrue("$name $side", parts.isNotEmpty())
                parts.flatMap { it.paths }.forEach { d ->
                    val bounds = PathParser().parsePathString(d).toPath().getBounds()
                    assertFalse("$name $side: $d", bounds.isEmpty)
                    // Una bandera de arco mal separada manda el trazo muy lejos del dibujo.
                    assertTrue("$name $side: $bounds $d", bounds.width < 400f && bounds.height < 600f)
                }
            }
        }
    }
}
