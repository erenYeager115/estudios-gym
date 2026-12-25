package com.estudiosgym.app.ui.components

import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.TextUnit

/** Cuánto hay que encoger un texto de ancho [widest] para que quepa en [available]: 1 si ya cabe. */
fun fitScale(widest: Float, available: Float): Float =
    if (widest <= 0f || widest <= available) 1f else available / widest

/** La letra y el espaciado encogidos a la vez, para que el ancho baje en la misma proporción. */
fun TextStyle.scaled(scale: Float): TextStyle =
    copy(fontSize = fontSize.scaled(scale), letterSpacing = letterSpacing.scaled(scale))

private fun TextUnit.scaled(scale: Float): TextUnit = if (this == TextUnit.Unspecified) this else this * scale
