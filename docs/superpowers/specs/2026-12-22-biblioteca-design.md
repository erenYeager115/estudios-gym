# Biblioteca de ejercicios (revisión 1, bloque 2): diseño

**Estado: PROPUESTA, sin aprobar por el usuario.** Escrito por Claude la noche del 2026-12-22 con el permiso del usuario de seguir con los bloques siguientes mientras dormía. Todo lo marcado «propuesta» puede cambiarse. Petición original en `docs/revision-1-peticion.md`.

## 1. Qué pidió el usuario

- Poder **informarse de los ejercicios que existen**.
- Una **descripción más extensa** que la actual.
- Un **pequeño vídeo animado** de cómo se hace. Eligió (2026-12-20) que lo haga **el cuerpo 3D de Anatomía**, que se pueda girar.
- Una sección de **consejos y precauciones**.
- Poder ponerle **una nota** al ejercicio diciendo cómo de bueno es.
- Desde Anatomía: **buscar** en los ejercicios y que al tocar uno se abra **una sección propia, sin nada de añadir peso**.

## 2. Qué hay hoy

- `exercises.json`: 148 ejercicios (músculos, patrón, material, nivel, articulaciones que carga, 2–3 frases de técnica).
- `exercise/{id}` (`ExerciseScreen`): técnica, músculos, incremento de peso, gráfica e historial, todo junto. Se llega desde la rutina, el entreno, el historial y la ficha del músculo.
- Buscador solo dentro de «Añadir/Cambiar ejercicio» (`ExercisePickerScreen`).
- La base común (`2026-12-20-cuerpo-design.md`) da el cuerpo con esqueleto, el formato de animaciones (`exercise_clips.json`), manos y pies fijados y el material.

## 3. Aproximaciones

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Pantalla aparte (propuesta)** | Biblioteca y ficha informativa nuevas; la ficha de entreno actual se queda y enlaza a la nueva | Cumple «sección propia sin peso»; no toca el entreno | Dos fichas por ejercicio, con un enlace entre ellas |
| B. Una sola ficha con pestañas | Añadir «Información» a la actual | Menos pantallas | El peso y el historial siguen ahí, justo lo que pidió evitar |
| C. Sexta pestaña en la barra inferior | «Ejercicios» abajo | Muy visible | La barra ya tiene cinco; no caben bien seis |

## 4. Diseño

### 4.1 Entrada (propuesta)
- Tarjeta **«Biblioteca de ejercicios»** en Entreno.
- Botón **«Ejercicios»** en Anatomía, junto a «Lista».
- La pestaña Ejercicios de la ficha de un músculo gana un buscador (4.5) y abre la ficha nueva.
- La ficha de entreno (`exercise/{id}`) gana «Ver cómo se hace», que abre la nueva. Lo demás no cambia.

### 4.2 Lista (`library`)
- Buscador fijo arriba: por nombre, sin acentos ni mayúsculas (misma regla que hoy), y también por músculo («bíceps» encuentra los curls).
- Filtros: grupo muscular, material, nivel, «Con mi nota». Se combinan. Se ve cuántos resultados hay y se pueden quitar todos de un toque.
- Orden: por nombre (por defecto) o por mi nota.
- Cada fila: nombre, músculos principales, material y mis estrellas si las hay. Sin 3D en la lista (rendimiento).
- Sin resultados: mensaje y botón para quitar los filtros. La búsqueda y los filtros se conservan al volver de una ficha y al girar.

### 4.3 Ficha (`library/{id}`)
De arriba abajo:
1. **Animación 3D** en bucle con el material; se gira con un dedo y se acerca con dos; pausa y velocidad lenta. Los músculos principales resaltados y los secundarios en un tono más suave.
2. **Mi nota:** 1 a 5 estrellas; tocar la misma la quita. Texto: «Tu nota. Solo la ves tú».
3. **Descripción:** para qué sirve y qué se nota (2–4 frases).
4. **Cómo se hace, paso a paso:** colocación, movimiento, vuelta y respiración (3–6 pasos).
5. **Consejos** (2–4) y **errores comunes** (2–4).
6. **Precauciones** (1–3), siempre visibles, no plegadas.
7. **Músculos** (enlazan a Anatomía), material, nivel y alternativas (enlazan a su ficha).

No hay pesos, historial ni incremento. Si el móvil no puede con el 3D o el modelo falla, la ficha funciona igual sin animación, con un aviso corto.

### 4.4 Textos (`exercise_info.json`)
- `{ id: { summary, steps[], tips[], mistakes[], cautions[] } }`, los 148 obligatorios (lo vigila una prueba).
- Tono: español claro, de tú, sin prometer resultados ni dar consejo médico. Las precauciones salen también de `stresses` (hombro, zona lumbar, rodilla, muñeca, codo, cadera) y ninguna anima a probar el máximo. Aviso general: «Si notas dolor, para. Esto no sustituye a un profesional.»
- Los escribe Claude y **los tiene que leer el usuario antes de publicar**, como los de Anatomía. Un segundo agente revisa que no se contradigan con el catálogo ni con la animación.
- Las frases cortas de hoy (`cues`) se quedan: se usan durante el entreno.

### 4.5 Animaciones
- Un clip por movimiento; varios ejercicios pueden compartirlo cambiando material, agarre o inclinación. Tabla `exercise_clip_map` dentro de `exercise_clips.json`: ejercicio → clip y parámetros. Meta: **los 148 con animación**. Las isométricas (plancha, l-sit, colgarse) son una postura con respiración leve.
- Cada clip pasa las comprobaciones automáticas de la base: límites, estiramiento de aristas, manos en su agarre, pies sobre el suelo y continuidad. Además, una captura de tres instantes que mira un revisor.
- Un ejercicio cuyo clip no quede bien se publica **sin animación** antes que con una técnica equivocada, y se lista al usuario.
- En la ficha del músculo, pestaña Ejercicios: buscador, y ver todos los ejercicios de la app con los de ese músculo primero.

### 4.6 Datos
- Tabla nueva `exercise_rating(exerciseId, stars 1..5, updatedAt)`; Room 5 → 6 con migración que no toca lo demás, probada con datos.
- Copia de seguridad: formato 5 con `exerciseRatings`; las copias 1–4 se siguen importando (sin tocar las notas actuales). Notas de ejercicios desconocidos o fuera de 1–5 se ignoran.
- «Borrar mis datos» borra también las notas.

## 5. Fuera de alcance
Crear ejercicios propios, notas de texto por ejercicio en la biblioteca, valoraciones de otras personas (haría falta servidor), vídeos reales, usar la nota para generar la rutina.

## 6. Límites
Sin red ni dependencias nuevas. Textos y clips juntos ≤ 1,5 MB. Un solo 3D vivo por ficha. Accesibilidad: estrellas con descripción hablada y la animación con un texto equivalente (los pasos).

## 7. Criterios de éxito
1. Desde Entreno y desde Anatomía se encuentra cualquier ejercicio en menos de tres toques más la búsqueda.
2. Los 148 tienen textos completos; los que no tengan animación están en una lista explícita.
3. La nota se guarda, sobrevive a cerrar la app, a la actualización y a la copia de seguridad.
4. La ficha no enseña nada de pesos ni historial.
5. Pruebas unitarias e instrumentadas en verde; actualización 2.6 → 2.7 sin perder datos.

## 8. Decisiones de Claude, a revisar por el usuario
- La nota son **estrellas de 1 a 5**, y es la opinión del usuario, no una puntuación de la app.
- Entrada desde una tarjeta en Entreno y un botón en Anatomía, sin sexta pestaña.
- La ficha de entreno se conserva aparte y enlaza a la nueva.
- Orden de la ficha: animación, nota, descripción, pasos, consejos, errores, precauciones.
- Todos los textos los escribe Claude; hay que leerlos antes de publicar.
- Versión 2.7 en la rama `feat/biblioteca`, que sale de `feat/cuerpo`.
