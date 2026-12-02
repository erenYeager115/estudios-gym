package com.estudiosgym.app.ui.study

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.PdfResult
import com.estudiosgym.app.data.model.Evidence
import com.estudiosgym.app.data.model.Study
import com.estudiosgym.app.domain.RelatedView
import com.estudiosgym.app.domain.categoryLabel
import com.estudiosgym.app.domain.designLabel
import com.estudiosgym.app.domain.relativeAge
import com.estudiosgym.app.domain.relationSentence
import com.estudiosgym.app.ui.components.ScoreBadge
import com.estudiosgym.app.ui.components.SectionHeader
import com.estudiosgym.app.ui.components.StudyRow
import kotlinx.coroutines.launch

private val TABS = listOf("Resumen", "Fiabilidad", "Relacionados")
private const val AUTOMATIC = "Interpretación automática: puede contener errores."

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudyScreen(viewModel: StudyViewModel, onBack: () -> Unit, onOpenStudy: (String) -> Unit) {
    val study by viewModel.study.collectAsStateWithLifecycle()
    val saved by viewModel.saved.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Volver") }
                },
                actions = {
                    IconButton(onClick = viewModel::toggleSaved) {
                        Icon(
                            if (saved) Icons.Filled.Star else Icons.Filled.StarBorder,
                            contentDescription = if (saved) "Quitar de guardados" else "Guardar",
                            tint = if (saved) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        val current = study
        if (current == null) {
            Text("Este estudio ya no está en el catálogo.", Modifier.padding(padding).padding(16.dp))
        } else {
            StudyContent(current, viewModel, snackbar, onOpenStudy, Modifier.padding(padding))
        }
    }
}

@Composable
private fun StudyContent(
    study: Study,
    viewModel: StudyViewModel,
    snackbar: SnackbarHostState,
    onOpenStudy: (String) -> Unit,
    modifier: Modifier,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    val related by viewModel.related.collectAsStateWithLifecycle()
    Column(modifier.fillMaxSize()) {
        Header(study, viewModel)
        PrimaryTabRow(selectedTabIndex = tab) {
            TABS.forEachIndexed { index, label ->
                Tab(selected = tab == index, onClick = { tab = index }, text = { Text(label) })
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            when (tab) {
                0 -> SummaryTab(study, related, viewModel, onOpenStudy)
                1 -> ScoreTab(study)
                else -> RelatedTab(study, related, viewModel, onOpenStudy)
            }
        }
        Actions(study, viewModel, snackbar)
    }
}

@Composable
private fun Header(study: Study, viewModel: StudyViewModel) {
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.Top) {
            Text(study.displayTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f),
                maxLines = 4, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            Spacer(Modifier.width(12.dp))
            ScoreBadge(study.score.total, study.score.provisional, size = 52)
        }
        Text(
            (study.categories.map(::categoryLabel) + relativeAge(study.publishedDate, viewModel.today()))
                .joinToString(" · "),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (study.retracted) {
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                Text(
                    "Este estudio se ha retractado: sus resultados no son fiables.",
                    Modifier.padding(12.dp),
                    color = MaterialTheme.colorScheme.onErrorContainer,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
private fun SummaryTab(study: Study, related: RelatedView?, viewModel: StudyViewModel, onOpenStudy: (String) -> Unit) {
    related?.newerEvidence?.firstOrNull()?.let { (evidence, newer) ->
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onOpenStudy(newer.id) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
        ) {
            Column(Modifier.padding(12.dp)) {
                Text("Hay evidencia más reciente", fontWeight = FontWeight.Bold)
                Text("${relationSentence(evidence)}: ${newer.displayTitle}", style = MaterialTheme.typography.bodySmall)
                Text(AUTOMATIC, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
    val summary = study.summary
    if (summary == null) {
        Text("Resumen pendiente", style = MaterialTheme.typography.titleMedium)
        Text(
            "Aún no hay resumen en español. Este es el resumen oficial del estudio, en inglés:",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        LaunchedEffect(study.id) { viewModel.loadAbstract() }
        val abstract by viewModel.abstract.collectAsStateWithLifecycle()
        when (val state = abstract) {
            AbstractState.Loading -> CircularProgressIndicator()
            is AbstractState.Loaded -> Text(state.text, style = MaterialTheme.typography.bodyMedium)
            AbstractState.Failed -> {
                Text("No se ha podido cargar el resumen oficial.")
                TextButton(onClick = viewModel::loadAbstract) { Text("Reintentar") }
            }
        }
        return
    }
    Text(summary.oneLine, style = MaterialTheme.typography.titleMedium)
    if (summary.why.isNotBlank()) {
        SectionHeader("Por qué")
        Text(summary.why, style = MaterialTheme.typography.bodyMedium)
    }
    if (summary.limitations.isNotEmpty()) {
        SectionHeader("Limitaciones")
        summary.limitations.forEach { Text("• $it", style = MaterialTheme.typography.bodyMedium) }
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(
        if (summary.source == "fulltext") "Resumido del texto completo." else "Resumido del resumen oficial.",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(AUTOMATIC, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun ScoreTab(study: Study) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        ScoreBadge(study.score.total, study.score.provisional, size = 64)
        Spacer(Modifier.width(12.dp))
        Text(
            "Nota ${study.score.total} de 100" + if (study.score.provisional) " (provisional)" else "",
            style = MaterialTheme.typography.titleMedium,
        )
    }
    study.score.parts.forEach { part ->
        Row(Modifier.fillMaxWidth()) {
            Text(part.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
            Text("${part.points}/${part.max}", fontWeight = FontWeight.Bold)
        }
    }
    if (study.score.provisional) {
        Text(
            "Provisional: faltan datos (participantes, duración o estudios incluidos) que se completan al resumirlo.",
            style = MaterialTheme.typography.bodySmall,
        )
    }
    HorizontalDivider(Modifier.padding(vertical = 8.dp))
    Text(
        "Orientativa: resume el tipo de estudio, su tamaño y sus citas, no su calidad completa.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun RelatedTab(study: Study, related: RelatedView?, viewModel: StudyViewModel, onOpenStudy: (String) -> Unit) {
    val today = viewModel.today()
    if (related != null) {
        val evidenceGroups = listOf(
            "Este estudio actualiza a" to related.updates,
            "Evidencia más reciente" to related.newerEvidence,
            "Comparaciones" to related.comparisons,
        ).filter { it.second.isNotEmpty() }
        if (evidenceGroups.isNotEmpty()) {
            Text(AUTOMATIC, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        evidenceGroups.forEach { (title, items) ->
            SectionHeader(title)
            items.forEach { (evidence, other) -> EvidenceItem(evidence, other) { onOpenStudy(other.id) } }
        }
        if (related.similar.isNotEmpty()) {
            SectionHeader("Estudios parecidos")
            related.similar.forEach { StudyRow(it, today, onClick = { onOpenStudy(it.id) }) }
        }
    }
    SectionHeader("Ficha")
    Text(study.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
    if (study.authors.isNotBlank()) Text(study.authors, style = MaterialTheme.typography.bodySmall)
    Text(
        listOf(study.journal, designLabel(study.design), study.published).filter { it.isNotBlank() }.joinToString(" · "),
        style = MaterialTheme.typography.bodySmall,
    )
}

@Composable
private fun EvidenceItem(evidence: Evidence, other: Study, onClick: () -> Unit) {
    Card(Modifier.fillMaxWidth().clickable(onClick = onClick)) {
        Column(Modifier.padding(12.dp)) {
            Text(relationSentence(evidence).orEmpty(), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(other.displayTitle, style = MaterialTheme.typography.bodyMedium)
            if (evidence.explanation.isNotBlank()) {
                Text(evidence.explanation, style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun Actions(study: Study, viewModel: StudyViewModel, snackbar: SnackbarHostState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloading by viewModel.downloading.collectAsStateWithLifecycle()

    fun download() = scope.launch {
        when (val result = viewModel.downloadPdf()) {
            is PdfResult.Saved -> {
                val action = snackbar.showSnackbar("PDF guardado en Descargas", actionLabel = "Abrir")
                if (action == SnackbarResult.ActionPerformed) openUri(context, result.uri, "application/pdf")
            }
            else -> {
                val action = snackbar.showSnackbar("No se ha podido descargar el PDF", actionLabel = "Abrir en la web")
                if (action == SnackbarResult.ActionPerformed) openUri(context, study.links.web, null)
            }
        }
    }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) download()
        else scope.launch { snackbar.showSnackbar("Sin permiso no se puede guardar en Descargas") }
    }

    Row(
        Modifier.fillMaxWidth().padding(16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (study.links.pdf != null) {
            Button(
                onClick = {
                    val needsPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.Q &&
                        ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
                        PackageManager.PERMISSION_GRANTED
                    if (needsPermission) permission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE) else download()
                },
                enabled = !downloading,
                modifier = Modifier.weight(1f),
            ) { Text(if (downloading) "Descargando…" else "Descargar PDF") }
        }
        OutlinedButton(onClick = { openUri(context, study.links.web, null) }, modifier = Modifier.weight(1f)) {
            Text("Abrir en la web")
        }
    }
}

private fun openUri(context: Context, uri: String, mimeType: String?) {
    val intent = Intent(Intent.ACTION_VIEW).apply {
        if (mimeType != null) setDataAndType(uri.toUri(), mimeType) else data = uri.toUri()
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(intent)
    } catch (e: ActivityNotFoundException) {
        // Sin app para abrirlo: no se puede hacer nada más desde aquí.
    } catch (e: RuntimeException) {
        // Una URI que el sistema no deja compartir no debe cerrar la app.
    }
}
