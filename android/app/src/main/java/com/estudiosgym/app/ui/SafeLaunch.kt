package com.estudiosgym.app.ui

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * Lanza [block]; si falla (un error de la base de datos, por ejemplo) se llama a [onError] en lugar de cerrar la app.
 * La cancelación no es un fallo: se vuelve a lanzar.
 */
fun CoroutineScope.launchSafely(onError: (Exception) -> Unit, block: suspend () -> Unit): Job = launch {
    try {
        block()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        onError(e)
    }
}

/** Texto común para avisar de que algo no se ha podido guardar. */
const val SAVE_FAILED_TEXT = "No se ha podido guardar el cambio. Inténtalo de nuevo."
