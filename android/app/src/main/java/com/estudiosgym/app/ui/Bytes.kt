package com.estudiosgym.app.ui

import java.util.Locale

private val ES = Locale.forLanguageTag("es-ES")

/** Tamaño en megabytes decimales (1 MB = 1 000 000 B), igual que lo muestra Android: «12,3 MB»; un tamaño mínimo es «menos de 0,1 MB». */
fun megabytes(bytes: Long): String {
    if (bytes in 1..49_999) return "menos de 0,1 MB"
    return String.format(ES, "%.1f MB", bytes / 1_000_000.0)
}
