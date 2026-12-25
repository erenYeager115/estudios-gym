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

/** Altura mínima de la tarjeta de selección. */
private const val MIN_CARD_HEIGHT = 76f

/** El relleno de arriba y abajo de la tarjeta, sumados. */
private const val CARD_PADDING = 8f

/** Por debajo de este ancho de pantalla, o por encima de esta escala de letra, los botones de la tarjeta van en línea propia. */
private const val NARROW_SCREEN = 340f
private const val BIG_TEXT = 1.3f

/** Si los botones de la tarjeta de selección van debajo del texto en vez de a su derecha. */
internal fun cardButtonsBelow(screenWidth: Float, fontScale: Float): Boolean = fontScale > BIG_TEXT || screenWidth < NARROW_SCREEN

/**
 * El alto de la tarjeta de selección, en dp: el de su texto más largo (título y detalle de dos líneas) más lo que ocupen
 * los botones que vayan en línea propia. No depende de lo elegido: así elegir o acercar no cambia el tamaño del 3D.
 */
internal fun selectionCardHeight(titleLine: Float, detailLine: Float, buttonsBlock: Float): Float =
    maxOf(MIN_CARD_HEIGHT, 2 * titleLine + 2 * detailLine + CARD_PADDING) + buttonsBlock

/**
 * Si en vertical la página debe desplazarse porque al cuerpo le quedaría menos de [MIN_BODY_HEIGHT]. Todo en dp. Ninguno de
 * los datos depende del modo elegido (los créditos cuentan hasta su tope aunque se enseñen enteros): así no oscila.
 */
internal fun pageMustScroll(height: Float, controls: Float, card: Float, credits: Float): Boolean =
    height - PORTRAIT_GAPS - controls - card - minOf(credits, CREDITS_MAX_HEIGHT.value) < MIN_BODY_HEIGHT
