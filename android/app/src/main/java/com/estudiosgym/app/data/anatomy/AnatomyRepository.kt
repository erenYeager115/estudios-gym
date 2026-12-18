package com.estudiosgym.app.data.anatomy

import android.content.res.AssetManager
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.MuscleInfo
import com.estudiosgym.app.domain.anatomy.MuscleZone
import com.estudiosgym.app.domain.anatomy.Rig
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import com.estudiosgym.app.domain.anatomy.parseMuscleInfo
import com.estudiosgym.app.domain.anatomy.parseRig
import com.estudiosgym.app.domain.anatomy.parseZones
import com.estudiosgym.app.domain.training.Muscle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Lee de los recursos el modelo 3D (`anatomy.bin`), los textos (`anatomy_es.json`) y las zonas de unión
 * (`anatomy_zones.json`) y el esqueleto articulado (`anatomy_rig.json`), cada uno **una sola vez** y en el hilo de entrada/salida, y guarda el resultado
 * (también si falló) mientras viva la app. Un archivo roto no estropea a los otros: la lista de músculos
 * y las fichas siguen funcionando sin el 3D, y el 3D sin los textos.
 */
class AnatomyRepository(private val assets: AssetManager) {

    private fun text(name: String) = assets.open(name).bufferedReader(Charsets.UTF_8).use { it.readText() }

    private val model = AnatomyCached { parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() }) }
    private val info = AnatomyCached { parseMuscleInfo(text("anatomy_es.json")) }
    private val zones = AnatomyCached { parseZones(text("anatomy_zones.json")) }
    private val rig = AnatomyCached { parseRig(text("anatomy_rig.json")) }

    suspend fun model(): Result<AnatomyModel> = model.get()

    /** Los textos de los 27 músculos; fallo si el JSON está roto o incompleto. */
    suspend fun muscleInfo(): Result<Map<Muscle, MuscleInfo>> = info.get()

    /** Zonas de origen e inserción (lado derecho y centro) de cada músculo. */
    suspend fun zones(): Result<Map<Muscle, List<MuscleZone>>> = zones.get()

    /** El esqueleto articulado para las poses; si falla, el cuerpo y las fichas siguen igual (solo faltan las animaciones). */
    suspend fun rig(): Result<Rig> = rig.get()
}

/**
 * Lee un recurso una sola vez y guarda el resultado, también si falló. Excepción: si falta memoria
 * (`OutOfMemoryError`) el fallo se devuelve pero **no se guarda**, para que la siguiente vez que se abra se reintente
 * en vez de quedarse sin 3D hasta cerrar la app.
 */
internal class AnatomyCached<T>(private val read: () -> T) {
    private val lock = Mutex()
    private var loaded: Result<T>? = null

    suspend fun get(): Result<T> = lock.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            try {
                Result.success(read())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } catch (e: OutOfMemoryError) {
                return@withContext Result.failure<T>(e) // sin guardar
            }
        }.also { if (it.exceptionOrNull() !is OutOfMemoryError) loaded = it }
    }
}
