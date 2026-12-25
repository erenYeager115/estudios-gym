package com.estudiosgym.app.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import org.junit.Assert.assertEquals
import org.junit.Test

class FitTextTest {

    @Test fun whatFitsIsNotShrunk() = assertEquals(1f, fitScale(50f, 100f), 0f)

    @Test fun whatDoesNotFitShrinksInProportion() = assertEquals(0.5f, fitScale(200f, 100f), 0f)

    @Test fun nothingToMeasureIsNotShrunk() = assertEquals(1f, fitScale(0f, 100f), 0f)

    @Test fun letterAndSpacingShrinkTogether() {
        val style = TextStyle(fontSize = 12.sp, letterSpacing = 0.5.sp).scaled(0.5f)
        assertEquals(6.sp, style.fontSize)
        assertEquals(0.25.sp, style.letterSpacing)
    }

    @Test fun unspecifiedSpacingStaysUnspecified() =
        assertEquals(TextUnit.Unspecified, TextStyle(fontSize = 12.sp).scaled(0.5f).letterSpacing)
}
