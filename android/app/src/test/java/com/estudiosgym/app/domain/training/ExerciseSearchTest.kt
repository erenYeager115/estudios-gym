package com.estudiosgym.app.domain.training

import com.estudiosgym.app.domain.normalize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseSearchTest {

    private val all = realCatalog().all

    private fun ids(filter: LibraryFilter = LibraryFilter(), ratings: Map<String, Int> = emptyMap()) =
        searchExercises(all, filter, ratings).map { it.id }

    private fun query(text: String) = ids(LibraryFilter(query = text))

    @Test fun withoutFiltersEverythingComesSortedByNameWithoutAccents() {
        val result = searchExercises(all, LibraryFilter(), emptyMap())
        assertEquals(all.size, result.size)
        assertEquals(result.map { normalize(it.name) }.sorted(), result.map { normalize(it.name) })
    }

    @Test fun accentsCaseAndExtraSpacesDoNotMatter() {
        val result = query("  BÍCEPS ")
        assertEquals(result, query("biceps"))
        assertEquals(result, query("bíceps"))
        assertTrue("curl-inclinado" in result)
        assertTrue("press-banca-barra" in query("  Press    BANCA "))
    }

    @Test fun everyWordMustBeInTheNameOrThePrimaryMuscles() {
        // Una palabra del nombre y otra del músculo.
        assertTrue("curl-inclinado" in query("inclinado biceps"))
        assertFalse("press-banca-barra" in query("press banca biceps"))
        // Los músculos secundarios no cuentan: el press de banca no sale por «tríceps».
        assertFalse("press-banca-barra" in query("triceps"))
        assertEquals(emptyList<String>(), query("zzzz"))
    }

    @Test fun theGroupNameAlsoFinds() = assertTrue("press-banca-barra" in query("pecho"))

    @Test fun anyOfTheChosenValuesWithinAFilter() {
        val chest = ids(LibraryFilter(groups = setOf(MuscleGroup.CHEST)))
        val back = ids(LibraryFilter(groups = setOf(MuscleGroup.BACK)))
        val both = ids(LibraryFilter(groups = setOf(MuscleGroup.CHEST, MuscleGroup.BACK)))
        assertEquals((chest + back).toSet(), both.toSet())
        assertTrue(chest.isNotEmpty() && back.isNotEmpty())

        val levels = searchExercises(all, LibraryFilter(levels = setOf(Level.BEGINNER, Level.ADVANCED)), emptyMap())
        assertEquals(all.count { it.level != Level.INTERMEDIATE }, levels.size)

        val gear = searchExercises(all, LibraryFilter(equipment = setOf(Equipment.BARBELL, Equipment.CABLE)), emptyMap())
        assertEquals(all.count { Equipment.BARBELL in it.equipment || Equipment.CABLE in it.equipment }, gear.size)
    }

    @Test fun allTheFiltersMustHold() {
        val filter = LibraryFilter(
            query = "press", groups = setOf(MuscleGroup.CHEST), equipment = setOf(Equipment.BARBELL), levels = setOf(Level.INTERMEDIATE),
        )
        val result = searchExercises(all, filter, emptyMap())
        assertTrue(result.isNotEmpty())
        result.forEach {
            assertTrue(it.id, "press" in normalize(it.name))
            assertTrue(it.id, it.primary.any { m -> m.group == MuscleGroup.CHEST })
            assertTrue(it.id, Equipment.BARBELL in it.equipment)
            assertEquals(it.id, Level.INTERMEDIATE, it.level)
        }
    }

    @Test fun noEquipmentIsItsOwnOption() {
        val free = searchExercises(all, LibraryFilter(noEquipment = true), emptyMap())
        assertEquals(all.filter { it.equipment.isEmpty() }.toSet(), free.toSet())
        assertTrue(free.any { it.id == "flexiones" })
        // Una dominada es de peso corporal pero necesita barra: no es «sin material».
        assertFalse(free.any { it.id == "dominada-pronacion" })
        val withCable = searchExercises(all, LibraryFilter(noEquipment = true, equipment = setOf(Equipment.CABLE)), emptyMap())
        assertEquals(all.count { it.equipment.isEmpty() || Equipment.CABLE in it.equipment }, withCable.size)
    }

    @Test fun byMyRatingFromFiveToOneThenNameAndUnratedLast() {
        val ratings = mapOf("sentadilla-barra" to 3, "curl-barra" to 5, "press-banca-barra" to 3, "peso-muerto" to 1, "no-existe" to 5)
        val result = searchExercises(all, LibraryFilter(order = LibraryOrder.RATING), ratings)
        val named = result.take(4).map { it.id }
        assertEquals("curl-barra", named[0])
        // Empate a 3: por nombre.
        assertEquals(listOf("press-banca-barra", "sentadilla-barra"), named.subList(1, 3))
        assertEquals("peso-muerto", named[3])
        assertEquals(all.size, result.size)
        val rest = result.drop(4).map { normalize(it.name) }
        assertEquals(rest.sorted(), rest)
    }

    @Test fun onlyMyRatedOnes() = assertEquals(
        listOf("curl-barra", "peso-muerto"),
        ids(LibraryFilter(ratedOnly = true), mapOf("peso-muerto" to 2, "curl-barra" to 4)).sorted(),
    )

    /** El selector de la rutina sigue buscando igual que antes: solo por nombre. */
    @Test fun searchingByNameFindsWhatThePickerFoundBefore() {
        fun before(search: String): List<Exercise> {
            val words = normalize(search).split(' ').filter { it.isNotBlank() }
            return all.filter { exercise -> normalize(exercise.name).let { name -> words.all { it in name } } }
                .sortedBy { normalize(it.name) }
        }
        val queries = listOf("", "   ", "press", "  PRESS  banca ", "bíceps", "biceps", "pecho", "curl", "a", "zzzz", "en banco") +
            all.map { it.name }
        queries.forEach { assertEquals(it, before(it), searchByName(all, it)) }
    }

    /** Lo que se apoya en una silla o se ancla sigue siendo «Sin material», pero se avisa. */
    @Test fun equipmentTextNamesTheSupport() {
        val catalog = realCatalog()
        assertEquals("Sin material · con apoyo: silla o banco firme", equipmentText(catalog.find("fondos-banco")!!))
        assertEquals("Sin material · con apoyo: algo que sujete los pies", equipmentText(catalog.find("curl-nordico")!!))
        assertEquals("Sin material · con apoyo: escalón o cajón firme", equipmentText(catalog.find("gemelos-peso-corporal")!!))
        assertEquals("Mancuernas · con apoyo: silla o banco firme", equipmentText(catalog.find("curl-concentrado")!!))
        val found = searchExercises(catalog.all, LibraryFilter(noEquipment = true), emptyMap()).map { it.id }
        assertTrue(found.containsAll(listOf("fondos-banco", "curl-nordico")))
    }

    @Test fun equipmentTextInSpanish() {
        assertEquals("Sin material", equipmentText(all.first { it.id == "flexiones" }))
        val bench = equipmentText(all.first { it.id == "press-banca-barra" })
        assertTrue(bench, "Barra" in bench && "Banco" in bench)
    }
}
