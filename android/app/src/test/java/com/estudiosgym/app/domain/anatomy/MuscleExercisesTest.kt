package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.normalize
import com.estudiosgym.app.domain.training.Muscle
import com.estudiosgym.app.domain.training.realCatalog
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** La pestaña Ejercicios de la ficha de un músculo: los suyos primero y luego el resto, con buscador. */
class MuscleExercisesTest {

    private val catalog = realCatalog()
    private val muscle = Muscle.BICEPS_BRACHII

    @Test fun thoseOfTheMuscleComeFirstAndThenAllTheOthers() {
        val result = muscleExercises(catalog, muscle, "")
        assertEquals(exercisesForMuscle(catalog, muscle), result.own)
        assertTrue(result.own.isNotEmpty())
        val rest = result.rest.map { normalize(it.name) }
        assertEquals(rest.sorted(), rest)
        assertEquals(catalog.all.size, result.own.size + result.rest.size)
        assertEquals(catalog.all.toSet(), (result.own + result.rest).toSet())
    }

    @Test fun searchingFindsExercisesOfOtherMuscles() {
        val result = muscleExercises(catalog, muscle, "  SENTADILLA ")
        assertTrue(result.own.isEmpty())
        assertTrue(result.rest.any { it.id == "sentadilla-barra" })
    }

    @Test fun searchingKeepsTheOrderOfTheMuscleOnes() {
        val result = muscleExercises(catalog, muscle, "curl")
        val own = exercisesForMuscle(catalog, muscle).filter { "curl" in it.searchText }
        assertEquals(own, result.own)
        assertTrue(result.rest.all { "curl" in it.searchText && muscle !in it.primary && muscle !in it.secondary })
    }

    @Test fun nothingMatches() {
        val result = muscleExercises(catalog, muscle, "zzzz")
        assertTrue(result.own.isEmpty() && result.rest.isEmpty())
    }
}
