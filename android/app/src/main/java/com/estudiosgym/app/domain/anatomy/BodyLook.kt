package com.estudiosgym.app.domain.anatomy

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonPrimitive

/**
 * Cómo se ve el cuerpo 3D. En la interfaz [SKIN] es el aspecto «Animación» (el muñeco con piel) y [MUSCLES] el aspecto
 * «Anatomía» (músculos y huesos): no confundir este último con la pantalla Anatomía.
 */
@Serializable(with = BodyLookSerializer::class)
enum class BodyLook(val label: String) {
    SKIN("Animación"),
    MUSCLES("Anatomía"),
}

/** Lo que se dibuja: sin piel (todavía cargando, o `skin.bin` dañado) siempre el aspecto Anatomía. */
fun shownLook(preferred: BodyLook, skin: AnatomyModel?): BodyLook = if (skin == null) BodyLook.MUSCLES else preferred

/**
 * El aspecto que queda tras un toque en el cuerpo de la pantalla Anatomía: en «Animación», tocar el cuerpo elige el músculo
 * de debajo y pasa a «Anatomía» para verlo; tocar el fondo (`null`) no cambia nada.
 */
fun lookAfterPick(look: BodyLook, picked: Piece?): BodyLook = if (picked == null) look else BodyLook.MUSCLES

/** Por nombre; un valor que no se entienda (copia manipulada o de otra versión) es [BodyLook.MUSCLES], sin perder lo demás. */
internal object BodyLookSerializer : KSerializer<BodyLook> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BodyLook", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BodyLook) = encoder.encodeString(value.name)

    override fun deserialize(decoder: Decoder): BodyLook {
        // En JSON se mira el valor tal cual: un número o un nulo tampoco tiran la copia entera.
        val name = if (decoder is JsonDecoder) (decoder.decodeJsonElement() as? JsonPrimitive)?.content else decoder.decodeString()
        return bodyLookNamed(name)
    }
}

fun bodyLookNamed(name: String?): BodyLook = BodyLook.entries.firstOrNull { it.name == name } ?: BodyLook.MUSCLES
