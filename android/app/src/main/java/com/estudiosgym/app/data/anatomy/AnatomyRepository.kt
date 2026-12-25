package com.estudiosgym.app.data.anatomy

import android.content.res.AssetManager
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.domain.anatomy.ClipLibrary
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.cartoonHead
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseClipIds
import com.estudiosgym.app.domain.anatomy.parseClipLibrary
import com.estudiosgym.app.domain.anatomy.parseMuscleInfo
import com.estudiosgym.app.domain.anatomy.parseSkin
import com.estudiosgym.app.domain.anatomy.parseZones
import com.estudiosgym.app.domain.training.Muscle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Lee de los recursos el modelo 3D con su esqueleto (`anatomy.bin`), la piel (`skin.bin`), los textos (`anatomy_es.json`), las zonas de unión
 * (`anatomy_zones.json`) y los clips de ejercicios (`exercise_clips.json`), cada uno **una sola vez** y en el hilo de entrada/salida, y guarda lo leído
 * mientras viva la app (un fallo no se guarda: la siguiente vez se vuelve a intentar). Un archivo roto no estropea a los otros: la lista de músculos
 * y las fichas siguen funcionando sin el 3D, y el 3D sin los textos.
 */
class AnatomyRepository(private val assets: AssetManager) {

    private fun text(name: String) = assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private val model = AnatomyCached { parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() }) }
    private val skin = AnatomyCached { parseSkin(assets.open("skin.bin").use { it.readBytes() }, model().getOrThrow().skeleton) }
    private val head = AnatomyCached { cartoonHead(skin().getOrThrow(), model().getOrThrow()) }
    private val info = AnatomyCached { parseMuscleInfo(text("anatomy_es.json")) }
    private val zones = AnatomyCached { parseZones(text("anatomy_zones.json")) }
    private val library = AnatomyCached { parseClipLibrary(text("exercise_clips.json"), model().getOrThrow().skeleton) }

    private val clipIds = AnatomyCached { parseClipIds(text("exercise_clips.json")) }

    suspend fun model(): Result<AnatomyModel> = model.get()

    /** La piel de cuerpo entero, que sigue las mismas posturas que [model]. Solo se lee si alguien la pide; sin modelo tampoco la hay. */
    suspend fun skin(): Result<AnatomyModel> = skin.get()

    /** La piel si ya se leyó sin esperar; así la segunda vista no empieza sin ella. */
    fun skinNow(): Result<AnatomyModel>? = skin.peek()

    /** La cabeza de dibujo animado, sacada de la piel; sin piel no la hay. */
    suspend fun head(): Result<AnatomyModel> = head.get()

    fun headNow(): Result<AnatomyModel>? = head.peek()

    /** Si el ejercicio tiene animación (sin cargar el modelo); falla si no se puede leer el archivo de clips. */
    suspend fun hasClip(exerciseId: String): Result<Boolean> = clipIds.get().map { exerciseId in it }

    /** La animación de un ejercicio, o null si no tiene. Para los que no tienen no se carga el modelo. */
    suspend fun clipFor(exerciseId: String): Result<Clip?> = clipIds.get().mapCatching { ids ->
        if (exerciseId !in ids) null else library.get().getOrThrow().forExercise(exerciseId)
    }

    /** Los textos de los 27 músculos; fallo si el JSON está roto o incompleto. */
    suspend fun muscleInfo(): Result<Map<Muscle, MuscleInfo>> = info.get()

    /** Zonas de origen e inserción (lado derecho y centro) de cada músculo. */
    suspend fun zones(): Result<Map<Muscle, List<MuscleZone>>> = zones.get()

}

/**
 * Lee un recurso y guarda el resultado si salió bien. Un fallo (también de memoria) se devuelve pero **no se guarda**: así
 * «Reintentar», o volver a abrir la pantalla, lo lee otra vez. La lectura llega hasta el final aunque quien la pidió se
 * vaya, para no tirar lo leído.
 */
internal class AnatomyCached<T>(private val read: suspend () -> T) {
    private val lock = Mutex()
    @Volatile private var loaded: Result<T>? = null

    /** Lo ya guardado, o `null` si aún no se ha leído bien. */
    fun peek(): Result<T>? = loaded

    suspend fun get(): Result<T> = lock.withLock {
        loaded ?: withContext(NonCancellable + Dispatchers.IO) {
            try {
                // Se guarda aquí dentro: al volver, `withContext` lanza si quien esperaba ya se ha cancelado.
                Result.success(read()).also { loaded = it }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } catch (e: OutOfMemoryError) {
                Result.failure(e)
            }
        }
    }
}
