package com.estudiosgym.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.estudiosgym.app.domain.ScoreBand

private val Light = lightColorScheme(
    primary = Color(0xFF1F6F5C),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFCDEBE1),
    onPrimaryContainer = Color(0xFF00201A),
    secondary = Color(0xFF4B635B),
    secondaryContainer = Color(0xFFFFE8C7),
    onSecondaryContainer = Color(0xFF2A1800),
    surface = Color(0xFFFAFDFA),
    background = Color(0xFFFAFDFA),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFF8FD5BE),
    onPrimary = Color(0xFF00382D),
    primaryContainer = Color(0xFF005142),
    onPrimaryContainer = Color(0xFFCDEBE1),
    secondary = Color(0xFFB2CCC2),
    secondaryContainer = Color(0xFF5A4300),
    onSecondaryContainer = Color(0xFFFFE8C7),
    surface = Color(0xFF101413),
    background = Color(0xFF101413),
)

@Composable
fun EstudiosTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = if (isSystemInDarkTheme()) Dark else Light, content = content)
}

/** Colores de la nota de fiabilidad: verde ≥70, ámbar 45–69, rojo <45. */
fun ScoreBand.color(): Color = when (this) {
    ScoreBand.GREEN -> Color(0xFF2E7D32)
    ScoreBand.AMBER -> Color(0xFFB26A00)
    ScoreBand.RED -> Color(0xFFC62828)
}
