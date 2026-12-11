package com.estudiosgym.app.data.progress

import com.estudiosgym.app.domain.training.MuscleGroup
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BodyFigureTest {

    @Test fun everyGroupIsDrawnInBothFigures() {
        for (name in listOf("body_male", "body_female")) {
            val figure = parseBodyFigure(File("src/main/assets/$name.json").readText())
            val drawn = (figure.front + figure.back).filter { it.paths.isNotEmpty() }.mapNotNull { it.group }.toSet()
            assertEquals(name, MuscleGroup.entries.toSet(), drawn)
        }
    }

    @Test fun slugsWithoutGroupAreNeutral() {
        assertNull(groupOfSlug("hair"))
        assertNull(groupOfSlug("knees"))
        assertEquals(MuscleGroup.ABS, groupOfSlug("obliques"))
    }
}
