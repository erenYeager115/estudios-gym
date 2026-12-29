# Entrenamiento adaptado a molestias: diseño

**Estado: PROPUESTA, pendiente de que la apruebe el usuario.** Escrito el 2026-12-29 en la rama `feat/molestias` (sale de `feat/anatomia2`, versión 2.8). No hay nada programado.

## 1. Qué quiere el usuario y por qué

Con una molestia conviene **seguir entrenando**, porque favorece la recuperación, pero con **menos peso**, **sin mucha flexión** de la articulación y con **menos volumen total** que alguien sin molestia.

**Decisiones del usuario (2026-12-29):**

1. Actúa **solo al crear rutinas nuevas**, desde el cuestionario. Descartó adaptar cada entreno.
2. Con «un poco» de molestia, la app pone **variantes suaves**. Descartó los mismos ejercicios suavizados.
3. En un ejercicio adaptado, el peso sube **solo si no molesta**, y lo decide él. Descartó que no suba nunca.

**No es:** un tratamiento, un diagnóstico ni una rehabilitación. La app no promete que la molestia se cure antes.
**Sería un fracaso** que alguien con molestia hiciera más trabajo en esa zona que sin ella, que se cambiara una rutina guardada, o que la app animara a aguantar dolor.

## 2. Cómo funciona hoy

- El cuestionario pregunta las zonas (hombro, codo, muñeca, zona lumbar, cadera, rodilla), sin preguntar cuánto molestan.
- Cada ejercicio dice qué zonas carga (`stresses` en `exercises.json`). Se quita todo ejercicio que cargue una zona marcada, tanto de las rutinas propuestas como de las alternativas al cambiar un ejercicio.
- Con molestia de hombro solo queda un ejercicio de pecho; con la de rodilla, ninguno de cuádriceps; con la de muñeca y sin material, ninguno de pecho ni de tríceps.

## 3. Formas de hacerlo

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Lista de variantes suaves por zona (elegida)** | Cada ejercicio suave lleva en el catálogo para qué zona lo es y una frase con el recorrido | El ejercicio limita solo el recorrido; indicaciones concretas; se puede probar | La lista es criterio de Claude y la tiene que revisar el usuario |
| B. Regla automática | Los mismos ejercicios con menos series y «baja hasta la mitad» | Sin lista | Descartada por el usuario; mantiene ejercicios malos para la zona, como los fondos |
| C. Rutinas hechas a mano para cada molestia | Seis rutinas fijas | Muy cuidadas | No respetan días, tiempo, material ni objetivo |

## 4. Qué verá el usuario

### 4.1 La pregunta

Al marcar una zona se despliegan debajo dos opciones. No hay ninguna elegida de antemano, y «Siguiente» no se activa hasta contestar en cada zona marcada.

```
¿Tienes molestias en alguna zona?
[ ] Ninguna
[x] Hombro
      (•) Un poco: lo noto, pero lo muevo bien
      ( ) Bastante, o es una lesión reciente
[ ] Codo
...
```

- «Ninguna» borra las demás. Desmarcar una zona borra su respuesta.
- Quien ya tenga molestias guardadas de antes las ve como «Bastante», porque es lo que la app hacía con ellas.

### 4.2 Qué hace cada respuesta

| | Un poco | Bastante, o lesión reciente |
|---|---|---|
| Ejercicios que cargan la zona | Solo las variantes suaves (4.4) | Ninguno, como hoy |
| Series | 2 en vez de 3 | — |
| Repeticiones | 12–15 (15–20 en ejercicios de un solo músculo); por tiempo, 20–40 s | — |
| Descanso | 90 s | — |
| Resto del cuerpo | Normal | Normal |
| Texto | Cómo reconocer si va bien | Consejo de ver a un profesional |

Si un ejercicio carga dos zonas, tiene que ser suave para todas las marcadas con «un poco» y no cargar ninguna marcada con «bastante».

### 4.3 Menos volumen, garantizado

- **Tope por zona:** la app calcula también la rutina que tendría sin molestias. Las series semanales de los ejercicios que cargan la zona nunca pasan de **dos tercios** de las de esa rutina (redondeando hacia abajo).
- Al repartir la semana, un ejercicio adaptado de 2 series cuenta como si fueran 3. Así la app no lo descarta por corto ni rellena con más series del mismo músculo.

Simulado con las 3240 combinaciones de zona, material, nivel, objetivo, días y tiempo de 30, 60 y 90 minutos: ninguna pasa del tope ni del tiempo, y no sale ningún día vacío. Sin el tope, 99 (el 3 %) acababan con más series de la zona que sin molestia.

### 4.4 Lista de variantes suaves

| Zona | Ejercicio | Frase que sale con el ejercicio |
|---|---|---|
| Hombro | Press en el suelo con mancuernas | El suelo frena la bajada. Lleva los codos cerca del cuerpo. |
| Hombro | Press de pecho en máquina | Acorta la vuelta: que los codos no pasen por detrás del cuerpo. |
| Hombro | Flexiones con las manos elevadas (*) | Cuanto más alto el apoyo, más suave. Baja solo hasta donde no moleste. |
| Hombro | Elevaciones laterales: mancuernas, polea y máquina (*) | Sube menos de la altura del hombro. |
| Codo | Curl con mancuernas | No estires el codo del todo abajo. |
| Codo | Extensión de tríceps en polea con cuerda | No dobles el codo más allá del ángulo recto. |
| Muñeca | Flexiones con las manos elevadas | Agarra el borde del apoyo para doblar menos la muñeca. |
| Zona lumbar | Hip thrust con mancuerna | Sube hasta quedar recto, sin arquear la espalda. |
| Zona lumbar | Pull-through en polea | Inclínate solo mientras la espalda siga recta. |
| Cadera | Hip thrust en máquina | Baja solo hasta donde no moleste. |
| Cadera | Hip thrust con mancuerna | Baja solo hasta donde no moleste. |
| Cadera | Zancadas hacia atrás | Paso corto y baja a media altura. |
| Rodilla | Prensa de piernas | Baja más o menos la mitad, sin llegar al ángulo recto. |
| Rodilla | Sentadilla goblet | Baja a un banco o una silla alta, más o menos la mitad. |
| Rodilla | Sentadilla sin peso | Baja a una silla alta, más o menos la mitad. |
| Rodilla | Sentadilla isométrica en pared | Quédate alto, con las rodillas poco dobladas. |

Con esta lista, a un principiante con «un poco» de molestia en una zona no le falta ejercicio para ningún músculo que tendría sin ella, salvo tríceps con molestia de muñeca y sin material.

(*) **Corrección del catálogo que también cambia «bastante».** Hoy estos cuatro ejercicios no constan como carga para el hombro, aunque lo usan. Si se corrige, con «bastante» de hombro dejan de salir, y el pecho se queda sin ningún ejercicio (hoy queda uno). Sin corregirlo pasaría algo absurdo: con «un poco» harías 2 series suaves de elevaciones laterales y con «bastante», 3 normales.

### 4.5 Ejemplo real

Principiante, gimnasio básico, 3 días de 60 minutos, ganar músculo, hombro «un poco». Primer día:

| Sin molestia | Con «un poco» de hombro |
|---|---|
| Remo con una mancuerna 3 × 6–10 | Remo con una mancuerna 3 × 6–10 |
| **Press banca con barra 3 × 6–10** | Jalón al pecho 3 × 6–10 |
| Elevación de talones con mancuernas 3 × 10–15 | Encogimiento en polea 3 × 10–15 |
| Encogimiento en polea 3 × 10–15 | Curl con barra 3 × 10–15 |
| Peso muerto rumano con mancuernas 3 × 6–10 | Peso muerto rumano con mancuernas 3 × 6–10 |
| Curl con mancuernas 2 × 10–15 | **Press en el suelo con mancuernas 2 × 12–15, adaptado** |

El pecho pasa de 6 a 4 series por semana. El press de hombro desaparece.

### 4.6 Rutina propuesta y rutina guardada

- Cada ejercicio adaptado lleva una etiqueta «Adaptado: hombro» y debajo su frase.
- Arriba, si hay zonas con «un poco»: «Hemos suavizado los ejercicios de hombro. Una molestia leve que no va a más es aceptable. Para si aumenta, o si al día siguiente estás peor.»
- Si hay zonas con «bastante»: «Hemos quitado los ejercicios que más cargan la rodilla, aunque otros también la usan. Si algo duele, para. Antes de seguir, consulta a un profesional.»
- En los dos casos: «Ve al médico si no mejora en dos semanas, si te impide tu vida normal o dormir, o si la zona está hinchada y caliente. Ve a urgencias si fue tras un golpe fuerte, no puedes apoyar el peso o has perdido sensibilidad.»
- Un músculo que baja por la molestia no sale como un fallo: «Pecho: 4 series por semana, menos a propósito por tu molestia».
- La rutina se añade a las que ya hay. **Ninguna rutina guardada cambia.** Al pasarse la molestia, vuelves a la de siempre.
- Si en una rutina adaptada cambias un ejercicio por otro, la etiqueta se queda solo si el nuevo también es suave para esa zona. Si no, pasa a series y repeticiones normales de tu objetivo.
- Al añadir o cambiar un ejercicio, la lista distingue «Suave para hombro» de «Carga hombro».

### 4.7 Durante el entreno

- En el ejercicio adaptado salen la etiqueta y la frase.
- **Primera vez:** «Elige un peso con el que llegues a 15 repeticiones sin que moleste y pudiendo hacer 3 o 4 más.» La app no propone kilos.
- **Al completar todas las series:** mantiene el peso y dice «Completaste todas las series. Súbelo solo si no te ha molestado, tampoco al día siguiente.» Lo mismo con el lastre y, al revés, con la ayuda de las máquinas.
- Las bajadas de peso que ya hace la app (dos sesiones flojas, tres semanas sin entrenar) siguen igual.
- Lo que hagas adaptado no se mezcla con tus sugerencias normales, porque la app solo compara entrenos con el mismo rango de repeticiones.
- Los entrenos libres no se adaptan.

## 5. Qué respaldan los estudios y qué no

De los estudios de PubMed se han leído los resúmenes; los marcados con † se han consultado también en el texto completo.

| Decisión | Respaldo |
|---|---|
| Seguir entrenando con una molestia leve | **Razonable en molestias de más de 3 meses.** Ejercicios con dolor permitido frente a sin dolor: 7 ensayos, 385 personas, pequeña ventaja a corto plazo y ninguna diferencia después ([Smith 2017](https://pmc.ncbi.nlm.nih.gov/articles/PMC5739826)†). En lesiones recientes no se ha estudiado ahí: por eso van con «bastante». |
| Entrenar fuerza con dolor lumbar crónico | **Sí:** 10 ensayos, 434 personas, menos dolor y discapacidad ([revisión de 2026](https://pubmed.ncbi.nlm.nih.gov/41065407/)). |
| «Para si aumenta o si al día siguiente estás peor» | Regla usada en lesiones de tendón: no pasar de 5 sobre 10 y volver a lo normal a la mañana siguiente ([descripción](https://pmc.ncbi.nlm.nih.gov/articles/PMC7905015)†). Con 38 personas no empeoró el resultado ([Silbernagel 2007](https://pubmed.ncbi.nlm.nih.gov/17307888/)). La app usa palabras más prudentes y no pide poner nota al dolor. |
| Menos peso y 12–15 repeticiones | **Bien respaldado en gente sana:** 28 estudios, 747 personas. Mismo crecimiento muscular con cargas altas, medias (9–15) y bajas; la fuerza mejora más con altas y medias que con bajas ([Lopez 2021](https://pubmed.ncbi.nlm.nih.gov/33433148/)). Esos estudios llegaban al fallo; la app no lo pide, así que el efecto puede ser menor. |
| 2 series y tope de dos tercios | **Sin respaldo directo: elección prudente.** Para mantener fuerza y músculo puede bastar 1 serie y 1 día por semana en jóvenes, pero **manteniendo el peso** ([Spiering 2021](https://pubmed.ncbi.nlm.nih.gov/33629972)). No se ha probado bajando a la vez peso y series. |
| Doblar menos la rodilla | Un estudio de 10 personas sanas recomienda sentadillas de 0 a 45° para cargar menos la rótula ([Powers 2014](https://pubmed.ncbi.nlm.nih.gov/24673446/)). Otro, con 5 deportistas, no vio cambios entre 70, 90 y 110° ([Salem 2001](https://pubmed.ncbi.nlm.nih.gov/11390050/)). |
| Doblar menos la muñeca | Las flexiones con la muñeca doblada aumentan la presión en parte de la articulación, medido en 8 muñecas de cadáver ([Daly 2018](https://pubmed.ncbi.nlm.nih.gov/29157783/)). |
| Press en el suelo con molestia de hombro | Recomendación de entrenadores (manual de la [NSCA](https://www.nsca.com/certification/tsac-f/essentials-of-tactical-strength-training-and-conditioning-2nd-edition/excerpts/modification-of-exercises-to-allow-injured-individuals-to-continue-training/)), no un ensayo. Solo se ha visto el extracto. |
| El resto de la lista 4.4 (codo, lumbar, cadera, elevaciones laterales) | **Sin estudio que compare esos ejercicios: criterio de Claude.** |
| Que acortar el recorrido cure antes | **No se ha encontrado respaldo**, y la app no lo dice. |
| Cuándo ir al médico | [Servicio de salud británico, dolor articular](https://www.nhs.uk/symptoms/joint-pain/). |

## 6. Datos

- **Catálogo:** campo nuevo y opcional `gentle` en el ejercicio, con zona → frase. Toda zona de `gentle` tiene que estar también en `stresses`.
- **Perfil:** `pains` sigue teniendo **todas** las zonas marcadas y se añade `mildPains`, las de «un poco». Un perfil antiguo no lo trae y se comporta como hoy. Si una versión anterior de la app lee uno nuevo, trata todo como «bastante»: falla hacia el lado seguro.
- **Rutina:** campo opcional `adaptedFor` en cada ejercicio, con las zonas por las que se adaptó.
- **Entreno en curso:** no guarda nada nuevo. Sabe que un ejercicio está adaptado mirando la rutina con la que se empezó (mismo ejercicio y mismo rango). Si borras la rutina a mitad del entreno, se pierde la etiqueta, no los datos.
- La base de datos sigue en la versión 6 y la copia de seguridad en el formato 5: todo lo nuevo es opcional. Sin red, permisos ni dependencias nuevas.

## 7. Límites conocidos

- La app no sabe qué te pasa: solo la zona y cuánto dices que molesta.
- Los ejercicios que el catálogo no marca como carga para la zona siguen a 3 series normales. Por ejemplo, con molestia de codo salen el curl martillo o la patada de tríceps, y con la de hombro los pájaros y el face pull.
- Con molestia lumbar casi siempre hay alternativas que no la cargan, así que las variantes suaves salen muy poco.
- En sesiones de 30 minutos algún músculo pequeño puede quedarse sin sitio; la app avisa, como hoy.
- Si la molestia empieza después de crear la rutina, hay que crear otra (decisión 1).

## 8. Cómo se comprueba

- Pruebas de todas las combinaciones de cuestionario, incluida «un poco» en cada zona y en dos a la vez: tope, tiempo, 2 series, y que nunca salga un ejercicio que cargue la zona sin ser suave.
- Perfiles, rutinas y copias de seguridad de la 2.8 se leen igual que antes; las rutinas guardadas quedan idénticas.
- Sin molestias o con «bastante», las rutinas propuestas son las de hoy, salvo los cambios de (*).
- En el emulador: la pregunta, la propuesta, la rutina y el entreno, también con letra al 200 %.

## 9. Decisiones de Claude que el usuario puede cambiar

| Decisión | Si estaba mal |
|---|---|
| Corregir los cuatro ejercicios de hombro (*) | Se quita en minutos; vuelve la contradicción de 4.4 |
| 2 series, 12–15 / 15–20 repeticiones, 90 s | Cambiar unos números |
| Tope de dos tercios | Cambiar un número y repetir las pruebas |
| La lista de 4.4 y sus frases | Se edita ejercicio a ejercicio |
| Perfiles antiguos cuentan como «Bastante» | Un cambio pequeño |
| Sin nota de dolor del 0 al 10 | Añadirla sería una pantalla más |
| El texto de cuándo ir al médico | Cambiar una frase |

**Queda a criterio de quien lo programe:** nombres internos, dónde va cada función y el aspecto exacto de la etiqueta, usando los colores que ya hay.
