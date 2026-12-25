# Animaciones de los ejercicios: reparto y guía de autor

Cada ejercicio con animación tiene una entrada en la tabla `exercises` de `android/app/src/main/assets/exercise_clips.json`
que dice qué clip usa. Los que no la tienen salen sin animación (y sin cargar el modelo 3D).

## Reparto de los 148

- **Propio:** el ejercicio tiene su clip, con su mismo id. Para escribirlo se puede partir de una copia de otro parecido.
- **Variante:** usa el clip de otro cambiando material o ángulos fijos. Solo cuando el resto del movimiento es idéntico.
- **Material esquemático:** cualquier pieza puede colgar de cualquier articulación (`attachTo`; una barra lisa corta,
  `lengthMm` desde 300 y `plates` 0, sirve de almohadilla; las `MACHINE` ya traen rodillo con superficies), girarse y moverse con `move`; un `FLOOR` pequeño e inclinado
  hace de plataforma. Con eso se intentan las máquinas que no existen como pieza.
- **Difícil:** con el material o el esqueleto actuales saldría una técnica engañosa. Se publica sin animación y se lista
  al usuario; si se amplía el material, se revisa.

`params` tiene hoy **un solo campo, `angles`**, y hace falta para una sola variante (`curl-martillo`); la otra variante
(`curl-polea`) solo usa `equipment`. No hay parámetros de agarre ni de ritmo: cambiar el agarre o los codos cambia polos y
objetivos, y entonces es un clip propio. El ancho de agarre de una barra ya es un parámetro de la pieza (`gripMm`).

Total: 144 con clip propio, 2 variantes y 2 difíciles con el material o el esqueleto actuales.

### Tarea 5 — Sentadilla y zancada (15)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `sentadilla-barra` — Sentadilla con barra | Propio | Hecho. |
| `sentadilla-frontal` — Sentadilla frontal | Propio | Barra delante, codos altos (brazo casi horizontal también abajo) y tronco más vertical que con la barra atrás (10–20° abajo). |
| `sentadilla-goblet` — Sentadilla goblet | Propio | Mancuerna de pie ante el pecho, palmas en `cup_R`/`cup_L`. |
| `sentadilla-mancuernas` — Sentadilla con dos mancuernas | Propio | Brazos colgando con dos mancuernas; el tronco se inclina más que en goblet. |
| `prensa` — Prensa de piernas | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Placa: `FLOOR` pequeño girado y movido con `move` (pies: `dir` = su normal); respaldo: `INCLINE_BENCH`. |
| `sentadilla-hack` — Sentadilla hack | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Placa y respaldo con `FLOOR` girados; hombreras: mancuernas pequeñas tumbadas (`headMm` 70) sobre los hombros, declaradas en `contacts`. |
| `sentadilla-multipower` — Sentadilla en multipower | Propio | Barra que baja recta y pies adelantados; el soporte hace de guías. |
| `zancada-mancuernas` — Zancadas con mancuernas | Propio | Paso al frente y vuelta. |
| `zancada-caminando` — Zancadas caminando | Propio | En el sitio (los pies se deslizan hacia atrás): un bucle no puede avanzar sin saltar. |
| `zancada-inversa` — Zancadas hacia atrás | Propio | Paso atrás, manos en la cintura. |
| `sentadilla-bulgara` — Sentadilla búlgara | Propio | Pie trasero en el banco, mancuernas a los lados. |
| `sentadilla-bulgara-corporal` — Sentadilla búlgara sin peso | Propio | Silla (un banco corto) y manos en la cintura: los brazos cambian. |
| `sentadilla-aire` — Sentadilla sin peso | Propio | Brazos al frente, sin material. |
| `sentadilla-pistola` — Sentadilla a una pierna | Propio | Una pierna; el tobillo llega a −38° (usa como mucho ≈ −35°) y el tronco queda a ≈ 35°. |
| `subida-cajon` — Subidas al banco | Propio | El banco hace de cajón. |

### Tarea 6 — Bisagra de cadera (13)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `peso-muerto` — Peso muerto | Propio | Desde el suelo: barra vertical sobre el medio del pie, cadera entre rodilla y hombro, rodillas algo abiertas. |
| `hiperextensiones` — Extensiones de espalda en banco romano | Propio | Hecho. Apoyo y rodillos: mancuernas atravesadas; plataforma y armazón: `FLOOR` y barras lisas. |
| `peso-muerto-rumano` — Peso muerto rumano con barra | Propio | Rodillas algo dobladas y fijas, hasta media espinilla. |
| `peso-muerto-rumano-mancuernas` — Peso muerto rumano con mancuernas | Propio | Dos mancuernas: las manos ya no van a una barra. |
| `peso-muerto-piernas-rigidas` — Peso muerto con piernas rígidas | Propio | Piernas casi rectas y menos recorrido; la rodilla la decide la raíz, no un parámetro. |
| `buenos-dias` — Buenos días | Propio | Barra a la espalda, bisagra de cadera. |
| `hip-thrust-barra` — Hip thrust con barra | Propio | Espalda en el banco y barra en la cadera (declarar el contacto). |
| `hip-thrust-mancuerna` — Hip thrust con mancuerna | Propio | Una mancuerna atravesada en la cadera. Candidato a variante de `hip-thrust-barra` (cambiar `barra` por una de ~450 mm con discos pequeños), sin probar. |
| `hip-thrust-maquina` — Hip thrust en máquina | Propio | Hecho. `MACHINE`: su asiento hace de respaldo y la palanca (pivote hacia los pies) lleva el rodillo. |
| `peso-muerto-sumo` — Peso muerto sumo | Propio | Pies a ±390 y puntas fuera, rodillas sobre las puntas, agarre por dentro, tronco más erguido que el convencional. |
| `pull-through` — Pull-through en polea | Propio | Cable bajo por detrás, entre las piernas. |
| `puente-gluteo` — Puente de glúteos | Propio | Tumbado, sin material. |
| `puente-gluteo-una-pierna` — Puente de glúteos a una pierna | Propio | Un solo pie apoyado. |

### Tarea 7 — Empujes (25)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `press-banca-barra` — Press banca con barra | Propio | Hecho. |
| `press-inclinado-barra` — Press inclinado con barra | Propio | Respaldo a 30°: cambia toda la postura. |
| `press-banca-mancuernas` — Press banca con mancuernas | Propio | Dos mancuernas en el banco plano. |
| `press-inclinado-mancuernas` — Press inclinado con mancuernas | Propio | Respaldo a 30° y mancuernas. |
| `press-suelo-mancuernas` — Press en el suelo con mancuernas | Propio | En el suelo, con parada al tocar el codo. |
| `press-pecho-maquina` — Press de pecho en máquina | Propio | Sentado, respaldo vertical y palanca hacia delante. |
| `press-inclinado-maquina` — Press inclinado en máquina | Propio | Otra palanca y otra trayectoria (arriba y adelante). |
| `fondos-pecho` — Fondos en paralelas inclinando el torso | Propio | Paralelas, tronco inclinado y rodillas dobladas. |
| `flexiones-inclinadas` — Flexiones con las manos elevadas | Propio | Manos en un banco: otro ángulo del cuerpo. |
| `flexiones-rodillas` — Flexiones apoyando las rodillas | Propio | Rodillas en el suelo (no se pueden fijar: comprobar que no se muevan). |
| `flexiones` — Flexiones | Propio | En el suelo. |
| `flexiones-declinadas` — Flexiones con los pies elevados | Propio | Pies en una silla (banco). |
| `flexiones-arqueras` — Flexiones arqueras | Propio | Manos muy separadas, a un lado y a otro (`loop`). |
| `press-militar-barra` — Press militar con barra | Propio | De pie, la cabeza aparta la barra. |
| `press-hombro-mancuernas-sentado` — Press de hombro sentado con mancuernas | Propio | Sentado con respaldo casi vertical. |
| `press-hombro-mancuernas-pie` — Press de hombro de pie con mancuernas | Propio | De pie: piernas y raíz distintas del sentado. |
| `press-arnold` — Press Arnold | Propio | Gira las palmas mientras sube. |
| `press-hombro-maquina` — Press de hombro en máquina | Propio | Palanca hacia arriba. |
| `flexiones-pica` — Flexiones en pica | Propio | Cadera alta en V invertida. |
| `press-cerrado` — Press banca con agarre cerrado | Propio | Agarre estrecho y codos pegados: cambian los polos, no solo la barra. |
| `fondos-asistidos` — Fondos asistidos en máquina | Propio | Paralelas y una plataforma móvil (banco con `move`) bajo las rodillas. |
| `fondos-triceps` — Fondos en paralelas | Propio | Paralelas, torso vertical. |
| `fondos-banco` — Fondos entre bancos o sillas | Propio | Manos en la silla a la espalda. |
| `flexiones-cerradas-rodillas` — Flexiones cerradas apoyando las rodillas | Propio | Manos bajo los hombros, rodillas en el suelo. |
| `flexiones-diamante` — Flexiones diamante | Propio | Manos juntas bajo el pecho. |

### Tarea 8 — Tirones (16)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `remo-barra` — Remo con barra | Propio | Tronco inclinado, barra al ombligo. |
| `remo-t` — Remo en barra T | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. `BARBELL` girada con un extremo en el suelo (`move`); agarre: barra lisa corta unida a `hand_R`, que cierra las manos. |
| `remo-mancuerna-una-mano` — Remo con una mancuerna | Propio | Hecho. |
| `remo-mancuernas-inclinado` — Remo inclinado con dos mancuernas | Propio | Dos mancuernas, agarre neutro. |
| `remo-banco-inclinado` — Remo con el pecho en banco inclinado | Propio | Boca abajo en el banco inclinado. |
| `remo-polea-sentado` — Remo en polea sentado | Propio | Sentado en el suelo o banco bajo, cable al frente. |
| `remo-maquina` — Remo en máquina | Propio | Pecho contra el apoyo y palanca. |
| `jalon-pecho` — Jalón al pecho | Propio | Sentado, barra lisa con cable desde arriba. |
| `jalon-agarre-cerrado` — Jalón con agarre cerrado | Propio | Manos juntas y neutras, codos por delante. |
| `dominada-pronacion` — Dominadas | Propio | Hecho. |
| `dominada-supinacion` — Dominadas con las palmas hacia ti | Propio | Palmas hacia ti y codos por delante. |
| `dominada-negativa` — Dominadas negativas | Propio | Solo baja despacio (`loop` con la subida rápida) y con cajón. |
| `dominada-asistida` — Dominadas asistidas en máquina | Propio | Rodillas en una plataforma que sube (banco con `move`). |
| `remo-invertido` — Remo invertido bajo una barra | Propio | Barra en el soporte a la altura de la cadera, talones en el suelo. |
| `face-pull` — Face pull | Propio | Cable a la altura de la cara; dos cables hacen de cuerda. |
| `remo-menton` — Remo al mentón | Propio | Barra pegada al cuerpo, codos altos. |

### Tarea 9 — Aislamiento (57)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `aperturas-mancuernas` — Aperturas con mancuernas | Propio | Arco con codos fijos en banco plano. |
| `aperturas-polea` — Cruce de poleas | Propio | Dos cables altos. |
| `contractora-pecho` — Contractora de pecho | Difícil | La palanca de la máquina solo gira de delante atrás, no en cruz. Opción: brazos sin palanca y asas cortas en las manos, si no engaña. |
| `cruce-polea-baja` — Cruce de poleas desde abajo | Propio | Dos cables bajos, sube en arco. |
| `jalon-brazos-rectos` — Jalón con brazos rectos | Propio | Cable alto, brazos rectos. |
| `elevaciones-y-t` — Elevaciones en Y y T tumbado | Propio | Boca abajo; alterna Y y T (`loop`). |
| `pullover-mancuerna` — Pullover con mancuerna | Propio | Palmas en `cup_*`, por detrás de la cabeza (receta en la guía; pide permiso de aristas). |
| `encogimientos-barra` — Encogimientos con barra | Propio | Solo sube el omóplato (`scapula.elev`). |
| `encogimientos-mancuernas` — Encogimientos con mancuernas | Propio | Igual, con los brazos a los lados y dos mancuernas. |
| `elevaciones-laterales` — Elevaciones laterales con mancuernas | Propio | Brazos en cruz. |
| `elevaciones-laterales-polea` — Elevaciones laterales en polea | Propio | Un brazo y un cable cruzado. |
| `elevaciones-laterales-maquina` — Elevaciones laterales en máquina | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Sentado; almohadillas: barras lisas cortas unidas a `elbow_R` y `elbow_L`. |
| `pajaros-mancuernas` — Pájaros con mancuernas | Propio | Tronco muy inclinado, de pie. |
| `pajaros-banco` — Pájaros apoyado en banco inclinado | Propio | Boca abajo en el banco a 30°. |
| `contractora-inversa` — Contractora inversa | Difícil | La palanca no puede abrirse en horizontal. Opción: brazos sin palanca y asas cortas en las manos, si no engaña. |
| `pajaros-polea` — Pájaros en polea | Propio | Cables cruzados. |
| `elevaciones-frontales` — Elevaciones frontales con mancuernas | Propio | Brazos al frente. |
| `rotacion-externa-polea` — Rotación externa en polea | Propio | Codo al costado, gira el antebrazo. |
| `curl-barra` — Curl con barra | Propio | Curl de pie con barra. |
| `curl-mancuernas` — Curl con mancuernas | Propio | Base de curl martillo: brazos por ángulos, mancuernas en las manos. |
| `curl-martillo` — Curl martillo | Variante | `curl-mancuernas` con `params.angles` `forearm_R.pron` neutro (sin girar). |
| `curl-inclinado` — Curl en banco inclinado | Propio | Brazos colgando por detrás del torso. |
| `curl-concentrado` — Curl concentrado | Propio | Sentado, codo en el muslo. |
| `curl-predicador-maquina` — Curl en máquina predicador | Propio | Palanca y apoyo del brazo (pieza extra inclinada). |
| `curl-predicador-barra` — Curl predicador con barra | Propio | Banco predicador hecho con un banco inclinado. |
| `curl-polea` — Curl en polea baja | Variante | `curl-barra` con `equipment`: barra corta lisa y un cable unido a `barra.center`. |
| `curl-martillo-cuerda` — Curl martillo con cuerda | Propio | Dos cables y agarre neutro. |
| `extension-polea-barra` — Extensión de tríceps en polea con barra | Propio | Codos pegados, empuja abajo. |
| `extension-polea-cuerda` — Extensión de tríceps en polea con cuerda | Propio | Cuerda: dos cables, manos neutras que se separan. |
| `extension-sobre-cabeza-polea` — Extensión sobre la cabeza en polea | Propio | De espaldas a la polea. |
| `extension-sobre-cabeza-mancuerna` — Extensión sobre la cabeza con mancuerna | Propio | Palmas en `cup_*` tras la cabeza (receta en la guía). |
| `patada-triceps` — Patada de tríceps | Propio | Tronco inclinado, un brazo. |
| `press-frances` — Press francés | Propio | Tumbado, barra a la frente. |
| `maquina-triceps` — Extensión de tríceps en máquina | Propio | Sentado, palanca. |
| `extension-cuadriceps` — Extensión de cuádriceps | Propio | Sentado; `contact: shin` en `pad_back_R` del rodillo. |
| `curl-femoral-tumbado` — Curl femoral tumbado | Propio | Boca abajo; rodillo tras los tobillos (`contact: calf`). |
| `curl-femoral-sentado` — Curl femoral sentado | Propio | Sentado; `contact: calf` en `pad_front_R`. |
| `curl-femoral-pie` — Curl femoral de pie en máquina | Propio | De pie, una pierna; rodillo con `contact: calf`. |
| `curl-femoral-mancuerna` — Curl femoral con mancuerna | Propio | Mancuerna sujeta entre los pies. |
| `curl-femoral-deslizante` — Curl femoral deslizando los pies | Propio | Puente y talones que se deslizan. |
| `curl-nordico` — Curl nórdico | Propio | La raíz gira alrededor de las rodillas (varios fotogramas). |
| `patada-gluteo-polea` — Patada de glúteo en polea | Propio | Cable en el tobillo. |
| `patada-gluteo-suelo` — Patada de glúteo en cuadrupedia | Propio | Cuadrupedia. |
| `maquina-abductora` — Máquina de abductores | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Sentado; barras lisas cortas por fuera de `knee_R` y `knee_L`. |
| `abduccion-polea` — Abducción de cadera en polea | Propio | Cable en el tobillo, pierna al lado. |
| `abduccion-tumbado` — Abducción de cadera tumbado | Propio | De lado en el suelo (postura solo por ángulos). |
| `maquina-aductora` — Máquina de aductores | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. Sentado; barras lisas cortas por dentro de `knee_R` y `knee_L`. |
| `gemelos-pie-maquina` — Elevación de talones de pie en máquina | Propio | Hombreras con la palanca; escalón (banco bajo). |
| `gemelos-sentado-maquina` — Elevación de talones sentado en máquina | Propio | Sentado, rodillo sobre los muslos. |
| `gemelos-prensa` — Elevación de talones en prensa | Propio | Material esquemático; si no queda claro, a `WITHOUT_CLIP`. La placa de `prensa`; pies `orient: none` y solo se mueve el tobillo. |
| `gemelos-mancuernas` — Elevación de talones con mancuernas | Propio | Escalón y mancuernas a los lados. |
| `gemelos-barra` — Elevación de talones con barra | Propio | Barra a la espalda. |
| `gemelos-sentado-mancuerna` — Elevación de talones sentado con mancuerna | Propio | Sentado, mancuerna sobre el muslo. |
| `gemelos-peso-corporal` — Elevación de talones sin peso | Propio | Una mano en la pared: el brazo cambia. |
| `gemelos-una-pierna` — Elevación de talones a una pierna | Propio | Un solo pie en el escalón. |
| `curl-muneca` — Curl de muñeca | Propio | Antebrazos en los muslos, solo la muñeca. |
| `curl-muneca-inverso` — Curl de muñeca inverso | Propio | Palmas abajo: cambia el recorrido de la muñeca, no solo un ángulo fijo. |

### Tarea 10 — Core (22)

| Ejercicio | Reparto | Por qué |
|---|---|---|
| `superman` — Superman | Propio | Boca abajo; isométrico con respiración leve. |
| `sentadilla-pared` — Sentadilla isométrica en pared | Propio | Isométrico; la pared es un `FLOOR` girado. |
| `sentadilla-pared-una-pierna` — Sentadilla en pared a una pierna | Propio | Una pierna estirada. |
| `puente-mantenido` — Puente de glúteos mantenido | Propio | Isométrico arriba: otra curva de tiempo que `puente-gluteo`. |
| `crunch` — Encogimiento abdominal | Propio | Enrolla el tronco. |
| `crunch-polea` — Encogimiento en polea | Propio | De rodillas con cable alto. |
| `crunch-maquina` — Encogimiento en máquina | Propio | Sentado, palanca. |
| `elevacion-piernas-suelo` — Elevación de piernas tumbado | Propio | Tumbado. |
| `elevacion-rodillas-colgado` — Elevación de rodillas colgado | Propio | Colgado, rodillas. |
| `elevacion-piernas-colgado` — Elevación de piernas colgado | Propio | Colgado, piernas rectas. |
| `bicicleta` — Abdominal bicicleta | Propio | Alterno (`loop`, `linear`). |
| `giro-ruso` — Giro ruso | Propio | Alterno a los dos lados. |
| `dead-bug` — Dead bug | Propio | Alterno. |
| `press-pallof` — Press Pallof | Propio | Cable de lado. |
| `lenador-polea` — Leñador en polea | Propio | Diagonal con giro del tronco. |
| `plancha` — Plancha | Propio | Antebrazos en el suelo: brazos por ángulos (el codo no se puede fijar). |
| `plancha-lateral` — Plancha lateral | Propio | De lado sobre un antebrazo; por ángulos. |
| `hollow` — Hollow hold | Propio | Isométrico boca arriba. |
| `plancha-copenhague` — Plancha Copenhague | Propio | De lado con la pierna en el banco; la más delicada de cuadrar. |
| `l-sit` — L-sit en paralelas | Propio | Paralelas, piernas al frente. |
| `colgarse-barra` — Colgarse de la barra | Propio | Colgado, respiración leve. |
| `paseo-granjero` — Paseo del granjero | Propio | Andar en el sitio con dos mancuernas. |

## Guía para escribir clips

**Archivo:** `android/app/src/main/assets/exercise_clips.json`, con los clips y la tabla que dice cuál usa cada ejercicio.
Campo desconocido, punto que no existe, ángulo fuera de límites o círculo = error que nombra el clip.

```json
{"clips": [ …clips, como el de abajo… ],
 "exercises": {
   "curl-barra": {"clip": "curl-barra"},
   "curl-martillo": {"clip": "curl-mancuernas", "params": {"angles": {"forearm_R.pron": 80}}},
   "curl-polea": {"clip": "curl-barra", "equipment": [
     {"id": "barra", "kind": "BARBELL", "position": [0, -250, 800], "params": {"lengthMm": 1000, "plates": 0}},
     {"id": "cable", "kind": "CABLE", "position": [0, -900, 0], "attachTo": "barra.center", "params": {"heightMm": 150}}]}}}
```

(Los números de las variantes son orientativos.)

- La clave de `exercises` es el id del catálogo (`exercises.json`); `clip` es el `id` de un elemento de `clips`. Todo clip
  tiene que usarlo algún ejercicio.
- Variante: cada pieza de `equipment` **sustituye entera** a la del mismo `id` o, si no la hay, se añade (no se pueden
  quitar: no hay `remove`, se añadirá si una familia lo necesita). `params.angles` vale eso en **todo** el clip; con
  `mirror` basta el `_R`. Por eso `curl-mancuernas` tiene que mover los brazos **por ángulos**.
- `nameEs` es el del ejercicio en el catálogo. TalkBack anuncia el ejercicio que se ve, aunque comparta clip.
- Al añadir un ejercicio, quítalo de `WITHOUT_CLIP` en `ClipCatalogTest.kt`.

**Unidades:** mm, grados, segundos. **Mundo:** +x izquierda del cuerpo, +y espalda, +z arriba, suelo z = 0; el cuerpo mira a −y. La derecha está en x < 0.

```json
{"id":"press","nameEs":"Press de banca","loop":"pingpong","durationS":1.2,
 "equipment":[{"id":"banco","kind":"FLAT_BENCH"},{"id":"barra","kind":"BARBELL","position":[0,240,1030]}],
 "keys":[
  {"t":0,"root":{"position":[0,-240,545],"rotationDeg":[-90,0,0]},
   "angles":{"wrist_L.flex":-40,"wrist_R.flex":-40},
   "ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-0.8,-0.5,-0.8]},
         {"limb":"foot_R","target":"world:-230,-600,0"}]},
  {"t":1.2,"move":{"barra":{"position":[0,175,702]}}}]}
```

**Tiempo.** `pingpong`: `durationS` es solo la ida. `loop`: vuelve al primer fotograma interpolando; si hay uno en t = `durationS` tiene que ser igual al primero, también en `pole`, `dir`, `fingers` y `toes`.

**Suavizado.** `ease` dice cómo pasa el tiempo **para todo el clip** entre este fotograma y el siguiente: `smooth` (arranca y frena; por defecto), `linear`, `in` (solo arranca despacio), `out` (solo frena). Un valor que no nombra el fotograma de en medio lo cruza al mismo paso que lo demás.
- `smooth` + `smooth` **se para** en el fotograma de en medio. Úsalo solo si quieres una pausa.
- Para pasar de largo: `in` y después `out` (con más fotogramas, `linear` en los de en medio).
- En un `loop` que no para nunca (bicicleta, andar), `linear` en todos.

**Simetría.** Con `"mirror": true` en el clip escribe solo el lado derecho:
```json
{"id":"press","nameEs":"Press","durationS":1.2,"mirror":true, …
 "angles":{"wrist_R.flex":-40},
 "ik":[{"limb":"hand_R","target":"barra.grip_R","pole":[-0.8,-0.5,-0.8]}]}
```
- Los ángulos pasan a `_L` con el mismo signo. En `world:`, `pole`, `dir`, `fingers` y `toes` se cambia el signo de la x. `barra.grip_R` pasa a `barra.grip_L`, y `cajon_R.top` a `cajon_L.top` si existe esa pieza.
- Lo que escribas de la izquierda manda **en todo el clip**: un ángulo o un miembro `_L` que salga en cualquier fotograma ya no se copia en ninguno.
- El tronco y el material no se reflejan: pon tú las dos mancuernas.
- Da error: un `_L` sin pareja a la derecha, un punto sin pareja (`barra.center`: escribe tú `hand_L`), la raíz fuera de x = 0 o girada hacia un lado con miembros fijados, y una pieza en `hand_R` sin otra igual en `hand_L`.
- Si fijas tú la mano izquierda, el error «no pinta nada» puede venir de un ángulo copiado: escribe entonces los dos lados.

**Raíz.** `position` = punto medio de las caderas. De pie: z ≈ 881 (es el valor por defecto). Tumbado: z = superficie + 105. `rotationDeg` = x, luego y, luego z, ejes fijos: x = −90 boca arriba con la cabeza hacia +y; x = 90 boca abajo con la cabeza hacia −y; x = 30 inclinado hacia delante; z = 90 mira a su izquierda.

**Ángulos** (`"articulación.eje"`, 0 = de pie, brazos colgando, palmas al frente; el mismo signo en los dos lados):

| Articulación | Positivo | Límites |
|---|---|---|
| `lumbar` | flex adelante, abd a la derecha, rot a la izquierda | −15/50, ±20, ±10 |
| `thoracic` | igual | −15/30, ±20, ±35 |
| `neck` | igual | ±45, ±45, ±60 |
| `scapula_X` | elev, retr (juntar), uprot (arriba) | −15/30, −25/20, −10/60 |
| `shoulder_X` | flex, abd, rot externa | −60/180, −45/180, −70/90 |
| `elbow_X`, `knee_X` | flex | 0/150 |
| `forearm_X` | pron (0 = palma al frente) | 0/160 |
| `wrist_X` | flex (− = extensión), abd radial | −90/80, −30/20 |
| `hip_X` | flex, abd, rot externa | −30/135, −30/45, ±45 |
| `ankle_X` | flex = de puntillas, inv, rot = punta hacia fuera (0 = la de reposo, ya unos 18° afuera; −18 = al frente) | −38/50, −15/35, −30/15 |
| `toes_X` | flex (− = doblados al apoyar la bola) | −60/40 |
| `fingers_X`, `fingertips_X`, `thumb_X` | flex = cerrar (nudillos, falanges, pulgar); **se ponen solos**, ver «Manos» | 0/70, 0/75, 0/60 |

Los límites que valen son los del esqueleto de `anatomy.bin`; si alguno cambia, el error dice cuál es.

El omóplato no lo mueve la IK: ponle `uprot` ≈ un tercio de lo que sube el brazo (55–60 colgado de una barra).

**Fijar (`ik`)**, `limb` = `hand_L/R`, `foot_L/R`. No des los ángulos de hombro, codo, cadera ni rodilla de un miembro fijado.
- `target`: `world:x,y,z`, `pieza.punto` o `free` (suelta).
- `pole`: dirección **del mundo** hacia donde sale el codo o la rodilla. Sin él: codo abajo-atrás-fuera del tronco, rodilla adelante de la pelvis, o hacia `toes` si lo das (giran con el cuerpo).
- `contact`: mano `grip` (centro de la barra), `palm`, `wrist`; pie `sole` (bajo el tobillo), `heel`, `ball`, `ankle`; pierna, 70 mm por encima del tobillo, `shin` (delante) y `calf` (detrás), para los rodillos: el tobillo queda libre y su ángulo lo das tú.
- `orient`: mano `over` (pulgar según el eje del punto), `under` (al revés), `flat` (palma contra la superficie), `none` (manda `forearm.pron` y `wrist`); pie `flat` o `none`. Por defecto según el punto; con `world:`, la mano es `none` y el pie `flat`.
- `dir`: hacia dónde apunta el pulgar, o la normal de la superficie, si el punto no lo da. Agarre neutro: `[0,-1,0]`. `fingers`: dedos de una mano `flat`. `toes`: hacia dónde apunta la punta de un pie `flat`, ver «Pies».
- Con `over`/`under`, `wrist.flex` se sigue dando (−40 en un press).

**Manos: se cierran solas.** No escribas nada de los dedos.
- Mano con `contact: grip` (el normal) en un punto con mango, o que lleva una pieza (`attachTo`) cogida por él: cerrada según el grosor (28 mm → 60/50/42 de nudillos, falanges y pulgar; 35 mm → 50/55/48; entre medias se interpola).
- `palm`: abierta **siempre, aunque la mano lleve una pieza**; sobre algo redondo (`pad_*` del rodillo, `cup_*`) los dedos se curvan para seguirlo y el pulgar queda al lado.
- `orient: flat`, un punto sin mango (`banco.edge_R`) o `world:` sin nada en la mano: abierta.
- Mano sin fijar o `free`: suelta, un poco curvada. Al coger o soltar entre dos fotogramas se cierra o se abre a la vez que llega o se va.
- Para otra cosa (agarre de gancho, pulgar por encima de la barra), da el eje en `angles`: `"thumb_R.flex": 10`. El eje que escribas es tuyo **en todo el clip**; los otros dos siguen solos.
- El punto de agarre está a 66 mm de la muñeca hacia los dedos y a 11 mm + el radio del mango por delante de la palma: con mangos gordos la mano queda más lejos. La IK ya lo cuenta.
- Desde unos 45 mm de grosor el pulgar no llega a rodear el mango. Un rodillo o una bola no se agarran: se apoya la palma en sus puntos de superficie.
- **Mancuerna de pie en las dos manos** (goblet, pullover, extensión sobre la cabeza): `rotationDeg` `[0,-90,0]` y manos a `cup_R`/`cup_L`. Anima la mancuerna con `move`. Funciona con `mirror`.
  - Goblet: `fingers` `[0,-1,0]`, `pole` `[-0.5,-0.2,-1]`.
  - Extensión sobre la cabeza: `fingers` `[0,1,0]`, `pole` `[-0.5,-1,0.3]`; limpia en todo el recorrido (medido en la revisión).
  - Pullover: `fingers` `[0,1,1]`, `pole` `[-0.5,-1,0.3]`. Probado como clip entero con la raíz del press: palmas en un arco de 530 mm de radio alrededor del hombro (y 240, z 545), de la vertical a 55° hacia la cabeza, mancuerna inclinada solo un cuarto de ese ángulo (`rotationDeg` de `[-90,-90,90]` a `[-90,-76,90]`), `scapula_R.uprot` de 30 a 58. Pasa `check` y no toca nada, pero deja unas pocas aristas de piel fuera de margen (`chest_upper`, `chest_mid`, `lats`): es el caso de `STRETCH_ALLOWED` (ver «Comprobar»). Con más arco (70°), la muñeca no da o la mancuerna toca la cabeza.

**Pies: hacia dónde apuntan.** Un pie `flat` tiene la planta plana y la punta quieta mientras está apoyado.
- Lo normal es dar solo `toes`: `"toes": [-0.4,-1,0]` son 22° hacia fuera en el pie derecho (x = tangente del ángulo; sentadilla 15–30°: 0,27–0,58). La planta sigue plana y la rodilla va hacia la punta.
- Solo `pole`: la punta se pone hacia donde dobla la rodilla **en el primer fotograma de cada apoyo** y ahí se queda aunque la rodilla cambie. Los dos: cada uno por su cuenta, y `check` los compara. Es la forma de abrir un poco más la rodilla que el pie.
- Hay que darlo desde el primer objetivo del pie. Si el tobillo no puede girar tanto se queda en el límite, la rodilla arrastra el pie y `check` avisa: más de 4° de lo pedido, o más de 4° de giro con el pie apoyado.
- **Rodilla metida:** `check` avisa, a cualquier flexión, si la rodilla queda **más de 15 mm por dentro** de la recta de la cadera al tobillo. Con los pies más abiertos que la cadera no vale la rodilla recta al frente: abre `pole`.
- **Rodilla fuera del pie:** avisa si cae **a más de 45 mm** de la línea del pie, no está encima del tobillo **y** dobla a más de 4° de donde mira la punta. Un sumo ancho (±300 a ±400, espinilla vertical, `toes` −0,65, `pole` −0,85) pasa.
- Pie que **no** va plano (gemelos, pie de atrás de una zancada, empeine en un banco): `orient: none` y `ankle_X.rot` entre −18 y −10, o la punta sale 18° hacia fuera.
- Hip thrust: la rodilla apunta arriba, `pole` ≈ `[-0.05,-0.3,1]`. Placa vertical de prensa: `dir` `[0,1,0]`, `toes` y `pole` `[-0.27,0,1]`.
- Ejemplo (la sentadilla): pies a ±180, `toes` 0,4 y `pole` 0,55 arriba, 0,5 a media bajada y 0,4 abajo.

**Material.** `position` y `rotationDeg` lo colocan; `move` lo anima. Barra a dos manos: anima la barra y fija las dos manos a ella. Mancuerna: `attachTo: "hand_R"` sin posición, y la mano a `world:` con `orient: over` y `dir`. Barra a la espalda: `attachTo: "thoracic"`, `position` ≈ `[0,130,255]`. Pegado a una mano, los ejes son los de la mano **con el brazo colgando y la palma al frente**: en pronación su x se da la vuelta. Una mano no puede agarrarse a algo que cuelga de ella.

| Tipo (origen) | Puntos (**grosor** del mango en mm) | Parámetros |
|---|---|---|
| `BARBELL` (centro) | `center`, `grip_L/R` (**28**), `end_L/R` | `lengthMm` 2200, `gripMm` 400, `plateMm` 450, `plates` 1 (0 y menos de 1500 mm = barra lisa) |
| `EZ_BAR` (centro) | `center`, `grip_L/R` (**28**) | `plateMm` 250, `plates` 1 |
| `DUMBBELL` (mango) | `grip` (**30**), `end_L/R`, `cup_L/R` (palmas bajo el disco de +x, con la mancuerna de pie) | `headMm` 130 |
| `KETTLEBELL` (asa) | `grip` (**32**), `cup_L/R` (palmas bajo la bola, a 45°), `bottom` | `ballMm` 200 |
| `FLAT_BENCH` (suelo) | `top`, `head` (+y), `foot` (−y), `side_L/R`, `edge_L/R` | `heightMm` 440, `lengthMm` 1200 |
| `INCLINE_BENCH` (suelo, bajo la unión) | `seat`, `back_low/mid/high`, `top` | `heightMm` 440, `backDeg` 45, `backWidthMm` 280 (solo el ancho del respaldo, 200–700) |
| `RACK` (suelo) | `hook`, `hook_L/R` (**28**) | `hookMm` 1400, `heightMm` 2200 |
| `PULLUP_BAR` (suelo) | `center`, `grip_L/R` (**32**) | `heightMm` 2300, `gripMm` 300 |
| `DIP_BARS` (suelo) | `grip_L/R` (**36**) | `heightMm` 1250, `widthMm` 550 |
| `CABLE` (suelo, bajo la polea) | `pulley`; el agarre del extremo (**30**; con `handle` 0, ninguno) | `heightMm` 2000, `handle` 1; `attachTo` = dónde acaba el cable: mano o `barra.center` |
| `MACHINE` (como el inclinable) | `seat`, `back_low/mid/high`, `top`, `lever`; con `pad` 0, `lever_L/R` (**28**); con rodillo, su superficie: `pad_front/back/top/bottom_L/R` | `heightMm` 450, `backDeg` 80, `backWidthMm` 280 (solo el ancho del respaldo), `pivotYMm` −420, `pivotZMm` 440, `leverMm` 350, `gripMm` 200, `pad` 1, `leverDeg` 0 (animable con `move`: + = adelante y arriba) |
| `FLOOR` (centro) | `center` | `widthMm`, `lengthMm` 2400 |

No hay cuerda ni barra de jalón propias: `BARBELL` corta con `plates` 0, o el agarre del cable. Los puntos sin grosor no cierran la mano.

**Rodillo.** `front`, `back`, `top` y `bottom` son las caras hacia −y, +y, arriba y abajo **con la palanca colgando**, y giran con ella. Su eje (`lever`) está dentro: fijar ahí un miembro da error. Extensión de cuádriceps: `contact: shin` a `pad_back_R`. Curl femoral sentado: `contact: calf` a `pad_front_R`. Las manos solo van bien en `pad_top` (46 de 256 combinaciones probadas; `pad_front`, 11; `pad_back` y `pad_bottom`, ninguna). Pon `pivotYMm` y `pivotZMm` en la rodilla y `leverMm` para que el rodillo caiga justo encima del tobillo. Con los valores por defecto y la palanca colgando, el rodillo roza el travesaño del suelo: acorta `leverMm`.

En los agarres `over`, los pulgares van hacia el centro (en paralelas, hacia −y).

**Brazos contra el cuerpo.** El antebrazo y la mano no pueden entrar más de 15 mm en tronco, cabeza, escápulas (la piel de fuera del pecho y de la espalda), muslos, espinillas, pies ni en el otro brazo (`armProblems`, 31 instantes, cubitos de 5 mm: medida aproximada). Un roce buscado (manos en las caderas, brazos cruzados, peso pegado al pecho) se declara con `{"piece":"cuerpo","body":["thoracic"],"mm":45}` (`body` = dónde se apoyan; hasta 80; menos de 15 cuenta como 15). Vale para los dos brazos en todo el clip: declara lo justo. Solo se perdonan, hasta 45 mm, los dedos de la mano que sujeta la pieza apoyada en ese muslo (`closeToLegs`, o `contacts` suyo con `hip_X`).

**Ritmo sin tirones.** La app interpola en línea recta entre fotogramas: si el tiempo de cada uno no sale de lo recorrido, el cuerpo da tirones, y la prueba los caza (`speedBursts`: cuello, raíz, muñecas y tobillos; de una ventana de 0,1 s a la siguiente la velocidad no cambia más del 40 % de la máxima del punto ni, yendo deprisa, más de 1,6 veces; dar la vuelta a toda velocidad también cuenta). No ajustes tiempos a mano: escribe las posturas en orden, con `t` que solo digan cuánto dura cada tramo y cada pausa, y pasa el borrador por `tools/anatomia/clips/ritmo.py`, que pone los tiempos y los fotogramas intermedios sin cambiar las posturas (su ayuda, al principio del archivo). Por ejemplo, una bisagra: 4 posturas de arriba abajo en 2,2 s, pausa de 0,3 s, las mismas de vuelta en 1,5 s y pausa de 0,5 s:

```
t = 0, 0.7, 1.4, 2.2  (bajar)    2.5  (igual que 2.2: pausa)    3.0, 3.5, 4.0  (subir)    "durationS": 4.5 (pausa de arriba)
python -I tools/anatomia/clips/ritmo.py borrador.json mi-clip
```

Hazlo al final, sobre las posturas (volver a pasarlo sobre su resultado conserva todos los fotogramas: guarda el borrador). Si sigue saliendo un tirón: un paso o un cambio de gesto a mitad de tramo necesita su parada (`--cortes 4,8`, los números de esos fotogramas; así van las zancadas hacia atrás), y los clips muestreados de andar usan `--suavizar`. Si ni así, dos posturas seguidas mueven los puntos en proporciones muy distintas: añade una intermedia.

**Casi paradas.** Otra regla de la misma prueba (`nearStops`: cuello, raíz y muñecas) busca un frenazo a mitad de una fase: un mínimo por debajo de la mitad de los dos picos que tiene a los lados. Una parada **de verdad** (arriba, abajo, un `--cortes`) no es fallo y no hay que declararla: se reconoce porque la velocidad baja de un 16 % de la máxima del punto. O el cuerpo se para del todo, o no baja de la mitad. Por eso una parada completa **sin querer** no la caza: mira en `clip-author.txt` la línea «el tronco se para en t = …» y comprueba que son las tuyas.

Suele venir de un punto que casi no pesa a la vista: `ritmo.py` frena todo el cuerpo para que ninguno dé un salto. En `sentadilla-pistola`, el pie suelto estaba casi quieto media bajada y luego salía cuatro veces más deprisa y hacia otro lado. Se arregla en la postura de en medio: que ese punto avance en cada tramo más o menos lo que le toca y no vuelva atrás. Si tiene que dar la vuelta (el pie que despega al andar), redondéala con una postura más.

**Apoyos que giran.** `turnedSupports`: una mano o un pie apoyado (en el suelo o en material que no se mueve, sin agarrar) no puede girar sobre la vertical más de 5° sin moverse del sitio. Está apoyado mientras algún punto de su piel queda a 15 mm o menos. La mano se mide de la muñeca a los nudillos; el pie, por cuánto ha girado el hueso de sus dedos sobre la vertical desde que empezó el apoyo, así que cabecear o ladearse sobre un eje horizontal (levantar el talón, rodar sobre la punta) no cuenta. Ojo: con el pie de puntillas, `ankle_X.inv` y `ankle_X.rot` sí pueden girarlo. El apoyo acaba al levantarse o cuando los nudillos o los dedos del pie se van más de 40 mm. `supports()` dice además en cuántos instantes se ha mirado cada extremidad: si son pocos, el apoyo flota.
- En una mano `flat`, si gira es que sus `fingers` no se alcanzan en alguna de las dos posturas (límites de muñeca o antebrazo): pide una dirección que sí se alcance arriba y abajo, y mira el `yaw` en las dos.
- En un pie `orient: none`, el giro sale de la espinilla: compénsalo con `ankle_X.rot` en los fotogramas donde empieza y acaba el apoyo.
- El pie de atrás de una zancada: si solo se corrige con `rot`, el pie se ladea y los dedos se despegan. Hay que usar también `ankle_X.inv` (hasta unos 25° abajo) y llevar el tobillo un poco hacia fuera, para que la planta quede de frente y los dedos planos. Lo mira `theBackFootOfALungeRestsOnItsToesWithoutTilting`; un clip nuevo de zancada se añade a su lista.
- Solo se admite el giro que manda la ficha (arqueras: «deja que la mano del brazo estirado gire»): se declara en `PIVOTS_ON_PURPOSE` de `ClipCatalogTest`, y aun así la mano solo puede girar lo que pidan sus `fingers`. Un pie que pivota porque lo pide el ejercicio se declara en `FEET_THAT_PIVOT` con sus grados como mucho (hoy, solo los de las arqueras: 10°); falla si se pasa y también si el permiso ya no hace falta.
- Una comprobación no puede costar la técnica: si para cumplirla el ejercicio deja de ser el de la ficha, se declara la excepción, no se cambia el movimiento.

**Roces.** La piel no puede entrar más de 5 mm en el material ni en el suelo. Lo que se apoya a propósito se declara: `"contacts": [{"piece":"banco","body":["hip_R","hip_L"],"mm":10}]` (`body` = articulaciones; `mm` 10 por defecto, 12 como mucho). No hace falta para la mano o el pie que toca su pieza (10 mm) ni para la mano que rodea su mango (8 mm). Los dedos cerrados que cruzan **otra** pieza sí son un fallo. Lo mira `skinInGear`, no `check`.

**Piel exterior.** El cuerpo se puede ver con músculos o con piel (`skin.bin`), y la piel abulta unos milímetros más. `ClipCatalogTest` repite con ella lo que depende de la forma (`skinProblems`; los fallos empiezan por «piel exterior:»):
- **Material y suelo:** los mismos topes que los músculos, sin permisos aparte. Si falla en varios clips, lo que se arregla es la piel (`tools/anatomia/piel/`), no los clips.
- **Brazos contra el cuerpo:** 10 mm más que los músculos (`SKIN_PRESSED_MM`), porque ahí se aprietan dos pieles. Si un clip correcto necesita más, se apunta en `SKIN_ALLOWED` (`SkinChecks.kt`) con su articulación y sus mm.
- **Piel estirada:** hasta 100 aristas a la vez de las casi 90 000 (`SKIN_EDGES`); los clips que pasan tienen su número en `SKIN_ALLOWED`. Son casi todas del techo de la axila, con los brazos arriba o al frente. Falla también el permiso que ya no hace falta y el holgado (lo medido, más de 30 aristas por debajo; en los brazos, más de 10 mm).
- El húmero contra el costado no lo mide ninguna prueba, ni con músculos ni con piel: se mira en la hoja de contactos.

**Comprobar.** Todo se hace desde `android/`; un clip no está acabado hasta que pasa y se ha mirado.
```bash
./gradlew testDebugUnitTest --rerun --tests '*ClipCatalogTest*'        # la tabla y cada clip y variante de la app
CLIPS="C:/ruta/borrador.json" ./gradlew testDebugUnitTest --rerun --tests '*ClipAuthorTest*'   # un borrador (lista o archivo entero)
python -I ../tools/anatomia/clips/hoja.py <id...>                      # hoja de contactos de los de la app
CLIPS="C:/ruta/borrador.json" python -I ../tools/anatomia/clips/hoja.py   # hoja de contactos de un borrador
```
- Las dos pruebas pasan lo mismo: `check`, piel dentro del material (`skinInGear`) y piel estirada en 31 instantes. La piel exterior
  la miran `ClipCatalogTest` y, solo con `CLIPS`, `ClipAuthorTest`.
- **Piel estirada:** si un clip correcto deja unas pocas aristas fuera, **no lo saques de técnica**: apúntalo en
  `ClipCatalogTest.STRETCH_ALLOWED` (clip → pieza → cuántas como mucho, con las que dice el fallo). Falla si se pasan y
  si el permiso ya no hace falta. Muchas aristas o una pieza rota no se admiten: eso es la postura.
- `FittedPosesTest` solo mira los clips que ya están en `tools/anatomia/movimientos.json`: un clip nuevo no obliga a
  rehacer los pesos. Todos entran en un reajuste final (README de `tools/anatomia`), tras el que `STRETCH_ALLOWED` queda vacía.
- **Hoja de contactos:** un PNG por clip en `android/app/build/clip-sheets/png/` (columnas: principio, mitad y final, o los
  cuatro cuartos en un `loop`; arriba de frente, abajo desde la derecha del cuerpo). **Míralos todos:** ninguna prueba
  sabe si la postura es la del ejercicio ni si la barra va por donde debe. Lo que no quede bien vuelve a `WITHOUT_CLIP`
  y se apunta en `sin-animacion.md` con el motivo.

**Recetas de la familia de sentadilla y zancada** (copia esos clips; los números están probados)
- **De pie:** piernas rectas (rodilla ≤ 5°) y las dos plantas apoyadas: con el tobillo en y 0, raíz z 875–880. Unas rodillas «algo blandas» se ven como media sentadilla.
- **Sentadilla:** el tobillo va de −38 a 50 (no pases de ≈ −35 para dejar margen). Barra atrás, pies a ±180–210: arriba raíz (−74, 877) y tronco 9°; medio (120, 665) y 30°; abajo (150, 388) y 34°, cadera a la altura de la rodilla y barra sobre el medio del pie (y −44 a −49). Sin peso o con mancuernas: abajo (170, 390) y 28–30°. Goblet: (160, 355) y 11°. Si los dedos se hunden, +10–20 mm de cadera atrás en ese fotograma.
- **Agarre delante (frontal):** con la IK el codo no puede ir delante, así que va **por ángulos**: `shoulder.flex` 80 arriba, 90 a media bajada y 96 abajo (si es fijo, los codos se caen al inclinar el tronco), `abd` 10, `rot` 60, `elbow` 146→142, `forearm.pron` 150, `wrist.flex` −85, `scapula.retr` −25, `uprot` −5, `elev` 10. La barra, en `thoracic` [0, −54, 305], con las muñecas y las escápulas en `contacts`. Tronco 1°/10°/16° y raíz (−7, 878), (100, 668), (150, 388): la barra queda en y −69 a −75, sobre el medio del pie (−50).
- **Codo doblado y brazo al frente:** con `forearm.pron` 0 la palma mira al brazo, no arriba; para palma arriba, ~150.
- **Mancuernas colgando:** `attachTo` la mano, sin `rotationDeg`, y `forearm.pron` 80 (agarre neutro). Brazos por ángulos: `shoulder.flex` ≈ inclinación del tronco.
- **Manos en la cintura:** `shoulder` flex −10, abd 35, rot −60, `elbow` 95, `forearm.pron` 110, `wrist.flex` 10.
- **Pies de una zancada:** `contact: ankle`, `orient: none` en los dos (con `ball` y la pierna casi recta la IK salta entre dos soluciones, y para evitarlo había que doblar las rodillas de pie). El pie plano sale de `ankle.flex` = −inclinación de la espinilla: mírala en el informe de `ClipAuthorTest` y repite un par de veces. Añade fotogramas a mitad de cada tramo, o los dedos se hunden entre dos. Separación de tobillo a tobillo abajo: 575–600 mm (búlgara, ≈ 745).
- **Alternar las dos piernas** (ver `zancada-inversa`): `loop`, medio ciclo y su reflejo. `contact` y `orient` de un pie son los mismos en todo el clip. De pie, los dos pies iguales. Ojo: la altura de la cadera de un fotograma cambia la curva del tramo siguiente (un «la rodilla va y viene» se quita ahí).
- **Andar en el sitio:** los pies apoyados resbalan hacia atrás mientras el cuerpo avanzaría, y en cada instante uno está en el suelo: el de apoyo sigue plano hasta que el otro aterriza. Entre paso y paso hay que ponerse de pie de verdad y quedarse ≥ 0,4 s (rodilla ≤ 15°, planta plana, el otro pie pasando a su lado); alarga el bucle (`zancada-caminando`: 8 s) antes que acortar esa fase. Un pie sobre la bola: calcula el tobillo desde la bola en cada fotograma, con fotogramas cada ≈ 0,2 s; en línea recta entre dos lejanos, el pie se despega o se hunde.
- **Subir a un banco:** arriba las dos rodillas ≤ 5°; el pie de atrás sale sin ponerse de puntillas (punta arriba) y sube antes de llegar al canto del banco (piensa en la piel, no en el hueso).
- **Pie trasero en banco:** `contact: ankle`, `orient: none`, `ankle.flex` 45 arriba y 15 abajo, tobillo a ~50 mm sobre el borde.
- **Prensa:** respaldo `backDeg` 30 y raíz −60°; plataforma que corre a 30° con los raíles **tocándola**; asas: barras lisas de 300 mm donde caen las manos (x ±389, y −64, z 558), con `wrist` y `fingers` en `contacts`; pies `toes` [−0.62, 0.5, 0.866], `pole` [−0.5, 0, 1] para llegar a 95° de rodilla. **Hack:** tronco 40° atrás, cadera por una recta a 40° de la vertical (370 mm de recorrido), pies 500 mm delante de la cadera de arriba sobre una plataforma levantada 90 mm con barras en los cantos.
- **Un `FLOOR` visto de canto no se ve:** ponle barras lisas en los cantos (ver `prensa`).
- **Con `mirror`, las piezas `_R`/`_L` tienen que ser reflejo:** una pieza girada en z lleva el giro cambiado de signo al otro lado.

**Recetas de core, abdomen y agarre** (copia esos clips)
- **Brazos por encima de la cabeza** (escápula `uprot` ≈ 52, hombro flex 135–180): para que queden paralelos, `shoulder.abd` ≈ +45…+67. Con `abd` ≤ 0 se **cruzan** por la línea media.
- **Tumbado boca arriba, la cabeza apoyada:** `neck.flex` ≈ −3 (con 12 la cabeza flota unos 5 cm). Solo se levanta donde el ejercicio la levanta.
- **La cadera es relativa a la pelvis:** `lumbar.flex` no mueve las piernas. Piernas horizontales: `hip.flex` = 90 + `root` rx.
- **Andar en el sitio sin avanzar** (`paseo-granjero`): el pie de apoyo resbala a velocidad constante medio ciclo y el otro vuelve por un arco cuyos puntos van repartidos por longitud de arco y sale y llega hacia atrás y arriba; con un arco senoidal el tobillo casi se para al aterrizar («tirón»). La raíz, sin balanceo vertical. Mancuernas niveladas y rectas: `forearm.pron` 91, `wrist.abd` −27.
- **Rodillo de máquina contra el pecho** (`crunch-maquina`): ajusta el eje y `leverMm` a un punto que se mueva con el tórax en varios momentos del recorrido; `leverDeg` de cada fotograma sale de ese ajuste. Las manos van **por encima** del rodillo, apoyadas y colgando (manos y dedos en `contacts`, 12 mm); por debajo, palma arriba, no se entiende el agarre.

**Recetas de la familia de bisagra de cadera** (copia esos clips)
- **Brazos rectos:** en tirones y bisagras el codo va a 0–5° en todo el bucle; lo escribe `ClipAuthorTest` (`codo flex en todo el clip`). La distancia hombro–agarre es la del brazo estirado (≈ 565–580 mm según lo abierto del agarre) y el hombro se calcula **con la escápula** del fotograma; con fotogramas a medias entre los de referencia no se dobla ni se queda corto. Los tiempos no se ponen a mano: los calcula `ritmo.py` («Ritmo sin tirones», arriba).
- **Buenos días:** la barra va con el tronco, así que se cuida dónde cae respecto al pie: de pie, tronco 7°, rodilla 13° y cadera ≈ 65 mm por delante del tobillo (barra en y ≈ −30); al inclinarse la cadera va atrás (barra −30 → −55, siempre entre talón y dedos).
- **Columna neutra:** la inclinación va toda en `root.rotationDeg` x; `lumbar` y `thoracic` a 0.
- **El hombro sin probar:** está a (y 3, z 502) de la raíz, girado con ella. Con el brazo estirado, el agarre cuelga a ≈ 556–564 mm. Con eso se calcula la altura de la barra en cada fotograma: `z = hombro_z − √(D² − (barra_y − hombro_y)²)`. Cuatro fotogramas por tramo evitan el «se queda a N mm».
- **Rodilla fija:** la distancia cadera–tobillo es constante (rodilla 22° → 798 mm; 8° → 812), así que la cadera va por un arco sobre el tobillo. Rumano: rodilla 14 → 22° en el primer tercio, tronco 0 → 82°, cadera 3,5 → 17° hacia atrás. Piernas rígidas: rodilla 8°, tronco 0 → 77°, cadera 1,5 → 11,5°, bajada de 3 s. Con los pies abiertos la pierna se acorta en el plano de lado: `z = 71 + √(d_z² − dx²)`.
- **Muñeca** con el brazo inclinado hacia atrás: `wrist.flex` −10, o los dedos entran en la barra.
- **El hueco manda (la lección de esta familia):** una barra «más o menos delante» se ve flotando a 10 cm. Declara `"closeToLegs": ["barra"]` (o las dos mancuernas): se mide de la piel a la pieza en 61 instantes y falla si pasa de 15 mm; `ClipAuthorTest` escribe la serie en `clip-author.txt`. No elijas la altura de `y` a ojo: ajústala por fotograma hasta que el hueco quede en 5–12 mm. La barra del rumano va de y −25 (de pie) a +14 (muslo atrás) y −20 (abajo): sigue a las piernas, no una recta.
- **Cadera (−30…135°):** flexión ≈ tronco + muslo, medidos desde la vertical; abrir las rodillas no la reduce.
- **Peso muerto desde el suelo:** la barra es vertical (y −52…−60) y lo que se ajusta son las piernas: espinilla 9° adelante en el suelo, casi vertical con la barra en la rodilla; el tronco se mantiene (62 → 57°) hasta ahí y luego entra la cadera. Escápulas `elev` −12 y `retr` −14 abajo (el brazo «crece» 4–7 cm y la cadera queda dentro del límite), 5 de `retr` arriba. La cadera de cada fotograma bajo la rodilla es el corte de dos círculos: 416 mm desde la rodilla y 558 desde la barra (menos el desplazamiento del hombro). El hombro con escápulas está en reposo a (3 + 2,75·retr, 502 + 2,75·elev).
- **Puente e hip thrust:** la raíz gira alrededor de un punto de la espalda que no se mueve: cadera = `P − R(θ)·P0`, con `P0` medido desde la cadera. Puente: `P0` (90, 490). Hip thrust: `P0` (100, 460) sobre el canto del banco `P` (395, 375), θ de −50 (abajo) a −90 (arriba). El hombro aún describe un arco de unos 7 cm: está 10 cm por delante del apoyo. Puente arriba: 25° y tobillo 295 mm por delante de la cadera de abajo; hip thrust: tobillo a y −486 (espinilla vertical arriba).
- **Mentón recogido:** tumbado boca arriba, `neck.flex` 35 (abajo, tronco a 40°) → 43° (arriba); con 20° la cara mira al techo.
- **Algo apoyado en la cadera:** la piel de delante queda a ≈ 65 mm de la articulación arriba y bastante más abajo (pliegue). Barra a +75/+125 mm, mancuerna a +114/+211, rodillo a +157/+281 (arriba/abajo). Los contactos incluyen `lumbar`. Una máquina necesita lo que sus pasos nombran: plataforma (una `FLOOR` a 15 mm con barras lisas en los cantos) y respaldo tocando la espalda (`backDeg` 0 si se tumba).
- **Cuerda entre las piernas (pull-through):** sin pieza de cuerda: dos `CABLE` desde el mismo punto, uno a `hand_R` y otro a `hand_L`, con las manos a x ±48 (`dir` [1,−1,0]); tobillos a ±230 para que los antebrazos pasen entre los muslos sin meterse. Abajo las muñecas quedan en x ±90, y ≈ 100, z ≈ 520: con las manos más atrás los brazos atraviesan los muslos.
- **Banco romano:** cuerpo a 45° (`root` x 45 y `hip.flex` = x − 45), brazos cruzados con `contact: wrist` a puntos calculados en cada fotograma.

**Recetas de la familia de empujes verticales** (copia esos clips)
- **Brazos arriba:** `scapula.uprot` 60 y `elev` 15 arriba. Con el brazo recto, el agarre queda ≈ 560–580 mm sobre el hombro, que sube unos 100 mm (de pie, mancuernas a z ≈ 2060; sentado, ≈ 1750). La piel de la axila se estira entre 178 y 290 aristas según el clip: va en `SKIN_ALLOWED` y el reparto de la escápula no lo cambia.
- **Press militar:** agarre `gripMm` 260 y barra abajo en (y −92, z 1435): el antebrazo queda a 11° de frente y el codo 4 cm por detrás de la barra (más baja, los codos se meten hacia dentro o el brazo en el tórax). La barra va casi recta (y −92 → −108 → −18) y la cabeza se aparta con `neck.flex` −18. El codo cambia de plano por el camino: el polo va fotograma a fotograma, de (−0,9, −0,9, −0,9) abajo a (−0,6, −0,97, −0,65) a media subida.
- **Fondos con el tronco recto:** el hombro solo se extiende 60°, así que bajando de más los codos se abren. Abajo, raíz (y 28, z 1162) y tronco 10°; el polo (`[0.135,1,0]` en la mano derecha) es muy sensible.
- **Fondos en banco:** con la palma plana la muñeca no da. Mano girada sobre el canto (`dir` [0,−0.78,0.626], dedos hacia delante y abajo) y el tronco de −20° (arriba) a −10° (abajo).
- **Plataforma que sube (fondos asistidos):** `MACHINE` con `pad` 1 puesta delante; la palanca casi horizontal (900 mm, `leverDeg` −96 → −84) lleva el rodillo bajo las rodillas, que no se mueven en y si la cadera compensa la inclinación del tronco.
- **Press de hombro en máquina:** asas a `gripMm` 340, donde el antebrazo queda vertical abajo (muñeca en y −120, z 1175). El travesaño cruza de lado a lado, así que su arco pasa por delante de la cara: eje en (y 281, z 1407), `leverMm` 465, `leverDeg` 68,7 → 134.
- **Pica:** con la palma plana la piel queda 3 mm por encima del objetivo: pide la mano a z 12, no a 17, o «no toca el suelo». Abajo, raíz (y −170, z 598) y tronco 137° dejan la cabeza a ≈35 mm del suelo y el antebrazo a 47°; el pie gira sobre los dedos (tobillo a y 571 z 125 arriba, 505 y 152 abajo).

**Recetas de la familia de tirones** (copia esos clips)
- **Remo inclinado:** raíz (305, 790) y tronco 55°, rodillas algo dobladas; la barra cuelga en (y −80, z 492) y sube en diagonal al ombligo (−8, 805). Con mancuernas, el polo del codo con x ≥ −0,1 o los codos se abren como en un pájaro.
- **Cable y columna:** la columna de `CABLE` sale 180 mm detrás de la polea y llega hasta el suelo. Si la polea cae encima del cuerpo (jalón), gira la pieza 180° en z y deja la columna por delante de los pies.
- **Agarre en V o cuerda:** dos `CABLE` desde el mismo punto, uno a cada mano.
- **Boca abajo en el banco inclinado:** gira el banco 180° en z (la raíz se queda sin girar) y saca los pies por fuera del asiento (tobillos a ±300).
- **Palanca que no puede pasar por el cuerpo** (remo en máquina): el travesaño de `MACHINE` cruza de lado a lado; los brazos se hacen con barras lisas animadas con `move` y las piezas `_L` llevan los giros en y y z cambiados de signo.
- **Colgado:** el codo recto depende de la altura de la raíz (agarre 320 mm: z 1172; agarre 230: z 1143). Con el codo sin estirar del todo, el aviso del polo suele ser de eso.

**Recetas del aislamiento de torso** (copia esos clips)
- **Brazos en arco** (laterales, frontales, pájaros, aperturas, cruces): van **por ángulos**, con el codo fijo. Los ángulos salen de la dirección del brazo en el mundo (flex y abd no bastan: cerca de 90° de abducción, `flex` solo gira el húmero), y los tiempos hay que repartirlos según lo que recorre la muñeca: `ritmo.py` no ve un brazo dado por ángulos.
- **Manos que se juntan:** el codo doblado y el ángulo de reposo meten la mano hacia dentro; deja el agarre a ≈ 55 mm del centro o los dedos cruzan el otro cable.
- **Encogimientos:** `scapula.elev` separa además el brazo; compénsalo con `shoulder.abd` para que cuelgue recto (barra: mueve la barra y fija las manos a ella).
- **Codo fijo con IK** (jalón recto, pullover): el radio hombro–agarre se toma con el hombro de ese fotograma (la escápula lo mueve) y `fingers` y `pole` giran con el arco.
- **Sujetarse a la torre:** la columna de `CABLE` no se agarra; pon delante un montante (`BARBELL` lisa vertical sobre la base) y la mano en `grip_R`.

**Consejos aprendidos con los clips de prueba**
- Pasa siempre `check(skeleton)`: dice el momento, el miembro y los milímetros o grados. Avisa de más de 2 mm sin llegar, mano a más de 20° o pie a más de 5° de lo pedido, codo o rodilla a más de 45° del polo, más de 6° de giro en 1/120 s, pie o material a más de 5 mm bajo el suelo y el resto del cuerpo a más de 25 mm, la punta del pie a más de 4° de lo pedido o girando más de 4° apoyada, la rodilla metida más de 15 mm o a más de 45 del pie (y, con el pie plano, más de 90 mm por fuera de él, mire donde mire la punta), en un clip con material una mano cerrada sin nada a menos de 40 mm del agarre, un instante en el que nada del cuerpo toca el suelo (8 mm) ni material que no lleve puesto, un codo o rodilla que va y viene dos veces entre fotogramas o a más de 1700 mm/s. Mientras un miembro se suelta o se fija (`free` en uno de los dos fotogramas) no se le pide que llegue.
- **Hombro con la abducción cerca de 90° (84–96°):** ahí flexión y rotación hacen casi lo mismo y la IK puede quedarse corta alguna vez (3 de cada 6 000 posturas). Si `check` lo dice, mueve el objetivo o la raíz 10–20 mm o cambia un poco el polo.
- Piernas rectas (plancha, flexión): fija `ankle`, no `ball`; con la bola hay dos soluciones y suele salir la rodilla doblada.
- Muñecas muy dobladas (barra a la espalda): la mano queda torcida respecto a la barra y los dedos la tocan más. Si pasa de 8 mm, abre el agarre o cambia el polo del codo.
- Sentadilla honda: abrir más la rodilla gasta antes el tobillo (−38°); añade un fotograma intermedio con la cadera ya atrás o los pies se hunden.
- Si el brazo casi no llega, acerca el objetivo 10–20 mm: del todo estirado, el codo se mueve muy deprisa.
- Si `check` avisa del polo o de un salto, cambia el polo antes que el objetivo; evita el brazo justo de lado a 90° sin `uprot`.
- Los pasos de cada ejercicio (`exercise_info.json`) mandan en agarre, postura y ángulos. Los de sacar y dejar la barra
  quedan fuera del bucle.
- Hombro arriba: 180° en total contando la escápula; retracción de escápula 15 como mucho.
- Isométricos: una postura con respiración leve (`thoracic.flex` un par de grados).
- `"view": {"yawDeg": -125, "pitchDeg": 10}` es desde dónde se mira al empezar (0 de frente, −90 lado derecho, ±180 por
  detrás; por omisión −35 y 8). Elígela para que el material no tape lo que trabaja: con barra olímpica, tres cuartos.

### Receta: aislamiento de brazos (curls y extensiones)

- **Brazo por ángulos, no por IK**: con `shoulder_*.flex/abd` fijos y `elbow_*.flex` animado el codo no se mueve. Con IK a la
  barra, el codo se va (sobre todo en supinación).
- Barra con brazo por ángulos: en cada clave resuelve fuera de la app `shoulder.rot`, `forearm.pron` y `wrist.abd` para que las
  dos manos queden en el mango horizontal; mueve la barra con `move` al punto de agarre y escribe los dedos (`fingers` 60,
  `fingertips` 40–50, `thumb` 42). En asas de máquina hizo falta cerrarlos menos (44/36/52) y separar algo el agarre.
- `ritmo.py` no ve un brazo dado por ángulos: reparte los tiempos según el recorrido de la mano.
- Mancuerna de pie tras la cabeza: IK a `cup_*` y, por clave, un `pole` calculado para que el codo se quede donde está.
- **Predicador y máquina de tríceps:** con el ancho de siempre (±140) los brazos caen por fuera del cojín; usa `backWidthMm` 540.
- Las pruebas no miden el húmero contra el costado: míralo (en los curls de muñeca hizo falta `shoulder.abd` 7).

### Receta: aislamiento de piernas

- **Gemelos:** el eje es la punta apoyada. No basta con `ankle.flex` y subir la raíz: el eje del tobillo está algo inclinado y
  la punta gira; resuelve por clave `hip.abd`, `ankle.rot` y `ankle.inv` para que no se mueva.
- **Máquinas de rodilla:** eje de `MACHINE` en la rodilla; calcula `leverDeg` y `leverMm` desde la superficie de la espinilla y
  comprueba que el rodillo toca en todo el recorrido.
- **Máquinas de abductores y aductores:** las almohadillas son barras lisas con `attachTo` `hip_*`; los brazos de la máquina,
  por delante de la rodilla para no atravesar la pantorrilla.
- Un `FLOOR` se ve de canto en las vistas de lado: para tarimas, escalones o reposapiés añade barras en sus bordes.
- **Palanca:** `leverDeg` se interpola en línea recta; dos claves seguidas no pueden cruzar ±180 (escribe 193, no −167; llega a ±270).
- **Gemelos de pie:** inclina el cuerpo entero sobre los tobillos para que el centro de masas caiga sobre el escalón, no detrás.
