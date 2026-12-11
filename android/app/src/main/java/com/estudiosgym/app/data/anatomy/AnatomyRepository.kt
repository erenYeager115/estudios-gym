package com.estudiosgym.app.data.anatomy

import android.content.res.AssetManager
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.parseAnatomy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/** Lee `assets/anatomy.bin` una sola vez y guarda el resultado (también si falló) mientras viva la app. */
class AnatomyRepository(private val assets: AssetManager) {

    private val lock = Mutex()
    private var loaded: Result<AnatomyModel>? = null

    suspend fun model(): Result<AnatomyModel> = lock.withLock {
        loaded ?: withContext(Dispatchers.IO) {
            try {
                Result.success(parseAnatomy(assets.open("anatomy.bin").use { it.readBytes() }))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Result.failure(e)
            } catch (e: OutOfMemoryError) {
                Result.failure(e)
            }
        }.also { loaded = it }
    }
}
