package com.estudiosgym.app.data.technique

import com.estudiosgym.app.domain.technique.Point
import com.estudiosgym.app.domain.technique.PoseFrame
import com.estudiosgym.app.domain.technique.PoseTrack
import java.io.File
import java.io.IOException
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Guarda y lee los puntos extraídos de un vídeo (`pose.gz`): GZIP de
 * `{"v":1,"w":…,"h":…,"frames":[[timeMs,[[[x,y,z,vis]×33],…]],…]}` con 4 decimales.
 * Cada fotograma lleva una lista de personas (puede estar vacía).
 */
object PoseTrackFile {
    private const val VERSION = 1
    private const val LANDMARKS = 33

    fun write(track: PoseTrack, out: File) {
        GZIPOutputStream(out.outputStream().buffered()).bufferedWriter(Charsets.UTF_8).use { w ->
            w.write("{\"v\":$VERSION,\"w\":${track.width},\"h\":${track.height},\"frames\":[")
            track.frames.forEachIndexed { i, frame ->
                if (i > 0) w.write(",")
                w.write("[${frame.timeMs},[")
                frame.people.forEachIndexed { p, person ->
                    if (p > 0) w.write(",")
                    w.write("[")
                    person.forEachIndexed { k, pt ->
                        if (k > 0) w.write(",")
                        w.write("[${num(pt.x)},${num(pt.y)},${num(pt.z)},${num(pt.visibility)}]")
                    }
                    w.write("]")
                }
                w.write("]]")
            }
            w.write("]}")
        }
    }

    /** Lanza [IOException] si el archivo no es de este formato o de esta versión. */
    fun read(file: File): PoseTrack {
        try {
            val text = GZIPInputStream(file.inputStream().buffered()).bufferedReader(Charsets.UTF_8)
                .use { it.readText() }
            val root = Json.parseToJsonElement(text).jsonObject
            if (root["v"]?.jsonPrimitive?.int != VERSION) throw IOException("Versión no admitida")
            val frames = root.getValue("frames").jsonArray.map { f ->
                val arr = f.jsonArray
                val people = arr[1].jsonArray.map { person ->
                    val pts = person.jsonArray
                    if (pts.size != LANDMARKS) throw IOException("Postura incompleta")
                    Array(LANDMARKS) { k ->
                        val p = pts[k].jsonArray
                        Point(p[0].jsonPrimitive.float, p[1].jsonPrimitive.float,
                            p[2].jsonPrimitive.float, p[3].jsonPrimitive.float)
                    }
                }
                PoseFrame(arr[0].jsonPrimitive.long, people)
            }
            return PoseTrack(root.getValue("w").jsonPrimitive.int, root.getValue("h").jsonPrimitive.int, frames)
        } catch (e: IOException) {
            throw e
        } catch (e: Exception) {
            throw IOException("Archivo de postura no válido", e)
        }
    }

    // Siempre con punto decimal, sea cual sea el idioma del móvil.
    private fun num(v: Float): String = String.format(Locale.ROOT, "%.4f", v)
}
