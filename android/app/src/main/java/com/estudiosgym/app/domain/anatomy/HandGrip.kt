package com.estudiosgym.app.domain.anatomy

/**
 * Cómo se cierra la mano según el grosor de lo que agarra: nudillos (`fingers`), falanges (`fingertips`) y pulgar (`thumb`), en grados.
 * Medido con la malla de la mano y un cilindro apoyado en la palma: con estos ángulos los dedos tocan sin meterse más de 2 mm. Entre
 * dos grosores se interpola y fuera de la tabla vale el último. Desde unos 45 mm el pulgar ya no se abre más y no llega a rodearlo: eso
 * ya no se agarra, se apoya la palma encima (`contact` = `palm`) y la mano se curva lo mismo.
 */
internal object HandGrip {
    /** Grosor (mm) si no se sabe: el de una barra. */
    const val BAR_MM = 28.0

    /** Las articulaciones que se cierran, sin lado, todas con el eje `flex`. */
    val JOINTS = listOf("fingers", "fingertips", "thumb")

    /** Una mano suelta no tiene los dedos tiesos. */
    val RELAXED = doubleArrayOf(15.0, 20.0, 10.0)
    val OPEN = doubleArrayOf(0.0, 0.0, 0.0)

    private val TABLE = arrayOf(
        doubleArrayOf(20.0, 68.0, 58.0, 32.0), doubleArrayOf(28.0, 60.0, 50.0, 42.0), doubleArrayOf(35.0, 50.0, 55.0, 48.0),
        doubleArrayOf(45.0, 43.0, 52.0, 60.0), doubleArrayOf(60.0, 36.0, 44.0, 60.0), doubleArrayOf(80.0, 26.0, 38.0, 60.0),
        doubleArrayOf(100.0, 22.0, 26.0, 60.0), doubleArrayOf(200.0, 12.0, 14.0, 45.0),
    )

    /** La palma apoyada sobre algo redondo de `mm` de diámetro: los dedos lo siguen y el pulgar se queda abierto, a su lado. */
    fun drape(mm: Double, out: DoubleArray) {
        close(mm, out)
        out[2] = 0.0
    }

    /** Deja en `out` los tres ángulos para un mango de `mm` de diámetro. */
    fun close(mm: Double, out: DoubleArray) {
        var k = 0
        while (k < TABLE.size - 2 && TABLE[k + 1][0] < mm) k++
        val a = TABLE[k]; val b = TABLE[k + 1]
        val s = ((mm - a[0]) / (b[0] - a[0])).coerceIn(0.0, 1.0)
        for (c in 0..2) out[c] = a[c + 1] + (b[c + 1] - a[c + 1]) * s
    }
}
