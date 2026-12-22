package com.estudiosgym.app.domain.training

/** Las estrellas que el usuario puede poner a un ejercicio. */
val RATING_STARS = 1..5

/** Lo que queda al tocar la estrella [tapped] teniendo [current]: tocar la que ya está la quita. */
fun tappedRating(current: Int?, tapped: Int): Int? = if (current == tapped) null else tapped
