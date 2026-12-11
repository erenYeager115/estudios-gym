package com.estudiosgym.app.ui.studies

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.estudiosgym.app.data.CatalogRepository
import com.estudiosgym.app.domain.ExploreQuery
import com.estudiosgym.app.domain.Sort
import com.estudiosgym.app.domain.applyQuery
import com.estudiosgym.app.domain.categoryLabel
import com.estudiosgym.app.ui.components.BackTopBar
import com.estudiosgym.app.ui.explore.StudyLazyList

/** Los estudios de un músculo, de mejor a peor nota. Se llega desde la ficha de un ejercicio. */
@Composable
fun CategoryStudiesScreen(repository: CatalogRepository, code: String, onBack: () -> Unit, onOpenStudy: (String) -> Unit) {
    val studies by repository.studies.collectAsStateWithLifecycle()
    val today = repository.today()
    val results = remember(studies, code) { applyQuery(studies, ExploreQuery(category = code, sort = Sort.SCORE), today) }
    Scaffold(topBar = { BackTopBar(categoryLabel(code), onBack) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            if (results.isEmpty()) Text("Todavía no hay estudios de esta categoría.", Modifier.padding(16.dp))
            else StudyLazyList(results, today, onOpenStudy)
        }
    }
}
