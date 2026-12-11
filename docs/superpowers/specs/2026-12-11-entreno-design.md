# Diseño: Entreno (primera entrega de la ampliación)

Fecha: 2026-12-11. Estado: aprobado el 2026-12-11.

Lo marcado con **(propuesta)** lo ha decidido el asistente y se puede cambiar. El resto sale de lo pedido o elegido en la conversación. La app actual está descrita en `2026-12-01-app-estudios-gym-design.md`.

## 1. Qué es y para qué

La app de estudios pasa a ser una **app completa de gimnasio**, que se publicará en Google Play, gratis y sin costes de funcionamiento. Los estudios quedan como una pestaña más.

### Plan completo

| Entrega | Contenido |
|---|---|
| **1 (este documento)** | Barra inferior, catálogo de ejercicios, crear la rutina, editarla, registrar entrenos y sugerir pesos |
| 2 | Gráficas, rangos tipo videojuego y mapa corporal con colores |
| 3 | Anatomía: cuerpo 3D rotable, músculos tocables, ficha de cada músculo con animación |
| 4 | Análisis de técnica por vídeo, dentro del móvil |
| Final **(propuesta)** | Preparar la publicación en Google Play |
| Reservado | Social: solo la pestaña |

Cada entrega se diseña y aprueba por separado.

## 2. Objetivos

1. Reorganizar la app con una barra inferior.
2. Crear una rutina propia a partir de un cuestionario de respuestas cerradas.
3. Cambiar la rutina a mano.
4. Registrar cada serie (peso, repeticiones y esfuerzo) y conservar el historial.
5. Sugerir peso y repeticiones en cada sesión según las anteriores.
6. Guardar los datos de forma que las entregas 2 a 4 puedan usarlos sin cambiarlos.

### Fuera de esta entrega

Gráficas, rangos, mapa corporal, anatomía, vídeo, social, publicación en Play, fotos o vídeos de los ejercicios, ejercicios creados por el usuario, nutrición, cuentas, relojes, notificaciones, libras **(propuesta: solo kg)**.

### Lo que haría que fuese un fracaso

- Una rutina que ignore las respuestas: material que no tienes, sesiones más largas de lo elegido o ejercicios que cargan una zona con molestias.
- Sugerir saltos de peso peligrosos.
- Perder datos (entrenos o estudios guardados) al actualizar la app.
- Presentar las recomendaciones como consejo médico.
- Que algún dato personal salga del móvil, salvo la copia de seguridad propia de Android.
- Que cueste dinero.

## 3. Enfoques considerados

**Cómo se genera la rutina**

| Enfoque | A favor | En contra |
|---|---|---|
| Plantillas fijas | Muy simple y previsible | Apenas personaliza |
| **Reglas dentro del móvil (elegido, propuesta)** | Personaliza, gratis, sin conexión, explicable y comprobable | Más trabajo |
| IA en la nube | Flexible | Para una app publicada en Europa hay que pagar por el uso; descartado |

**Ejercicios**

| Enfoque | A favor | En contra |
|---|---|---|
| **Catálogo propio (elegido por el usuario)** | Sin problemas de derechos, músculos detallados | Menos ejercicios, sin fotos |
| wger | Casi mil ejercicios | Calidad desigual, atribución uno a uno, licencia compartir-igual |
| free-exercise-db | Cientos de fotos | El origen de las fotos está en disputa |

**Cuánto guía la app**

| Enfoque | A favor | En contra |
|---|---|---|
| Solo registrar | Simple | No ayuda a progresar |
| **Sugerir peso y repeticiones (elegido por el usuario)** | Ayuda a progresar con reglas claras | Necesita registrar el esfuerzo |
| Cambiar la rutina sola cada pocas semanas | Máxima guía | Mucho más complejo; para más adelante |

## 4. Restricciones

- La app actual: Kotlin, Compose, Room, Android 8.0 o superior, interfaz en español.
- Sin servidor, sin servicios de pago, todo funciona sin conexión.
- Solo contenido propio o con licencia que permita publicarlo.
- Ninguna pregunta del cuestionario admite texto.

## 5. Navegación

```
[ Entreno ]  [ Anatomía ]  [ Técnica ]  [ Estudios ]  [ Social ]
```

- La app se abre en **Entreno** **(propuesta)**.
- **Anatomía**, **Técnica** y **Social** muestran una pantalla «Próximamente».
- **Estudios** contiene lo actual con pestañas arriba: Novedades, Explorar y Guardados.
- **Ajustes** deja de ser una pestaña: se abre con un icono de engranaje desde Entreno y Estudios **(propuesta)**. Mantiene lo actual y añade las opciones de datos de entreno (sección 11).
- Los estudios se siguen actualizando al abrir la app.
- **Cambio necesario:** hoy, al salir de la app, todo el catálogo se da por visto. Como ya no se abre en Novedades, solo se marcará como visto si en esa visita se ha abierto Novedades.

## 6. Cuestionario

Una pregunta por pantalla, con progreso y botón de volver. Los números se eligen con una rueda.

Antes de empezar, un aviso: la app no sustituye a un médico ni a un entrenador; quien tenga una enfermedad, lesión o duda médica debe consultar antes. Hay que aceptarlo.

| # | Pregunta | Respuestas |
|---|---|---|
| 1 | Sexo | Hombre, mujer, prefiero no decirlo |
| 2 | Edad | Rueda de 16 a 90 **(propuesta: mínimo 16)** |
| 3 | Altura | Rueda de 120 a 230 cm |
| 4 | Peso actual | Rueda de 30 a 250 kg, de 0,5 en 0,5 |
| 5 | Objetivo principal | Ganar músculo, ganar fuerza, perder grasa, ponerme en forma |
| 6 | Peso objetivo | Rueda; empieza en el peso actual |
| 7 | Experiencia | Principiante (menos de 6 meses), intermedio (6 meses a 2 años), avanzado (más de 2 años) |
| 8 | Días por semana | 2, 3, 4, 5, 6 |
| 9 | Tiempo por sesión | 30, 45, 60, 75, 90 min |
| 10 | Material | Gimnasio completo; gimnasio básico (barra, mancuernas, banco, poleas); mancuernas en casa; solo peso corporal |
| 10b | ¿Tienes barra de dominadas? (solo en casa o peso corporal) | Sí, no |
| 11 | Músculos prioritarios | Hasta 3 de: pecho, espalda, hombros, bíceps, tríceps, glúteos, cuádriceps, isquiotibiales, gemelos, abdomen; o «equilibrado» |
| 12 | Zonas con molestias | Ninguna, o varias de: hombro, codo, muñeca, zona lumbar, cadera, rodilla |

- **Sexo, edad y peso** no cambian los ejercicios en esta entrega: se guardan para los rangos de la entrega 2. La altura se usa para el límite del peso objetivo.
- El **peso objetivo** no cambia los ejercicios. Sirve para seguir la evolución del peso y avisar si no encaja con el objetivo (por ejemplo, ganar músculo queriendo pesar mucho menos). La app no deja elegir un peso objetivo con índice de masa corporal inferior a 18,5 (quien ya esté por debajo no puede elegir uno inferior al actual), y para menores de 18 el peso objetivo no puede ser inferior al actual **(propuesta)**.
- Las respuestas se pueden cambiar después. Al regenerar se avisa de que se sustituye la rutina actual; el historial se conserva.

## 7. Catálogo de ejercicios y músculos

- Entre 120 y 150 ejercicios escritos en español **(propuesta)**, incluidos dentro de la app.
- Cada uno: nombre, músculos principales y secundarios, tipo de movimiento, material necesario, nivel mínimo, si es compuesto o de aislamiento, zonas que carga, forma de cargarlo (barra, mancuerna, máquina, polea, peso corporal, con ayuda), incremento de peso habitual y tres indicaciones breves de ejecución.
- **Músculos detallados** (unos 25), porque las entregas 2 y 3 los necesitan: por ejemplo, deltoides anterior, lateral y posterior; dorsal, trapecio y romboides; glúteo mayor y medio; gemelo y sóleo. Cada músculo pertenece a una de las categorías que ya usan los estudios.
- Ficha de ejercicio: indicaciones, músculos (como texto; el mapa corporal llega en la entrega 2) y un enlace **«Ver estudios»** a los de su músculo principal **(propuesta)**.
- Hay ejercicios **por repeticiones** y **por tiempo** (plancha, plancha lateral, sentadilla isométrica en pared, colgarse de la barra, paseo del granjero…). Los de tiempo se miden en segundos (pedido el 2026-12-11).
- El usuario puede revisar el catálogo antes de darlo por bueno.

## 8. Generación de la rutina

Todos los números de esta sección son **(propuesta)** orientativa, no una verdad científica. La app lo dice.

**Reparto según los días.** Los días no van atados al calendario: son una rotación (Día A, B, C…) y la app propone el siguiente.

| Días | Principiante | Intermedio y avanzado |
|---|---|---|
| 2 | Cuerpo completo ×2 | Cuerpo completo ×2 |
| 3 | Cuerpo completo ×3 | Torso, pierna, cuerpo completo |
| 4 | Torso y pierna ×2 | Torso y pierna ×2 |
| 5 | Torso, pierna, empuje, tirón, pierna | Igual |
| 6 | Empuje, tirón, pierna ×2 | Igual |

**Series semanales por músculo:** se calculan para los 10 grupos de la pregunta 11. Principiante 8, intermedio 12, avanzado 16; 4 más en los prioritarios. Con «ponerme en forma», 8 el principiante y 10 los demás. Una serie cuenta 1 para el músculo principal y 0,5 para los secundarios. En «hombros» cuentan el deltoides lateral y el posterior; el anterior queda cubierto con los empujes.

**Repeticiones y descanso**

| Objetivo | Compuestos | Aislamiento |
|---|---|---|
| Ganar fuerza | 3–6, 3 min | 6–10, 2 min |
| Ganar músculo y perder grasa | 6–10, 2,5 min | 10–15, 90 s |
| Ponerme en forma | 8–12, 90 s | 10–15, 60 s |

**Por tiempo:** series de 20 a 60 segundos con 60 segundos de descanso, sea cual sea el objetivo. Cuentan como una serie para el músculo, igual que las de repeticiones.

**Tiempo.** Se estima 8 minutos de calentamiento, 40 segundos por serie (en los ejercicios por tiempo, el máximo de su rango) más su descanso y 1 minuto por cambio de ejercicio. Ninguna sesión supera el tiempo elegido. Si no caben las series, se recorta primero el aislamiento de músculos no prioritarios, y la app lo dice claramente («con 2 días de 30 minutos, estos músculos quedan por debajo de lo recomendado»).

**Elección de ejercicios.** Solo los que encajan con material, nivel y molestias. Los de músculos prioritarios y los compuestos van primero. Se evita repetir el mismo ejercicio en la semana si hay alternativa. Si ningún ejercicio sirve para un músculo (puede pasar solo con peso corporal), se indica. Las mismas respuestas dan siempre la misma rutina.

Con molestias, la app muestra además que conviene consultar a un profesional.

## 9. Cambiar la rutina

- Hay **una** rutina activa **(propuesta)**.
- En cada día: cambiar un ejercicio (se ofrecen alternativas del mismo músculo, y también todo el catálogo), añadir, quitar, reordenar y modificar series, repeticiones y descanso.
- Regenerar desde el cuestionario.

## 10. Entrenar

```
Entreno                              ⚙
SIGUIENTE: Día B · Pierna
6 ejercicios · unos 55 min   [ Empezar ]

TU RUTINA
Día A · Torso     Día B · Pierna   …
[ Historial ]     [ Mi peso: 74,5 kg ]
```

```
Press banca                      2 de 6
La última vez: 60 kg × 10, 10, 10
Hoy prueba:    62,5 kg × 6–10

Serie   kg      reps    hecho
  1    62,5      6       [✓]
  2    62,5      6       [ ]
  3    62,5      6       [ ]
Descanso  1:48
[ + serie ]  [ Cambiar ]  [ Saltar ]
```

- Sin rutina todavía, Entreno muestra el botón **Crear mi rutina**.
- Las series vienen rellenas con la sugerencia; se ajustan con botones − y + o escribiendo el número.
- Se pueden marcar series de calentamiento, que no cuentan para las métricas.
- Al acabar cada ejercicio: «¿Cuántas repeticiones más podrías haber hecho?»: **ninguna, 1–2, 3 o más**.
- Al marcar una serie arranca el descanso, con vibración al terminar. La pantalla no se apaga durante el entreno **(propuesta)**.
- Cambiar un ejercicio durante el entreno vale solo para ese día.
- Todo se guarda al momento. Si la app se cierra, ofrece continuar o descartar.
- Al terminar: duración, series, volumen total y mejores marcas nuevas (más peso o más 1RM estimado que nunca en ese ejercicio).
- El volumen es peso × repeticiones de las series que no son de calentamiento; con dos mancuernas cuenta el doble, en peso corporal solo el lastre y los ejercicios con ayuda no suman **(propuesta)**.
- El 1RM estimado usa la fórmula de Epley y solo series de 12 repeticiones o menos **(propuesta)**.
- **Historial:** sesiones por fecha, con detalle; se pueden corregir o borrar. Por ejercicio: últimas sesiones, mejor peso y 1RM estimado.
- **Peso corporal:** se puede apuntar cuando se quiera; el del cuestionario es el primero.

### Ejercicios por tiempo

- Cada serie tiene un botón **Iniciar**: 5 segundos para colocarte, cuenta los segundos y vibra al llegar al objetivo. **Parar** apunta lo aguantado; también se puede escribir a mano.
- La pregunta de esfuerzo es «¿Cuántos segundos más podrías haber aguantado?»: ninguno, 5–10, 15 o más.
- La sugerencia sigue las mismas reglas con segundos: se suman 0, 5 o 10 según el esfuerzo y, al llegar al máximo en todas las series, se añade peso (si el ejercicio lo admite) o se propone una variante más difícil.
- No suman volumen en kg ni tienen 1RM; la marca es aguantar más que nunca con el mismo peso o más, o usar más peso que nunca.

### Qué se guarda

Por sesión: inicio, fin, día de la rutina y peso corporal vigente. Por ejercicio: cuál, orden y esfuerzo. Por serie: peso, repeticiones o segundos, si es calentamiento y cuándo se hizo. En mancuernas el peso es el de **una** mancuerna; en barra, el total con la barra; en peso corporal, el lastre añadido; en ejercicios con ayuda, la ayuda.

### Sugerencia de peso **(propuesta)**

Se calcula con la última sesión de ese ejercicio con el mismo rango de repeticiones. «Peso de trabajo» es el mayor usado en series que no son de calentamiento. Se aplica la primera regla que corresponda:

1. **Sin historial:** no se propone número. Se explica cómo elegirlo: un peso con el que llegues al final del rango pudiendo hacer 2 más. No se estima a partir del peso corporal.
2. **Más de 3 semanas sin hacerlo:** un 10 % menos.
3. **Todas las series previstas llegaron al máximo del rango** con el peso de trabajo: un incremento más (nunca más de uno) y vuelta al mínimo del rango.
4. **Dos sesiones seguidas con la mayoría de series por debajo del mínimo:** un 10 % menos.
5. **En otro caso:** mismo peso y, en cada serie respecto a la misma serie de la última vez, según el esfuerzo: las mismas repeticiones (ninguna más), 1 más (1–2 o sin contestar) o 2 más (3 o más), sin pasar del máximo.

Los pesos se redondean hacia abajo al incremento del ejercicio. Incrementos habituales: barra 2,5 kg (5 en pierna), mancuerna 2 kg, máquina y polea 5 kg; el usuario puede cambiarlos por ejercicio porque cada gimnasio es distinto. Con peso corporal se progresa en repeticiones y, al llegar al máximo, se propone lastre o una variante más difícil. Con ayuda, se reduce la ayuda. La sugerencia siempre explica su motivo y se puede ignorar.

## 11. Datos y privacidad

- Todo queda en el móvil.
- Al actualizar desde la versión actual se conservan estudios, guardados y PDF descargados.
- Ajustes añade **(propuesta)**:
  - **Exportar mis datos** e **Importar**: un fichero que el usuario guarda donde quiera, con respuestas, rutina, historial, peso corporal y estudios guardados. Importar sustituye lo que haya, con confirmación.
  - **Borrar datos de entreno** (respuestas, rutina, historial y peso), con confirmación.
- La exportación importa por un motivo concreto: la app instalada hoy va firmada con una clave de desarrollo. La de Google Play irá firmada con otra, y Android obligará a desinstalar antes de instalarla. Sin exportar se perderían los entrenos.

## 12. Criterios de éxito

- Con cualquier combinación de respuestas se obtiene una rutina que respeta material, molestias y tiempo, o un aviso claro de lo que no cabe.
- Se puede completar un entreno entero sin conexión, cerrar la app a la mitad y continuar.
- La segunda vez que se hace un ejercicio aparece una sugerencia correcta y explicada.
- Exportar, borrar e importar deja los datos como estaban.
- Los estudios funcionan como antes.
- No se ha pagado nada.

## 13. A criterio de quien lo construya

Esquema de la base de datos y formato del catálogo y de la exportación, lista exacta de músculos y ejercicios, detalles visuales no descritos, librerías, orden de construcción y estrategia de pruebas (como mínimo: generador en todas las combinaciones, reglas de sugerencia y migración de la base de datos).

## 14. Anotado para más adelante

- **Rangos (entrega 2):** no hay datos de lo que levanta la población. Hay datos abiertos de competición de powerlifting; el resto serán estimaciones y la app tendrá que decirlo.
- **Animaciones (entrega 3):** hay que construirlas; es probablemente lo más laborioso del plan. Revisar la licencia del modelo 3D antes de usarlo.
- **Vídeo (entrega 4):** dentro del móvil, para un conjunto cerrado de ejercicios.
- **Publicación:** una cuenta personal nueva de Google Play necesita 12 personas probando la app 14 días seguidos. Antes de publicar hay que decidir nombre e identificador de la app (el identificador no se puede cambiar después), crear la clave de firma y redactar la política de privacidad.
