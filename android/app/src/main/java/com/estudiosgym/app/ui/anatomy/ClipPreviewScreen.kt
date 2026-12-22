package com.estudiosgym.app.ui.anatomy

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.estudiosgym.app.data.anatomy.AnatomyRepository
import com.estudiosgym.app.domain.anatomy.AnatomyFormatException
import com.estudiosgym.app.domain.anatomy.AnatomyModel
import com.estudiosgym.app.domain.anatomy.Clip
import com.estudiosgym.app.ui.components.BackTopBar

/** Título de la pantalla y de su entrada en Ajustes. */
const val CLIP_PREVIEW_TITLE = "Animaciones de prueba"

/** Ajustes › Animaciones de prueba: la lista de clips y, al tocar uno, su [ClipPlayer]. «Atrás» vuelve a la lista. */
@Composable
fun ClipPreviewScreen(anatomy: AnatomyRepository, onBack: () -> Unit) {
    val context = LocalContext.current
    val loaded by produceState<Result<Pair<AnatomyModel, List<Clip>>>?>(null, anatomy) {
        value = if (AnatomyDebug.forcedBadModel(context)) Result.failure(AnatomyFormatException("modelo dañado simulado (solo en depuración)"))
        else anatomy.clips().mapCatching { clips -> anatomy.model().getOrThrow() to clips }
    }
    var openId by rememberSaveable { mutableStateOf<String?>(null) }
    val close = { openId = null }
    val open = remember(loaded, openId) { loaded?.getOrNull()?.second?.firstOrNull { it.id == openId } }
    BackHandler(enabled = openId != null, onBack = close)

    Scaffold(topBar = { BackTopBar(open?.nameEs ?: CLIP_PREVIEW_TITLE, if (openId != null) close else onBack) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize()) {
            val result = loaded
            when {
                result == null -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                result.isFailure -> ClipUnavailable(result.exceptionOrNull()?.message ?: "Error desconocido.", Modifier.padding(16.dp))
                open != null -> Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                    ClipPlayer(result.getOrThrow().first, open, Modifier.weight(1f).fillMaxWidth())
                    BodyCredits(Modifier.padding(vertical = 8.dp))
                }
                else -> LazyColumn(Modifier.fillMaxSize()) {
                    items(result.getOrThrow().second, key = { it.id }) { clip ->
                        ListItem(headlineContent = { Text(clip.nameEs) }, modifier = Modifier.clickable { openId = clip.id })
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}
