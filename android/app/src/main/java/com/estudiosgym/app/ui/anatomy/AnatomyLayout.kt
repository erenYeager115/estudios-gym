package com.estudiosgym.app.ui.anatomy

import androidx.compose.ui.unit.dp

/** En vertical, lo más que ocupan los créditos cuando la página no se desplaza; a letra normal caben enteros. */
internal val CREDITS_MAX_HEIGHT = 112.dp

/** Por debajo de este alto el cuerpo en 3D ya no se ve bien y la página entera pasa a desplazarse. */
private const val MIN_BODY_HEIGHT = 220f

/** El alto del cuerpo cuando la página se desplaza. */
internal val SCROLLING_BODY_HEIGHT = 280.dp

/** Lo que suman en vertical los huecos entre las partes: el de arriba, los de separación y el de debajo de los créditos. */
private const val PORTRAIT_GAPS = 44f

/**
 * Si en vertical la página debe desplazarse porque al cuerpo le quedaría menos de [MIN_BODY_HEIGHT]. Todo en dp. Ninguno de
 * los datos depende del modo elegido (los créditos cuentan hasta su tope aunque se enseñen enteros): así no oscila.
 */
internal fun pageMustScroll(height: Float, controls: Float, card: Float, credits: Float): Boolean =
    height - PORTRAIT_GAPS - controls - card - minOf(credits, CREDITS_MAX_HEIGHT.value) < MIN_BODY_HEIGHT
