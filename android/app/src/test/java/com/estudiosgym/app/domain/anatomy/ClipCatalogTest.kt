package com.estudiosgym.app.domain.anatomy

import com.estudiosgym.app.domain.training.realCatalog
import java.io.File
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** El archivo de clips que se publica: la tabla ejercicio → clip y todo lo que sale de ella. */
class ClipCatalogTest {
    private val text = File("src/main/assets/exercise_clips.json").readText()
    private val catalogue = realCatalog().all.map { it.id }.toSet()
    private val model = MeasuredSkeleton.model
    private val library by lazy { parseClipLibrary(text, model.skeleton) }

    /** Cada animación distinta: los clips base y las variantes que cambian material o ángulos. */
    private val everyClip by lazy { (library.clips + library.exerciseIds.map { library.forExercise(it)!! }).distinct() }

    /** Clips de `clips` que ningún ejercicio usa: se prepararían al abrir sin verse nunca. */
    private fun orphanClips(json: String): List<String> {
        val file = Json.parseToJsonElement(json).jsonObject
        val used = (file.getValue("exercises") as JsonObject).values.map { it.jsonObject.getValue("clip").jsonPrimitive.content }.toSet()
        return (file.getValue("clips") as JsonArray).map { it.jsonObject.getValue("id").jsonPrimitive.content }.filterNot { it in used }
    }

    private fun table() = Json.parseToJsonElement(text).jsonObject.getValue("exercises") as JsonObject

    @Test fun everyExerciseOfTheTableIsInTheCatalogue() = assertEquals(emptySet<String>(), table().keys - catalogue)

    @Test fun everyClipOfTheTableExists() {
        val file = Json.parseToJsonElement(text).jsonObject
        val clips = (file.getValue("clips") as JsonArray).map { it.jsonObject.getValue("id").jsonPrimitive.content }
        assertEquals(emptyList<String>(), table().values.map { it.jsonObject.getValue("clip").jsonPrimitive.content }.filter { it !in clips })
    }

    @Test fun noClipIsLeftWithoutAnExercise() = assertEquals(emptyList<String>(), orphanClips(text))

    @Test fun anOrphanClipIsFound() = assertEquals(
        listOf("suelto"),
        orphanClips("""{"clips":[{"id":"curl"},{"id":"suelto"}],"exercises":{"a":{"clip":"curl"}}}"""),
    )

    @Test fun theExercisesWithoutClipAreExactlyTheListedOnes() {
        assertEquals(148, catalogue.size)
        assertEquals(WITHOUT_CLIP, catalogue - parseClipIds(text))
        for (id in catalogue) assertEquals(id, id !in WITHOUT_CLIP, library.forExercise(id) != null)
    }

    @Test fun everyClipPassesItsChecks() {
        assertTrue(everyClip.isNotEmpty())
        for (clip in everyClip) assertEquals(clip.id, emptyList<String>(), clip.check(model.skeleton))
    }

    /** El criterio de la piel en 31 instantes. Si falla solo por los pesos de `anatomy.bin`, se arreglan los pesos. */
    @Test fun theSkinOfEveryClipKeepsItsShape() {
        val failures = everyClip.flatMap { clip ->
            val gear = clip.scene()
            (0..30).flatMap { i ->
                val t = clip.durationS * i / 30
                edgeStretch(model, clip.poseAt(t, model.skeleton, gear)).violations.map { "${clip.id} t=%.2f $it".format(t) }
            }
        }
        assertTrue("fuera de margen (${failures.size}):\n${failures.joinToString("\n")}", failures.isEmpty())
    }

    /** La piel no se mete en el material ni en el suelo más que donde el clip lo dice (`contacts`). */
    @Test fun noClipPutsTheSkinIntoTheGear() {
        val bad = everyClip.flatMap { clip -> skinInGear(model, clip).filterNot { it.ok }.map { "${clip.id} $it" } }
        assertEquals(emptyList<String>(), bad)
    }

    // --- El formato de la tabla, con clips de prueba ---

    private fun lib(exercises: String) = parseClipLibrary(
        """{"clips":[{"id":"curl","nameEs":"Curl","durationS":1,"mirror":true,
            "equipment":[{"id":"barra","kind":"BARBELL","position":[0,-900,400]}],
            "keys":[{"t":0,"angles":{"forearm_R.pron":10}},{"t":1,"angles":{"elbow_R.flex":90,"forearm_R.pron":20}}]}],
            "exercises":{$exercises}}""",
        MeasuredSkeleton.body,
    )

    private fun angle(clip: Clip, name: String, at: Float): Float =
        clip.poseAt(at, MeasuredSkeleton.body, clip.scene()).angles.firstOrNull { "${it.joint}.${it.axis}" == name }?.deg ?: 0f

    @Test fun aPlainEntrySharesTheClip() {
        val l = lib(""""a":{"clip":"curl"},"b":{"clip":"curl"}""")
        assertSame(l.clips.single(), l.forExercise("a"))
        assertSame(l.forExercise("a"), l.forExercise("b"))
        assertNull(l.forExercise("curl"))
        assertEquals(setOf("a", "b"), l.exerciseIds)
    }

    @Test fun aVariantReplacesAndAddsEquipment() {
        val clip = lib(""""v":{"clip":"curl","equipment":[{"id":"barra","kind":"EZ_BAR","position":[0,-900,500]},{"id":"banco","kind":"FLAT_BENCH","position":[0,900,0]}]}""")
            .forExercise("v")!!
        assertEquals(listOf("barra" to "EZ_BAR", "banco" to "FLAT_BENCH"), clip.equipment.map { it.id to it.kind })
        assertEquals("v", clip.id)
        assertNotNull(clip.scene().point("banco.top"))
    }

    /** Un ángulo de `params` vale en todo el clip y en los dos lados si el clip es de espejo. */
    @Test fun aVariantFixesAnglesForTheWholeClip() {
        val l = lib(""""v":{"clip":"curl","params":{"angles":{"forearm_R.pron":80}}}""")
        val clip = l.forExercise("v")!!
        for (t in listOf(0f, 0.5f, 1f)) for (side in listOf("R", "L")) assertEquals(80f, angle(clip, "forearm_$side.pron", t), 0.01f)
        assertEquals(90f, angle(clip, "elbow_L.flex", 1f), 0.01f)
        assertEquals("el clip base no cambia", 10f, angle(l.clips.single(), "forearm_R.pron", 0f), 0.01f)
    }

    @Test fun aWrongTableIsRejectedNamingTheExercise() {
        for ((wrong, word) in listOf(
            """"v":{"clip":"nada"}""" to "nada",
            """"v":{"clip":"curl","grip":1}""" to "grip",
            """"v":{"clip":"curl","params":{"tempo":2}}""" to "tempo",
            """"v":{"clip":"curl","params":{"angles":{"forearm_R.pron":400}}}""" to "forearm_R.pron",
            """"v":{"clip":"curl","equipment":[{"id":"barra","kind":"NADA"}]}""" to "NADA",
        )) {
            val message = assertThrows(wrong, AnatomyFormatException::class.java) { lib(wrong) }.message!!
            assertTrue(message, word in message && "v" in message)
        }
    }

    private companion object {
        /** Ejercicios que todavía no tienen animación. Cada tarea de familia quita los suyos. */
        val WITHOUT_CLIP = setOf(
        "press-inclinado-barra", "press-banca-mancuernas", "press-inclinado-mancuernas", "press-suelo-mancuernas", "press-pecho-maquina",
        "press-inclinado-maquina", "aperturas-mancuernas", "aperturas-polea", "contractora-pecho", "cruce-polea-baja", "fondos-pecho",
        "flexiones-inclinadas", "flexiones-rodillas", "flexiones", "flexiones-declinadas", "flexiones-arqueras", "remo-barra", "remo-t",
        "remo-mancuernas-inclinado", "remo-banco-inclinado", "remo-polea-sentado", "remo-maquina", "jalon-pecho", "jalon-agarre-cerrado",
        "jalon-brazos-rectos", "dominada-supinacion", "dominada-negativa", "dominada-asistida", "remo-invertido", "peso-muerto", "face-pull",
        "elevaciones-y-t", "pullover-mancuerna", "encogimientos-barra", "encogimientos-mancuernas", "hiperextensiones", "superman",
        "press-militar-barra", "press-hombro-mancuernas-sentado", "press-hombro-mancuernas-pie", "press-arnold", "press-hombro-maquina",
        "flexiones-pica", "elevaciones-laterales", "elevaciones-laterales-polea", "elevaciones-laterales-maquina", "pajaros-mancuernas",
        "pajaros-banco", "contractora-inversa", "pajaros-polea", "elevaciones-frontales", "rotacion-externa-polea", "remo-menton", "curl-barra",
        "curl-mancuernas", "curl-martillo", "curl-inclinado", "curl-concentrado", "curl-predicador-maquina", "curl-predicador-barra", "curl-polea",
        "curl-martillo-cuerda", "extension-polea-barra", "extension-polea-cuerda", "extension-sobre-cabeza-polea",
        "extension-sobre-cabeza-mancuerna", "patada-triceps", "press-frances", "press-cerrado", "maquina-triceps", "fondos-asistidos",
        "fondos-triceps", "fondos-banco", "flexiones-cerradas-rodillas", "flexiones-diamante", "sentadilla-frontal", "sentadilla-goblet",
        "sentadilla-mancuernas", "prensa", "sentadilla-hack", "sentadilla-multipower", "extension-cuadriceps", "zancada-mancuernas",
        "zancada-caminando", "zancada-inversa", "sentadilla-bulgara", "sentadilla-bulgara-corporal", "sentadilla-aire", "sentadilla-pistola",
        "subida-cajon", "sentadilla-pared", "sentadilla-pared-una-pierna", "peso-muerto-rumano", "peso-muerto-rumano-mancuernas",
        "peso-muerto-piernas-rigidas", "buenos-dias", "curl-femoral-tumbado", "curl-femoral-sentado", "curl-femoral-pie", "curl-femoral-mancuerna",
        "curl-femoral-deslizante", "curl-nordico", "hip-thrust-barra", "hip-thrust-mancuerna", "hip-thrust-maquina", "peso-muerto-sumo",
        "pull-through", "puente-gluteo", "puente-gluteo-una-pierna", "puente-mantenido", "patada-gluteo-polea", "patada-gluteo-suelo",
        "maquina-abductora", "abduccion-polea", "abduccion-tumbado", "maquina-aductora", "gemelos-pie-maquina", "gemelos-sentado-maquina",
        "gemelos-prensa", "gemelos-mancuernas", "gemelos-barra", "gemelos-sentado-mancuerna", "gemelos-peso-corporal", "gemelos-una-pierna",
        "crunch", "crunch-polea", "crunch-maquina", "elevacion-piernas-suelo", "elevacion-rodillas-colgado", "elevacion-piernas-colgado",
        "bicicleta", "giro-ruso", "dead-bug", "press-pallof", "lenador-polea", "plancha", "plancha-lateral", "hollow", "plancha-copenhague", "l-sit",
        "curl-muneca", "curl-muneca-inverso", "colgarse-barra", "paseo-granjero",
        )
    }
}
