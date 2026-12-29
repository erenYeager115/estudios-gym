# Cuestionario ampliado: diseño

**Estado: PROPUESTA, pendiente de que el usuario la apruebe.** Escrito el 2026-12-29 en la rama `claude/cuestionario-5b537e`. No hay nada programado. Va en la versión siguiente a la 2.9 y **se programa encima de la 2.9 terminada** (molestias, rama `feat/molestias`).

## 1. Qué quiere el usuario

Que el cuestionario se ajuste a más personas. Sus siete peticiones y lo que ha ido decidiendo:

| Petición | Decisión del usuario |
|---|---|
| Varios objetivos | Las cuatro respuestas de hoy **no se tocan**; solo se pueden marcar varias |
| Peso objetivo | La pregunta se queda. Se puede **tener o no tener** objetivo |
| Más franjas de tiempo | De 30 minutos a **2 horas y media**, para quien haga pesas largas y cardio |
| Días seguros y días por si acaso | Ejemplo suyo: 3 seguros y quizá un cuarto, con ejercicios no prioritarios |
| Repeticiones | Se llama **«Intensidad»** y se elige **una vez para todo** |
| Músculos que no quiere entrenar | Se eligen en el cuestionario |
| Cardio | Al principio, al final o en días aparte, con **duración** e **intensidad** |
| Forma del cuestionario | **Pantallas agrupadas** |

**Sería un fracaso** que una rutina guardada cambiara sola, que faltara algo importante por no ir al día «por si acaso», que saliera un ejercicio dedicado a un músculo excluido, o que una sesión pasara del tiempo elegido.

**No entra:** nuevas respuestas de objetivo, animaciones de cardio, pulsaciones, calorías, distancia o GPS, asignar rutinas a días de la semana, y cambios de colores o letras.

## 2. Formas de hacerlo

| | Cómo | A favor | En contra |
|---|---|---|---|
| **A. Pantallas agrupadas (elegida)** | 3 pantallas nuevas; lo demás, dentro de las que hay | Todo se ve; los detalles solo salen si hacen falta | 3 pantallas más para todos |
| B. «¿Quieres ajustar algo más?» al final | Lo nuevo es opcional | Más rápido | Mucha gente no lo descubriría |
| C. Una pantalla por pregunta | Como hoy | Cada pantalla es mínima | Pasaría de 12 a unas 20 |

## 3. El cuestionario

Pasa de 12 a **15 pantallas** (16 si entrenas en casa). Orden: sexo, edad, altura, peso, **objetivos**, **peso objetivo**, experiencia, **días**, **tiempo**, **cardio (nueva)**, **intensidad (nueva)**, material, barra de dominadas, prioritarios, **no entrenar (nueva)**, molestias.

```
¿Cuáles son tus objetivos?            ¿Tienes un peso objetivo?
Puedes marcar varios.                 ( ) No
[x] Ganar músculo                     (•) Sí
[ ] Ganar fuerza                            ▲ 74,5 kg
[x] Perder grasa                            ► 75 kg
[ ] Ponerme en forma                        ▼ 75,5 kg

¿Cuántos días entrenas seguro?        ¿Cuánto tiempo tienes por sesión?
2 · [3] · 4 · 5 · 6 días              Pesas y cardio incluidos.
¿Algún día más, por si acaso?         30 min · 45 min · 1 h · 1 h 15 min ·
[Ninguno] · 1 · 2                     1 h 30 min · 1 h 45 min · 2 h ·
                                      2 h 15 min · 2 h 30 min

¿Quieres incluir cardio?              ¿Con qué intensidad?
( ) No                                (•) Que decida la app según mis objetivos
( ) Al empezar                        ( ) Pocas repeticiones y más peso
(•) Al terminar las pesas             ( ) Repeticiones medias
( ) En días aparte                    ( ) Muchas repeticiones y menos peso
    Duración   10·15·[20]·30·45·60
    Intensidad Suave · [Media] · Fuerte

¿Hay músculos que no quieras entrenar? (hasta 5)
[x] Ninguno
[ ] Pecho   [ ] Espalda   …   (los prioritarios no salen)
```

- El dibujo es orientativo: se usan los botones y la rueda que ya tiene la app.
- «Ninguno» en los días por si acaso y «Que decida la app» vienen marcados. En lo demás hay que contestar.
- Al **cambiar respuestas guardadas**, un perfil antiguo sale con su objetivo marcado, «Sí» y su peso objetivo, ningún día por si acaso, «Que decida la app», ningún músculo excluido y sin cardio. Se puede avanzar sin tocar nada.
- Si al volver atrás una respuesta deja de valer (por ejemplo, menos tiempo del que pide el cardio), se borra solo esa y se vuelve a preguntar.

## 4. Qué hace cada respuesta

### 4.1 Objetivos

| Marcas | Repeticiones si decide la app |
|---|---|
| Músculo o perder grasa, solos o juntos | 6–10 en los grandes, 10–15 en los pequeños (como hoy) |
| Fuerza sola, o con ponerse en forma | 3–6 y 6–10 (como hoy la fuerza) |
| Fuerza con músculo o perder grasa | 3–6 en los grandes, 10–15 en los pequeños |
| Solo ponerse en forma | 8–12 y 10–15, con menos series (como hoy) |
| Ponerse en forma con otro | Manda el otro |

«Grandes» son los que mueven varias articulaciones (sentadilla, press, remo); «pequeños», el resto. Con un solo objetivo la rutina sale **igual que hoy**. Ninguna combinación se prohíbe. Con músculo y perder grasa: «Se pueden conseguir las dos cosas, aunque más despacio que una sola.»

### 4.2 Peso objetivo

Hoy solo sirve para la línea de la gráfica de peso y para un aviso si no encaja con el objetivo; no cambia los ejercicios. Con «No» no hay línea ni ese aviso. Con «Sí» siguen el mínimo de peso sano y la regla de que un menor no puede elegir un peso inferior al suyo.

### 4.3 Intensidad

| | Grandes | Pequeños | Descanso |
|---|---|---|---|
| Pocas | 3–6 | 6–10 | 3 min / 2 min |
| Medias | 6–10 | 10–15 | 2 min 30 s / 1 min 30 s |
| Muchas | 12–20 | 15–25 | 1 min 30 s / 1 min |

- Si la eliges, manda sobre el objetivo. No afecta a los ejercicios por tiempo, como la plancha, ni a los **suavizados por una molestia**, que siguen con sus 12–15 o 15–20.
- «Pocas» y «Medias» usan los rangos que la app ya tiene. Así siguen valiendo los pesos que ya has apuntado, porque la app solo compara entrenos con el mismo rango.
- Avisos que no bloquean: principiante con «Pocas» («Si estás empezando, te conviene «Medias» hasta dominar la técnica.») y fuerza con «Muchas» («Con muchas repeticiones se gana menos fuerza que con pocas.»). Nunca se anima a probar el máximo.
- También vale al añadir o cambiar un ejercicio después.

### 4.4 Tiempo y sesiones largas

Con hasta 90 minutos de pesas, todo sigue como hoy. Con **más de 90**:

- Un 25 % más de series semanales por músculo (por ejemplo, de 12 a 15).
- Hasta 8 ejercicios por día para principiantes, 10 para intermedios y 12 para avanzados. Hoy son 8 para todos.
- Se mantiene el tope de 10 series directas por músculo y día.

**No se rellena el tiempo a la fuerza.** Simulado con 2 horas, gimnasio completo y ganar músculo:

| | 3 días | 4 días |
|---|---|---|
| Principiante | 80 min | 67 min |
| Intermedio | 96 min | 88 min |
| Avanzado | 112 min | 110 min |

Si sobran 20 minutos o más: «Tus pesas ocupan unos 88 minutos. No hemos añadido más series porque cada vez aportan menos. Puedes descansar más o añadir cardio.»

### 4.5 Días seguros y por si acaso

- De 2 a 6 seguros y hasta 2 por si acaso, sin pasar de 6 entre los dos. Van por número, no por día de la semana, porque las rutinas de la app no llevan día.
- **Los días seguros forman la semana completa**: son exactamente los que saldrían sin día extra, y los avisos de músculos cortos se calculan solo con ellos.
- El día extra se llama «Extra · Por si acaso»; si hay dos, «Extra 1» y «Extra 2». Dura como mucho 45 minutos (o tu sesión, si es más corta) y tiene hasta 5 ejercicios.
- Lleva los cinco músculos **no prioritarios** que han quedado con menos series. No lleva cardio ni ejercicios que carguen una zona con molestia, aunque sean suaves.
- Texto: «Si no vas, no te falta nada. Si vas, mejor un día en que no tengas cargados estos músculos.»

Ejemplo real (intermedio, gimnasio completo, 3 días de 1 hora y uno por si acaso): press inclinado con mancuernas, gemelos con mancuernas, sentadilla goblet y plancha, 3 series de cada uno, 43 minutos.

### 4.6 Músculos que no quieres entrenar

- Hasta **5 de los 10**. En la simulación, con 5 o menos no quedó ningún día vacío; con 6 o más, sí. Con 4 o 5 sale: «Dejas fuera buena parte del cuerpo: la rutina será menos equilibrada.»
- Desaparecen los ejercicios cuyo **primer músculo** es ese, sus series semanales y sus avisos. En las alternativas al cambiar un ejercicio tampoco salen; siguen en la biblioteca.
- **Trabajarán algo de paso.** Sin tríceps, el press de banca sigue porque es de pecho. Sin glúteos, la sentadilla puede seguir porque es de cuádriceps, pero la app prefiere otras. Se avisa: «Algunos ejercicios los trabajarán un poco de paso.»
- Un prioritario no se puede excluir, y al revés.
- Si un día se queda con menos de dos músculos posibles, pasa a repartir todos los que quedan. Sin piernas, por ejemplo, los días de pierna pasan a ser de torso. El nombre del día lo refleja.

### 4.7 Cardio

**Dónde y cuánto**

| | Al empezar o al terminar | Días aparte |
|---|---|---|
| Días | En todos los seguros | 1, 2 o 3, sumados a los de pesas (7 en total como mucho) |
| Tiempo | Dentro del total de la sesión; tienen que quedar **30 minutos de pesas** | De 10 a 60 minutos |
| En la app | Primer o último ejercicio de la rutina | Una sola rutina, «Cardio · 2 días por semana» |

Quedan 30 minutos de pesas y no 20, como se habló, porque con 20 solo cabía **un** ejercicio por día. Con sesiones de 30 minutos solo se ofrece cardio en días aparte, y la app lo explica.

**Intensidad**

| | Cómo se nota | Límite |
|---|---|---|
| Suave | Puedes hablar sin problema | — |
| Media | Puedes hablar, pero con frases cortas | — |
| Fuerte | A ratos, solo unas palabras: 1 minuto fuerte y 2 suaves, repetido | 30 minutos y 3 días por semana; en los demás días sale «Media» |

- Con «Fuerte»: «Si llevas tiempo sin hacer ejercicio o tienes un problema de corazón, consulta antes a un médico.»
- Con fuerza y cardio al empezar: «Puedes llegar más cansado a las pesas. Para ganar fuerza suele ir mejor al terminar.» No lo impide.

**Qué ejercicio.** Hoy no hay ninguno de cardio. Se añaden ocho: caminar rápido, correr, cinta andando, cinta corriendo, bici estática, elíptica, remo en máquina y comba. La app propone uno y se puede cambiar como cualquier ejercicio:

| | Suave | Media | Fuerte |
|---|---|---|---|
| Gimnasio completo | Cinta andando | Elíptica | Bici estática |
| Resto | Caminar rápido | Caminar rápido | Correr |

Si lo propuesto carga una zona con molestia, se busca otro: la elíptica en el gimnasio completo y, en el resto, caminar en cuesta. Cargan la rodilla correr, la cinta corriendo, la bici y la comba; la cadera, correr y la cinta corriendo; la zona lumbar, el remo.

**Cómo se registra.** Una fila con los minutos hechos y la marca de completado, sin peso, repeticiones ni pregunta de esfuerzo. La app no propone subir. En el resumen y las estadísticas sale «Cardio: 20 min» aparte, sin sumar series, kilos, rangos ni marcas. Las fichas llevan texto y ninguna animación, con el mismo aviso que los ejercicios que hoy no la tienen.

## 5. Datos

- **Perfil** (todo opcional y al final): `goals`, `intensity`, `extraDays`, `excluded` y `cardio` (dónde, minutos, intensidad y días). `goal` se conserva: es el objetivo de los perfiles antiguos y, en los nuevos, el primero de los marcados. `targetWeightKg` pasa a admitir «sin objetivo».
- **Catálogo:** patrón nuevo de cardio, sin músculos principales, así que no entra en el reparto de pesas ni en el mapa del cuerpo. Filtro «Cardio» en la biblioteca.
- **Medida nueva: minutos.** Hoy la app no admite más de 600 segundos por serie. Los minutos se guardan donde van las repeticiones, de 1 a 180. **La base de datos sigue en la versión 6.**
- **Rutina:** campo opcional con la intensidad del cardio. El entreno la lee de la rutina, igual que la 2.9 con las molestias.
- **Copia de seguridad:** formato 6. Las del 1 al 5 se siguen abriendo. Una versión anterior dirá que la copia es más nueva, en vez de leerla mal.
- **Las rutinas guardadas no cambian.** Las nuevas se añaden, como hoy. Sin red, permisos ni dependencias nuevas.

## 6. Convivencia con la 2.9 (molestias)

- Las molestias mandan: primero se descartan ejercicios por molestia y luego por músculo excluido. Los adaptados conservan 2 series y su rango.
- El tope de dos tercios se calcula con las mismas respuestas nuevas y solo con los días seguros. El día extra no lo toca, porque no lleva ejercicios de esa zona.
- «Muchas» (12–20 y 15–25) no coincide con los rangos adaptados (12–15 y 15–20), para no mezclar sus historiales.
- Si la 2.9 acaba distinta de su plan, se revisa este diseño antes de programar.

## 7. Qué respaldan los estudios y qué no

De estos estudios se han leído **resúmenes de búsqueda**, no los textos completos.

| Decisión | Respaldo |
|---|---|
| Aviso de cardio antes de las pesas | Hacer primero la fuerza dio un 6,9 % más de fuerza en piernas; sin diferencias en músculo, grasa ni resistencia ([Eddens 2018](https://pubmed.ncbi.nlm.nih.gov/28917030/)). |
| Dejar combinar cardio y pesas | En 43 estudios no frenó el músculo ni la fuerza máxima; sí algo la fuerza explosiva, sobre todo en la misma sesión ([Schumann 2022](https://pubmed.ncbi.nlm.nih.gov/34757594/)). |
| Más series, con menos beneficio cada vez | Más series dan más músculo ([Schoenfeld 2017](https://www.pubmed.gov/27433992/)); en la fuerza el beneficio se frena antes ([metarregresión de 2024](https://sportrxiv.org/index.php/server/preprint/view/460), sin revisar por pares en esa versión). El 25 % y los topes de ejercicios son **criterio de Claude**. |
| Muchas repeticiones | Mismo músculo, menos fuerza ([Lopez 2021](https://pubmed.ncbi.nlm.nih.gov/33433148/), ya usado en la 2.9). |
| Medir la intensidad hablando | [Agencia de salud pública de EE. UU.](https://www.cdc.gov/physical-activity-basics/measuring/) |
| Combinar objetivos, intervalos 1/2, máximo de 3 días fuertes, qué ejercicio propone | **Criterio de Claude.** |

## 8. Límites conocidos

- La intensidad del cardio no se guarda en el historial, solo los minutos. Guardarla obligaría a cambiar la base de datos.
- El cardio cuenta en la duración del entreno, así que baja los «kg por minuto».
- La app no sabe qué máquinas tiene un gimnasio básico: propone caminar o correr.
- Con sesiones cortas y muchos músculos excluidos puede salir algún día con un solo ejercicio.
- Con 2 días de menos de una hora casi ningún músculo llega a sus series; la app ya lo avisa hoy.

## 9. Cómo se comprueba

- **Nada cambia sin querer:** con un solo objetivo, hasta 90 minutos, sin extras, exclusiones ni cardio, las rutinas son idénticas a las de la 2.9, comparadas una a una.
- Combinaciones de todo lo nuevo: ninguna sesión pasa del tiempo, ningún día vacío, ningún ejercicio dedicado a un músculo excluido, los días seguros iguales con y sin extra, y nada prioritario en el extra.
- Perfiles, rutinas y copias de la 2.8 y la 2.9 se abren igual.
- En el emulador: cuestionario entero, propuesta, entreno con cardio y resumen, a letra normal y al 200 %. **Las capturas de las pantallas nuevas se enseñan al usuario en cuanto existan**, antes de seguir.

La simulación previa reproduce el generador de la 2.8 (el primer día del ejemplo de la 2.9 sale igual). Días seguros con exclusiones: 50 960 casos con 1 a 5 músculos fuera, ninguno vacío ni pasado de tiempo. Días extra: 9072, todos con al menos 2 ejercicios y sin prioritarios. Intensidad: 675, sin fallos. No incluía molestias ni cardio.

## 10. Decisiones de Claude que el usuario puede cambiar

| Decisión | Si estaba mal |
|---|---|
| Título «¿Cuáles son tus objetivos?» en vez de «objetivo principal» | Cambiar una frase |
| Rangos exactos de «Pocas» (3–6) y «Medias» (6–10), algo distintos de los 4–6 y 6–12 del ejemplo | Cambiar números; los pesos apuntados con otro rango dejan de servir de referencia |
| 30 minutos mínimos de pesas con cardio | Un número; con 20 sale un ejercicio por día |
| No rellenar las 2 horas | Subir topes y repetir la simulación |
| El extra: 45 minutos, 5 ejercicios, sin cardio | Unos números y repetir pruebas |
| Hasta 5 músculos excluidos | Un número; con más, hay que resolver días vacíos |
| El primer músculo decide si un ejercicio se excluye | Cambiar la regla; si se quita también la sentadilla al excluir glúteos, quedan pocos ejercicios de cuádriceps en casa |
| Cardio en todos los días seguros | Haría falta preguntar cuántos: una opción más |
| Una sola rutina para los días aparte | Un cambio pequeño |
| Los ocho ejercicios, sus textos y qué articulación cargan | Se edita uno a uno; el usuario debe leer los textos |

**Queda a criterio de quien lo programe:** nombres internos, dónde va cada función y si las opciones cortas son botones o lista, con los componentes y colores que ya hay.
