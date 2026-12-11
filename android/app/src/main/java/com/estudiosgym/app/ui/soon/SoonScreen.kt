package com.estudiosgym.app.ui.soon

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.estudiosgym.app.ui.components.SectionTopBar

@Composable
fun SoonScreen(title: String) {
    Scaffold(topBar = { SectionTopBar(title) }) { padding ->
        Box(Modifier.padding(padding).fillMaxSize(), Alignment.Center) {
            Text("Próximamente", style = MaterialTheme.typography.titleMedium)
        }
    }
}
