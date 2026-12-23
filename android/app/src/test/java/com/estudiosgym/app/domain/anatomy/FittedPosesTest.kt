package com.estudiosgym.app.domain.anatomy

import java.io.File
import java.util.Locale
import kotlin.math.abs
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Los pesos de `anatomy.bin` se ajustan en `tools/anatomia` con las posturas que la app mueve de verdad, guardadas en
 * `movimientos.json`: los movimientos de «Qué hace» (11 instantes) y los clips (31, con los ángulos que da la IK). Si aquí cambia un
 * movimiento, un clip o la IK, ese archivo se queda viejo y la piel deja de estar comprobada donde toca.
 *
 * Solo vigila los clips que ya están en ese archivo, para que escribir uno nuevo no obligue a rehacer los pesos: los que faltan
 * se listan en la salida y entran todos juntos en el reajuste final, con la variable `FIT_ALL=1`.
 *
 * Para volver a sacarlo, desde `android/`: `./gradlew testDebugUnitTest --tests '*FittedPosesTest*' --rerun`. Si no cuadra, la
 * prueba falla y deja el bueno en `app/build/movimientos.json`: cópialo a `tools/anatomia/` y rehaz los pesos (README de allí).
 */
class FittedPosesTest {

    /** `clips`: los que entran, además de los movimientos de «Qué hace». */
    private fun poses(clips: List<Clip>): Map<String, Map<String, Float>> {
        val skeleton = MeasuredSkeleton.model.skeleton
        val all = LinkedHashMap<String, BodyPose>()
        for (m in MOVEMENTS.values) for (i in 0..10) all["${m.id} ${i / 10f}"] = poseAt(m, i / 10f)
        for (clip in clips) for (i in 0..30) {
            val gear = clip.scene()
            all["clip ${clip.id} $i"] = clip.poseAt(clip.durationS * i / 30, skeleton, gear)
        }
        val seen = HashSet<Map<String, Float>>()
        return all.mapValues { (_, pose) ->
            pose.angles.associate { "${it.joint}.${it.axis}" to Math.round(it.deg * 100) / 100f }.filterValues { it != 0f }
        }.filterValues { it.isNotEmpty() && seen.add(it) }
    }

    private fun write(poses: Map<String, Map<String, Float>>) = poses.entries.joinToString(",\n", "{\n", "\n}\n") { (name, angles) ->
        val joints = angles.entries.groupBy({ it.key.substringBefore('.') }, { it.key.substringAfter('.') to it.value })
        "\"$name\": {" + joints.entries.joinToString(", ") { (joint, axes) ->
            "\"$joint\": {" + axes.joinToString(", ") { (axis, deg) -> "\"$axis\": " + String.format(Locale.ROOT, "%.2f", deg).trimEnd('0').let { if (it.endsWith('.')) it + "0" else it } } + "}"
        } + "}"
    }

    private fun read(text: String) = Json.parseToJsonElement(text).jsonObject.mapValues { (_, joints) ->
        joints.jsonObject.flatMap { (joint, axes) -> axes.jsonObject.map { (axis, deg) -> "$joint.$axis" to deg.jsonPrimitive.float } }.toMap()
    }

    @Test fun theFittingToolHasTheMovementsOfTheApp() {
        val saved = read(File("../../tools/anatomia/movimientos.json").readText())
        val all = everyAnimation(File("src/main/assets/exercise_clips.json").readText(), MeasuredSkeleton.model.skeleton)
        val (fitted, pending) = if (System.getenv("FIT_ALL") == "1") all to emptyList() else all.partition { clip -> saved.keys.any { it.startsWith("clip ${clip.id} ") } }
        println("Clips sin ajustar todavía (${pending.size}): ${pending.joinToString { it.id }}")
        // Un clip ajustado que ya no existe sigue saliendo: sus posturas «sobran».
        val now = poses(fitted)
        val changed = (now.keys + saved.keys).mapNotNull { name ->
            val a = now[name] ?: return@mapNotNull "$name sobra"
            val b = saved[name] ?: return@mapNotNull "$name falta"
            val off = (a.keys + b.keys).maxOf { abs((a[it] ?: 0f) - (b[it] ?: 0f)) }
            if (off > MAX_DEG) "$name se aparta $off°" else null
        }
        val fresh = File("build/movimientos.json").apply { parentFile.mkdirs() }
        if (changed.isEmpty()) fresh.delete() else fresh.writeText(write(now))
        assertTrue("tools/anatomia/movimientos.json está viejo (el bueno, en ${fresh.absolutePath}): ${changed.size} de ${now.size}; ${changed.take(5)}", changed.isEmpty())
    }

    private companion object {
        const val MAX_DEG = 0.05f
    }
}
