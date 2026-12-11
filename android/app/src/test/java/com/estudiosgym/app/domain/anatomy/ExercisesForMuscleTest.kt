package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.data.training.ExerciseCatalog
import com.estudiosgym.app.domain.training.Exercise
import com.estudiosgym.app.domain.training.Level
import com.estudiosgym.app.domain.training.LoadType
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.Pattern
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExercisesForMuscleTest {

    private fun ex(id: String, primary: List<Muscle>, secondary: List<Muscle> = emptyList()) = Exercise(
        id = id, name = id, primary = primary, secondary = secondary, pattern = Pattern.ISOLATION,
        level = Level.BEGINNER, compound = false, load = LoadType.MACHINE, increment = 1.0, cues = emptyList(),
    )

    private val catalog = ExerciseCatalog(
        listOf(
            ex("a-secundario", listOf(Muscle.CHEST_MID), listOf(Muscle.LATS)),
            ex("b-principal", listOf(Muscle.LATS)),
            ex("c-otro", listOf(Muscle.QUADRICEPS)),
            ex("d-secundario", listOf(Muscle.TERES_MAJOR), listOf(Muscle.LATS, Muscle.RHOMBOIDS)),
            ex("e-principal", listOf(Muscle.LATS, Muscle.TERES_MAJOR)),
            // El mismo músculo en principal y en secundario: sale una sola vez, como principal.
            ex("f-doble", listOf(Muscle.LATS), listOf(Muscle.LATS)),
            ex("g-sin-principal", emptyList(), listOf(Muscle.LATS)),
        ),
    )

    @Test fun primaryFirstThenSecondaryInCatalogOrder() {
        val ids = exercisesForMuscle(catalog, Muscle.LATS).map { it.id }
        assertEquals(listOf("b-principal", "e-principal", "f-doble", "a-secundario", "d-secundario", "g-sin-principal"), ids)
    }

    @Test fun noDuplicates() {
        val ids = exercisesForMuscle(catalog, Muscle.LATS).map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun emptyWhenNothingWorksTheMuscle() {
        assertTrue(exercisesForMuscle(catalog, Muscle.SOLEUS).isEmpty())
        assertTrue(exercisesForMuscle(ExerciseCatalog(emptyList()), Muscle.LATS).isEmpty())
    }

    @Test fun orderIsStableAndFollowsTheCatalogWithinEachGroup() {
        // TERES_MAJOR es principal en d y e (orden del catálogo) y no es secundario en ninguno.
        assertEquals(listOf("d-secundario", "e-principal"), exercisesForMuscle(catalog, Muscle.TERES_MAJOR).map { it.id })
        assertEquals(exercisesForMuscle(catalog, Muscle.LATS), exercisesForMuscle(catalog, Muscle.LATS))
    }

    @Test fun realCatalogWorksForEveryMuscle() {
        val real = ExerciseCatalog.parse(File("src/main/assets/exercises.json").readText())
        val counts = Muscle.entries.associateWith { muscle ->
            val list = exercisesForMuscle(real, muscle)
            assertEquals("$muscle repetidos", list.size, list.map { it.id }.toSet().size)
            val firstSecondary = list.indexOfFirst { muscle !in it.primary }
            if (firstSecondary >= 0) assertTrue("$muscle: principal tras secundario", list.drop(firstSecondary).none { muscle in it.primary })
            assertTrue("$muscle", list.all { muscle in it.primary || muscle in it.secondary })
            list.size
        }
        println("EJERCICIOS POR MUSCULO: " + counts.entries.joinToString("; ") { "${it.key}=${it.value}" })
    }
}
