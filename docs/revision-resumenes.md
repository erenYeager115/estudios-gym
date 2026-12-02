# Revisión manual de calidad (2026-12-02)

Muestra aleatoria de la versión 3 publicada (4.070 estudios, 246 con resumen, 43 con comparaciones): 20 resúmenes, 14 comparaciones (de 52 en total) y 30 clasificaciones. Los 246 resúmenes los generó `gemini-3.5-flash-lite`, el último de la lista. Es de suponer que los tres modelos anteriores fallaron (sin cupo o sin acceso), pero no se ha comprobado en el registro de la ejecución.

## Resúmenes: aceptables

- Los 20 son fieles al estudio, están en español correcto y no se vio ninguna cifra ni conclusión inventada. En los casos comprobados, las conclusiones coinciden con el título (creatina, cafeína, superseries, BFR).
- Cuando solo había resumen del artículo (`source: abstract`) el texto es más pobre pero sigue siendo correcto.
- Fallos:
  1. **«Por qué» demasiado largo y técnico.** Varios párrafos de 100 palabras con nombres de vías y marcadores, poco «fácil» para quien lee en el móvil. Acortar el prompt a 2 frases y dejar el detalle para la pestaña de mecanismos.
  2. **Limitaciones de relleno.** 5 de 20 traen «El estudio no lo explica» (también en minúscula). La app debe ocultarlas, o el recopilador debe guardar una lista vacía.
  3. **Mezcla «lo que se midió / causa propuesta»** con frases del tipo «Los autores proponen como causa…» incluso en estudios sin mecanismo (ej. dolor menstrual). Pedir que se omita si no hay causa.

## Comparaciones: mejorables

- Reparto: 36 «amplía», 12 «sin relación», 4 «contradice».
- Buenas: las de creatina (dos revisiones que se complementan) y la de sueño en mayores (fuerza vs combinado), que se marca «contradice» con una explicación correcta.
- Flojas: ~5 de 14 «amplía» son relaciones débiles que deberían ser «sin relación», por ejemplo cambios de dirección en baloncesto vs fuerza en deportistas de élite, o BFR en tren superior vs BFR con cargas altas en atletas. El modelo tiende a decir «amplía» por defecto.
- Conclusión: subir el umbral de similitud (0,35 → 0,45) y hacer que el prompt pida «sin_relacion» salvo que ambos estudios respondan a la misma pregunta. La app debe ocultar «sin_relacion».

## Clasificación: el punto más débil

- **Temas fuera de alcance** (≈8 de 30): hipotiroidismo, VIH y lípidos, rigidez arterial, dismenorrea, tensión arterial en embarazo, infertilidad masculina, densidad ósea posmenopáusica, cirugía bariátrica. Son ejercicio, pero no tratan de entrenar en el gimnasio. El filtro de entrada es demasiado permisivo.
- **Categoría «general» en 2.481 de 4.070.** Es útil como cajón de sastre, pero oculta el valor de filtrar por músculo.
- **Músculos asignados de más.** Una revisión sobre menopausia recibió las 16 categorías, y la de dismenorrea, pecho/espalda/abdomen. Los cuádriceps salen en 701 estudios, casi seguro inflado por menciones sueltas en el resumen del artículo. Es el problema ya conocido de la asignación por resumen; hace falta exigir que el músculo aparezca en el título, o limitar a 3 categorías de músculo.
- Clasificaciones razonables: proteína, cafeína, creatina y los ensayos de press de banca / bíceps.

## Rendimiento: el límite real

- En 100 minutos se resumieron 246 estudios (≈2,5 por minuto). Con 4.070 estudios, completar el histórico llevaría semanas de ejecuciones diarias y, después, los nuevos de cada día son pocos. Conviene priorizar el resumen por puntuación de fiabilidad y novedad, para que lo mejor se resuma primero.
- `GEMINI_MAX_CALLS=500` no es el factor limitante; lo es el tiempo (el intervalo de 6 s entre llamadas y los reintentos).

## Cambios a hacer (por orden)

1. Endurecer el filtro de entrada (excluir patologías sin relación con entrenar o nutrición deportiva) y limitar las categorías de músculo.
2. Acortar el prompt del «por qué», omitir «El estudio no lo explica» y no inventar causas.
3. Prompt de comparación más estricto y umbral de similitud 0,45.
4. Priorizar qué se resume primero (puntuación de fiabilidad y fecha).
5. Comprobar por qué los tres primeros modelos no respondieron y ajustar el orden de `GEMINI_MODEL`.

## Aplicado (2026-12-02)

1. Filtro de entrada: nuevos temas fuera de alcance en el título (hipotiroidismo, VIH, dismenorrea, embarazo, infertilidad, depresión, tensión arterial…). Además se vuelve a aplicar a lo ya guardado en cada ejecución. Más de 3 músculos = sin músculo concreto; en el resumen del artículo hacen falta 3 menciones.
2. Prompt del resumen: «por qué» de 2 frases, sin causa inventada, sin limitaciones de relleno (se descartan), máximo 3 músculos y criterios de «fuera de alcance» más claros.
3. Comparaciones: prompt estricto (`sin_relacion` salvo misma pregunta) y umbral de pareja 0,45.
4. Prioridad de resumen: ya existía (recientes primero, luego por fiabilidad), no hizo falta cambiar nada.
5. Pendiente: averiguar por qué los tres primeros modelos no respondieron (hay que mirar el registro de la siguiente ejecución).

Los 246 resúmenes ya publicados no se regeneran; los nuevos usarán los prompts nuevos.
