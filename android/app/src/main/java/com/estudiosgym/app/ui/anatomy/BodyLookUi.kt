package com.estudiosgym.app.ui.anatomy

import android.util.Log
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.estudiosgym.app.App
import com.estudiosgym.app.data.anatomy.AnatomyRepository
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.BodyLook
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

/** La piel para una vista: `model` es `null` mientras carga y si no se puede leer (`failed`). */
internal class LoadedSkin(val model: AnatomyModel?, val failed: Boolean)

/** La piel de `skin.bin`, leída fuera del hilo principal una sola vez para toda la app. */
@Composable
internal fun rememberSkin(): LoadedSkin = rememberFromSkin("sin piel", { skinNow() }, { skin() })

/** La cabeza del aspecto Anatomía, o `null` mientras carga y si no se puede sacar (entonces se dibuja el cráneo). */
@Composable
internal fun rememberHead(): AnatomyModel? = rememberFromSkin("sin cabeza", { headNow() }, { head() }).model

/** Lo que sale de `skin.bin`: lo ya leído sin esperar y, si no, cargado fuera del hilo principal. El fallo queda en el registro. */
@Composable
private fun rememberFromSkin(
    missing: String,
    now: AnatomyRepository.() -> Result<AnatomyModel>?,
    load: suspend AnatomyRepository.() -> Result<AnatomyModel>,
): LoadedSkin {
    val context = LocalContext.current
    val anatomy = (context.applicationContext as App).anatomy
    val forcedBad = remember(context) { AnatomyDebug.forcedBadSkin(context) }
    val result by produceState(anatomy.now(), anatomy) { value = anatomy.load() }
    val error = result?.exceptionOrNull()
    LaunchedEffect(error) { if (error != null) Log.w("AnatomyGL", "$missing: ${error.message}", error) }
    if (forcedBad) return LoadedSkin(null, failed = true)
    return LoadedSkin(result?.getOrNull(), failed = error != null)
}

/**
 * Los dos aspectos, «Animación» y «Anatomía». Con la piel dañada no sale. Mientras carga ocupa ya su sitio, sin verse ni
 * anunciarse, para que los mandos no salten.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun BodyLookButtons(skin: LoadedSkin, look: BodyLook, onLook: (BodyLook) -> Unit, modifier: Modifier = Modifier) {
    if (skin.failed) return
    val ready = skin.model != null
    SingleChoiceSegmentedButtonRow(if (ready) modifier else modifier.alpha(0f).clearAndSetSemantics {}) {
        BodyLook.entries.forEachIndexed { i, option ->
            SegmentedButton(
                selected = option == look,
                onClick = { onLook(option) },
                enabled = ready,
                shape = SegmentedButtonDefaults.itemShape(i, BodyLook.entries.size),
                icon = {}, // sin la marca: en pantallas estrechas no cabe junto al texto
                label = { Text(option.label, maxLines = 1, style = MaterialTheme.typography.labelMedium) },
            )
        }
    }
}

/** El aspecto elegido (uno para toda la app) y cómo cambiarlo; se guarda al momento. */
@Composable
internal fun rememberBodyLook(): Pair<BodyLook, (BodyLook) -> Unit> {
    val store = (LocalContext.current.applicationContext as App).settings
    val settings by store.training.collectAsState(store.current)
    val scope = rememberCoroutineScope()
    // Sin esperar a otro turno del hilo: el cambio queda hecho aunque la pantalla se cierre justo después.
    return settings.bodyLook to { look -> scope.launch(start = CoroutineStart.UNDISPATCHED) { store.update { it.copy(bodyLook = look) } } }
}
