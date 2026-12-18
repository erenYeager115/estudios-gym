package com.estudiosgym.app.domain.technique

/** Un punto colocado a mano para construir posturas sintéticas en las pruebas. */
class Placed(val landmark: Landmark, val x: Float, val y: Float, val visibility: Float)

fun lm(landmark: Landmark, x: Float, y: Float, visibility: Float = 0.9f) =
    Placed(landmark, x, y, visibility)

/** Postura de 33 puntos; los que no se indican quedan en (0, 0) con visibilidad 0. */
fun poseOf(vararg placed: Placed): Array<Point> {
    val points = Array(33) { Point(0f, 0f, 0f, 0f) }
    for (p in placed) points[p.landmark.index] = Point(p.x, p.y, 0f, p.visibility)
    return points
}

/**
 * Persona de lado, de pie, mirando a la derecha, con las dos mitades del cuerpo con la
 * misma visibilidad salvo que se indique otra para cada lado. Imagen cuadrada.
 */
fun standingPose(
    leftVis: Float = 0.9f,
    rightVis: Float = 0.9f,
    shoulderX: Float = 0.5f,
    hipX: Float = 0.5f,
): Array<Point> {
    fun side(s: Side, v: Float): List<Placed> {
        val l = s == Side.LEFT
        fun id(a: Landmark, b: Landmark) = if (l) a else b
        return listOf(
            lm(id(Landmark.LEFT_SHOULDER, Landmark.RIGHT_SHOULDER), shoulderX, 0.30f, v),
            lm(id(Landmark.LEFT_ELBOW, Landmark.RIGHT_ELBOW), shoulderX, 0.45f, v),
            lm(id(Landmark.LEFT_WRIST, Landmark.RIGHT_WRIST), shoulderX, 0.58f, v),
            lm(id(Landmark.LEFT_HIP, Landmark.RIGHT_HIP), hipX, 0.55f, v),
            lm(id(Landmark.LEFT_KNEE, Landmark.RIGHT_KNEE), 0.5f, 0.75f, v),
            lm(id(Landmark.LEFT_ANKLE, Landmark.RIGHT_ANKLE), 0.5f, 0.95f, v),
            lm(id(Landmark.LEFT_HEEL, Landmark.RIGHT_HEEL), 0.48f, 0.97f, v),
            lm(id(Landmark.LEFT_FOOT_INDEX, Landmark.RIGHT_FOOT_INDEX), 0.56f, 0.97f, v),
        )
    }
    return poseOf(*(side(Side.LEFT, leftVis) + side(Side.RIGHT, rightVis)).toTypedArray())
}

/** Pista de una persona con el mismo fotograma repetido [frames] veces cada 100 ms. */
fun constantTrack(pose: Array<Point>, frames: Int = 5, width: Int = 100, height: Int = 100) =
    PersonTrack(
        width, height,
        LongArray(frames) { it * 100L },
        List(frames) { pose },
    )
